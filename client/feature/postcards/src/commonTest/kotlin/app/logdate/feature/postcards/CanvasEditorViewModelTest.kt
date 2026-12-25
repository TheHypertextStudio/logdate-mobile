package app.logdate.feature.postcards

import app.logdate.client.repository.postcards.Postcard
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.postcards.fakes.FakeCanvasGuideSettings
import app.logdate.feature.postcards.fakes.FakeCanvasMemories
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.fakes.testSticker
import app.logdate.feature.postcards.memories.DayMaterial
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.ElementSize
import app.logdate.feature.postcards.model.InkPoint
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.feature.postcards.model.inkStroke
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.CanvasLoad
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.CanvasTool
import app.logdate.feature.postcards.ui.DrawingTool
import app.logdate.feature.postcards.ui.EditorNotice
import app.logdate.feature.postcards.ui.ElementMeasure
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.shared.model.PhotoPresentation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class CanvasEditorViewModelTest {
    private val postcards = FakePostcardRepository()
    private val guideSettings = FakeCanvasGuideSettings()
    private val measure: ElementMeasure = { ElementSize(200f, 200f) }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // --- Opening ---

    @Test
    fun `picked photos open laid out as a carousel in the order they were picked`() =
        runTest {
            val photos = List(4) { photo() }
            val picked = listOf(photos[2], photos[0], photos[3])

            val editor = editor(CanvasStart.Photos(picked.map { it.momentRef.toString() }), FakeCanvasMemories(photos))

            assertEquals(CanvasFormat.CAROUSEL, editor.document.frame.format)
            assertEquals(CanvasSize.PORTRAIT, editor.document.frame.size)
            assertEquals(picked.map { it.mediaUri }, editor.photos.sortedBy { it.transform.x }.map { it.mediaUri })
        }

    @Test
    fun `captions written in entries stay private until someone adds them`() =
        runTest {
            val private = photo(caption = "the night we stopped talking")

            val editor = editor(CanvasStart.Photos(listOf(private.momentRef.toString())), FakeCanvasMemories(listOf(private)))

            assertEquals("", editor.photos.single().caption)
        }

    @Test
    fun `a day opens with its photos and keeps the day`() =
        runTest {
            val day = LocalDate(2026, 6, 14)
            val photos = List(2) { photo() }

            val editor = editor(CanvasStart.Day(day), FakeCanvasMemories(photos, listOf(DayMaterial(day, photos))))

            assertEquals(day, editor.document.day)
            assertEquals(2, editor.photos.size)
        }

    @Test
    fun `more photos than slides says how many were left out`() =
        runTest {
            val photos = List(80) { photo() }

            val editor = editor(CanvasStart.Photos(photos.map { it.momentRef.toString() }), FakeCanvasMemories(photos))

            val notice = assertIs<EditorNotice.PhotosLeftOut>(editor.state.value.notice)
            assertEquals(80, editor.photos.size + notice.count)
            assertEquals(CanvasFrame.MAX_SLIDES, editor.document.frame.slideCount)
        }

    @Test
    fun `picked videos are left out and counted`() =
        runTest {
            val photos = List(2) { photo() }
            val picked = photos.map { it.momentRef.toString() } + List(3) { Uuid.random().toString() }

            val editor = editor(CanvasStart.Photos(picked), FakeCanvasMemories(photos))

            assertEquals(2, editor.photos.size)
            assertEquals(EditorNotice.NotPhotos(3), editor.state.value.notice)
        }

    // --- Saving ---

    @Test
    fun `changes save by themselves`() =
        runTest {
            val id = Uuid.random()
            val editor = editor(id = id)
            assertNull(postcards.getPostcard(id))

            editor.addPhoto(photo(), 0f, 0f)
            advanceUntilIdle()

            assertEquals(1, decode(postcards.getPostcard(id)).elements.size)
        }

    @Test
    fun `an empty canvas is not kept`() =
        runTest {
            val id = Uuid.random()
            val editor = editor(id = id)
            var isClosed = false

            editor.close { isClosed = true }
            advanceUntilIdle()

            assertTrue(isClosed)
            assertNull(postcards.getPostcard(id))
        }

    @Test
    fun `opening the same target again finds the saved work instead of starting over`() =
        runTest {
            val id = Uuid.random()
            val photos = List(2) { photo() }
            val start = CanvasStart.Photos(photos.map { it.momentRef.toString() })
            val first = editor(start, FakeCanvasMemories(photos), id = id)
            first.addWords("Lake day", "#2E2B28", 0f, 0f)
            advanceUntilIdle()

            val second = editor(start, FakeCanvasMemories(photos), id = id)

            assertEquals(first.document.elements, second.document.elements)
        }

    @Test
    fun `a canvas that cannot be read is never written over`() =
        runTest {
            val id = Uuid.random()
            val stored = postcard(id, documentJson = """{"from":"a newer version"}""")
            postcards.createPostcard(stored)

            val editor = editor(id = id)
            editor.addPhoto(photo(), 0f, 0f)
            editor.saveNow()
            advanceUntilIdle()

            assertEquals(CanvasLoad.Unreadable, editor.state.value.load)
            assertEquals(stored, postcards.getPostcard(id))
        }

    @Test
    fun `a failed save keeps the editor open and says so`() =
        runTest {
            val failing =
                object : PostcardRepository by postcards {
                    override suspend fun createPostcard(postcard: Postcard): Unit = error("disk full")
                }
            val editor = editor(repository = failing)
            editor.addPhoto(photo(), 0f, 0f)
            var isClosed = false

            editor.close { isClosed = true }
            advanceUntilIdle()

            assertFalse(isClosed)
            assertEquals(EditorNotice.SaveFailed, editor.state.value.notice)
        }

    // --- Photos ---

    @Test
    fun `a new photo keeps its shape and lands where it was put`() =
        runTest {
            val editor = editor()

            editor.addPhoto(photo(ratio = 1.5f), centerX = 100f, centerY = 80f)

            val placed = editor.photos.single()
            assertEquals(1.5f, placed.width / placed.height, 0.01f)
            assertEquals(editor.state.value.selectedElementId, placed.id)
            assertTrue(placed.transform.x < 100f && placed.transform.x + placed.width > 100f)
        }

    @Test
    fun `replacing a photo keeps its place and look`() =
        runTest {
            val editor = editor()
            editor.addPhoto(photo(), 0f, 0f)
            val before = editor.photos.single()
            val other = photo()

            editor.replacePhoto(before.id, other)

            assertEquals(
                before.copy(mediaUri = other.mediaUri, momentRef = other.momentRef, takenAt = other.takenAt),
                editor.photos.single(),
            )
        }

    @Test
    fun `taking the frame off and putting it back changes nothing else`() =
        runTest {
            val editor = editor()
            editor.addPhoto(photo(), 0f, 0f)
            val framed = editor.photos.single()

            editor.setPresentation(framed.id, PhotoPresentation.EdgeToEdge)
            assertEquals(PhotoPresentation.EdgeToEdge, editor.photos.single().presentation)
            editor.setPresentation(framed.id, PhotoPresentation.Framed)

            val again = editor.photos.single()
            assertEquals(framed.transform.x, again.transform.x, 0.01f)
            assertEquals(framed.transform.y, again.transform.y, 0.01f)
        }

    @Test
    fun `resizing stops at the smallest and largest size`() =
        runTest {
            val editor = editor()
            editor.addPhoto(photo(), 0f, 0f)
            val id = editor.photos.single().id

            editor.transformElement(id, scaleDelta = 0.001f, rotationDelta = 0f)
            assertEquals(
                0.1f,
                editor.photos
                    .single()
                    .transform.scaleX,
            )
            editor.transformElement(id, scaleDelta = 1000f, rotationDelta = 0f)
            assertEquals(
                10f,
                editor.photos
                    .single()
                    .transform.scaleX,
            )
        }

    @Test
    fun `arranging again keeps captions and everything that is not a photo`() =
        runTest {
            val photos = List(3) { photo() }
            val editor = editor(CanvasStart.Photos(photos.map { it.momentRef.toString() }), FakeCanvasMemories(photos))
            val first = editor.photos.minBy { it.transform.x }
            editor.startCaptionEditing(first.id)
            editor.confirmTextEditing("Milo", "", "", 0f)
            editor.addWords("Lake day", "#2E2B28", 0f, 0f)

            editor.arrangeAgain()
            advanceUntilIdle()

            assertEquals("Milo", editor.photos.single { it.mediaUri == first.mediaUri }.caption)
            assertEquals(
                listOf("Lake day"),
                editor.document.elements
                    .filterIsInstance<CanvasElement.Text>()
                    .map { it.content },
            )
        }

    // --- Words, drawings and stickers ---

    @Test
    fun `words are added and changed in place and left alone when cancelled`() =
        runTest {
            val editor = editor()
            editor.startTextEditing()
            editor.confirmTextEditing("June", "caveat", "#2E2B28", 28f, 50f, 50f)
            val words = editor.document.elements.single()

            editor.startTextEditing(words.id)
            editor.confirmTextEditing("July", "patrick-hand", "#B3452F", 40f)

            val changed = assertIs<CanvasElement.Text>(editor.document.elements.single())
            assertEquals(words.id, changed.id)
            assertEquals("July", changed.content)
            assertEquals(words.transform, changed.transform)

            editor.startTextEditing(words.id)
            editor.cancelTextEditing()
            assertNull(editor.state.value.textEditing)
            assertEquals(listOf<CanvasElement>(changed), editor.document.elements)
        }

    @Test
    fun `drawing keeps the tool open and deselects`() =
        runTest {
            val editor = editor()
            editor.addPhoto(photo(), 0f, 0f)

            editor.setInkTool(InkTool.HIGHLIGHTER)
            val stroke = assertNotNull(inkStroke(listOf(InkPoint(0f, 0f, 1f), InkPoint(9f, 9f, 1f)), InkTool.HIGHLIGHTER, "#2E2B28"))
            editor.addDrawing(stroke)

            assertEquals(DrawingTool.Stroke(InkTool.HIGHLIGHTER), editor.state.value.drawingTool)
            assertNull(editor.state.value.selectedElementId)
            assertEquals(
                editor.document.elements.maxOf { it.zIndex },
                editor.document.elements
                    .last()
                    .zIndex,
            )

            editor.setShapeKind(ShapeKind.ARROW)
            assertEquals(DrawingTool.Shape(ShapeKind.ARROW), editor.state.value.drawingTool)
            editor.setActiveTool(CanvasTool.SELECT)
            assertNull(editor.state.value.drawingTool)
        }

    @Test
    fun `stickers come from the library and go on the canvas`() =
        runTest {
            val sticker = testSticker(id = Uuid.random(), artworkUri = "file:///stickers/cat.png", label = "Cat")
            val editor = editor(stickers = FakeStickerRepository(listOf(sticker)))

            editor.addSticker(sticker.id, 0f, 0f)

            assertEquals(
                "Cat",
                editor.state.value.shelfStickers
                    .single()
                    .label,
            )
            assertEquals(sticker.artwork.uri, editor.state.value.stickerUriMap[sticker.id])
            assertEquals(sticker.id, assertIs<CanvasElement.Sticker>(editor.document.elements.single()).stickerRef)
        }

    // --- Format and slides ---

    @Test
    fun `switching to a postcard and back keeps everything that was placed`() =
        runTest {
            val photos = List(5) { photo() }
            val editor = editor(CanvasStart.Photos(photos.map { it.momentRef.toString() }), FakeCanvasMemories(photos))
            val before = editor.document

            editor.setFormat(CanvasFormat.POSTCARD, content = null)
            assertEquals(before.elements, editor.document.elements)
            editor.setFormat(CanvasFormat.CAROUSEL, content = null)

            assertEquals(before.elements, editor.document.elements)
            assertEquals(before.frame.slideCount, editor.document.frame.slideCount)
        }

    @Test
    fun `removing the last slide shows the one before it`() =
        runTest {
            val photos = List(6) { photo() }
            val editor = editor(CanvasStart.Photos(photos.map { it.momentRef.toString() }), FakeCanvasMemories(photos))
            editor.addSlide(measure)
            val last = editor.document.frame.slideCount - 1
            assertEquals(last, editor.state.value.slide)

            editor.removeSlide(last, measure)

            assertEquals(last - 1, editor.state.value.slide)
        }

    @Test
    fun `a slide can go in front of any slide and everything after it moves along whole`() =
        runTest {
            val photos = List(6) { photo() }
            val editor = editor(CanvasStart.Photos(photos.map { it.momentRef.toString() }), FakeCanvasMemories(photos))
            val before = editor.document

            editor.addSlide(measure, index = 0)

            assertEquals(0, editor.state.value.slide)
            assertEquals(before.frame.slideCount + 1, editor.document.frame.slideCount)
            assertEquals(
                before.elements.map { it.transform.x + before.frame.width },
                editor.document.elements.map { it.transform.x },
            )

            editor.undo()
            assertEquals(before, editor.document)
        }

    @Test
    fun `each change is one step of undo and redo`() =
        runTest {
            val editor = editor()
            editor.addPhoto(photo(), 0f, 0f)
            val placed = editor.document
            editor.setBackground(CanvasBackground.SolidColor("#FFFFFF"))
            editor.setBackground(CanvasBackground.SolidColor("#FFFFFF"))
            assertTrue(editor.state.value.canUndo)

            editor.undo()
            assertEquals(placed, editor.document)
            editor.undo()
            assertTrue(editor.document.elements.isEmpty())
            assertFalse(editor.state.value.canUndo)

            editor.redo()
            assertEquals(placed, editor.document)
            assertTrue(editor.state.value.canRedo)
        }

    // --- Guides ---

    @Test
    fun `a guide turned on stays on for the next canvas and is not an edit`() =
        runTest {
            val editor = editor()
            assertEquals(setOf(CanvasGuide.SNAP), editor.state.value.guides)

            editor.setGuide(CanvasGuide.GRID, isOn = true)
            editor.setGuide(CanvasGuide.SNAP, isOn = false)
            advanceUntilIdle()

            assertFalse(editor.state.value.canUndo)
            assertEquals(setOf(CanvasGuide.GRID), editor().state.value.guides)
        }

    // --- Helpers ---

    private val CanvasEditorViewModel.document get() = state.value.document

    private val CanvasEditorViewModel.photos get() = document.elements.filterIsInstance<CanvasElement.Photo>()

    private fun TestScope.editor(
        start: CanvasStart = CanvasStart.Blank,
        memories: FakeCanvasMemories = FakeCanvasMemories(),
        id: Uuid = Uuid.random(),
        repository: PostcardRepository = postcards,
        stickers: FakeStickerRepository = FakeStickerRepository(),
    ): CanvasEditorViewModel =
        CanvasEditorViewModel(
            PostcardEditorTarget(postcardId = id, start = start),
            repository,
            stickers,
            memories,
            guideSettings,
            nameless = { "Untitled" },
        ).also { advanceUntilIdle() }

    private fun photo(
        ratio: Float = 0.75f,
        caption: String = "",
    ): MemoryPhoto {
        val id = Uuid.random()
        return MemoryPhoto("file:///photos/$id.jpg", id, Instant.parse("2026-06-14T18:00:00Z"), caption, ratio)
    }

    private fun postcard(
        id: Uuid,
        documentJson: String,
    ) = Postcard(id, "Untitled", Instant.parse("2026-06-14T18:00:00Z"), Instant.parse("2026-06-14T18:00:00Z"), null, documentJson)

    private fun decode(postcard: Postcard?): PostcardDocument =
        PostcardDocument.json.decodeFromString(PostcardDocument.serializer(), assertNotNull(postcard).documentJson)
}
