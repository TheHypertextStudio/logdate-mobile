"""Raise managed emulator RAM past AGP's 2 GiB cap and clear the snapshot taken at the old size."""

import importlib.util
from pathlib import Path
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[3]
SPEC = importlib.util.spec_from_file_location(
    "size_managed_emulator", ROOT / "scripts/ci/size-managed-emulator.py"
)
sizer = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(sizer)


def make_avd(root, ram="2G"):
    avd = root / "dev37_google_x86_64_Pixel_9_Pro.avd"
    (avd / "snapshots" / "default_boot").mkdir(parents=True)
    (avd / "snapshots" / "default_boot" / "ram.bin").write_text("x")
    lines = ["hw.cpu.ncore=4", "fastboot.forceFastBoot=yes"]
    if ram is not None:
        lines.insert(1, f"hw.ramSize={ram}")
    (avd / "config.ini").write_text("\n".join(lines) + "\n")
    return avd


class SizeManagedEmulatorTest(unittest.TestCase):
    def test_raises_capped_ram_and_clears_the_stale_snapshot(self):
        with tempfile.TemporaryDirectory() as scratch:
            avd = make_avd(Path(scratch))
            self.assertEqual(0, sizer.main(["--ram-mb", "4096", "--avd-dir", scratch]))
            config = (avd / "config.ini").read_text()
            self.assertIn("hw.ramSize=4096M", config)
            self.assertNotIn("hw.ramSize=2G", config)
            self.assertIn("hw.cpu.ncore=4", config)
            self.assertFalse((avd / "snapshots" / "default_boot").exists())

    def test_leaves_an_avd_that_already_has_enough_ram(self):
        with tempfile.TemporaryDirectory() as scratch:
            avd = make_avd(Path(scratch), ram="6144M")
            self.assertEqual(0, sizer.main(["--ram-mb", "4096", "--avd-dir", scratch]))
            self.assertIn("hw.ramSize=6144M", (avd / "config.ini").read_text())
            self.assertTrue((avd / "snapshots" / "default_boot").exists())

    def test_adds_ram_when_the_config_has_none(self):
        with tempfile.TemporaryDirectory() as scratch:
            avd = make_avd(Path(scratch), ram=None)
            sizer.main(["--ram-mb", "4096", "--avd-dir", scratch])
            self.assertIn("hw.ramSize=4096M", (avd / "config.ini").read_text())

    def test_fails_when_setup_has_not_created_an_avd(self):
        with tempfile.TemporaryDirectory() as scratch:
            self.assertEqual(1, sizer.main(["--ram-mb", "4096", "--avd-dir", scratch]))

    def test_looks_where_agp_keeps_managed_avds(self):
        saved = {key: sizer.os.environ.pop(key, None) for key in ("ANDROID_AVD_HOME", "ANDROID_USER_HOME")}
        try:
            sizer.os.environ["ANDROID_USER_HOME"] = "/prefs"
            self.assertEqual(Path("/prefs/avd/gradle-managed"), sizer.default_avd_dir())
            sizer.os.environ["ANDROID_AVD_HOME"] = "/avds"
            self.assertEqual(Path("/avds/gradle-managed"), sizer.default_avd_dir())
        finally:
            for key, value in saved.items():
                sizer.os.environ.pop(key, None)
                if value is not None:
                    sizer.os.environ[key] = value

    def test_reads_ini_sizes_in_any_unit(self):
        self.assertEqual(2048, sizer.ram_mb("2G"))
        self.assertEqual(2048, sizer.ram_mb("2048M"))
        self.assertEqual(2048, sizer.ram_mb("2048"))
        self.assertEqual(1536, sizer.ram_mb("1.5GB"))
        self.assertIsNone(sizer.ram_mb("lots"))


if __name__ == "__main__":
    unittest.main()
