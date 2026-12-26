package app.logdate.feature.postcards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.Density
import app.logdate.feature.postcards.fakes.FakeCanvasGuideSettings
import app.logdate.feature.postcards.fakes.FakeCanvasMemories
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.memories.DayMaterial
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.ui.CanvasEditorContent
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.CanvasShareContent
import app.logdate.feature.postcards.ui.CanvasShareState
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.rememberCanvasPainter
import app.logdate.feature.postcards.ui.rememberCanvasViewportState
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.LocalDate
import kotlin.uuid.Uuid

/** The editor with its preview and its share screen, which shares nothing. */
@Composable
internal fun WholeEditor(editor: CanvasEditorViewModel) {
    val state by editor.state.collectAsState()
    val painter = rememberCanvasPainter()
    CanvasEditorContent(state, editor, painter, onClose = {}, onOpenDay = {}) { around ->
        CanvasShareContent(
            document = state.document,
            state = CanvasShareState(emptyList()),
            painter = painter,
            images = around.images,
            onBack = around.onBack,
            onCaption = {},
            onShare = {},
            onSave = {},
            onRetry = {},
            slide = state.slide,
            onSlide = editor::showSlide,
            viewport = rememberCanvasViewportState(around.slides),
        )
    }
}

/** Opens the editor on a day with nine photos, in a window with [bars] around it. */
@OptIn(ExperimentalTestApi::class)
internal fun DesktopComposeUiTest.openEditor(
    width: Int,
    height: Int,
    posture: FoldablePosture? = null,
    bars: () -> SystemBars = { SystemBars.on(width, height) },
): CanvasEditorViewModel {
    val day = LocalDate(2026, 6, 14)
    val photos = SceneMaterial.photos
    val editor =
        CanvasEditorViewModel(
            target = PostcardEditorTarget(postcardId = Uuid.random(), start = CanvasStart.Day(day)),
            postcardRepository = FakePostcardRepository(),
            stickerRepository = FakeStickerRepository(),
            memories = FakeCanvasMemories(photos, listOf(DayMaterial(day, photos.take(9), emptyList(), listOf("Mirror Lake")))),
            guideSettings = FakeCanvasGuideSettings(CanvasGuide.default),
        )
    setContent {
        CompositionLocalProvider(LocalDensity provides Density(1f)) {
            provideFoldableLayoutInfo(EditorScenesTest.foldInfo(posture, width, height)) {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    WithSystemBars(bars()) { WholeEditor(editor) }
                }
            }
        }
    }
    waitUntil(timeoutMillis = 10_000) { editor.state.value.document.frame.imageCount > 1 }
    waitForIdle()
    return editor
}

/** Everything is where it belongs at once, as with animations turned off on the device. */
internal val withoutMotion =
    object : MotionDurationScale {
        override val scaleFactor = 0f
    }
