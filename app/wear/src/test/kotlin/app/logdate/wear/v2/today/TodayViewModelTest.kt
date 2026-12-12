package app.logdate.wear.v2.today

import app.cash.turbine.test
import app.logdate.client.domain.activity.Activity
import app.logdate.client.domain.activity.ActivityKind
import app.logdate.client.domain.activity.ActivityPresenter
import app.logdate.client.domain.activity.ActivitySuggestion
import app.logdate.client.domain.activity.ActivityUiState
import app.logdate.client.domain.streak.CampfireState
import app.logdate.client.domain.streak.FirePhase
import app.logdate.client.domain.streak.FireSize
import app.logdate.client.domain.streak.ObserveCampfireUseCase
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.sync.SyncPausedReason
import app.logdate.client.sync.SyncStatus
import app.logdate.client.sync.datalayer.v2.LinkMode
import app.logdate.ui.streak.CampfirePhase
import app.logdate.ui.streak.CampfirePresentation
import app.logdate.ui.streak.CampfireSize
import app.logdate.wear.capture.Feeling
import app.logdate.wear.sync.v2.link.WatchLinkRecord
import app.logdate.wear.sync.v2.link.WatchLinkStore
import app.logdate.wear.v2.phone.HandoffResult
import app.logdate.wear.v2.phone.PhoneHandoff
import app.logdate.wear.v2.phone.PhoneLink
import app.logdate.wear.v2.phone.PhoneLinkRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModelTest {
    private val zone = TimeZone.of("Europe/Berlin")
    private val saturday = window(LocalDate(2026, 10, 3))
    private val sunday = window(LocalDate(2026, 10, 4))
    private val dayClock = mockk<DayClock>()
    private val notesRepository = mockk<JournalNotesRepository>()
    private val observeCampfire = mockk<ObserveCampfireUseCase>()
    private val phoneLinks = mockk<PhoneLinkRepository>()
    private val watchLinks = mockk<WatchLinkStore>()
    private val phoneHandoff = mockk<PhoneHandoff>()
    private val syncStatus =
        MutableStateFlow(
            SyncStatus(isEnabled = true, lastSyncTime = null, pendingUploads = 0, isSyncing = false, hasErrors = false),
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { dayClock.observe() } returns flowOf(saturday)
        every { observeCampfire.invoke() } returns flowOf(null)
        every { phoneLinks.observe() } returns flowOf(PhoneLink.NotConnected)
        every { watchLinks.observe() } returns flowOf(null)
        notesFor(saturday)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the day's notes become today's summary`() =
        runTest {
            notesFor(
                saturday,
                text("Lunch by the water", at(saturday, hour = 12)),
                JournalNote.Audio(
                    mediaRef = "audio/walk.m4a",
                    durationMs = 252_000,
                    creationTimestamp = at(saturday, 14),
                    lastUpdated = at(saturday, 14),
                ),
                text("#mood:good Feeling good", at(saturday, hour = 15)),
            )

            viewModel().uiState.test {
                val today = expectMostRecentItem() as TodayUiState.Ready
                assertEquals(LocalDate(2026, 10, 3), today.date)
                assertEquals(2, today.summary.momentCount)
                assertEquals(252.seconds, today.summary.voiceDuration)
                assertEquals(Feeling.GOOD, today.feeling)
            }
        }

    @Test
    fun `a walk that just ended is offered on today`() =
        runTest {
            notesFor(saturday)
            val walk = Activity(ActivityKind.MOVING, at(saturday, 9), at(saturday, 9) + 40.minutes)
            val presenter = mockk<ActivityPresenter>()
            every { presenter.state } returns
                flowOf(ActivityUiState(suggestion = ActivitySuggestion(walk, minutes = 40)))

            viewModel(presenter).uiState.test {
                val today = expectMostRecentItem() as TodayUiState.Ready
                assertEquals(ActivitySuggestion(walk, minutes = 40), today.activity.suggestion)
            }
        }

    @Test
    fun `today does not wait for the activity to load`() =
        runTest {
            notesFor(saturday)
            val presenter = mockk<ActivityPresenter>()
            every { presenter.state } returns kotlinx.coroutines.flow.emptyFlow()

            viewModel(presenter).uiState.test {
                assertEquals(ActivityUiState(), (expectMostRecentItem() as TodayUiState.Ready).activity)
            }
        }

    @Test
    fun `notes from another day are left out`() =
        runTest {
            notesFor(
                saturday,
                text("Friday night", saturday.start - 1.hours),
                text("Breakfast", at(saturday, hour = 8)),
            )

            viewModel().uiState.test {
                assertEquals(1, (expectMostRecentItem() as TodayUiState.Ready).summary.momentCount)
            }
        }

    @Test
    fun `the summary moves to the next day at midnight`() =
        runTest {
            every { dayClock.observe() } returns flowOf(saturday, sunday)
            notesFor(saturday, text("Saturday", at(saturday, hour = 10)))
            notesFor(sunday)

            viewModel().uiState.test {
                val today = expectMostRecentItem() as TodayUiState.Ready
                assertEquals(LocalDate(2026, 10, 4), today.date)
                assertEquals(0, today.summary.momentCount)
            }
        }

    @Test
    fun `the campfire follows the shared campfire`() =
        runTest {
            every { observeCampfire.invoke() } returns
                flowOf(
                    CampfireState(
                        phase = FirePhase.BURNING,
                        loggedToday = true,
                        runDays = 3,
                        size = FireSize.SMALL,
                        longestRunDays = 5,
                        totalDaysJournaled = 9,
                        isRekindled = false,
                    ),
                )

            viewModel().uiState.test {
                assertEquals(
                    CampfirePresentation(
                        phase = CampfirePhase.BURNING,
                        loggedToday = true,
                        runDays = 3,
                        size = CampfireSize.SMALL,
                        longestRunDays = 5,
                        totalDaysJournaled = 9,
                        isRekindled = false,
                    ),
                    (expectMostRecentItem() as TodayUiState.Ready).campfire,
                )
            }
        }

    @Test
    fun `no campfire is shown while streaks are off`() =
        runTest {
            viewModel().uiState.test {
                assertNull((expectMostRecentItem() as TodayUiState.Ready).campfire)
            }
        }

    @Test
    fun `an Android phone without LogDate gets no card on Today`() =
        runTest {
            every { phoneLinks.observe() } returns flowOf(PhoneLink.AppMissing(nodeId = "phone-1"))

            viewModel().uiState.test {
                assertEquals(PhoneCard.None, (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `an unlinked watch with LogDate on its phone gets no card on Today`() =
        runTest {
            every { phoneLinks.observe() } returns
                flowOf(PhoneLink.Connected(nodeId = "phone-1", phoneName = "Pixel 9"))

            viewModel().uiState.test {
                assertEquals(PhoneCard.None, (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `a watch paired without an account does not ask for setup`() =
        runTest {
            every { phoneLinks.observe() } returns
                flowOf(PhoneLink.Connected(nodeId = "phone-1", phoneName = "Pixel 9"))
            every { watchLinks.observe() } returns
                flowOf(WatchLinkRecord(mode = LinkMode.PAIR, phoneNode = "phone-1", linkedAt = 1L))

            viewModel().uiState.test {
                assertEquals(PhoneCard.None, (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `a linked watch does not ask for setup again`() =
        runTest {
            every { phoneLinks.observe() } returns
                flowOf(PhoneLink.Connected(nodeId = "phone-1", phoneName = "Pixel 9"))
            every { watchLinks.observe() } returns flowOf(cloudLink())

            viewModel().uiState.test {
                assertEquals(PhoneCard.None, (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `a linked watch whose sync needs a device link asks for setup again`() =
        runTest {
            every { phoneLinks.observe() } returns
                flowOf(PhoneLink.Connected(nodeId = "phone-1", phoneName = "Pixel 9"))
            every { watchLinks.observe() } returns flowOf(cloudLink())

            viewModel().uiState.test {
                assertEquals(PhoneCard.None, (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
                syncStatus.value = syncStatus.value.copy(pausedReason = SyncPausedReason.NEEDS_DEVICE_LINK)
                assertEquals(PhoneCard.SetUp("phone-1"), (awaitItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `setup card leaves Today when the broken link is repaired`() =
        runTest {
            val link = MutableStateFlow<WatchLinkRecord?>(cloudLink().copy(stale = true))
            every { phoneLinks.observe() } returns
                flowOf(PhoneLink.Connected(nodeId = "phone-1", phoneName = "Pixel 9"))
            every { watchLinks.observe() } returns link

            viewModel().uiState.test {
                assertEquals(PhoneCard.SetUp("phone-1"), (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
                link.value = cloudLink()
                assertEquals(PhoneCard.None, (awaitItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `a watch linked to another phone asks for setup on the one in reach`() =
        runTest {
            every { phoneLinks.observe() } returns
                flowOf(PhoneLink.Connected(nodeId = "phone-2", phoneName = "Pixel 10"))
            every { watchLinks.observe() } returns flowOf(cloudLink())

            viewModel().uiState.test {
                assertEquals(PhoneCard.SetUp("phone-2"), (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `an unlinked watch almost out of space offers more space`() =
        runTest {
            val almostFull = MutableStateFlow(false)

            viewModel(storageAlmostFull = almostFull).uiState.test {
                assertEquals(PhoneCard.None, (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
                almostFull.value = true
                assertEquals(PhoneCard.MoreSpace, (awaitItem() as TodayUiState.Ready).phoneCard)
                almostFull.value = false
                assertEquals(PhoneCard.None, (awaitItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `a watch paired to a phone that can't run LogDate is not offered more space`() =
        runTest {
            every { phoneLinks.observe() } returns flowOf(PhoneLink.Unsupported)

            viewModel(storageAlmostFull = flowOf(true)).uiState.test {
                assertEquals(PhoneCard.None, (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `a linked watch almost out of space gets no card`() =
        runTest {
            every { watchLinks.observe() } returns
                flowOf(WatchLinkRecord(mode = LinkMode.PAIR, phoneNode = "phone-1", linkedAt = 1L))

            viewModel(storageAlmostFull = flowOf(true)).uiState.test {
                assertEquals(PhoneCard.None, (expectMostRecentItem() as TodayUiState.Ready).phoneCard)
            }
        }

    @Test
    fun `setup opens the Watch settings on the connected phone`() =
        runTest {
            every { phoneLinks.observe() } returns
                flowOf(PhoneLink.Connected(nodeId = "phone-1", phoneName = "Pixel 9"))
            every { watchLinks.observe() } returns flowOf(cloudLink().copy(stale = true))
            coEvery { phoneHandoff.open("studio.hypertext.logdate://settings/watch", "phone-1") } returns
                HandoffResult.SENT
            val viewModel = viewModel()

            viewModel.uiState.test {
                expectMostRecentItem()
                viewModel.setUpPhone()

                assertEquals(HandoffState.SENT, viewModel.handoff.value)
                coVerify(exactly = 1) { phoneHandoff.open("studio.hypertext.logdate://settings/watch", "phone-1") }
            }
        }

    @Test
    fun `a refused handoff is reported until dismissed`() =
        runTest {
            every { phoneLinks.observe() } returns
                flowOf(PhoneLink.Connected(nodeId = "phone-1", phoneName = "Pixel 9"))
            every { watchLinks.observe() } returns flowOf(cloudLink().copy(stale = true))
            coEvery { phoneHandoff.open(any(), "phone-1") } returns HandoffResult.FAILED
            val viewModel = viewModel()

            viewModel.uiState.test {
                expectMostRecentItem()
                viewModel.setUpPhone()
                assertEquals(HandoffState.FAILED, viewModel.handoff.value)

                viewModel.dismissHandoff()
                assertEquals(HandoffState.IDLE, viewModel.handoff.value)
            }
        }

    @Test
    fun `a storage failure under today keeps it loading, shows no error and starts no retry loop`() =
        runTest {
            var reads = 0
            every { notesRepository.observeNotesInRange(any(), any()) } answers {
                reads++
                flow { throw IOException("disk I/O error") }
            }

            viewModel().uiState.test {
                assertEquals(TodayUiState.Loading, awaitItem())
                expectNoEvents()
            }
            assertEquals(1, reads)
        }

    @Test
    fun `a phone, link, sync or activity lookup that fails never holds up today`() =
        runTest {
            every { phoneLinks.observe() } returns flow { throw IllegalStateException("Play services unavailable") }
            every { watchLinks.observe() } returns flow { throw IllegalStateException("secure storage unreadable") }

            viewModel().uiState.test {
                assertTrue(expectMostRecentItem() is TodayUiState.Ready)
            }
        }

    private fun cloudLink() =
        WatchLinkRecord(mode = LinkMode.CLOUD, phoneNode = "phone-1", linkedAt = 1L, accountId = "account-1")

    private fun viewModel(
        activity: ActivityPresenter? = null,
        storageAlmostFull: Flow<Boolean> = flowOf(false),
    ) = TodayViewModel(
        dayClock = dayClock,
        notesRepository = notesRepository,
        observeCampfire = observeCampfire,
        phoneLinks = phoneLinks,
        watchLinks = watchLinks,
        phoneHandoff = phoneHandoff,
        syncStatus = syncStatus,
        activity = activity,
        storageAlmostFull = storageAlmostFull,
    )

    private fun notesFor(
        day: TodayWindow,
        vararg notes: JournalNote,
    ) {
        every { notesRepository.observeNotesInRange(day.start, day.end) } returns flowOf(notes.toList())
    }

    private fun window(date: LocalDate) =
        TodayWindow(
            date = date,
            timeZone = zone,
            start = date.atStartOfDayIn(zone),
            end = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone),
        )

    private fun at(
        day: TodayWindow,
        hour: Int,
    ): Instant = LocalDateTime(day.date, LocalTime(hour, 0)).toInstant(zone)

    private fun text(
        content: String,
        at: Instant,
    ) = JournalNote.Text(creationTimestamp = at, lastUpdated = at, content = content)
}
