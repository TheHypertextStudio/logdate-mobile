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
"""

import argparse
import os
from pathlib import Path
import shutil
import sys

RAM_KEY = "hw.ramSize"
SNAPSHOT = "default_boot"


def default_avd_dir():
    """Where AGP keeps managed AVDs: AndroidLocationsProvider.getGradleAvdLocation()."""
    avd_home = os.environ.get("ANDROID_AVD_HOME")
    if not avd_home:
        prefs = os.environ.get("ANDROID_USER_HOME") or str(Path.home() / ".android")
        avd_home = str(Path(prefs) / "avd")
    return Path(avd_home) / "gradle-managed"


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
    args = parser.parse_args(argv)
    avd_dir = args.avd_dir or default_avd_dir()
    avds = sorted(path for path in avd_dir.glob("*.avd") if (path / "config.ini").is_file())
    if not avds:
        print(f"No managed AVD in {avd_dir}. Run the <device>Setup task first.", file=sys.stderr)
        return 1
    for avd in avds:
        changed, old = size_avd(avd, args.ram_mb)
        if changed:
            print(f"{avd.name}: {RAM_KEY} {old or 'unset'} MB -> {args.ram_mb} MB; snapshot cleared")
        else:
            print(f"{avd.name}: already has {old} MB")
    return 0


if __name__ == "__main__":
    sys.exit(main())
