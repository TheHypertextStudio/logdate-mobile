package app.logdate.client.media.video

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whether the video at [uri] has a soundtrack. A file that can't be read counts as one, so the reader reports the failure. */
internal suspend fun videoHasSound(
    context: Context,
    uri: String,
): Boolean =
    withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uri))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
        } catch (e: Exception) {
            Napier.w("Could not read a video's tracks", e)
            true
        } finally {
            retriever.release()
        }
    }
