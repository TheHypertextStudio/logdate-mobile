@file:OptIn(ExperimentalTestApi::class)

package app.logdate.feature.postcards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.logdate.feature.postcards.fakes.FakeCanvasGuideSettings
import app.logdate.feature.postcards.fakes.FakeCanvasMemories
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.ElementSize
import app.logdate.feature.postcards.model.InkPoint
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.PhotoSpread
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.StrokeSize
import app.logdate.feature.postcards.model.inkStroke
import app.logdate.feature.postcards.ui.CanvasEditorContent
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.CanvasTool
import app.logdate.feature.postcards.ui.DrawingLayer
import app.logdate.feature.postcards.ui.FontChoice
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.rememberCanvasImages
import app.logdate.feature.postcards.ui.rememberCanvasPainter
import app.logdate.shared.model.stickers.Sticker
import app.logdate.ui.theme.LogDateTheme
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** Carousels whose photos, stickers, words and drawings lie across the seams, drawn as a whole and in the editor. */
class MediaBetweenSlidesTest {
    private val photos = SceneMaterial.photos
    private val devices = listOf(Triple("phone", 400, 860), Triple("landscape-phone", 800, 360), Triple("tablet", 1280, 800))

    /** Drawn on first use, because drawing only works once a test has set up Compose. */
    private val stickers by lazy { listOf(SceneMaterial.sun, SceneMaterial.boat, SceneMaterial.leaf) }
    private val slide = CanvasFrame.SLIDE_WIDTH
    private val height = CanvasFrame.carousel(CanvasSize.PORTRAIT).height

    @Test
    fun photos() = example("photos", photos = listOf(7, 3, 4, 5, 10, 12, 0, 1)) {}

    @Test
    fun stickers() =
        example("stickers", photos = listOf(2, 6, 9, 5)) {
            put(SceneMaterial.sun, seam = 1, y = 0.8f, scale = 2f, turn = 8f)
            put(SceneMaterial.boat, seam = 2, y = 0.2f, scale = 2.1f, turn = -6f)
            put(SceneMaterial.leaf, seam = 3, y = 0.76f, scale = 1.9f, turn = 12f)
        }

    @Test
    fun words() =
        example("words", photos = listOf(5, 6)) {
            addSlide(measure = { ElementSize(slide * 0.7f, slide * 0.5f) })
            addPhoto(SceneMaterial.photos[3], slide * 2.6f, height * 0.68f)
            write("a week at the lake", seam = 2, y = 0.12f, size = 68f)
        }

    @Test
    fun `a drawing on the background`() =
        example("drawing", photos = listOf(3, 1, 8, 6)) {
            setBackground(CanvasBackground.SolidColor("#E3EBDD"))
            startDrawing(DrawingLayer.BACKGROUND)
            val end = state.value.document.frame.width * state.value.document.frame.imageCount
            listOf(0.5f to "#4C7A53", 0.58f to "#D08A2E").forEach { (y, color) ->
                val points = (0..200).map { InkPoint(end * it / 200, height * (y + 0.2f * sin(it / 200f * 5 * PI).toFloat())) }
                addDrawing(inkStroke(points, InkTool.PEN, color, StrokeSize.THICK)!!)
            }
            setActiveTool(CanvasTool.SELECT)
        }

    @Test
    fun `one photo behind every slide`() =
        example("background", photos = listOf(5, 6, 7, 3)) {
            val lake = SceneMaterial.photos[2 % SceneMaterial.photos.size]
            setBackground(CanvasBackground.Photo(lake.mediaUri, lake.momentRef, spread = PhotoSpread.ACROSS, fade = 0.15f))
        }

    private fun CanvasEditorViewModel.put(
        sticker: Sticker,
        seam: Int,
        y: Float,
        scale: Float,
        turn: Float,
    ) {
        addSticker(sticker.id, slide * seam, height * y)
        transformElement(state.value.selectedElementId!!, scale, turn)
    }

    private fun CanvasEditorViewModel.write(
        words: String,
        seam: Int,
        y: Float,
        size: Float,
    ) {
        startTextEditing()
        confirmTextEditing(words, FontChoice.CAVEAT.id, "#2E2B28", size, slide * seam, height * y)
    }

    private fun example(
        name: String,
        photos: List<Int>,
        prepare: CanvasEditorViewModel.() -> Unit,
    ) {
        val chosen = photos.map { this.photos[it % this.photos.size] }.distinct()
        lateinit var finished: PostcardDocument
        devices.forEach { (device, width, height) ->
            runDesktopComposeUiTest(width = width * SCALE, height = height * SCALE) {
                val editor =
                    CanvasEditorViewModel(
                        PostcardEditorTarget(Uuid.random(), CanvasStart.Photos(chosen.map { it.momentRef.toString() })),
                        FakePostcardRepository(),
                        FakeStickerRepository(stickers),
                        FakeCanvasMemories(this@MediaBetweenSlidesTest.photos),
                        FakeCanvasGuideSettings(),
                    )
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(SCALE.toFloat())) {
                        LogDateTheme(dynamicColor = false) {
                            val state by editor.state.collectAsState()
                            CanvasEditorContent(state, editor, rememberCanvasPainter(), onClose = {}, onShare = {}, onOpenDay = null)
                        }
                    }
                }
                waitForIdle()
                editor.prepare()
                editor.selectElement(null)
                editor.showSlide(1)
                settle()
                save("$name-$device")
                finished = editor.state.value.document
            }
        }
        val frame = finished.frame
        assertTrue(frame.imageCount > 1)
        val whole = CanvasArea(0f, 0f, frame.width * frame.imageCount, frame.height)
        runDesktopComposeUiTest(width = whole.width.toInt() * SCALE, height = whole.height.toInt() * SCALE) {
            setContent {
                val painter = rememberCanvasPainter()
                val images = rememberCanvasImages(finished, stickers.associate { it.id to it.artwork.uri })
                Canvas(Modifier.fillMaxSize()) { with(painter) { drawDocument(finished, whole, images) } }
            }
            settle()
            save("$name-all-${frame.imageCount}")
        }
    }

    /** Pictures load on other threads, which the test clock doesn't wait for. */
    private fun DesktopComposeUiTest.settle() =
        repeat(6) {
            waitForIdle()
            Thread.sleep(300)
            waitForIdle()
        }

    private fun DesktopComposeUiTest.save(name: String) {
        val output = File("build/reports/between-slides/$name.png")
        output.parentFile.mkdirs()
        output.writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
    }

    private companion object {
        const val SCALE = 2
    }
}
