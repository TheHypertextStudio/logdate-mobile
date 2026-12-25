package app.logdate.feature.postcards

import androidx.lifecycle.viewModelScope
import app.logdate.feature.postcards.fakes.FakeCanvasGuideSettings
import app.logdate.feature.postcards.fakes.FakeCanvasMemories
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.ElementSize
import app.logdate.feature.postcards.model.InkPoint
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.PhotoSpread
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.inkStroke
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.CanvasTool
import app.logdate.feature.postcards.ui.DrawingLayer
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** What lies behind everything else: a color, a photo, and drawing on either. */
@OptIn(ExperimentalCoroutinesApi::class)
class CanvasBackgroundTest {
    private val photo =
        CanvasBackground.Photo(
            "file:///lake.jpg",
            Uuid.random(),
            altText = "A lake",
            spread = PhotoSpread.ACROSS,
            paper = "#33404F",
            fade = 0.4f,
        )
    private lateinit var editor: CanvasEditorViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editor =
            CanvasEditorViewModel(
                PostcardEditorTarget(Uuid.random()),
                FakePostcardRepository(),
                FakeStickerRepository(),
                FakeCanvasMemories(),
                FakeCanvasGuideSettings(),
            )
    }

    @AfterTest
    fun tearDown() {
        editor.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private val document get() = editor.state.value.document

    @Test
    fun `a photo and a drawing behind the canvas are saved with it`() {
        editor.setBackground(photo)
        drawOnBackground(atX = 40f)

        val json = PostcardDocument.json.encodeToString(PostcardDocument.serializer(), document)
        val reopened = PostcardDocument.json.decodeFromString(PostcardDocument.serializer(), json)

        assertEquals(photo, reopened.background)
        assertEquals(document.backgroundDrawing, reopened.backgroundDrawing)
    }

    @Test
    fun `a canvas saved before there were drawings on the background still opens`() {
        val json = PostcardDocument.json.encodeToString(PostcardDocument.serializer(), document)
        assertFalse("backgroundDrawing" in json)

        assertEquals(emptyList(), PostcardDocument.json.decodeFromString(PostcardDocument.serializer(), json).backgroundDrawing)
    }

    @Test
    fun `drawing on the background stays out of what can be moved`() {
        drawOnBackground(atX = 40f)

        assertEquals(emptyList(), document.elements)
        assertEquals(1, document.backgroundDrawing.size)
        assertFalse(document.isBlank)

        editor.undo()
        assertTrue(document.isBlank)
    }

    @Test
    fun `leaving the drawing tool puts the next drawing on top again`() {
        editor.startDrawing(DrawingLayer.BACKGROUND)
        assertTrue(editor.state.value.isDrawingOnBackground)
        editor.setActiveTool(CanvasTool.SELECT)
        editor.setActiveTool(CanvasTool.INK)

        assertFalse(editor.state.value.isDrawingOnBackground)
    }

    @Test
    fun `one drag of the eraser is one undo and leaves the other layer alone`() {
        editor.addDrawing(stroke(atX = 10f))
        drawOnBackground(atX = 40f)
        drawOnBackground(atX = 90f)
        val drawn = document

        document.backgroundDrawing.forEach { line -> editor.erase { it == line } }
        editor.endContinuousEdit()
        assertEquals(emptyList(), document.backgroundDrawing)
        assertEquals(1, document.elements.size)

        editor.undo()
        assertEquals(drawn, document)
    }

    @Test
    fun `sliding to a color is one undo`() {
        val before = document.background
        listOf("#101010", "#202020", "#303030").forEach { editor.adjustBackground(CanvasBackground.SolidColor(it)) }
        editor.endContinuousEdit()

        editor.undo()
        assertEquals(before, document.background)
        assertFalse(editor.state.value.canUndo)
    }

    @Test
    fun `a drawing on the background moves with its slide`() {
        editor.setFormat(CanvasFormat.CAROUSEL, null)
        drawOnBackground(atX = CanvasFrame.SLIDE_WIDTH + 40f)

        editor.moveSlide(from = 1, to = 0) { ElementSize(20f, 20f) }

        assertEquals(
            40f,
            document.backgroundDrawing
                .single()
                .transform.x,
        )
    }

    private fun drawOnBackground(atX: Float) {
        editor.startDrawing(DrawingLayer.BACKGROUND)
        editor.addDrawing(stroke(atX))
    }

    private fun stroke(atX: Float) = inkStroke(listOf(InkPoint(atX, 20f), InkPoint(atX + 20f, 40f)), InkTool.PEN, "#2E2B28")!!
}
