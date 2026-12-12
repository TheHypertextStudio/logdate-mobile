from pathlib import Path
import runpy
import shlex
import unittest
from unittest.mock import Mock, patch


TARGET = runpy.run_path(str(Path(__file__).with_name("managed-native-target.py")))
AVD = "dev34_google_apis_arm64-v8a_Pixel_9_Pro"


class ManagedNativeCustodyTest(unittest.TestCase):
    def test_pair_capacity_accounts_for_existing_managed_jobs_without_adopting_them(
        self,
    ):
        capacity = TARGET.get("managed_device_capacity")
        self.assertIsNotNone(
            capacity, "The pair needs two slots alongside existing managed jobs"
        )
        lines = [
            f"100 /sdk/qemu-system-aarch64 @{AVD} -id other_GradleManagedDevice",
            "101 /sdk/qemu-system-aarch64 @manual -id unrelated",
            "102 sh -c 'qemu-system-aarch64 @manual -id fake_GradleManagedDevice'",
        ]
        # A concurrent Gradle job may reserve a slot before its QEMU starts.
        self.assertEqual(4, capacity(lines))
        self.assertEqual(4, capacity([]))
        self.assertEqual(
            4,
            capacity(
                lines
                + [
                    f"103 /sdk/qemu-system-aarch64 @{AVD} -id second_GradleManagedDevice"
                ]
            ),
        )
        with self.assertRaisesRegex(RuntimeError, "capacity"):
            capacity(
                lines
                + [
                    f"{pid} /sdk/qemu-system-aarch64 @{AVD} -id {pid}_GradleManagedDevice"
                    for pid in (103, 104)
                ]
            )

    def test_station_address_requires_a_real_unicast_interface_address(self):
        self.assertEqual(
            "02:15:b2:00:00:01",
            TARGET["wifi_station_address"](
                b"1: wlan0 link/ether 02:15:b2:00:00:01 brd ff:ff:ff:ff:ff:ff"
            ),
        )
        for address in (
            "00:00:00:00:00:00",
            "ff:ff:ff:ff:ff:ff",
            "01:15:b2:00:00:01",
            "missing",
        ):
            self.assertIsNone(
                TARGET["wifi_station_address"](f"link/ether {address}".encode())
            )

    def test_binding_reads_cannot_consume_the_native_commands_stdin_payload(self):
        function = TARGET["real_command"]
        run = Mock(return_value=Mock(stdout=b"owned-driver"))
        with patch.object(function.__globals__["subprocess"], "run", run):
            self.assertEqual(
                b"owned-driver",
                function("/adb", "emulator-5556", "shell", "pidof", "driver"),
            )
        self.assertEqual(
            function.__globals__["subprocess"].DEVNULL,
            run.call_args.kwargs.get("stdin"),
        )

    def test_selects_only_new_managed_qemu_processes_with_exact_avd(self):
        lines = [
            f"101 /sdk/emulator/qemu-system-aarch64 @{AVD} -id first_GradleManagedDevice -read-only",
            f"102 /sdk/emulator/qemu-system-aarch64 @{AVD} -id second_GradleManagedDevice -read-only",
            f"103 /sdk/emulator/qemu-system-aarch64 @{AVD} -id old_GradleManagedDevice -read-only",
            f"104 /sdk/emulator/qemu-system-aarch64 @{AVD} -id manual -read-only",
            "105 /sdk/emulator/qemu-system-aarch64 @another -id unrelated_GradleManagedDevice",
            f"106 sh -c '/sdk/emulator/qemu-system-aarch64 @{AVD} -id fake_GradleManagedDevice'",
        ]
        selected = TARGET["managed_candidates"](lines, {103}, AVD)
        self.assertEqual({101, 102}, set(selected))
        self.assertEqual("first_GradleManagedDevice", selected[101]["managedId"])

    def test_unrelated_process_with_unbalanced_quotes_cannot_abort_discovery(self):
        lines = [
            "100 python3 -c print('unmatched",
            f"101 /sdk/qemu-system-aarch64 @{AVD} -id one_GradleManagedDevice",
        ]
        self.assertEqual({101}, set(TARGET["managed_candidates"](lines, set(), AVD)))

    def test_receipt_requires_nonce_ready_phase_and_same_live_driver_pid(self):
        good = {"nonce": "run-a", "phase": "ready", "pid": 321}
        self.assertTrue(TARGET["validate_driver_receipt"](good, "run-a", 321))
        for change in (
            {"nonce": "run-b"},
            {"phase": "accepted"},
            {"pid": 322},
            {"pid": True},
        ):
            with self.subTest(change=change):
                self.assertFalse(
                    TARGET["validate_driver_receipt"]({**good, **change}, "run-a", 321)
                )

    def test_root_access_does_not_restart_adbd_or_its_managed_connection(self):
        command = TARGET["device_command"]("/sdk/adb", "emulator-5558", ["root"])
        self.assertEqual(
            ["/sdk/adb", "-s", "emulator-5558", "shell", "su 0 id"], command
        )

    def test_binary_transport_output_preserves_quoted_paths(self):
        arguments = ["exec-out", "tar", "-C", "/data/path with spaces", "-cf", "-", "1"]
        command = TARGET["device_command"]("/sdk/adb", "emulator-5558", arguments)
        self.assertEqual(["/sdk/adb", "-s", "emulator-5558", "exec-out"], command[:4])
        self.assertEqual(
            ["su", "0", "sh", "-c", shlex.join(arguments[1:])], shlex.split(command[4])
        )

    def test_raw_shell_instrumentation_retains_its_argument_boundaries(self):
        script = "am instrument -w -e class 'recovery.With spaces' test/Runner"
        command = TARGET["device_command"](
            "/sdk/adb", "emulator-5558", ["shell", script]
        )
        self.assertEqual(["/sdk/adb", "-s", "emulator-5558", "shell", script], command)

    def test_structured_probe_keeps_shell_identity_and_quotes_arguments(self):
        arguments = [
            "shell",
            "am",
            "instrument",
            "-e",
            "class",
            "recovery.With spaces",
            "test/Runner",
        ]
        command = TARGET["device_command"]("/sdk/adb", "emulator-5558", arguments)
        self.assertEqual(arguments[1:], shlex.split(command[-1]))
        self.assertNotIn("su", shlex.split(command[-1]))

    def test_transport_extraction_uses_root_without_changing_adbd(self):
        arguments = [
            "shell",
            "tar",
            "-C",
            "/data/user/0/com.android.localtransport/files",
            "-xf",
            "/data/local/tmp/a.tar",
        ]
        command = TARGET["device_command"]("/sdk/adb", "emulator-5558", arguments)
        self.assertEqual(
            ["su", "0", "sh", "-c", shlex.join(arguments[1:])], shlex.split(command[-1])
        )

    def test_only_the_owned_open_emulator_network_reconnect_gets_required_privilege(
        self,
    ):
        arguments = ["shell", "cmd", "wifi", "connect-network", "AndroidWifi", "open"]
        command = TARGET["device_command"]("/sdk/adb", "emulator-5558", arguments)
        self.assertEqual(
            ["su", "0", "sh", "-c", shlex.join(arguments[1:])], shlex.split(command[-1])
        )
        for other in (
            ["shell", "cmd", "wifi", "status"],
            ["shell", "cmd", "wifi", "connect-network", "OtherNetwork", "open"],
            [
                "shell",
                "cmd",
                "wifi",
                "connect-network",
                "AndroidWifi",
                "wpa2",
                "password",
            ],
        ):
            with self.subTest(arguments=other):
                self.assertNotEqual(
                    "su",
                    shlex.split(
                        TARGET["device_command"]("/sdk/adb", "emulator-5558", other)[-1]
                    )[0],
                )

    def test_rejects_non_emulator_serials_and_empty_commands(self):
        for serial, arguments in (("physical", ["shell", "id"]), ("emulator-5558", [])):
            with self.subTest(serial=serial):
                with self.assertRaises(ValueError):
                    TARGET["device_command"]("/sdk/adb", serial, arguments)

    def test_cannot_restart_reconnect_or_uninstall_behind_gradles_back(self):
        for command in (
            "reboot",
            "reconnect",
            "usb",
            "tcpip",
            "uninstall",
            "kill-server",
            "start-server",
        ):
            with self.subTest(command=command):
                with self.assertRaises(ValueError):
                    TARGET["device_command"]("/sdk/adb", "emulator-5558", [command])

    def test_cannot_override_the_owned_target_or_kill_its_emulator(self):
        for arguments in (
            ["-s", "physical-device", "shell", "id"],
            ["-t", "42", "shell", "id"],
            ["emu", "kill"],
            ["-d", "shell", "id"],
            ["unknown-operation"],
        ):
            with self.subTest(arguments=arguments):
                with self.assertRaises(ValueError):
                    TARGET["device_command"]("/sdk/adb", "emulator-5558", arguments)

    def test_existing_probes_can_read_the_owned_avd_name(self):
        self.assertEqual(
            ["/sdk/adb", "-s", "emulator-5558", "emu", "avd", "name"],
            TARGET["device_command"](
                "/sdk/adb", "emulator-5558", ["emu", "avd", "name"]
            ),
        )

    def test_rejects_reused_driver_pid_even_with_the_same_nonce_receipt(self):
        import json

        qemu = {
            "birth": "qemu-birth",
            "command": f"/sdk/qemu-system-aarch64 @{AVD} -id first_GradleManagedDevice",
        }
        gradle = {
            "birth": "gradle-birth",
            "command": "java GradleWrapperMain nonce-one",
        }
        custody = {
            "nonce": "nonce-one",
            "adb": "/sdk/adb",
            "gradle": {"pid": 100, "identity": gradle},
            "targets": {
                "emulator-5558": {
                    "pid": 101,
                    "identity": qemu,
                    "managedId": "first_GradleManagedDevice",
                    "avd": AVD,
                    "driverPid": 321,
                    "driverStartTicks": "50",
                }
            },
        }
        receipt = json.dumps(
            {"nonce": "nonce-one", "phase": "ready", "pid": 321, "startTicks": "50"}
        ).encode()
        stat = "321 (process) " + " ".join(["0"] * 19 + ["51"])
        function = TARGET["require_binding"]
        commands = Mock(side_effect=[b"321", receipt, stat.encode()])
        with patch.dict(
            function.__globals__,
            {
                "process_identity": Mock(side_effect=[gradle, qemu]),
                "real_command": commands,
            },
        ):
            with self.assertRaisesRegex(RuntimeError, "PID was reused"):
                function(custody, "emulator-5558")
        self.assertEqual(
            (
                "/sdk/adb",
                "emulator-5558",
                "exec-out",
                "run-as",
                TARGET["DRIVER"],
                "cat",
                "/proc/321/stat",
            ),
            commands.call_args.args,
        )

    def test_driver_mismatch_reports_checked_target_and_observation_without_more_device_access(
        self,
    ):
        qemu = {
            "birth": "qemu-birth",
            "command": f"/sdk/qemu-system-aarch64 @{AVD} -id first_GradleManagedDevice",
        }
        gradle = {
            "birth": "gradle-birth",
            "command": "java GradleWrapperMain nonce-one",
        }
        custody = {
            "nonce": "nonce-one",
            "adb": "/sdk/adb",
            "gradle": {"pid": 100, "identity": gradle},
            "targets": {
                "emulator-5558": {
                    "pid": 101,
                    "identity": qemu,
                    "managedId": "first_GradleManagedDevice",
                    "avd": AVD,
                    "driverPid": 321,
                    "driverStartTicks": "50",
                }
            },
        }
        function = TARGET["require_binding"]
        for observed in (b"654", b"321 invalid", b"321 321"):
            with self.subTest(observed=observed):
                commands = Mock(return_value=observed)
                with patch.dict(
                    function.__globals__,
                    {
                        "process_identity": Mock(side_effect=[gradle, qemu]),
                        "real_command": commands,
                    },
                ):
                    with self.assertRaises(RuntimeError) as raised:
                        function(custody, "emulator-5558")
                self.assertIn("emulator-5558", str(raised.exception))
                self.assertIn("expected PID 321", str(raised.exception))
                self.assertIn(str(observed.decode().split()), str(raised.exception))
                self.assertEqual(1, commands.call_count)
                self.assertEqual(
                    ("/sdk/adb", "emulator-5558", "shell", "pidof", TARGET["DRIVER"]),
                    commands.call_args.args,
                )

    def test_ambiguous_driver_observation_stabilizes_only_within_original_budget(self):
        import json

        qemu = {
            "birth": "qemu-birth",
            "command": f"/sdk/qemu-system-aarch64 @{AVD} -id first_GradleManagedDevice",
        }
        gradle = {
            "birth": "gradle-birth",
            "command": "java GradleWrapperMain nonce-one",
        }
        binding = {
            "pid": 101,
            "identity": qemu,
            "managedId": "first_GradleManagedDevice",
            "avd": AVD,
            "driverPid": 321,
            "driverStartTicks": "50",
        }
        custody = {
            "nonce": "nonce-one",
            "adb": "/sdk/adb",
            "gradle": {"pid": 100, "identity": gradle},
            "targets": {"emulator-5558": binding},
        }
        receipt = json.dumps(
            {"nonce": "nonce-one", "phase": "ready", "pid": 321, "startTicks": "50"}
        ).encode()
        stat = ("321 (process) " + " ".join(["0"] * 19 + ["50"])).encode()
        cases = [
            ("transient", [b"321 654", b"321", receipt, stat], 1, None, None, 4),
            ("persistent", [b"321 654"] * 3, 5, None, "waiting driver", 3),
            ("missing", [b"654"], 1, None, "waiting driver", 1),
            ("late", [b"321", receipt, stat], 16, None, "budget", 1),
            ("host-death", [b"321 654", b"321", receipt, stat], 1, "dead", "Gradle", 1),
            ("qemu-death", [b"321 654", b"321", receipt, stat], 1, "qemu", "QEMU", 1),
            ("host-late", [b"321 654", b"321", receipt, stat], 1, "late", "budget", 1),
            (
                "reused",
                [b"321 654", b"321", receipt, stat.replace(b"50", b"51")],
                1,
                None,
                "reused",
                4,
            ),
            (
                "stale",
                [b"321 654", b"321", receipt.replace(b"nonce-one", b"nonce-old"), stat],
                1,
                None,
                "stale",
                3,
            ),
        ]
        function = TARGET["require_binding"]
        for name, outputs, duration, changed_host, error, count in cases:
            with self.subTest(name=name):
                now = [0.0]
                outputs = iter(outputs)
                events = []

                def command(*args, **kwargs):
                    events.append((args, kwargs))
                    if args[2:4] == ("shell", "pidof"):
                        now[0] += duration
                    return next(outputs)

                host_calls = []

                def host(pid, **kwargs):
                    host_calls.append(pid)
                    if changed_host == "late" and len(host_calls) > 2:
                        now[0] += 15
                    if changed_host == "dead" and len(host_calls) > 2:
                        return "dead"
                    if changed_host == "qemu" and pid == 101 and len(host_calls) > 2:
                        return "dead"
                    return gradle if pid == 100 else qemu

                hosts = Mock(side_effect=host)
                with (
                    patch.dict(
                        function.__globals__,
                        process_identity=hosts,
                        real_command=command,
                    ),
                    patch.object(
                        function.__globals__["time"],
                        "monotonic",
                        side_effect=lambda: now[0],
                    ),
                    patch.object(function.__globals__["time"], "sleep"),
                ):
                    observed = None
                    try:
                        actual = function(custody, "emulator-5558")
                    except RuntimeError as failure:
                        observed = failure
                    if error:
                        self.assertIsNotNone(observed)
                        self.assertIn(error, str(observed))
                    else:
                        self.assertIsNone(observed, str(observed))
                        self.assertIs(binding, actual)
                self.assertEqual(count, len(events))
                if name == "transient":
                    self.assertEqual(4, hosts.call_count)
                    self.assertEqual(
                        [15, 14], [event[1]["timeout"] for event in events[:2]]
                    )
                    self.assertTrue(
                        all(
                            call.kwargs.get("timeout", 10) <= 14
                            for call in hosts.call_args_list[2:]
                        )
                    )

    def test_data_destructive_package_commands_are_rejected(self):
        for arguments in (
            ["shell", "pm", "clear", "studio.hypertext.logdate.debug"],
            ["shell", "cmd package uninstall studio.hypertext.logdate.debug"],
            ["shell", "rm -rf /data/data/studio.hypertext.logdate"],
        ):
            with self.subTest(arguments=arguments):
                with self.assertRaises(ValueError):
                    TARGET["device_command"]("/sdk/adb", "emulator-5558", arguments)


if __name__ == "__main__":
    unittest.main()
