#!/usr/bin/env python3
"""Keep one issue open while restore acceptance fails on main (logdate-web docs/ci.md, "Tiered checks").

Restore acceptance protects people's data but is out of the merge queue while it fails on main more
often than not (scripts/ci/ci-changes.py, RESTORE_GATES_QUEUE). Its failures must still reach
someone, so after every main run that reaches restore acceptance this script:

* on failure, opens the issue, or comments on it when it is already open;
* on success, comments on the open issue with the green streak since the last failure, and at the
  tenth pass in a row says how to put restore acceptance back in the queue and closes the issue.

Reads RESULT (the restore job's result), SHA, RUN_URL, GITHUB_REPOSITORY and GITHUB_TOKEN.
"""

from __future__ import annotations

import json
import os
import sys
import urllib.request

ISSUE_TITLE = "Restore acceptance fails on main"
RETURN_AFTER = 10
MARKER = {"fail": "<!-- restore-main:fail -->", "pass": "<!-- restore-main:pass -->"}


class GitHub:
    def __init__(self, token: str):
        self.token = token

    def request(self, method: str, path: str, body: dict | None = None):
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(
            f"https://api.github.com{path}", data=data, method=method
        )
        req.add_header("Authorization", f"Bearer {self.token}")
        req.add_header("Accept", "application/vnd.github+json")
        req.add_header("X-GitHub-Api-Version", "2022-11-28")
        with urllib.request.urlopen(req, timeout=30) as response:
            return json.loads(response.read() or b"null")


def open_issue(gh, repo: str):
    for page in range(1, 11):
        issues = gh.request(
            "GET", f"/repos/{repo}/issues?state=open&per_page=100&page={page}"
        )
        found = next(
            (
                i
                for i in issues
                if i["title"] == ISSUE_TITLE and "pull_request" not in i
            ),
            None,
        )
        if found or len(issues) < 100:
            return found
    return None


def passes_since_last_failure(gh, repo: str, number: int) -> int:
    comments = []
    for page in range(1, 11):
        batch = gh.request(
            "GET", f"/repos/{repo}/issues/{number}/comments?per_page=100&page={page}"
        )
        comments += batch
        if len(batch) < 100:
            break
    streak = 0
    for c in reversed(comments):
        body = c.get("body") or ""
        if MARKER["fail"] in body:
            break
        if MARKER["pass"] in body:
            streak += 1
    return streak


def report(gh, repo: str, result: str, sha: str, run_url: str) -> None:
    issue = open_issue(gh, repo)
    short = sha[:8]
    if result != "success":
        text = (
            f"{MARKER['fail']}\nRestore acceptance {result} on main at {short}: {run_url}\n\n"
            "Restore acceptance is out of the merge queue while it fails on main, so this issue is how "
            "a regression in restore, sync or key handling gets noticed. The root cause is in the run's "
            "uploaded harness logs, not the job log."
        )
        if issue:
            gh.request(
                "POST",
                f"/repos/{repo}/issues/{issue['number']}/comments",
                {"body": text},
            )
        else:
            gh.request(
                "POST", f"/repos/{repo}/issues", {"title": ISSUE_TITLE, "body": text}
            )
        return
    if not issue:
        return
    streak = passes_since_last_failure(gh, repo, issue["number"]) + 1
    text = f"{MARKER['pass']}\nPassed on main at {short} ({streak} of {RETURN_AFTER} in a row): {run_url}"
    if streak >= RETURN_AFTER:
        text += (
            f"\n\nRestore acceptance passed {RETURN_AFTER} main runs in a row. Set RESTORE_GATES_QUEUE "
            "back to True in scripts/ci/ci-changes.py so it gates the merge queue again."
        )
    gh.request(
        "POST", f"/repos/{repo}/issues/{issue['number']}/comments", {"body": text}
    )
    if streak >= RETURN_AFTER:
        gh.request(
            "PATCH", f"/repos/{repo}/issues/{issue['number']}", {"state": "closed"}
        )


def main() -> int:
    env = os.environ
    result = env.get("RESULT", "")
    if result not in ("success", "failure", "timed_out"):
        print(
            f"Restore acceptance result {result!r} says nothing about main; no report."
        )
        return 0
    report(
        GitHub(env["GITHUB_TOKEN"]),
        env["GITHUB_REPOSITORY"],
        result,
        env["SHA"],
        env["RUN_URL"],
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
