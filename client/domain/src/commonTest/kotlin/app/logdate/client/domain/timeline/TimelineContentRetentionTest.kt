package app.logdate.client.domain.timeline

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.shared.model.Person
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

class TimelineContentRetentionTest {
    private val at = Instant.parse("2026-10-28T12:00:00Z")
    private val note = JournalNote.Text(content = "Retained source", creationTimestamp = at, lastUpdated = at)
    private val loaded =
        TimelineDay(
            at,
            at,
            "Available summary",
            LocalDate(2026, 10, 28),
            people = listOf(Person(name = "Alex")),
            entries = listOf(note),
        )

    @Test
    fun anAuthoritativeDeletionInvalidatesTheRetainedFullDaySummary() {
        val another = note.copy(uid = kotlin.uuid.Uuid.random(), content = "Deleted source")
        val fullDay = loaded.copy(entries = listOf(note, another))
        val pending = loaded.copy(tldr = "", people = emptyList(), isRecentWindow = true)
        val retained = retainAvailableTimelineSummaries(Timeline(listOf(fullDay)), Timeline(listOf(pending)))
        val deleted =
            loaded
                .copy(
                    tldr = "",
                    people = emptyList(),
                    summaryUnavailableReason = TimelineSummaryUnavailableReason.NO_NETWORK,
                )
        val result = retainAvailableTimelineSummaries(retained, Timeline(listOf(deleted))).days.single()
        assertEquals("", result.tldr)
    }

    @Test
    fun syncAcknowledgementsKeepMomentContextWithoutRestoringOldRawMetadata() {
        val moment =
            inferMomentsHeuristically(loaded.entries, emptyList())
                .single()
                .copy(label = "At lunch", inferenceSource = MomentInferenceSource.AI_INFERRED)
        val previous = loaded.copy(moments = listOf(moment))
        val updated = note.copy(lastUpdated = Instant.parse("2026-10-28T12:01:00Z"), syncVersion = 5)
        val incoming =
            loaded.copy(
                tldr = "",
                entries = listOf(updated),
                moments = inferMomentsHeuristically(listOf(updated), emptyList()),
            )
        val result =
            retainAvailableTimelineSummaries(Timeline(listOf(previous)), Timeline(listOf(incoming))).days.single()
        assertEquals("At lunch", result.moments.single().label)
        assertEquals(5L, result.entries.single().syncVersion)
        assertEquals(updated.lastUpdated, result.entries.single().lastUpdated)
    }

    @Test
    fun aPartialWindowCannotEraseTheFullSummarySourceProvenance() {
        val another = note.copy(uid = kotlin.uuid.Uuid.random(), content = "An earlier entry")
        val fullDay = loaded.copy(entries = listOf(note, another))
        val pending = loaded.copy(tldr = "", people = emptyList(), isRecentWindow = true)
        val retained = retainAvailableTimelineSummaries(Timeline(listOf(fullDay)), Timeline(listOf(pending)))
        val offline =
            fullDay
                .copy(
                    tldr = "",
                    people = emptyList(),
                    summaryUnavailableReason = TimelineSummaryUnavailableReason.NO_NETWORK,
                )
        val result = retainAvailableTimelineSummaries(retained, Timeline(listOf(offline))).days.single()
        assertEquals(fullDay.tldr, result.tldr)
        assertEquals(fullDay.people, result.people)
    }

    @Test
    fun pendingRawSnapshotsKeepCompatibleAiMomentContext() {
        val moment =
            inferMomentsHeuristically(loaded.entries, emptyList())
                .single()
                .copy(label = "At lunch", people = listOf("Alex"), inferenceSource = MomentInferenceSource.AI_INFERRED)
        val previous = loaded.copy(moments = listOf(moment))
        val incoming =
            loaded.copy(
                tldr = "",
                people = emptyList(),
                moments = inferMomentsHeuristically(loaded.entries, emptyList()),
            )
        val result =
            retainAvailableTimelineSummaries(Timeline(listOf(previous)), Timeline(listOf(incoming))).days.single()
        assertEquals("At lunch", result.moments.single().label)
        assertEquals(listOf("Alex"), result.moments.single().people)
    }

    @Test
    fun provisionalRecentSnapshotsKeepPlacesAndAiMomentsBeforePlaceAndCaptionJoinsSettle() {
        val coordinates = NoteCoordinates(latitude = 30.2672, longitude = -97.7431)
        val placeName = "Houndstooth Coffee"
        val place = NotePlace(id = Uuid.random(), name = placeName, latitude = 30.2672, longitude = -97.7431)
        val resolvedPlaceVisit =
            TimelinePlaceVisit(
                id = place.id.toString(),
                name = placeName,
                latitude = place.latitude,
                longitude = place.longitude,
            )
        val enrichedPhoto =
            JournalNote.Image(
                uid = Uuid.random(),
                mediaRef = "file:///coffee.jpg",
                caption = "Morning pour-over",
                creationTimestamp = at,
                lastUpdated = at,
                location = NoteLocation(coordinates = coordinates, place = place),
            )
        val aiMoment =
            inferMomentsHeuristically(listOf(enrichedPhoto), listOf(resolvedPlaceVisit))
                .single()
                .copy(label = "Coffee run", inferenceSource = MomentInferenceSource.AI_INFERRED)
        val previous =
            loaded.copy(
                entries = listOf(enrichedPhoto),
                placesVisited = listOf(resolvedPlaceVisit),
                moments = listOf(aiMoment),
            )
        val provisionalPhoto =
            enrichedPhoto.copy(
                caption = "",
                location = NoteLocation(coordinates = coordinates, place = null),
            )
        val rawPlaces = extractPlacesVisited(listOf(provisionalPhoto))
        val incoming =
            loaded.copy(
                tldr = "",
                people = emptyList(),
                entries = listOf(provisionalPhoto),
                placesVisited = rawPlaces,
                moments = inferMomentsHeuristically(listOf(provisionalPhoto), rawPlaces),
                isRecentWindow = true,
            )

        val result =
            retainAvailableTimelineSummaries(Timeline(listOf(previous)), Timeline(listOf(incoming))).days.single()

        assertEquals(listOf(resolvedPlaceVisit), result.placesVisited)
        assertEquals("Coffee run", result.moments.single().label)
        assertEquals(MomentInferenceSource.AI_INFERRED, result.moments.single().inferenceSource)
    }

    @Test
    fun authoritativeClearedCaptionInvalidatesRetainedMoments() {
        val enrichedPhoto =
            JournalNote.Image(
                uid = Uuid.random(),
                mediaRef = "file:///coffee.jpg",
                caption = "Morning pour-over",
                creationTimestamp = at,
                lastUpdated = at,
            )
        val aiMoment =
            inferMomentsHeuristically(listOf(enrichedPhoto), emptyList())
                .single()
                .copy(label = "Coffee run", inferenceSource = MomentInferenceSource.AI_INFERRED)
        val previous = loaded.copy(entries = listOf(enrichedPhoto), moments = listOf(aiMoment))
        val uncaptioned = enrichedPhoto.copy(caption = "")
        val fallbackMoments = inferMomentsHeuristically(listOf(uncaptioned), emptyList())
        val incoming =
            loaded.copy(
                tldr = "",
                people = emptyList(),
                entries = listOf(uncaptioned),
                moments = fallbackMoments,
                isRecentWindow = false,
            )

        val result =
            retainAvailableTimelineSummaries(Timeline(listOf(previous)), Timeline(listOf(incoming))).days.single()

        assertEquals(fallbackMoments, result.moments)
    }

    @Test
    fun aPendingRecentWindowKeepsTheLoadedFullDaySummary() {
        val another = note.copy(uid = kotlin.uuid.Uuid.random(), content = "An earlier entry")
        val fullDay = loaded.copy(entries = listOf(note, another))
        val incoming = loaded.copy(tldr = "", people = emptyList(), isRecentWindow = true)
        val result =
            retainAvailableTimelineSummaries(Timeline(listOf(fullDay)), Timeline(listOf(incoming))).days.single()
        assertEquals(fullDay.tldr, result.tldr)
    }

    @Test
    fun pendingDerivedContentKeepsItsPreviouslyAvailablePeople() {
        val incoming = loaded.copy(tldr = "", people = emptyList())
        val result =
            retainAvailableTimelineSummaries(Timeline(listOf(loaded)), Timeline(listOf(incoming))).days.single()
        assertEquals(loaded.tldr, result.tldr)
        assertEquals(loaded.people, result.people)
    }

    @Test
    fun aChangedTextRevisionCannotInheritThePreviousSummary() {
        val incoming = loaded.copy(tldr = "", people = emptyList(), entries = listOf(note.copy(content = "Newer text")))
        assertEquals(
            incoming,
            retainAvailableTimelineSummaries(Timeline(listOf(loaded)), Timeline(listOf(incoming))).days.single(),
        )
    }

    @Test
    fun aCompletedResultCanDeliberatelyRemoveDerivedPeople() {
        val incoming = loaded.copy(tldr = "Updated summary", people = emptyList())
        assertEquals(
            incoming,
            retainAvailableTimelineSummaries(Timeline(listOf(loaded)), Timeline(listOf(incoming))).days.single(),
        )
    }

    @Test
    fun anotherDateCannotInheritDerivedContent() {
        val incoming = loaded.copy(date = LocalDate(2026, 10, 29), tldr = "", people = emptyList())
        assertEquals(
            incoming,
            retainAvailableTimelineSummaries(Timeline(listOf(loaded)), Timeline(listOf(incoming))).days.single(),
        )
    }
}
