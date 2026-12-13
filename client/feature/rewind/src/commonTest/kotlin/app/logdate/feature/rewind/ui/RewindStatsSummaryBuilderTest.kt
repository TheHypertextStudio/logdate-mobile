package app.logdate.feature.rewind.ui

import app.logdate.feature.rewind.ui.detail.RewindStatsShareRequest
import app.logdate.shared.model.ActivityType
import app.logdate.shared.model.LocationSummary
import app.logdate.shared.model.MediaGroupItem
import app.logdate.shared.model.Rewind
import app.logdate.shared.model.RewindContent
import app.logdate.shared.model.RewindMetadata
import app.logdate.shared.model.RewindSocialPreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class RewindStatsSummaryBuilderTest {
    private val baseRequest =
        RewindStatsShareRequest(
            text = "Summary",
            title = "Fallback title",
            chooserTitle = "Share",
            subtitle = "Apr 1 to Apr 30",
            entriesLabel = "entries",
            photosLabel = "photos",
            peopleLabel = "people",
            themeHeadingLabel = "theme",
            locationHeadingLabel = "where",
        )

    @Test
    fun annualEditionAndHiddenExclusionsAreReflectedInSummary() {
        val visibleTextId = Uuid.parse("00000000-0000-0000-0000-000000000101")
        val hiddenTextId = Uuid.parse("00000000-0000-0000-0000-000000000102")
        val groupId = Uuid.parse("00000000-0000-0000-0000-000000000103")
        val rewind =
            Rewind(
                uid = Uuid.parse("00000000-0000-0000-0000-000000000100"),
                startDate = Instant.parse("2025-01-01T00:00:00Z"),
                endDate = Instant.parse("2025-12-31T23:59:59Z"),
                generationDate = Instant.parse("2026-01-01T00:00:00Z"),
                label = "2025",
                title = "2025 in review",
                content =
                    listOf(
                        RewindContent.TextNote(
                            timestamp = Instant.parse("2025-02-01T12:00:00Z"),
                            sourceId = visibleTextId,
                            content = "Signed the new studio lease",
                        ),
                        RewindContent.TextNote(
                            timestamp = Instant.parse("2025-03-01T12:00:00Z"),
                            sourceId = hiddenTextId,
                            content = "Hidden doctor errand",
                        ),
                        RewindContent.MediaGroup(
                            timestamp = Instant.parse("2025-06-01T12:00:00Z"),
                            sourceId = groupId,
                            items =
                                (1..8).map { index ->
                                    MediaGroupItem(
                                        sourceId = Uuid.parse("00000000-0000-0000-0000-00000000020$index"),
                                        uri = "file:///photo-$index.jpg",
                                        dateLabel = "Jun $index",
                                    )
                                },
                        ),
                    ),
                metadata =
                    RewindMetadata(
                        detectedActivities = listOf(ActivityType.TRAVEL),
                        locationSummary =
                            LocationSummary(
                                distinctLocations = 4,
                                newPlaces = 2,
                                primaryLocation = "Portland",
                            ),
                        milestones = emptyList(),
                        peopleHighlighted = listOf("Sam", "Maya"),
                    ),
                hiddenSourceIds = setOf(hiddenTextId),
                closingNote = "Finally unpacked every box by autumn.",
                socialPreset = RewindSocialPreset.ANNUAL_EDITION,
            )

        val summary = buildRewindStatsSummary(rewind, baseRequest)

        assertTrue(summary.annualEdition)
        assertEquals("2025 in review", summary.title)
        assertEquals("Finally unpacked every box by autumn.", summary.closingNote)
        assertEquals(6, summary.photoUris.size)
        assertEquals(1, summary.counters.first { it.label == "entries" }.count)
        assertEquals(2, summary.counters.first { it.label == "people" }.count)
        assertEquals("Portland", summary.highlights.first { it.heading == "where" }.value)
    }

    @Test
    fun standardPresetDefaultsAnnualEditionToFalse() {
        val rewind =
            Rewind(
                uid = Uuid.parse("00000000-0000-0000-0000-000000000150"),
                startDate = Instant.parse("2025-04-01T00:00:00Z"),
                endDate = Instant.parse("2025-04-07T23:59:59Z"),
                generationDate = Instant.parse("2025-04-08T00:00:00Z"),
                label = "2025#14",
                title = "Week in April",
            )

        val summary = buildRewindStatsSummary(rewind, baseRequest)

        assertFalse(summary.annualEdition)
        assertEquals("Apr 1 to Apr 30", summary.subtitle)
    }
}
