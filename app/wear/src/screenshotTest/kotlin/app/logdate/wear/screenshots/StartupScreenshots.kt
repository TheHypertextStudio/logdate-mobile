package app.logdate.wear.screenshots

import androidx.compose.runtime.Composable
import app.logdate.wear.launch.WearStartupState
import app.logdate.wear.presentation.WearStartupScreen
import com.android.tools.screenshot.PreviewTest

/** What the watch shows until its journal opens: opening, and the two states the person ends. */
class StartupScreenshots {
    @PreviewTest
    @WearScreenshotPreviewMatrix
    @WearLargeFontPreview
    @Composable
    fun U01_StartupOpening() {
        WearStartupScreen(WearStartupState.Loading)
    }

    @PreviewTest
    @WearScreenshotPreviewMatrix
    @WearLargeFontPreview
    @Composable
    fun U02_StartupStorageFull() {
        WearStartupScreen(WearStartupState.StorageFull)
    }

    @PreviewTest
    @WearScreenshotPreviewMatrix
    @WearLargeFontPreview
    @Composable
    fun U03_StartupNeedsUpdate() {
        WearStartupScreen(WearStartupState.NeedsUpdate)
    }
}
