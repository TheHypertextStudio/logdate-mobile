package app.logdate.feature.library.fakes

import app.logdate.client.media.MediaSizeReader
import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.coroutines.delay

/** Reads [sizes] by media reference, taking [delayMillis] for each file, and remembers what it [opened]. */
class FakeMediaSizeReader(
    private val sizes: Map<String, MediaPixelSize>,
    private val delayMillis: Long = 0,
) : MediaSizeReader {
    val opened = mutableListOf<String>()

    override suspend fun readSize(
        reference: String,
        isVideo: Boolean,
    ): MediaPixelSize? {
        opened += reference
        delay(delayMillis)
        return sizes[reference]
    }
}
