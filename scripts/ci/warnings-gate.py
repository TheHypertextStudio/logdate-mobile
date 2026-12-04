#!/usr/bin/env python3
"""Fail the workflow run when any of its jobs left a warning annotation that nobody has allowed.

The Studio CI standard (logdate-web docs/ci.md, "Warnings fail CI") treats a warning from code,
build scripts or workflows this repository owns as a failure. Toolchains already fail on their own
warnings. This catches the rest, which only reach GitHub as annotations: Actions runtime
deprecations, `::warning::` lines from scripts and problem matchers.

It runs as the last step of the `required` job. It lists the jobs of this run attempt, skips its
own job, reads each job's annotations and fails when one has the `warning` level and no entry in
`.github/ci-warnings-allowlist.json` matches it. Notices are information and failures already fail
their job, so both are ignored.

An allowlist entry is only for a third-party warning this repository can't fix:

    {"entries": [{"job": "<regex on the job name, optional>",
                  "message": "<regex on the annotation's title and message>",
                  "reason": "why it can't be fixed here",
                  "issue": "https://... where the fix is tracked",
                  "expires": "YYYY-MM-DD, at most 90 days out"}]}

A malformed or expired entry fails the gate, and an entry nothing matched prints a notice so it
gets removed. It needs the job's GITHUB_TOKEN with `actions: read` and `checks: read`.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

API = "https://api.github.com"
ALLOWLIST = ".github/ci-warnings-allowlist.json"
MAX_EXPIRY_DAYS = 90
PER_PAGE = 100
ATTEMPTS = 4
ENTRY_KEYS = {"job", "message", "reason", "issue", "expires"}
TITLE = "Warnings gate"


class GateError(Exception):
    """The gate couldn't finish its check; the message says why."""


class Entry:
    def __init__(
        self, index: int, job: re.Pattern | None, message: re.Pattern, raw: dict
    ):
        self.index = index
        self.job = job
        self.message = message
        self.raw = raw
        self.used = False

    def matches(self, job_name: str, text: str) -> bool:
        if self.job is not None and not self.job.search(job_name):
            return False
        return bool(self.message.search(text))

    def describe(self) -> str:
        return (
            f"entry {self.index} ({self.raw.get('message')!r}, {self.raw.get('issue')})"
        )


def escape_data(value: str) -> str:
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def escape_property(value: str) -> str:
    return escape_data(value).replace(":", "%3A").replace(",", "%2C")


def command(
    level: str, message: str, title: str = TITLE, file: str = "", line: int = 0
) -> str:
    properties = [f"title={escape_property(title)}"]
    if file:
        properties.append(f"file={escape_property(file)}")
        if line:
            properties.append(f"line={line}")
    return f"::{level} {','.join(properties)}::{escape_data(message)}"


def parse_allowlist(text: str | None, today: dt.date) -> tuple[list[Entry], list[str]]:
    """Returns the usable entries and a problem for each entry that is malformed or expired."""
    if text is None:
        return [], []
    try:
        document = json.loads(text)
    except ValueError as error:
        return [], [f"{ALLOWLIST} isn't valid JSON: {error}"]
    if not isinstance(document, dict) or not isinstance(document.get("entries"), list):
        return [], [f'{ALLOWLIST} must be an object with an "entries" list']
    if set(document) - {"entries"}:
        return [], [
            f'{ALLOWLIST} has keys other than "entries": {", ".join(sorted(set(document) - {"entries"}))}'
        ]

    entries: list[Entry] = []
    problems: list[str] = []
    latest = today + dt.timedelta(days=MAX_EXPIRY_DAYS)
    for index, raw in enumerate(document["entries"]):
        where = f"{ALLOWLIST} entry {index}"
        if not isinstance(raw, dict):
            problems.append(f"{where} isn't an object")
            continue
        unknown = set(raw) - ENTRY_KEYS
        if unknown:
            problems.append(f"{where} has unknown keys: {', '.join(sorted(unknown))}")
            continue
        missing = [
            key
            for key in ("message", "reason", "issue", "expires")
            if not str(raw.get(key) or "").strip()
        ]
        if missing:
            problems.append(f"{where} needs {', '.join(missing)}")
            continue
        if not all(isinstance(raw[key], str) for key in raw):
            problems.append(f"{where} must hold only strings")
            continue
        if not raw["issue"].startswith("https://"):
            problems.append(
                f"{where} needs an https:// issue link, not {raw['issue']!r}"
            )
            continue
        try:
            expires = dt.date.fromisoformat(raw["expires"])
        except ValueError:
            problems.append(
                f"{where} needs expires as YYYY-MM-DD, not {raw['expires']!r}"
            )
            continue
        if expires < today:
            problems.append(
                f"{where} expired on {expires}; fix the warning or renew it with its issue ({raw['issue']})"
            )
            continue
        if expires > latest:
            problems.append(
                f"{where} expires {expires}, more than {MAX_EXPIRY_DAYS} days out; use {latest} or sooner"
            )
            continue
        try:
            job = re.compile(raw["job"]) if raw.get("job") else None
            message = re.compile(raw["message"])
        except re.error as error:
            problems.append(f"{where} has an invalid regular expression: {error}")
            continue
        entries.append(Entry(index, job, message, raw))
    return entries, problems


def annotation_text(annotation: dict) -> str:
    title = (annotation.get("title") or "").strip()
    message = (annotation.get("message") or "").strip()
    return f"{title} {message}".strip()


def classify(
    jobs_with_annotations: list[tuple[dict, list[dict]]], entries: list[Entry]
) -> list[tuple[dict, dict]]:
    """Returns each warning annotation no entry allows, as (job, annotation), and marks used entries."""
    offending = []
    for job, found in jobs_with_annotations:
        name = job.get("name") or str(job.get("id"))
        for annotation in found:
            if annotation.get("annotation_level") != "warning":
                continue
            text = annotation_text(annotation)
            matched = [entry for entry in entries if entry.matches(name, text)]
            for entry in matched:
                entry.used = True
            if not matched:
                offending.append((job, annotation))
    return offending


def location(annotation: dict) -> str:
    path = annotation.get("path") or ""
    line = annotation.get("start_line") or 0
    if path and line:
        return f"{path}:{line}"
    return path


class GitHub:
    def __init__(self, api: str, token: str, sleep=time.sleep):
        self.api = api.rstrip("/")
        self.token = token
        self.sleep = sleep

    def get(self, path: str, needs: str):
        url = f"{self.api}{path}"
        request = urllib.request.Request(
            url,
            headers={
                "Authorization": f"Bearer {self.token}",
                "Accept": "application/vnd.github+json",
                "X-GitHub-Api-Version": "2022-11-28",
                "User-Agent": "studio-warnings-gate",
            },
        )
        for attempt in range(1, ATTEMPTS + 1):
            try:
                with urllib.request.urlopen(request, timeout=30) as response:
                    return json.loads(response.read())
            except urllib.error.HTTPError as error:
                body = error.read().decode("utf-8", "replace")
                retry = (
                    error.code >= 500
                    or error.code == 429
                    or (error.code == 403 and is_rate_limited(error, body))
                )
                if retry and attempt < ATTEMPTS:
                    self.sleep(backoff(error, attempt))
                    continue
                if error.code == 401:
                    raise GateError(
                        f"GitHub rejected GITHUB_TOKEN (401) for {path}; pass the job's github.token"
                    ) from None
                if error.code in (403, 404) and not retry:
                    raise GateError(
                        f"GitHub answered {error.code} for {path}. The job's token needs the `{needs}` permission "
                        f"(permissions: {{ actions: read, checks: read, contents: read }})"
                    ) from None
                raise GateError(
                    f"GitHub answered {error.code} for {path} after {attempt} tries: {body[:200]}"
                ) from None
            except (urllib.error.URLError, TimeoutError) as error:
                if attempt < ATTEMPTS:
                    self.sleep(2**attempt)
                    continue
                raise GateError(
                    f"Couldn't reach GitHub for {path} after {attempt} tries: {error}"
                ) from None
        raise GateError(f"Couldn't read {path}")

    def jobs(self, repository: str, run_id: str, attempt: str) -> list[dict]:
        jobs: list[dict] = []
        page = 1
        while True:
            listing = self.get(
                f"/repos/{repository}/actions/runs/{run_id}/attempts/{attempt}/jobs?per_page={PER_PAGE}&page={page}",
                "actions: read",
            )
            batch = listing.get("jobs") or []
            jobs.extend(batch)
            if (
                not batch
                or len(batch) < PER_PAGE
                or len(jobs) >= int(listing.get("total_count") or 0)
            ):
                return jobs
            page += 1

    def annotations(self, repository: str, check_run_id: int) -> list[dict]:
        found: list[dict] = []
        page = 1
        while True:
            batch = self.get(
                f"/repos/{repository}/check-runs/{check_run_id}/annotations?per_page={PER_PAGE}&page={page}",
                "checks: read",
            )
            found.extend(batch or [])
            if not batch or len(batch) < PER_PAGE:
                return found
            page += 1


def is_rate_limited(error: urllib.error.HTTPError, body: str) -> bool:
    headers = error.headers or {}
    return (
        "rate limit" in body.lower()
        or headers.get("Retry-After") is not None
        or headers.get("X-RateLimit-Remaining") == "0"
    )


def backoff(error: urllib.error.HTTPError, attempt: int) -> float:
    headers = error.headers or {}
    retry_after = headers.get("Retry-After")
    if retry_after and retry_after.isdigit():
        return min(int(retry_after), 60)
    return min(2**attempt * 2, 60)


def run(
    *,
    github: GitHub,
    repository: str,
    run_id: str,
    attempt: str,
    own_job: str,
    allowlist_text: str | None,
    today: dt.date,
    out=None,
) -> tuple[int, list[str]]:
    """Checks the run and returns (exit code, summary lines)."""
    out = out or print
    entries, problems = parse_allowlist(allowlist_text, today)
    for problem in problems:
        out(command("error", problem, title="Warnings allowlist", file=ALLOWLIST))

    try:
        jobs = [
            job
            for job in github.jobs(repository, run_id, attempt)
            if job.get("name") != own_job
        ]
        pairs = [(job, github.annotations(repository, job["id"])) for job in jobs]
    except GateError as error:
        out(
            command(
                "error",
                f"{error}. The warnings gate can't tell whether this run is clean, so it fails.",
            )
        )
        return 1, [f"The warnings gate couldn't read this run: {error}."]

    offending = classify(pairs, entries)
    summary = []
    for job, annotation in offending:
        text = annotation_text(annotation)
        where = location(annotation)
        detail = (
            f"{job.get('name')}: {where} {text}"
            if where
            else f"{job.get('name')}: {text}"
        )
        path = annotation.get("path") or ""
        out(
            command(
                "error",
                detail,
                file="" if path in ("", ".github") else path,
                line=annotation.get("start_line") or 0,
            )
        )
        summary.append(f"- **{job.get('name')}**: `{where or 'run'}` {text}")

    allowed = sum(1 for entry in entries if entry.used)
    for entry in entries:
        if not entry.used:
            out(
                command(
                    "notice",
                    f"Nothing matched {entry.describe()}; remove it.",
                    title="Unused warnings allowlist entry",
                    file=ALLOWLIST,
                )
            )

    count = sum(
        1
        for _job, found in pairs
        for a in found
        if a.get("annotation_level") == "warning"
    )
    if offending:
        verdict = f"{len(offending)} warning(s) fail CI. Fix each one, or allowlist it only if it is third-party."
    else:
        verdict = f"No unowned warnings in {len(jobs)} job(s): {count} warning(s), {allowed} allowlist entries used."
    out(verdict)
    lines = ["### Warnings gate", "", verdict]
    if summary:
        lines.append("")
        lines.extend(summary)
    if problems:
        lines.append("")
        lines.append(f"`{ALLOWLIST}` has {len(problems)} problem(s):")
        lines.extend(f"- {problem}" for problem in problems)
    return (1 if offending or problems else 0), lines


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--allowlist", default=ALLOWLIST)
    parser.add_argument(
        "--own-job",
        default=os.environ.get("GITHUB_JOB", ""),
        help="the job name to skip",
    )
    args = parser.parse_args()

    missing = [
        name
        for name in ("GITHUB_REPOSITORY", "GITHUB_RUN_ID", "GITHUB_TOKEN")
        if not os.environ.get(name)
    ]
    if missing:
        print(command("error", f"The warnings gate needs {', '.join(missing)}."))
        return 1
    try:
        with open(args.allowlist, encoding="utf-8") as handle:
            allowlist_text = handle.read()
    except FileNotFoundError:
        allowlist_text = None

    code, lines = run(
        github=GitHub(
            os.environ.get("GITHUB_API_URL") or API, os.environ["GITHUB_TOKEN"]
        ),
        repository=os.environ["GITHUB_REPOSITORY"],
        run_id=os.environ["GITHUB_RUN_ID"],
        attempt=os.environ.get("GITHUB_RUN_ATTEMPT") or "1",
        own_job=args.own_job,
        allowlist_text=allowlist_text,
        today=dt.datetime.now(dt.timezone.utc).date(),
    )
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as handle:
            handle.write("\n".join(lines) + "\n")
    return code


if __name__ == "__main__":
    sys.exit(main())
