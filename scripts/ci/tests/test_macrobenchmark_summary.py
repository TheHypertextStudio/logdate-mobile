import importlib.util
import json
import pathlib
import tempfile
import unittest

spec = importlib.util.spec_from_file_location(
    "summary", pathlib.Path(__file__).resolve().parents[1] / "macrobenchmark-summary.py"
)
summary = importlib.util.module_from_spec(spec)
spec.loader.exec_module(summary)

REPORT = {
    "benchmarks": [
        {
            "className": "app.logdate.benchmark.phone.HomeAfterEditorBenchmark",
            "name": "firstHomeFrameAfterEditor",
            "metrics": {"longestFrameMs": {"minimum": 410.0, "median": 512.25, "maximum": 730.5}},
            "sampledMetrics": {"frameDurationCpuMs": {"P50": 8.0, "P90": 30.5, "P95": 60.0, "P99": 400.0}},
        }
    ]
}


class MacrobenchmarkSummaryTest(unittest.TestCase):
    def test_lists_single_value_and_sampled_metrics(self):
        with tempfile.TemporaryDirectory() as directory:
            nested = pathlib.Path(directory, "outputs", "device")
            nested.mkdir(parents=True)
            (nested / "app.logdate.benchmark.phone-benchmarkData.json").write_text(json.dumps(REPORT))
            text = summary.summarize(directory)
        self.assertIn(
            "| HomeAfterEditorBenchmark#firstHomeFrameAfterEditor | longestFrameMs | minimum 410.0, median 512.2, maximum 730.5 |",
            text,
        )
        self.assertIn("| frameDurationCpuMs | P50 8.0, P90 30.5, P95 60.0, P99 400.0 |", text)

    def test_says_when_nothing_ran(self):
        with tempfile.TemporaryDirectory() as directory:
            self.assertIn("No benchmark results were written.", summary.summarize(directory))

    def test_reports_unreadable_files_without_failing(self):
        with tempfile.TemporaryDirectory() as directory:
            pathlib.Path(directory, "broken-benchmarkData.json").write_text("{")
            text = summary.summarize(directory)
        self.assertIn("Could not read broken-benchmarkData.json", text)

    def test_check_fails_when_no_test_ran(self):
        with tempfile.TemporaryDirectory() as directory:
            nested = pathlib.Path(directory, "device")
            nested.mkdir()
            (nested / "TEST-device.xml").write_text('<testsuites tests="0" failures="0" />')
            self.assertEqual(
                ["No benchmark test ran; see the managed device output in the log."],
                summary.check(directory, require_profile=False),
            )

    def test_check_passes_when_tests_ran(self):
        with tempfile.TemporaryDirectory() as directory:
            pathlib.Path(directory, "TEST-device.xml").write_text('<testsuites tests="2" failures="0" />')
            self.assertEqual([], summary.check(directory, require_profile=False))

    def test_check_requires_a_profile_when_asked(self):
        with tempfile.TemporaryDirectory() as directory:
            pathlib.Path(directory, "TEST-device.xml").write_text('<testsuites tests="1" failures="0" />')
            self.assertEqual(["No baseline profile was written."], summary.check(directory, require_profile=True))
            pathlib.Path(directory, "PhoneBaselineProfileGenerator_openHome-baseline-prof.txt").write_text("Lapp/Main;\n")
            self.assertEqual([], summary.check(directory, require_profile=True))


if __name__ == "__main__":
    unittest.main()
