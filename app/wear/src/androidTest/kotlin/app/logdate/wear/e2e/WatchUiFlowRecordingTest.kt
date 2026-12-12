package app.logdate.wear.e2e

import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.wear.R
import app.logdate.wear.presentation.MainActivity
import app.logdate.wear.v2.firstrun.FirstRunTags
import app.logdate.wear.v2.today.TodayTags
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent
import java.io.File
import kotlin.uuid.Uuid

/**
 * Records the watch's first run in the real app at a human pace, as one video, so the flow can be
 * reviewed without a watch.
 *
 * The emulator has no paired phone, so the walk is Welcome, Start, the lookup, the step that says
 * the phone can't be reached (or that Bluetooth is off), Try again where it is offered, Not now,
 * and Today. The video goes to `ui-flows/watch_first_run/watch_first_run.mp4` in the managed
 * device's additional test output. Runs only on a Gradle Managed Device.
 */
@RunWith(AndroidJUnit4::class)
class WatchUiFlowRecordingTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test(timeout = 180_000)
    fun flowWatchFirstRun() {
        check(Build.HARDWARE in setOf("ranchu", "goldfish")) { "UI flows record only on a managed emulator" }
        val root =
            checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")) {
                "Run UI flow recordings through a Gradle Managed Device task"
            }
        val output = File(root, "ui-flows/watch_first_run").apply { mkdirs() }
        val notFound = context.getString(R.string.wear_first_run_not_found_title)
        val bluetoothOff = context.getString(R.string.wear_first_run_bluetooth_title)
        resetWatchFirstRun()
        setNewWatchApp(true)
        try {
            Recording(output, "watch_first_run.mp4").use {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    waitFor(hasTestTag(FirstRunTags.PRIMARY))
                    hold(3_500)
                    composeRule.onNodeWithTag(FirstRunTags.PRIMARY).performScrollTo().performClick()
                    waitFor(hasText(notFound) or hasText(bluetoothOff))
                    hold(3_500)
                    if (exists(hasText(notFound))) {
                        composeRule.onNodeWithTag(FirstRunTags.PRIMARY).performScrollTo().performClick()
                        hold(1_200)
                        waitFor(hasText(notFound))
                        hold(2_500)
                    }
                    composeRule.onNodeWithTag(FirstRunTags.SECONDARY).performScrollTo().performClick()
                    waitFor(hasTestTag(TodayTags.PAGE))
                    hold(3_000)
                    scenario.onActivity { it.finish() }
                }
            }
        } finally {
            skipWatchFirstRun()
            setNewWatchApp(false)
        }
    }

    private fun setNewWatchApp(enabled: Boolean) =
        runBlocking {
            KoinJavaComponent.getKoin().get<FeatureFlagStore>().setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, enabled)
        }

    private fun exists(matcher: SemanticsMatcher): Boolean =
        composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(matcher: SemanticsMatcher) {
        composeRule.waitUntil(WAIT_MS) { exists(matcher) }
    }

    /** Lets a person watching the video read the step. */
    private fun hold(millis: Long) {
        composeRule.waitForIdle()
        SystemClock.sleep(millis)
    }

    /** One bounded screen recording that stops only its own recorder and copies the video out. */
    private inner class Recording(
        private val output: File,
        fileName: String,
    ) : AutoCloseable {
        private val token = Uuid.random().toString()
        private val remoteVideo = "/sdcard/logdate-watch-flow-$token.mp4"
        private val remotePid = "/sdcard/logdate-watch-flow-$token.pid"
        private val file = File(output, fileName)
        private val reader: Thread

        init {
            val script = File(output, "record-$token.sh")
            script.writeText(
                "#!/system/bin/sh\necho \$\$ > $remotePid\nexec screenrecord --bit-rate 4000000 --time-limit 150 $remoteVideo\n",
            )
            val descriptor = instrumentation.uiAutomation.executeShellCommand("sh ${script.absolutePath}")
            // The recorder's output is read until it exits, so it never blocks on a full pipe.
            reader =
                Thread {
                    ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                        File(output, "screenrecord.log").outputStream().use { log -> input.copyTo(log) }
                    }
                }.apply { start() }
            val deadline = SystemClock.elapsedRealtime() + 15_000
            while (shell("cat $remotePid").trim().toIntOrNull() == null) {
                check(SystemClock.elapsedRealtime() < deadline) { "The screen recorder did not start" }
                SystemClock.sleep(40)
            }
        }

        override fun close() {
            try {
                shell("cat $remotePid").trim().toIntOrNull()?.let { pid ->
                    if (shell("cat /proc/$pid/cmdline").contains(remoteVideo)) shell("kill -2 $pid")
                }
                reader.join(30_000)
                shell("cp $remoteVideo ${file.absolutePath}")
                check(file.isFile && file.length() > 10_000) { "The video was not kept" }
            } finally {
                shell("rm -f $remoteVideo $remotePid")
            }
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use {
            stream ->
            stream.readBytes().decodeToString()
        }

    private companion object {
        const val WAIT_MS = 30_000L
    }
}
