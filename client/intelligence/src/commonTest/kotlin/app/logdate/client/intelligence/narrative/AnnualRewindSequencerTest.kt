package app.logdate.client.intelligence.narrative

import app.logdate.shared.model.ActivityType
import app.logdate.shared.model.LocationSummary
import app.logdate.shared.model.NarrativeOrigin
import app.logdate.shared.model.Rewind
import app.logdate.shared.model.RewindContent
import app.logdate.shared.model.RewindMetadata
import app.logdate.shared.model.TopListEntry
import app.logdate.shared.model.TopListKind
import app.logdate.shared.model.YearChapter
import app.logdate.shared.model.YearNarrative
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

class AnnualRewindSequencerTest {
    private val sequencer = AnnualRewindSequencer()

    private fun rewinds() =
        listOf(
            Rewind(
                uid = Uuid.random(),
                startDate = Clock.System.now(),
                endDate = Clock.System.now(),
                generationDate = Clock.System.now(),
                label = "wk",
                title = "Week",
                content = emptyList(),
                metadata = RewindMetadata.EMPTY,
            ),
        )

    private fun narrative(origin: NarrativeOrigin): YearNarrative =
        YearNarrative(
            chapters =
                listOf(
                    YearChapter(
                        name = "Early year",
                        summary = "Quieter weeks.",
                        monthRange = "January – March",
                        emotionalTone = "varied",
                        keyWeekIndices = listOf(0),
                        themes = listOf("travel"),
                    ),
                ),
            overallNarrative =
                "A year shaped by travel across one week. Plenty more to come. " +
                    "Memorable.",
            yearThemes = listOf("travel", "social"),
            emotionalArc = "Steady throughout.",
            reflectionPrompts = emptyList(),
            origin = origin,
        )

    @Test
    fun `LLM-origin narrative emits prose opening panel`() {
        val panels = sequencer.sequence(narrative(NarrativeOrigin.LLM), rewinds(), 2026)
        val firstNarrative =
            panels.firstOrNull { it is RewindContent.NarrativeContext } as? RewindContent.NarrativeContext
        assertTrue(firstNarrative != null)
        assertTrue(
            firstNarrative.contextText.startsWith("A year shaped by travel"),
            "expected LLM-origin Rewind to lead with the overallNarrative prose",
        )
    }

    @Test
    fun `local-origin narrative skips prose opening`() {
        val panels = sequencer.sequence(narrative(NarrativeOrigin.LOCAL_HEURISTIC), rewinds(), 2026)
        val firstNarrative =
            panels.firstOrNull { it is RewindContent.NarrativeContext } as? RewindContent.NarrativeContext
        assertTrue(firstNarrative != null)
        assertEquals(
            "travel, social",
            firstNarrative.contextText,
            "expected local-origin Rewind to lead with comma-joined themes",
        )
    }

    @Test
    fun `local-origin narrative skips closing repetition`() {
        val panels = sequencer.sequence(narrative(NarrativeOrigin.LOCAL_HEURISTIC), rewinds(), 2026)
        // The last sentence of the prose ("Memorable.") would only appear if the
        // closing bookend ran. It shouldn't for local-origin.
        assertTrue(
            panels.none {
                it is RewindContent.NarrativeContext &&
                    it.contextText.trim() == "Memorable."
            },
            "expected local-origin Rewind to omit the closing-sentence bookend",
        )
    }

    @Test
    fun `LLM-origin narrative includes closing repetition when multi-sentence`() {
        val panels = sequencer.sequence(narrative(NarrativeOrigin.LLM), rewinds(), 2026)
        assertTrue(
            panels.any {
                it is RewindContent.NarrativeContext &&
                    it.contextText.trim() == "Memorable."
            },
            "expected LLM-origin Rewind to include the closing-sentence bookend",
        )
    }

    @Test
    fun `multi-month history composes period breakdown photo pair and people list`() {
        val marStart = Instant.parse("2026-03-14T16:00:00Z")
        val julStart = Instant.parse("2026-07-18T12:15:00Z")
        val weekly =
            listOf(
                Rewind(
                    uid = Uuid.random(),
                    startDate = marStart,
                    endDate = marStart,
                    generationDate = marStart,
                    label = "2026#11",
                    title = "Moving day up Hawthorne",
                    content =
                        listOf(
                            RewindContent.TextNote(marStart, Uuid.random(), "Carried the sofa up two flights in rain."),
                            RewindContent.Image(marStart, Uuid.random(), "file:///boxes.jpg"),
                        ),
                    metadata =
                        RewindMetadata(
                            detectedActivities = listOf(ActivityType.MIXED),
                            locationSummary = LocationSummary(2, 1, "Portland"),
                            milestones = emptyList(),
                            peopleHighlighted = listOf("Darius", "Maya"),
                        ),
                ),
                Rewind(
                    uid = Uuid.random(),
                    startDate = julStart,
                    endDate = julStart,
                    generationDate = julStart,
                    label = "2026#29",
                    title = "Deschutes trout morning",
                    content =
                        listOf(
                            RewindContent.TextNote(julStart, Uuid.random(), "Waded at 5:15 AM outside Maupin."),
                            RewindContent.Image(julStart, Uuid.random(), "file:///river.jpg"),
                        ),
                    metadata =
                        RewindMetadata(
                            detectedActivities = listOf(ActivityType.TRAVEL),
                            locationSummary = LocationSummary(1, 1, "Maupin"),
                            milestones = emptyList(),
                            peopleHighlighted = listOf("Darius"),
                        ),
                ),
            )

        val panels = sequencer.sequence(narrative(NarrativeOrigin.LLM), weekly, 2026, TimeZone.UTC)

        val breakdown = assertIs<RewindContent.PeriodBreakdown>(panels.first { it is RewindContent.PeriodBreakdown })
        assertEquals(listOf("March", "July"), breakdown.buckets.map { it.label })
        val diptych = assertIs<RewindContent.MediaGroup>(panels.first { it is RewindContent.MediaGroup })
        assertEquals(2, diptych.items.size)
        val people = assertIs<RewindContent.TopList>(panels.first { it is RewindContent.TopList })
        assertEquals(TopListKind.PEOPLE, people.kind)
        val topPerson = assertIs<TopListEntry.Person>(people.items.first())
        assertEquals("Darius", topPerson.label)
        assertEquals(2, topPerson.count)
    }
}
