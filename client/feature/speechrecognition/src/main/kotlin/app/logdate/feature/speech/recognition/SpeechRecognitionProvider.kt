package app.logdate.feature.speech.recognition

import android.content.Context
import app.logdate.client.media.audio.SpeechFeatureProvider
import app.logdate.client.media.audio.tagging.AudioTaggingService
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Provider loaded by the base app from the install-time speech feature split.
 */
object SpeechRecognitionProvider : SpeechFeatureProvider {
    override fun createTranscription(
        context: Context,
        scope: CoroutineScope,
        modelLoadDispatcher: CoroutineDispatcher,
    ): TranscriptionService {
        val modelManager = SherpaOnnxModelManager(context, modelLoadDispatcher = modelLoadDispatcher)
        val audioDecoder = AudioDecoder(context)
        val accumulator = TranscriptAccumulator()
        val recognizerProvider = SherpaOnnxRecognizerProvider(modelManager, modelLoadDispatcher)
        val vadProvider = SherpaOnnxVadProvider(modelManager, modelLoadDispatcher)
        val offlineRecognizerProvider = SherpaOnnxOfflineRecognizerProvider(modelManager, modelLoadDispatcher)
        return SherpaOnnxTranscriptionService(
            context = context,
            modelManager = modelManager,
            audioDecoder = audioDecoder,
            recognizerProvider = recognizerProvider,
            vadProvider = vadProvider,
            offlineRecognizerProvider = offlineRecognizerProvider,
            modelLoadDispatcher = modelLoadDispatcher,
            scope = scope,
            accumulator = accumulator,
        )
    }

    /**
     * Creates the on-device ambient sound tagger. Returned as the
     * [AudioTaggingService] interface so the rest of the app doesn't depend on
     * the dynamic feature module directly. The underlying CED model is
     * downloaded on demand, and [AudioTaggingService.isAvailable] reports
     * whether tagging can actually run.
     */
    override fun createAudioTagging(
        context: Context,
        modelLoadDispatcher: CoroutineDispatcher,
    ): AudioTaggingService {
        val modelManager = SherpaOnnxModelManager(context, modelLoadDispatcher = modelLoadDispatcher)
        val decoder = AudioDecoder(context)
        return SherpaOnnxAudioTaggingService(modelManager, decoder, modelLoadDispatcher)
    }
}
