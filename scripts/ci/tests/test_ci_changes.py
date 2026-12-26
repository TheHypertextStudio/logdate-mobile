import importlib.util
import json
import pathlib
import re
import subprocess
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
spec = importlib.util.spec_from_file_location("changes", ROOT / "scripts/ci/ci-changes.py")
changes = importlib.util.module_from_spec(spec)
spec.loader.exec_module(changes)

PRODUCT_FILE = "client/sync/src/commonMain/kotlin/app/logdate/client/sync/SyncManager.kt"
HARNESS_FILE = "tests/e2e/native-d2d-acceptance.py"


class GlobTest(unittest.TestCase):
    def test_double_star_matches_any_depth_including_none(self):
        pattern = changes.glob_regex("app/android-main/src/androidTest/**/NativeJournalFixture.kt")
        self.assertTrue(pattern.match("app/android-main/src/androidTest/NativeJournalFixture.kt"))
        self.assertTrue(pattern.match("app/android-main/src/androidTest/kotlin/a/b/NativeJournalFixture.kt"))

    def test_single_star_stays_within_one_directory(self):
        pattern = changes.glob_regex("tests/e2e/managed-native-*.py")
        self.assertTrue(pattern.match("tests/e2e/managed-native-restore-acceptance.py"))
        self.assertFalse(pattern.match("tests/e2e/sub/managed-native-restore-acceptance.py"))

    def test_trailing_double_star_matches_everything_below(self):
        self.assertTrue(changes.glob_regex("client/**").match(PRODUCT_FILE))
        self.assertFalse(changes.glob_regex("client/**").match("clientele/x.kt"))


class DecideTest(unittest.TestCase):
    def test_a_product_pull_request_runs_every_check_but_the_release_build(self):
        self.assertEqual(
            changes.decide("pull_request", [PRODUCT_FILE]),
            {"code": True, "tests": True, "release": False, "device": False, "harness": False},
        )

    def test_a_pull_request_that_can_break_only_a_release_runs_the_release_build(self):
        for path in (
            "app/android-main/proguard-rules.pro",
            "gradle/libs.versions.toml",
            "build-logic/src/main/kotlin/app/logdate/Plugin.kt",
        ):
            with self.subTest(path=path):
                self.assertTrue(changes.decide("pull_request", [path])["release"])

    def test_a_pull_request_that_edits_the_harness_is_marked_for_the_restore_workflow(self):
        self.assertTrue(changes.decide("pull_request", [HARNESS_FILE])["harness"])
        self.assertTrue(
            changes.decide("pull_request", [".github/workflows/native-restore-acceptance.yml"])["harness"]
        )

    def test_the_merge_queue_builds_without_running_the_tests_again(self):
        for files in ([PRODUCT_FILE], ["gradle/libs.versions.toml"], ["docs/ci.md"], None):
            with self.subTest(files=files):
                decision = changes.decide("merge_group", files)
                self.assertTrue(decision["code"])
                self.assertFalse(decision["tests"])
                self.assertFalse(decision["release"])

    def test_the_merge_queue_skips_the_build_when_the_same_files_already_passed(self):
        decision = changes.decide("merge_group", [PRODUCT_FILE], tested=True)
        self.assertFalse(decision["code"] or decision["tests"] or decision["release"])

    def test_only_the_merge_queue_trusts_an_earlier_run(self):
        for event in ("pull_request", "push"):
            with self.subTest(event=event):
                self.assertTrue(changes.decide(event, [PRODUCT_FILE], tested=True)["tests"])

    def test_the_merge_queue_opens_the_app_even_when_the_same_files_already_passed(self):
        for tested in (False, True):
            with self.subTest(tested=tested):
                self.assertTrue(changes.decide("merge_group", [PRODUCT_FILE], tested)["device"])
        self.assertTrue(changes.decide("merge_group", None)["device"])

    def test_the_phone_test_is_skipped_only_when_no_file_can_affect_the_app(self):
        outside = ["docs/ci.md", "client/ui/README.md", "server/src/main/kotlin/Server.kt", "app/wear/build.gradle.kts"]
        self.assertFalse(changes.decide("merge_group", outside)["device"])
        self.assertTrue(changes.decide("merge_group", [*outside, "gradle/libs.versions.toml"])["device"])

    def test_the_phone_test_runs_only_in_the_merge_queue(self):
        for event in ("pull_request", "push"):
            with self.subTest(event=event):
                self.assertFalse(changes.decide(event, [PRODUCT_FILE])["device"])

    def test_the_merge_queue_has_journeys_to_run(self):
        manifest = json.loads((ROOT / "tests/e2e/android-release-journeys.json").read_text())
        queued = [journey for journey in manifest["journeys"] if journey.get("queue")]
        self.assertTrue(queued and all(journey["classes"] for journey in queued))

    def test_main_runs_every_check(self):
        for files in ([PRODUCT_FILE], ["docs/ci.md"], None):
            with self.subTest(files=files):
                decision = changes.decide("push", files)
                self.assertTrue(decision["code"] and decision["tests"] and decision["release"])

    def test_a_pull_request_whose_files_are_unknown_runs_everything_but_the_phone_test(self):
        decision = changes.decide("pull_request", None)
        self.assertFalse(decision.pop("device"))
        self.assertTrue(all(decision.values()))

    def test_a_docs_only_pull_request_skips_everything(self):
        self.assertEqual(
            changes.decide("pull_request", ["docs/ci.md", "README.md"]),
            {"code": False, "tests": False, "release": False, "device": False, "harness": False},
        )

    def test_every_release_path_matches_a_file(self):
        files = tracked_files()
        for glob in changes.RELEASE_ONLY:
            with self.subTest(glob=glob):
                self.assertTrue(changes.matches(files, [changes.glob_regex(glob)]))


class AlreadyTestedTest(unittest.TestCase):
    RUN = {"event": "pull_request", "path": ".github/workflows/ci.yml"}

    def passed(self, run=None, **artifact):
        source = {"id": 7, "repository_id": 1, "head_repository_id": 1}
        source.update(artifact.pop("source", {}))
        return changes.passed_as_pull_request(
            [{"expired": False, "workflow_run": source, **artifact}], lambda _: run or self.RUN
        )

    def test_a_pull_request_run_in_this_repository_counts(self):
        self.assertTrue(self.passed())

    def test_a_fork_an_expired_record_or_another_workflow_does_not_count(self):
        self.assertFalse(self.passed(source={"head_repository_id": 2}))
        self.assertFalse(self.passed(source={"head_repository_id": None}))
        self.assertFalse(self.passed(source={"repository_id": None}))
        self.assertFalse(self.passed(expired=True))
        self.assertFalse(self.passed(run={**self.RUN, "path": ".github/workflows/other.yml"}))
        self.assertFalse(self.passed(run={**self.RUN, "event": "workflow_dispatch"}))
        self.assertFalse(changes.passed_as_pull_request([], None))

    def test_a_failed_lookup_builds_again(self):
        real = changes.gh_json
        self.addCleanup(setattr, changes, "gh_json", real)

        def fail(path):
            raise subprocess.CalledProcessError(1, "gh")

        changes.gh_json = fail
        self.assertFalse(changes.already_tested({"REPOSITORY": "o/r", "HEAD_SHA": "abc"}))

    def test_required_records_the_files_last_and_only_after_every_check_passed(self):
        text = (ROOT / ".github/workflows/ci.yml").read_text()
        job = text[text.index("\n  required:\n"):]
        job = re.split(r"\n  (?=[a-z0-9-]+:\n)", job)[1]
        steps = job.split("\n      - ")[1:]
        self.assertIn("name: tested-", steps[-1])
        for step in steps[-2:]:
            self.assertNotRegex(step, r"always\(\)|cancelled\(\)|failure\(\)")


class RestoreWorkflowPathsTest(unittest.TestCase):
    def test_the_restore_workflow_starts_for_every_harness_path(self):
        workflow = ROOT / ".github/workflows/native-restore-acceptance.yml"
        filters = [changes.glob_regex(p) for p in event_paths(workflow.read_text(), "pull_request")]
        self.assertTrue(filters)
        for glob in changes.RESTORE_HARNESS:
            sample = glob.replace("**/", "").replace("**", "x").replace("*", "x")
            with self.subTest(glob=glob):
                self.assertTrue(any(f.match(sample) for f in filters))

    def test_every_path_that_starts_restore_acceptance_on_main_matches_a_file(self):
        # A renamed package would otherwise stop the checks for its code without a failure.
        workflow = ROOT / ".github/workflows/native-restore-acceptance.yml"
        paths = event_paths(workflow.read_text(), "push")
        self.assertGreater(len(paths), 10)
        files = tracked_files()
        for glob in paths:
            with self.subTest(glob=glob):
                self.assertTrue(changes.matches(files, [changes.glob_regex(glob)]))

    def test_restore_jobs_do_not_inherit_the_skipped_changes_job(self):
        # An implicit success() looks at every job up the needs chain, so on main, where
        # the changes job skips, any job without an explicit status check would skip too.
        text = (ROOT / ".github/workflows/native-restore-acceptance.yml").read_text()
        jobs = text[text.index("\njobs:\n"):]
        blocks = re.split(r"\n  (?=[a-z0-9-]+:\n)", jobs)[1:]
        checked = 0
        for block in blocks:
            name = block.split(":", 1)[0]
            header = block.split("\n    steps:", 1)[0]
            if name == "changes" or "\n    needs:" not in header:
                continue
            checked += 1
            with self.subTest(job=name):
                condition = re.search(r"\n    if: (.*)", header)
                self.assertIsNotNone(condition)
                self.assertRegex(condition.group(1), r"!cancelled\(\)|always\(\)")
        self.assertGreaterEqual(checked, 5)


def tracked_files():
    out = subprocess.run(["git", "ls-files"], cwd=ROOT, check=True, capture_output=True, text=True).stdout
    return out.splitlines()


def event_paths(text, event):
    """The paths: list under one of the workflow's events, read without a YAML parser."""
    paths, section = [], None
    for line in text.splitlines():
        if line.startswith("  ") and not line.startswith("   ") and line.strip().endswith(":"):
            section = line.strip()
        elif section == f"{event}:" and line.startswith("      - "):
            paths.append(line.split("- ", 1)[1].split(" #")[0].strip().strip("'\""))
        elif line and not line.startswith(" "):
            if paths:
                break
            section = None
    return paths


if __name__ == "__main__":
    unittest.main()
