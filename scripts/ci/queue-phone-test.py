#!/usr/bin/env python3
"""Run the merge queue's phone test on a Mac and report it to GitHub.

Each pass looks for a commit in the merge queue that has no result yet, runs the journeys marked
"queue" in tests/e2e/android-release-journeys.json on a managed phone, and sets the commit's
"Phone test" status. A merge waits for that status. Schedule it every minute; a pass that finds
another one running, or nothing to do, ends at once. Only merge queue commits run here, because
nobody outside the project can put one there.

The emulator, its system image and its disk live in a temporary folder that is deleted afterwards.
The checkout is this script's own: each run replaces its files with the commit under test, and its
untracked configuration (google-services.json, local.properties) stays.
"""

import argparse
import contextlib
import fcntl
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import tempfile
import time

CONTEXT = "Phone test"
RETRYING = "The test machine stopped; trying again"
QUEUE_REFS = "gh-readonly-queue/main/"
DEVICE = "flagshipPhoneApi37"
MANIFEST = "tests/e2e/android-release-journeys.json"
GIB = 1024**3
NORMAL_PRESSURE = 1
MAXIMUM_SWAP_GIB = 10
RUN_LIMIT_SECONDS = 75 * 60


def gh(*arguments):
    return json.loads(subprocess.run(["gh", "api", *arguments], check=True, capture_output=True, text=True).stdout or "null")


def report(repository, sha, state, description):
    print(f"{sha[:9]} {state}: {description}", flush=True)
    gh("-X", "POST", f"repos/{repository}/statuses/{sha}", "-f", f"state={state}", "-f", f"context={CONTEXT}", "-f", f"description={description}")


def current(repository, sha):
    """The newest phone test status on a commit, or None."""
    statuses = gh(f"repos/{repository}/commits/{sha}/statuses?per_page=100")
    return next((status for status in statuses if status["context"] == CONTEXT), None)


def waiting(queue, statuses):
    """The queued commits without a result, the front of the queue first."""
    return [sha for sha in queue if (statuses.get(sha) or {}).get("state") not in ("success", "failure", "error")]


def queued(repository):
    """The commits in the merge queue, the front of the queue first."""
    refs = gh(f"repos/{repository}/git/matching-refs/heads/{QUEUE_REFS}")
    shas = [ref["object"]["sha"] for ref in refs]
    return sorted(shas, key=lambda sha: gh(f"repos/{repository}/compare/main...{sha}")["ahead_by"])


def shortage(pressure, swap_gib, free_bytes, minimum_free_gib):
    """Why this Mac can't start an emulator now, or None."""
    if pressure != NORMAL_PRESSURE or swap_gib >= MAXIMUM_SWAP_GIB:
        return "Waiting for memory on the test machine"
    if free_bytes < minimum_free_gib * GIB:
        return "Waiting for disk space on the test machine"
    return None


def journeys(manifest):
    return [journey for journey in manifest["journeys"] if journey.get("queue")]


def memory_pressure():
    return int(subprocess.run(["sysctl", "-n", "kern.memorystatus_vm_pressure_level"], check=True, capture_output=True, text=True).stdout)


def swap_gib():
    """Swap in use, from "total = 2048.00M  used = 1024.00M  free = 1024.00M"."""
    usage = subprocess.run(["sysctl", "-n", "vm.swapusage"], check=True, capture_output=True, text=True).stdout
    return float(usage.split("used = ")[1].split("M")[0]) / 1024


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


@contextlib.contextmanager
def process_group(command, **options):
    """Run command in its own process group, and leave nothing it started behind."""
    process = subprocess.Popen(command, start_new_session=True, **options)
    try:
        yield process
    finally:
        with contextlib.suppress(ProcessLookupError):
            os.killpg(process.pid, signal.SIGTERM)
        with contextlib.suppress(subprocess.TimeoutExpired):
            process.wait(timeout=30)
        with contextlib.suppress(ProcessLookupError):
            os.killpg(process.pid, signal.SIGKILL)


def run_journeys(checkout, folder, sdk, image, healthy):
    """Run the queue's journeys. Returns the titles of the ones that failed, or None if the machine ran short."""
    use_sdk(checkout, temporary_sdk(sdk, image, folder))
    home = folder / "android"
    home.mkdir()
    shutil.copy(Path.home() / ".android/debug.keystore", home)
    environment = {**os.environ, "ANDROID_USER_HOME": str(home), "ANDROID_AVD_HOME": str(home / "avd"), "ANDROID_HOME": str(folder / "sdk")}
    results = folder / "results"
    failed = []
    for journey in journeys(json.loads((checkout / MANIFEST).read_text())):
        output = checkout / "app/android-main/build/outputs/androidTest-results/managedDevice"
        shutil.rmtree(output, ignore_errors=True)
        command = [
            "./gradlew", f":app:android-main:{DEVICE}DebugAndroidTest",
            f"-Plogdate.androidTestClass={','.join(journey['classes'])}",
            "-Pandroid.testInstrumentationRunnerArguments.clearPackageData=true",
            "-Plogdate.androidTestCoverage=false",
            "--no-daemon", "--max-workers=2", "--continue", "--console=plain",
        ]
        deadline = time.monotonic() + RUN_LIMIT_SECONDS
        with process_group(command, cwd=checkout, env=environment) as process:
            while process.poll() is None and time.monotonic() < deadline:
                if not healthy():
                    return None
                time.sleep(5)
        target = results / journey["id"]
        target.mkdir(parents=True)
        for xml in output.rglob("TEST-*.xml"):
            shutil.copy(xml, target)
        check = subprocess.run(
            [sys.executable, "scripts/ci/android-acceptance-record.py", "--manifest", MANIFEST, "--results", str(results), "--check-journey", journey["id"]],
            cwd=checkout,
        )
        if check.returncode:
            failed.append(journey["title"])
    return failed


def test_commit(options, sha):
    for command in (["fetch", "-q", "origin", sha], ["switch", "-q", "--detach", "--discard-changes", sha], ["lfs", "pull"]):
        subprocess.run(["git", *command], cwd=options.checkout, check=True)
    with tempfile.TemporaryDirectory(prefix="logdate-phone-test-", dir=options.scratch) as folder:
        healthy = lambda: not shortage(memory_pressure(), swap_gib(), shutil.disk_usage(folder).free, options.stop_free_gib)
        return run_journeys(options.checkout, Path(folder), options.sdk, options.image, healthy)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--repository", required=True, help="owner/name")
    parser.add_argument("--checkout", required=True, type=Path)
    parser.add_argument("--sdk", required=True, type=Path)
    parser.add_argument("--image", required=True, help="System image folder below system-images")
    parser.add_argument("--scratch", required=True, type=Path, help="Where the temporary folder goes")
    parser.add_argument("--start-free-gib", type=int, default=30)
    parser.add_argument("--stop-free-gib", type=int, default=20)
    parser.add_argument("--commit", help="Test this commit and report nothing to GitHub")
    options = parser.parse_args(argv)

    with open(options.scratch / "logdate-phone-test.lock", "w") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            return 0
        reason = lambda: shortage(memory_pressure(), swap_gib(), shutil.disk_usage(options.scratch).free, options.start_free_gib)
        if options.commit:
            if reason():
                print(reason())
                return 1
            failed = test_commit(options, options.commit)
            print("Passed" if failed == [] else f"Did not pass: {failed or 'the machine ran short'}")
            return 0 if failed == [] else 1

        queue = queued(options.repository)
        statuses = {sha: current(options.repository, sha) for sha in queue}
        for sha in waiting(queue, statuses)[:1]:
            short = reason()
            if short:
                if (statuses[sha] or {}).get("description") != short:
                    report(options.repository, sha, "pending", short)
                return 0
            report(options.repository, sha, "pending", "Running on a phone")
            try:
                failed = test_commit(options, sha)
            except Exception as error:
                print(error, file=sys.stderr)
                again = (statuses[sha] or {}).get("description") == RETRYING
                report(options.repository, sha, "error" if again else "pending", "The test machine failed twice" if again else RETRYING)
                return 1
            if failed is None:
                report(options.repository, sha, "pending", "Waiting for memory on the test machine")
            elif failed:
                report(options.repository, sha, "failure", f"Failed: {', '.join(failed)}")
            else:
                report(options.repository, sha, "success", "Every screen opens")
    return 0


if __name__ == "__main__":
    sys.exit(main())
