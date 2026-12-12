import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import types
import unittest
from unittest.mock import patch


spec = importlib.util.spec_from_file_location(
    "storage_acceptance",
    Path(__file__).with_name("native-storage-recovery-acceptance.py"),
)
acceptance = importlib.util.module_from_spec(spec)
spec.loader.exec_module(acceptance)


class StorageAcceptanceTest(unittest.TestCase):
    def test_storage_command_waits_for_asynchronous_platform_transition(self):
        expected = {"forced": "NORMAL", "level": "NORMAL"}
        with (
            patch.object(acceptance, "safe_target"),
            patch.object(acceptance, "adb"),
            patch.object(
                acceptance,
                "storage_state",
                side_effect=[{"forced": "NORMAL", "level": "LOW"}, expected],
            ) as read,
            patch("time.sleep"),
        ):
            acceptance.set_storage("emulator-5580", "force-not-low", expected)
        self.assertEqual(2, read.call_count)

    def test_storage_transition_deadline_preserves_the_failure(self):
        expected = {"forced": "NORMAL", "level": "NORMAL"}
        observed = {"forced": "NORMAL", "level": "LOW"}
        with (
            patch.object(acceptance, "safe_target"),
            patch.object(acceptance, "adb"),
            patch.object(acceptance, "storage_state", return_value=observed),
            patch("time.monotonic", side_effect=[0, 11]),
        ):
            with self.assertRaisesRegex(RuntimeError, "force-not-low.*observed.*LOW"):
                acceptance.set_storage("emulator-5580", "force-not-low", expected)

    def exercise(
        self, *, failure=None, initial=("UNKNOWN", "NORMAL"), reset_fails=False
    ):
        state = list(initial)
        commands = []
        stages = []

        def adb(serial, *args):
            commands.append(args)
            if args[:2] == ("shell", "dumpsys"):
                output = f"level={state[1]} lastUsableBytes=9000000000\nmForceState={state[0]}"
                return subprocess.CompletedProcess(args, 0, output.encode(), b"")
            if args[:3] == ("shell", "cmd", "devicestoragemonitor"):
                command = args[3]
                if command == "reset" and reset_fails:
                    raise RuntimeError("Storage service unavailable")
                state[:] = {
                    "force-low": ("LOW", "LOW"),
                    "force-not-low": ("NORMAL", "NORMAL"),
                    "reset": initial,
                }[command]
            return subprocess.CompletedProcess(args, 0, b"", b"")

        def instrument(serial, selector, log, extras, status_actions=None):
            mode = (
                selector.split("#")[-1]
                if "NativePreferenceDeliveryRecoveryTest#" in selector
                else extras[2]
            )
            stages.append(mode)
            if mode == failure:
                raise RuntimeError("Instrumentation failed")
            if status_actions:
                self.assertEqual(["LOW", "LOW"], state)
                next(iter(status_actions.values()))()

        with tempfile.TemporaryDirectory() as directory:
            args = types.SimpleNamespace(
                emulator="emulator-5580",
                app_apk=Path("app.apk"),
                test_apk=Path("test.apk"),
                output=Path(directory),
            )
            with (
                patch.object(acceptance, "adb", side_effect=adb),
                patch.object(
                    acceptance, "safe_target", return_value="synthetic-owned-avd"
                ),
                patch.object(acceptance, "instrument", side_effect=instrument),
            ):
                try:
                    acceptance.run(args)
                    error = None
                except RuntimeError as caught:
                    error = caught
            receipt_path = args.output / "acceptance.json"
            receipt = (
                json.loads(receipt_path.read_text()) if receipt_path.exists() else {}
            )
        return state, commands, stages, receipt, error

    def test_storage_followup_requires_all_preference_delivery_recovery_cases(self):
        state, _, stages, receipt, error = self.exercise()
        self.assertEqual(["UNKNOWN", "NORMAL"], state)
        self.assertIsNone(error)
        self.assertEqual(
            [
                "seed",
                "enqueue",
                "waiting",
                "resume",
                "seed",
                "cancel-running",
                "paused",
                "resume-cancelled",
                "verify-cancelled",
                "truncatedPreferenceDeliveryStaysPendingUntilACompleteRetry",
                "preparedPreferenceInputRepairsInterruptedDestinationOnRecreatedCompletion",
                "preparedPreferenceReplaySurvivesAnotherReceiptFailureWithoutRedelivery",
                "failedPreferenceObservationCannotOverwriteTheDestination",
                "duplicatePreferenceDeliveryCannotReplaceAcceptedBytes",
                "finalManifestWriteFailureKeepsDeliveredPreferencesOnSameAgentRetry",
                "finalManifestWriteFailureKeepsDeliveredPreferencesOnRecreatedAgentRetry",
                "omittedPreferencesRecoverAfterSnapshotFinalizationFailureAndContentAcknowledgement",
                "recreatedCompletionResumesTheFinalDeliveryAndNeverRecapturesLaterWidgetEdits",
                "unfinishedHistoricalSnapshotCannotCapturePreferencesFromAnotherDelivery",
            ],
            stages,
        )
        self.assertTrue(receipt["preferenceDeliveryRecoveryVerified"])

    def test_cancellation_requires_each_real_worker_stage_and_restart(self):
        _, commands, stages, receipt, error = self.exercise()
        self.assertIsNone(error)
        self.assertEqual(
            [
                "seed",
                "cancel-running",
                "paused",
                "resume-cancelled",
                "verify-cancelled",
            ],
            stages[4:9],
        )
        self.assertTrue(receipt["realWorkerCancellationRetry"])
        self.assertFalse(receipt["SAFSelectionExecuted"])
        self.assertEqual(
            9,
            sum(
                command == ("shell", "am", "force-stop", acceptance.PACKAGE)
                for command in commands
            ),
        )

    def test_failed_cancellation_stage_never_publishes_acceptance(self):
        for mode in [
            "cancel-running",
            "paused",
            "resume-cancelled",
            "verify-cancelled",
        ]:
            with self.subTest(mode=mode):
                state, _, stages, receipt, error = self.exercise(failure=mode)
                self.assertEqual(["UNKNOWN", "NORMAL"], state)
                self.assertEqual(mode, stages[-1])
                self.assertFalse(receipt)
                self.assertIsNotNone(error)

    def test_any_failed_preference_case_prevents_a_success_receipt(self):
        for method in [
            "truncatedPreferenceDeliveryStaysPendingUntilACompleteRetry",
            "preparedPreferenceInputRepairsInterruptedDestinationOnRecreatedCompletion",
            "preparedPreferenceReplaySurvivesAnotherReceiptFailureWithoutRedelivery",
            "failedPreferenceObservationCannotOverwriteTheDestination",
            "duplicatePreferenceDeliveryCannotReplaceAcceptedBytes",
            "finalManifestWriteFailureKeepsDeliveredPreferencesOnSameAgentRetry",
            "finalManifestWriteFailureKeepsDeliveredPreferencesOnRecreatedAgentRetry",
            "omittedPreferencesRecoverAfterSnapshotFinalizationFailureAndContentAcknowledgement",
            "recreatedCompletionResumesTheFinalDeliveryAndNeverRecapturesLaterWidgetEdits",
            "unfinishedHistoricalSnapshotCannotCapturePreferencesFromAnotherDelivery",
        ]:
            with self.subTest(method=method):
                state, _, stages, receipt, error = self.exercise(failure=method)
                self.assertEqual(["UNKNOWN", "NORMAL"], state)
                self.assertEqual(method, stages[-1])
                self.assertFalse(receipt)
                self.assertIsNotNone(error)

    def test_failed_restart_verification_restores_storage_without_success_receipt(self):
        state, commands, stages, receipt, error = self.exercise(failure="waiting")
        self.assertEqual(["UNKNOWN", "NORMAL"], state)
        self.assertEqual(["seed", "enqueue", "waiting"], stages)
        self.assertEqual(
            ("shell", "cmd", "devicestoragemonitor", "reset", "-f"), commands[-2]
        )
        self.assertFalse(receipt)
        self.assertIsNotNone(error)

    def test_environment_cleanup_failure_prevents_success_receipt(self):
        _, _, stages, receipt, error = self.exercise(reset_fails=True)
        self.assertEqual(["seed", "enqueue", "waiting", "resume"], stages)
        self.assertFalse(receipt)
        self.assertIsNotNone(error)

    def test_preexisting_forced_storage_state_is_preserved(self):
        state, commands, stages, receipt, error = self.exercise(initial=("LOW", "LOW"))
        self.assertEqual(["LOW", "LOW"], state)
        self.assertFalse(any(command[:2] == ("shell", "cmd") for command in commands))
        self.assertEqual([], stages)
        self.assertFalse(receipt)
        self.assertIsNotNone(error)

    def test_non_emulator_target_is_rejected_before_adb(self):
        with self.assertRaises(ValueError):
            acceptance.safe_target("physical-device")


if __name__ == "__main__":
    unittest.main()
