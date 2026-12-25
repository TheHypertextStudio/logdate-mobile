package app.logdate.feature.postcards

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.InkPoint
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.LayoutPhoto
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.feature.postcards.model.arrangeCarousel
import app.logdate.feature.postcards.model.drawnShape
import app.logdate.feature.postcards.model.exportArea
import app.logdate.feature.postcards.model.inkStroke
import app.logdate.feature.postcards.ui.CanvasExporter
import app.logdate.feature.postcards.ui.CanvasPainter
import app.logdate.feature.postcards.ui.CanvasSurface
import app.logdate.feature.postcards.ui.CanvasViewportState
import app.logdate.feature.postcards.ui.rememberCanvasImages
import app.logdate.feature.postcards.ui.rememberCanvasPainter
import app.logdate.shared.model.PhotoPresentation
import coil3.PlatformContext
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image
import java.io.File
import java.net.URI
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** The images people share have to be what they saw while making them. */
@OptIn(ExperimentalTestApi::class)
class CanvasExporterTest {
    private val folder = createTempDirectory("canvas-export").toFile()

    @AfterTest
    fun tearDown() {
        folder.deleteRecursively()
    }

    @Test
    fun `finished images match the editor`() = assertExportMatchesScreen(fontScale = 1f)

    @Test
    fun `someone's large text setting changes neither the canvas nor its images`() = assertExportMatchesScreen(fontScale = 2f)

    @Test
    fun `a carousel makes one full size image for each slide and nothing from the original files`() {
        val files = export(document())

        assertEquals(document().frame.slideCount, files.size)
        files.forEach { file ->
            val image = Image.makeFromEncoded(file.readBytes())
            assertEquals(1080, image.width)
            assertEquals(1350, image.height)
            assertFalse(file.readBytes().decodeToString().contains("Exif"))
        }
    }

    @Test
    fun `a photo across two slides is on both images`() {
        val photo = document().elements.filterIsInstance<CanvasElement.Photo>().first()
        val across =
            photo.copy(
                width = CanvasFrame.SLIDE_WIDTH,
                height = 300f,
                presentation = PhotoPresentation.EdgeToEdge,
                caption = "",
                transform = ElementTransform(x = CanvasFrame.SLIDE_WIDTH / 2, y = 60f),
            )

        val slides = export(document().copy(elements = listOf(across))).map { decode(it).toPixelMap() }

        assertEquals(2, slides.size)
        // The slides show the two halves of one picture, so crossing the cut changes it no more than any one-pixel step does.
        val rows = 200..1000
        val before = rows.map { y -> slides[0][1078, y] }
        val left = rows.map { y -> slides[0][1079, y] }
        val right = rows.map { y -> slides[1][0, y] }
        val step = averageDifference(before, left)
        val cut = averageDifference(left, right)
        assertTrue(cut < step * 1.5, "crossing the cut changes the picture by $cut, but one pixel by $step")
        assertTrue(right.distinct().size > 100, "the second slide has no picture")
    }

    @Test
    fun `an image that cannot be written fails the whole export`() {
        val notAFolder = File(folder, "file").apply { writeText("") }

        assertNull(exportUris(document(), DesktopCanvasImageFiles(notAFolder)))
    }

    private fun assertExportMatchesScreen(fontScale: Float) =
        runDesktopComposeUiTest(width = 420, height = 560) {
            val document = document()
            val viewport = CanvasViewportState()
            lateinit var painter: CanvasPainter
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    painter = rememberCanvasPainter()
                    CanvasSurface(
                        document,
                        slide = 0,
                        painter,
                        rememberCanvasImages(document, emptyMap()),
                        viewport,
                        onSlideChange = {},
                    )
                }
            }
            waitForIdle()
            val exported = decode(export(document).first())
            val area = document.frame.exportArea(0, null)
            val topLeft = viewport.toScreen(Offset(area.left, area.top))
            val bottomRight = viewport.toScreen(Offset(area.right, area.bottom))

            // Pictures load on other threads, which the test clock doesn't wait for.
            var match = 0f
            for (attempt in 1..PICTURE_LOAD_ATTEMPTS) {
                Thread.sleep(PICTURE_LOAD_MS)
                waitForIdle()
                match = shareOfMatchingSquares(onRoot().captureToImage(), topLeft, bottomRight, exported)
                if (match > 0.99f) break
            }
            assertTrue(match > 0.99f, "only $match of the slide matches its image")
        }

    /** Compares the average color of small squares, because the two are drawn at different sizes. */
    private fun shareOfMatchingSquares(
        screen: ImageBitmap,
        topLeft: Offset,
        bottomRight: Offset,
        exported: ImageBitmap,
    ): Float {
        val onScreen = screen.toPixelMap()
        val inFile = exported.toPixelMap()
        val inside = 1 until GRID - 1
        val squares = inside.flatMap { row -> inside.map { column -> row to column } }
        val matching =
            squares.count { (row, column) ->
                val seen = onScreen.average(topLeft, bottomRight, row, column)
                val saved = inFile.average(Offset.Zero, Offset(exported.width.toFloat(), exported.height.toFloat()), row, column)
                seen.isNear(saved)
            }
        return matching / squares.size.toFloat()
    }

    private fun PixelMap.average(
        topLeft: Offset,
        bottomRight: Offset,
        row: Int,
        column: Int,
    ): Color {
        val step = (bottomRight - topLeft) / GRID.toFloat()
        val samples =
            List(SAMPLES * SAMPLES) { index ->
                val x = topLeft.x + step.x * (column + (index % SAMPLES + 0.5f) / SAMPLES)
                val y = topLeft.y + step.y * (row + (index / SAMPLES + 0.5f) / SAMPLES)
                this[x.toInt(), y.toInt()]
            }
        return Color(
            samples
                .map {
                    it.red
                }.average()
                .toFloat(),
            samples.map { it.green }.average().toFloat(),
            samples.map { it.blue }.average().toFloat(),
        )
    }

    private fun Color.isNear(other: Color): Boolean =
        maxOf(abs(red - other.red), abs(green - other.green), abs(blue - other.blue)) < COLOR_TOLERANCE

    private fun averageDifference(
        some: List<Color>,
        others: List<Color>,
    ): Double = some.zip(others).map { (a, b) -> abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) }.average()

    private fun export(document: PostcardDocument): List<File> =
        assertNotNull(exportUris(document, DesktopCanvasImageFiles(folder))).map {
            File(URI(it))
        }

    private fun exportUris(
        document: PostcardDocument,
        files: DesktopCanvasImageFiles,
    ): List<String>? {
        lateinit var painter: CanvasPainter
        runDesktopComposeUiTest(width = 10, height = 10) {
            setContent { painter = rememberCanvasPainter() }
            waitForIdle()
        }
        return runBlocking { CanvasExporter(files).export(document, emptyMap(), painter, PlatformContext.INSTANCE) }
    }

    private fun decode(file: File): ImageBitmap = Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap()

    private fun document(): PostcardDocument {
        val photo = File("../../../app/android-main/src/debug/assets/sample_note_photo.jpg").canonicalFile.toURI().toString()
        val arrangement = arrangeCarousel(List(2) { LayoutPhoto(photo, Uuid.random(), null, 1.33f, caption = "Our campsite") })
        val now = Clock.System.now()
        val extras =
            listOfNotNull(
                CanvasElement.Text(
                    id = Uuid.random(),
                    content = "He made it about ten minutes before deciding the blanket was the better adventure.",
                    fontFamily = "caveat",
                    color = "#33638C",
                    fontSize = 26f,
                    transform = ElementTransform(x = CanvasFrame.SLIDE_WIDTH / 2 - 140f, y = 12f, rotation = 3f),
                    zIndex = 10,
                ),
                inkStroke(List(20) { InkPoint(20f + it * 12f, 400f + (it % 4) * 6f, 1f) }, InkTool.HIGHLIGHTER, "#D08A2E", zIndex = 11),
                drawnShape(ShapeKind.ARROW, 300f, 420f, 240f, 330f, "#B3452F", zIndex = 12),
            )
        return PostcardDocument(
            id = Uuid.random(),
            title = "Milo",
            createdAt = now,
            modifiedAt = now,
            frame = arrangement.frame,
            background = CanvasBackground.SolidColor("#F3ECDF"),
            elements = arrangement.elements + extras,
        )
    }

    private companion object {
        const val GRID = 50
        const val SAMPLES = 8
        const val COLOR_TOLERANCE = 0.08f
        const val PICTURE_LOAD_MS = 500L
        const val PICTURE_LOAD_ATTEMPTS = 20
    }
}
