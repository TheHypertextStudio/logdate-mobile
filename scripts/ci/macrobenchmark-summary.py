#!/usr/bin/env python3
"""Print a Markdown summary of the macrobenchmark results under a build directory.

Macrobenchmark writes one *-benchmarkData.json per run. Single-value metrics (one number per
iteration, such as a TraceSectionMetric) show their minimum, median and maximum; sampled metrics
(many numbers per iteration, such as FrameTimingMetric) show their percentiles.
"""

import json
from pathlib import Path
import sys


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


def main(argv):
    if len(argv) != 2:
        print(f"usage: {argv[0]} BUILD_DIR", file=sys.stderr)
        return 2
    sys.stdout.write(summarize(argv[1]))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
