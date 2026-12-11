"""Command line: read the config, collect findings, sync issues, write the summary."""

from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import re
from typing import Any, Dict, List, Optional

from .appstore import asc_findings, asc_token
from .issues import GitHub, sync
from .model import Finding, SourceError
from .play import play_findings


def watcher_finding(source: Dict[str, Any], error: str) -> Finding:
    name = source.get("package") or source.get("bundleId") or source.get("kind")
    redacted = re.sub(r"(Bearer|token=)\s*\S+", r"\1 …", error)
    return Finding(
        fingerprint=f"watch:{source.get('kind')}:{name}",
        platform=source.get("platform", "watch"),
        kind="watcher",
        title=f"Production health watch can't read {source.get('kind')} for {name}",
        summary="This source returned an error, so its crashes and warnings are not being watched.",
        stats=[("Source", str(source.get("kind"))), ("App", str(name))],
        sample=redacted.splitlines()[:20],
        next_steps=list(source.get("setupSteps", [])),
        version=dt.datetime.now(dt.timezone.utc).date().isoformat(),
    )


def collect(
    config: Dict[str, Any], env: Dict[str, str], now: dt.datetime
) -> List[Finding]:
    findings: List[Finding] = []
    for source in config.get("sources", []):
        try:
            if source["kind"] == "play":
                token = env.get("PLAY_REPORTING_ACCESS_TOKEN", "")
                if not token:
                    raise SourceError(
                        "PLAY_REPORTING_ACCESS_TOKEN is empty: the workflow did not get a Play Reporting token."
                    )
                findings += play_findings(source, token, now)
            elif source["kind"] == "app-store-connect":
                key_id, issuer, key = (
                    env.get(n, "")
                    for n in ("ASC_KEY_ID", "ASC_ISSUER_ID", "ASC_PRIVATE_KEY")
                )
                if not (key_id and issuer and key):
                    raise SourceError(
                        "ASC_KEY_ID, ASC_ISSUER_ID or ASC_PRIVATE_KEY is empty in the workflow."
                    )
                findings += asc_findings(source, asc_token(key_id, issuer, key), now)
            else:
                raise SourceError(f"Unknown source kind {source['kind']}")
        except SourceError as error:
            findings.append(watcher_finding(source, str(error)))
    return findings


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--config", required=True)
    parser.add_argument(
        "--dry-run", action="store_true", help="Read sources, write no issues."
    )
    parser.add_argument(
        "--max-new",
        type=int,
        default=10,
        help="New issues opened per run; the rest wait for the next run.",
    )
    args = parser.parse_args(argv)
    with open(args.config, encoding="utf-8") as handle:
        config = json.load(handle)
    now = dt.datetime.now(dt.timezone.utc)
    findings = collect(config, dict(os.environ), now)
    github = GitHub(
        os.environ.get("GITHUB_REPOSITORY", ""),
        os.environ.get("GITHUB_TOKEN", ""),
        args.dry_run,
    )
    sync(findings, github, now, args.max_new)
    summary = [
        f"## Production health watch{' (dry run)' if args.dry_run else ''}",
        "",
        f"{len(findings)} signals.",
    ]
    summary += [f"- {f.platform} {f.kind}: {f.title}" for f in findings]
    summary += [
        "",
        "### Issue changes",
        *([f"- {a}" for a in github.actions] or ["- none"]),
    ]
    text = "\n".join(summary)
    print(text)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as handle:
            handle.write(text + "\n")
    return 0
