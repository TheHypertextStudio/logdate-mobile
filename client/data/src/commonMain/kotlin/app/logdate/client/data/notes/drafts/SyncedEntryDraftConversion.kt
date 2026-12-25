package app.logdate.client.data.notes.drafts

import app.logdate.client.media.storage.UnavailableMediaReferences
import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.shared.model.EditorDraft
import app.logdate.shared.model.SerializableAudioBlock
import app.logdate.shared.model.SerializableCameraBlock
import app.logdate.shared.model.SerializableEntryBlock
import app.logdate.shared.model.SerializableHandwritingBlock
import app.logdate.shared.model.SerializableImageBlock
import app.logdate.shared.model.SerializableTextBlock
import app.logdate.shared.model.SerializableVideoBlock
import kotlin.time.Instant

/**
 * The copy of this draft that an account can hold, or null when it must stay on this device.
 *
 * An edit of a saved entry stays here because another device would publish it as a second entry.
 * Handwriting this version can't read stays here because a copy would replace it with an empty page.
 * A recording still in progress isn't part of the copy, so a draft holding nothing else has none.
 */
internal fun EntryDraft.toSyncedDraft(): EditorDraft? {
    if (editBase != null || notes.isEmpty()) return null
    if (notes.any { it is JournalNote.Handwriting && it.unreadableContent != null }) return null
    return EditorDraft(
        id = id,
        blocks = notes.map(JournalNote::toSyncedBlock),
        selectedJournalIds = selectedJournalIds,
        createdAt = createdAt,
        lastModifiedAt = updatedAt,
    )
}

/**
 * This draft with the writing in [synced], keeping what the account's copy has no room for: the visit
 * or marked moment it belongs to, recordings in progress, and each note's place, time zone and device.
 *
 * Null when [synced] has a photo, video or recording whose file isn't on this device yet. Showing the
 * draft without it would let the next save remove it from the account.
 */
internal fun EntryDraft.withSyncedContent(synced: EditorDraft): EntryDraft? {
    require(synced.id == id) { "A synced draft can only update the same draft" }
    check(editBase == null) { "An edit of a saved entry never takes synced content" }
    val known = notes.associateBy(JournalNote::uid)
    val merged = synced.blocks.map { block -> block.toNote(known[block.id], synced.lastModifiedAt) ?: return null }
    return copy(
        notes = merged,
        selectedJournalIds = synced.selectedJournalIds,
        updatedAt = synced.lastModifiedAt,
    )
}

/** A draft written on another device, or null while one of its files isn't on this device yet. */
internal fun EditorDraft.toEntryDraft(): EntryDraft? =
    EntryDraft(id = id, notes = emptyList(), createdAt = createdAt, updatedAt = lastModifiedAt).withSyncedContent(this)

/** Whether both copies hold the same writing, whatever time each was saved. */
internal fun EditorDraft.hasSameContentAs(other: EditorDraft): Boolean =
    id == other.id && blocks == other.blocks && selectedJournalIds == other.selectedJournalIds

/**
 * This copy, with each photo, video or recording it can't open taken from [other] when that one can.
 *
 * Only for two copies nobody saved since they matched: otherwise the file in [other] may be one the
 * person has since replaced.
 */
internal fun EditorDraft.withMissingMediaFrom(other: EditorDraft): EditorDraft {
    val openable = other.blocks.associate { it.id to it.mediaUri()?.takeIf(::isOnThisDevice) }
    return copy(
        blocks =
            blocks.map { block ->
                val replacement = openable[block.id]
                if (replacement == null || block.mediaUri()?.let(::isOnThisDevice) == true) block else block.withMediaUri(replacement)
            },
    )
}

private fun isOnThisDevice(reference: String): Boolean =
    !UnavailableMediaReferences.isUnavailable(reference) &&
        !reference.startsWith("http://") &&
        !reference.startsWith("https://")

private fun SerializableEntryBlock.mediaUri(): String? =
    when (this) {
        is SerializableImageBlock -> uri
        is SerializableVideoBlock -> uri
        is SerializableAudioBlock -> uri
        is SerializableCameraBlock -> uri
        is SerializableTextBlock, is SerializableHandwritingBlock -> null
    }

private fun SerializableEntryBlock.withMediaUri(uri: String): SerializableEntryBlock =
    when (this) {
        is SerializableImageBlock -> copy(uri = uri)
        is SerializableVideoBlock -> copy(uri = uri)
        is SerializableAudioBlock -> copy(uri = uri)
        is SerializableCameraBlock -> copy(uri = uri)
        is SerializableTextBlock, is SerializableHandwritingBlock -> this
    }

private fun JournalNote.toSyncedBlock(): SerializableEntryBlock {
    val latitude = location?.effectiveLatitude
    val longitude = location?.effectiveLongitude
    val altitude = location?.coordinates?.altitude
    return when (this) {
        is JournalNote.Text -> {
            SerializableTextBlock(uid, creationTimestamp, latitude, longitude, altitude, content)
        }

        is JournalNote.Handwriting -> {
            SerializableHandwritingBlock(uid, creationTimestamp, latitude, longitude, altitude, document)
        }

        is JournalNote.Image -> {
            SerializableImageBlock(uid, creationTimestamp, latitude, longitude, altitude, mediaRef, caption, presentation, altText)
        }

        is JournalNote.Video -> {
            SerializableVideoBlock(
                id = uid,
                timestamp = creationTimestamp,
                locationLat = latitude,
                locationLng = longitude,
                altitude = altitude,
                uri = mediaRef,
                caption = caption,
                presentation = presentation,
                altText = altText,
            )
        }

        is JournalNote.Audio -> {
            SerializableAudioBlock(
                id = uid,
                timestamp = creationTimestamp,
                locationLat = latitude,
                locationLng = longitude,
                altitude = altitude,
                uri = mediaRef,
                duration = durationMs,
                transcription = transcription.takeIf(String::isNotEmpty),
            )
        }
    }
}

private fun SerializableEntryBlock.toNote(
    existing: JournalNote?,
    editedAt: Instant,
): JournalNote? {
    // The camera block says nothing about photo or video, so the note already here decides.
    if (this is SerializableCameraBlock && existing != null && (uri == null || uri == existing.mediaReference())) return existing
    if (existing != null && existing.isReadable() && existing.toSyncedBlock() == this) return existing
    return when (this) {
        is SerializableTextBlock -> {
            (existing as? JournalNote.Text)?.copy(content = content, lastUpdated = editedAt)
                ?: JournalNote.Text(id, timestamp, editedAt, content, location = noteLocation())
        }

        is SerializableHandwritingBlock -> {
            (existing as? JournalNote.Handwriting)?.copy(document = document, unreadableContent = null, lastUpdated = editedAt)
                ?: JournalNote.Handwriting(id, timestamp, editedAt, document, location = noteLocation())
        }

        is SerializableImageBlock -> {
            toImage(existing as? JournalNote.Image, editedAt)
        }

        is SerializableVideoBlock -> {
            toVideo(existing as? JournalNote.Video, editedAt)
        }

        is SerializableAudioBlock -> {
            toAudio(existing as? JournalNote.Audio, editedAt)
        }

        is SerializableCameraBlock -> {
            uri?.let { reference ->
                if (reference.substringBefore('?').substringAfterLast('.').lowercase() in VIDEO_EXTENSIONS) {
                    JournalNote.Video(id, timestamp, editedAt, reference, location = noteLocation())
                } else {
                    JournalNote.Image(id, timestamp, editedAt, reference, location = noteLocation())
                }
            }
        }
    }
}

private fun SerializableImageBlock.toImage(
    existing: JournalNote.Image?,
    editedAt: Instant,
): JournalNote.Image? {
    val reference = uri ?: existing?.mediaRef ?: return null
    val base = existing ?: JournalNote.Image(id, timestamp, editedAt, reference, location = noteLocation())
    return base.copy(mediaRef = reference, caption = caption, presentation = presentation, altText = altText, lastUpdated = editedAt)
}

private fun SerializableVideoBlock.toVideo(
    existing: JournalNote.Video?,
    editedAt: Instant,
): JournalNote.Video? {
    val reference = uri ?: existing?.mediaRef ?: return null
    val base = existing ?: JournalNote.Video(id, timestamp, editedAt, reference, location = noteLocation())
    return base.copy(mediaRef = reference, caption = caption, presentation = presentation, altText = altText, lastUpdated = editedAt)
}

private fun SerializableAudioBlock.toAudio(
    existing: JournalNote.Audio?,
    editedAt: Instant,
): JournalNote.Audio? {
    val reference = uri ?: existing?.mediaRef ?: return null
    val base =
        existing ?: JournalNote.Audio(
            mediaRef = reference,
            uid = id,
            creationTimestamp = timestamp,
            lastUpdated = editedAt,
            location = noteLocation(),
        )
    return base.copy(mediaRef = reference, durationMs = duration, transcription = transcription.orEmpty(), lastUpdated = editedAt)
}

private fun SerializableEntryBlock.noteLocation(): NoteLocation? {
    val latitude = locationLat ?: return null
    val longitude = locationLng ?: return null
    return NoteLocation(NoteCoordinates(latitude = latitude, longitude = longitude, altitude = altitude))
}

private fun JournalNote.isReadable(): Boolean = this !is JournalNote.Handwriting || unreadableContent == null

private fun JournalNote.mediaReference(): String? =
    when (this) {
        is JournalNote.Image -> mediaRef
        is JournalNote.Video -> mediaRef
        is JournalNote.Audio, is JournalNote.Text, is JournalNote.Handwriting -> null
    }

private val VIDEO_EXTENSIONS = setOf("mp4", "mov", "m4v", "webm", "3gp", "mkv")
