package app.logdate.client.e2e

import android.Manifest
import android.content.Context
import android.location.LocationManager
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.logdate.client.location.settings.LocationTrackingSettingsRepository
import app.logdate.feature.location.timeline.ui.history.HumanLocationHistoryScreen
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

/** Run with smokeDevicesGroupDebugAndroidTest. */
@RunWith(AndroidJUnit4::class)
class LocationAccessDisclosureTest {
    @get:Rule
    val compose = createAndroidComposeRule<VideoPlaybackHostActivity>()

    @Test
    fun placesExplainsBackgroundAccessWhenSystemLocationIsOff() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val locationWasEnabled = context.getSystemService(LocationManager::class.java).isLocationEnabled
        val settings = GlobalContext.get().get<LocationTrackingSettingsRepository>()
        val originalSettings = runBlocking { settings.getSettings() }
        check(!originalSettings.backgroundTrackingEnabled) { "This test requires the fresh emulator journal." }
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
        try {
            device.executeShellCommand("cmd location set-location-enabled false")
            compose.runOnUiThread {
                compose.activity.setContent {
                    LogDateTheme(dynamicColor = false) {
                        HumanLocationHistoryScreen(onOpenNote = {}, onAddMemory = {})
                    }
                }
            }
            if (device.wait(Until.hasObject(By.pkg("com.google.android.gms")), 2_000)) {
                device.pressBack()
            }
            compose.onNodeWithContentDescription("More place options").performClick()
            compose.onNodeWithText("Recording settings").performClick()
            compose.onNodeWithText(DISCLOSURE, substring = true).assertIsDisplayed()
            compose.onNodeWithText("App permission settings").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            assertEquals(originalSettings, runBlocking { settings.getSettings() })
        } finally {
            device.executeShellCommand("cmd location set-location-enabled $locationWasEnabled")
        }
    }

    private companion object {
        const val DISCLOSURE = "even when the app is closed or not in use"
    }
}
