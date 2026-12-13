"""GitHub issues: one issue per fingerprint, refreshed, commented on and reopened."""

from __future__ import annotations

import datetime as dt
import json
from typing import Any, Callable, Dict, Iterable, List

from .model import (
    FIXED_IN,
    GITHUB_API,
    LABEL,
    MARKER,
    QUIET_KINDS,
    STATE,
    UNTRIAGED,
    Finding,
    SourceError,
    _newer,
    http,
)


def render(finding: Finding, state: Dict[str, Any]) -> str:
    lines = [
        f"<!-- prod-health:v1 fingerprint={finding.fingerprint} -->",
        f"**{finding.platform} · {finding.kind}** · {finding.summary}",
        "",
        "| " + " | ".join(k for k, _ in finding.stats) + " |",
        "|" + "---|" * len(finding.stats),
        "| " + " | ".join(v.replace("|", "\\|") for _, v in finding.stats) + " |",
        "",
    ]
    if finding.link:
        lines += [f"[Open in the store console]({finding.link})", ""]
    if finding.sample:
        lines += ["### Redacted sample", "", "```", *finding.sample, "```", ""]
    lines += ["### For the agent that picks this up", ""]
    defaults = [
        "Read docs/production-health.md in product-standards for the triage contract.",
        "Find the root cause, write a failing test, fix it and link the pull request here (`Fixes #N`).",
        "Remove `untriaged` when you start. Closing the issue is the fix's job; a regression reopens it.",
    ]
    lines += [f"{i}. {step}" for i, step in enumerate(finding.next_steps + defaults, 1)]
    lines += [
        "",
        f"_Updated by the production health watch at {state.get('updated', '')}._",
        f"<!-- prod-health:state {json.dumps(state, sort_keys=True)} -->",
    ]
    return "\n".join(lines)


class GitHub:
    def __init__(
        self, repository: str, token: str, dry_run: bool, call: Callable = http
    ) -> None:
        self.base = f"{GITHUB_API}/repos/{repository}"
        self.token = token
        self.dry_run = dry_run
        self.call = call
        self.actions: List[str] = []
        self.headers = {
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
        }

    def _request(self, method: str, path: str, body: Any = None) -> Any:
        return self.call(method, f"{self.base}{path}", self.token, body, self.headers)

    def existing(self) -> Dict[str, Dict[str, Any]]:
        found: Dict[str, Dict[str, Any]] = {}
        page = 1
        while True:
            batch = self._request(
                "GET", f"/issues?labels={LABEL}&state=all&per_page=100&page={page}"
            )
            for issue in batch:
                match = MARKER.search(issue.get("body") or "")
                if match and "pull_request" not in issue:
                    # Keep the newest issue for a fingerprint if a duplicate slipped in.
                    found.setdefault(match.group(1), issue)
            if len(batch) < 100:
                return found
            page += 1

    def ensure_labels(self, names: Iterable[str]) -> None:
        if self.dry_run:
            return
        for name in names:
            try:
                self._request(
                    "POST",
                    "/labels",
                    {"name": name, "color": "b60205" if name == LABEL else "ededed"},
                )
            except SourceError as error:
                if "HTTP 422" not in str(error):
                    raise

    def write(self, method: str, path: str, body: Any, note: str) -> Any:
        self.actions.append(note)
        if self.dry_run:
            return {"number": 0}
        return self._request(method, path, body)

    def fixed_in(self, number: int, issue_body: str, old_state: Dict[str, Any]) -> str:
        """Newest version declared as fixing a closed issue in its state, body, or comments."""
        candidates: List[str] = []
        if isinstance(old_state.get("fixed_in"), str) and old_state["fixed_in"]:
            candidates.append(old_state["fixed_in"])
        candidates.extend(FIXED_IN.findall(issue_body))
        page = 1
        while True:
            batch = self._request(
                "GET", f"/issues/{number}/comments?per_page=100&page={page}"
            )
            for comment in batch:
                candidates.extend(FIXED_IN.findall(comment.get("body") or ""))
            if len(batch) < 100:
                break
            page += 1
        best = ""
        for candidate in candidates:
            if _newer(candidate, best):
                best = candidate
        return best


def sync(
    findings: List[Finding], github: GitHub, now: dt.datetime, max_new: int
) -> None:
    existing = github.existing()
    labels_needed = (
        {LABEL, UNTRIAGED} | {f.platform for f in findings} | {f.kind for f in findings}
    )
    github.ensure_labels(sorted(labels_needed))
    stamp = now.strftime("%Y-%m-%d %H:%M UTC")
    created = 0
    for finding in findings:
        issue = existing.get(finding.fingerprint)
        old_state: Dict[str, Any] = {}
        if issue:
            match = STATE.search(issue.get("body") or "")
            old_state = json.loads(match.group(1)) if match else {}
        version_changed = _newer(finding.version, old_state.get("version", ""))
        if (
            finding.sample_loader
            and not finding.sample
            and (
                not issue
                or version_changed
                or "### Redacted sample" not in (issue.get("body") or "")
            )
        ):
            try:
                finding.sample = finding.sample_loader()
            except SourceError as error:
                github.actions.append(f"no sample ({error}): {finding.title}")
                finding.sample = []
        if not finding.sample and issue:
            body = issue.get("body") or ""
            if "### Redacted sample" in body:
                finding.sample = (
                    body.split("### Redacted sample", 1)[1]
                    .split("```")[1]
                    .strip("\n")
                    .splitlines()
                )
        state = {
            "version": finding.version
            if version_changed or not issue
            else old_state.get("version", finding.version),
            "updated": stamp,
        }
        body = render(finding, state)
        labels = [LABEL, finding.platform, finding.kind]
        if not issue:
            if created >= max_new:
                github.actions.append(f"held (new-issue cap): {finding.title}")
                continue
            created += 1
            github.write(
                "POST",
                "/issues",
                {"title": finding.title, "body": body, "labels": labels + [UNTRIAGED]},
                f"open: {finding.title}",
            )
            continue
        number = issue["number"]
        if issue.get("state") == "closed":
            if version_changed:
                floor = github.fixed_in(number, issue.get("body") or "", old_state)
                # Stay closed for delayed reports from builds older than the version carrying the fix.
                if floor and _newer(floor, finding.version):
                    continue
                github.write(
                    "PATCH",
                    f"/issues/{number}",
                    {"state": "open", "body": body},
                    f"reopen #{number}: {finding.title}",
                )
                github.write(
                    "POST",
                    f"/issues/{number}/labels",
                    {"labels": [UNTRIAGED]},
                    f"label #{number} untriaged",
                )
                github.write(
                    "POST",
                    f"/issues/{number}/comments",
                    {
                        "body": f"Seen again in version {finding.version} after this was closed, so it is reopened as a regression."
                    },
                    f"comment #{number}: regression",
                )
            continue
        # A newer version is written back even when nothing visible changed, so it is
        # compared against on the next run instead of counting as new again.
        if (
            version_changed
            or body.split("_Updated by", 1)[0]
            != (issue.get("body") or "").split("_Updated by", 1)[0]
        ):
            github.write(
                "PATCH",
                f"/issues/{number}",
                {"body": body},
                f"refresh #{number}: {finding.title}",
            )
        if (
            version_changed
            and old_state.get("version")
            and finding.kind not in QUIET_KINDS
        ):
            github.write(
                "POST",
                f"/issues/{number}/comments",
                {"body": f"Now also seen in version {finding.version}."},
                f"comment #{number}: new version",
            )
