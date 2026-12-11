#!/usr/bin/env python3
"""Decide which CI tiers a run needs (logdate-web docs/ci.md, "Tiered checks").

The pull request gate always runs unless a pull request changes nothing but Markdown and docs/.
The heavy tier (the shrunk release build and native restore acceptance) runs once per change, in the
merge queue, and again on main so every main commit has a full result, except that restore acceptance
skips the queue while RESTORE_GATES_QUEUE is False. CI never runs restore
acceptance on a pull request: the restore workflow runs it itself for a ready (not draft) pull request
that edits the acceptance harness, so its author can iterate without holding up the gate.

Writes code, heavy, restore and harness (each "true" or "false") to $GITHUB_OUTPUT. harness says
whether the change edits the restore acceptance harness.
"""

import json
import os
import re
import subprocess
import sys

# Files that only the restore acceptance harness reads. A ready pull request that edits one runs the
# acceptance lanes, because no other check exercises them. native-restore-acceptance.yml's
# pull_request paths must cover every entry (test_ci_changes checks it).
RESTORE_HARNESS = [
    ".github/workflows/native-restore-acceptance.yml",
    "app/android-main/src/androidTest/**/NativeBackupTransferProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeJournalFixture.kt",
    "app/android-main/src/androidTest/**/NativeTransferRuntimeChecks.kt",
    "app/android-main/src/androidTest/**/NativeSourceSession*.kt",
    "app/android-main/src/androidTest/**/NativeDeviceEnrollment*.kt",
    "app/android-main/src/androidTest/**/NativeAutomaticMediaWorkerProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeDeferredOriginalUploadProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeOriginalMediaProbe.kt",
    "app/android-main/src/androidTest/**/NativeMediaReauthenticationProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeCurrentDraftRecoveryProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeNetworkPolicyHandoff.kt",
    "app/android-main/src/androidTest/**/NativeEmulatorUiObstructions.kt",
    "app/android-main/src/androidTest/**/NativeRestoredWidgetProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeReleasedUpgradeProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeRetainedDraftShortcutProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeRetainedOfflineEditProbeTest.kt",
    "app/android-main/src/androidTest/**/NativeRestorePrivacyRuntimeTest.kt",
    "app/android-main/src/androidTest/**/NativeBackgroundCredentialCallbackTest.kt",
    "app/android-main/src/androidTest/**/NativeMissingMediaE2ETest.kt",
    "app/android-main/src/androidTest/**/ArchiveMediaRecoveryE2ETest.kt",
    "app/android-main/src/androidTest/**/ArchiveLowStorageRecoveryTest.kt",
    "app/android-main/src/androidTest/**/RestoreStateAccessibilityRuntimeTest.kt",
    "app/android-main/src/androidTest/**/RestoreTalkBackRuntimeTest.kt",
    "app/android-main/src/androidTest/**/StartupRecoveryTalkBackScenario.kt",
    "app/android-main/src/androidTest/**/CloudArchiveWorkerFixture.kt",
    "app/android-main/src/androidTest/**/RestoredJournalLockRuntimeTest.kt",
    "app/android-main/src/androidTest/**/RestoredAppLockEnrollmentRuntimeTest.kt",
    "app/android-main/src/androidTest/**/InterruptedDatabaseKeyRecoveryTest.kt",
    "app/android-main/src/androidTest/**/NativeRetainedKeyFailureTest.kt",
    "app/android-main/src/androidTest/**/LegacyPlaintextMigrationTest.kt",
    "app/android-main/src/androidTest/**/NewerJournalRecoveryRuntimeTest.kt",
    "app/android-main/src/androidTest/**/NativeRecoveryWorkStateTest.kt",
    "app/android-main/src/androidTest/**/CloudRestoreWorkPersistenceProbeTest.kt",
    "app/android-main/src/androidTest/**/AndroidSync*Runtime*.kt",
    "app/android-main/src/androidTest/**/RestoreWorkerSessionRecoveryTest.kt",
    "app/android-main/src/androidTest/**/RestoreWorkerTestBindings.kt",
    "app/android-main/src/androidTest/**/NativeRestoredEntryEditingTest.kt",
    "app/android-main/src/androidTest/**/TransferredInstallationTrustTest.kt",
    "app/android-main/src/androidTest/**/NativeTransferredPublicationProbeTest.kt",
    "app/android-main/src/androidTest/**/RestoredReminderSchedulingRuntimeTest.kt",
    "app/android-main/src/androidTest/**/RestoredAlarmDeliveryRuntimeTest.kt",
    "app/android-main/src/androidTest/**/RestoredReminderColdStartTest.kt",
    "app/android-main/src/androidTest/**/RecoveryFixtureCleanup*.kt",
    "app/android-main/src/androidTest/**/RestoredNotificationDeliveryTest.kt",
    "app/android-main/src/androidTest/**/RestoredShortcutTargetsRuntimeTest.kt",
    "app/android-main/src/androidTest/**/NativeRestoredSettingsE2ETest.kt",
    "app/android-main/src/androidTest/**/CompletedRecordingRestartTest.kt",
    "app/android-main/src/androidTest/**/CompletedRecordingColdStartTest.kt",
    "app/android-main/src/androidTest/assets/recovery/**",
    "scripts/tests/native-backup/**",
    "scripts/ci/provision-adb-key.py",
    "tests/e2e/managed-talkback-acceptance.py",
    "tests/e2e/test_managed_talkback_acceptance.py",
    "tests/e2e/managed-permission-acceptance.py",
    "tests/e2e/test_managed_permission_acceptance.py",
    "tests/e2e/managed-native-*.py",
    "tests/e2e/managed-modern-callback-acceptance.sh",
    "tests/e2e/test_managed_native*.py",
    "tools/native-restore-driver/**",
    "tests/e2e/native-talkback-touch.c",
    "tests/e2e/native-backup-acceptance.py",
    "tests/e2e/native-publication-acceptance.py",
    "tests/e2e/native-instrumentation-results.py",
    "tests/e2e/native-key-recovery-cases.json",
    "tests/e2e/native-recording-recovery-cases.json",
    "tests/e2e/native-alarm-delivery-cases.json",
    "tests/e2e/native-modern-callback-cases.json",
    "tests/e2e/native-modern-callback-driver-cases.json",
    "tests/e2e/test_native*.py",
    "tests/e2e/native-d2d-acceptance.py",
    "tests/e2e/native-missing-media-acceptance.py",
    "tests/e2e/native-storage-recovery-acceptance.py",
    "tests/e2e/native-recovery-ui-acceptance.py",
    "tests/e2e/native-permission-acceptance.py",
    "tests/e2e/native-post-transfer-acceptance.py",
    "tests/e2e/native-restore-work-restart-acceptance.py",
    "tests/e2e/native-device-enrollment-acceptance.py",
    "tests/e2e/native-automatic-media-worker-acceptance.py",
    "tests/e2e/native-media-reauthentication-acceptance.py",
    "tests/e2e/native-widget-transfer-acceptance.py",
    "tests/e2e/native-released-upgrade-acceptance.py",
    "integration/server-client-e2e/src/test/kotlin/app/logdate/integration/e2e/harness/**",
]

# Product and build code whose behavior restore acceptance verifies. A change here runs the
# acceptance lanes in the merge queue and on main.
RESTORE_PRODUCT = [
    "app/android-main/src/main/**",
    "app/compose-main/src/androidMain/**",
    "app/compose-main/src/commonMain/**",
    "client/**",
    "build-logic/src/**/GenerateAndroidShortcuts*",
    "build-logic/src/main/kotlin/app/logdate/LogDateReleasePlugin.kt",
    "scripts/ci/start-test-services.py",
    "scripts/ci/screenshot-build-cache.gradle.kts",
    "scripts/tests/ci/test-acceptance-parallelism.py",
    "server/**",
    "shared/model/**",
    "integration/server-client-e2e/build.gradle.kts",
    "build.gradle.kts",
]

# Restore acceptance is out of the merge queue (2026-12-11), per "A flaky slow lane leaves the queue,
# not CI". It failed 8 of its last 9 runs on main (2026-12-08 to 2026-12-11), in a different scenario
# almost every time, so it would have failed every queue entry whatever the entry changed. It still
# runs on every main push. Set this back to True once restore acceptance passes 10 main runs in a row.
RESTORE_GATES_QUEUE = False

DOCS_ONLY = re.compile(r"\.md$|^docs/")
# The compare API lists at most 300 files; a longer list may be missing a path that matters.
COMPARE_FILE_LIMIT = 300


def glob_regex(pattern):
    """Translate a GitHub Actions paths glob (`**`, `*`) into an anchored regular expression."""
    out = []
    i = 0
    while i < len(pattern):
        if pattern.startswith("**/", i):
            out.append("(?:.*/)?")
            i += 3
        elif pattern.startswith("**", i):
            out.append(".*")
            i += 2
        elif pattern[i] == "*":
            out.append("[^/]*")
            i += 1
        else:
            out.append(re.escape(pattern[i]))
            i += 1
    return re.compile("^" + "".join(out) + "$")


HARNESS = [glob_regex(p) for p in RESTORE_HARNESS]
PRODUCT = [glob_regex(p) for p in RESTORE_PRODUCT]


def matches(files, patterns):
    return any(p.match(f) for f in files for p in patterns)


def decide(event, files):
    """Return the tiers for a run. files is the changed paths, or None when they aren't known."""
    code = True
    if event == "pull_request" and files and all(DOCS_ONLY.search(f) for f in files):
        code = False
    heavy = event != "pull_request"
    harness = files is None or matches(files, HARNESS)
    in_queue = event != "merge_group" or RESTORE_GATES_QUEUE
    restore = heavy and in_queue and (files is None or matches(files, HARNESS + PRODUCT))
    return {"code": code, "heavy": heavy, "restore": code and restore, "harness": code and harness}


def gh_json(path):
    out = subprocess.run(["gh", "api", path], check=True, capture_output=True, text=True).stdout
    return json.loads(out)


def changed_files(env):
    event = env.get("EVENT", "")
    repo = env["REPOSITORY"]
    if event == "pull_request":
        out = subprocess.run(
            ["gh", "api", "--paginate", f"repos/{repo}/pulls/{env['NUMBER']}/files?per_page=100",
             "--jq", ".[] | .filename, (.previous_filename // empty)"],
            check=True, capture_output=True, text=True,
        ).stdout
        return [line for line in out.splitlines() if line]
    base = env.get("BASE_SHA", "")
    head = env.get("HEAD_SHA", "")
    if not base or not head or set(base) == {"0"}:
        return None
    files = gh_json(f"repos/{repo}/compare/{base}...{head}").get("files", [])
    if len(files) >= COMPARE_FILE_LIMIT:
        return None
    names = []
    for item in files:
        names.append(item["filename"])
        if item.get("previous_filename"):
            names.append(item["previous_filename"])
    return names


def main():
    env = os.environ
    files = changed_files(env)
    tiers = decide(env.get("EVENT", ""), files)
    shown = "unknown, so every tier runs" if files is None else f"{len(files)} changed files"
    print(f"{env.get('EVENT')}: {shown}")
    lines = []
    for name, value in tiers.items():
        print(f"{name}={str(value).lower()}")
        lines.append(f"{name}={str(value).lower()}")
    if not tiers["code"]:
        print("::notice::Only Markdown and docs/ changed, so the gating jobs are skipped.")
    with open(env["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        output.write("\n".join(lines) + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
