package app.logdate.client.data.stickers

import app.logdate.client.database.entities.StickerEntity
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerPlace
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import io.github.aakira.napier.Napier
import kotlinx.serialization.encodeToString
import kotlin.uuid.Uuid

/** The row that stores this sticker. The source moment is also copied into columns so filters need no JSON. */
internal fun Sticker.toEntity(): StickerEntity =
    StickerEntity(
        id = id,
        kind = kind.name,
        artworkUri = artwork.uri,
        artworkSha256 = artwork.sha256,
        artworkWidth = artwork.width,
        artworkHeight = artwork.height,
        maskUri = maskUri,
        sourceJson = StickerStyle.json.encodeToString(source),
        sourceMediaRef = source.mediaRefOrNull(),
        sourceNoteId = source.noteIdOrNull(),
        sourceCapturedAt = sourceCapturedAt,
        sourcePlaceId = sourcePlace?.id,
        sourcePlaceName = sourcePlace?.name,
        favorite = favorite,
        styleJson = StickerStyle.json.encodeToString(style),
        styleVersion = style.version,
        label = label,
        description = description,
        createdAt = createdAt,
        updatedAt = updatedAt,
        syncVersion = syncVersion,
    )

/**
 * The sticker this row stores, or `null` when this version cannot read it, such as a kind or a source
 * type added by a newer app. The row itself is left untouched. An unreadable style draws as the
 * default style rather than hiding the sticker.
 */
internal fun StickerEntity.toStickerOrNull(): Sticker? {
    val stickerKind = StickerKind.entries.firstOrNull { it.name == kind }
    if (stickerKind == null) {
        Napier.w("Sticker $id has kind $kind, which this version cannot show")
        return null
    }
    val source = readSource() ?: return null
    return Sticker(
        id = id,
        kind = stickerKind,
        artwork = StickerArtwork(uri = artworkUri, sha256 = artworkSha256, width = artworkWidth, height = artworkHeight),
        maskUri = maskUri,
        source = source,
        sourceCapturedAt = sourceCapturedAt,
        sourcePlace = readPlace(),
        favorite = favorite,
        style = readStyle(),
        label = label,
        description = description,
        createdAt = createdAt,
        updatedAt = updatedAt,
        syncVersion = syncVersion,
    )
}

/**
 * This row with its cut-out source file at [mediaRef]. When the stored source already names it, the row
 * is returned as it is, so pointing at the same file cannot drop fields a newer app added to the source.
 */
internal fun StickerEntity.withSourceMedia(mediaRef: String): StickerEntity {
    val source = readSource() ?: return this
    val moved =
        when (source) {
            is StickerSource.Cutout -> source.copy(mediaRef = mediaRef)
        }
    if (moved == source) return this
    return copy(sourceJson = StickerStyle.json.encodeToString<StickerSource>(moved), sourceMediaRef = mediaRef)
}

private fun StickerEntity.readSource(): StickerSource? =
    try {
        StickerStyle.json.decodeFromString<StickerSource>(sourceJson)
    } catch (e: IllegalArgumentException) {
        Napier.w("Sticker $id has a source this version cannot read", e)
        null
    }

private fun StickerEntity.readStyle(): StickerStyle =
    try {
        StickerStyle.json.decodeFromString<StickerStyle>(styleJson)
    } catch (e: IllegalArgumentException) {
        Napier.w("Sticker $id has a style this version cannot read; drawing the default style", e)
        StickerStyle.Default
    }

private fun StickerEntity.readPlace(): StickerPlace? {
    if (sourcePlaceId == null && sourcePlaceName == null) return null
    return StickerPlace(id = sourcePlaceId, name = sourcePlaceName)
}

private fun StickerSource.mediaRefOrNull(): String? =
    when (this) {
        is StickerSource.Cutout -> mediaRef
    }

private fun StickerSource.noteIdOrNull(): Uuid? =
    when (this) {
        is StickerSource.Cutout -> noteId
    }
