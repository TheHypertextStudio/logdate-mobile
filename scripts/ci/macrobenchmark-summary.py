#!/usr/bin/env python3
"""Print a Markdown summary of the macrobenchmark results under a build directory.

Macrobenchmark writes one *-benchmarkData.json per run. Single-value metrics (one number per
iteration, such as a TraceSectionMetric) show their minimum, median and maximum; sampled metrics
(many numbers per iteration, such as FrameTimingMetric) show their percentiles.

With --check it instead fails when no test ran, which the managed-device task reports as success
when the emulator was not ready for the install, and with --require-profile also when no baseline
profile was written.
"""

import json
import sys
from pathlib import Path
from xml.etree import ElementTree


def rows(report):
    """Yield (benchmark, metric, summary) for every metric in one benchmarkData.json document."""
    for benchmark in report.get("benchmarks", []):
        name = f"{benchmark.get('className', '').rsplit('.', 1)[-1]}#{benchmark.get('name', '')}"
        for metric, values in sorted(benchmark.get("metrics", {}).items()):
            summary = ", ".join(f"{key} {values[key]:.1f}" for key in ("minimum", "median", "maximum") if key in values)
            yield name, metric, summary
        for metric, values in sorted(benchmark.get("sampledMetrics", {}).items()):
            summary = ", ".join(f"{key} {values[key]:.1f}" for key in ("P50", "P90", "P95", "P99") if key in values)
            yield name, metric, summary


def summarize(build_dir):
    """Return the Markdown summary for every benchmarkData.json under build_dir."""
    reports = sorted(Path(build_dir).rglob("*benchmarkData.json")) if Path(build_dir).is_dir() else []
    lines = ["### Macrobenchmark results", ""]
    found = False
    for path in reports:
        try:
            report = json.loads(path.read_text())
        except (OSError, ValueError) as error:
            lines.append(f"- Could not read {path.name}: {error}")
            continue
        for name, metric, summary in rows(report):
            if not found:
                lines += ["| Benchmark | Metric | Values (ms unless named) |", "| --- | --- | --- |"]
                found = True
            lines.append(f"| {name} | {metric} | {summary} |")
    if not found:
        lines.append("No benchmark results were written.")
    return "\n".join(lines) + "\n"


def ran_tests(build_dir):
    """Return how many tests the TEST-*.xml reports under build_dir recorded."""
    count = 0
    for path in Path(build_dir).rglob("TEST-*.xml") if Path(build_dir).is_dir() else []:
        try:
            count += int(ElementTree.parse(path).getroot().get("tests", "0"))
        except (OSError, ValueError, ElementTree.ParseError):
            continue
    return count


def check(build_dir, require_profile):
    """Return the problems that mean the benchmark did not really run."""
    problems = []
    if ran_tests(build_dir) == 0:
        problems.append("No benchmark test ran; see the managed device output in the log.")
    if require_profile and not any(Path(build_dir).rglob("*-baseline-prof.txt")):
        problems.append("No baseline profile was written.")
    return problems


def main(argv):
    args = argv[1:]
    checking = "--check" in args
    require_profile = "--require-profile" in args
    paths = [arg for arg in args if not arg.startswith("--")]
    if len(paths) != 1 or (require_profile and not checking):
        print(f"usage: {argv[0]} [--check [--require-profile]] BUILD_DIR", file=sys.stderr)
        return 2
    if not checking:
        sys.stdout.write(summarize(paths[0]))
        return 0
    problems = check(paths[0], require_profile)
    for problem in problems:
        print(f"::error::{problem}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
