package app.logdate.client.e2e

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.rules.TestRule
import org.junit.rules.Timeout
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.junit.runners.model.TestTimedOutException
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Fails a test that runs past [minutes] and keeps evidence of where it stopped.
 *
 * Instrumentation runs in the app's own process, so the thread dump shows the app's main thread and
 * workers as well as the test. The dump, a screenshot and the window hierarchy go to
 * `additionalTestOutputDir/hangs/<test>/`, and the dump also goes to logcat (tag HangEvidence). A
 * test that would otherwise hang until the CI runner is lost now finishes, so Gradle still writes
 * results and the workflow still uploads them.
 */
class HangEvidenceTimeout(
    private val minutes: Long,
) : TestRule {
    override fun apply(
        base: Statement,
        description: Description,
    ): Statement {
        val timed =
            Timeout
                .builder()
                .withTimeout(minutes, TimeUnit.MINUTES)
                .build()
                .apply(base, description)
        return object : Statement() {
            override fun evaluate() {
                try {
                    timed.evaluate()
                } catch (timeout: TestTimedOutException) {
                    record(description)
                    throw timeout
                }
            }
        }
    }

    private fun record(description: Description) {
        val dump =
            Thread
                .getAllStackTraces()
                .entries
                .sortedBy { (thread, _) -> if (thread.name == "main") "" else thread.name }
                .joinToString("\n\n") { (thread, frames) ->
                    "\"${thread.name}\" state=${thread.state}\n" + frames.joinToString("\n") { "    at $it" }
                }
        dump.lineSequence().forEach { Log.e(TAG, it) }
        val outputRoot = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val output =
            File(outputRoot, "hangs/${description.testClass?.simpleName}-${description.methodName}").apply { mkdirs() }
        runCatching { File(output, "threads.txt").writeText(dump) }
        runCatching {
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.takeScreenshot(File(output, "screen.png"))
            device.dumpWindowHierarchy(File(output, "window.xml"))
        }.onFailure { Log.w(TAG, "Could not capture the screen after a timeout", it) }
    }

    private companion object {
        const val TAG = "HangEvidence"
    }
}
