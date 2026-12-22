package app.logdate.feature.print.card

import app.logdate.feature.print.product.PrintProduct

/** One page of a print file: a finished JPEG and its size in pixels. */
class PrintPage(
    val jpeg: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Wraps finished pages into a PDF at the real size of [product], with the cut marked so a print shop
 * knows what is bleed.
 *
 * The file holds the pages and their sizes and nothing else: no title, author, date, device or place.
 */
fun printPdf(
    product: PrintProduct,
    pages: List<PrintPage>,
): ByteArray {
    val file = PdfBytes()
    val offsets = mutableListOf<Int>()

    fun addObject(write: PdfBytes.() -> Unit) {
        offsets += file.size
        file.text("${offsets.size} 0 obj\n")
        file.write()
        file.text("\nendobj\n")
    }

    val width = product.page.width.points()
    val height = product.page.height.points()
    val bleed = product.bleed.points()
    val cut = "[$bleed $bleed ${(product.page.width - product.bleed).points()} ${(product.page.height - product.bleed).points()}]"

    file.text("%PDF-1.4\n")
    addObject { text("<< /Type /Catalog /Pages 2 0 R >>") }
    addObject {
        val kids = pages.indices.joinToString(" ") { "${FIRST_PAGE + it * OBJECTS_PER_PAGE} 0 R" }
        text("<< /Type /Pages /Kids [$kids] /Count ${pages.size} >>")
    }
    pages.forEachIndexed { index, page ->
        val number = FIRST_PAGE + index * OBJECTS_PER_PAGE
        addObject {
            text(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $width $height] /BleedBox [0 0 $width $height] /TrimBox $cut " +
                    "/Resources << /XObject << /Page ${number + 2} 0 R >> >> /Contents ${number + 1} 0 R >>",
            )
        }
        addObject {
            val drawing = "q $width 0 0 $height 0 0 cm /Page Do Q"
            text("<< /Length ${drawing.length} >>\nstream\n$drawing\nendstream")
        }
        addObject {
            text(
                "<< /Type /XObject /Subtype /Image /Width ${page.widthPx} /Height ${page.heightPx} /ColorSpace /DeviceRGB " +
                    "/BitsPerComponent 8 /Filter /DCTDecode /Length ${page.jpeg.size} >>\nstream\n",
            )
            bytes(page.jpeg)
            text("\nendstream")
        }
    }
    val table = file.size
    file.text("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
    offsets.forEach { file.text("${it.toString().padStart(OFFSET_DIGITS, '0')} 00000 n \n") }
    file.text("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$table\n%%EOF\n")
    return file.toByteArray()
}

/** A PDF measures in points, 72 to an inch. Whole numbers are written without a decimal point. */
private fun Float.points(): String {
    val points = this * POINTS_PER_INCH
    return if (points == points.toInt().toFloat()) points.toInt().toString() else points.toString()
}

private class PdfBytes {
    private val chunks = mutableListOf<ByteArray>()
    var size = 0
        private set

    fun bytes(value: ByteArray) {
        chunks += value
        size += value.size
    }

    fun text(value: String) = bytes(value.encodeToByteArray())

    fun toByteArray(): ByteArray {
        val all = ByteArray(size)
        var position = 0
        chunks.forEach {
            it.copyInto(all, position)
            position += it.size
        }
        return all
    }
}

private const val POINTS_PER_INCH = 72f
private const val FIRST_PAGE = 3
private const val OBJECTS_PER_PAGE = 3
private const val OFFSET_DIGITS = 10
