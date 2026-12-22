package app.logdate.shared.model.stickers

import app.logdate.util.UuidSerializer
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A sticker's unstyled image: alpha-trimmed, sRGB, at most 1024 px on the long edge. Android stores
 * lossless WebP and iOS stores PNG; readers accept both.
 *
 * [sha256] identifies the bytes, so caches and synced copies can tell two artworks apart. Stickers
 * saved before artwork was measured have an empty [sha256] and a 0 by 0 size.
 */
@Serializable
data class StickerArtwork(
    val uri: String,
    val sha256: String,
    val width: Int,
    val height: Int,
)

/** Where the moment a sticker came from happened. Either part may be unknown. */
@Serializable
data class StickerPlace(
    @Serializable(with = UuidSerializer::class)
    val id: Uuid? = null,
    val name: String? = null,
)

/**
 * A sticker in the person's sticker book.
 *
 * [sourceCapturedAt] and [sourcePlace] are copied from the source moment when the sticker is made, so
 * the sticker book can be filtered by when and where without reading notes. [maskUri] is the 8-bit
 * cut-out mask, kept so edges can be refined again. [label] is the sticker's name. [syncVersion] is
 * the server version the sticker was last reconciled with.
 */
data class Sticker(
    val id: Uuid,
    val kind: StickerKind,
    val artwork: StickerArtwork,
    val maskUri: String?,
    val source: StickerSource,
    val sourceCapturedAt: Instant?,
    val sourcePlace: StickerPlace?,
    val favorite: Boolean,
    val style: StickerStyle,
    val label: String?,
    val description: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val syncVersion: Long,
)
