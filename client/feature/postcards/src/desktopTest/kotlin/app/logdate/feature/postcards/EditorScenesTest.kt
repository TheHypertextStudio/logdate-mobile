package app.logdate.feature.postcards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.memories.MemoryWords
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.LayoutPhoto
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.arrangeCarousel
import app.logdate.feature.postcards.model.arrangePostcard
import app.logdate.feature.postcards.ui.CanvasEditorContent
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.CanvasShareContent
import app.logdate.feature.postcards.ui.CanvasShareState
import app.logdate.feature.postcards.ui.CanvasShelf
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.PostcardsCollectionContent
import app.logdate.feature.postcards.ui.rememberCanvasImages
import app.logdate.feature.postcards.ui.rememberCanvasPainter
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
            onAllNodesWithContentDescription("Photo", substring = true).onFirst().performClick()
        }

    @Test fun phoneSelectedText() =
        scene("phone-words") {
            onNodeWithText("Text").performClick()
            waitForIdle()
            onNode(hasContentDescription("Text")).performTextInput("Milo found the lake")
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

    @Test fun phoneMaterial() = scene("phone-add") { onNodeWithText("Add").performClick() }

    @Test fun phoneSlides() = scene("phone-slides") { onNodeWithText("Slides").performClick() }

    @Test fun phoneDraw() = scene("phone-draw") { onNodeWithText("Draw").performClick() }

    @Test fun phoneText() =
        scene("phone-text") {
            onNodeWithText("Text").performClick()
            waitForIdle()
            onNode(hasContentDescription("Text")).performTextInput("Milo found the lake")
        }

    @Test fun phonePostcard() =
        scene(
            "phone-postcard",
            start = postcardStart,
        )

    @Test fun phoneEmpty() = scene("phone-empty", start = CanvasStart.Blank)

    @Test fun phoneDark() = scene("phone-dark", isDark = true)

    @Test fun phoneLargeText() = scene("phone-large-text", fontScale = 2f)

    @Test fun phoneShare() = scene("phone-share", isSharing = true)

    @Test fun phoneSharePostcard() = scene("phone-share-postcard", start = postcardStart, isSharing = true)

    @Test fun phoneSharePostcardLargeText() =
        scene(
            "phone-share-postcard-large-text",
            start = postcardStart,
            isSharing = true,
            fontScale = 2f,
        )

    @Test fun landscapePhoneSharePostcard() = scene("landscape-phone-share-postcard", 800, 360, start = postcardStart, isSharing = true)

    @Test fun phoneYear() = scene("phone-year", start = CanvasStart.Year(2026))

    @Test fun landscapePhone() = scene("landscape-phone", 800, 360)

    @Test fun openFoldable() = scene("open-foldable", 840, 960)

    @Test fun smallTablet() = scene("small-tablet", 700, 1000)

    @Test fun book() = scene("book", 840, 960, posture = FoldablePosture.Book)

    @Test fun tabletop() = scene("tabletop", 840, 960, posture = FoldablePosture.Tabletop)

    @Test fun tablet() = scene("tablet-landscape", 1280, 800)

    @Test fun desktop() = scene("desktop", 1440, 900)

    @Test fun collectionPhone() = collection("collection-phone")

    @Test fun collectionEmpty() = collection("collection-empty", canvases = emptyList())

    @Test fun collectionLargeText() = collection("collection-large-text", isDark = true, fontScale = 2f)

    @Test fun collectionBook() = collection("collection-book", 840, 960, posture = FoldablePosture.Book)

    @Test fun collectionTablet() = collection("collection-tablet", 1280, 800)

    private fun collection(
        name: String,
        width: Int = 400,
        height: Int = 860,
        posture: FoldablePosture? = null,
        isDark: Boolean = false,
        fontScale: Float = 1f,
        canvases: List<PostcardDocument> = finished,
    ) = runDesktopComposeUiTest(width = width * SCALE, height = height * SCALE) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(SCALE.toFloat(), fontScale)) {
                provideFoldableLayoutInfo(foldInfo(posture, width, height)) {
                    LogDateTheme(dynamicColor = false, darkTheme = isDark) {
                        PostcardsCollectionContent(CanvasShelf(canvases), onBack = {}, onOpenPostcard = {}, onCreateNew = {})
                    }
                }
            }
        }
        settle()
        save(name)
    }

    private fun scene(
        name: String,
        width: Int = 400,
        height: Int = 860,
        posture: FoldablePosture? = null,
        start: CanvasStart = CanvasStart.Day(day),
        isDark: Boolean = false,
        fontScale: Float = 1f,
        isSharing: Boolean = false,
        guides: Set<CanvasGuide> = CanvasGuide.default,
        act: ComposeUiTest.() -> Unit = {},
    ) = runDesktopComposeUiTest(width = width * SCALE, height = height * SCALE) {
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
                Scene(editor, foldInfo(posture, width, height), isDark, isSharing)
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
        output.writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
    }

    /** Pictures load on other threads, which the test clock doesn't wait for. */
    private fun DesktopComposeUiTest.settle() {
        waitForIdle()
        Thread.sleep(900)
        waitForIdle()
    }

    private companion object {
        const val SCALE = 2
        val day = LocalDate(2026, 6, 14)
        val noon = Instant.parse("2026-06-14T12:00:00Z")

        val pictures: List<File> =
            System.getenv("LOGDATE_SCENE_PHOTOS")?.let {
                File(it)
                    .listFiles()
                    .orEmpty()
                    .filter { file ->
                        file.extension == "jpg"
                    }.sorted()
            }
                ?: List(6) { File("../../../app/android-main/src/debug/assets/sample_note_photo.jpg").canonicalFile }

        val photos =
            pictures.mapIndexed { index, file ->
                val image = Image.makeFromEncoded(file.readBytes())
                MemoryPhoto(
                    "${file.toURI()}#$index",
                    Uuid.random(),
                    noon + index.minutes,
                    aspectRatio = image.width.toFloat() / image.height,
                )
            }

        val postcardStart = CanvasStart.Photos(photos.take(4).map { it.momentRef.toString() }, CanvasFormat.POSTCARD)

        private fun layoutPhotos(range: IntRange) =
            photos.slice(range.first.coerceAtMost(photos.lastIndex)..range.last.coerceAtMost(photos.lastIndex)).map {
                LayoutPhoto(it.mediaUri, it.momentRef, it.takenAt, it.aspectRatio ?: 1f)
            }

        val finished: List<PostcardDocument> =
            listOf(
                arrangeCarousel(layoutPhotos(0..5)),
                arrangePostcard(layoutPhotos(1..4)),
                arrangeCarousel(layoutPhotos(2..5), CanvasSize.SQUARE),
                arrangePostcard(layoutPhotos(5..6)),
                arrangeCarousel(layoutPhotos(4..8)),
            ).map { arrangement ->
                PostcardDocument(
                    id = Uuid.random(),
                    title = "",
                    createdAt = noon,
                    modifiedAt = noon,
                    frame = arrangement.frame,
                    background = CanvasBackground.SolidColor("#F3ECDF"),
                    elements = arrangement.elements,
                )
            }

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
        isSharing: Boolean,
    ) = provideFoldableLayoutInfo(fold) {
        LogDateTheme(dynamicColor = false, darkTheme = isDark) {
            val state by editor.state.collectAsState()
            val painter = rememberCanvasPainter()
            if (isSharing) {
                CanvasShareContent(
                    state.document,
                    CanvasShareState(emptyList()),
                    painter,
                    rememberCanvasImages(state.document, emptyMap()),
                    {},
                    {},
                    {},
                    {},
                    onPrint = {},
                )
            } else {
                CanvasEditorContent(state, editor, painter, onClose = {}, onShare = {}, onOpenDay = {})
            }
        }
    }
}
