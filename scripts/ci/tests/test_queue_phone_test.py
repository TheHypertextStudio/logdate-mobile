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
    def test_a_short_machine_says_what_is_missing(self):
        limits = (30, 40)
        self.assertIsNone(phone.shortage(1, 0, 31, 41, limits, [pathlib.Path("/no/such/path")]))
        self.assertIn("tight", phone.shortage(2, 0, 31, 41, limits))
        self.assertIn("swapped", phone.shortage(1, 0.5, 31, 41, limits))
        self.assertIn("temporary", phone.shortage(1, 0, 29, 41, limits))
        self.assertIn("build", phone.shortage(1, 0, 31, 39, limits))
        self.assertIn("in use", phone.shortage(1, 0, 31, 41, limits, [ROOT]))

    def test_memory_figures_come_from_macos(self):
        self.assertEqual(phone.swap_used_mib("total = 2048.00M  used = 12.50M  free = 2035.50M  (encrypted)"), 12.5)
        stats = """Mach Virtual Memory Statistics: (page size of 16384 bytes)
Pages free:                               65536.
Pages active:                            500000.
Pages inactive:                          131072.
Pages speculative:                        65536.
"Translation faults":                 123456789.
"""
        self.assertEqual(phone.available_gib(stats), 4)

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
