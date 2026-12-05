import importlib.util
import pathlib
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
    def test_a_product_pull_request_runs_the_gate_but_not_restore_acceptance(self):
        self.assertEqual(
            changes.decide("pull_request", [PRODUCT_FILE]),
            {"code": True, "heavy": False, "restore": False},
        )

    def test_a_pull_request_that_edits_the_harness_runs_restore_acceptance(self):
        self.assertTrue(changes.decide("pull_request", [HARNESS_FILE])["restore"])
        self.assertTrue(
            changes.decide("pull_request", [".github/workflows/native-restore-acceptance.yml"])["restore"]
        )

    def test_the_merge_queue_runs_restore_acceptance_for_product_changes(self):
        self.assertEqual(
            changes.decide("merge_group", [PRODUCT_FILE]),
            {"code": True, "heavy": True, "restore": True},
        )

    def test_main_runs_restore_acceptance_for_product_changes(self):
        self.assertTrue(changes.decide("push", ["server/src/main/kotlin/Routes.kt"])["restore"])

    def test_the_merge_queue_skips_restore_acceptance_when_nothing_it_covers_changed(self):
        self.assertEqual(
            changes.decide("merge_group", ["app/wear/src/main/kotlin/Face.kt"]),
            {"code": True, "heavy": True, "restore": False},
        )

    def test_unknown_files_run_every_tier(self):
        self.assertEqual(changes.decide("push", None), {"code": True, "heavy": True, "restore": True})
        self.assertTrue(changes.decide("merge_group", None)["restore"])

    def test_a_docs_only_pull_request_skips_everything(self):
        self.assertEqual(
            changes.decide("pull_request", ["docs/ci.md", "README.md"]),
            {"code": False, "heavy": False, "restore": False},
        )

    def test_docs_never_skip_the_merge_queue(self):
        self.assertTrue(changes.decide("merge_group", ["docs/ci.md"])["code"])

    def test_every_listed_path_belongs_to_exactly_one_group(self):
        self.assertFalse(set(changes.RESTORE_HARNESS) & set(changes.RESTORE_PRODUCT))


if __name__ == "__main__":
    unittest.main()
