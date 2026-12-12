#!/usr/bin/env python3
"""Exercise Android's repeatable, single-device D2D test-mode simulation.

Android recommends a source and target device for comprehensive D2D acceptance, and documents
this single-device test-mode loop for repeatable development. This harness follows its transport
setup, then requests restore explicitly with `bmgr restore`: the guide's uninstall/reinstall step
would destroy LogDate data, which this repository forbids agents from clearing. Passing this test
checks the GMS D2D transport, callback, and restored content; it does not prove setup-wizard transfer.

Guide: https://developer.android.com/identity/data/testingbackup
"""

import argparse
import importlib.util
import json
from pathlib import Path
import re
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location(
    "native_acceptance",
    ROOT / "tests/e2e/native-backup-acceptance.py",
)
HARNESS = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(HARNESS)
add_failure_note = HARNESS.add_failure_note
D2D_TRANSPORT = "com.google.android.gms/.backup.migrate.service.D2dTransport"
D2D_TEST_MODE = "backup_enable_d2d_test_mode"
GMS_BACKUP_TRANSPORT = "com.google.android.gms/.backup.BackupTransportService"
# GMS's MigrateCleaner selects the cloud transport again a few seconds after GMS registers it whenever
# it finds D2D selected ("[MigrateCleaner] D2D transport was selected, selecting cloud transport.").
# On a slow emulator that registration can come minutes after boot, after D2D was selected.
GMS_REGISTRATION_SECONDS = 300
SELECTION_SETTLE_SECONDS = 10
SELECTION_HOLD_ATTEMPTS = 3


def verify_emulator(serial):
    if not serial.startswith("emulator-"):
        raise RuntimeError("D2D acceptance requires an explicit emulator serial")
    if HARNESS.adb(serial, "shell", "getprop", "ro.kernel.qemu").strip() != b"1":
        raise RuntimeError(
            "D2D acceptance target did not identify itself as an emulator"
        )


def restore_set_token(output):
    text = output.decode(errors="replace") if isinstance(output, bytes) else output
    for line in text.splitlines():
        match = re.match(r"\s*((?:0x)?[0-9a-fA-F]+)\s*:\s*(.+)", line)
        if match and re.match(r"D2D\b", match.group(2), re.IGNORECASE):
            return match.group(1)
    raise RuntimeError("Google D2D test transport did not expose a D2D restore set")


def selected_transport(serial, timeout=180):
    transports = (
        HARNESS.adb(serial, "shell", "bmgr", "list", "transports", timeout=timeout)
        .decode()
        .splitlines()
    )
    selected = [
        line.lstrip()[2:].strip()
        for line in transports
        if line.lstrip().startswith("* ")
    ]
    return selected[0] if len(selected) == 1 else None


def source_fixture(serial):
    return HARNESS.adb(
        serial,
        "exec-out",
        "run-as",
        HARNESS.PACKAGE,
        "cat",
        "no_backup/native-backup-fixture.json",
    )


def require_empty_source(serial):
    packages = (
        HARNESS.adb(serial, "shell", "pm", "list", "packages", HARNESS.PACKAGE)
        .decode()
        .splitlines()
    )
    if "package:" + HARNESS.PACKAGE in packages and HARNESS.contains_user_content(
        HARNESS.package_user_files(serial)
    ):
        raise RuntimeError(
            "Use a fresh emulator for D2D acceptance; the installed app contains retained user data"
        )


def restore_discovery_timeout(deadline):
    remaining = deadline - HARNESS.time.monotonic()
    if remaining <= 0:
        raise RuntimeError(
            "Google D2D restore-set discovery exceeded its 60-second deadline"
        )
    return remaining


def select_d2d_restore_transport(serial, deadline=None):
    HARNESS.adb(
        serial,
        "shell",
        "bmgr",
        "transport",
        GMS_BACKUP_TRANSPORT,
        timeout=60 if deadline is None else restore_discovery_timeout(deadline),
    )
    if (
        selected_transport(
            serial,
            timeout=180 if deadline is None else restore_discovery_timeout(deadline),
        )
        != GMS_BACKUP_TRANSPORT
    ):
        raise RuntimeError(
            "Google backup transport was not selected for D2D test-mode restore"
        )


def wait_for_d2d_restore_set(serial, output):
    deadline = HARNESS.time.monotonic() + 60
    sets, last_failure, failure = b"", None, None
    attempts, ready = 0, False
    try:
        select_d2d_restore_transport(serial, deadline=deadline)
        while True:
            try:
                timeout = restore_discovery_timeout(deadline)
            except RuntimeError as expired:
                raise expired from last_failure
            attempts += 1
            try:
                sets = HARNESS.adb(
                    serial, "shell", "bmgr", "list", "sets", timeout=timeout
                )
                restore_discovery_timeout(deadline)
                token = restore_set_token(sets)
            except (RuntimeError, OSError, subprocess.SubprocessError) as error:
                last_failure = error
            else:
                ready = True
                return token
            remaining = deadline - HARNESS.time.monotonic()
            if remaining > 0:
                HARNESS.time.sleep(min(1, remaining))
    except BaseException as error:
        failure = error
        raise
    finally:
        try:
            HARNESS.private_file(output / "d2d-restore-sets.log", sets)
            HARNESS.private_file(
                output / "d2d-restore-readiness.json",
                json.dumps(
                    {
                        "ready": ready,
                        "attempts": attempts,
                        "lastFailure": f"{type(last_failure).__name__}: {last_failure}"
                        if last_failure
                        else None,
                        "failure": f"{type(failure).__name__}: {failure}"
                        if failure
                        else None,
                    }
                ).encode(),
            )
        except Exception as diagnostic_error:
            if failure is None:
                raise
            add_failure_note(
                failure,
                f"D2D readiness diagnostics could not be retained: {type(diagnostic_error).__name__}",
            )


def select_d2d_transport(serial, attempts=30, output=None):
    registered = None
    selection = None
    for attempt in range(attempts):
        try:
            registered = (
                HARNESS.adb(serial, "shell", "bmgr", "list", "transports", timeout=60)
                .decode()
                .splitlines()
            )
            if any(line.lstrip("* ").strip() == D2D_TRANSPORT for line in registered):
                selection = HARNESS.adb(
                    serial, "shell", "bmgr", "transport", D2D_TRANSPORT, timeout=60
                )
                initialized = HARNESS.adb(
                    serial, "shell", "bmgr", "init", D2D_TRANSPORT, timeout=60
                )
                if output is not None:
                    HARNESS.private_file(
                        output / f"d2d-init-{attempt + 1}.log", initialized
                    )
                results = [
                    line.strip().partition(b":")[2].strip()
                    for line in initialized.splitlines()
                    if line.strip().startswith(b"Initialization result:")
                ]
                if results == [b"0"] and selected_transport(serial) == D2D_TRANSPORT:
                    return
        except Exception as error:
            if attempt + 1 == attempts:
                raise RuntimeError(
                    "Google D2D transport could not be selected and initialized"
                ) from error
        if attempt + 1 < attempts:
            HARNESS.time.sleep(1)
    raise RuntimeError(
        "Google D2D transport is not available, was not selected, or initialization failed; "
        f"registered={registered!r}, selection={selection!r}"
    )


def listed_transports(serial, timeout=60):
    return [
        line.lstrip("* ").strip()
        for line in HARNESS.adb(
            serial, "shell", "bmgr", "list", "transports", timeout=timeout
        )
        .decode()
        .splitlines()
    ]


def wait_for_gms_backup_transport(serial, seconds=GMS_REGISTRATION_SECONDS):
    """Wait until GMS has registered its cloud transport, so its cleanup runs before D2D is selected."""
    deadline = HARNESS.time.monotonic() + seconds
    while GMS_BACKUP_TRANSPORT not in listed_transports(serial):
        if HARNESS.time.monotonic() >= deadline:
            print(
                "GMS's cloud backup transport did not register; selecting Google D2D anyway",
                file=sys.stderr,
                flush=True,
            )
            return False
        HARNESS.time.sleep(2)
    return True


def hold_d2d_transport(
    serial,
    output=None,
    attempts=SELECTION_HOLD_ATTEMPTS,
    settle=SELECTION_SETTLE_SECONDS,
):
    """Select D2D and confirm it is still selected after GMS's cleanup had time to run."""
    current = None
    for attempt in range(attempts):
        folder = output
        if output is not None and attempt:
            folder = output / f"d2d-reselect-{attempt}"
            folder.mkdir(mode=0o700)
        select_d2d_transport(serial, output=folder)
        HARNESS.time.sleep(settle)
        current = selected_transport(serial)
        if current == D2D_TRANSPORT:
            return
        print(
            f"Backup transport changed from Google D2D to {current!r} after selection",
            file=sys.stderr,
            flush=True,
        )
    raise RuntimeError(
        "Google D2D transport did not stay selected after "
        f"{attempts} selections; last selected={current!r}"
    )


def capture_transport_failure(serial, output):
    errors = []
    commands = {
        "d2d-backup-state.log": ("shell", "dumpsys", "backup"),
        "d2d-logcat.log": ("logcat", "-d", "-b", "all", "-t", "4000"),
    }
    for name, command in commands.items():
        try:
            HARNESS.private_file(
                output / name, HARNESS.adb(serial, *command, timeout=30)
            )
        except Exception as error:
            errors.append(f"{name}: {error}")
    if errors:
        try:
            HARNESS.private_file(
                output / "d2d-diagnostic-errors.log", "\n".join(errors).encode()
            )
        except Exception:
            print("D2D diagnostic output could not be retained", file=sys.stderr)


class GmsRestartedDuringBackup(RuntimeError):
    """Google Play services restarted (usually for a module update) and dropped the D2D transport."""


# GMS restarts itself for module updates in the first minutes on a Play image; the restart kills the
# bound D2D transport and the in-flight backup ends in "Transport error" (EPIPE in PFTBT).
GMS_RESTART_MARKERS = (
    b"Module config changed, forcing restart",
    b"D2dTransportService#",
)


def gms_restarted_during_backup(serial):
    """True when logcat shows GMS restarting and the D2D transport binding dying."""
    try:
        events = HARNESS.adb(
            serial,
            "logcat",
            "-d",
            "-b",
            "all",
            "-t",
            "4000",
            "ChimeraModuleLdr:I",
            "TransportConnection:E",
            "*:S",
            timeout=30,
        )
    except Exception:
        return False
    if not isinstance(events, bytes):
        return False
    restarted = GMS_RESTART_MARKERS[0] in events
    binding_died = any(
        GMS_RESTART_MARKERS[1] in line
        and (b"Binding died" in line or b"Service disconnected" in line)
        for line in events.splitlines()
    )
    return restarted and binding_died


def d2d_backup_timeout(deadline):
    remaining = deadline - HARNESS.time.monotonic()
    if remaining <= 0:
        raise RuntimeError("Google D2D native backup exceeded its 180-second deadline")
    return remaining


def backup_d2d_source(serial, output):
    deadline = HARNESS.time.monotonic() + 180
    if (
        selected_transport(serial, timeout=d2d_backup_timeout(deadline))
        != D2D_TRANSPORT
    ):
        raise RuntimeError(
            "Google D2D transport is not uniquely selected immediately before native backup"
        )
    # Match Android Studio's backup tooling: a newly initialized transport needs
    # a full package-manager metadata snapshot, not an incremental baseline.
    backup = HARNESS.adb(
        serial,
        "shell",
        "bmgr",
        "backupnow",
        "@pm@",
        HARNESS.PACKAGE,
        "--non-incremental",
        "--monitor-verbose",
        timeout=d2d_backup_timeout(deadline),
    )
    HARNESS.private_file(output / "d2d-backup.log", backup)
    d2d_backup_timeout(deadline)
    required = [
        b"Package @pm@ with result: Success",
        f"Package {HARNESS.PACKAGE} with result: Success".encode(),
        b"Backup finished with result: Success",
    ]
    if not all(result in backup for result in required):
        retain_transport_failure(serial, output, "backup")
        if b"Transport error" in backup and gms_restarted_during_backup(serial):
            raise GmsRestartedDuringBackup(
                "Google D2D test transport did not complete the native backup: "
                "Google Play services restarted and dropped the transport"
            )
        raise RuntimeError(
            "Google D2D test transport did not complete the native backup"
        )


def restore_device_settings(
    serial, previous_transport, previous_mode, backup_was_enabled
):
    errors = []
    try:
        if previous_mode in (b"", b"null"):
            HARNESS.adb(serial, "shell", "settings", "delete", "secure", D2D_TEST_MODE)
        else:
            HARNESS.adb(
                serial,
                "shell",
                "settings",
                "put",
                "secure",
                D2D_TEST_MODE,
                previous_mode.decode(),
            )
    except Exception as error:
        errors.append(f"D2D test-mode setting: {error}")
    try:
        HARNESS.adb(
            serial,
            "shell",
            "bmgr",
            "transport",
            previous_transport or GMS_BACKUP_TRANSPORT,
            timeout=60,
        )
    except Exception as error:
        errors.append(f"backup transport: {error}")
    try:
        if not backup_was_enabled:
            HARNESS.adb(serial, "shell", "bmgr", "enable", "false")
    except Exception as error:
        errors.append(f"backup enablement: {error}")
    if errors:
        raise RuntimeError(
            "Could not restore the emulator's original backup settings: "
            + "; ".join(errors)
        )


def retain_transport_failure(serial, output, phase):
    # The package-manager backup can fail before the application's agent is called.
    # Keep bounded transport evidence without replacing the failed acceptance result.
    try:
        evidence = HARNESS.adb(
            serial,
            "shell",
            "logcat",
            "-d",
            "-t",
            "500",
            "-v",
            "threadtime",
            "BackupManagerService:V",
            "Backup:V",
            "PFTBT:V",
            "*:S",
            timeout=30,
        )
    except (OSError, subprocess.SubprocessError) as error:
        evidence = (
            f"Transport diagnostics unavailable: {type(error).__name__}\n".encode()
        )
    HARNESS.private_file(output / f"d2d-{phase}-transport.log", evidence)


def back_up_through_d2d(serial, output):
    """Back up through D2D, retrying once when GMS restarted itself mid-backup.

    The retry selects and verifies D2D again, and backup_d2d_source still refuses to start unless
    D2D is the only selected transport, so the transfer never goes through the cloud transport.
    """
    try:
        backup_d2d_source(serial, output)
    except GmsRestartedDuringBackup as restarted:
        print(
            f"{restarted}; selecting Google D2D again and retrying once",
            file=sys.stderr,
            flush=True,
        )
        retry = output / "d2d-retry"
        retry.mkdir(mode=0o700)
        wait_for_gms_backup_transport(serial)
        hold_d2d_transport(serial, output=retry)
        backup_d2d_source(serial, retry)


def exercise_d2d(serial, app_apk, test_apk, output):
    verify_emulator(serial)
    if not app_apk.is_file() or not test_apk.is_file():
        raise RuntimeError("Both debug and instrumentation APKs must exist")
    require_empty_source(serial)
    output.mkdir(mode=0o700, parents=True, exist_ok=False)
    HARNESS.ensure_emulator_setup_complete(serial)
    previous_transport = selected_transport(serial)
    if previous_transport is None:
        raise RuntimeError(
            "The emulator's original backup transport is missing or ambiguous"
        )
    previous_mode = HARNESS.adb(
        serial, "shell", "settings", "get", "secure", D2D_TEST_MODE
    ).strip()
    backup_was_enabled = (
        b"currently enabled" in HARNESS.adb(serial, "shell", "bmgr", "enabled").lower()
    )
    try:
        HARNESS.adb(serial, "shell", "bmgr", "enable", "true")
        HARNESS.adb(serial, "shell", "settings", "put", "secure", D2D_TEST_MODE, "1")
        HARNESS.adb(serial, "install", "-r", "-t", str(app_apk.resolve()))
        HARNESS.adb(serial, "install", "-r", "-t", str(test_apk.resolve()))
        HARNESS.probe(serial, "seed", output / "source-seed.log")
        raw_fixture = source_fixture(serial)
        metadata = json.loads(raw_fixture)
        HARNESS.private_file(output / "source-fixture.json", raw_fixture)

        # The prepared app is the source of truth; select/init the test transport after setup.
        wait_for_gms_backup_transport(serial)
        hold_d2d_transport(serial, output=output)
        back_up_through_d2d(serial, output)

        HARNESS.probe(
            serial, "post-backup-mutation", output / "post-backup-mutation.log"
        )
        token = wait_for_d2d_restore_set(serial, output)
        HARNESS.adb(serial, "shell", "am", "force-stop", HARNESS.PACKAGE)
        restore = HARNESS.adb(
            serial, "shell", "bmgr", "restore", token, HARNESS.PACKAGE, timeout=180
        )
        HARNESS.private_file(output / "d2d-restore.log", restore)
        if b"restoreFinished: 0" not in restore:
            retain_transport_failure(serial, output, "restore")
            raise RuntimeError(
                "Google D2D test transport did not complete native restore"
            )

        HARNESS.adb(serial, "install", "-r", "-t", str(test_apk.resolve()))
        HARNESS.probe(
            serial, "native-restore-status", output / "d2d-callback-status.log"
        )
        HARNESS.probe(
            serial,
            "verify-in-place",
            output / "d2d-restored-content.log",
            metadata,
            recording_transport="d2d",
        )
        print(
            "Google D2D test-mode backup, restore callback, and restored content passed",
            flush=True,
        )
    except Exception:
        capture_transport_failure(serial, output)
        raise
    finally:
        restore_device_settings(
            serial, previous_transport, previous_mode, backup_was_enabled
        )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--emulator", required=True, type=HARNESS.emulator_serial)
    parser.add_argument("--app-apk", required=True, type=Path)
    parser.add_argument("--test-apk", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    options = parser.parse_args()
    exercise_d2d(options.emulator, options.app_apk, options.test_apk, options.output)


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, ValueError, json.JSONDecodeError) as error:
        print(f"D2D acceptance failed: {error}", file=sys.stderr)
        raise SystemExit(1) from error
