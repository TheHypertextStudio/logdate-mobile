package app.logdate.benchmark.phone

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the app's baseline profile from the paths people take most: a cold start to Home, the
 * editor opened from a notification and Back to Home, and search from Home's bar.
 *
 * A manual run of the Android macrobenchmarks workflow with baseline_profile set runs this and
 * uploads the result. Committed as app/android-main/src/main/baselineProfiles/baseline-prof.txt,
 * it ships in release builds, so this code is compiled ahead of time right after an install.
 */
@RunWith(AndroidJUnit4::class)
class HomeJourneyBaselineProfile {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generate() {
        baselineProfileRule.collect(
            packageName = PhoneBenchmarkConfig.PACKAGE_NAME,
            includeInStartupProfile = true,
            // Each journey takes minutes on a hosted emulator; the default 15 tries can outlast it.
            maxIterations = MAX_ITERATIONS,
        ) {
            PhoneBenchmarkConfig.run {
                killProcess()
                startFromLauncher(fixture = onboardedHomeFixtureJson())
                waitForHome()
                visitSearchFromHomeBar()
                killProcess()
                startEditorFromNotification(fixture = onboardedHomeFixtureJson())
                leaveEditorForHome()
            }
        }
    }

    private companion object {
        const val MAX_ITERATIONS = 5
    }
}
