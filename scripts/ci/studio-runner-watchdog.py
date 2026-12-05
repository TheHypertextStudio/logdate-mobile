#!/usr/bin/env python3
"""Stop CI jobs from waiting for hours on the Studio self-hosted runner pools.

GitHub keeps a self-hosted job queued for up to 24 hours when no runner picks it
up. This watchdog runs from a public repository, whose GitHub-hosted runners
always start, and for every watched repository:

* cancels any run that has a job waiting on a Studio pool for longer than the
  allowed queue time, so the check fails within minutes instead of hours;
* reruns that run when its repository is public. The route job sends a rerun to
  GitHub-hosted runners, so the work still finishes;
* reports each Studio pool that has no online runner;
* keeps one issue open while anything is wrong and closes it once all is well;
* lets the default branch go first on GitHub-hosted runners: while a push or merge
  queue run waits for a runner, it pauses pull request runs that haven't started
  any job, and resumes them once nothing on the default branch waits.

GitHub starts a scheduled workflow hours late, so the watchdog starts whenever a
workflow that uses the pools does. It then repeats its check for as long as a
job waits on a pool, or a run that was routed to one is still going.

With STUDIO_WATCHDOG_TOKEN (organization self-hosted runners: read, Actions:
read and write on every watched repository) it watches every repository and
reads the runners' status. Without it, GITHUB_TOKEN only reaches this
repository, so it watches this one and judges each pool by whether it answered
this repository's last Studio heartbeat. Issues are always written with GITHUB_TOKEN, so the issue
notifies the repository's watchers, including the token's owner.
"""

from __future__ import annotations

import argparse
import datetime as dt
import importlib.util
import json
import os
import pathlib
import sys
import time
import urllib.error
import urllib.request

API = "https://api.github.com"
POOLS = ("studio-macos", "studio-linux")
ISSUE_TITLE = "Studio runner pool needs attention"
HEARTBEAT_PATH = ".github/workflows/studio-heartbeat.yml"
WATCHDOG_PATH = ".github/workflows/studio-runner-watchdog.yml"
WAITING = ("queued", "waiting", "pending")
# A run picks its runners when it starts, and a later job of it can reach the pool this much later.
ROUTED_RUN_HOURS = 3
# Main first: how long a default-branch job may wait for a hosted runner before pull request runs
# that haven't started make room, and how long a paused run stays eligible to resume.
MAIN_WAIT = dt.timedelta(minutes=5)
RESUME_HOURS = 6
DEFAULT_BRANCH = "main"

_route_spec = importlib.util.spec_from_file_location(
    "studio_route", pathlib.Path(__file__).resolve().parent / "studio-route.py"
)
studio_route = importlib.util.module_from_spec(_route_spec)
_route_spec.loader.exec_module(studio_route)


def parse_time(value: str) -> dt.datetime:
    return dt.datetime.fromisoformat(value.replace("Z", "+00:00"))


def pool_of(labels: list[str]) -> str | None:
    """Returns the Studio pool a job asks for, or None for a GitHub-hosted job."""
    for pool in POOLS:
        if pool in labels:
            return pool
    return None


def online_pools(runners: list[dict]) -> set[str]:
    """Returns the Studio pools that have at least one online runner."""
    online = set()
    for runner in runners:
        if runner.get("status") != "online":
            continue
        labels = [label["name"] for label in runner.get("labels", [])]
        pool = pool_of(labels)
        if pool:
            online.add(pool)
    return online


def answering_pools(heartbeats: list[list[dict]], now: dt.datetime, limit: dt.timedelta) -> set[str]:
    """Returns the Studio pools that answered the last heartbeat they had time to answer.

    Heartbeats start hours apart, so the age of the last answer says nothing about a pool. A
    heartbeat that is still inside the queue limit doesn't count either way.

    @param heartbeats: the jobs of each recent heartbeat run, newest run first
    @param limit: how long a pool has to pick up its heartbeat job
    """
    answering, judged = set(), set()
    for jobs in heartbeats:
        for job in jobs:
            pool = job.get("name")
            if pool not in POOLS or pool in judged:
                continue
            if job.get("status") != "completed" and not stalled(job, now, limit):
                continue
            judged.add(pool)
            if job.get("conclusion") == "success":
                answering.add(pool)
    return answering


def stalled(job: dict, now: dt.datetime, limit: dt.timedelta) -> bool:
    """Is this job waiting on a Studio pool for longer than the limit?"""
    if job.get("status") not in WAITING:
        return False
    if not pool_of(job.get("labels", [])):
        return False
    return now - parse_time(job["created_at"]) > limit


def is_heartbeat(run: dict) -> bool:
    return run.get("path", "").split("@")[0] == HEARTBEAT_PATH


def keep_watching(runs: list[dict], jobs: list[dict], last_beat: dt.datetime | None, now: dt.datetime) -> bool:
    """Can a job still stall on a Studio pool, so that another check is worth a hosted runner?

    @param runs: the queued and running runs of the watched repositories
    @param jobs: the jobs of those runs that are waiting
    @param last_beat: when a pool last answered a heartbeat, None if none is known
    """
    if any(job.get("status") in WAITING and pool_of(job.get("labels", [])) for job in jobs):
        return True
    # Only a run in a private repository, or one that started soon after a heartbeat, uses a pool.
    recent = last_beat is not None and now - last_beat <= dt.timedelta(hours=ROUTED_RUN_HOURS)
    return any(
        recent or (run.get("repository") or {}).get("private", True)
        for run in runs
        if run.get("path", "").split("@")[0] != WATCHDOG_PATH
    )


def is_public(run: dict) -> bool:
    return not (run.get("repository") or {}).get("private", True)


def is_route(job: dict) -> bool:
    """Is this a job that doesn't count as work a run has started?

    The route job only picks runners, and CI's changes job only decides which jobs run. The
    `required` job reports with `if: always()`, so it runs in a run that was cancelled without
    force, and its steps say nothing about whether the run did any work.
    """
    name = job.get("name", "")
    return name.startswith("route") or name in ("required", "Detect code changes")


def is_main_run(run: dict) -> bool:
    """Is this run checking the default branch: a push to it, or a merge queue entry for it?"""
    if run.get("event") == "merge_group":
        return True
    return run.get("event") == "push" and run.get("head_branch") == DEFAULT_BRANCH


def main_is_waiting(runs: list[tuple[dict, list[dict]]], now: dt.datetime) -> bool:
    """Has a default-branch job in a public repository waited longer than MAIN_WAIT for a hosted runner?

    @param runs: queued and running runs with their jobs
    """
    for run, jobs in runs:
        if not (is_public(run) and is_main_run(run)):
            continue
        for job in jobs:
            hosted = job.get("status") in WAITING and not pool_of(job.get("labels", []))
            if hosted and now - parse_time(job["created_at"]) > MAIN_WAIT:
                return True
    return False


def can_pause(run: dict, jobs: list[dict]) -> bool:
    """Can this run make room for the default branch without losing work?

    Only a public pull request run on its first attempt that hasn't started any job but its route
    job, so a paused run loses nothing and is resumed at most once.
    """
    if not is_public(run) or run.get("event") != "pull_request" or run.get("run_attempt", 1) != 1:
        return False
    work = [job for job in jobs if not is_route(job)]
    return bool(work) and all(job.get("status") in WAITING for job in work)


def should_resume(run: dict, jobs: list[dict], newest: bool, now: dt.datetime) -> bool:
    """Is this a run that was paused for the default branch and should run now?

    A paused run is a cancelled public pull request run on its first attempt, from the last
    RESUME_HOURS, none of whose jobs but the route job did work before the cancel, and still the newest run of its workflow
    for its branch. A run cancelled because a newer commit superseded it is never the newest.
    """
    if not is_public(run) or run.get("event") != "pull_request" or run.get("run_attempt", 1) != 1:
        return False
    if run.get("conclusion") != "cancelled" or not newest:
        return False
    if now - parse_time(run["created_at"]) > dt.timedelta(hours=RESUME_HOURS):
        return False
    work = [job for job in jobs if not is_route(job)]
    return bool(work) and not any(ran_before_cancel(job, jobs) for job in work)


def ran_before_cancel(job: dict, jobs: list[dict]) -> bool:
    """Did this job do work before its run was cancelled?

    A plain cancel still starts every `if: always()` aggregator, such as `required`, "Exercise
    Android native restore and quota on emulators" or "Acceptance record", once the jobs it needs
    are cancelled. Its steps start after the cancel, so they aren't work the run lost. The cancel
    time is when the first cancelled job finished.
    """
    if not job.get("steps"):
        return False
    cancels = [parse_time(other["completed_at"]) for other in jobs
               if other.get("conclusion") == "cancelled" and other.get("completed_at")]
    return not cancels or parse_time(job["started_at"]) < min(cancels)


def should_rerun(run: dict) -> bool:
    """A cancelled run is rerun once, in a public repository, unless it is a heartbeat."""
    public = not (run.get("repository") or {}).get("private", True)
    return public and run.get("run_attempt", 1) == 1 and not is_heartbeat(run)


def issue_body(offline: list[str], basis: str, now: dt.datetime) -> str:
    lines = [f"- No `{pool}` runner is online ({basis})." for pool in offline]
    lines.append("")
    lines.append(
        f"Checked {now:%Y-%m-%d %H:%M} UTC. While a pool is offline, public repositories run on "
        "GitHub-hosted runners and private repositories wait. Inspect the pool with the Studio "
        "`self-hosted-runner` skill's `doctor`."
    )
    return "\n".join(lines)


class GitHub:
    def __init__(self, token: str) -> None:
        self.token = token

    def request(self, method: str, path: str, body: dict | None = None):
        data = json.dumps(body).encode() if body is not None else None
        request = urllib.request.Request(
            f"{API}{path}",
            data=data,
            method=method,
            headers={
                "Authorization": f"Bearer {self.token}",
                "Accept": "application/vnd.github+json",
                "X-GitHub-Api-Version": "2022-11-28",
            },
        )
        with urllib.request.urlopen(request, timeout=30) as response:
            raw = response.read()
        return json.loads(raw) if raw else None

    def paged(self, path: str, key: str | None) -> list[dict]:
        items, page = [], 1
        while True:
            sep = "&" if "?" in path else "?"
            response = self.request("GET", f"{path}{sep}per_page=100&page={page}")
            chunk = response[key] if key else response
            items += chunk
            if len(chunk) < 100:
                return items
            page += 1


def force_cancel(gh: GitHub, org: str, repo: str, run_id: int) -> None:
    """Cancels a run, `if: always()` jobs included.

    A plain cancel still starts every `if: always()` job, such as `required`. That job then waits
    for a runner on the pool the run was routed to: forever on an offline Studio pool, or ahead of
    the default branch's jobs on hosted runners.
    """
    gh.request("POST", f"/repos/{org}/{repo}/actions/runs/{run_id}/force-cancel")


def cancel_and_rerun(gh: GitHub, org: str, repo: str, run: dict) -> bool:
    """Cancels the run, then reruns it if it should be. Returns True if it was rerun."""
    force_cancel(gh, org, repo, run["id"])
    if not should_rerun(run):
        return False
    for _ in range(18):
        time.sleep(5)
        if gh.request("GET", f"/repos/{org}/{repo}/actions/runs/{run['id']}")["status"] == "completed":
            gh.request("POST", f"/repos/{org}/{repo}/actions/runs/{run['id']}/rerun")
            return True
    print(f"::warning::{repo} run {run['id']} didn't finish cancelling, so it wasn't rerun")
    return False


def report(issues: GitHub, org: str, issue_repo: str, offline: list[str], basis: str, events: list[str]) -> None:
    """Keeps one issue open while a pool is offline or a run was cancelled, and closes it after."""
    now = dt.datetime.now(dt.timezone.utc)
    base = f"/repos/{org}/{issue_repo}/issues"
    open_issues = issues.paged(f"{base}?state=open", None)
    issue = next((i for i in open_issues if i["title"] == ISSUE_TITLE and "pull_request" not in i), None)

    if offline or events:
        body = issue_body(offline, basis, now)
        if not issue:
            issues.request("POST", base, {"title": ISSUE_TITLE, "body": body + "\n\n" + "\n".join(events)})
        else:
            # Editing the body keeps the current state without notifying anyone each check.
            issues.request("PATCH", f"{base}/{issue['number']}", {"body": body})
            if events:
                issues.request("POST", f"{base}/{issue['number']}/comments", {"body": "\n".join(f"- {e}" for e in events)})
        for pool in offline:
            print(f"::warning::No {pool} runner is online ({basis}).")
        return

    if issue:
        issues.request("POST", f"{base}/{issue['number']}/comments", {"body": "Every Studio pool is online again."})
        issues.request("PATCH", f"{base}/{issue['number']}", {"state": "closed", "state_reason": "completed"})
    print("Every Studio pool has an online runner and no job is stalled.")


def check(args: argparse.Namespace, issues: GitHub, reader: GitHub, repos: list[str], organization: bool) -> bool:
    """Checks every watched repository once. Returns whether another check is needed.

    @param organization: whether the reader's token can list the organization's runners
    """
    now = dt.datetime.now(dt.timezone.utc)
    limit = dt.timedelta(minutes=args.max_queue_minutes)

    home = f"/repos/{args.org}/{args.issue_repo}/actions"
    listing = issues.request("GET", f"{home}/workflows/{pathlib.Path(HEARTBEAT_PATH).name}/runs?per_page=3")
    heartbeats = [issues.paged(f"{home}/runs/{run['id']}/jobs", "jobs") for run in listing["workflow_runs"]]
    beats = studio_route.latest_beats([({}, jobs) for jobs in heartbeats])

    online: set[str] | None = None
    basis = "organization runner list"
    if organization:
        try:
            online = online_pools(reader.paged(f"/orgs/{args.org}/actions/runners", "runners"))
        except urllib.error.HTTPError as error:
            print(f"::warning::Couldn't list the organization's runners ({error.code}); using the heartbeat")
    if online is None:
        basis = "it didn't answer its last heartbeat"
        online = answering_pools(heartbeats, now, limit)
    offline = [pool for pool in POOLS if pool not in online]

    events: list[str] = []
    active: list[dict] = []
    waiting: list[dict] = []
    for repo in repos:
        seen: set[int] = set()
        for status in WAITING:
            runs = reader.paged(f"/repos/{args.org}/{repo}/actions/runs?status={status}", "workflow_runs")
            for run in runs:
                if run["id"] in seen:
                    continue
                seen.add(run["id"])
                jobs = reader.paged(f"/repos/{args.org}/{repo}/actions/runs/{run['id']}/jobs", "jobs")
                late = [job for job in jobs if stalled(job, now, limit)]
                if not late:
                    active.append(run)
                    waiting += jobs
                    continue
                pool = pool_of(late[0]["labels"])
                try:
                    rerun = cancel_and_rerun(reader, args.org, repo, run)
                except urllib.error.HTTPError as error:
                    # GitHub refuses to cancel a run that finished since it was listed. The next
                    # check looks at this one again, and the other runs still get theirs now.
                    print(f"::warning::Couldn't cancel {repo} run {run['id']} ({error.code})")
                    active.append(run)
                    waiting += jobs
                    continue
                if is_heartbeat(run):
                    continue
                event = (
                    f"Cancelled [{repo} {run['name']}]({run['html_url']}): it waited more than "
                    f"{args.max_queue_minutes} minutes for `{pool}`."
                )
                event += " Rerunning it on GitHub-hosted runners." if rerun else ""
                events.append(event)
                print(f"::warning::{event}")
        active += reader.paged(f"/repos/{args.org}/{repo}/actions/runs?status=in_progress", "workflow_runs")

    report(issues, args.org, args.issue_repo, offline, basis, events)
    yielding = main_first(reader, args.org, repos, now)
    return keep_watching(active, waiting, max(beats.values(), default=None), now) or yielding


def main_first(gh: GitHub, org: str, repos: list[str], now: dt.datetime) -> bool:
    """Pauses pull request runs while the default branch waits, and resumes them after.

    Hosted runners are shared by every run of an organization, so a burst of pull request runs can
    keep main's own CI queued for hours. Jobs are only read for the runs that can matter, because
    GITHUB_TOKEN allows 1,000 requests an hour. Returns whether a later check is needed: a run
    waits for a runner, or a paused run waits to resume.
    """
    pending = False
    for repo in repos:
        base = f"/repos/{org}/{repo}/actions/runs"
        runs, seen = [], set()
        for status in (*WAITING, "in_progress"):
            for run in gh.paged(f"{base}?status={status}", "workflow_runs"):
                if run["id"] not in seen and is_public(run):
                    seen.add(run["id"])
                    runs.append(run)
        # The watchdog's own next run waits behind this one, so it doesn't count.
        others = [run for run in runs if run.get("path", "").split("@")[0] != WATCHDOG_PATH]
        pending = pending or any(run.get("status") in WAITING for run in others)
        mains = [(run, gh.paged(f"{base}/{run['id']}/jobs", "jobs")) for run in runs if is_main_run(run)]
        if main_is_waiting(mains, now):
            for run in runs:
                if run.get("event") != "pull_request" or run.get("run_attempt", 1) != 1:
                    continue
                if not can_pause(run, gh.paged(f"{base}/{run['id']}/jobs", "jobs")):
                    continue
                try:
                    force_cancel(gh, org, repo, run["id"])
                except urllib.error.HTTPError as error:
                    print(f"::notice::Couldn't pause {repo} run {run['id']} ({error.code})")
                    continue
                print(f"::notice::Paused {repo} {run['name']} so the default branch's CI can start first.")
            pending = True
            continue
        since = (now - dt.timedelta(hours=RESUME_HOURS)).strftime("%Y-%m-%dT%H:%M:%SZ")
        cancelled = gh.paged(f"{base}?status=cancelled&event=pull_request&created=>{since}", "workflow_runs")
        if not cancelled:
            continue
        newest: dict[tuple, int] = {}
        for run in gh.paged(f"{base}?event=pull_request&created=>{since}", "workflow_runs"):
            key = (run.get("workflow_id"), run.get("head_branch"))
            newest[key] = max(newest.get(key, 0), run["id"])
        for run in cancelled:
            is_newest = newest.get((run.get("workflow_id"), run.get("head_branch"))) == run["id"]
            if not is_newest or run.get("run_attempt", 1) != 1 or not is_public(run):
                continue
            if not should_resume(run, gh.paged(f"{base}/{run['id']}/jobs", "jobs"), is_newest, now):
                continue
            try:
                gh.request("POST", f"{base}/{run['id']}/rerun")
            except urllib.error.HTTPError as error:
                print(f"::notice::Couldn't resume {repo} run {run['id']} ({error.code})")
                pending = True
                continue
            print(f"::notice::Resumed {repo} {run['name']} now that the default branch isn't waiting.")
    return pending


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--org", default="TheHypertextStudio")
    parser.add_argument("--repos", required=True, help="space-separated repository names")
    parser.add_argument("--issue-repo", required=True)
    parser.add_argument("--max-queue-minutes", type=int, default=10)
    parser.add_argument("--interval-minutes", type=int, default=5, help="time between two checks")
    parser.add_argument("--watch-minutes", type=int, default=0, help="how long to repeat the check; 0 checks once")
    args = parser.parse_args()

    github_token = os.environ.get("GITHUB_TOKEN")
    if not github_token:
        print("::error::GITHUB_TOKEN is not set")
        return 1
    studio_token = os.environ.get("STUDIO_WATCHDOG_TOKEN")
    issues = GitHub(github_token)
    reader = GitHub(studio_token or github_token)
    repos = args.repos.split() if studio_token else [args.issue_repo]
    if not studio_token:
        print(
            "::warning::STUDIO_WATCHDOG_TOKEN is not set, so only this repository is watched and "
            "pools are judged by its Studio heartbeat"
        )

    deadline = time.monotonic() + args.watch_minutes * 60
    while True:
        failed = False
        try:
            again = check(args, issues, reader, repos, bool(studio_token))
        except (urllib.error.URLError, TimeoutError) as error:
            # One failed request must not end the watch while jobs still wait.
            print(f"::warning::This check didn't finish: {error}")
            failed = again = True
        if not again or time.monotonic() + args.interval_minutes * 60 > deadline:
            return 1 if failed else 0
        time.sleep(args.interval_minutes * 60)


if __name__ == "__main__":
    sys.exit(main())
