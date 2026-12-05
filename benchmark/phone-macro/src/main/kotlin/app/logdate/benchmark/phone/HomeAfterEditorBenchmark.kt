package app.logdate.benchmark.phone

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Measures Home's first draw when the app opened straight into the editor, as a notification or
 * shortcut does, and Back is the first time Home composes.
 *
 * Each iteration starts a fresh process on the editor and measures only the Back press and the
 * frames until Home's new-entry action is on screen, so the longest frame is Home's first one.
 */
@RunWith(AndroidJUnit4::class)
class HomeAfterEditorBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun firstHomeFrameAfterEditor() {
        benchmarkRule.measureRepeated(
            packageName = PhoneBenchmarkConfig.PACKAGE_NAME,
            metrics =
                listOf(
                    FrameTimingMetric(),
                    TraceSectionMetric(DO_FRAME_SECTION, TraceSectionMetric.Mode.Max, label = "longestFrame"),
                    TraceSectionMetric(DO_FRAME_SECTION, TraceSectionMetric.Mode.Sum, label = "allFrames"),
                ),
            iterations = ITERATIONS,
            startupMode = null,
            compilationMode = CompilationMode.Partial(),
            setupBlock = {
                killProcess()
                PhoneBenchmarkConfig.run {
                    startEditorFromNotification(fixture = onboardedHomeFixtureJson())
                }
            },
        ) {
            PhoneBenchmarkConfig.run { leaveEditorForHome() }
        }
    }

    private companion object {
        const val ITERATIONS = 8
        const val DO_FRAME_SECTION = "Choreographer#doFrame%"
    }
}
