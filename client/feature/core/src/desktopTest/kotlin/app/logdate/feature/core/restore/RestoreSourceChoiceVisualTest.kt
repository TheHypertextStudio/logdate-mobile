package app.logdate.feature.core.restore

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.logdate.client.domain.export.ExportSchemaVersion
import app.logdate.client.domain.export.ExportStats
import app.logdate.client.domain.restore.ArchivePreview
import app.logdate.feature.core.export.ExportState
import app.logdate.feature.core.settings.ui.ExportSettingsContent
import app.logdate.ui.theme.LogDateTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * The import sheet offers an export folder beside a ZIP, and previews a Mac export like any archive.
 * Renders go to LOGDATE_RESTORE_SOURCE_RENDER_DIR for before/after comparison.
 */
@OptIn(ExperimentalTestApi::class)
class RestoreSourceChoiceVisualTest {
    @Test
    fun importSheetOffersAFolderBesideAnArchiveAtEverySize() {
        VARIANTS.forEach { variant ->
            runDesktopComposeUiTest(width = variant.width, height = variant.height) {
                var folders = 0
                var files = 0
                setContent {
                    sheet(variant, RestoreState.Confirming, onSelectFile = { files++ }, onSelectFolder = { folders++ })
                }
                onNodeWithText("Choose folder").assertIsDisplayed().performClick()
                onNodeWithText("Choose archive").assertIsDisplayed().performClick()
                assertEquals(1, folders)
                assertEquals(1, files)
                save("choose-${variant.name}", onRoot().captureToImage())
            }
        }
    }

    @Test
    fun aMacExportPreviewsItsContents() {
        VARIANTS.forEach { variant ->
            runDesktopComposeUiTest(width = variant.width, height = variant.height) {
                val preview =
                    ArchivePreview(
                        ExportSchemaVersion(3, 0),
                        Instant.parse("2026-12-04T20:00:00Z"),
                        "3.0",
                        ExportStats(2, 128, 1, 37),
                    )
                setContent { sheet(variant, RestoreState.Previewing(preview, "LogDate Export", ImportOptions())) }
                onNodeWithText("LogDate Export").assertIsDisplayed()
                save("preview-${variant.name}", onRoot().captureToImage())
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun sheet(
        variant: Variant,
        state: RestoreState,
        onSelectFile: () -> Unit = {},
        onSelectFolder: () -> Unit = {},
    ) {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, variant.fontScale),
            LocalInspectionMode provides true,
        ) {
            LogDateTheme(darkTheme = variant.dark, dynamicColor = false) {
                ExportSettingsContent(
                    onBack = {},
                    exportState = ExportState.Idle,
                    onShowExportOptions = {},
                    onUpdateExportOptions = {},
                    onConfirmExport = {},
                    onCancelExport = {},
                    onRetryExport = {},
                    onDismissExport = {},
                    restoreState = state,
                    onShowRestoreSheet = {},
                    onSelectRestoreFile = onSelectFile,
                    onSelectRestoreFolder = onSelectFolder,
                    onUpdateImportOptions = {},
                    onConfirmImport = {},
                    onCancelRestore = {},
                    onRetryRestore = {},
                    onDismissRestore = {},
                    snackbarHostState = SnackbarHostState(),
                )
            }
        }
    }

    private data class Variant(
        val name: String,
        val width: Int,
        val height: Int,
        val fontScale: Float = 1f,
        val dark: Boolean = false,
    )

    private fun save(
        name: String,
        image: ImageBitmap,
    ) {
        val directory =
            File(System.getenv("LOGDATE_RESTORE_SOURCE_RENDER_DIR") ?: "/tmp/logdate-restore-source-renders")
        directory.mkdirs()
        val pixels = image.toPixelMap()
        val output = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until image.height) for (x in 0 until image.width) output.setRGB(x, y, pixels[x, y].toArgb())
        ImageIO.write(output, "png", File(directory, "$name.png"))
    }

    private companion object {
        val VARIANTS =
            listOf(
                Variant("phone", 411, 891),
                Variant("phone-compact", 360, 740),
                Variant("phone-200", 411, 891, 2f),
                Variant("tablet", 1280, 800),
                Variant("phone-dark", 411, 891, dark = true),
            )
    }
}
