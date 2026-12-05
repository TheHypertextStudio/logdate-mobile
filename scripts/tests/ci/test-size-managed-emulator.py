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


def make_process(proc, pid, args):
    (proc / str(pid)).mkdir()
    (proc / str(pid) / "cmdline").write_bytes(b"\0".join(arg.encode() for arg in args) + b"\0")


class FakeClock:
    def __init__(self):
        self.now = 0.0

    def __call__(self):
        return self.now

    def sleep(self, seconds):
        self.now += seconds


def refuse_kill(pid, sig):
    raise AssertionError(f"stopped {pid} with {sig}")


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

    def test_accepts_a_sized_avd_whose_new_snapshot_is_in_place(self):
        with tempfile.TemporaryDirectory() as scratch:
            avd = make_avd(Path(scratch), ram="4096M")
            self.assertEqual(
                0, sizer.main(["--ram-mb", "4096", "--avd-dir", scratch, "--require-snapshot"])
            )
            self.assertTrue((avd / "snapshots" / "default_boot").exists())

    def test_fails_when_the_snapshot_at_the_new_size_was_not_taken(self):
        with tempfile.TemporaryDirectory() as scratch:
            avd = make_avd(Path(scratch), ram="4096M")
            (avd / "snapshots" / "default_boot" / "ram.bin").unlink()
            (avd / "snapshots" / "default_boot").rmdir()
            self.assertEqual(
                1, sizer.main(["--ram-mb", "4096", "--avd-dir", scratch, "--require-snapshot"])
            )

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

    def test_finds_only_the_emulators_running_this_avd(self):
        with tempfile.TemporaryDirectory() as scratch:
            proc = Path(scratch)
            make_process(proc, 101, ["/sdk/emulator/emulator", "@dev37_Pixel", "-no-window"])
            make_process(proc, 102, ["/sdk/emulator/qemu/linux-x86_64/qemu-system-x86_64", "-avd", "dev37_Pixel"])
            make_process(proc, 103, ["/sdk/emulator/emulator", "@dev37_Other"])
            make_process(proc, 104, ["/usr/bin/python3", "-avd", "dev37_Pixel"])
            (proc / "self").mkdir()
            self.assertEqual([101, 102], sizer.emulator_pids("dev37_Pixel", proc))

    def test_waits_for_an_emulator_that_exits_on_its_own(self):
        with tempfile.TemporaryDirectory() as scratch:
            proc = Path(scratch)
            make_process(proc, 101, ["emulator", "@dev37_Pixel"])
            clock = FakeClock()

            def sleep(seconds):
                clock.now += seconds
                if clock.now >= 5:
                    (proc / "101" / "cmdline").unlink()

            stopped = sizer.wait_for_emulator_exit("dev37_Pixel", proc=proc, clock=clock, sleep=sleep, kill=refuse_kill)
            self.assertEqual([], stopped)

    def test_stops_an_emulator_that_outlives_the_wait(self):
        with tempfile.TemporaryDirectory() as scratch:
            proc = Path(scratch)
            make_process(proc, 101, ["emulator", "@dev37_Pixel"])
            clock = FakeClock()
            signals = []

            def kill(pid, sig):
                signals.append((pid, sig))
                (proc / str(pid) / "cmdline").unlink()

            stopped = sizer.wait_for_emulator_exit(
                "dev37_Pixel", timeout=10, proc=proc, clock=clock, sleep=clock.sleep, kill=kill
            )
            self.assertEqual([101], stopped)
            self.assertEqual([(101, sizer.signal.SIGTERM)], signals)
            self.assertGreaterEqual(clock.now, 10)

    def test_reads_ini_sizes_in_any_unit(self):
        self.assertEqual(2048, sizer.ram_mb("2G"))
        self.assertEqual(2048, sizer.ram_mb("2048M"))
        self.assertEqual(2048, sizer.ram_mb("2048"))
        self.assertEqual(1536, sizer.ram_mb("1.5GB"))
        self.assertIsNone(sizer.ram_mb("lots"))


if __name__ == "__main__":
    unittest.main()
