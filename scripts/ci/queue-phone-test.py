#!/usr/bin/env python3
"""Run the merge queue's phone test on this Mac, and say how long it took and what it used.

Builds the commit that --checkout is on, then runs the journeys marked "queue" in
tests/e2e/android-release-journeys.json on a managed phone. It runs that commit's code as the current
user, so only run code you trust.

The emulator, its system image and its disk are copies in a temporary folder, deleted afterwards. The
build output stays in the checkout. The test starts only while this Mac has memory and disk to spare,
and stops when that ends.
"""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time

DEVICE = "flagshipPhoneApi37"
MANIFEST = "tests/e2e/android-release-journeys.json"
RESULTS = "app/android-main/build/outputs/androidTest-results/managedDevice"
GIB = 1024**3
NORMAL_PRESSURE = 1
STEP_LIMIT_SECONDS = 60 * 60
SAMPLE_SECONDS = 5


class Stopped(Exception):
    """The test ended before it had a result."""


def sysctl(name):
    return subprocess.run(["sysctl", "-n", name], check=True, capture_output=True, text=True).stdout


def swap_used_mib(usage):
    """Swap in use, from "total = 2048.00M  used = 1024.00M  free = 1024.00M"."""
    return float(re.search(r"used = ([\d.]+)M", usage).group(1))


def available_gib(vm_stat):
    """Memory that programs can still take, from the output of vm_stat."""
    page = int(re.search(r"page size of (\d+) bytes", vm_stat).group(1))
    pages = {name: int(count) for name, count in re.findall(r"^(Pages [\w ]+):\s+(\d+)\.", vm_stat, re.MULTILINE)}
    return sum(pages[f"Pages {kind}"] for kind in ("free", "inactive", "speculative")) * page / GIB


def free_gib(path):
    return shutil.disk_usage(path).free / GIB


def shortage(pressure, swap_mib, scratch_gib, build_gib, limits, busy_paths=()):
    """Why this Mac can't run the test now, or None. limits is the free space needed: (scratch, build)."""
    if pressure != NORMAL_PRESSURE:
        return "memory is tight"
    if swap_mib > 0:
        return f"{swap_mib:.0f} MB of memory is swapped to disk"
    if scratch_gib < limits[0]:
        return f"the temporary folder's disk has {scratch_gib:.0f} GB free"
    if build_gib < limits[1]:
        return f"the build's disk has {build_gib:.0f} GB free"
    mounted = [str(path) for path in busy_paths if path.exists()]
    return f"{mounted[0]} is in use" if mounted else None


def journeys(manifest):
    return [journey for journey in manifest["journeys"] if journey.get("queue")]


def temporary_sdk(sdk, image, folder):
    """An SDK whose emulator and system image are copies in folder; the rest links to sdk."""
    copy = folder / "sdk"
    copy.mkdir()
    for entry in sdk.iterdir():
        if entry.name not in ("emulator", "system-images"):
            (copy / entry.name).symlink_to(entry.resolve())
    shutil.copytree(sdk / "emulator", copy / "emulator", symlinks=True)
    shutil.copytree(sdk / "system-images" / image, copy / "system-images" / image, symlinks=True)
    return copy


def use_sdk(checkout, sdk):
    properties = checkout / "local.properties"
    lines = properties.read_text().splitlines() if properties.exists() else []
    kept = [line for line in lines if not line.startswith("sdk.dir=")]
    properties.write_text("\n".join([*kept, f"sdk.dir={sdk}"]) + "\n")


class Machine:
    """Watches this Mac while the test runs, and keeps the time and the peaks of each part."""

    def __init__(self, options, folder):
        self.options = options
        self.folder = folder
        self.parts = []
        self.start = self.sample()
        self.lowest = self.start

    def sample(self):
        memory = available_gib(subprocess.run(["vm_stat"], check=True, capture_output=True, text=True).stdout)
        return memory, free_gib(self.options.scratch), free_gib(self.options.checkout)

    def check(self, scratch_limit):
        now = self.sample()
        self.lowest = tuple(map(min, self.lowest, now))
        reason = shortage(
            int(sysctl("kern.memorystatus_vm_pressure_level")), swap_used_mib(sysctl("vm.swapusage")), now[1], now[2],
            (scratch_limit, self.options.build_free_gib), self.options.busy_path,
        )
        if reason:
            raise Stopped(f"Stopped: {reason}.")

    def run(self, name, command, environment):
        """Run one part of the test, and leave nothing it started behind. Returns its exit code."""
        began = time.monotonic()
        process = subprocess.Popen(command, cwd=self.options.checkout, env=environment, start_new_session=True)
        try:
            while process.poll() is None:
                self.check(self.options.stop_free_gib)
                if time.monotonic() - began > STEP_LIMIT_SECONDS:
                    raise Stopped(f"Stopped: {name} took over an hour.")
                time.sleep(SAMPLE_SECONDS)
            return process.returncode
        finally:
            if process.poll() is None:
                os.killpg(process.pid, signal.SIGTERM)
            # The emulator and the Kotlin daemon leave Gradle's process group, but both name the folder.
            subprocess.run(["pkill", "-TERM", "-f", str(self.folder)], check=False)
            try:
                process.wait(timeout=30)
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL)
            time.sleep(SAMPLE_SECONDS)
            subprocess.run(["pkill", "-KILL", "-f", str(self.folder)], check=False)
            self.parts.append((name, time.monotonic() - began))

    def report(self):
        for name, seconds in self.parts:
            print(f"{name}: {seconds / 60:.1f} min")
        memory, scratch, build = (before - low for before, low in zip(self.start, self.lowest))
        print(f"Peak use: {memory:.1f} GB memory, {scratch:.1f} GB temporary folder's disk, {build:.1f} GB build's disk")
        print("Other programs on this Mac count toward the peaks.")


def test(options, folder, machine):
    """Build and run the journeys. Returns the titles of the ones that failed."""
    machine.check(options.start_free_gib)
    began = time.monotonic()
    use_sdk(options.checkout, temporary_sdk(options.sdk, options.image, folder))
    home = folder / "android"
    home.mkdir()
    shutil.copy(Path.home() / ".android/debug.keystore", home)
    machine.parts.append(("Copy the emulator", time.monotonic() - began))

    environment = {**os.environ, "ANDROID_USER_HOME": str(home), "ANDROID_AVD_HOME": str(home / "avd"), "ANDROID_HOME": str(folder / "sdk")}
    results = folder / "results"
    failed = []
    for journey in journeys(json.loads((options.checkout / MANIFEST).read_text())):
        flags = [
            f"-Plogdate.androidTestClass={','.join(journey['classes'])}",
            "-Pandroid.testInstrumentationRunnerArguments.clearPackageData=true",
            "-Plogdate.androidTestCoverage=false",
            # Names the folder, so this run's Kotlin daemon is its own and ends with it.
            f"-Pkotlin.daemon.jvmargs=-Xmx6144M -Dlogdate.phoneTest={folder}",
            "--no-daemon", "--max-workers=2", "--console=plain",
        ]
        build = ["./gradlew", ":app:android-main:assembleDebug", ":app:android-main:assembleDebugAndroidTest", *flags]
        if machine.run(f"Build {journey['title']}", build, environment):
            raise Stopped("The build failed.")
        shutil.rmtree(options.checkout / RESULTS, ignore_errors=True)
        machine.run(journey["title"], ["./gradlew", f":app:android-main:{DEVICE}DebugAndroidTest", "--continue", *flags], environment)
        target = results / journey["id"]
        target.mkdir(parents=True)
        for xml in (options.checkout / RESULTS).rglob("TEST-*.xml"):
            shutil.copy(xml, target)
        # Gradle can report success after running no tests, so the results decide.
        record = [sys.executable, "scripts/ci/android-acceptance-record.py", "--manifest", MANIFEST, "--results", str(results)]
        if subprocess.run([*record, "--check-journey", journey["id"]], cwd=options.checkout, check=False).returncode:
            failed.append(journey["title"])
    return failed


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--checkout", required=True, type=Path, help="A checkout of its own, on the commit to test")
    parser.add_argument("--sdk", required=True, type=Path)
    parser.add_argument("--image", required=True, help="System image folder below system-images")
    parser.add_argument("--scratch", required=True, type=Path, help="Where the temporary folder goes")
    parser.add_argument("--start-free-gib", type=int, default=30, help="Free space the temporary folder's disk needs to start")
    parser.add_argument("--stop-free-gib", type=int, default=20, help="Stop when that disk has less")
    parser.add_argument("--build-free-gib", type=int, default=30, help="Free space the checkout's disk always needs")
    parser.add_argument("--busy-path", type=Path, action="append", default=[], help="Don't run while this path exists")
    options = parser.parse_args(argv)
    options.checkout = options.checkout.resolve()

    with tempfile.TemporaryDirectory(prefix="logdate-phone-test-", dir=options.scratch, ignore_cleanup_errors=True) as folder:
        machine = Machine(options, Path(folder))
        try:
            failed = test(options, Path(folder), machine)
        except Stopped as stopped:
            print(stopped)
            return 2
        finally:
            machine.report()
    print(f"Failed: {', '.join(failed)}" if failed else "Passed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
