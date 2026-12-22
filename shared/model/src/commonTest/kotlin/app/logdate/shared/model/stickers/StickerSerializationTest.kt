package app.logdate.shared.model.stickers

import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * Styles and sources are stored and synced as JSON, so an older app must read what a newer app wrote
 * and draw what it understands.
 */
class StickerSerializationTest {
    private val json = StickerStyle.json

    @Test
    fun `the default style is a white die cut with a shadow and a slight tilt`() {
        val style = StickerStyle.Default

        assertEquals(1, StickerStyle.CURRENT_VERSION)
        assertEquals(StickerStyle.CURRENT_VERSION, style.version)
        assertEquals(StickerShape.DIE_CUT, style.shape)
        assertEquals("#FFFFFF", style.outlineColor)
        assertEquals(0.04f, style.outlineWidth)
        assertNull(style.fillColor)
        assertTrue(style.shadow)
        assertEquals(-4f, style.tilt)
        assertEquals(StickerFinish.NONE, style.finish)
        assertNull(style.label)
    }

    @Test
    fun `a style survives a round trip`() {
        val style =
            StickerStyle(
                shape = StickerShape.SCALLOP,
                outlineColor = "#FFD1DC",
                outlineWidth = 0.06f,
                fillColor = "#FFF8E7",
                shadow = false,
                tilt = 3f,
                finish = StickerFinish.GLOSSY,
                label = StickerLabel(text = "Beach day", fontId = "caveat", color = "#1B1B1F"),
            )

        assertEquals(style, json.decodeFromString<StickerStyle>(json.encodeToString(style)))
    }

    @Test
    fun `encoding writes every field including defaults`() {
        val encoded = json.encodeToString(StickerStyle.Default)

        listOf(
            "\"version\":1",
            "\"shape\":\"die_cut\"",
            "\"outlineColor\":\"#FFFFFF\"",
            "\"fillColor\":null",
            "\"shadow\":true",
            "\"finish\":\"none\"",
            "\"label\":null",
        ).forEach { field ->
            assertTrue(field in encoded, "missing $field in $encoded")
        }
    }

    @Test
    fun `an empty style decodes to the default`() {
        assertEquals(StickerStyle.Default, json.decodeFromString<StickerStyle>("{}"))
    }

    @Test
    fun `missing style fields take their defaults`() {
        assertEquals(
            StickerStyle.Default.copy(shadow = false),
            json.decodeFromString<StickerStyle>("""{"shadow":false}"""),
        )
    }

    @Test
    fun `a style from a newer app keeps what this version understands`() {
        val newer = """{"version":2,"shape":"circle","outlineColor":"#000000","sparkle":{"density":3},"stamp":"heart"}"""

        assertEquals(
            StickerStyle(version = 2, shape = StickerShape.CIRCLE, outlineColor = "#000000"),
            json.decodeFromString<StickerStyle>(newer),
        )
    }

    @Test
    fun `a style with enum values this version does not know takes the defaults`() {
        val newer = """{"shape":"hexagon","finish":"sparkle"}"""

        assertEquals(StickerStyle.Default, json.decodeFromString<StickerStyle>(newer))
    }

    @Test
    fun `an unknown enum value does not disturb the fields beside it`() {
        val newer = """{"shape":"hexagon","outlineColor":"#000000","finish":"glossy"}"""

        assertEquals(
            StickerStyle.Default.copy(outlineColor = "#000000", finish = StickerFinish.GLOSSY),
            json.decodeFromString<StickerStyle>(newer),
        )
    }

    @Test
    fun `a null in a field that cannot be null falls back to its default`() {
        assertEquals(StickerStyle.Default, json.decodeFromString<StickerStyle>("""{"outlineWidth":null}"""))
    }

    @Test
    fun `a cutout source records its type and survives a round trip`() {
        val source: StickerSource =
            StickerSource.Cutout(
                mediaRef = "file:///media/cat.jpg",
                noteId = Uuid.parse("6f1c2a1e-8a59-4c1b-9a8e-1d2f3a4b5c6d"),
                frameMs = 1_500,
                engine = "mlkit-subject-segmentation",
            )

        val encoded = json.encodeToString(source)

        assertTrue("\"type\":\"cutout\"" in encoded, encoded)
        assertEquals(source, json.decodeFromString<StickerSource>(encoded))
    }

    @Test
    fun `a cutout source encodes in the shape the database migration writes`() {
        val source: StickerSource = StickerSource.Cutout(mediaRef = "file:///media/cat.jpg", engine = "mlkit-subject-segmentation")

        assertEquals(
            """{"type":"cutout","mediaRef":"file:///media/cat.jpg","noteId":null,"frameMs":null,"engine":"mlkit-subject-segmentation"}""",
            json.encodeToString(source),
        )
    }

    @Test
    fun `a cutout source ignores fields from a newer app`() {
        val decoded = json.decodeFromString<StickerSource>("""{"type":"cutout","mediaRef":"m.jpg","engine":"manual","crop":[0,0,1,1]}""")

        assertEquals(StickerSource.Cutout(mediaRef = "m.jpg", engine = "manual"), decoded)
    }

    @Test
    fun `kinds use their stable serial names`() {
        assertEquals("\"cutout\"", json.encodeToString(StickerKind.CUTOUT))
        assertEquals(StickerKind.DRAWING, json.decodeFromString<StickerKind>("\"drawing\""))
    }

    @Test
    fun `artwork and place survive a round trip`() {
        val artwork = StickerArtwork(uri = "file:///stickers/cat.webp", sha256 = "9f2c", width = 640, height = 480)
        val place = StickerPlace(id = Uuid.parse("3c9d8e7f-6a5b-4c3d-9e2f-1a0b9c8d7e6f"), name = "Ocean Beach")

        assertEquals(artwork, json.decodeFromString<StickerArtwork>(json.encodeToString(artwork)))
        assertEquals(place, json.decodeFromString<StickerPlace>(json.encodeToString(place)))
        assertEquals(StickerPlace(), json.decodeFromString<StickerPlace>("{}"))
    }
}
