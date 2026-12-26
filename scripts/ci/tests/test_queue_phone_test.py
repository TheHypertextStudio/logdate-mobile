import importlib.util
import json
import pathlib
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
spec = importlib.util.spec_from_file_location("queue_phone_test", ROOT / "scripts/ci/queue-phone-test.py")
phone = importlib.util.module_from_spec(spec)
spec.loader.exec_module(phone)


class QueuePhoneTestTest(unittest.TestCase):
    def test_a_commit_waits_until_it_has_a_result(self):
        statuses = {"a": {"state": "success"}, "b": {"state": "pending"}, "c": None, "d": {"state": "failure"}}
        self.assertEqual(phone.waiting(["a", "b", "c", "d"], statuses), ["b", "c"])

    def test_a_short_machine_says_what_it_waits_for(self):
        self.assertIsNone(phone.shortage(1, 0, 40 * phone.GIB, 30))
        self.assertIn("memory", phone.shortage(2, 0, 40 * phone.GIB, 30))
        self.assertIn("memory", phone.shortage(1, 11, 40 * phone.GIB, 30))
        self.assertIn("disk", phone.shortage(1, 0, 29 * phone.GIB, 30))

    def test_the_emulator_and_its_image_are_copies_and_the_rest_links(self):
        with tempfile.TemporaryDirectory() as root:
            root = pathlib.Path(root)
            sdk = root / "shared"
            for name in ("emulator", "platforms", "system-images/android-37/google/arm64", "system-images/android-30/google/arm64"):
                (sdk / name).mkdir(parents=True)
            folder = root / "run"
            folder.mkdir()
            copy = phone.temporary_sdk(sdk, "android-37/google/arm64", folder)
            self.assertFalse((copy / "emulator").is_symlink())
            self.assertTrue((copy / "platforms").is_symlink())
            self.assertTrue((copy / "system-images/android-37/google/arm64").is_dir())
            self.assertFalse((copy / "system-images/android-30").exists())

    def test_the_sdk_changes_and_other_local_settings_stay(self):
        with tempfile.TemporaryDirectory() as root:
            root = pathlib.Path(root)
            (root / "local.properties").write_text("sdk.dir=/old\nmaps.key=abc\n")
            phone.use_sdk(root, "/new")
            self.assertEqual((root / "local.properties").read_text(), "maps.key=abc\nsdk.dir=/new\n")

    def test_the_queue_has_journeys_to_run(self):
        queued = phone.journeys(json.loads((ROOT / phone.MANIFEST).read_text()))
        self.assertTrue(queued)
        self.assertTrue(all(journey["classes"] for journey in queued))


if __name__ == "__main__":
    unittest.main()
