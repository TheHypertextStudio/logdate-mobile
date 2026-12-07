package app.logdate.client.media.audio

import android.os.Process
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

/**
 * Koin-managed background [CoroutineDispatcher] dedicated to on-device speech and audio-tagging
 * model extraction and native ONNX graph initialization.
 *
 * Isolating model loads onto a single [Process.THREAD_PRIORITY_BACKGROUND] thread keeps heavy
 * decompression and native graph setup out of the shared `Dispatchers.IO` pool so UI work,
 * draft saves, and `MediaRecorder` startup are never starved.
 */
class SpeechModelLoadDispatcher(
    val dispatcher: CoroutineDispatcher,
) {
    companion object {
        fun background(): SpeechModelLoadDispatcher =
            SpeechModelLoadDispatcher(
                Executors
                    .newSingleThreadExecutor { runnable ->
                        Thread({
                            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                            runnable.run()
                        }, "logdate-speech-model-loader").apply {
                            isDaemon = true
                        }
                    }.asCoroutineDispatcher(),
            )
    }
}
