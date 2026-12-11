import re

"""Native acceptance safety contracts for workflow."""

import json
import runpy
from pathlib import Path
import tempfile
from unittest.mock import patch

from native_safety_support import D2D, ROOT


class NativeWorkflowSafety:
    def test_retained_key_acceptance_rejects_skips_despite_a_success_summary(self):
        post = runpy.run_path(
            str(ROOT / "tests/e2e/native-post-transfer-acceptance.py")
        )
        for status, ending in (
            ("0", ""),
            ("-3", ""),
            ("-4", ""),
            ("-3", "\r"),
            ("-4", "\r"),
        ):
            result = f"INSTRUMENTATION_STATUS_CODE: {status}{ending}\nOK (8 tests)\n".encode()
            with (
                self.subTest(status=status, ending=ending),
                tempfile.TemporaryDirectory() as temporary,
                patch.dict(post["NATIVE"], {"adb": lambda *args: result}),
            ):
                output = Path(temporary) / "retained-keys.log"
                if status == "0":
                    post["instrument"]("emulator-5556", "fixture.Keys", 8, output)
                else:
                    with self.assertRaisesRegex(
                        RuntimeError, "did not pass every required case"
                    ):
                        post["instrument"]("emulator-5556", "fixture.Keys", 8, output)
                self.assertEqual(result, output.read_bytes())

    def test_api_36_restore_probe_fails_if_full_restore_callback_is_missing(self):
        probe = (
            ROOT
            / "app/android-main/src/androidTest/kotlin/app/logdate/client/e2e/NativeBackgroundCredentialCallbackTest.kt"
        ).read_text()
        support = (
            ROOT
            / "app/android-main/src/androidTest/kotlin/app/logdate/client/e2e/NativeBackgroundRestorePreferences.kt"
        ).read_text()
        self.assertIn(
            "if (!transferredPreferences.supportsFullRestoreInput()) return", probe
        )
        self.assertIn(
            "private val transferredPreferences by lazy { NativeBackgroundRestorePreferences(context, folder) }",
            probe,
        )
        self.assertIn(
            "Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1",
            support,
        )
        self.assertIn("assertNotNull(", probe)
        self.assertIn("android.app.backup.FullRestoreDataInput", probe)

    def test_modern_callback_contract_covers_every_source_case_without_a_stale_driver_count(
        self,
    ):
        contract = json.loads(
            (ROOT / "tests/e2e/native-modern-callback-cases.json").read_text()
        )
        for classname, expected in contract.items():
            source = (
                ROOT
                / "app/android-main/src/androidTest/kotlin"
                / (classname.replace(".", "/") + ".kt")
            ).read_text()
            methods = [
                quoted or plain
                for quoted, plain in re.findall(
                    r"@Test\s+fun\s+(?:`([^`]+)`|(\w+))", source
                )
            ]
            self.assertCountEqual(expected, methods)
        driver = (
            ROOT
            / "tools/native-restore-driver/src/androidTest/kotlin/app/logdate/tools/restoredriver/NativeModernRestoreCallbackTest.kt"
        ).read_text()
        declared_counts = [
            int(value)
            for value in re.findall(
                r"assertEquals\(\s*(\d+),\s*cases\.size\s*\)", driver
            )
        ]
        self.assertTrue(declared_counts, "Keep the driver's explicit cardinality gate")
        self.assertEqual(
            {sum(len(methods) for methods in contract.values())},
            set(declared_counts),
            "Every driver count must match the complete current source contract",
        )
