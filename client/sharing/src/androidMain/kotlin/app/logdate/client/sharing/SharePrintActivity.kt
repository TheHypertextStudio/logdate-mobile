package app.logdate.client.sharing

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import io.github.aakira.napier.Napier
import java.io.FileOutputStream

/**
 * Translucent trampoline activity that launches Android's print spooler for shared text,
 * such as a voice recording transcript launched from a system sharesheet `ChooserAction`.
 */
class SharePrintActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TEXT)?.takeIf(String::isNotBlank)
        if (text == null) {
            finish()
            return
        }
        val title = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TITLE)?.takeIf(String::isNotBlank)
        val jobName = title ?: "LogDate transcript"
        val printManager = getSystemService(PrintManager::class.java)
        if (printManager == null) {
            Napier.w("PrintManager unavailable; cannot print shared text")
            finish()
            return
        }
        printManager.print(
            jobName,
            TextPrintDocumentAdapter(
                activity = this,
                jobName = jobName,
                title = title,
                body = text,
            ),
            null,
        )
    }

    private class TextPrintDocumentAdapter(
        private val activity: Activity,
        private val jobName: String,
        private val title: String?,
        private val body: String,
    ) : PrintDocumentAdapter() {
        private var attributes: PrintAttributes? = null

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val resolvedAttributes = newAttributes ?: oldAttributes
            attributes = resolvedAttributes
            val pageRanges =
                if (resolvedAttributes != null) {
                    val mediaSize = resolvedAttributes.mediaSize ?: PrintAttributes.MediaSize.NA_LETTER
                    val contentWidth = (pointsFromMils(mediaSize.widthMils) - MARGIN_PT * 2).coerceAtLeast(MIN_CONTENT_SIZE_PT)
                    val contentHeight = (pointsFromMils(mediaSize.heightMils) - MARGIN_PT * 2).coerceAtLeast(MIN_CONTENT_SIZE_PT)
                    paginate(contentWidth, contentHeight).size
                } else {
                    1
                }
            val info =
                PrintDocumentInfo
                    .Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pageRanges.coerceAtLeast(1))
                    .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            val resolvedAttributes = attributes
            if (resolvedAttributes == null) {
                callback.onWriteFailed("Missing print attributes")
                return
            }
            val pdfDocument = PrintedPdfDocument(activity, resolvedAttributes)
            try {
                val mediaSize = resolvedAttributes.mediaSize ?: PrintAttributes.MediaSize.NA_LETTER
                val contentWidth = (pointsFromMils(mediaSize.widthMils) - MARGIN_PT * 2).coerceAtLeast(MIN_CONTENT_SIZE_PT)
                val contentHeight = (pointsFromMils(mediaSize.heightMils) - MARGIN_PT * 2).coerceAtLeast(MIN_CONTENT_SIZE_PT)
                val layout = buildTextLayout(contentWidth)
                val pageLineRanges = paginate(layout, contentHeight)
                pageLineRanges.forEachIndexed { pageIndex, lineRange ->
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                        return
                    }
                    val page = pdfDocument.startPage(pageIndex)
                    val canvas = page.canvas
                    canvas.save()
                    canvas.translate(MARGIN_PT.toFloat(), MARGIN_PT.toFloat() - layout.getLineTop(lineRange.first))
                    canvas.clipRect(
                        0,
                        layout.getLineTop(lineRange.first),
                        contentWidth,
                        layout.getLineBottom(lineRange.last),
                    )
                    layout.draw(canvas)
                    canvas.restore()
                    pdfDocument.finishPage(page)
                }
                FileOutputStream(destination.fileDescriptor).use { out ->
                    pdfDocument.writeTo(out)
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                Napier.e("Failed to write printed transcript PDF", e)
                callback.onWriteFailed(e.message)
            } finally {
                pdfDocument.close()
            }
        }

        override fun onFinish() {
            activity.finish()
        }

        private fun buildTextLayout(contentWidth: Int): StaticLayout {
            val content =
                if (title != null && !body.startsWith(title)) {
                    "$title\n\n$body"
                } else {
                    body
                }
            val paint =
                TextPaint().apply {
                    color = Color.BLACK
                    textSize = BODY_TEXT_SIZE_PT
                    isAntiAlias = true
                }
            return StaticLayout.Builder
                .obtain(content, 0, content.length, paint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(LINE_SPACING_ADD_PT, LINE_SPACING_MULT)
                .setIncludePad(false)
                .build()
        }

        private fun paginate(
            contentWidth: Int,
            contentHeight: Int,
        ): List<IntRange> = paginate(buildTextLayout(contentWidth), contentHeight)

        private fun paginate(
            layout: StaticLayout,
            contentHeight: Int,
        ): List<IntRange> {
            val ranges = mutableListOf<IntRange>()
            var pageStartLine = 0
            while (pageStartLine < layout.lineCount) {
                val pageTop = layout.getLineTop(pageStartLine)
                var pageEndLine = pageStartLine
                while (
                    pageEndLine + 1 < layout.lineCount &&
                    layout.getLineBottom(pageEndLine + 1) - pageTop <= contentHeight
                ) {
                    pageEndLine++
                }
                ranges += pageStartLine..pageEndLine
                pageStartLine = pageEndLine + 1
            }
            return ranges.ifEmpty { listOf(0..0) }
        }

        private fun pointsFromMils(mils: Int): Int = ((mils * POINTS_PER_INCH) / MILS_PER_INCH).toInt()
    }

    private companion object {
        const val POINTS_PER_INCH = 72f
        const val MILS_PER_INCH = 1000f
        const val MARGIN_PT = 54
        const val MIN_CONTENT_SIZE_PT = 72
        const val BODY_TEXT_SIZE_PT = 11f
        const val LINE_SPACING_ADD_PT = 2f
        const val LINE_SPACING_MULT = 1.25f
    }
}
