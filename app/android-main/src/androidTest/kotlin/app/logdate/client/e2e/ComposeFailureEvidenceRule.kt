package app.logdate.client.e2e

import android.util.Log
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.printToString
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.AssumptionViolatedException
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.File

/**
 * Keeps what was on screen when a Compose test fails: the semantics tree of every Compose root in
 * logcat (tag `ComposeFailureEvidence`) and a device screenshot in the Managed Device's additional
 * test output, under `failures/`.
 *
 * A Compose assertion names only the node it could not find, and a remote emulator run leaves
 * nothing else to look at. Place it inside the Compose rule, so it runs while the activity is
 * still up: `RuleChain.outerRule(composeRule).around(ComposeFailureEvidenceRule(composeRule))`.
 * A test that closes its own activity before it returns wraps that part in [recordingFailures].
 */
class ComposeFailureEvidenceRule(
    private val composeRule: ComposeTestRule,
) : TestRule {
    private var running: Description? = null
    private var recorded = false

    /**
     * Records a failure inside [block] at once, while the activity [block] opened is still up. A
     * test that launches and closes its own activity, as `ActivityScenario.use` does, otherwise
     * fails after the activity is gone and leaves no screen to record.
     */
    fun <T> recordingFailures(block: () -> T): T =
        try {
            block()
        } catch (skipped: AssumptionViolatedException) {
            throw skipped
        } catch (failure: Throwable) {
            running?.takeUnless { recorded }?.let {
                record(it)
                recorded = true
            }
            throw failure
        }

    override fun apply(
        base: Statement,
        description: Description,
    ): Statement =
        object : Statement() {
            override fun evaluate() {
                running = description
                recorded = false
                try {
                    base.evaluate()
                } catch (skipped: AssumptionViolatedException) {
                    throw skipped
                } catch (failure: Throwable) {
                    if (!recorded) record(description)
                    throw failure
                } finally {
                    running = null
                }
            }
        }

    private fun record(description: Description) {
        val name =
            "${description.testClass?.simpleName}-${description.methodName}".replace(Regex("[^A-Za-z0-9._-]+"), "_")
        try {
            val tree = composeRule.onAllNodes(isRoot(), useUnmergedTree = true).printToString(maxDepth = Int.MAX_VALUE)
            // Logcat cuts long lines, so the tree goes out a line at a time.
            tree.lineSequence().forEach { Log.e(TAG, "$name | $it") }
        } catch (error: Throwable) {
            Log.e(TAG, "$name | could not read the semantics tree", error)
        }
        try {
            val outputRoot = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
            val output = File(outputRoot, "failures").apply { mkdirs() }
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(output, "$name.png"))
        } catch (error: Throwable) {
            Log.e(TAG, "$name | could not take a screenshot", error)
        }
    }

    private companion object {
        const val TAG = "ComposeFailureEvidence"
    }
}
