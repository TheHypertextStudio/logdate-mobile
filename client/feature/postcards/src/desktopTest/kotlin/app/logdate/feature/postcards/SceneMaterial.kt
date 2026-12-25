package app.logdate.feature.postcards

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.feature.postcards.fakes.testSticker
import app.logdate.feature.postcards.memories.MemoryPhoto
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Photos and stickers for the pictures of the editor that people look at. */
internal object SceneMaterial {
    private val noon = Instant.parse("2026-06-14T12:00:00Z")

    /** Photos from the folder in `LOGDATE_SCENE_PHOTOS`, or one sample photo several times. */
    val photos: List<MemoryPhoto> by lazy {
        val files =
            System.getenv("LOGDATE_SCENE_PHOTOS")?.let { folder ->
                File(folder)
                    .listFiles()
                    .orEmpty()
                    .filter { it.extension == "jpg" }
                    .sorted()
            } ?: List(6) { File("../../../app/android-main/src/debug/assets/sample_note_photo.jpg").canonicalFile }
        files.mapIndexed { index, file ->
            val image = Image.makeFromEncoded(file.readBytes())
            MemoryPhoto(
                "${file.toURI()}#$index",
                Uuid.random(),
                noon + index.minutes,
                aspectRatio = image.width.toFloat() / image.height,
            )
        }
    }

    val sun by lazy { sticker("sun") { drawSun() } }
    val boat by lazy { sticker("boat") { drawBoat() } }
    val leaf by lazy { sticker("leaf") { drawLeaf() } }

    /** Draws a cut-out: what [draw] draws, on a white edge. */
    private fun sticker(
        name: String,
        draw: DrawScope.() -> List<Pair<Path, Color>>,
    ) = File
        .createTempFile(name, ".png")
        .apply {
            deleteOnExit()
            val bitmap = ImageBitmap(PIXELS, PIXELS)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(PIXELS.toFloat(), PIXELS.toFloat())) {
                val parts = draw()
                parts.forEach { (path) ->
                    drawPath(path, Color.White, style = Stroke(EDGE, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(path, Color.White)
                }
                parts.forEach { (path, color) -> drawPath(path, color) }
            }
            writeBytes(Image.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData()!!.bytes)
        }.let { testSticker(Uuid.random(), it.toURI().toString(), name) }

    private fun DrawScope.drawSun(): List<Pair<Path, Color>> {
        val rays =
            Path().apply {
                repeat(RAYS * 2) { step ->
                    val angle = PI * step / RAYS
                    val reach = if (step % 2 == 0) size.width * 0.43f else size.width * 0.3f
                    val point = center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * reach
                    if (step == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                }
                close()
            }
        val face = Path().apply { addOval(Rect(center, size.width * 0.23f)) }
        return listOf(rays to Color(0xFFF2A93B), face to Color(0xFFFFD36B))
    }

    private fun DrawScope.drawBoat(): List<Pair<Path, Color>> {
        fun shape(vararg points: Pair<Float, Float>) =
            Path().apply {
                points.forEachIndexed { index, (x, y) ->
                    if (index == 0) moveTo(x * size.width, y * size.height) else lineTo(x * size.width, y * size.height)
                }
                close()
            }
        return listOf(
            shape(0.49f to 0.1f, 0.53f to 0.1f, 0.53f to 0.7f, 0.49f to 0.7f) to Color(0xFF7A4E33),
            shape(0.56f to 0.14f, 0.86f to 0.62f, 0.56f to 0.62f) to Color(0xFFD9573F),
            shape(0.46f to 0.24f, 0.46f to 0.62f, 0.2f to 0.62f) to Color(0xFFF1D9A8),
            shape(0.1f to 0.69f, 0.9f to 0.69f, 0.76f to 0.88f, 0.24f to 0.88f) to Color(0xFF2F5D7C),
        )
    }

    private fun DrawScope.drawLeaf(): List<Pair<Path, Color>> {
        val w = size.width
        val blade =
            Path().apply {
                moveTo(w * 0.2f, w * 0.84f)
                cubicTo(w * 0.08f, w * 0.3f, w * 0.5f, w * 0.1f, w * 0.88f, w * 0.1f)
                cubicTo(w * 0.9f, w * 0.5f, w * 0.7f, w * 0.92f, w * 0.2f, w * 0.84f)
            }
        val vein =
            Path().apply {
                moveTo(w * 0.12f, w * 0.92f)
                quadraticTo(w * 0.4f, w * 0.5f, w * 0.74f, w * 0.24f)
                quadraticTo(w * 0.44f, w * 0.56f, w * 0.17f, w * 0.94f)
                close()
            }
        return listOf(blade to Color(0xFF5E8F57), vein to Color(0xFF3E6A3C))
    }

    private const val PIXELS = 480
    private const val EDGE = 40f
    private const val RAYS = 12
}
