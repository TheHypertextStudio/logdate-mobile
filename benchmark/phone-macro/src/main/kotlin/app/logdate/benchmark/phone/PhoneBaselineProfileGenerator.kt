package app.logdate.benchmark.phone

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the app's baseline and startup profiles from the paths people take most.
 *
 * `./run perf:baseline:phone` runs this and saves both files in
 * `app/android-main/src/main/generated/baselineProfiles`. Every release ships them, so Android compiles
 * this code ahead of time when it installs the app and R8 places the startup code together.
 */
@RunWith(AndroidJUnit4::class)
class PhoneBaselineProfileGenerator {
    @get:Rule(order = 0)
    val hiddenSystemDialogs = HiddenSystemDialogsRule()

    @get:Rule(order = 1)
    val baselineProfileRule = BaselineProfileRule()

    /** A cold start to Home. Only this path goes into the startup profile, which must stay small to help. */
    @Test
    fun openHome() {
        baselineProfileRule.collect(
            packageName = PhoneBenchmarkConfig.PACKAGE_NAME,
            includeInStartupProfile = true,
            maxIterations = MAX_ITERATIONS,
        ) {
            PhoneBenchmarkConfig.run {
                killProcess()
                startFromLauncher(fixture = onboardedHomeFixtureJson())
                waitForHome()
            }
        }
    }

    /** Search from Home's bar, the editor opened from a notification and Back to Home, then a deep link. */
    @Test
    fun useLogDate() {
        baselineProfileRule.collect(
            packageName = PhoneBenchmarkConfig.PACKAGE_NAME,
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
                killProcess()
                startFromDeepLink(fixture = onboardedHomeFixtureJson())
                device.waitForIdle()
            }
        }
    }

    private companion object {
        /** Each journey takes minutes on a hosted emulator; the default 15 tries can outlast it. */
        const val MAX_ITERATIONS = 5
    }
}
