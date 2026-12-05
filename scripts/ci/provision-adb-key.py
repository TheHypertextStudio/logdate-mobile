#!/usr/bin/env python3
"""Create the host's adb key before any managed emulator boots.

Play Store system images are user builds with secure adb: adbd only accepts a host whose public
key the emulator passed in at boot (androidboot.qemu.adb.pubkey, read from ~/.android/adbkey.pub).
A fresh hosted runner has no adb key. Gradle Managed Device setup launches the emulator and starts
polling with adb at the same moment, so the emulator and the adb server each find the key missing
and race to create it. When they end up with different keys the device boots and then idles as
"unauthorized": AGP never sees sys.boot_completed and the <device>Setup task fails after ten
minutes with a bare java.util.concurrent.TimeoutException.

Run this once per job, after platform-tools is installed and before the first managed device task.
`adb keygen` writes the key pair without starting an adb server or talking to any device.
"""

import argparse
import os
from pathlib import Path
import subprocess
import sys


def user_directory(environ):
    """The folder adb and the emulator both read keys from when no override is set."""
    return Path(environ.get("HOME", str(Path.home()))) / ".android"


def default_adb(environ):
    sdk = environ.get("ANDROID_HOME") or environ.get("ANDROID_SDK_ROOT")
    if not sdk:
        return None
    return Path(sdk) / "platform-tools" / "adb"


def overrides(environ):
    """Variables that move the emulator's or adb's key folder away from ~/.android."""
    names = ("ANDROID_USER_HOME", "ANDROID_EMULATOR_HOME", "ANDROID_SDK_HOME")
    return [name for name in names if environ.get(name)]


def provision(directory, adb, run=subprocess.run):
    """Create directory/adbkey and adbkey.pub unless both exist. Returns True if it created them."""
    private = directory / "adbkey"
    public = directory / "adbkey.pub"
    if private.is_file() and private.stat().st_size and public.is_file() and public.stat().st_size:
        return False
    directory.mkdir(mode=0o700, parents=True, exist_ok=True)
    # A half-written pair is as bad as none: adb and the emulator would disagree again.
    private.unlink(missing_ok=True)
    public.unlink(missing_ok=True)
    run([str(adb), "keygen", str(private)], check=True, stdout=subprocess.DEVNULL, timeout=60)
    if not (private.is_file() and public.is_file()):
        raise RuntimeError(f"adb keygen did not write {private} and {public}")
    return True


def main(argv=None, environ=None, run=subprocess.run):
    environ = os.environ if environ is None else environ
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--adb", type=Path, default=default_adb(environ), help="adb executable")
    parser.add_argument("--directory", type=Path, default=user_directory(environ), help="adb key folder")
    args = parser.parse_args(argv)
    redirected = overrides(environ)
    if redirected:
        # adb and the emulator resolve these differently; provisioning one folder would not cover both.
        print(f"Unset {', '.join(redirected)}: managed emulators here read keys from ~/.android.", file=sys.stderr)
        return 1
    if args.adb is None:
        print("Set ANDROID_HOME or pass --adb.", file=sys.stderr)
        return 1
    created = provision(args.directory, args.adb, run=run)
    state = "created" if created else "already present"
    print(f"adb key {state}: {args.directory / 'adbkey.pub'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
