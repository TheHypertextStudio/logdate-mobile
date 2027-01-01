package app.logdate.feature.rewind.ui

import app.logdate.shared.model.ActivityType
import app.logdate.shared.model.RewindContent
import app.logdate.shared.model.WeekStatsSnapshot
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class RewindPageContentTest {
    @Test
    fun `a total with no label is not a page`() {
        assertFalse(
            RewindContent
                .PersonalityCard(
                    timestamp = Instant.DISTANT_PAST,
                    sourceId = Uuid.random(),
                    stats = WeekStatsSnapshot(photoCount = 6, textNoteCount = 4, distinctLocations = 2, distinctPeople = 0),
                    dominantActivity = ActivityType.TRAVEL,
                ).fillsAPage(),
        )
    }

    @Test
    fun `connecting words saved by earlier versions are not a page`() {
        for (words in listOf("And then", "Meanwhile", " ")) assertFalse(transition(words).fillsAPage(), words)
        assertTrue(transition("But then things shifted").fillsAPage())
    }

    private fun transition(words: String) =
        RewindContent.Transition(timestamp = Instant.DISTANT_PAST, sourceId = Uuid.random(), transitionText = words)
}
