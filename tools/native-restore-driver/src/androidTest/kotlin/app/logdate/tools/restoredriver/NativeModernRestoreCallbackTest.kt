package app.logdate.tools.restoredriver

import android.app.UiAutomation
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.os.UserManager
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** GMD owns the device; only this nested instrumentation receives the hidden-API test exemption. */
@RunWith(AndroidJUnit4::class)
class NativeModernRestoreCallbackTest {
    @Test
    fun executesEveryModernCallbackCaseWithFrameworkFixtureAccess() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish"))
        assertTrue(Build.VERSION.SDK_INT >= 36)
        assertEquals(3600001, Build.VERSION.SDK_INT_FULL)
        requireAttestedApks()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val arguments = InstrumentationRegistry.getArguments()
        val classnames =
            setOf(
                "app.logdate.client.e2e.NativeBackgroundCredentialCallbackTest",
                "app.logdate.client.e2e.NativeModernRestoreFormatTest",
            )
        val contract =
            JSONObject(
                String(Base64.decode(checkNotNull(arguments.getString("nativeCallbackContract")), Base64.NO_WRAP)),
            )
        assertEquals(classnames, contract.keys().asSequence().toSet())
        val cases =
            classnames.flatMap { classname ->
                contract.getJSONArray(classname).let { list ->
                    (0 until list.length()).map { classname to list.getString(it) }
                }
            }
        assertEquals(18, cases.size)
        assertEquals(cases.size, cases.toSet().size)
        val command =
            "am instrument -w -r --no-hidden-api-checks -e class ${classnames.joinToString(",")} " +
                "-e nativeRestoreRequiredSdkFull 3600001 " +
                // This test holds UiAutomation for the shell command, so the app's dialog watcher cannot have it.
                "-e emulatorPlatformDialogs false " +
                "$APP_PACKAGE.test/androidx.test.runner.AndroidJUnitRunner"
        val output = File(checkNotNull(arguments.getString("additionalTestOutputDir")))
        check(output.isDirectory || output.mkdirs())
        val user = instrumentation.targetContext.getSystemService(UserManager::class.java)
        val platform =
            JSONObject().put("sdkFull", Build.VERSION.SDK_INT_FULL).put("userUnlockedBeforeSuite", user.isUserUnlocked)
        val platformFile = File(output, "modern-callback-platform.json")
        platformFile.writeText(platform.toString())
        val automation = instrumentation.uiAutomation
        // GMD starts this test as boot broadcasts and Play updates begin. On a starved emulator the
        // app process then misses ActivityManager's startup deadline and the suite reports only
        // "Process crashed." Verify the APKs ahead of time and start once the CPU has calmed down.
        listOf(APP_PACKAGE, "$APP_PACKAGE.test").forEach { pkg ->
            platform.put("verify:$pkg", automation.shell("cmd package compile -m verify -f $pkg").trim())
        }
        platform.put("cpuPressureBeforeSuite", automation.awaitQuietCpu())
        platformFile.writeText(platform.toString())
        val raw =
            try {
                automation.shell(command)
            } finally {
                platform.put("userUnlockedAfterSuite", user.isUserUnlocked)
                platformFile.writeText(platform.toString())
            }
        File(output, "modern-callback-instrumentation.log").writeText(raw)
        val succeeded = Regex("(?m)^OK \\(${cases.size} tests\\)\\r?$").containsMatchIn(raw)
        if (!succeeded) {
            // A crashed suite prints only "Process crashed." Keep the end of the device log, which has the reason.
            ParcelFileDescriptor
                .AutoCloseInputStream(
                    automation.executeShellCommand("logcat -d -t 20000 -b main,system,crash -v threadtime"),
                ).use { input -> File(output, "modern-callback-logcat.txt").outputStream().use(input::copyTo) }
        }
        assertTrue(succeeded, "The callback suite must finish successfully")
        assertFalse(Regex("(?m)^INSTRUMENTATION_STATUS_CODE: *-[0-9]+").containsMatchIn(raw))
        listOf("Process crashed", "FAILURES", "INSTRUMENTATION_FAILED:", "INSTRUMENTATION_RESULT: shortMsg=").forEach {
            assertFalse(raw.contains(it), "Nested instrumentation reported failure")
        }
        val completed = mutableListOf<Pair<String?, String?>>()
        var currentClass: String? = null
        var currentMethod: String? = null
        raw.lineSequence().forEach { line ->
            when {
                line.startsWith("INSTRUMENTATION_STATUS: class=") -> {
                    currentClass = line.substringAfter("class=").trimEnd('\r')
                }

                line.startsWith("INSTRUMENTATION_STATUS: test=") -> {
                    currentMethod = line.substringAfter("test=").trimEnd('\r')
                }

                line.startsWith("INSTRUMENTATION_STATUS_CODE:") -> {
                    if (line.substringAfter(':').trim() == "0") completed += currentClass to currentMethod
                    currentClass = null
                    currentMethod = null
                }
            }
        }
        assertEquals(
            cases.sortedBy { "${it.first}#${it.second}" },
            completed.sortedBy { "${it.first}#${it.second}" },
        )
    }

    private fun UiAutomation.shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(executeShellCommand(command)).use { input ->
            input.bufferedReader().readText()
        }

    /** Returns the 10 s CPU pressure once it stays under [QUIET_CPU_PRESSURE] for three samples, or the last reading at the deadline. */
    private fun UiAutomation.awaitQuietCpu(): Double {
        val deadline = SystemClock.elapsedRealtime() + SETTLE_TIMEOUT_MS
        var quietSamples = 0
        var pressure: Double
        do {
            pressure =
                Regex("some avg10=([0-9.]+)")
                    .find(shell("cat /proc/pressure/cpu"))
                    ?.groupValues
                    ?.get(1)
                    ?.toDouble() ?: return -1.0
            quietSamples = if (pressure < QUIET_CPU_PRESSURE) quietSamples + 1 else 0
            if (quietSamples == 3) return pressure
            SystemClock.sleep(2_000)
        } while (SystemClock.elapsedRealtime() < deadline)
        return pressure
    }

    private companion object {
        const val APP_PACKAGE = "studio.hypertext.logdate.debug"
        const val QUIET_CPU_PRESSURE = 50.0
        const val SETTLE_TIMEOUT_MS = 240_000L
    }
}
