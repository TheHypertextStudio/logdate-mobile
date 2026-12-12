package app.logdate.client.domain.timeline

import app.logdate.client.domain.entities.ExtractPeopleUseCase
import app.logdate.client.health.DayBoundsResolution
import app.logdate.client.health.HealthDataAvailability
import app.logdate.client.health.LocalFirstHealthRepository
import app.logdate.client.health.model.DayBounds
import app.logdate.client.health.model.SleepSession
import app.logdate.client.health.model.TimeOfDay
import app.logdate.client.intelligence.AIError
import app.logdate.client.intelligence.AIResult
import app.logdate.client.intelligence.EntrySummarizer
import app.logdate.client.intelligence.cache.GenerativeAICache
import app.logdate.client.intelligence.cache.GenerativeAICacheEntry
import app.logdate.client.intelligence.cache.GenerativeAICacheRequest
import app.logdate.client.intelligence.entity.moments.MomentExtractor
import app.logdate.client.intelligence.entity.people.PeopleExtractor
import app.logdate.client.intelligence.generativeai.GenerativeAIChatClient
import app.logdate.client.intelligence.generativeai.GenerativeAIRequest
import app.logdate.client.intelligence.generativeai.GenerativeAIResponse
import app.logdate.client.media.MediaManager
import app.logdate.client.media.MediaObject
import app.logdate.client.media.MediaPayload
import app.logdate.client.networking.DataRestriction
import app.logdate.client.networking.DataUsageMode
import app.logdate.client.networking.DataUsagePolicy
import app.logdate.client.networking.NetworkAvailabilityMonitor
import app.logdate.client.networking.NetworkState
import app.logdate.client.repository.events.EventRepository
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.shared.model.Event
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * Tests for [GetStreamingTimelineUseCase].
 *
 * This test suite focuses on the high-performance "streaming" timeline, which is
 * designed to provide near-instant UI feedback. It verifies the multi-stage loading
 * process where the first emission provides raw content (without slow AI processing)
 * and subsequent emissions enrich the data with summaries and metadata.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GetStreamingTimelineUseCaseTest {
    private lateinit var mockNotesRepository: MockJournalNotesRepository
    private lateinit var useCase: GetStreamingTimelineUseCase

    @Test
    fun `calendar refresh never removes an available summary`() =
        runTest {
            val note = createTestNote("A retained day", Instant.parse("2026-10-28T12:00:00Z"))
            mockNotesRepository.recentNotes = listOf(note)
            mockNotesRepository.allNotes = listOf(note)
            val events = MutableSharedFlow<List<Event>>(replay = 1)
            events.emit(emptyList())
            val repository =
                object : EventRepository by StreamingNoOpEventRepository {
                    override fun observeAllEvents(): Flow<List<Event>> = events
                }
            val timeline =
                GetStreamingTimelineUseCase(
                    mockNotesRepository,
                    buildTimelineDayUseCase(),
                    calendarDateGrouper(),
                    repository,
                )
            val observed = mutableListOf<Timeline>()
            val loaded = CompletableDeferred<Unit>()
            backgroundScope.launch {
                timeline().collect {
                    observed += it
                    if (it.days.singleOrNull()?.tldr == "Test summary") loaded.complete(Unit)
                }
            }
            loaded.await()
            assertEquals(
                "Test summary",
                observed
                    .last()
                    .days
                    .single()
                    .tldr,
            )
            val countBeforeRefresh = observed.size

            events.emit(emptyList())
            runCurrent()

            assertTrue(observed.drop(countBeforeRefresh).all { it.days.single().tldr == "Test summary" })
        }

    @Test
    fun `place enrichment never clears a summary for unchanged text`() =
        runTest {
            val note = createTestNote("A retained day", Instant.parse("2026-10-28T12:00:00Z"))
            val notes = MutableStateFlow<List<JournalNote>>(listOf(note))
            val repository =
                object : JournalNotesRepository by mockNotesRepository {
                    override fun observeNotesInRange(
                        start: Instant,
                        end: Instant,
                    ): Flow<List<JournalNote>> = notes

                    override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> = notes
                }
            val timeline =
                GetStreamingTimelineUseCase(
                    repository,
                    buildTimelineDayUseCase(),
                    calendarDateGrouper(),
                    StreamingNoOpEventRepository,
                )
            val observed = mutableListOf<Timeline>()
            val loaded = CompletableDeferred<Unit>()
            backgroundScope.launch {
                timeline().collect {
                    observed += it
                    if (it.days.singleOrNull()?.tldr == "Test summary") loaded.complete(Unit)
                }
            }
            loaded.await()
            assertEquals(
                "Test summary",
                observed
                    .last()
                    .days
                    .single()
                    .tldr,
            )
            val countBeforeRefresh = observed.size

            notes.value = listOf(note.copy(location = NoteLocation(coordinates = NoteCoordinates(32.0, -96.0))))
            runCurrent()

            assertTrue(observed.drop(countBeforeRefresh).all { it.days.single().tldr == "Test summary" })
        }

    @Test
    fun `local entries do not wait for calendar history or marked moments`() =
        runTest {
            val corpus =
                List(827) { index ->
                    createTestNote("Saved entry $index", Instant.fromEpochMilliseconds(index * 60_000L))
                }
            val recent = corpus.takeLast(50)
            val localNotes =
                object : JournalNotesRepository by mockNotesRepository {
                    override fun observeNotesInRange(
                        start: Instant,
                        end: Instant,
                    ): Flow<List<JournalNote>> = flow { awaitCancellation() }

                    override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> =
                        flowOf(recent.takeLast(limit))
                }
            val delayedCalendar =
                object : EventRepository by StreamingNoOpEventRepository {
                    override fun observeAllEvents(): Flow<List<Event>> = flow { awaitCancellation() }
                }
            val localTimeline =
                GetStreamingTimelineUseCase(
                    notesRepository = localNotes,
                    getTimelineDayUseCase = buildTimelineDayUseCase(),
                    groupNotesByDayBoundsUseCase = calendarDateGrouper(),
                    eventRepository = delayedCalendar,
                    marks = flow { awaitCancellation() },
                )
            val observed = mutableListOf<Timeline>()
            backgroundScope.launch { localTimeline().collect { observed += it } }

            runCurrent()

            assertEquals(
                recent.map { it.uid }.toSet(),
                observed
                    .lastOrNull()
                    ?.days
                    ?.flatMap { it.entries }
                    ?.map { it.uid }
                    ?.toSet(),
            )
        }

    @Test
    fun `calendar updates preserve entries while the full history is unavailable`() =
        runTest {
            val note = createTestNote("Saved offline", Instant.parse("2026-10-28T12:00:00Z"))
            val localNotes =
                object : JournalNotesRepository by mockNotesRepository {
                    override fun observeNotesInRange(
                        start: Instant,
                        end: Instant,
                    ): Flow<List<JournalNote>> = flow { awaitCancellation() }

                    override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> = flowOf(listOf(note))
                }
            val calendar = MutableSharedFlow<List<Event>>()
            val delayedCalendar =
                object : EventRepository by StreamingNoOpEventRepository {
                    override fun observeAllEvents(): Flow<List<Event>> = calendar
                }
            val localTimeline =
                GetStreamingTimelineUseCase(
                    localNotes,
                    buildTimelineDayUseCase(),
                    calendarDateGrouper(),
                    delayedCalendar,
                )
            val observed = mutableListOf<Timeline>()
            backgroundScope.launch { localTimeline().collect { observed += it } }
            runCurrent()
            assertEquals(
                note.uid,
                observed
                    .lastOrNull()
                    ?.days
                    ?.single()
                    ?.entries
                    ?.single()
                    ?.uid,
            )

            calendar.emit(emptyList())
            runCurrent()

            assertTrue(
                observed.all { timeline ->
                    timeline.days
                        .single()
                        .entries
                        .single()
                        .uid == note.uid
                },
            )
        }

    @BeforeTest
    fun setUp() {
        mockNotesRepository = MockJournalNotesRepository()
        val getTimelineDayUseCase = buildTimelineDayUseCase()
        useCase =
            GetStreamingTimelineUseCase(
                notesRepository = mockNotesRepository,
                getTimelineDayUseCase = getTimelineDayUseCase,
                groupNotesByDayBoundsUseCase = calendarDateGrouper(),
                eventRepository = StreamingNoOpEventRepository,
            )
    }

    @Test
    fun `invoke with RecentTimeline request should return recent notes timeline`() =
        runTest {
            // Given
            val dayMillis = 24 * 60 * 60 * 1000L
            val recentNotes =
                listOf(
                    createTestNote("Recent note 1", Instant.fromEpochMilliseconds(0)),
                    createTestNote("Recent note 2", Instant.fromEpochMilliseconds(dayMillis)),
                    createTestNote("Recent note 3", Instant.fromEpochMilliseconds(dayMillis * 2)),
                )
            mockNotesRepository.recentNotes = recentNotes
            val request = StreamingTimelineRequest.RecentTimeline()

            // When
            val result = useCase(request).first()

            // Then
            assertEquals(3, result.days.size)
            assertEquals(50, mockNotesRepository.lastRecentNotesLimit) // Default limit
        }

    @Test
    fun `invoke with RecentTimeline should respect custom page size`() =
        runTest {
            // Given
            val customPageSize = 10
            val request = StreamingTimelineRequest.RecentTimeline(pageSize = customPageSize)
            mockNotesRepository.recentNotes = emptyList()

            // When
            useCase(request).first()

            // Then
            assertEquals(customPageSize, mockNotesRepository.lastRecentNotesLimit)
        }

    @Test
    fun `invoke with RecentTimeline should apply chronological sorting`() =
        runTest {
            // Given
            val dayMillis = 24 * 60 * 60 * 1000L
            val note1 = createTestNote("Note 1", Instant.fromEpochMilliseconds(0))
            val note2 = createTestNote("Note 2", Instant.fromEpochMilliseconds(dayMillis))
            mockNotesRepository.recentNotes = listOf(note2, note1)
            val request =
                StreamingTimelineRequest.RecentTimeline(
                    sortOrder = TimelineSortOrder.CHRONOLOGICAL,
                )

            // When
            val result = useCase(request).first()

            // Then
            assertEquals(2, result.days.size)
            assertTrue(result.days[0].date <= result.days[1].date)
        }

    @Test
    fun `invoke with TimelineInRange should return notes in range`() =
        runTest {
            // Given
            val dayMillis = 24 * 60 * 60 * 1000L
            val start = Instant.fromEpochMilliseconds(0)
            val end = Instant.fromEpochMilliseconds(dayMillis * 3)
            val notesInRange =
                listOf(
                    createTestNote("Range note 1", Instant.fromEpochMilliseconds(dayMillis)),
                    createTestNote("Range note 2", Instant.fromEpochMilliseconds(dayMillis * 2)),
                )
            mockNotesRepository.notesInRange = notesInRange
            val request = StreamingTimelineRequest.TimelineInRange(start, end)

            // When
            val result = useCase(request).first()

            // Then
            assertEquals(2, result.days.size)
            assertEquals(1, mockNotesRepository.observeNotesInRangeCalls.size)
            val rangeCall = mockNotesRepository.observeNotesInRangeCalls.first()
            assertEquals(start, rangeCall.first)
            assertEquals(end, rangeCall.second)
        }

    @Test
    fun `invoke with TimelineInRange should apply reverse chronological sorting by default`() =
        runTest {
            // Given
            val dayMillis = 24 * 60 * 60 * 1000L
            val start = Instant.fromEpochMilliseconds(0)
            val end = Instant.fromEpochMilliseconds(dayMillis * 3)
            val note1 = createTestNote("Note 1", Instant.fromEpochMilliseconds(0))
            val note2 = createTestNote("Note 2", Instant.fromEpochMilliseconds(dayMillis))
            mockNotesRepository.notesInRange = listOf(note1, note2)
            val request = StreamingTimelineRequest.TimelineInRange(start, end)

            // When
            val result = useCase(request).first()

            // Then
            assertEquals(2, result.days.size)
            assertTrue(result.days[0].date >= result.days[1].date)
        }

    @Test
    fun `invoke should create basic timeline for recent notes without full processing`() =
        runTest {
            // Given
            val dayMillis = 24 * 60 * 60 * 1000L
            val recentNotes =
                listOf(
                    createTestNote("My first journal entry", Instant.fromEpochMilliseconds(0)),
                    createTestNote("Another thought for today", Instant.fromEpochMilliseconds(dayMillis)),
                )
            mockNotesRepository.recentNotes = recentNotes
            val request = StreamingTimelineRequest.RecentTimeline()

            // When
            val result = useCase(request).first()

            // Then
            // For recent timeline, it should create basic timeline without calling GetTimelineDayUseCase
            assertEquals(2, result.days.size)

            // Check that basic timeline has empty summaries (UI handles loading state)
            result.days.forEach { day ->
                assertTrue(day.tldr.isEmpty(), "Summary should be empty for streaming timeline")
                assertTrue(day.people.isEmpty())
                assertTrue(day.events.isEmpty())
                assertTrue(day.placesVisited.isEmpty())
            }
        }

    @Test
    fun `invoke should include notes from multiple years`() =
        runTest {
            // Given - notes spanning 2024 and 2025
            val note2024 =
                createTestNote(
                    "Note from 2024",
                    Instant.parse("2024-06-15T10:00:00Z"),
                )
            val note2025Early =
                createTestNote(
                    "Note from early 2025",
                    Instant.parse("2025-01-10T14:30:00Z"),
                )
            val note2025Late =
                createTestNote(
                    "Note from late 2025",
                    Instant.parse("2025-12-20T09:00:00Z"),
                )
            mockNotesRepository.recentNotes = listOf(note2025Late, note2025Early, note2024)

            // When
            val result = useCase(StreamingTimelineRequest.RecentTimeline()).first()

            // Then - all years should be represented
            assertEquals(3, result.days.size, "Should have 3 days from different dates")
            val years = result.days.map { it.date.year }.toSet()
            assertTrue(years.contains(2024), "Should include 2024")
            assertTrue(years.contains(2025), "Should include 2025")
        }

    @Test
    fun `invoke should group multiple notes on same day`() =
        runTest {
            // Given - 3 notes on same day, 1 note on different day
            val sameDay1 = createTestNote("Morning note", Instant.parse("2025-01-15T08:00:00Z"))
            val sameDay2 = createTestNote("Afternoon note", Instant.parse("2025-01-15T14:00:00Z"))
            val sameDay3 = createTestNote("Evening note", Instant.parse("2025-01-15T20:00:00Z"))
            val differentDay = createTestNote("Next day", Instant.parse("2025-01-16T10:00:00Z"))
            mockNotesRepository.recentNotes = listOf(differentDay, sameDay3, sameDay2, sameDay1)

            // When
            val result = useCase(StreamingTimelineRequest.RecentTimeline()).first()

            // Then - should have 2 days, not 4
            assertEquals(2, result.days.size, "Should group notes into 2 days")
        }

    @Test
    fun `invoke should include semantic places in the recent timeline preview`() =
        runTest {
            val timestamp = Instant.parse("2025-01-15T10:00:00Z")
            mockNotesRepository.recentNotes =
                listOf(
                    JournalNote.Text(
                        uid = Uuid.random(),
                        content = "Lunch at school",
                        creationTimestamp = timestamp,
                        lastUpdated = timestamp,
                        location =
                            NoteLocation(
                                coordinates = NoteCoordinates(latitude = 34.0689, longitude = -118.4452),
                                place =
                                    NotePlace(
                                        id = Uuid.random(),
                                        name = "School",
                                        latitude = 34.0689,
                                        longitude = -118.4452,
                                    ),
                            ),
                    ),
                )

            val result = useCase(StreamingTimelineRequest.RecentTimeline()).first()

            assertEquals(1, result.days.size)
            assertEquals(
                listOf("School"),
                result.days
                    .first()
                    .placesVisited
                    .map { place -> place.name },
            )
        }

    @Test
    fun `invoke should include entries and day parts for recent content first cards`() =
        runTest {
            val timestamp = Instant.parse("2025-01-15T10:00:00Z")
            mockNotesRepository.recentNotes =
                listOf(
                    JournalNote.Image(
                        uid = Uuid.random(),
                        mediaRef = "file://photo.jpg",
                        creationTimestamp = timestamp,
                        lastUpdated = timestamp,
                    ),
                    JournalNote.Text(
                        uid = Uuid.random(),
                        content = "Coffee outside before heading downtown.",
                        creationTimestamp = timestamp.plus(1.hours),
                        lastUpdated = timestamp.plus(1.hours),
                    ),
                )

            val result = useCase(StreamingTimelineRequest.RecentTimeline()).first()

            assertEquals(1, result.days.size)
            val day = result.days.first()
            assertEquals(2, day.entries.size)
            assertTrue(day.parts.isNotEmpty(), "Recent timeline should derive day parts for card assembly")
            assertEquals("file://photo.jpg", day.parts.first().featuredGraphicUri)
        }

    @Test
    fun `invoke should handle mixed note types`() =
        runTest {
            // Given - different note types
            val textNote =
                JournalNote.Text(
                    uid = Uuid.random(),
                    content = "Text content",
                    creationTimestamp = Instant.parse("2025-01-15T10:00:00Z"),
                    lastUpdated = Instant.parse("2025-01-15T10:00:00Z"),
                )
            val imageNote =
                JournalNote.Image(
                    uid = Uuid.random(),
                    mediaRef = "file://image.jpg",
                    creationTimestamp = Instant.parse("2025-01-15T11:00:00Z"),
                    lastUpdated = Instant.parse("2025-01-15T11:00:00Z"),
                )
            val audioNote =
                JournalNote.Audio(
                    uid = Uuid.random(),
                    mediaRef = "file://audio.m4a",
                    durationMs = 30000,
                    creationTimestamp = Instant.parse("2025-01-15T12:00:00Z"),
                    lastUpdated = Instant.parse("2025-01-15T12:00:00Z"),
                )
            mockNotesRepository.recentNotes = listOf(audioNote, imageNote, textNote)

            // When
            val result = useCase(StreamingTimelineRequest.RecentTimeline()).first()

            // Then - all notes should be grouped into one day
            assertEquals(1, result.days.size, "All notes same day should be 1 timeline day")
        }

    @Test
    fun `invoke should set correct time bounds for grouped day`() =
        runTest {
            // Given - notes at different times on same day (using same-day milliseconds to avoid timezone issues)
            val baseTime = Instant.parse("2025-01-15T12:00:00Z")
            val earlyNote = createTestNote("Early", baseTime)
            val lateNote = createTestNote("Late", baseTime + 1.hours)
            mockNotesRepository.recentNotes = listOf(lateNote, earlyNote)

            // When
            val result = useCase(StreamingTimelineRequest.RecentTimeline()).first()

            // Then - day bounds should span from earliest to latest note
            assertEquals(1, result.days.size, "Notes within same hour should be on same day")
            val day = result.days.first()
            assertEquals(baseTime, day.start, "Start should be earliest note timestamp")
            assertTrue(day.end > day.start, "End should be after start")
        }

    @Test
    fun `invoke should handle empty notes correctly`() =
        runTest {
            // Given
            mockNotesRepository.recentNotes = emptyList()
            mockNotesRepository.notesInRange = emptyList()

            // When
            val recentResult = useCase(StreamingTimelineRequest.RecentTimeline()).first()
            val rangeResult =
                useCase(
                    StreamingTimelineRequest.TimelineInRange(
                        Instant.fromEpochMilliseconds(1000),
                        Instant.fromEpochMilliseconds(2000),
                    ),
                ).first()

            // Then
            assertTrue(recentResult.days.isEmpty())
            assertTrue(rangeResult.days.isEmpty())
        }

    // ========== LOADING SEQUENCE TESTS ==========
    // These tests verify the critical loading behavior that makes the UI feel instant

    @Test
    fun `streaming timeline for RecentTimeline should produce empty summaries proving no AI was called`() =
        runTest {
            // Given - notes that would have summaries if GetTimelineDayUseCase was called
            mockNotesRepository.recentNotes =
                listOf(
                    createTestNote("This is a detailed note about my day", Instant.parse("2025-01-15T10:00:00Z")),
                    createTestNote("Another note with lots of content", Instant.parse("2025-01-16T10:00:00Z")),
                )

            // When - request recent timeline (the fast path)
            val result = useCase(StreamingTimelineRequest.RecentTimeline()).first()

            // Then - all summaries should be empty, proving GetTimelineDayUseCase was NOT called
            // (GetTimelineDayUseCase would populate tldr with AI-generated summary)
            result.days.forEach { day ->
                assertTrue(
                    day.tldr.isEmpty(),
                    "Day ${day.date} has non-empty summary '${day.tldr}' - " +
                        "this means GetTimelineDayUseCase was called, defeating the purpose of streaming",
                )
                assertTrue(
                    day.people.isEmpty(),
                    "Day ${day.date} has people - GetTimelineDayUseCase was called",
                )
            }
        }

    @Test
    fun `streaming timeline should emit immediately without delay`() =
        runTest {
            // Given
            mockNotesRepository.recentNotes =
                listOf(
                    createTestNote("Note", Instant.parse("2025-01-15T10:00:00Z")),
                )

            // When - collect first emission and measure time
            val mark = TimeSource.Monotonic.markNow()
            useCase(StreamingTimelineRequest.RecentTimeline()).first()
            val elapsed = mark.elapsedNow()

            // Then - should emit within 100ms (no network calls, no AI processing)
            assertTrue(
                elapsed.inWholeMilliseconds < 100,
                "First emission should be immediate (<100ms), but took ${elapsed.inWholeMilliseconds}ms. " +
                    "This suggests blocking on slow operations.",
            )
        }

    @Test
    fun `all timeline days should have empty tldr for loading state`() =
        runTest {
            // Given - multiple notes across multiple days
            mockNotesRepository.recentNotes =
                listOf(
                    createTestNote("Day 1 note", Instant.parse("2025-01-15T10:00:00Z")),
                    createTestNote("Day 2 note", Instant.parse("2025-01-16T10:00:00Z")),
                    createTestNote("Day 3 note", Instant.parse("2025-01-17T10:00:00Z")),
                )

            // When
            val result = useCase(StreamingTimelineRequest.RecentTimeline()).first()

            // Then - EVERY day should have empty tldr so UI shows loading placeholder
            assertEquals(3, result.days.size)
            result.days.forEachIndexed { index, day ->
                assertTrue(
                    day.tldr.isEmpty(),
                    "Day $index (${day.date}) should have empty tldr for loading state, but had: '${day.tldr}'",
                )
                assertTrue(
                    day.people.isEmpty(),
                    "Day $index should have empty people list initially",
                )
                assertTrue(
                    day.events.isEmpty(),
                    "Day $index should have empty events list initially",
                )
            }
        }

    @Test
    fun `streaming timeline should enrich recent days after the first content first emission`() =
        runTest {
            val recentNotes =
                listOf(
                    createTestNote("This is a detailed note about my day", Instant.parse("2025-01-15T10:00:00Z")),
                )
            mockNotesRepository.recentNotes = recentNotes
            mockNotesRepository.allNotes = recentNotes

            val emissions = useCase(StreamingTimelineRequest.RecentTimeline()).take(2).toList()

            assertEquals("", emissions[0].days.first().tldr)
            assertEquals("Test summary", emissions[1].days.first().tldr)
            assertEquals(
                1,
                emissions[1]
                    .days
                    .first()
                    .entries.size,
            )
        }

    @Test
    fun `recent days are enriched from a window around them instead of every note`() =
        runTest {
            val recent = createTestNote("Today", Instant.parse("2025-01-15T12:20:00Z"))
            val sameDayOlder = createTestNote("Earlier today", Instant.parse("2025-01-15T12:10:00Z"))
            val yearAgo = createTestNote("Last year", Instant.parse("2024-01-15T10:00:00Z"))
            mockNotesRepository.recentNotes = listOf(recent)
            mockNotesRepository.allNotes = listOf(recent, sameDayOlder, yearAgo)

            val enriched = useCase(StreamingTimelineRequest.RecentTimeline(pageSize = 1)).take(2).toList().last()

            val shown = enriched.days.flatMap { it.entries }.map { it.uid }
            assertEquals(setOf(recent.uid, sameDayOlder.uid), shown.toSet())
            val (start, end) = mockNotesRepository.observeNotesInRangeCalls.single()
            assertTrue(
                start in (recent.creationTimestamp - 48.hours)..(recent.creationTimestamp - 24.hours),
                "window starts at $start",
            )
            assertTrue(
                end in (recent.creationTimestamp + 24.hours)..(recent.creationTimestamp + 48.hours),
                "window ends at $end",
            )
        }

    @Test
    fun `streaming flow should re-emit when underlying data changes`() =
        runTest {
            // Given - a mutable flow that simulates database updates
            val notesFlow =
                MutableStateFlow(
                    listOf(createTestNote("Initial", Instant.parse("2025-01-15T10:00:00Z"))),
                )
            val reactiveRepository =
                object : JournalNotesRepository {
                    override val allNotesObserved = notesFlow

                    override fun observeRecentNotes(limit: Int) = notesFlow

                    override fun observeNotesInRange(
                        start: Instant,
                        end: Instant,
                    ) = notesFlow

                    override fun observeNotesInJournal(journalId: Uuid) = flowOf(emptyList<JournalNote>())

                    override fun observeNotesPage(
                        pageSize: Int,
                        offset: Int,
                    ) = flowOf(emptyList<JournalNote>())

                    override fun observeNotesStream(pageSize: Int) = flowOf(emptyList<JournalNote>())

                    override suspend fun create(note: JournalNote) = note.uid

                    override suspend fun remove(note: JournalNote) = Unit

                    override suspend fun removeById(noteId: Uuid) = Unit

                    override suspend fun create(
                        note: JournalNote,
                        journalId: Uuid,
                    ) = Unit

                    override suspend fun removeFromJournal(
                        noteId: Uuid,
                        journalId: Uuid,
                    ) = Unit

                    override suspend fun getNoteById(noteId: Uuid): JournalNote? = null

                    override suspend fun getAllJournalNoteLinks(): List<Pair<Uuid, Uuid>> = emptyList()
                }
            val reactiveUseCase =
                GetStreamingTimelineUseCase(
                    reactiveRepository,
                    buildTimelineDayUseCase(),
                    calendarDateGrouper(),
                    StreamingNoOpEventRepository,
                )

            // When - collect the initial and updated day counts deterministically
            val dayCounts =
                async {
                    reactiveUseCase(StreamingTimelineRequest.RecentTimeline())
                        .map { it.days.size }
                        .distinctUntilChanged()
                        .take(2)
                        .toList()
                }
            advanceUntilIdle()

            // Add a new note
            notesFlow.value = notesFlow.value + createTestNote("New note", Instant.parse("2025-01-16T10:00:00Z"))
            advanceUntilIdle()

            // Then - should have re-emitted with updated data
            assertEquals(listOf(1, 2), dayCounts.await(), "Should re-emit when data changes")
        }

    @Test
    fun `adding a new entry does not re-enrich or degrade unchanged days`() =
        runTest {
            val day1Date = kotlinx.datetime.LocalDate(2026, 10, 26)
            val day2Date = kotlinx.datetime.LocalDate(2026, 10, 27)
            val day3Date = kotlinx.datetime.LocalDate(2026, 10, 28)
            val placeName = "Houndstooth Coffee"
            val place = NotePlace(id = Uuid.random(), name = placeName, latitude = 30.2672, longitude = -97.7431)
            val day1Note =
                JournalNote.Image(
                    uid = Uuid.random(),
                    mediaRef = "file:///coffee.jpg",
                    caption = "Morning pour-over",
                    creationTimestamp = Instant.parse("2026-10-26T15:00:00Z"),
                    lastUpdated = Instant.parse("2026-10-26T15:00:00Z"),
                    location = NoteLocation(coordinates = NoteCoordinates(30.2672, -97.7431), place = place),
                )
            val day2Note = createTestNote("Quiet afternoon", Instant.parse("2026-10-27T15:00:00Z"))
            val day3Note = createTestNote("Brand new entry", Instant.parse("2026-10-28T15:00:00Z"))
            val notesFlow = MutableStateFlow<List<JournalNote>>(listOf(day2Note, day1Note))
            val reactiveRepo =
                object : JournalNotesRepository by mockNotesRepository {
                    override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> =
                        notesFlow.map { it.take(limit) }

                    override fun observeNotesInRange(
                        start: Instant,
                        end: Instant,
                    ): Flow<List<JournalNote>> = notesFlow
                }
            val builderCalls = mutableMapOf<kotlinx.datetime.LocalDate, Int>()
            val day3EnrichmentGate = CompletableDeferred<Unit>()
            val countingBuilder =
                TimelineDayBuilder { date, entries, events ->
                    builderCalls[date] = (builderCalls[date] ?: 0) + 1
                    if (date == day3Date) day3EnrichmentGate.await()
                    val places =
                        if (date == day1Date) {
                            listOf(TimelinePlaceVisit(place.id.toString(), placeName, place.latitude, place.longitude))
                        } else {
                            extractPlacesVisited(entries)
                        }
                    val moments =
                        inferMomentsHeuristically(entries, places).map {
                            it.copy(label = "AI moment for $date", inferenceSource = MomentInferenceSource.AI_INFERRED)
                        }
                    TimelineDay(
                        start = entries.minOf { it.creationTimestamp },
                        end = entries.maxOf { it.creationTimestamp },
                        tldr = "Summary for $date",
                        date = date,
                        events = events,
                        placesVisited = places,
                        moments = moments,
                        parts = extractDayParts(entries),
                        entries = entries.sortedByDescending { it.creationTimestamp },
                    )
                }
            val streaming =
                GetStreamingTimelineUseCase(
                    reactiveRepo,
                    countingBuilder,
                    calendarDateGrouper(),
                    StreamingNoOpEventRepository,
                )
            val observed = mutableListOf<Timeline>()
            val job = backgroundScope.launch { streaming().collect { observed += it } }
            runCurrent()

            assertEquals(1, builderCalls[day1Date])
            assertEquals(1, builderCalls[day2Date])
            val beforeAddIndex = observed.size

            // Add a brand-new entry on day 3 while day 3's enrichment is still pending.
            notesFlow.value = listOf(day3Note, day2Note, day1Note)
            runCurrent()

            val emissionsWhileDay3Pending = observed.drop(beforeAddIndex)
            assertTrue(emissionsWhileDay3Pending.isNotEmpty(), "Expected immediate emission for the new entry")
            emissionsWhileDay3Pending.forEach { timeline ->
                val retainedDay1 = timeline.days.first { it.date == day1Date }
                assertEquals("Summary for $day1Date", retainedDay1.tldr)
                assertEquals(placeName, retainedDay1.placesVisited.single().name)
                assertEquals("AI moment for $day1Date", retainedDay1.moments.single().label)
                val retainedDay2 = timeline.days.first { it.date == day2Date }
                assertEquals("Summary for $day2Date", retainedDay2.tldr)
                assertEquals("AI moment for $day2Date", retainedDay2.moments.single().label)
            }

            // Finish day 3's enrichment; unchanged days must not have been re-built.
            day3EnrichmentGate.complete(Unit)
            runCurrent()

            assertEquals(1, builderCalls[day1Date], "Unchanged day 1 should not be re-enriched")
            assertEquals(1, builderCalls[day2Date], "Unchanged day 2 should not be re-enriched")
            assertEquals(1, builderCalls[day3Date], "New day 3 should be enriched once")
            val enrichedDay3 = observed.last().days.first { it.date == day3Date }
            assertEquals("Summary for $day3Date", enrichedDay3.tldr)
            job.cancel()
        }

    @Test
    fun `resubscribing with provisional empty places and captions reuses cached unchanged days`() =
        runTest {
            val day1Date = kotlinx.datetime.LocalDate(2026, 10, 26)
            val day2Date = kotlinx.datetime.LocalDate(2026, 10, 27)
            val coordinates = NoteCoordinates(30.2672, -97.7431)
            val placeName = "Houndstooth Coffee"
            val place = NotePlace(id = Uuid.random(), name = placeName, latitude = 30.2672, longitude = -97.7431)
            val enrichedPhoto =
                JournalNote.Image(
                    uid = Uuid.random(),
                    mediaRef = "file:///coffee.jpg",
                    caption = "Morning pour-over",
                    creationTimestamp = Instant.parse("2026-10-26T15:00:00Z"),
                    lastUpdated = Instant.parse("2026-10-26T15:00:00Z"),
                    location = NoteLocation(coordinates = coordinates, place = place),
                )
            val provisionalPhoto =
                enrichedPhoto.copy(
                    caption = "",
                    location = NoteLocation(coordinates = coordinates, place = null),
                )
            val newNote = createTestNote("New entry", Instant.parse("2026-10-27T15:00:00Z"))
            var subscriptions = 0
            val fullNotes = MutableStateFlow<List<JournalNote>>(listOf(enrichedPhoto))
            val repo =
                object : JournalNotesRepository by mockNotesRepository {
                    override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> =
                        flow {
                            subscriptions++
                            if (subscriptions == 1) {
                                emit(listOf(enrichedPhoto))
                            } else {
                                // Simulate JournalNoteQueries.observeRecentNotes .onStart empty place/caption wave
                                emit(listOf(newNote, provisionalPhoto))
                                emit(listOf(newNote, enrichedPhoto))
                            }
                            awaitCancellation()
                        }

                    override fun observeNotesInRange(
                        start: Instant,
                        end: Instant,
                    ): Flow<List<JournalNote>> = fullNotes
                }
            val builderCalls = mutableMapOf<kotlinx.datetime.LocalDate, Int>()
            val countingBuilder =
                TimelineDayBuilder { date, entries, events ->
                    builderCalls[date] = (builderCalls[date] ?: 0) + 1
                    val places =
                        if (date == day1Date) {
                            listOf(TimelinePlaceVisit(place.id.toString(), placeName, place.latitude, place.longitude))
                        } else {
                            extractPlacesVisited(entries)
                        }
                    val moments =
                        inferMomentsHeuristically(entries, places).map {
                            it.copy(label = "AI moment for $date", inferenceSource = MomentInferenceSource.AI_INFERRED)
                        }
                    TimelineDay(
                        start = entries.minOf { it.creationTimestamp },
                        end = entries.maxOf { it.creationTimestamp },
                        tldr = "Summary for $date",
                        date = date,
                        events = events,
                        placesVisited = places,
                        moments = moments,
                        parts = extractDayParts(entries),
                        entries = entries.sortedByDescending { it.creationTimestamp },
                    )
                }
            val streaming =
                GetStreamingTimelineUseCase(repo, countingBuilder, calendarDateGrouper(), StreamingNoOpEventRepository)

            val firstJob = backgroundScope.launch { streaming().collect {} }
            runCurrent()
            assertEquals(1, builderCalls[day1Date])
            firstJob.cancel()

            // Return from editor after leaving Home long enough for subscription teardown.
            fullNotes.value = listOf(newNote, enrichedPhoto)
            val afterReturn = mutableListOf<Timeline>()
            val secondJob = backgroundScope.launch { streaming().collect { afterReturn += it } }
            runCurrent()

            assertTrue(afterReturn.isNotEmpty())
            afterReturn.forEach { timeline ->
                val day1 = timeline.days.first { it.date == day1Date }
                assertEquals("Summary for $day1Date", day1.tldr)
                assertEquals(placeName, day1.placesVisited.single().name)
                assertEquals("AI moment for $day1Date", day1.moments.single().label)
            }
            assertEquals(1, builderCalls[day1Date], "Unchanged day 1 should stay cached across resubscriptions")
            assertEquals(1, builderCalls[day2Date], "Only the newly added day should enrich")
            secondJob.cancel()
        }

    @Test
    fun `editing a note re-enriches only the modified day`() =
        runTest {
            val day1Date = kotlinx.datetime.LocalDate(2026, 10, 26)
            val day2Date = kotlinx.datetime.LocalDate(2026, 10, 27)
            val day1Note = createTestNote("Unchanged day", Instant.parse("2026-10-26T15:00:00Z"))
            val day2Note = createTestNote("Original text", Instant.parse("2026-10-27T15:00:00Z"))
            val notesFlow = MutableStateFlow<List<JournalNote>>(listOf(day2Note, day1Note))
            val repo =
                object : JournalNotesRepository by mockNotesRepository {
                    override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> = notesFlow

                    override fun observeNotesInRange(
                        start: Instant,
                        end: Instant,
                    ): Flow<List<JournalNote>> = notesFlow
                }
            val builderCalls = mutableMapOf<kotlinx.datetime.LocalDate, Int>()
            val countingBuilder =
                TimelineDayBuilder { date, entries, events ->
                    builderCalls[date] = (builderCalls[date] ?: 0) + 1
                    TimelineDay(
                        start = entries.minOf { it.creationTimestamp },
                        end = entries.maxOf { it.creationTimestamp },
                        tldr = entries.filterIsInstance<JournalNote.Text>().joinToString(" ") { it.content },
                        date = date,
                        events = events,
                        entries = entries.sortedByDescending { it.creationTimestamp },
                    )
                }
            val streaming =
                GetStreamingTimelineUseCase(repo, countingBuilder, calendarDateGrouper(), StreamingNoOpEventRepository)
            val observed = mutableListOf<Timeline>()
            val job = backgroundScope.launch { streaming().collect { observed += it } }
            runCurrent()

            notesFlow.value = listOf(day2Note.copy(content = "Edited text"), day1Note)
            runCurrent()

            assertEquals(1, builderCalls[day1Date], "Unchanged day 1 should not be re-enriched")
            assertEquals(2, builderCalls[day2Date], "Modified day 2 should be re-enriched")
            val updatedDay2 = observed.last().days.first { it.date == day2Date }
            assertEquals("Edited text", updatedDay2.tldr)
            job.cancel()
        }

    @Test
    fun `basic timeline emits immediately when remote day bounds suspend forever`() =
        runTest {
            val note = createTestNote("Saved entry", Instant.parse("2025-01-15T12:00:00Z"))
            mockNotesRepository.recentNotes = listOf(note)
            mockNotesRepository.allNotes = listOf(note)
            val healthRepo = GatedDayBoundsHealthRepository(suspendRemote = true)
            val settingsRepo = FakeDayBoundarySettingsRepository(sleepEnabled = true)
            val grouper =
                GroupNotesByDayBoundsUseCase(
                    getDayBoundsUseCase = GetDayBoundsUseCase(healthRepo, settingsRepo),
                    dayBoundarySettingsRepository = settingsRepo,
                    preferencesDataSource = FakeBoundaryPreferences(),
                )
            val streaming =
                GetStreamingTimelineUseCase(
                    notesRepository = mockNotesRepository,
                    getTimelineDayUseCase = buildTimelineDayUseCase(),
                    groupNotesByDayBoundsUseCase = grouper,
                    eventRepository = StreamingNoOpEventRepository,
                )
            val observed = mutableListOf<Timeline>()
            val job = backgroundScope.launch { streaming().collect { observed += it } }

            runCurrent()

            assertEquals(1, observed.size)
            val day =
                observed
                    .single()
                    .days
                    .single()
            assertEquals(note.uid, day.entries.single().uid)
            assertEquals("", day.tldr)
            assertEquals(
                listOf(DayBoundsResolution.LOCAL_ONLY, DayBoundsResolution.LOCAL_AND_REMOTE),
                healthRepo.resolutions,
            )
            job.cancel()
        }

    @Test
    fun `enriched timeline skips fallback grouping when all recent dates are covered`() =
        runTest {
            val note = createTestNote("Covered entry", Instant.parse("2025-01-15T12:00:00Z"))
            mockNotesRepository.recentNotes = listOf(note)
            mockNotesRepository.allNotes = listOf(note)
            val healthRepo = GatedDayBoundsHealthRepository(suspendRemote = false)
            val settingsRepo = FakeDayBoundarySettingsRepository(sleepEnabled = true)
            val grouper =
                GroupNotesByDayBoundsUseCase(
                    getDayBoundsUseCase = GetDayBoundsUseCase(healthRepo, settingsRepo),
                    dayBoundarySettingsRepository = settingsRepo,
                    preferencesDataSource = FakeBoundaryPreferences(),
                )
            val streaming =
                GetStreamingTimelineUseCase(
                    notesRepository = mockNotesRepository,
                    getTimelineDayUseCase = buildTimelineDayUseCase(),
                    groupNotesByDayBoundsUseCase = grouper,
                    eventRepository = StreamingNoOpEventRepository,
                )

            val emissions = streaming().take(2).toList()

            assertEquals("", emissions[0].days.single().tldr)
            assertEquals("Test summary", emissions[1].days.single().tldr)
            assertEquals(
                listOf(DayBoundsResolution.LOCAL_ONLY, DayBoundsResolution.LOCAL_AND_REMOTE),
                healthRepo.resolutions,
            )
        }

    private fun createTestNote(
        content: String,
        timestamp: Instant,
    ) = JournalNote.Text(
        uid = Uuid.random(),
        content = content,
        creationTimestamp = timestamp,
        lastUpdated = timestamp,
    )

    private fun buildTimelineDayUseCase(): GetTimelineDayUseCase {
        val cache = FakeGenerativeAICache()
        val chatClient = FakeGenerativeAIChatClient(response = "Test summary")
        val networkMonitor = AlwaysOnlineNetworkMonitor()
        val summarizer =
            EntrySummarizer(
                generativeAICache = cache,
                genAIClient = chatClient,
                networkAvailabilityMonitor = networkMonitor,
                dataUsagePolicy =
                    object : DataUsagePolicy {
                        override val policy = MutableStateFlow(DataUsageMode.Unrestricted)

                        override suspend fun currentMode() = DataUsageMode.Unrestricted

                        override suspend fun currentRestriction(): DataRestriction = DataRestriction.NONE
                    },
            )
        val summarizeUseCase =
            SummarizeJournalEntriesUseCase(
                summarizer = summarizer,
            )
        val mediaManager = FakeMediaManager()
        val getMediaUrisUseCase = GetMediaUrisUseCase(mediaManager)
        val extractPeopleUseCase =
            ExtractPeopleUseCase(
                peopleExtractor =
                    PeopleExtractor(
                        generativeAICache = cache,
                        generativeAIChatClient = FakeGenerativeAIChatClient(response = null),
                        networkAvailabilityMonitor = networkMonitor,
                        dataUsagePolicy =
                            object : DataUsagePolicy {
                                override val policy = MutableStateFlow(DataUsageMode.Unrestricted)

                                override suspend fun currentMode() = DataUsageMode.Unrestricted

                                override suspend fun currentRestriction(): DataRestriction = DataRestriction.NONE
                            },
                    ),
            )
        val inferMomentsUseCase =
            InferMomentsUseCase(
                momentExtractor =
                    MomentExtractor(
                        generativeAICache = cache,
                        generativeAIChatClient = FakeGenerativeAIChatClient(response = null),
                        networkAvailabilityMonitor = networkMonitor,
                        dataUsagePolicy =
                            object : DataUsagePolicy {
                                override val policy = MutableStateFlow(DataUsageMode.Unrestricted)

                                override suspend fun currentMode() = DataUsageMode.Unrestricted

                                override suspend fun currentRestriction(): DataRestriction = DataRestriction.NONE
                            },
                    ),
                audioTagRepository = FakeAudioTagRepository(),
            )
        return GetTimelineDayUseCase(
            summarizeJournalEntriesUseCase = summarizeUseCase,
            getMediaUrisUseCase = getMediaUrisUseCase,
            extractPeopleUseCase = extractPeopleUseCase,
            inferMomentsUseCase = inferMomentsUseCase,
        )
    }

    private class MockJournalNotesRepository : JournalNotesRepository {
        var recentNotes = emptyList<JournalNote>()
        var allNotes = emptyList<JournalNote>()
        var notesInRange = emptyList<JournalNote>()
        var lastRecentNotesLimit: Int = 0
        val observeNotesInRangeCalls = mutableListOf<Pair<Instant, Instant>>()

        override val allNotesObserved: Flow<List<JournalNote>>
            get() = flow { error("The streaming timeline must not read every note") }

        override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> {
            lastRecentNotesLimit = limit
            return flowOf(recentNotes)
        }

        override fun observeNotesInRange(
            start: Instant,
            end: Instant,
        ): Flow<List<JournalNote>> {
            observeNotesInRangeCalls.add(Pair(start, end))
            return flowOf((notesInRange + allNotes).filter { it.creationTimestamp in start..end })
        }

        override fun observeNotesInJournal(journalId: Uuid) = flowOf(emptyList<JournalNote>())

        override fun observeNotesPage(
            pageSize: Int,
            offset: Int,
        ) = flowOf(emptyList<JournalNote>())

        override fun observeNotesStream(pageSize: Int) = flowOf(emptyList<JournalNote>())

        override suspend fun create(note: JournalNote): Uuid = note.uid

        override suspend fun remove(note: JournalNote) = Unit

        override suspend fun removeById(noteId: Uuid) = Unit

        override suspend fun create(
            note: JournalNote,
            journalId: Uuid,
        ) = Unit

        override suspend fun removeFromJournal(
            noteId: Uuid,
            journalId: Uuid,
        ) = Unit

        override suspend fun getNoteById(noteId: Uuid): JournalNote? = null

        override suspend fun getAllJournalNoteLinks(): List<Pair<Uuid, Uuid>> = emptyList()
    }

    private class FakeGenerativeAICache : GenerativeAICache {
        override suspend fun getEntry(request: GenerativeAICacheRequest): GenerativeAICacheEntry? = null

        override suspend fun putEntry(
            request: GenerativeAICacheRequest,
            content: String,
        ) {}

        override suspend fun purge() {}
    }

    private class FakeGenerativeAIChatClient(
        private val response: String?,
    ) : GenerativeAIChatClient {
        override val providerId: String = "fake"
        override val defaultModel: String? = "fake-model"

        override suspend fun submit(request: GenerativeAIRequest): AIResult<GenerativeAIResponse> =
            if (response == null) {
                AIResult.Error(AIError.InvalidResponse)
            } else {
                AIResult.Success(GenerativeAIResponse(response))
            }
    }

    private class AlwaysOnlineNetworkMonitor : NetworkAvailabilityMonitor {
        private val flow = MutableSharedFlow<NetworkState>(replay = 1)

        override fun isNetworkAvailable(): Boolean = true

        override fun observeNetwork(): SharedFlow<NetworkState> = flow
    }

    private class FakeMediaManager : MediaManager {
        override suspend fun getMedia(uri: String): MediaObject =
            MediaObject.Image(uri, size = 0, name = "mock", timestamp = Clock.System.now())

        override suspend fun deleteOwnedMedia(uri: String): Boolean = false

        override suspend fun exists(mediaId: String): Boolean = false

        override suspend fun getRecentMedia(limit: Int): Flow<List<MediaObject>> = flowOf(emptyList())

        override suspend fun queryMediaByDate(
            start: Instant,
            end: Instant,
        ): Flow<List<MediaObject>> = flowOf(emptyList())

        override suspend fun addToDefaultCollection(uri: String) {}

        override suspend fun readMedia(uri: String): MediaPayload =
            MediaPayload(
                fileName = uri.substringAfterLast('/'),
                mimeType = "application/octet-stream",
                sizeBytes = 0,
                data = ByteArray(0),
            )

        override suspend fun saveMedia(payload: MediaPayload): String = "file://stub/${payload.fileName}"

        override suspend fun saveMediaFromFile(
            sourceFilePath: String,
            fileName: String,
            mimeType: String,
        ): String = "file:///tmp/$fileName"
    }

    private object StreamingNoOpEventRepository : EventRepository {
        override fun observeAllEvents(): Flow<List<Event>> = flowOf(emptyList())

        override fun observeEvent(eventId: Uuid): Flow<Event?> = flowOf(null)

        override fun observeEventsForDateRange(
            start: Instant,
            end: Instant,
        ): Flow<List<Event>> = flowOf(emptyList())

        override suspend fun getEventById(eventId: Uuid): Event? = null

        override suspend fun findByExternalCalendarId(externalId: String): Event? = null

        override suspend fun createEvent(event: Event): Result<Unit> = Result.success(Unit)

        override suspend fun updateEvent(event: Event): Result<Unit> = Result.success(Unit)

        override suspend fun deleteEvent(eventId: Uuid): Result<Unit> = Result.success(Unit)

        override fun observeEventsForNote(noteId: Uuid): Flow<List<Event>> = flowOf(emptyList())

        override fun observeNotesForEvent(eventId: Uuid): Flow<List<Uuid>> = flowOf(emptyList())

        override suspend fun linkNoteToEvent(
            eventId: Uuid,
            noteId: Uuid,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun unlinkNoteFromEvent(
            eventId: Uuid,
            noteId: Uuid,
        ): Result<Unit> = Result.success(Unit)
    }

    private class GatedDayBoundsHealthRepository(
        private val suspendRemote: Boolean,
    ) : LocalFirstHealthRepository {
        val resolutions = mutableListOf<DayBoundsResolution>()

        override suspend fun getHealthDataAvailability(): HealthDataAvailability = HealthDataAvailability.AVAILABLE

        override suspend fun isHealthDataAvailable(): Boolean = true

        override suspend fun getAvailableDataTypes(): List<String> = emptyList()

        override suspend fun hasSleepPermissions(): Boolean = true

        override suspend fun requestSleepPermissions(): Boolean = true

        override suspend fun getSleepSessions(
            start: Instant,
            end: Instant,
        ): List<SleepSession> = emptyList()

        override suspend fun getAverageWakeUpTime(
            timeZone: TimeZone,
            days: Int,
        ): TimeOfDay? = null

        override suspend fun getAverageSleepTime(
            timeZone: TimeZone,
            days: Int,
        ): TimeOfDay? = null

        override suspend fun getDayBoundsForDate(
            date: LocalDate,
            timeZone: TimeZone,
            sleepBasedBoundariesEnabled: Boolean,
        ): DayBounds = error("Expected batched getDayBoundsForDates call")

        override suspend fun getDayBoundsForDates(
            dates: Set<LocalDate>,
            timeZone: TimeZone,
            sleepBasedBoundariesEnabled: Boolean,
            resolution: DayBoundsResolution,
        ): Map<LocalDate, DayBounds> {
            resolutions.add(resolution)
            if (suspendRemote && resolution == DayBoundsResolution.LOCAL_AND_REMOTE) {
                awaitCancellation()
            }
            return dates.associateWith { date ->
                DayBounds(
                    start = LocalDateTime(date, LocalTime(4, 0)).toInstant(timeZone),
                    end = LocalDateTime(date.plus(1, DateTimeUnit.DAY), LocalTime(4, 0)).toInstant(timeZone),
                )
            }
        }
    }
}
