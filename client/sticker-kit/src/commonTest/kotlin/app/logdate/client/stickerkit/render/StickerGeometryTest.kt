package app.logdate.client.stickerkit.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.logdate.client.stickerkit.AlphaMask
import app.logdate.client.stickerkit.ContourFixtures
import app.logdate.client.stickerkit.OutlineMeasure
import app.logdate.client.stickerkit.StickerContour
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.client.stickerkit.contour.OutlineCache
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.test.runTest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StickerGeometryTest {
    @Test
    fun `a die cut box adds the outline on every side`() {
        val box = StickerGeometry.boxSize(100f, 50f, StickerStyle())

        assertEquals(112f, box.width, 0.001f)
        assertEquals(62f, box.height, 0.001f)
        assertEquals(Offset(6f, 6f), StickerGeometry.artworkInset(100f, 50f, StickerStyle()))
    }

    @Test
    fun `a die cut reserves two working cells beyond the outline width`() {
        val style = StickerStyle()

        assertEquals(6f, StickerGeometry.outlineMargin(100f, 50f, style), 0.001f)
        assertEquals(24.48f, StickerGeometry.outlineMargin(512f, 256f, style), 0.001f)
        assertEquals(48f, StickerGeometry.outlineMargin(1000f, 640f, style), 0.001f)
        assertEquals(48.96f, StickerGeometry.outlineMargin(1024f, 768f, style), 0.001f)
        assertEquals(40f, StickerGeometry.outlineMargin(1000f, 640f, style.copy(shape = StickerShape.CIRCLE)), 0.001f)
    }

    @Test
    fun `a die cut reserves the width its outline is rounded to`() {
        assertEquals(58f, StickerGeometry.outlineMargin(1000f, 640f, StickerStyle(outlineWidth = 0.046f)), 0.001f)
        assertEquals(52f, StickerGeometry.outlineMargin(1000f, 640f, StickerStyle(outlineWidth = 0.044f)), 0.001f)
        val circle = StickerStyle(shape = StickerShape.CIRCLE, outlineWidth = 0.046f)
        assertEquals(46f, StickerGeometry.outlineMargin(1000f, 640f, circle), 0.001f)
    }

    @Test
    fun `a circle sticker grows until its circle holds the artwork rectangle`() {
        val style = StickerStyle(shape = StickerShape.CIRCLE)

        val box = StickerGeometry.boxSize(100f, 50f, style)

        assertEquals(Size(119.803f, 119.803f), box.rounded())
        assertEquals(Offset(9.902f, 34.902f), StickerGeometry.artworkInset(100f, 50f, style).rounded())
    }

    @Test
    fun `a scallop sticker grows until its valleys hold the artwork rectangle`() {
        val style = StickerStyle(shape = StickerShape.SCALLOP)

        val box = StickerGeometry.boxSize(100f, 50f, style)

        assertEquals(Size(130.902f, 130.902f), box.rounded())
        assertEquals(Offset(15.451f, 40.451f), StickerGeometry.artworkInset(100f, 50f, style).rounded())
    }

    @Test
    fun `a rounded square grows only when the artwork reaches its rounded corners`() {
        val style = StickerStyle(shape = StickerShape.ROUNDED_SQUARE)

        assertEquals(Size(108f, 108f), StickerGeometry.boxSize(100f, 50f, style).rounded())
        assertEquals(Offset(4f, 29f), StickerGeometry.artworkInset(100f, 50f, style).rounded())
        assertEquals(Size(122.794f, 122.794f), StickerGeometry.boxSize(100f, 100f, style).rounded())
        assertEquals(Size(142.525f, 142.525f), StickerGeometry.boxSize(128f, 96f, style).rounded())
        assertEquals(Size(324f, 324f), StickerGeometry.boxSize(300f, 40f, style).rounded())
    }

    @Test
    fun `shaped stickers contain every corner of the artwork`() {
        for (shape in SHAPED) {
            for ((width, height) in ARTWORK_SIZES) {
                val style = StickerStyle(shape = shape, outlineWidth = 0.1f, tilt = 0f, shadow = false)
                val layout = StickerGeometry.layout(Size(400f, 400f), width, height, style)
                val innerSide = layout.boxRect.width - 2 * layout.margin

                for (offset in cornerOffsets(layout)) {
                    assertTrue(innerContains(shape, innerSide * (1f + SLACK), offset), "$shape holds $width by $height at $offset")
                }
            }
        }
    }

    @Test
    fun `shaped stickers grow no more than they need to`() {
        for (shape in SHAPED) {
            for ((width, height) in ARTWORK_SIZES) {
                val style = StickerStyle(shape = shape, outlineWidth = 0.1f, tilt = 0f, shadow = false)
                val layout = StickerGeometry.layout(Size(400f, 400f), width, height, style)
                val innerSide = layout.boxRect.width - 2 * layout.margin

                val tight = cornerOffsets(layout).any { !innerContains(shape, innerSide * (1f - SLACK), it) }
                assertTrue(tight, "$shape is bigger than $width by $height needs")
            }
        }
    }

    @Test
    fun `no shape means no outline`() {
        val style = StickerStyle(shape = StickerShape.NONE)

        assertEquals(Size(100f, 50f), StickerGeometry.boxSize(100f, 50f, style))
        assertEquals(0f, StickerGeometry.outlineMargin(100f, 50f, style))
    }

    @Test
    fun `outline widths are clamped`() {
        assertEquals(27f, StickerGeometry.outlineMargin(100f, 50f, StickerStyle(outlineWidth = 2f)), 0.001f)
        assertEquals(2f, StickerGeometry.outlineMargin(100f, 50f, StickerStyle(outlineWidth = Float.NaN)))
        assertEquals(25f, StickerGeometry.outlineMargin(100f, 50f, StickerStyle(shape = StickerShape.CIRCLE, outlineWidth = 2f)), 0.001f)
        assertEquals(0f, StickerGeometry.outlineMargin(100f, 50f, StickerStyle(shape = StickerShape.CIRCLE, outlineWidth = Float.NaN)))
    }

    @Test
    fun `a flat sticker without a shadow fills a matching area`() {
        val style = StickerStyle(shape = StickerShape.NONE, shadow = false, tilt = 0f)

        val layout = StickerGeometry.layout(Size(100f, 50f), 100, 50, style)

        assertEquals(Rect(0f, 0f, 100f, 50f), layout.artworkRect)
        assertEquals(Offset.Zero, layout.shadowOffset)
    }

    @Test
    fun `the intrinsic size includes the tilt and the shadow`() {
        val radians = 4.0 * PI / 180.0
        val width = 112.0 * cos(radians) + 62.0 * sin(radians) + 0.025 * 112.0
        val height = 112.0 * sin(radians) + 62.0 * cos(radians) + 0.025 * 112.0

        val size = StickerGeometry.intrinsicSize(100, 50, StickerStyle.Default)

        assertEquals(width.toFloat(), size.width, 0.01f)
        assertEquals(height.toFloat(), size.height, 0.01f)
    }

    @Test
    fun `the tilted sticker and its shadow fit inside the area`() {
        val areas = listOf(Size(200f, 200f), Size(300f, 120f), Size(90f, 400f))
        for (shape in StickerShape.entries) {
            for (area in areas) {
                val style = StickerStyle(shape = shape, outlineWidth = 0.08f, tilt = -12f)
                val layout = StickerGeometry.layout(area, 100, 50, style)
                val points = corners(layout).flatMap { listOf(it, it + layout.shadowOffset) }
                for (point in points) {
                    val inside = point.x in -EPSILON..area.width + EPSILON && point.y in -EPSILON..area.height + EPSILON
                    assertTrue(inside, "$shape in $area: $point")
                }
                val spanX = points.maxOf { it.x } - points.minOf { it.x }
                val spanY = points.maxOf { it.y } - points.minOf { it.y }
                assertTrue(abs(spanX - area.width) < 0.5f || abs(spanY - area.height) < 0.5f, "$shape in $area does not fill")
            }
        }
    }

    @Test
    fun `unknown artwork sizes lay out as nothing`() {
        val layout = StickerGeometry.layout(Size(100f, 100f), 0, 0, StickerStyle.Default)

        assertTrue(layout.boxRect.isEmpty)
        assertEquals(Size.Zero, StickerGeometry.intrinsicSize(0, 0, StickerStyle(shadow = false)))
    }

    @Test
    fun `a many-piece die cut outline stays inside the layout box`() {
        val style = StickerStyle(tilt = 0f, shadow = false)
        for ((width, height, spacing) in listOf(Triple(852, 492, 120), Triple(873, 504, 123))) {
            val mask = lattice(width, height, spacing)

            assertOutlineInsideBox(StickerContour.compute(mask, style.outlineWidth), width, height, style)
        }
    }

    @Test
    fun `a die cut outline drawn from a rounded width bucket stays inside the layout box`() =
        runTest {
            val style = StickerStyle(outlineWidth = 0.046f, tilt = 0f, shadow = false)
            val bucket = OutlineCache.widthBucket(style.outlineWidth)
            for ((width, height) in listOf(881 to 509, 883 to 511)) {
                val mask = lattice(width, height, spacing = 124)

                val outline = OutlineCache().getOrCompute("lattice $width by $height", bucket) { mask }

                assertOutlineInsideBox(outline, width, height, style)
            }
        }

    private fun lattice(
        width: Int,
        height: Int,
        spacing: Int,
    ): AlphaMask = ContourFixtures.diskLattice(width, height, spacing = spacing, margin = LATTICE_RADIUS, radius = LATTICE_RADIUS)

    private fun assertOutlineInsideBox(
        outline: StickerOutline,
        width: Int,
        height: Int,
        style: StickerStyle,
    ) {
        val layout = StickerGeometry.layout(StickerGeometry.intrinsicSize(width, height, style), width, height, style)
        val bounds = OutlineMeasure.bounds(outline, width, height)
        val scaleX = layout.artworkRect.width / width
        val scaleY = layout.artworkRect.height / height
        val left = layout.artworkRect.left + bounds.left * scaleX
        val right = layout.artworkRect.left + bounds.right * scaleX
        val top = layout.artworkRect.top + bounds.top * scaleY
        val bottom = layout.artworkRect.top + bounds.bottom * scaleY
        val box = layout.boxRect
        assertTrue(left >= box.left - EPSILON, "$width by $height: left $left in $box")
        assertTrue(right <= box.right + EPSILON, "$width by $height: right $right in $box")
        assertTrue(top >= box.top - EPSILON, "$width by $height: top $top in $box")
        assertTrue(bottom <= box.bottom + EPSILON, "$width by $height: bottom $bottom in $box")
    }

    /** Whether a point [offset] from the center of a shape with an inner square of [side] lies inside the shape. */
    private fun innerContains(
        shape: StickerShape,
        side: Float,
        offset: Offset,
    ): Boolean {
        val half = side / 2f
        return when (shape) {
            StickerShape.CIRCLE -> {
                offset.getDistance() <= half
            }

            StickerShape.SCALLOP -> {
                offset.getDistance() <= half * SCALLOP_VALLEY_FRACTION
            }

            StickerShape.ROUNDED_SQUARE -> {
                val x = abs(offset.x)
                val y = abs(offset.y)
                val arcCenter = half - ROUNDED_CORNER_FRACTION * side
                when {
                    x > half || y > half -> false
                    x <= arcCenter || y <= arcCenter -> true
                    else -> Offset(x - arcCenter, y - arcCenter).getDistance() <= ROUNDED_CORNER_FRACTION * side
                }
            }

            else -> {
                error("$shape has no inner shape")
            }
        }
    }

    private fun cornerOffsets(layout: StickerLayout): List<Offset> =
        with(layout.artworkRect) { listOf(topLeft, topRight, bottomRight, bottomLeft) }.map { it - layout.boxCenter }

    private fun Size.rounded(): Size = Size(round(width * 1000f) / 1000f, round(height * 1000f) / 1000f)

    @Test
    fun `the die cut margin of a width covers the outline of every narrower bucket`() {
        val widest = OutlineCache.widthBucket(StickerGeometry.MAX_OUTLINE_FRACTION)
        for ((width, height) in ARTWORK_SIZES) {
            val longEdge = maxOf(width, height)
            for (bucket in 0..widest) {
                for (offset in BUCKET_OFFSETS) {
                    val style = StickerStyle(shape = StickerShape.DIE_CUT, outlineWidth = (bucket + offset) / BUCKETS_PER_UNIT)
                    if (OutlineCache.widthBucket(style.outlineWidth) != bucket) continue
                    val margin = StickerGeometry.outlineMargin(width.toFloat(), height.toFloat(), style)
                    for (narrower in 0..bucket) {
                        val drawn = OutlineCache.bucketWidth(narrower) * longEdge
                        assertTrue(
                            drawn <= margin,
                            "bucket $narrower draws $drawn px past the $margin px reserved for bucket $bucket at ${width}x$height",
                        )
                    }
                }
            }
        }
    }

    private fun Offset.rounded(): Offset = Offset(round(x * 1000f) / 1000f, round(y * 1000f) / 1000f)

    private fun corners(layout: StickerLayout): List<Offset> {
        val radians = layout.tilt * PI.toFloat() / 180f
        val c = cos(radians)
        val s = sin(radians)
        val center = layout.boxCenter
        return with(layout.boxRect) { listOf(topLeft, topRight, bottomRight, bottomLeft) }.map { corner ->
            val dx = corner.x - center.x
            val dy = corner.y - center.y
            Offset(center.x + dx * c - dy * s, center.y + dx * s + dy * c)
        }
    }

    private companion object {
        const val EPSILON = 0.01f
        const val LATTICE_RADIUS = 6
        const val SLACK = 0.0001f
        const val BUCKETS_PER_UNIT = 100f
        val BUCKET_OFFSETS = listOf(-0.4f, 0f, 0.4f)
        const val ROUNDED_CORNER_FRACTION = 0.22f

        /** A scallop's valleys, as a fraction of its outer radius: bumps of 20% centered at 80%, 16 around. */
        val SCALLOP_VALLEY_FRACTION: Float =
            (0.8 * cos(PI / 16) + sqrt(0.2 * 0.2 - (0.8 * sin(PI / 16)).pow(2))).toFloat()

        val SHAPED = listOf(StickerShape.CIRCLE, StickerShape.ROUNDED_SQUARE, StickerShape.SCALLOP)
        val ARTWORK_SIZES =
            listOf(100 to 100, 100 to 50, 50 to 100, 128 to 96, 96 to 128, 1024 to 768, 300 to 40, 40 to 300)
    }
}
