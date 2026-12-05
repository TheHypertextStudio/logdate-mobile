#!/usr/bin/env python3
"""Give Gradle Managed Device emulators more RAM than AGP allows.

AGP creates every managed AVD through sdklib's EmulatedProperties.restrictDefaultRamSize,
which caps hw.ramSize at 2 GiB, and ManagedVirtualDevice has no RAM setting. On API 37
phone images that leaves the emulator short of memory: lowmemorykiller kills the
instrumentation services mid-run and Gradle reports "Process crashed".

Run this after `./gradlew :app:android-main:<device>Setup` has created the AVD. It raises
hw.ramSize in each managed AVD's config.ini and deletes the AVD's default_boot snapshot,
which was taken at the old size and would no longer load. The next Gradle run's setup
task finds the snapshot missing and boots the emulator again to take a new one at the
new size, and the test task then loads that snapshot.

The setup task returns before the emulator it booted for the first snapshot has exited. An
emulator still running when the next setup starts makes that setup fail with "Another
emulator instance is running", and one still saving its snapshot could write it back after
it is cleared. So each AVD is resized only after its emulator has gone.

The test task's setup would take the new snapshot itself, but it too returns before that
emulator exits, so the test emulator would boot beside it. Two 4 GiB emulators starve a
16 GB hosted runner until GitHub loses the runner. So run the setup task again after
sizing, then run this again with --require-snapshot: it waits for that setup's emulator to
exit and checks the snapshot at the new size is in place before the tests start.
"""

import argparse
import os
from pathlib import Path
import shutil
import signal
import sys
import time

RAM_KEY = "hw.ramSize"
SNAPSHOT = "default_boot"


def default_avd_dir():
    """Where AGP keeps managed AVDs: AndroidLocationsProvider.getGradleAvdLocation()."""
    avd_home = os.environ.get("ANDROID_AVD_HOME")
    if not avd_home:
        prefs = os.environ.get("ANDROID_USER_HOME") or str(Path.home() / ".android")
        avd_home = str(Path(prefs) / "avd")
    return Path(avd_home) / "gradle-managed"


def emulator_pids(avd_name, proc=Path("/proc")):
    """Emulator processes running avd_name, read from each process's command line."""
    pids = []
    for entry in proc.glob("[0-9]*"):
        try:
            raw = (entry / "cmdline").read_bytes()
        except OSError:
            continue
        args = [arg.decode(errors="replace") for arg in raw.split(b"\0") if arg]
        if not args or not any(name in Path(args[0]).name for name in ("emulator", "qemu-system")):
            continue
        named = f"@{avd_name}" in args or any(
            args[index - 1] == "-avd" and arg == avd_name for index, arg in enumerate(args) if index > 0
        )
        if named:
            pids.append(int(entry.name))
    return sorted(pids)


def wait_for_emulator_exit(
    avd_name,
    timeout=180.0,
    grace=20.0,
    proc=Path("/proc"),
    clock=time.monotonic,
    sleep=time.sleep,
    kill=os.kill,
):
    """Wait for avd_name's emulator to exit, then stop it if it outlives timeout.

    Returns the processes that had to be stopped, an empty list when it exited on its own.
    """
    deadline = clock() + timeout
    while emulator_pids(avd_name, proc):
        if clock() >= deadline:
            break
        sleep(1)
    else:
        return []
    stopped = emulator_pids(avd_name, proc)
    for sig, wait in ((signal.SIGTERM, grace), (signal.SIGKILL, grace)):
        for pid in emulator_pids(avd_name, proc):
            try:
                kill(pid, sig)
            except ProcessLookupError:
                pass
        until = clock() + wait
        while emulator_pids(avd_name, proc) and clock() < until:
            sleep(1)
        if not emulator_pids(avd_name, proc):
            break
    return stopped


def ram_mb(value):
    """Parse an ini RAM size (2048, 2048M, 2G, 2GB) as megabytes, or None."""
    text = value.strip().upper().removesuffix("B")
    try:
        if text.endswith("G"):
            return int(float(text[:-1]) * 1024)
        if text.endswith("M"):
            return int(text[:-1])
        return int(text)
    except ValueError:
        return None


def size_avd(avd, target_mb):
    """Raise one AVD's RAM to target_mb. Returns (changed, old size in MB or None)."""
    config = avd / "config.ini"
    lines = config.read_text().splitlines()
    current = None
    out = []
    for line in lines:
        key, sep, value = line.partition("=")
        if sep and key.strip() == RAM_KEY:
            current = ram_mb(value)
            continue
        out.append(line)
    if current is not None and current >= target_mb:
        return False, current
    out.append(f"{RAM_KEY}={target_mb}M")
    config.write_text("\n".join(out) + "\n")
    shutil.rmtree(avd / "snapshots" / SNAPSHOT, ignore_errors=True)
    return True, current


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--ram-mb", type=int, required=True, help="RAM for each managed emulator")
    parser.add_argument("--avd-dir", type=Path, default=None, help="managed AVD folder")
    parser.add_argument(
        "--require-snapshot",
        action="store_true",
        help="fail unless each AVD already has its boot snapshot (run after setup retook it)",
    )
    args = parser.parse_args(argv)
    avd_dir = args.avd_dir or default_avd_dir()
    avds = sorted(path for path in avd_dir.glob("*.avd") if (path / "config.ini").is_file())
    if not avds:
        print(f"No managed AVD in {avd_dir}. Run the <device>Setup task first.", file=sys.stderr)
        return 1
    for avd in avds:
        stopped = wait_for_emulator_exit(avd.name.removesuffix(".avd"))
        if stopped:
            print(f"{avd.name}: stopped emulator {stopped} that outlived its setup")
        if emulator_pids(avd.name.removesuffix(".avd")):
            print(f"{avd.name}: its emulator is still running and could not be stopped", file=sys.stderr)
            return 1
        changed, old = size_avd(avd, args.ram_mb)
        if changed:
            print(f"{avd.name}: {RAM_KEY} {old or 'unset'} MB -> {args.ram_mb} MB; snapshot cleared")
        else:
            print(f"{avd.name}: already has {old} MB")
        if args.require_snapshot and not (avd / "snapshots" / SNAPSHOT).is_dir():
            print(f"{avd.name}: setup did not take a {SNAPSHOT} snapshot at the new size", file=sys.stderr)
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
