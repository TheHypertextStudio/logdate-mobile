#!/usr/bin/env python3
"""Write the Android acceptance record from managed-device JUnit results.

Each journey's results live in RESULTS/<journey id>/ as the TEST-*.xml files a managed-device run
writes. A journey counts as observed only when nothing failed and every class mapped to it passed
at least one test. Tests that skip on this device's size are listed but allowed; a class whose
every test skipped did not exercise the journey, which docs/RELEASE.md says blocks promotion.
"""

import argparse
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

OBSERVED = "observed"
FAILED = "failed"
INCOMPLETE = "incomplete"
NOT_RUN = "not run"
ELSEWHERE = "other lanes only"

# Enough of a failure to act on from the job log, without downloading the results.
REASON_LINES = 15
REASON_WIDTH = 400


def tally(directory):
    """Count each class's passed, failed and skipped test cases under one journey's results."""
    classes = {}
    failures, skips = [], []
    reports = (
        sorted(Path(directory).rglob("TEST-*.xml")) if Path(directory).is_dir() else []
    )
    for report in reports:
        for case in ET.parse(report).getroot().iter("testcase"):
            owner = case.get("classname", "")
            counts = classes.setdefault(owner, {"passed": 0, "failed": 0, "skipped": 0})
            name = f"{owner}#{case.get('name', '')}"
            if case.find("failure") is not None or case.find("error") is not None:
                counts["failed"] += 1
                failures.append(name)
            elif case.find("skipped") is not None:
                counts["skipped"] += 1
                skips.append(name)
            else:
                counts["passed"] += 1
    return classes, failures, skips


def reasons(directory):
    """The opening lines of each failure under one journey's results, by test name."""
    found = {}
    reports = (
        sorted(Path(directory).rglob("TEST-*.xml")) if Path(directory).is_dir() else []
    )
    for report in reports:
        for case in ET.parse(report).getroot().iter("testcase"):
            failure = case.find("failure")
            if failure is None:
                failure = case.find("error")
            if failure is None:
                continue
            text = (failure.text or failure.get("message") or "").strip()
            lines = [
                line.strip()[:REASON_WIDTH]
                for line in text.splitlines()
                if line.strip()
            ]
            found[f"{case.get('classname', '')}#{case.get('name', '')}"] = lines[
                :REASON_LINES
            ]
    return found


def verdict(expected, classes):
    if not expected:
        return ELSEWHERE
    if not classes:
        return NOT_RUN
    if any(counts["failed"] for counts in classes.values()):
        return FAILED
    if any(classes.get(name, {}).get("passed", 0) == 0 for name in expected):
        return INCOMPLETE
    return OBSERVED


def total(classes, key):
    return sum(counts[key] for counts in classes.values())


def record(manifest, results, commit, device, run_url, version_code):
    lines = [
        "# Android acceptance record",
        "",
        f"- Commit: `{commit}`",
        f"- Play version code: {version_code or 'not given'}",
        f"- Device: Gradle Managed Device `{device}`",
        f"- Run: {run_url}",
        "",
        "| Journey | Result | Passed | Failed | Skipped | Covered elsewhere |",
        "| ------- | ------ | -----: | -----: | ------: | ----------------- |",
    ]
    verdicts = {}
    failing, skipped, idle = [], [], []
    for journey in manifest["journeys"]:
        classes, failures, skips = tally(Path(results) / journey["id"])
        verdicts[journey["id"]] = verdict(journey["classes"], classes)
        failing.extend(failures)
        skipped.extend(skips)
        idle.extend(
            name
            for name in journey["classes"]
            if classes and classes.get(name, {}).get("passed", 0) == 0
        )
        lines.append(
            f"| {journey['title']} | {verdicts[journey['id']]} | {total(classes, 'passed')} | "
            f"{total(classes, 'failed')} | {total(classes, 'skipped')} | {journey.get('elsewhere') or ''} |"
        )
    if failing:
        lines += ["", "## Failed tests", ""] + [f"- `{name}`" for name in failing]
    if idle:
        lines += ["", "## Classes that passed no test", ""] + [
            f"- `{name}`" for name in dict.fromkeys(idle)
        ]
    if skipped:
        lines += ["", "## Skipped tests", ""] + [f"- `{name}`" for name in skipped]
    lines += [
        "",
        "These runs use the debug build of the same commit on a managed emulator. The Play-installed",
        "artifact and the physical-device pass in docs/RELEASE.md need their own evidence.",
    ]
    return "\n".join(lines) + "\n", verdicts


def check_journey(manifest, results, journey_id):
    """Print one journey's verdict and whether its job should pass.

    Gradle reports success when the instrumentation process crashes partway or when no test ran,
    so the journey job checks its own results the same way the record does.
    """
    journey = next(
        (item for item in manifest["journeys"] if item["id"] == journey_id), None
    )
    if journey is None:
        print(f"No journey '{journey_id}' in the manifest.", file=sys.stderr)
        return 1
    classes, failures, _ = tally(Path(results) / journey_id)
    result = verdict(journey["classes"], classes)
    print(
        f"{journey['title']}: {result} ({total(classes, 'passed')} passed, {total(classes, 'failed')} failed)"
    )
    why = reasons(Path(results) / journey_id)
    for name in failures:
        print(f"  failed: {name}")
        for line in why.get(name, []):
            print(f"    {line}")
    for name in journey["classes"]:
        if classes.get(name, {}).get("passed", 0) == 0:
            print(f"  passed no test: {name}")
    return 0 if result in (OBSERVED, ELSEWHERE) else 1


def check_shard(manifest, results, journey_id):
    """Fail one shard only on failures, crashes or zero tests.

    Sharding distributes test classes across runners, so a single shard may not run every class
    named in the manifest. The combined check verifies full class coverage after all shards finish.
    """
    journey = next(
        (item for item in manifest["journeys"] if item["id"] == journey_id), None
    )
    if journey is None:
        print(f"No journey '{journey_id}' in the manifest.", file=sys.stderr)
        return 1
    classes, failures, _ = tally(Path(results) / journey_id)
    passed = total(classes, "passed")
    failed = total(classes, "failed")
    print(f"{journey['title']} shard: {passed} passed, {failed} failed")
    why = reasons(Path(results) / journey_id)
    for name in failures:
        print(f"  failed: {name}")
        for line in why.get(name, []):
            print(f"    {line}")
    if failed > 0 or (passed == 0 and total(classes, "skipped") == 0):
        return 1
    return 0


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True)
    parser.add_argument("--results", required=True)
    parser.add_argument(
        "--check-journey", help="check one journey's results and write no record"
    )
    parser.add_argument(
        "--check-shard",
        help="check one shard's results for failures, crashes or zero tests",
    )
    parser.add_argument("--commit")
    parser.add_argument("--device")
    parser.add_argument("--run-url")
    parser.add_argument("--version-code", default="")
    parser.add_argument("--output")
    args = parser.parse_args(argv)
    manifest = json.loads(Path(args.manifest).read_text())
    if args.check_shard:
        return check_shard(manifest, args.results, args.check_shard)
    if args.check_journey:
        return check_journey(manifest, args.results, args.check_journey)
    missing = [
        flag
        for flag in ("commit", "device", "run_url", "output")
        if not getattr(args, flag)
    ]
    if missing:
        parser.error(
            "the record needs "
            + ", ".join("--" + flag.replace("_", "-") for flag in missing)
        )
    text, verdicts = record(
        manifest,
        args.results,
        args.commit,
        args.device,
        args.run_url,
        args.version_code,
    )
    Path(args.output).write_text(text)
    Path(args.output).with_suffix(".json").write_text(
        json.dumps(verdicts, indent=2) + "\n"
    )
    return (
        0 if all(value in (OBSERVED, ELSEWHERE) for value in verdicts.values()) else 1
    )


if __name__ == "__main__":
    sys.exit(main())
