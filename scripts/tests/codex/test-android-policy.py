import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[3]
HOOK = ROOT / ".codex/hooks/block_unsafe_android_commands.py"


class AndroidPolicyTest(unittest.TestCase):
    def decision(self, command, key="command", test_devices=None):
        environment = {
            name: value for name, value in os.environ.items()
            if name not in {"ANDROID_SERIAL", "LOGDATE_TEST_DEVICE_SERIALS"}
        }
        if test_devices is not None:
            environment["LOGDATE_TEST_DEVICE_SERIALS"] = test_devices
        result = subprocess.run(
            ["python3", str(HOOK)],
            input=json.dumps({"tool_input": {key: command}, "cwd": str(ROOT)}),
            capture_output=True,
            text=True,
            check=True,
            env=environment,
        )
        if not result.stdout.strip():
            return None
        return json.loads(result.stdout)["hookSpecificOutput"]["permissionDecision"]

    def test_physical_device_work_that_keeps_app_data_is_allowed(self):
        for command in (
            "adb devices -l",
            "adb shell dumpsys package studio.hypertext.logdate",
            "adb -d logcat -d",
            "adb -s pixel-8-pro install -r app.apk",
            "adb -s pixel-8-pro shell am instrument test/package",
            "adb -s pixel-8-pro shell am start -n studio.hypertext.logdate.debug/app.logdate.client.MainActivity",
            "adb -s pixel-8-pro logcat -c",
            "adb connect 192.168.1.20:5555",
            "./gradlew :app:android-main:installDebug",
        ):
            with self.subTest(command=command):
                self.assertIsNone(self.decision(command))

    def test_wiping_app_data_is_blocked_outside_test_devices(self):
        for command in (
            "adb uninstall studio.hypertext.logdate",
            "adb -d shell pm clear studio.hypertext.logdate",
            "adb -s personal-phone uninstall studio.hypertext.logdate",
            "adb -s personal-phone shell pm clear co.reasonabletech.logdate",
            "adb -s personal-phone shell cmd package clear studio.hypertext.logdate",
            "adb -s personal-phone shell sh -c 'rm -rf /data/data/studio.hypertext.logdate'",
            "bash -lc 'adb -s personal-phone uninstall studio.hypertext.logdate'",
            "/opt/android/adb -s personal-phone shell pm clear studio.hypertext.logdate",
            "adb -s pixel-8-pro logcat -d; adb -s personal-phone shell pm clear studio.hypertext.logdate",
            "ANDROID_SERIAL=personal-phone adb shell pm clear studio.hypertext.logdate",
            "./gradlew :app:android-main:connectedDebugAndroidTest",
            "./gradlew :app:android-main:uninstallDebug",
            "fastboot devices",
        ):
            with self.subTest(command=command):
                self.assertEqual(self.decision(command, test_devices="pixel-8-pro"), "deny")

    def test_wiping_app_data_is_allowed_on_listed_test_devices_and_emulators(self):
        for command in (
            "adb -s pixel-8-pro uninstall studio.hypertext.logdate",
            "adb -s 192.168.1.20:5555 shell pm clear studio.hypertext.logdate",
            "ANDROID_SERIAL=pixel-8-pro adb shell pm clear studio.hypertext.logdate",
            "ANDROID_SERIAL=pixel-8-pro ./gradlew :app:android-main:connectedDebugAndroidTest",
            "adb -s emulator-5554 shell pm clear studio.hypertext.logdate",
            "adb -e uninstall studio.hypertext.logdate",
        ):
            with self.subTest(command=command):
                self.assertIsNone(self.decision(command, test_devices="pixel-8-pro, 192.168.1.20:5555"))

    def test_executing_shell_script_is_checked_but_reading_it_is_allowed(self):
        with tempfile.TemporaryDirectory() as directory:
            script = Path(directory) / "diagnostics.sh"
            script.write_text("#!/bin/bash\nadb -s personal-phone shell pm clear studio.hypertext.logdate\n")
            self.assertEqual(self.decision(f"bash {script}"), "deny")
            self.assertIsNone(self.decision(f"cat {script}"))
            script.write_text("adb -s personal-phone shell pidof studio.hypertext.logdate\n")
            self.assertIsNone(self.decision(f"bash {script}"))

    def test_multiline_commands_check_every_device_operation(self):
        command = "adb devices -l\nadb -s personal-phone shell pm clear studio.hypertext.logdate"
        self.assertEqual(self.decision(command), "deny")

    def test_unified_exec_input_is_checked(self):
        self.assertEqual(self.decision("adb -s personal-phone shell pm clear studio.hypertext.logdate", key="cmd"), "deny")

    def test_reading_policy_source_is_not_treated_as_executing_it(self):
        self.assertIsNone(self.decision("rg -n adb .codex/hooks/block_unsafe_android_commands.py"))

    def test_quoted_heredoc_content_is_not_parsed_as_shell_syntax(self):
        command = "python3 - <<'PY'\nvalue = '''couldn't sync'''\nPY\n"
        self.assertIsNone(self.decision(command))
        self.assertEqual(self.decision(command + "adb -s personal-phone uninstall studio.hypertext.logdate"), "deny")

    def test_shell_heredocs_are_still_checked_for_device_commands(self):
        for shell in ("bash", "sh", "zsh"):
            command = f"{shell} <<'SH'\nadb -s personal-phone shell pm clear studio.hypertext.logdate\nSH\n"
            self.assertEqual(self.decision(command), "deny")


if __name__ == "__main__":
    unittest.main()
