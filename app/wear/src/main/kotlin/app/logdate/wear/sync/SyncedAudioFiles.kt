package app.logdate.wear.sync

import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaFileResolver
import java.io.File

/**
 * Deletes the audio file of a note the phone removed, including audio that versions before
 * [SyncedAudioCache] pulled from the phone into the recordings directory, which otherwise stays in
 * storage for good.
 *
 * Only a file directly inside the watch's recordings directory is touched, because a note's media
 * reference can also be a phone path or a content URI.
 *
 * @return true when a file was deleted.
 */
internal fun deleteLocalAudio(
    mediaRef: String?,
    mediaFiles: MediaFileResolver,
): Boolean {
    val file = mediaRef?.let(mediaFiles::filePath)?.let(::File) ?: return false
    val recordings = File(mediaFiles.directory(MediaCollection.Recordings)).canonicalFile
    if (file.parentFile?.canonicalFile != recordings) return false
    return file.delete()
}

/**
 * Deletes a recording's own audio file to make room, once the phone holds it.
 *
 * Like [deleteLocalAudio], only a file directly inside the watch's recordings directory is touched.
 *
 * @return the bytes freed, 0 when no such file was there, or null when the file could not be deleted.
 */
internal fun releaseRecordingAudio(
    mediaRef: String,
    mediaFiles: MediaFileResolver,
): Long? {
    val file = mediaFiles.filePath(mediaRef)?.let(::File) ?: return 0
    val recordings = File(mediaFiles.directory(MediaCollection.Recordings)).canonicalFile
    if (file.parentFile?.canonicalFile != recordings || !file.isFile) return 0
    val size = file.length()
    return if (file.delete()) size else null
}
