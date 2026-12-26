package app.logdate.screenshots.common

import app.logdate.client.media.audio.SoundSample
import app.logdate.shared.model.Journal
import kotlin.math.sin
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Shared fake data for screenshot tests.
 */
object ScreenshotTestData {
    /** Standard phone device spec for screenshots. */
    const val PHONE = "spec:width=411dp,height=891dp"

    /** Narrowest currently-supported phone width (iPhone SE logical width) for crowding checks. */
    const val COMPACT_PHONE = "spec:width=320dp,height=568dp"

    /** Tablet device spec for adaptive layout screenshots. */
    const val TABLET = "spec:width=1280dp,height=800dp"

    /** Portrait tablet device spec for adaptive layout screenshots. */
    const val TABLET_PORTRAIT = "spec:width=800dp,height=1280dp"

    /** Landscape phone device spec for adaptive layout screenshots. */
    const val PHONE_LANDSCAPE = "spec:width=891dp,height=411dp"

    /** Medium-width split-window spec used for adaptive regression coverage. */
    const val SPLIT_MEDIUM = "spec:width=700dp,height=900dp"

    /** Desktop-style freeform window spec used for large-screen audits. */
    const val DESKTOP_WINDOW = "spec:width=1440dp,height=900dp"

    /** A floating window about the size Android gives an app bubble. */
    const val BUBBLE = "spec:width=360dp,height=480dp"

    private val baseTimestamp = Instant.fromEpochMilliseconds(1_740_000_000_000L) // ~Feb 2025

    val sampleJournal =
        Journal(
            id = Uuid.parse("00000000-0000-0000-0000-000000000001"),
            title = "Daily Reflections",
            description = "A space for everyday thoughts",
            isFavorited = true,
            created = baseTimestamp,
            lastUpdated = baseTimestamp,
        )

    val sharedJournal =
        sampleJournal.copy(
            title = "Life with Milo",
            description = "Camping together",
            coverImageUri = "android.resource://studio.hypertext.logdate.debug/drawable/sample_note_photo",
        )

    val sampleJournal2 =
        Journal(
            id = Uuid.parse("00000000-0000-0000-0000-000000000002"),
            title = "Travel Log",
            description = "Adventures and explorations",
            isFavorited = false,
            created = baseTimestamp,
            lastUpdated = baseTimestamp,
        )

    val sampleJournal3 =
        Journal(
            id = Uuid.parse("00000000-0000-0000-0000-000000000003"),
            title = "Recipe Notes",
            description = "",
            isFavorited = false,
            created = baseTimestamp,
            lastUpdated = baseTimestamp,
        )

    val sampleJournals = listOf(sampleJournal, sampleJournal2, sampleJournal3)

    /** A made-up audio note of about 40 moments. */
    val mockAmplitudes =
        listOf(
            0.3f,
            0.5f,
            0.4f,
            0.7f,
            0.6f,
            0.8f,
            0.9f,
            0.7f,
            0.5f,
            0.6f,
            0.4f,
            0.3f,
            0.5f,
            0.8f,
            0.7f,
            0.6f,
            0.9f,
            0.8f,
            0.7f,
            0.5f,
            0.4f,
            0.6f,
            0.7f,
            0.5f,
            0.4f,
            0.6f,
            0.8f,
            0.9f,
            0.7f,
            0.6f,
            0.5f,
            0.4f,
            0.3f,
            0.5f,
            0.6f,
            0.7f,
            0.8f,
            0.6f,
            0.4f,
            0.3f,
        ).risingAndFalling()

    /** Audio levels for recording display. */
    val mockAudioLevels =
        listOf(
            0.2f,
            0.5f,
            0.3f,
            0.8f,
            0.6f,
            0.9f,
            0.4f,
            0.7f,
            0.5f,
            0.3f,
            0.6f,
            0.8f,
            0.4f,
            0.7f,
            0.9f,
            0.5f,
            0.3f,
            0.6f,
            0.8f,
            0.4f,
        ).risingAndFalling()

    val baseInstant: Instant = baseTimestamp
}

/** Gives made-up loudness the slow rise and fall of a spoken sentence. */
private fun List<Float>.risingAndFalling(): List<SoundSample> = mapIndexed { index, level -> SoundSample(level, lift = sin(index * .45f)) }
