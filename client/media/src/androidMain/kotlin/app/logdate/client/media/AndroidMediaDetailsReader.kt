package app.logdate.client.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.toInstant
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Reads the type and date of a file another app handed over.
 *
 * The date is the one the gallery keeps, then the one the camera wrote in the file. When a file was
 * saved or sent is never used, because that is not when it was taken.
 */
internal class AndroidMediaDetailsReader(
    private val context: Context,
    private val now: () -> Instant = Clock.System::now,
) : MediaDetailsReader {
    override suspend fun read(uri: String): MediaDetails? =
        withContext(Dispatchers.IO) {
            val source = Uri.parse(uri)
            val kind = kindOf(source) ?: return@withContext null
            val written = if (kind == MediaKind.Photo) WrittenDetails(photoDate(source)) else playableDetails(source)
            MediaDetails(kind, listOf(galleryDate(source), written.date).firstOrNull(::isBelievable), written.duration)
        }

    private fun kindOf(uri: Uri): MediaKind? {
        val type =
            context.contentResolver.getType(uri)
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                    uri.lastPathSegment
                        .orEmpty()
                        .substringAfterLast('.', "")
                        .lowercase(),
                )
        return when (type?.substringBefore('/')) {
            "image" -> MediaKind.Photo
            "video" -> MediaKind.Video
            "audio" -> MediaKind.Recording
            else -> null
        }
    }

    private fun galleryDate(uri: Uri): Instant? =
        orNull("Couldn't ask another app when a file was taken") {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use { row ->
                val column = row.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                if (column >= 0 && row.moveToFirst() && !row.isNull(column)) Instant.fromEpochMilliseconds(row.getLong(column)) else null
            }
        }

    private fun photoDate(uri: Uri): Instant? =
        orNull("Couldn't read when a photo was taken") {
            context.contentResolver.openInputStream(uri)?.use { file ->
                val exif = ExifInterface(file)
                val written = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: return@use null
                cameraDate(written, exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
            }
        }

    private fun playableDetails(uri: Uri): WrittenDetails =
        orNull("Couldn't read when a video or recording was made") {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                WrittenDetails(
                    date = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.let(::containerDate),
                    duration =
                        retriever
                            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull()
                            ?.milliseconds ?: Duration.ZERO,
                )
            } finally {
                retriever.release()
            }
        } ?: WrittenDetails(null)

    /** A camera with no clock set writes a date decades ago, and a wrong clock writes one to come. */
    private fun isBelievable(date: Instant?): Boolean = date != null && date > EARLIEST && date <= now()

    private inline fun <T> orNull(
        problem: String,
        read: () -> T?,
    ): T? =
        try {
            read()
        } catch (e: Exception) {
            Napier.w(problem, e)
            null
        }

    private data class WrittenDetails(
        val date: Instant?,
        val duration: Duration = Duration.ZERO,
    )

    private companion object {
        /** Unset clocks count from 1904 or 1970. */
        val EARLIEST = Instant.parse("1970-01-02T00:00:00Z")
    }
}

/** A camera's `2026:07:04 18:30:00`, in the time zone it wrote beside it or else the phone's. */
internal fun cameraDate(
    written: String,
    offset: String?,
): Instant? {
    val parts = written.trim().split(' ')
    if (parts.size != 2) return null
    val local = runCatching { LocalDateTime.parse("${parts[0].replace(':', '-')}T${parts[1]}") }.getOrNull() ?: return null
    val zone = offset?.let { runCatching { UtcOffset.parse(it.trim()) }.getOrNull() }
    return if (zone != null) local.toInstant(zone) else local.toInstant(TimeZone.currentSystemDefault())
}

/** A video or recording's `20260704T183000.000Z`, which is always in UTC. */
internal fun containerDate(written: String): Instant? {
    val match = CONTAINER_DATE.matchEntire(written.trim()) ?: return null
    val (year, month, day, hour, minute, second) = match.destructured
    return runCatching { Instant.parse("$year-$month-${day}T$hour:$minute:${second}Z") }.getOrNull()
}

private val CONTAINER_DATE = Regex("(\\d{4})(\\d{2})(\\d{2})T(\\d{2})(\\d{2})(\\d{2})(?:\\.\\d+)?Z")
