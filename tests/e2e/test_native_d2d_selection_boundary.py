import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location(
    "d2d_boundary", Path(__file__).with_name("native-d2d-acceptance.py")
)
D2D = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(D2D)


def success():
    return (
        f"Package @pm@ with result: Success\nPackage {D2D.HARNESS.PACKAGE} with result: Success\n"
        "Backup finished with result: Success\n"
    ).encode()


class D2dSelectionBoundaryTest(unittest.TestCase):
    def test_ambiguous_original_transport_refuses_before_mutating_backup_settings(self):
        commands = []

        def adb(serial, *args, **kwargs):
            commands.append(args)
            if args == ("shell", "bmgr", "list", "transports"):
                return (
                    "* " + D2D.D2D_TRANSPORT + "\n* " + D2D.GMS_BACKUP_TRANSPORT
                ).encode()
            return b"null"

        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            app, test = root / "app.apk", root / "test.apk"
            app.touch()
            test.touch()
            with (
                patch.object(D2D, "verify_emulator"),
                patch.object(D2D, "require_empty_source"),
                patch.object(D2D.HARNESS, "ensure_emulator_setup_complete"),
                patch.object(D2D.HARNESS, "adb", side_effect=adb),
                patch.object(
                    D2D,
                    "select_d2d_transport",
                    side_effect=RuntimeError("stop after controls"),
                ),
                patch.object(D2D, "capture_transport_failure"),
                patch.object(D2D, "restore_device_settings") as restore,
            ):
                with self.assertRaises(RuntimeError) as caught:
                    D2D.exercise_d2d("emulator-5582", app, test, root / "output")
            mutations = [
                args
                for args in commands
                if args[:3]
                in (("shell", "bmgr", "enable"), ("shell", "settings", "put"))
            ]
            self.assertEqual(
                [], mutations, "An unknown original provider must not be overwritten"
            )
            self.assertIn("ambiguous", str(caught.exception))
            restore.assert_not_called()

    def test_source_preparation_drift_is_corrected_once_immediately_before_backup(self):
        selected = [D2D.GMS_BACKUP_TRANSPORT]
        events = []

        def adb(serial, *args, **kwargs):
            if args == ("shell", "bmgr", "list", "transports"):
                events.append("read-selection")
                return (
                    "\n".join(
                        ("* " if x == selected[0] else "  ") + x
                        for x in [D2D.D2D_TRANSPORT, D2D.GMS_BACKUP_TRANSPORT]
                    )
                ).encode()
            if args[:3] == ("shell", "bmgr", "transport"):
                events.append("select")
                selected[0] = args[3]
                return b"Selected transport"
            if args[:3] == ("shell", "bmgr", "init"):
                events.append("initialize")
                return b"Initialization result: 0"
            if args[0] == "install":
                events.append("install")
                return b"Success"
            if args[:3] == ("shell", "bmgr", "backupnow"):
                events.append("backup")
                self.assertEqual(
                    D2D.D2D_TRANSPORT,
                    selected[0],
                    "Actual backup must not use preparation-drifted Cloud transport",
                )
                return success()
            if args[:3] == ("shell", "bmgr", "restore"):
                events.append("restore")
                return b"restoreFinished: 0"
            if args[:3] == ("shell", "bmgr", "enabled"):
                return b"Backup Manager is currently enabled"
            return b"null"

        def probe(serial, mode, *args, **kwargs):
            if mode == "seed":
                events.append("seed")
                # Model observed external selection drift during preparation, not its unproven actor.
                selected[0] = D2D.GMS_BACKUP_TRANSPORT

        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            app, test = root / "app.apk", root / "test.apk"
            app.touch()
            test.touch()
            with (
                patch.object(D2D, "verify_emulator"),
                patch.object(D2D, "require_empty_source"),
                patch.object(D2D.HARNESS, "ensure_emulator_setup_complete"),
                patch.object(D2D.HARNESS, "adb", side_effect=adb),
                patch.object(D2D.HARNESS, "probe", side_effect=probe),
                patch.object(
                    D2D, "source_fixture", return_value=json.dumps({}).encode()
                ),
                patch.object(D2D, "wait_for_d2d_restore_set", return_value="abc"),
                patch.object(D2D, "capture_transport_failure"),
                patch.object(D2D, "restore_device_settings") as restore,
            ):
                D2D.exercise_d2d("emulator-5582", app, test, root / "output")
                restore.assert_called_once_with(
                    "emulator-5582", D2D.GMS_BACKUP_TRANSPORT, b"null", True
                )
        self.assertEqual(1, events.count("select"))
        self.assertEqual(1, events.count("initialize"))
        self.assertEqual(1, events.count("backup"))
        self.assertLess(events.index("seed"), events.index("select"))
        self.assertLess(events.index("initialize"), events.index("backup"))
        self.assertEqual("read-selection", events[events.index("backup") - 1])

    def test_wrong_missing_or_ambiguous_transport_refuses_before_native_backup(self):
        reads = [
            b"* " + D2D.GMS_BACKUP_TRANSPORT.encode(),
            b"",
            b"* "
            + D2D.D2D_TRANSPORT.encode()
            + b"\n* "
            + D2D.GMS_BACKUP_TRANSPORT.encode(),
        ]
        for readback in reads:
            commands = []

            def adb(serial, *args, **kwargs):
                commands.append(args)
                return (
                    readback
                    if args == ("shell", "bmgr", "list", "transports")
                    else success()
                )

            with (
                self.subTest(readback=readback),
                tempfile.TemporaryDirectory() as folder,
                patch.object(D2D.HARNESS, "adb", side_effect=adb),
            ):
                with self.assertRaisesRegex(RuntimeError, "transport"):
                    D2D.backup_d2d_source("emulator-5582", Path(folder))
            self.assertFalse(
                any(args[:3] == ("shell", "bmgr", "backupnow") for args in commands)
            )

    def test_selection_read_and_backup_share_original_180_second_budget(self):
        clock, calls = [0.0], []

        def adb(serial, *args, timeout):
            calls.append((args, timeout, clock[0]))
            if args == ("shell", "bmgr", "list", "transports"):
                clock[0] += 40
                return b"* " + D2D.D2D_TRANSPORT.encode()
            clock[0] += 20
            return success()

        with (
            tempfile.TemporaryDirectory() as folder,
            patch.object(D2D.HARNESS, "adb", side_effect=adb),
            patch.object(D2D.HARNESS.time, "monotonic", side_effect=lambda: clock[0]),
        ):
            D2D.backup_d2d_source("emulator-5582", Path(folder))
        self.assertEqual(2, len(calls))
        self.assertEqual([180, 140], [timeout for _, timeout, _ in calls])
        self.assertEqual(
            1, sum(args[:3] == ("shell", "bmgr", "backupnow") for args, _, _ in calls)
        )

    def test_transport_read_timeout_propagates_and_never_starts_backup(self):
        failure = TimeoutError("selection read timed out")

        def adb(serial, *args, **kwargs):
            if args == ("shell", "bmgr", "list", "transports"):
                raise failure
            return success()

        with (
            tempfile.TemporaryDirectory() as folder,
            patch.object(D2D.HARNESS, "adb", side_effect=adb) as command,
        ):
            with self.assertRaises(TimeoutError) as caught:
                D2D.backup_d2d_source("emulator-5582", Path(folder))
            self.assertIs(failure, caught.exception)
            self.assertEqual(1, command.call_count)

    def test_late_selection_readback_never_starts_backup_or_gets_a_new_budget(self):
        clock, calls = [0.0], []

        def adb(serial, *args, timeout):
            calls.append(args)
            clock[0] = 181
            return b"* " + D2D.D2D_TRANSPORT.encode()

        with (
            tempfile.TemporaryDirectory() as folder,
            patch.object(D2D.HARNESS, "adb", side_effect=adb),
            patch.object(D2D.HARNESS.time, "monotonic", side_effect=lambda: clock[0]),
        ):
            with self.assertRaisesRegex(RuntimeError, "180-second"):
                D2D.backup_d2d_source("emulator-5582", Path(folder))
        self.assertEqual([("shell", "bmgr", "list", "transports")], calls)

    def test_late_successful_backup_is_still_failed_without_retry(self):
        clock, backups = [0.0], []

        def adb(serial, *args, timeout):
            if args == ("shell", "bmgr", "list", "transports"):
                return b"* " + D2D.D2D_TRANSPORT.encode()
            backups.append(args)
            clock[0] = 181
            return success()

        with (
            tempfile.TemporaryDirectory() as folder,
            patch.object(D2D.HARNESS, "adb", side_effect=adb),
            patch.object(D2D.HARNESS.time, "monotonic", side_effect=lambda: clock[0]),
        ):
            output = Path(folder)
            with self.assertRaisesRegex(RuntimeError, "180-second"):
                D2D.backup_d2d_source("emulator-5582", output)
            self.assertEqual(success(), (output / "d2d-backup.log").read_bytes())
        self.assertEqual(1, len(backups))


class GmsCleanupRaceTest(unittest.TestCase):
    """GMS's MigrateCleaner selects the cloud transport again shortly after GMS registers it."""

    def fake_device(self, cleanups):
        state = {"selected": D2D.GMS_BACKUP_TRANSPORT, "selects": 0, "backups": 0}

        def adb(serial, *args, **kwargs):
            if args == ("shell", "bmgr", "list", "transports"):
                return "\n".join(
                    ("* " if name == state["selected"] else "  ") + name
                    for name in [D2D.D2D_TRANSPORT, D2D.GMS_BACKUP_TRANSPORT]
                ).encode()
            if args[:3] == ("shell", "bmgr", "transport"):
                state["selects"] += 1
                state["selected"] = args[3]
                return b"Selected transport"
            if args[:3] == ("shell", "bmgr", "init"):
                return b"Initialization result: 0"
            if args[:3] == ("shell", "bmgr", "backupnow"):
                state["backups"] += 1
                self.assertEqual(D2D.D2D_TRANSPORT, state["selected"])
                return success()
            return b"null"

        def sleep(seconds):
            if cleanups and seconds == D2D.SELECTION_SETTLE_SECONDS:
                cleanups.pop()
                state["selected"] = D2D.GMS_BACKUP_TRANSPORT

        return state, adb, sleep

    def test_d2d_selected_again_after_gms_cleanup_switches_to_cloud(self):
        state, adb, sleep = self.fake_device(cleanups=[True])
        with (
            tempfile.TemporaryDirectory() as folder,
            patch.object(D2D.HARNESS, "adb", side_effect=adb),
            patch.object(D2D.HARNESS.time, "sleep", side_effect=sleep),
        ):
            output = Path(folder)
            D2D.hold_d2d_transport("emulator-5582", output=output)
            D2D.backup_d2d_source("emulator-5582", output)
            self.assertTrue((output / "d2d-init-1.log").is_file())
            self.assertTrue((output / "d2d-reselect-1" / "d2d-init-1.log").is_file())
        self.assertEqual(2, state["selects"])
        self.assertEqual(1, state["backups"])

    def test_transport_that_never_stays_selected_fails_before_backup(self):
        state, adb, sleep = self.fake_device(
            cleanups=[True] * D2D.SELECTION_HOLD_ATTEMPTS
        )
        with (
            tempfile.TemporaryDirectory() as folder,
            patch.object(D2D.HARNESS, "adb", side_effect=adb),
            patch.object(D2D.HARNESS.time, "sleep", side_effect=sleep),
        ):
            with self.assertRaisesRegex(RuntimeError, "did not stay selected"):
                D2D.hold_d2d_transport("emulator-5582", output=Path(folder))
        self.assertEqual(D2D.SELECTION_HOLD_ATTEMPTS, state["selects"])
        self.assertEqual(0, state["backups"])

    def test_selection_waits_for_gms_to_register_its_cloud_transport(self):
        reads = [b"* " + D2D.D2D_TRANSPORT.encode()] * 2 + [
            b"* " + D2D.GMS_BACKUP_TRANSPORT.encode()
        ]
        with (
            patch.object(D2D.HARNESS, "adb", side_effect=lambda *a, **k: reads.pop(0)),
            patch.object(D2D.HARNESS.time, "sleep") as sleep,
        ):
            self.assertTrue(D2D.wait_for_gms_backup_transport("emulator-5582"))
        self.assertEqual([], reads)
        self.assertEqual(2, sleep.call_count)

    def test_unregistered_cloud_transport_does_not_block_d2d_forever(self):
        clock = [0.0]

        def sleep(seconds):
            clock[0] += seconds

        with (
            patch.object(
                D2D.HARNESS, "adb", return_value=b"* " + D2D.D2D_TRANSPORT.encode()
            ),
            patch.object(D2D.HARNESS.time, "sleep", side_effect=sleep),
            patch.object(D2D.HARNESS.time, "monotonic", side_effect=lambda: clock[0]),
        ):
            self.assertFalse(
                D2D.wait_for_gms_backup_transport("emulator-5582", seconds=10)
            )


GMS_RESTART_LOGCAT = (
    b"I ChimeraModuleLdr: Module config changed, forcing restart due to module com.google.android.gms.rcs\n"
    b"E TransportConnection: D2dTransportService#9: Binding died: client UNUSABLE\n"
)
TRANSPORT_ERROR = (
    b"Package @pm@ with result: Success\nBackup finished with result: Transport error\n"
)


class GmsRestartDuringBackupTest(unittest.TestCase):
    """GMS restarts itself for module updates and drops the bound D2D transport mid-backup."""

    def fake_device(self, backups, logcat=GMS_RESTART_LOGCAT, selected=None):
        state = {"backups": 0, "selects": 0}
        selected = selected or (lambda: D2D.D2D_TRANSPORT)

        def adb(serial, *args, **kwargs):
            if args == ("shell", "bmgr", "list", "transports"):
                return "\n".join(
                    ("* " if name == selected() else "  ") + name
                    for name in [D2D.D2D_TRANSPORT, D2D.GMS_BACKUP_TRANSPORT]
                ).encode()
            if args[:3] == ("shell", "bmgr", "transport"):
                state["selects"] += 1
                return b"Selected transport"
            if args[:3] == ("shell", "bmgr", "init"):
                return b"Initialization result: 0"
            if args[:3] == ("shell", "bmgr", "backupnow"):
                state["backups"] += 1
                return backups.pop(0)
            if args[:1] == ("logcat",) and "ChimeraModuleLdr:I" in args:
                return logcat
            return b""

        return state, adb

    def run_backup(self, adb):
        with (
            tempfile.TemporaryDirectory() as folder,
            patch.object(D2D.HARNESS, "adb", side_effect=adb),
            patch.object(D2D.HARNESS.time, "sleep"),
        ):
            output = Path(folder)
            D2D.back_up_through_d2d("emulator-5582", output)
            return output, sorted(p.name for p in output.iterdir())

    def test_backup_is_retried_once_through_d2d_after_gms_restarts(self):
        state, adb = self.fake_device([TRANSPORT_ERROR, success()])
        _, retained = self.run_backup(adb)
        self.assertEqual(2, state["backups"])
        self.assertEqual(1, state["selects"])
        self.assertIn("d2d-retry", retained)

    def test_second_gms_restart_fails_without_another_retry(self):
        state, adb = self.fake_device([TRANSPORT_ERROR, TRANSPORT_ERROR])
        with self.assertRaisesRegex(RuntimeError, "Google Play services restarted"):
            self.run_backup(adb)
        self.assertEqual(2, state["backups"])

    def test_transport_error_without_a_gms_restart_is_not_retried(self):
        state, adb = self.fake_device([TRANSPORT_ERROR], logcat=b"")
        with self.assertRaisesRegex(
            RuntimeError, "did not complete the native backup$"
        ):
            self.run_backup(adb)
        self.assertEqual(1, state["backups"])

    def test_retry_still_refuses_a_transport_that_is_not_d2d(self):
        # After the restart GMS keeps switching back to its cloud transport, so the retry never backs up.
        current = {"value": D2D.D2D_TRANSPORT}
        state, adb = self.fake_device(
            [TRANSPORT_ERROR], selected=lambda: current["value"]
        )

        def adb_with_cleanup(serial, *args, **kwargs):
            result = adb(serial, *args, **kwargs)
            if args[:3] == ("shell", "bmgr", "backupnow"):
                current["value"] = D2D.GMS_BACKUP_TRANSPORT
            return result

        with self.assertRaisesRegex(
            RuntimeError, "Google D2D transport (is not available|did not stay)"
        ):
            self.run_backup(adb_with_cleanup)
        self.assertEqual(1, state["backups"])


if __name__ == "__main__":
    unittest.main()
