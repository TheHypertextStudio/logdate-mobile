package app.logdate.client.e2e

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.runner.Description
import org.junit.runner.notification.RunListener
import java.io.File

/**
 * Recreates the Managed Device's additional test output folder before each run.
 *
 * The folder lives in the app's media storage. When the orchestrator clears app data between tests
 * (`clearPackageData=true`, as release acceptance does), it deletes the folder too, and a test that
 * saves a screenshot or recording straight into it fails with ENOENT. With the orchestrator each
 * test is its own run, so recreating the folder here covers every test.
 */
class AdditionalTestOutputRunListener : RunListener() {
    override fun testRunStarted(description: Description?) {
        val path = InstrumentationRegistry.getArguments().getString(ADDITIONAL_TEST_OUTPUT_DIR) ?: return
        val folder = File(path)
        // Asking for the media folders has the system recreate the app's own one, which an app
        // cannot always create with mkdirs on Android 11 and later. No replacement API creates it.
        @Suppress("DEPRECATION")
        InstrumentationRegistry.getInstrumentation().targetContext.externalMediaDirs
        if (!folder.isDirectory && !folder.mkdirs()) {
            Log.w(TAG, "Could not create the additional test output folder $path")
        }
    }

    private companion object {
        const val ADDITIONAL_TEST_OUTPUT_DIR = "additionalTestOutputDir"
        const val TAG = "AdditionalTestOutput"
    }
}
