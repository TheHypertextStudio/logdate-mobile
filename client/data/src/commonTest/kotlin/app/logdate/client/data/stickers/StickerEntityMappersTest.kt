package app.logdate.client.data.stickers

import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerPlace
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

class StickerEntityMappersTest {
    private val created = Instant.parse("2026-10-09T12:00:00Z")

    private val sticker =
        Sticker(
            id = Uuid.parse("0b7e4c9a-2f3d-4e5a-8b6c-7d8e9f0a1b2c"),
            kind = StickerKind.CUTOUT,
            artwork = StickerArtwork(uri = "file:///stickers/cat.webp", sha256 = "9f2c", width = 640, height = 480),
            maskUri = "file:///stickers/cat-mask.webp",
            source = StickerSource.Cutout(mediaRef = "file:///media/cat.jpg", noteId = NOTE_ID, engine = "mlkit-subject-segmentation"),
            sourceCapturedAt = Instant.parse("2026-10-01T08:30:00Z"),
            sourcePlace = StickerPlace(id = PLACE_ID, name = "Ocean Beach"),
            favorite = true,
            style = StickerStyle(shape = StickerShape.CIRCLE, tilt = 2f),
            label = "Cat",
            description = "Asleep in the sun",
            createdAt = created,
            updatedAt = created + 5.minutes,
            syncVersion = 3,
        )

    @Test
    fun `a sticker survives a round trip through its row`() {
        assertEquals(sticker, sticker.toEntity().toStickerOrNull())
    }

    @Test
    fun `a row copies the source moment into its own columns`() {
        val row = sticker.toEntity()

        assertEquals("CUTOUT", row.kind)
        assertEquals("file:///media/cat.jpg", row.sourceMediaRef)
        assertEquals(NOTE_ID, row.sourceNoteId)
        assertEquals(sticker.sourceCapturedAt, row.sourceCapturedAt)
        assertEquals(PLACE_ID, row.sourcePlaceId)
        assertEquals("Ocean Beach", row.sourcePlaceName)
        assertEquals(StickerStyle.CURRENT_VERSION, row.styleVersion)
    }

    @Test
    fun `a sticker without a place leaves the place columns empty`() {
        val row = sticker.copy(sourcePlace = null).toEntity()

        assertNull(row.sourcePlaceId)
        assertNull(row.sourcePlaceName)
        assertNull(row.toStickerOrNull()?.sourcePlace)
    }

    @Test
    fun `a row written by the database migration reads as a cutout with the default style`() {
        val row =
            sticker.toEntity().copy(
                sourceJson =
                    """{"type":"cutout","mediaRef":"file:///media/cat.jpg","noteId":"$NOTE_ID","frameMs":null,""" +
                        """"engine":"mlkit-subject-segmentation"}""",
                styleJson = MIGRATED_STYLE_JSON,
            )

        val read = row.toStickerOrNull()

        assertEquals(
            StickerSource.Cutout(mediaRef = "file:///media/cat.jpg", noteId = NOTE_ID, engine = "mlkit-subject-segmentation"),
            read?.source,
        )
        assertEquals(StickerStyle.Default, read?.style)
    }

    @Test
    fun `a row of a kind this version does not know is not shown`() {
        assertNull(sticker.toEntity().copy(kind = "HOLOGRAM").toStickerOrNull())
    }

    @Test
    fun `a row with a source this version cannot read is not shown`() {
        assertNull(sticker.toEntity().copy(sourceJson = """{"type":"scan","pageId":"p1"}""").toStickerOrNull())
    }

    @Test
    fun `an unreadable style draws as the default style`() {
        assertEquals(
            StickerStyle.Default,
            sticker
                .toEntity()
                .copy(styleJson = "not json")
                .toStickerOrNull()
                ?.style,
        )
    }

    private companion object {
        val NOTE_ID = Uuid.parse("6f1c2a1e-8a59-4c1b-9a8e-1d2f3a4b5c6d")
        val PLACE_ID = Uuid.parse("3c9d8e7f-6a5b-4c3d-9e2f-1a0b9c8d7e6f")

        /** The style JSON MIGRATION_67_68 writes for every existing sticker. */
        const val MIGRATED_STYLE_JSON =
            """{"version":1,"shape":"die_cut","outlineColor":"#FFFFFF","outlineWidth":0.04,"fillColor":null,""" +
                """"shadow":true,"tilt":-4.0,"finish":"none","label":null}"""
    }
}
