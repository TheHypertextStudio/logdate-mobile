import importlib.util
import pathlib
import re
import unittest
from unittest import mock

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
    def test_a_product_pull_request_runs_the_gate_but_not_restore_acceptance(self):
        self.assertEqual(
            changes.decide("pull_request", [PRODUCT_FILE]),
            {"code": True, "heavy": False, "restore": False, "harness": False},
        )

    def test_a_pull_request_that_edits_the_harness_is_marked_for_the_restore_workflow(self):
        self.assertEqual(
            changes.decide("pull_request", [HARNESS_FILE]),
            {"code": True, "heavy": False, "restore": False, "harness": True},
        )
        self.assertTrue(
            changes.decide("pull_request", [".github/workflows/native-restore-acceptance.yml"])["harness"]
        )

    def test_the_merge_queue_leaves_restore_acceptance_to_main_while_it_is_out_of_the_queue(self):
        self.assertFalse(changes.RESTORE_GATES_QUEUE)
        self.assertEqual(
            changes.decide("merge_group", [PRODUCT_FILE]),
            {"code": True, "heavy": True, "restore": False, "harness": False},
        )

    def test_the_merge_queue_runs_restore_acceptance_for_product_changes_once_it_returns(self):
        with mock.patch.object(changes, "RESTORE_GATES_QUEUE", True):
            self.assertTrue(changes.decide("merge_group", [PRODUCT_FILE])["restore"])
            self.assertEqual(changes.decide("merge_group", None)["restore"], changes.RESTORE_GATES_QUEUE)

    def test_main_runs_restore_acceptance_for_product_changes(self):
        self.assertTrue(changes.decide("push", ["server/src/main/kotlin/Routes.kt"])["restore"])

    def test_the_merge_queue_skips_restore_acceptance_when_nothing_it_covers_changed(self):
        self.assertEqual(
            changes.decide("merge_group", ["app/wear/src/main/kotlin/Face.kt"]),
            {"code": True, "heavy": True, "restore": False, "harness": False},
        )

    def test_unknown_files_run_every_tier(self):
        self.assertEqual(
            changes.decide("push", None), {"code": True, "heavy": True, "restore": True, "harness": True}
        )
        self.assertEqual(changes.decide("merge_group", None)["restore"], changes.RESTORE_GATES_QUEUE)

    def test_a_docs_only_pull_request_skips_everything(self):
        self.assertEqual(
            changes.decide("pull_request", ["docs/ci.md", "README.md"]),
            {"code": False, "heavy": False, "restore": False, "harness": False},
        )

    def test_docs_never_skip_the_merge_queue(self):
        self.assertTrue(changes.decide("merge_group", ["docs/ci.md"])["code"])

    def test_every_listed_path_belongs_to_exactly_one_group(self):
        self.assertFalse(set(changes.RESTORE_HARNESS) & set(changes.RESTORE_PRODUCT))


class RestoreWorkflowPathsTest(unittest.TestCase):
    def test_the_restore_workflow_starts_for_every_harness_path(self):
        workflow = ROOT / ".github/workflows/native-restore-acceptance.yml"
        filters = [changes.glob_regex(p) for p in pull_request_paths(workflow.read_text())]
        self.assertTrue(filters)
        for glob in changes.RESTORE_HARNESS:
            sample = glob.replace("**/", "").replace("**", "x").replace("*", "x")
            with self.subTest(glob=glob):
                self.assertTrue(any(f.match(sample) for f in filters))

    def test_ci_grants_every_permission_the_restore_workflow_asks_for(self):
        # GitHub refuses the whole CI run at startup when a called workflow asks for more.
        called = (ROOT / ".github/workflows/native-restore-acceptance.yml").read_text()
        ci = (ROOT / ".github/workflows/ci.yml").read_text()
        caller = ci[ci.index("\n  restore:\n"):]
        caller = caller[: caller.index("secrets: inherit")]
        self.assertTrue(permission_lines(called) <= permission_lines(caller))

    def test_restore_jobs_do_not_inherit_the_skipped_changes_job(self):
        # An implicit success() looks at every job up the needs chain, so on the merge queue and main,
        # where the changes job skips, any job without an explicit status check would skip too.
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


def permission_lines(text):
    """Every "scope: level" line inside a permissions: block."""
    found, indent = set(), None
    for line in text.splitlines():
        stripped = line.strip()
        if stripped == "permissions:":
            indent = len(line) - len(line.lstrip())
        elif indent is not None and stripped and len(line) - len(line.lstrip()) > indent:
            found.add(stripped)
        else:
            indent = None
    return found


def pull_request_paths(text):
    """The paths: list under on.pull_request, read without a YAML parser."""
    paths, section = [], None
    for line in text.splitlines():
        if line.startswith("  ") and not line.startswith("   ") and line.strip().endswith(":"):
            section = line.strip()
        elif section == "pull_request:" and line.startswith("      - "):
            paths.append(line.split("- ", 1)[1].split(" #")[0].strip().strip("'\""))
        elif line and not line.startswith(" "):
            if paths:
                break
            section = None
    return paths


if __name__ == "__main__":
    unittest.main()
