package app.logdate.benchmark.wear

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the watch app's baseline profile from the paths people take most.
 *
 * `./run perf:baseline:wear` runs this and saves the result in
 * `app/wear/src/main/generated/baselineProfiles`. Every release ships it, so the watch compiles this
 * code when it installs the app. It records the redesigned watch app, which is what Play builds open.
 */
@RunWith(AndroidJUnit4::class)
class WearBaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Before
    fun fitCompilerToEmulator() = WearBenchmarkConfig.fitCompilerToEmulator()

    /** A cold start to Today. */
    @Test
    fun openToday() {
        baselineProfileRule.collect(
            packageName = WearBenchmarkConfig.PACKAGE_NAME,
            includeInStartupProfile = true,
            maxIterations = MAX_ITERATIONS,
        ) {
            WearBenchmarkConfig.run {
                killProcess()
                startFromLauncher()
                waitForToday()
            }
        }
    }

    /** The capture sheet from Today, then moments and memories opened from their tiles. */
    @Test
    fun useLogDate() {
        baselineProfileRule.collect(
            packageName = WearBenchmarkConfig.PACKAGE_NAME,
            maxIterations = MAX_ITERATIONS,
        ) {
            WearBenchmarkConfig.run {
                killProcess()
                startFromLauncher()
                waitForToday()
                visitCaptureSheet()
                killProcess()
                startFromTile(MOMENTS_ROUTE)
                waitForScreen(momentsScreen, "moments")
                killProcess()
                startFromTile(MEMORIES_ROUTE)
                waitForScreen(memoriesScreen, "memories")
                device.waitForIdle()
            }
        }
    }

    private companion object {
        /** Each journey takes minutes on a hosted emulator; the default 15 tries can outlast it. */
        const val MAX_ITERATIONS = 5
    }
}
