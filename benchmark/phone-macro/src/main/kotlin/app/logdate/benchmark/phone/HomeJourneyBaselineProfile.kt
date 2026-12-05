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
 * The Android macrobenchmarks workflow's baseline-profile lane runs this and uploads the result;
 * it is committed as app/android-main/src/main/baselineProfiles/baseline-prof.txt, which ships in
 * release builds so this code is compiled ahead of time right after an install or update.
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
}
