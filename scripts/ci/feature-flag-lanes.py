#!/usr/bin/env python3
"""Pick and run the feature flag acceptance lanes (.github/workflows/feature-flag-acceptance.yml).

A pull request runs only the lanes whose flag or code it changes. Changes to Kotlin comments run
nothing. The daily run on main and a run started by hand run every lane.

Lanes on the same emulator share one job, so the app is built once per device instead of once per lane.

  feature-flag-lanes.py plan          compare HEAD with its first parent and write `devices`
                                      to $GITHUB_OUTPUT; $EVENT other than pull_request picks every lane
  feature-flag-lanes.py run LANE...   run the lanes in order and fail if any fails, skips or is empty
"""

from __future__ import annotations

import json
import os
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from fnmatch import fnmatchcase
from pathlib import Path

PHONE = "flagshipPhoneApi37"
TABLET = "largeScreenTabletApi37"
E2E = "app.logdate.client.e2e"
SURFACES = f"{E2E}.osintegration.OsSurfaceScreenshotsTest"
QUIET_SAVE_NOTIFICATION = (
    f"{E2E}.QuietSaveRuntimeE2ETest#nativeQuietRecordingIsSavedWhileLockedAndOpensFromItsNotification"
)
RUNNER_ARGUMENT = "-Pandroid.testInstrumentationRunnerArguments.logdate."
NO_PASSKEY_PROVIDER = ["-Plogdate.skipPasskeyTestProvider=true"]

DEFAULTS = [f"{E2E}.osintegration.OsSurfaceDefaultsTest"]
OS_SURFACES = [
    f"{SURFACES}#{name}"
    for name in (
        "transferLiveUpdates",
        "syncLiveUpdate",
        "notificationQuickReply",
        "captureWidgetInPicker",
        "widgetRenders",
    )
]
PENDING_SURFACES = [
    f"{SURFACES}#{name}"
    for name in ("quickSettingsTilesAndLiveUpdate", "recordVoiceTileShowsRecordingWindow", "recordingBubble")
]
PLACES = [f"{E2E}.PlacesBetaSettingsE2ETest", f"{E2E}.PlacesBetaSettingsWindowsTest"]

# lane: (device, tests, extra Gradle arguments). The emulator starts every lane from the same clean
# snapshot. Lanes that need the passkey provider come first, so the app is repackaged at most once.
LANES = {
    # A fresh installation, before any test turns a flag on: flag-gated components follow defaults.
    "defaults-phone": (PHONE, DEFAULTS, []),
    "defaults-tablet": (TABLET, DEFAULTS, []),
    # The journal key's Block Store copy against real Google Play services.
    "platform-key-backup": (PHONE, [f"{E2E}.PlatformKeyBackupE2ETest"], []),
    # Native capture of a quiet recording, saved while locked, opened from its notification, and
    # acknowledged once by Home; on the phone, also a slow encoder that must not shorten the quiet window.
    "quiet-save-phone": (PHONE, [f"{E2E}.QuietSaveRuntimeE2ETest"], []),
    "quiet-save-tablet": (TABLET, [QUIET_SAVE_NOTIFICATION], []),
    "quiet-save-opt-out": (PHONE, [QUIET_SAVE_NOTIFICATION], [f"{RUNNER_ARGUMENT}quietSaveOptOut=true"]),
    # Notifications denied: Quiet Save still saves the recording and leaves it for Home to acknowledge.
    "quiet-save-no-notification": (
        PHONE,
        [QUIET_SAVE_NOTIFICATION],
        [f"{RUNNER_ARGUMENT}quietSaveNotification=false"],
    ),
    # The Places beta switch in Labs, Places on Home and as its own page, at phone and tablet sizes.
    "places-phone": (PHONE, PLACES, []),
    "places-tablet": (TABLET, PLACES, []),
    # Every button of the carousel editor, and a carousel saved to the photo library and handed to the share sheet.
    "carousel-phone": (PHONE, [f"{E2E}.CarouselSaveAndShareE2ETest", f"{E2E}.CarouselEditorE2ETest"], []),
    # Deleted entries' photos leave the phone a day later, unless a carousel or another entry uses them.
    "deleted-media-phone": (PHONE, [f"{E2E}.DeletedMediaCleanupE2ETest"], []),
    # Live Updates, quick reply on capture nudges, and the lock screen Capture widget.
    "os-surfaces-phone": (PHONE, OS_SURFACES, NO_PASSKEY_PROVIDER),
    "os-surfaces-tablet": (TABLET, OS_SURFACES, NO_PASSKEY_PROVIDER),
    # Quick Settings tiles and the recording bubble.
    "pending-surfaces-phone": (PHONE, PENDING_SURFACES, NO_PASSKEY_PROVIDER),
    "pending-surfaces-tablet": (TABLET, PENDING_SURFACES, NO_PASSKEY_PROVIDER),
}


def lanes_named(*prefixes):
    return {lane for lane in LANES if lane.startswith(prefixes)}


# The lanes that read each flag. A flag that no lane reads is absent and runs nothing.
FLAG_LANES = {
    "QUICK_SETTINGS_TILES": lanes_named("defaults", "pending-surfaces"),
    "RECORDING_BUBBLE": lanes_named("defaults", "pending-surfaces"),
    "APP_FUNCTIONS": lanes_named("defaults"),
    "LOCK_SCREEN_CAPTURE_WIDGET": lanes_named("defaults", "os-surfaces"),
    "LIVE_UPDATES": lanes_named("os-surfaces", "pending-surfaces"),
    "NOTIFICATION_QUICK_REPLY": lanes_named("os-surfaces"),
    "QUIET_SAVE": lanes_named("quiet-save"),
    "PLACES_BETA": lanes_named("places"),
    "HUMAN_LOCATION_HISTORY": lanes_named("places"),
    "CANVAS_EDITOR": lanes_named("carousel"),
    "PLATFORM_KEY_BACKUP": lanes_named("platform-key-backup"),
}

FLAGS_DIRECTORY = "client/datastore/src/commonMain/kotlin/app/logdate/client/datastore/featureflags/"
FLAGS_FILE = FLAGS_DIRECTORY + "FeatureFlag.kt"
ANDROID_TESTS = "app/android-main/src/androidTest/"
# Two short lanes on one emulator prove the build, the emulator and running lanes one after another.
HARNESS_LANES = {"defaults-phone", "platform-key-backup"}

# `*` also matches `/`. The workflow's `paths` must let every pattern here start a run
# (scripts/ci/tests/test_feature_flag_lanes.py checks it).
PATH_LANES = [
    (FLAGS_DIRECTORY + "*", set(LANES)),
    (
        "app/compose-main/src/androidMain/kotlin/app/logdate/client/platform/PlatformComponentToggler.kt",
        lanes_named("defaults", "os-surfaces", "pending-surfaces"),
    ),
    (ANDROID_TESTS + "*/osintegration/OsSurfaceDefaultsTest.kt", lanes_named("defaults")),
    (ANDROID_TESTS + "*/osintegration/OsSurfaceScreenshotsTest.kt", lanes_named("os-", "pending-")),
    (ANDROID_TESTS + "*/osintegration/OsSurfaceCapture.kt", lanes_named("defaults", "os-", "pending-")),
    (ANDROID_TESTS + "*/osintegration/WidgetRenders.kt", lanes_named("os-surfaces")),
    (ANDROID_TESTS + "*/QuietSave*", lanes_named("quiet-save")),
    (ANDROID_TESTS + "*/PlacesBeta*", lanes_named("places")),
    (ANDROID_TESTS + "*/Carousel*", lanes_named("carousel")),
    (ANDROID_TESTS + "*/CanvasOnAndroid.kt", lanes_named("carousel")),
    ("client/feature/postcards/src/*Main/*", lanes_named("carousel")),
    # An erased file can't be recovered, so any code that decides what is erased runs its lane.
    (ANDROID_TESTS + "*/DeletedMediaCleanupE2ETest.kt", lanes_named("deleted-media")),
    ("app/compose-main/src/androidMain/kotlin/app/logdate/client/storage/*", lanes_named("deleted-media")),
    ("client/media/src/androidMain/kotlin/app/logdate/client/media/storage/*", lanes_named("deleted-media")),
    ("client/data/src/*Main/kotlin/app/logdate/client/data/restore/*MediaOwnerCensus*", lanes_named("deleted-media")),
    ("client/data/src/commonMain/kotlin/app/logdate/client/data/media/IndexedMediaLeftovers.kt", lanes_named("deleted-media")),
    (ANDROID_TESTS + "*/PlatformKeyBackupE2ETest.kt", lanes_named("platform-key-backup")),
    # Losing the journal key loses the journal, so any key or backup code runs its lane.
    ("client/device/src/androidMain/*/crypto/*", lanes_named("platform-key-backup")),
    ("client/device/src/commonMain/*/crypto/*", lanes_named("platform-key-backup")),
    ("client/device/src/androidMain/*/restore/*", lanes_named("platform-key-backup")),
    ("client/device/src/commonMain/*/restore/*", lanes_named("platform-key-backup")),
    ("app/android-main/src/main/res/xml/backup_rules.xml", lanes_named("platform-key-backup")),
    (".github/workflows/feature-flag-acceptance.yml", HARNESS_LANES),
    (".github/actions/size-managed-emulator/*", HARNESS_LANES),
    ("scripts/ci/size-managed-emulator.py", HARNESS_LANES),
    ("scripts/ci/feature-flag-lanes.py", HARNESS_LANES),
]

# Strings come first, so a `//` inside one is not read as a comment.
STRING_OR_COMMENT = re.compile(
    r'(?P<string>""".*?"""|"(?:\\.|[^"\\\n])*")|//[^\n]*|/\*.*?\*/', re.S
)
FLAG_ENTRY = re.compile(r"\b([A-Z][A-Z0-9_]+)\s*\(([^()]*)\)\s*,?")


def code_only(source):
    """Kotlin source without comments, with whitespace collapsed."""
    return " ".join(STRING_OR_COMMENT.sub(lambda m: m.group("string") or " ", source).split())


def lanes_for_flags(before, after):
    """The lanes for a change to FeatureFlag.kt: those of the flags it edits, or all for other code."""
    before, after = code_only(before), code_only(after)
    if FLAG_ENTRY.sub("", before).split() != FLAG_ENTRY.sub("", after).split():
        return set(LANES)
    old, new = dict(FLAG_ENTRY.findall(before)), dict(FLAG_ENTRY.findall(after))
    changed = {flag for flag in old.keys() | new.keys() if old.get(flag) != new.get(flag)}
    return set().union(*(FLAG_LANES.get(flag, set()) for flag in changed))


def lanes_for(changes):
    """The lanes for changes, a map from path to its (before, after) text."""
    chosen = set()
    for path, (before, after) in changes.items():
        if path.endswith(".kt") and code_only(before) == code_only(after):
            continue
        if path == FLAGS_FILE:
            chosen |= lanes_for_flags(before, after)
            continue
        for pattern, lanes in PATH_LANES:
            if fnmatchcase(path, pattern):
                chosen |= lanes
    return chosen


def by_device(chosen):
    """Group lanes into one job per emulator, keeping the order of LANES."""
    groups = {}
    for lane, (device, _, _) in LANES.items():
        if lane in chosen:
            groups.setdefault(device, []).append(lane)
    names = {PHONE: "phone", TABLET: "tablet"}
    return [
        {"name": names[device], "device": device, "lanes": " ".join(lanes)} for device, lanes in groups.items()
    ]


def git(*arguments):
    return subprocess.run(["git", *arguments], check=True, capture_output=True, text=True).stdout


def text_at(revision, path):
    if not git("ls-tree", "--name-only", revision, "--", path).strip():
        return ""
    return git("show", f"{revision}:{path}")


def changes_in_head():
    """The changes a pull request's merge commit makes to its base branch, for paths that matter here."""
    paths = git("diff", "--name-only", "--no-renames", "HEAD^1", "HEAD").splitlines()
    return {
        path: (text_at("HEAD^1", path), text_at("HEAD", path))
        for path in paths
        if any(fnmatchcase(path, pattern) for pattern, _ in PATH_LANES)
    }


def plan():
    chosen = lanes_for(changes_in_head()) if os.environ["EVENT"] == "pull_request" else set(LANES)
    devices = by_device(chosen)
    for device in devices:
        print(f"{device['name']}: {device['lanes']}")
    if not devices:
        print("::notice::This change doesn't touch a flag or code that these lanes check.")
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        output.write(f"devices={json.dumps(devices)}\n")
    return 0


BUILD = Path("app/android-main/build")
RESULTS = BUILD / "outputs/androidTest-results/managedDevice"
CAPTURES = [
    BUILD / "outputs/managed_device_android_test_additional_output",
    BUILD / "intermediates/managed_device_android_test_additional_output",
]
KEPT = Path("build/feature-flag-acceptance")
LANE_TIMEOUT_SECONDS = 45 * 60
FAILURE_LINES = 40

# What the test task installs. Building it first lets the compilers' memory go before an emulator starts.
APP_TASKS = [
    f":app:android-main:{task}"
    for task in ("assembleDebug", "assembleDebugAndroidTest", "makeApkFromBundleForDebug")
]
BUILD_ARGUMENTS = ["-Plogdate.androidTestOrchestrator=false", "-Plogdate.androidTestCoverage=false"]
# Packaging nothing new needs far less than the 5 GB a build gets (.github/actions/fit-gradle-to-runner).
TEST_HEAP = "-Dorg.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1536M -Dfile.encoding=UTF-8 --enable-native-access=ALL-UNNAMED"


def build_command(lane):
    _, _, extra = LANES[lane]
    return ["./gradlew", *APP_TASKS, *BUILD_ARGUMENTS, *extra, "--max-workers=2", "--console=plain"]


def build_app(lane):
    """Build what a lane installs, then end the build's daemons. Returns why it failed, or None.

    A Gradle daemon and a Kotlin compiler that have built the app hold about 8 GB. Beside a 4 GB phone
    that is more than a hosted runner has, and GitHub shuts a runner that runs out of memory down.
    """
    status = subprocess.run(build_command(lane), timeout=LANE_TIMEOUT_SECONDS).returncode
    subprocess.run(["./gradlew", "--stop"], check=False)
    subprocess.run(["pkill", "-f", "org.jetbrains.kotlin.daemon.KotlinCompileDaemon"], check=False)
    return f"The app didn't build: Gradle exited with {status}" if status else None


def gradle_command(lane):
    device, tests, extra = LANES[lane]
    return [
        "./gradlew",
        TEST_HEAP,
        f":app:android-main:{device}DebugAndroidTest",
        *BUILD_ARGUMENTS,
        f"{RUNNER_ARGUMENT}osSurfaceTimeoutMs=30000",
        f"-Plogdate.androidTestClass={','.join(tests)}",
        "-Pandroid.experimental.testOptions.managedDevices.maxConcurrentDevices=1",
        *extra,
        "--max-workers=2",
        "--continue",
        "--console=plain",
    ]


def result_problem(results):
    """Why the results in a directory don't count as a pass, or None. A skipped test is not a pass."""
    cases = [case for report in sorted(results.rglob("TEST-*.xml")) for case in ET.parse(report).getroot().iter("testcase")]
    outcomes = {}
    for case in cases:
        tags = {child.tag for child in case}
        outcome = next((tag for tag in ("failure", "error", "skipped") if tag in tags), "passed")
        name = f"{case.get('classname')}#{case.get('name')}"
        outcomes[name] = outcome
        print(f"{name}: {outcome}")
        for child in case:
            if child.tag in ("failure", "error") and child.text:
                print("\n".join(child.text.strip().splitlines()[:FAILURE_LINES]))
    if not cases:
        return "wrote no test results"
    bad = [f"{name} {outcome}" for name, outcome in outcomes.items() if outcome != "passed"]
    return "; ".join(bad) or None


def run_lane(lane):
    for directory in [RESULTS, *CAPTURES]:
        shutil.rmtree(directory, ignore_errors=True)
    status = subprocess.run(gradle_command(lane), timeout=LANE_TIMEOUT_SECONDS).returncode
    problem = result_problem(RESULTS)
    # The next lane replaces these directories, so each lane's results and captures are moved aside.
    for directory in [RESULTS, *CAPTURES]:
        if directory.exists():
            target = KEPT / lane / directory.relative_to(BUILD)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.move(directory, target)
    return problem or (f"Gradle exited with {status}" if status else None)


def run(lanes):
    problems = {}
    built = None
    for position, lane in enumerate(lanes):
        print(f"::group::{lane}", flush=True)
        try:
            # Arguments for the test runner don't change the app, so most lanes share one build.
            build = [argument for argument in LANES[lane][2] if not argument.startswith(RUNNER_ARGUMENT)]
            problem = build_app(lane) if build != built else None
            built = None if problem else build
            problem = problem or run_lane(lane)
        except subprocess.TimeoutExpired:
            # The emulator may still be running, so later lanes would not start clean.
            print("::endgroup::")
            problems[lane] = f"ran past {LANE_TIMEOUT_SECONDS // 60} minutes"
            problems.update({later: "did not run" for later in lanes[position + 1 :]})
            break
        print("::endgroup::")
        print(f"{lane}: {problem or 'passed'}", flush=True)
        if problem:
            problems[lane] = problem
    for lane, problem in problems.items():
        print(f"::error title={lane}::{problem}")
    return 1 if problems else 0


def main(arguments):
    if arguments == ["plan"]:
        return plan()
    if len(arguments) > 1 and arguments[0] == "run" and set(arguments[1:]) <= set(LANES):
        return run(arguments[1:])
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
