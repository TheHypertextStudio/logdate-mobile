package app.logdate.benchmark.phone

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.rules.ExternalResource

/**
 * Stops Android from showing "isn't responding" and crash dialogs while a benchmark runs, then puts
 * the device's own setting back. An overloaded emulator shows them for its own processes again and
 * again, and each one takes the Back presses meant for LogDate. If LogDate itself hangs, Android
 * closes it instead of asking, so the benchmark still fails.
 */
class HiddenSystemDialogsRule : ExternalResource() {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private var previous = UNSET

    override fun before() {
        previous = device.executeShellCommand("settings get global $SETTING").trim()
        device.executeShellCommand("settings put global $SETTING 1")
    }

    override fun after() {
        val restore = if (previous == UNSET) "delete global $SETTING" else "put global $SETTING $previous"
        device.executeShellCommand("settings $restore")
    }

    private companion object {
        const val SETTING = "hide_error_dialogs"

        /** What `settings get` prints for a setting that has no value. */
        const val UNSET = "null"
    }
}
