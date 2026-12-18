"""Keep scenario coverage and same-run build dependencies when splitting CI jobs."""

from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[3]


def job(source, name):
    match = re.search(
        r"^  " + re.escape(name) + r":\n(.*?)(?=^  [\w-]+:|\Z)", source, re.M | re.S
    )
    return match.group(1) if match else ""


def step(source, name):
    match = re.search(
        r"^      - name: " + re.escape(name) + r"\n(.*?)(?=^      - |\Z)",
        source,
        re.M | re.S,
    )
    return match.group(1) if match else ""


class AcceptanceParallelismTest(unittest.TestCase):
    def setUp(self):
        self.native = (
            ROOT / ".github/workflows/native-restore-acceptance.yml"
        ).read_text()
        self.screenshots = (ROOT / ".github/workflows/screenshot-test.yml").read_text()

    def test_screenshot_shards_reuse_one_compilation_without_skipping_validation(self):
        producer = job(self.screenshots, "android-screenshot-compile")
        self.assertIn(":app:android-main:compileDebugScreenshotTestKotlin", producer)
        self.assertIn("actions/upload-artifact@", producer)
        shards = job(self.screenshots, "android-wear-screenshots")
        self.assertRegex(shards, r"needs: \[android-screenshot-compile\]")
        self.assertIn("actions/download-artifact@", shards)
        # Shards validate unless the run was started by hand to record references.
        self.assertIn("SCREENSHOT_TASK: ${{ inputs.record && 'update' || 'validate' }}", shards)
        self.assertIn('${SCREENSHOT_TASK}DebugScreenshotTest" --continue', shards)
        # The last shard excludes exactly what the others include, so no preview goes unvalidated.
        includes = [
            pattern
            for line in shards.splitlines()
            if line.strip().startswith("include: app.logdate.screenshots.")
            for pattern in line.split(":", 1)[1].strip().split(",")
        ]
        excludes = [
            line.split(":", 1)[1].strip().split(",")
            for line in shards.splitlines()
            if line.strip().startswith("exclude: app.logdate.screenshots.")
        ]
        self.assertIn("app.logdate.screenshots.audit.*", includes)
        self.assertIn("app.logdate.screenshots.components.*", includes)
        self.assertEqual(len(excludes), 1)
        self.assertEqual(sorted(excludes[0]), sorted(includes))
        self.assertNotIn("-x compile", shards)
        self.assertNotIn("continue-on-error:", producer + shards)

    def test_desktop_compilation_cannot_consume_the_rendering_budget(self):
        body = job(self.screenshots, "desktop-screenshots")
        compile_step = step(body, "Compile Desktop screenshot tests")
        validation = step(body, "Validate Desktop screenshots")
        self.assertIn(":app:compose-main:compileTestKotlinDesktop", compile_step)
        self.assertIn(
            "SCREENSHOT_TASK: ${{ inputs.record && 'updateDesktopScreenshots' || 'validateDesktopScreenshots' }}",
            validation,
        )
        self.assertIn('xvfb-run --auto-servernum ./gradlew "$SCREENSHOT_TASK" --continue', validation)
        self.assertIn("LOGDATE_REQUIRE_DESKTOP_SCREENSHOTS: 'true'", validation)
        # References are rendered on Linux, so desktop validation runs there too.
        self.assertIn("runs-on: ubuntu-latest", body)
        compile_budget = int(
            re.search(r"timeout-minutes: (\d+)", compile_step).group(1)
        )
        render_budget = int(re.search(r"timeout-minutes: (\d+)", validation).group(1))
        job_budget = int(re.search(r"timeout-minutes: (\d+)", body).group(1))
        # Reserve setup/report time even if both bounded phases use their full budgets.
        self.assertGreaterEqual(job_budget, compile_budget + render_budget + 10)
        self.assertLess(body.index(compile_step), body.index(validation))
        self.assertNotIn("continue-on-error:", body)
        self.assertNotIn("-x ", compile_step + validation)

    def test_native_compilation_is_shared_without_transferring_signing_or_device_state(
        self,
    ):
        producer = job(self.native, "native-apks")
        for task in [
            ":app:android-main:assembleDebugAndroidTest",
            ":tools:native-restore-driver:assembleDebugAndroidTest",
        ]:
            self.assertIn(task, producer)
        self.assertIn("native-acceptance-source.txt", producer)
        self.assertNotIn(".keystore", producer)
        self.assertNotIn(".avd", producer)
        for name in [
            "managed-startup",
            "native-transfer-scenarios",
            "native-transfer-api-36-1",
        ]:
            body = job(self.native, name)
            self.assertRegex(body, r"needs: (\[route, )?native-apks\]?")
            self.assertIn("actions/download-artifact@", body)
            self.assertIn('/init.d"', body)
            self.assertIn("$init_dir/logdate-shared-native.gradle.kts", body)
            self.assertIn('"$GITHUB_SHA"', body)
            self.assertIn("native-acceptance-apks.sha256", body)

    def test_every_managed_scenario_runs_with_bounded_parallelism_and_fail_closed(self):
        body = job(self.native, "native-transfer-scenarios")
        matrix = re.search(r"scenario:\s*\[([^\]]+)\]", body).group(1)
        scenarios = [item.strip() for item in matrix.split(",") if item.strip()]
        self.assertEqual(
            scenarios,
            [
                "partial",
                "archive",
                "publication",
                "contracts",
                "missing-keys",
                "credentials-only",
                "data-only",
                "privacy",
                "work-restart",
                "d2d",
                "enrollment",
                "widget",
            ],
        )
        self.assertIn("fail-fast: false", body)
        # Unbounded, the scenarios take most of the organization's concurrent hosted jobs and main's
        # CI queues behind them (logdate-web docs/ci.md, "Superseded runs and hosted capacity").
        self.assertRegex(body, r"\n      max-parallel: 4\n")
        self.assertIn("managed-native-restore-acceptance.py", body)
        self.assertIn("writeAndroidHistoryHarnessClasspath", body)
        aggregate = job(self.native, "native-transfer")
        # It reports even when scenarios fail; it skips only where the restore workflow skipped a
        # pull request that is a draft or doesn't edit the harness.
        self.assertIn(
            "if: ${{ always() && (github.event_name != 'pull_request' || needs.changes.outputs.harness == 'true') }}",
            aggregate,
        )
        self.assertIn("needs: [changes, native-transfer-scenarios]", aggregate)
        self.assertIn('test "$RESULT" = success', aggregate)

    def test_managed_oracles_and_lifecycle_cannot_be_replaced_by_raw_emulators(self):
        for contract in [
            "native-key-recovery-cases.json",
            "native-recording-recovery-cases.json",
            "native-alarm-delivery-cases.json",
        ]:
            self.assertIn(contract, self.native)
        self.assertIn("managed-modern-callback-acceptance.sh", self.native)
        self.assertIn("native-managed/**", self.native)
        self.assertNotIn("continue-on-error:", self.native)
        self.assertNotIn("emu kill", self.native)
        self.assertNotIn("emulator -avd", self.native)


if __name__ == "__main__":
    unittest.main()
