package app.logdate.feature.postcards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.fakes.FakeCanvasGuideSettings
import app.logdate.feature.postcards.fakes.FakeCanvasMemories
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.memories.DayMaterial
import app.logdate.feature.postcards.memories.MemoryWords
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.CanvasShareContent
import app.logdate.feature.postcards.ui.CanvasShareState
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.PostcardViewerContent
import app.logdate.feature.postcards.ui.ScreensAroundSlides
import app.logdate.feature.postcards.ui.ViewerBar
import app.logdate.feature.postcards.ui.rememberCanvasImages
import app.logdate.feature.postcards.ui.rememberCanvasPainter
import app.logdate.feature.postcards.ui.viewerActions
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.LocalDate
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Draws the real editor at the sizes it has to work at, into `build/reports/canvas-editor`.
 *
 * Set `LOGDATE_SCENE_PHOTOS` to a folder of pictures to use those instead of the sample photo.
 */
@OptIn(ExperimentalTestApi::class)
class EditorScenesTest {
    @Test fun phone() = scene("phone")

    @Test fun phoneSelectedPhoto() =
        scene("phone-photo") {
            clickPhotoInView()
        }

    @Test fun phoneSelectedText() =
        scene("phone-words") {
            onNodeWithContentDescription("Text").performClick()
            waitForIdle()
            onNode(hasContentDescription("Text") and hasSetTextAction()).performTextInput("Milo found the lake")
            onNodeWithText("Done").performClick()
        }

    @Test fun phoneSize() = scene("phone-size") { onNodeWithContentDescription("Change format and size").performClick() }

    @Test fun phoneGuides() =
        scene("phone-guides", guides = CanvasGuide.entries.toSet()) {
            onNodeWithContentDescription("Change format and size").performClick()
        }

    @Test fun phoneLiningUp() =
        scene("phone-lining-up", guides = CanvasGuide.entries.toSet()) {
            val photo = onAllNodesWithContentDescription("Photo", substring = true).onFirst()
            photo.performClick()
            waitForIdle()
            photo.performTouchInput {
                down(center)
                repeat(12) { moveBy(Offset(0f, 3f)) }
            }
        }

    @Test fun phonePreview() = preview("phone-preview")

    @Test fun phonePreviewQuiet() =
        preview("phone-preview-quiet") {
            mainClock.advanceTimeBy(6_000)
        }

    @Test fun phonePreviewPostcard() = preview("phone-preview-postcard", start = postcardStart)

    @Test fun landscapePhonePreview() = preview("landscape-phone-preview", 800, 360)

    @Test fun openFoldablePreview() = preview("open-foldable-preview", 840, 960)

    @Test fun bookPreview() = preview("book-preview", 840, 960, posture = FoldablePosture.Book)

    @Test fun tabletopPreview() = preview("tabletop-preview", 840, 960, posture = FoldablePosture.Tabletop)

    @Test fun tabletPreview() = preview("tablet-preview", 1280, 800)

    @Test fun desktopPreview() = preview("desktop-preview", 1440, 900)

    @Test fun narrowPhone() = scene("narrow-phone", 360, 740)

    @Test fun tabletGuides() =
        scene("tablet-guides", 1280, 800, guides = CanvasGuide.entries.toSet()) {
            onNodeWithContentDescription("Change format and size").performClick()
        }

    /** The preview on its second slide, so both neighbors show where there is room. */
    private fun preview(
        name: String,
        width: Int = 400,
        height: Int = 860,
        posture: FoldablePosture? = null,
        start: CanvasStart = CanvasStart.Day(day),
        act: ComposeUiTest.() -> Unit = {},
    ) = scene(name, width, height, posture, start) {
        onNodeWithContentDescription("Preview").performClick()
        waitForIdle()
        onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        waitForIdle()
        act()
    }

    @Test fun phoneMaterial() = scene("phone-add") { onNodeWithContentDescription("Add").performClick() }

    @Test fun phoneSlides() = scene("phone-slides") { onNodeWithContentDescription("Slides").performClick() }

    @Test fun phoneDraw() = scene("phone-draw") { onNodeWithContentDescription("Draw").performClick() }

    @Test fun phoneText() =
        scene("phone-text") {
            onNodeWithContentDescription("Text").performClick()
            waitForIdle()
            onNode(hasContentDescription("Text") and hasSetTextAction()).performTextInput("Milo found the lake")
        }

    @Test fun phonePostcard() =
        scene(
            "phone-postcard",
            start = postcardStart,
        )

    @Test fun phoneEmpty() = scene("phone-empty", start = CanvasStart.Blank)

    @Test fun phoneDark() = scene("phone-dark", isDark = true)

    @Test fun phoneLargeText() = scene("phone-large-text", fontScale = 2f)

    @Test fun phoneShare() = scene("phone-share", screen = Shown.SHARE)

    @Test fun phoneSharePostcard() = scene("phone-share-postcard", start = postcardStart, screen = Shown.SHARE)

    @Test fun phoneSharePostcardLargeText() =
        scene(
            "phone-share-postcard-large-text",
            start = postcardStart,
            screen = Shown.SHARE,
            fontScale = 2f,
        )

    @Test fun landscapePhoneSharePostcard() = scene("landscape-phone-share-postcard", 800, 360, start = postcardStart, screen = Shown.SHARE)

    @Test fun landscapePhonePhoto() =
        scene("landscape-phone-photo", 800, 360) {
            clickPhotoInView()
        }

    @Test fun landscapePhoneMaterial() = scene("landscape-phone-add", 800, 360) { onNodeWithContentDescription("Add").performClick() }

    @Test fun landscapePhoneBackground() =
        scene("landscape-phone-background", 800, 360) { onNodeWithContentDescription("Background").performClick() }

    @Test fun phoneBackgroundColor() =
        scene("phone-background-color") {
            onNodeWithContentDescription("Background").performClick()
            waitForIdle()
            onNodeWithText("Mix a color").performClick()
        }

    @Test fun phoneBackgroundPhoto() = scene("phone-background-photo") { pickBackgroundPhoto() }

    @Test fun phoneBackgroundDrawing() =
        scene("phone-background-drawing") {
            onNodeWithContentDescription("Background").performClick()
            waitForIdle()
            onNodeWithText("Draw").performClick()
            waitForIdle()
            onNodeWithContentDescription("Thick").performClick()
            onRoot().performTouchInput {
                down(Offset(width * 0.2f, height * 0.2f))
                repeat(40) { moveBy(Offset(width * 0.015f, if (it % 10 < 5) height * 0.02f else height * -0.018f)) }
            }
        }

    @Test fun tabletBackground() = scene("tablet-background", 1280, 800) { pickBackgroundPhoto() }

    @Test fun landscapePhoneShare() = scene("landscape-phone-share", 800, 360, screen = Shown.SHARE)

    @Test fun landscapePhoneShareCameraOnTheRight() =
        scene(
            "landscape-phone-share-camera-right",
            800,
            360,
            start = postcardStart,
            screen = Shown.SHARE,
            bars = SystemBars(24.dp, 24.dp, right = 48.dp),
        )

    @Test fun openFoldableShare() = scene("open-foldable-share", 840, 960, screen = Shown.SHARE)

    @Test fun bookShare() = scene("book-share", 840, 960, posture = FoldablePosture.Book, screen = Shown.SHARE)

    @Test fun tabletopShare() = scene("tabletop-share", 840, 960, posture = FoldablePosture.Tabletop, screen = Shown.SHARE)

    @Test fun tabletShare() = scene("tablet-share", 1280, 800, screen = Shown.SHARE)

    @Test
    fun phoneAddedSlide() =
        scene("phone-added-slide") {
            onNodeWithContentDescription("Add slide before slide 2").performClick()
        }

    @Test fun tabletSharePostcard() = scene("tablet-share-postcard", 1280, 800, start = postcardStart, screen = Shown.SHARE)

    @Test fun landscapePhoneShareLargeText() = scene("landscape-phone-share-large-text", 800, 360, fontScale = 2f, screen = Shown.SHARE)

    @Test fun phoneFinished() = scene("phone-finished", screen = Shown.FINISHED)

    @Test fun landscapePhoneFinished() = scene("landscape-phone-finished", 800, 360, screen = Shown.FINISHED)

    @Test fun bookFinished() =
        scene(
            "book-finished",
            840,
            960,
            posture = FoldablePosture.Book,
            start = postcardStart,
            screen = Shown.FINISHED,
        )

    @Test fun tabletopFinished() = scene("tabletop-finished", 840, 960, posture = FoldablePosture.Tabletop, screen = Shown.FINISHED)

    private fun ComposeUiTest.clickPhotoInView() {
        onAllNodesWithContentDescription("Photo", substring = true)
            .filter(SemanticsMatcher("starts on screen") { it.positionInRoot.x in 0f..(it.size.width / 2f) })
            .onFirst()
            .performClick()
    }

    private fun ComposeUiTest.pickBackgroundPhoto() {
        onNodeWithContentDescription("Background").performClick()
        waitForIdle()
        onAllNodesWithText("Photo").onFirst().performClick()
        waitForIdle()
        onAllNodes(hasContentDescription("Photo", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
            .onFirst()
            .performClick()
    }

    @Test fun phoneYear() = scene("phone-year", start = CanvasStart.Year(2026))

    @Test fun landscapePhone() = scene("landscape-phone", 800, 360)

    @Test fun openFoldable() = scene("open-foldable", 840, 960)

    @Test fun smallTablet() = scene("small-tablet", 700, 1000)

    @Test fun book() = scene("book", 840, 960, posture = FoldablePosture.Book)

    @Test fun tabletop() = scene("tabletop", 840, 960, posture = FoldablePosture.Tabletop)

    @Test fun tablet() = scene("tablet-landscape", 1280, 800)

    @Test fun desktop() = scene("desktop", 1440, 900)

    private fun scene(
        name: String,
        width: Int = 400,
        height: Int = 860,
        posture: FoldablePosture? = null,
        start: CanvasStart = CanvasStart.Day(day),
        isDark: Boolean = false,
        fontScale: Float = 1f,
        screen: Shown = Shown.EDITOR,
        guides: Set<CanvasGuide> = CanvasGuide.default,
        bars: SystemBars = SystemBars.on(width, height),
        act: ComposeUiTest.() -> Unit = {},
    ) = runDesktopComposeUiTest(width = width * SCALE, height = height * SCALE, effectContext = withoutMotion) {
        val editor =
            CanvasEditorViewModel(
                target = PostcardEditorTarget(postcardId = Uuid.random(), start = start),
                postcardRepository = FakePostcardRepository(),
                stickerRepository = FakeStickerRepository(),
                memories =
                    FakeCanvasMemories(
                        photos,
                        listOf(material),
                        months =
                            photos.take(9).mapIndexed { index, photo ->
                                index + 1 to photo
                            },
                    ),
                guideSettings = FakeCanvasGuideSettings(guides),
            )
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(SCALE.toFloat(), fontScale)) {
                Scene(editor, foldInfo(posture, width, height), isDark, screen, bars)
            }
        }
        settle()
        act()
        settle()
        save(name)
    }

    private fun DesktopComposeUiTest.save(name: String) {
        val output = File("build/reports/canvas-editor/$name.png")
        output.parentFile.mkdirs()
        output.writeBytes(Image.makeFromBitmap(captureScreen().asSkiaBitmap()).encodeToData()!!.bytes)
    }

    /** Pictures load on other threads, which the test clock doesn't wait for, so this waits until nothing on screen changes. */
    private fun DesktopComposeUiTest.settle() {
        var shown = 0
        var unchanged = 0
        repeat(30) {
            waitForIdle()
            Thread.sleep(300)
            waitForIdle()
            val now = pixels().contentHashCode()
            unchanged = if (now == shown) unchanged + 1 else 0
            shown = now
            if (unchanged == 3) return
        }
    }

    /** The screen with whatever dialog or menu is open over it left out. */
    private fun DesktopComposeUiTest.captureScreen(): ImageBitmap = onAllNodes(isRoot()).onFirst().captureToImage()

    private fun DesktopComposeUiTest.pixels(): IntArray {
        val screen = captureScreen()
        return IntArray(screen.width * screen.height).also { screen.readPixels(it) }
    }

    private enum class Shown { EDITOR, SHARE, FINISHED }

    internal companion object {
        const val SCALE = 2
        val day = LocalDate(2026, 6, 14)
        val noon = Instant.parse("2026-06-14T12:00:00Z")

        val photos = SceneMaterial.photos

        val postcardStart = CanvasStart.Photos(photos.take(4).map { it.momentRef.toString() }, CanvasFormat.POSTCARD)

        val material =
            DayMaterial(
                day = day,
                photos = photos.take(9),
                words =
                    listOf(
                        MemoryWords(
                            Uuid.random(),
                            "Milo saw the lake before we did and was gone. We found him standing in it up to his elbows, very pleased.",
                            noon,
                            false,
                        ),
                        MemoryWords(
                            Uuid.random(),
                            "The wind is really loud up here, but listen, you can hear the loons.",
                            noon + 5.minutes,
                            true,
                        ),
                    ),
                places = listOf("Mirror Lake"),
            )

        fun foldInfo(
            posture: FoldablePosture?,
            width: Int,
            height: Int,
        ): FoldableLayoutInfo {
            if (posture == null) return FoldableLayoutInfo()
            val isBook = posture == FoldablePosture.Book
            val bounds =
                if (isBook) {
                    FoldableHingeBounds((width / 2).dp, 0.dp, (width / 2).dp, height.dp, 0.dp, height.dp)
                } else {
                    FoldableHingeBounds(0.dp, (height / 2).dp, width.dp, (height / 2).dp, width.dp, 0.dp)
                }
            return FoldableLayoutInfo(
                isFoldable = true,
                posture = posture,
                hinge =
                    FoldableHingeInfo(
                        orientation = if (isBook) FoldableHingeOrientation.Vertical else FoldableHingeOrientation.Horizontal,
                        state = FoldableHingeState.HalfOpened,
                        occlusionType = FoldableOcclusionType.None,
                        bounds = bounds,
                        isSeparating = true,
                    ),
            )
        }
    }

    @Composable
    private fun Scene(
        editor: CanvasEditorViewModel,
        fold: FoldableLayoutInfo,
        isDark: Boolean,
        screen: Shown,
        bars: SystemBars,
    ) = provideFoldableLayoutInfo(fold) {
        LogDateTheme(dynamicColor = false, darkTheme = isDark) {
            WithSystemBars(bars) {
                val state by editor.state.collectAsState()
                val painter = rememberCanvasPainter()
                when (screen) {
                    Shown.EDITOR -> {
                        WholeEditor(editor)
                    }

                    Shown.SHARE -> {
                        val images = rememberCanvasImages(state.document, emptyMap())
                        ScreensAroundSlides(screen, isDark = false) {
                            CanvasShareContent(
                                state.document,
                                CanvasShareState(emptyList()),
                                painter,
                                images,
                                {},
                                {},
                                {},
                                {},
                                {},
                                onPrint = {},
                            )
                        }
                    }

                    Shown.FINISHED -> {
                        val bar = ViewerBar("Mirror Lake", {}, viewerActions(state.document, {}, {}, {}, {}))
                        val images = rememberCanvasImages(state.document, emptyMap())
                        ScreensAroundSlides(screen, isDark = false) {
                            PostcardViewerContent(state.document, images, painter, slide = 0, onSlide = {}, bar = bar)
                        }
                    }
                }
            }
        }
    }
}
