import importlib.util
import pathlib
import re
import subprocess
import tempfile
import unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[3]


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, ROOT / path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


lanes = load("lanes", "scripts/ci/feature-flag-lanes.py")
changes = load("changes", "scripts/ci/ci-changes.py")

FLAGS = (ROOT / lanes.FLAGS_FILE).read_text()
CRYPTO = "client/device/src/commonMain/kotlin/app/logdate/client/device/crypto/IdentityBackupCoordinator.kt"


def flags_edit(old, new):
    assert old in FLAGS, old
    return lanes.lanes_for({lanes.FLAGS_FILE: (FLAGS, FLAGS.replace(old, new))})


class ChooseLanesTest(unittest.TestCase):
    def test_a_comment_in_the_flag_file_runs_nothing(self):
        self.assertEqual(flags_edit("The media Library browsing experience.", "Browsing (all) media, v2."), set())

    def test_a_flag_runs_only_its_own_lanes(self):
        chosen = flags_edit(
            'PLATFORM_KEY_BACKUP(key = "platform_key_backup_enabled", defaultEnabled = false)',
            'PLATFORM_KEY_BACKUP(key = "platform_key_backup_enabled", defaultEnabled = true)',
        )
        self.assertEqual(chosen, {"platform-key-backup"})
        chosen = flags_edit('"quiet_save_available", defaultEnabled = false', '"quiet_save_available", defaultEnabled = true')
        self.assertEqual(chosen, lanes.lanes_named("quiet-save"))

    def test_a_flag_that_no_lane_reads_runs_nothing(self):
        self.assertEqual(flags_edit("PEOPLE(key", 'NEW_THING(key = "new", defaultEnabled = false),\n    PEOPLE(key'), set())

    def test_other_code_in_the_flag_file_runs_every_lane(self):
        self.assertEqual(flags_edit("get() = availableForLaunch", "get() = true"), set(lanes.LANES))

    def test_the_flag_store_runs_every_lane(self):
        store = lanes.FLAGS_DIRECTORY + "FeatureFlagStore.kt"
        self.assertEqual(lanes.lanes_for({store: ("val a = 1", "val a = 2")}), set(lanes.LANES))

    def test_key_and_backup_code_runs_the_key_backup_lane(self):
        self.assertEqual(lanes.lanes_for({CRYPTO: ("val a = 1", "val a = 2")}), {"platform-key-backup"})
        self.assertEqual(lanes.lanes_for({CRYPTO: ("val a = 1", "")}), {"platform-key-backup"})

    def test_two_slashes_in_a_string_are_code(self):
        self.assertNotEqual(lanes.code_only('val a = "https://a"'), lanes.code_only('val a = "https://b"'))
        self.assertEqual(lanes.code_only("val a = 1 // one"), lanes.code_only("/* one */ val a = 1"))

    def test_every_mapped_flag_and_file_exists(self):
        declared = dict(lanes.FLAG_ENTRY.findall(lanes.code_only(FLAGS)))
        self.assertLessEqual(set(lanes.FLAG_LANES), set(declared))
        tracked = subprocess.run(["git", "ls-files"], cwd=ROOT, check=True, capture_output=True, text=True).stdout.splitlines()
        workflow = (ROOT / ".github/workflows/feature-flag-acceptance.yml").read_text()
        triggers = [changes.glob_regex(p) for p in re.findall(r"^      - '(.+)'$", workflow, re.M)]
        for pattern, chosen in lanes.PATH_LANES:
            files = [path for path in tracked if lanes.fnmatchcase(path, pattern)]
            self.assertTrue(files, f"{pattern} matches no file")
            self.assertTrue(chosen, pattern)
            for path in files:
                self.assertTrue(changes.matches([path], triggers), f"{path} doesn't start the workflow")

    def test_lanes_on_one_device_share_a_job(self):
        jobs = lanes.by_device(set(lanes.LANES))
        self.assertEqual([job["name"] for job in jobs], ["phone", "tablet"])
        self.assertEqual(sorted(" ".join(job["lanes"] for job in jobs).split()), sorted(lanes.LANES))
        self.assertTrue(jobs[0]["lanes"].startswith("defaults-phone "))
        self.assertEqual(lanes.by_device(set()), [])


class RunLanesTest(unittest.TestCase):
    def problem(self, body):
        with tempfile.TemporaryDirectory() as directory:
            if body is not None:
                (pathlib.Path(directory) / "TEST-a.xml").write_text(f"<testsuite>{body}</testsuite>")
            return lanes.result_problem(pathlib.Path(directory))

    def test_only_tests_that_ran_and_passed_count(self):
        self.assertIsNone(self.problem('<testcase classname="A" name="b"/>'))
        self.assertIn("A#b skipped", self.problem('<testcase classname="A" name="b"><skipped/></testcase>'))
        self.assertIn("A#b failure", self.problem('<testcase classname="A" name="b"><failure/></testcase>'))
        self.assertEqual(self.problem(None), "wrote no test results")

    def test_a_failed_lane_does_not_stop_the_next_one(self):
        with (
            mock.patch.object(lanes, "build_app", return_value=None),
            mock.patch.object(lanes, "run_lane", side_effect=["broke", None]) as run_lane,
        ):
            self.assertEqual(lanes.run(["defaults-phone", "places-phone"]), 1)
        self.assertEqual(run_lane.call_count, 2)

    def test_the_app_is_built_again_only_when_it_changes(self):
        names = ["quiet-save-phone", "quiet-save-opt-out", "os-surfaces-phone", "pending-surfaces-phone"]
        with (
            mock.patch.object(lanes, "build_app", return_value=None) as build_app,
            mock.patch.object(lanes, "run_lane", return_value=None),
        ):
            self.assertEqual(lanes.run(names), 0)
        self.assertEqual([call.args[0] for call in build_app.call_args_list], ["quiet-save-phone", "os-surfaces-phone"])

    def test_a_lane_whose_app_does_not_build_fails(self):
        with (
            mock.patch.object(lanes, "build_app", return_value="broke"),
            mock.patch.object(lanes, "run_lane") as run_lane,
        ):
            self.assertEqual(lanes.run(["quiet-save-phone"]), 1)
        run_lane.assert_not_called()

    def test_a_lane_that_hangs_stops_the_job(self):
        hang = subprocess.TimeoutExpired("gradlew", 1)
        with (
            mock.patch.object(lanes, "build_app", return_value=None),
            mock.patch.object(lanes, "run_lane", side_effect=hang) as run_lane,
        ):
            self.assertEqual(lanes.run(["defaults-phone", "places-phone"]), 1)
        self.assertEqual(run_lane.call_count, 1)


if __name__ == "__main__":
    unittest.main()
