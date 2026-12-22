package app.logdate.benchmark.phone

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Measures how long a cold start spends opening the encrypted journal, which everything that
 * shows memories waits for, from a launch until Home is on screen.
 */
@RunWith(AndroidJUnit4::class)
class JournalOpenBenchmark {
    @get:Rule(order = 0)
    val hiddenSystemDialogs = HiddenSystemDialogsRule()

    @get:Rule(order = 1)
    val benchmarkRule = MacrobenchmarkRule()

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun journalOpenAfterColdStart() {
        benchmarkRule.measureRepeated(
            packageName = PhoneBenchmarkConfig.PACKAGE_NAME,
            metrics =
                listOf(
                    StartupTimingMetric(),
                    TraceSectionMetric(OPEN_JOURNAL_SECTION, TraceSectionMetric.Mode.First, label = "openJournal"),
                ),
            iterations = ITERATIONS,
            startupMode = StartupMode.COLD,
            compilationMode = CompilationMode.Partial(),
            setupBlock = { PhoneBenchmarkConfig.run { stopAppUntilItStaysStopped() } },
        ) {
            PhoneBenchmarkConfig.run {
                startFromLauncher(fixture = onboardedHomeFixtureJson())
                waitForHome()
            }
        }
    }

    private companion object {
        const val ITERATIONS = 6

        /** OPEN_JOURNAL_TRACE_SECTION in :client:database. */
        const val OPEN_JOURNAL_SECTION = "LogDate.openJournal"
    }
}
