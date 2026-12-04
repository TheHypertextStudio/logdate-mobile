package app.logdate.client.e2e

import android.os.Build
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.runner.Description
import org.junit.runner.notification.RunListener
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Clears emulator system-app dialogs, such as "Pixel Launcher isn't responding", while a test runs.
 *
 * A freshly booted Managed Device emulator often shows one of these over LogDate within the first
 * minutes. It takes window focus, so the keyboard closes and Compose never sees the screen settle,
 * and the test fails for a reason that has nothing to do with LogDate. Only the system dialogs
 * listed in [dismissNativeEmulatorPlatformDialog] are touched: a LogDate crash or ANR dialog stays
 * on screen and fails the test.
 *
 * Runs only on emulators, and not while the orchestrator lists tests. Registered in the androidTest manifest next to [LogDateStartupRunListener].
 *
 * Only one instrumentation at a time can hold UiAutomation. A harness that runs these tests from
 * another instrumentation while it holds UiAutomation itself, such as the native restore driver,
 * passes `-e emulatorPlatformDialogs false`. If UiAutomation is taken anyway, the listener stops watching for the
 * rest of the run instead of failing every test in [testStarted].
 */
class EmulatorPlatformDialogRunListener : RunListener() {
    private var watching: AtomicBoolean? = null
    private var watcher: Thread? = null
    private var unavailable = false

    override fun testStarted(description: Description?) {
        if (Build.HARDWARE !in EMULATOR_HARDWARE || isListingOnly() || isTurnedOff() || unavailable) return
        val device =
            try {
                UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            } catch (taken: IllegalStateException) {
                unavailable = true
                Log.w(TAG, "UiAutomation belongs to another instrumentation; not watching for platform dialogs", taken)
                return
            }
        // Each watcher has its own flag, so one that outlives its test cannot be restarted by the next.
        val running = AtomicBoolean(true).also { watching = it }
        watcher =
            thread(name = "emulator-platform-dialogs", isDaemon = true) {
                while (running.get()) {
                    try {
                        if (dismissNativeEmulatorPlatformDialog(device)) {
                            dismissed.incrementAndGet()
                            Log.w(TAG, "Dismissed an emulator platform dialog during ${description?.displayName}")
                        }
                    } catch (failure: Exception) {
                        Log.w(TAG, "Could not dismiss an emulator platform dialog", failure)
                    }
                    try {
                        Thread.sleep(POLL_MILLIS)
                    } catch (_: InterruptedException) {
                        return@thread
                    }
                }
            }
    }

    override fun testFinished(description: Description?) {
        watching?.set(false)
        watching = null
        watcher?.interrupt()
        watcher?.join(POLL_MILLIS * 2)
        watcher = null
    }

    /**
     * The orchestrator first lists the tests in one log-only run, which reports every test as
     * started and finished without running it. Watching the screen there only slows the listing.
     */
    private fun isListingOnly(): Boolean {
        val arguments = InstrumentationRegistry.getArguments()
        return arguments.getString("log") == "true" || arguments.getString("listTestsForOrchestrator") == "true"
    }

    private fun isTurnedOff(): Boolean = InstrumentationRegistry.getArguments().getString(ARGUMENT) == "false"

    companion object {
        /** Instrumentation argument that turns the watcher off when set to `false`. */
        const val ARGUMENT = "emulatorPlatformDialogs"
        private const val TAG = "EmulatorPlatformDialogs"
        private const val POLL_MILLIS = 1_000L
        private val EMULATOR_HARDWARE = setOf("ranchu", "goldfish")
        private val dismissed = AtomicInteger()

        /** How many platform dialogs have been dismissed in this instrumentation run. */
        val dismissedCount: Int get() = dismissed.get()
    }
}
