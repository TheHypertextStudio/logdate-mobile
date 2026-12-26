#!/usr/bin/env python3
"""Decide which CI checks a run needs.

A pull request runs every check unless it changes nothing but Markdown and docs/. The merge queue only
builds the change, tests included, on top of what merged since the pull request ran. When nothing merged
since then, the pull request already passed on exactly these files, so the queue skips the build. Main
runs every check again, with the shrunk release build. A pull request that changes what only a release
build can break runs that build too.

The merge queue also opens the app on an emulated phone, unless no changed file can affect the app.

Writes code, tests, release, device and harness (each "true" or "false") to $GITHUB_OUTPUT. harness says
whether the change edits the restore acceptance harness, for the restore workflow.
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

# What can break a shrunk release while debug builds and unit tests still pass.
RELEASE_ONLY = [
    "**/proguard-rules.pro",
    "client/sync/proguard-rules/**",
    "app/*/build.gradle.kts",
    "build-logic/src/main/**",
    "gradle/libs.versions.toml",
]

# What the phone app isn't built from. Any other path runs the phone test.
OUTSIDE_THE_APP = [
    "**/*.md",
    "docs/**",
    "server/**",
    "infra/**",
    "iosApp/**",
    "app/wear/**",
    "tests/load/**",
]

CI_WORKFLOW = ".github/workflows/ci.yml"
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
RELEASE = [glob_regex(p) for p in RELEASE_ONLY]
OUTSIDE = [glob_regex(p) for p in OUTSIDE_THE_APP]


def matches(files, patterns):
    return any(p.match(f) for f in files for p in patterns)


def decide(event, files, tested=False):
    """Return what a run needs.

    files is the changed paths, or None when they aren't known. tested says that a pull request run
    already passed on exactly these files.
    """
    docs_only = event == "pull_request" and files and all(DOCS_ONLY.search(f) for f in files)
    code = not (docs_only or (event == "merge_group" and tested))
    release = event == "push" or (event == "pull_request" and (files is None or matches(files, RELEASE)))
    harness = files is None or matches(files, HARNESS)
    # Asked even when the files already passed: a pull request doesn't run the phone test.
    outside = bool(files) and all(matches([f], OUTSIDE) for f in files)
    return {
        "code": code,
        "tests": code and event != "merge_group",
        "release": code and release,
        "device": event == "merge_group" and not outside,
        "harness": code and harness,
    }


def gh_json(path):
    out = subprocess.run(["gh", "api", path], check=True, capture_output=True, text=True).stdout
    return json.loads(out)


def passed_as_pull_request(artifacts, runs):
    """Say whether one of the tested-<tree> artifacts came from this repository's own CI on a pull request.

    A fork can edit its copy of ci.yml and upload any name, so its artifacts never count. runs maps a run
    ID to that run.
    """
    for artifact in artifacts:
        source = artifact.get("workflow_run") or {}
        if artifact.get("expired") or not source.get("repository_id"):
            continue
        if source.get("head_repository_id") != source["repository_id"]:
            continue
        run = runs(source["id"])
        if run.get("event") == "pull_request" and run.get("path", "").split("@")[0] == CI_WORKFLOW:
            return True
    return False


def already_tested(env):
    """Say whether a pull request run passed on the files in this merge queue commit.

    `required` uploads tested-<tree> after every check passed. A Git tree ID covers the content of every
    file, so the same ID means the same code. Any error means building again.
    """
    repo = env["REPOSITORY"]
    try:
        tree = gh_json(f"repos/{repo}/git/commits/{env['HEAD_SHA']}")["tree"]["sha"]
        found = gh_json(f"repos/{repo}/actions/artifacts?name=tested-{tree}&per_page=20")["artifacts"]
        return passed_as_pull_request(found, lambda run: gh_json(f"repos/{repo}/actions/runs/{run}"))
    except (subprocess.CalledProcessError, KeyError, ValueError) as error:
        print(f"::notice::Could not look up earlier checks, so this run builds again: {error}")
        return False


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
    tested = env.get("EVENT") == "merge_group" and already_tested(env)
    tiers = decide(env.get("EVENT", ""), files, tested)
    shown = "unknown" if files is None else f"{len(files)} changed files"
    print(f"{env.get('EVENT')}: {shown}")
    lines = []
    for name, value in tiers.items():
        print(f"{name}={str(value).lower()}")
        lines.append(f"{name}={str(value).lower()}")
    if tested:
        print("::notice::A pull request run already passed on exactly these files, so the build is skipped.")
    elif not tiers["code"]:
        print("::notice::Only Markdown and docs/ changed, so the gating jobs are skipped.")
    with open(env["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        output.write("\n".join(lines) + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
