"""Count an Android acceptance journey as observed only when each of its classes passed a test."""

import contextlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[3]
SPEC = importlib.util.spec_from_file_location(
    "android_acceptance_record", ROOT / "scripts/ci/android-acceptance-record.py"
)
record = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(record)

MANIFEST = {
    "journeys": [
        {"id": "first-use", "title": "First use", "classes": ["a.B"], "elsewhere": ""},
        {"id": "library", "title": "Library", "classes": ["a.C"], "elsewhere": ""},
        {
            "id": "cloud-sync",
            "title": "Cloud",
            "classes": [],
            "elsewhere": "restore lane",
        },
    ]
}


def write_report(directory, cases, owner="a.B"):
    directory.mkdir(parents=True, exist_ok=True)
    body = "".join(
        f'<testcase classname="{owner}" name="{name}">{child}</testcase>'
        for name, child in cases
    )
    (directory / "TEST-device.xml").write_text(f"<testsuite>{body}</testsuite>")


class AndroidAcceptanceRecordTest(unittest.TestCase):
    def run_record(self, results):
        with tempfile.TemporaryDirectory() as scratch:
            manifest = Path(scratch) / "manifest.json"
            manifest.write_text(json.dumps(MANIFEST))
            output = Path(scratch) / "record.md"
            status = record.main(
                [
                    "--manifest",
                    str(manifest),
                    "--results",
                    str(results),
                    "--commit",
                    "abc123",
                    "--device",
                    "flagshipPhoneApi37",
                    "--run-url",
                    "https://example.invalid/run",
                    "--version-code",
                    "42",
                    "--output",
                    str(output),
                ]
            )
            return (
                status,
                output.read_text(),
                json.loads(output.with_suffix(".json").read_text()),
            )

    def test_all_passing_journeys_are_observed(self):
        with tempfile.TemporaryDirectory() as results:
            write_report(Path(results) / "first-use", [("one", "")])
            write_report(
                Path(results) / "library", [("two", ""), ("wide", "<skipped/>")], "a.C"
            )
            status, text, verdicts = self.run_record(results)
        self.assertEqual(status, 0)
        self.assertEqual(
            verdicts,
            {
                "first-use": "observed",
                "library": "observed",
                "cloud-sync": "other lanes only",
            },
        )
        self.assertIn("Play version code: 42", text)
        self.assertIn("`a.C#wide`", text)

    def test_class_whose_every_test_skipped_leaves_the_journey_incomplete(self):
        with tempfile.TemporaryDirectory() as results:
            write_report(
                Path(results) / "first-use",
                [("one", "<skipped/>"), ("two", "<skipped/>")],
            )
            write_report(Path(results) / "library", [("three", "")], "a.C")
            status, text, verdicts = self.run_record(results)
        self.assertEqual(status, 1)
        self.assertEqual(verdicts["first-use"], "incomplete")
        self.assertIn("## Classes that passed no test", text)

    def test_failures_are_listed_and_missing_results_are_not_run(self):
        with tempfile.TemporaryDirectory() as results:
            write_report(
                Path(results) / "first-use", [("broken", "<failure message='x'/>")]
            )
            status, text, verdicts = self.run_record(results)
        self.assertEqual(status, 1)
        self.assertEqual(
            verdicts,
            {
                "first-use": "failed",
                "library": "not run",
                "cloud-sync": "other lanes only",
            },
        )
        self.assertIn("`a.B#broken`", text)

    def check(self, results, journey):
        with tempfile.TemporaryDirectory() as scratch:
            manifest = Path(scratch) / "manifest.json"
            manifest.write_text(json.dumps(MANIFEST))
            return record.main(
                [
                    "--manifest",
                    str(manifest),
                    "--results",
                    str(results),
                    "--check-journey",
                    journey,
                ]
            )

    def test_journey_check_passes_only_an_observed_journey(self):
        with tempfile.TemporaryDirectory() as results:
            write_report(Path(results) / "first-use", [("one", "")])
            self.assertEqual(self.check(results, "first-use"), 0)
            self.assertEqual(self.check(results, "cloud-sync"), 0)

    def test_journey_check_fails_a_crashed_run_that_gradle_reported_green(self):
        with tempfile.TemporaryDirectory() as results:
            write_report(Path(results) / "first-use", [("one", "")])
            crash = (
                "<failure>Instrumentation run failed due to Process crashed.</failure>"
            )
            (Path(results) / "first-use" / "TEST-crash.xml").write_text(
                f'<testsuite><testcase classname="android-test" name="testRunFailed">{crash}</testcase></testsuite>'
            )
            self.assertEqual(self.check(results, "first-use"), 1)

    def test_journey_check_fails_a_run_with_no_tests(self):
        with tempfile.TemporaryDirectory() as results:
            (Path(results) / "first-use").mkdir()
            (Path(results) / "first-use" / "TEST-device.xml").write_text(
                '<testsuites tests="0" />'
            )
            self.assertEqual(self.check(results, "first-use"), 1)

    def test_journey_check_says_why_a_test_failed(self):
        with tempfile.TemporaryDirectory() as results:
            why = "<failure>java.lang.AssertionError: no entry shown\n\tat a.B.one(B.kt:12)</failure>"
            write_report(Path(results) / "first-use", [("one", why)])
            printed = io.StringIO()
            with contextlib.redirect_stdout(printed):
                self.assertEqual(self.check(results, "first-use"), 1)
        self.assertIn("java.lang.AssertionError: no entry shown", printed.getvalue())
        self.assertIn("at a.B.one(B.kt:12)", printed.getvalue())

    def test_shard_check_allows_partial_classes_and_fails_on_empty_or_failed(self):
        with tempfile.TemporaryDirectory() as scratch:
            manifest = Path(scratch) / "manifest.json"
            manifest.write_text(json.dumps(MANIFEST))
            with tempfile.TemporaryDirectory() as results:
                write_report(
                    Path(results) / "first-use" / "shard-0",
                    [("one", "")],
                    owner="a.Other",
                )
                self.assertEqual(
                    record.main(
                        [
                            "--manifest",
                            str(manifest),
                            "--results",
                            results,
                            "--check-shard",
                            "first-use",
                        ]
                    ),
                    0,
                )
            with tempfile.TemporaryDirectory() as empty_results:
                (Path(empty_results) / "first-use" / "shard-1").mkdir(parents=True)
                self.assertEqual(
                    record.main(
                        [
                            "--manifest",
                            str(manifest),
                            "--results",
                            empty_results,
                            "--check-shard",
                            "first-use",
                        ]
                    ),
                    1,
                )
            with tempfile.TemporaryDirectory() as failed_results:
                write_report(
                    Path(failed_results) / "first-use" / "shard-2",
                    [("broken", "<failure message='boom'/>")],
                )
                self.assertEqual(
                    record.main(
                        [
                            "--manifest",
                            str(manifest),
                            "--results",
                            failed_results,
                            "--check-shard",
                            "first-use",
                        ]
                    ),
                    1,
                )

    def test_manifest_classes_exist_in_the_android_test_sources(self):
        manifest = json.loads(
            (ROOT / "tests/e2e/android-release-journeys.json").read_text()
        )
        sources = ROOT / "app/android-main/src/androidTest/kotlin"
        for journey in manifest["journeys"]:
            self.assertTrue(journey["classes"] or journey["elsewhere"], journey["id"])
            for name in journey["classes"]:
                self.assertTrue(
                    (sources / (name.replace(".", "/") + ".kt")).is_file(), name
                )


if __name__ == "__main__":
    unittest.main()
