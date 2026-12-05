"""Create the adb key before Play Store emulators boot, so adb and the emulator agree on it."""

import importlib.util
from pathlib import Path
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[3]
SPEC = importlib.util.spec_from_file_location("provision_adb_key", ROOT / "scripts/ci/provision-adb-key.py")
provisioner = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(provisioner)


class FakeKeygen:
    def __init__(self, write=True):
        self.calls = []
        self.write = write

    def __call__(self, command, **kwargs):
        self.calls.append(command)
        if self.write:
            private = Path(command[-1])
            private.write_text("private")
            Path(f"{private}.pub").write_text("public")


class ProvisionAdbKeyTest(unittest.TestCase):
    def test_creates_the_key_pair_with_adb_keygen_only(self):
        with tempfile.TemporaryDirectory() as home:
            keygen = FakeKeygen()
            status = provisioner.main(["--adb", "/sdk/platform-tools/adb"], environ={"HOME": home}, run=keygen)
            self.assertEqual(0, status)
            folder = Path(home) / ".android"
            self.assertEqual([["/sdk/platform-tools/adb", "keygen", str(folder / "adbkey")]], keygen.calls)
            self.assertTrue((folder / "adbkey.pub").is_file())

    def test_keeps_an_existing_pair(self):
        with tempfile.TemporaryDirectory() as home:
            folder = Path(home) / ".android"
            folder.mkdir()
            (folder / "adbkey").write_text("private")
            (folder / "adbkey.pub").write_text("public")
            keygen = FakeKeygen()
            self.assertEqual(0, provisioner.main(["--adb", "adb"], environ={"HOME": home}, run=keygen))
            self.assertEqual([], keygen.calls)
            self.assertEqual("public", (folder / "adbkey.pub").read_text())

    def test_replaces_a_half_written_pair(self):
        with tempfile.TemporaryDirectory() as home:
            folder = Path(home) / ".android"
            folder.mkdir()
            (folder / "adbkey").write_text("orphaned private key")
            keygen = FakeKeygen()
            self.assertEqual(0, provisioner.main(["--adb", "adb"], environ={"HOME": home}, run=keygen))
            self.assertEqual(1, len(keygen.calls))
            self.assertEqual("private", (folder / "adbkey").read_text())

    def test_fails_when_keygen_writes_nothing(self):
        with tempfile.TemporaryDirectory() as home:
            with self.assertRaises(RuntimeError):
                provisioner.main(["--adb", "adb"], environ={"HOME": home}, run=FakeKeygen(write=False))

    def test_refuses_a_redirected_key_folder(self):
        for name in ("ANDROID_USER_HOME", "ANDROID_EMULATOR_HOME", "ANDROID_SDK_HOME"):
            with self.subTest(name=name), tempfile.TemporaryDirectory() as home:
                keygen = FakeKeygen()
                environ = {"HOME": home, name: "/elsewhere"}
                self.assertEqual(1, provisioner.main(["--adb", "adb"], environ=environ, run=keygen))
                self.assertEqual([], keygen.calls)

    def test_finds_adb_in_the_sdk(self):
        self.assertEqual(Path("/sdk/platform-tools/adb"), provisioner.default_adb({"ANDROID_HOME": "/sdk"}))
        self.assertIsNone(provisioner.default_adb({}))


if __name__ == "__main__":
    unittest.main()
