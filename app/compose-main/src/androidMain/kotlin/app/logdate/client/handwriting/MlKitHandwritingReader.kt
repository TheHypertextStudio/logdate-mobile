package app.logdate.client.handwriting

import android.util.LruCache
import app.logdate.shared.model.HandwritingDocument
import app.logdate.ui.handwriting.HandwritingReader
import app.logdate.ui.handwriting.PlacedStroke
import app.logdate.ui.handwriting.writtenLines
import com.google.mlkit.common.MlKitException
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Reads handwriting with Google's on-device recognizer.
 *
 * The first read in a language downloads that language, about 20 MB, and only over Wi-Fi. The ink
 * stays on the device. Words are kept in memory only, never saved, because the ink is the original.
 */
internal object MlKitHandwritingReader : HandwritingReader {
    private val read = LruCache<HandwritingDocument, String>(REMEMBERED_PAGES)

    override suspend fun read(document: HandwritingDocument): String? {
        read.get(document)?.let { return it }
        return try {
            withContext(Dispatchers.Default) { recognize(document) }?.also { read.put(document, it) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Napier.w("Handwriting couldn't be read aloud", error)
            null
        }
    }

    private suspend fun recognize(document: HandwritingDocument): String? {
        val lines = document.writtenLines()
        if (lines.isEmpty()) return null
        val model = DigitalInkRecognitionModel.builder(language() ?: return null).build()
        val models = RemoteModelManager.getInstance()
        if (!models.isModelDownloaded(model).await()) {
            models.download(model, DownloadConditions.Builder().requireWifi().build()).await()
        }
        return DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build()).use { recognizer ->
            var before = ""
            lines
                .mapNotNull { line ->
                    recognizer.readLine(line, document.width, before)?.also { before = it.takeLast(PRECEDING_CHARACTERS) }
                }.joinToString("\n")
                .ifBlank { null }
        }
    }

    private suspend fun DigitalInkRecognizer.readLine(
        line: List<PlacedStroke>,
        pageWidth: Float,
        before: String,
    ): String? {
        val ink = Ink.builder()
        line.forEach { stroke ->
            val points = Ink.Stroke.builder()
            stroke.points.forEach { (x, y) -> points.addPoint(Ink.Point.create(x, y)) }
            ink.addStroke(points.build())
        }
        val height = (line.maxOf { it.bottom } - line.minOf { it.top }).coerceAtLeast(1f)
        val context =
            RecognitionContext
                .builder()
                .setPreContext(before)
                .setWritingArea(WritingArea(pageWidth, height))
                .build()
        return recognize(ink.build(), context)
            .await()
            .candidates
            .firstOrNull()
            ?.text
    }

    /** The phone's language, or its closest supported relative, or English. */
    private fun language(): DigitalInkRecognitionModelIdentifier? {
        val phone = Locale.getDefault()
        return listOf(phone.toLanguageTag(), phone.language, "en-US").firstNotNullOfOrNull { tag ->
            try {
                DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag)
            } catch (_: MlKitException) {
                null
            }
        }
    }

    private const val REMEMBERED_PAGES = 32
    private const val PRECEDING_CHARACTERS = 20
}
