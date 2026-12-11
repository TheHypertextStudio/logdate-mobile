package app.logdate.wear.v2.firstrun

import app.logdate.client.sync.datalayer.v2.LinkMode
import app.logdate.wear.sync.v2.link.WatchLinkRecord
import app.logdate.wear.v2.phone.HandoffResult
import app.logdate.wear.v2.phone.PhoneLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FirstRunViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeStore : FirstRunStore {
        var complete = false

        override fun isComplete(): Boolean = complete

        override fun markComplete() {
            complete = true
        }
    }

    private fun pairRecord(nodeId: String) = WatchLinkRecord(mode = LinkMode.PAIR, phoneNode = nodeId, linkedAt = 0L)

    @Test
    fun `a phone that never settles ends in phone not found`() =
        runTest(dispatcher) {
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.AppUnknown("n1")),
                    link = MutableStateFlow(null),
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                )
            vm.start()
            advanceUntilIdle()
            assertEquals(FirstRunState.Phone(PhoneStep.NotFound), vm.state.value)
        }

    @Test
    fun `a connected phone links and reports the link`() =
        runTest(dispatcher) {
            val link = MutableStateFlow<WatchLinkRecord?>(null)
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.Connected("n1", "Pixel")),
                    link = link,
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                )
            vm.start()
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.Linking), vm.state.value)
            link.value = pairRecord("n1")
            advanceUntilIdle()
            assertEquals(FirstRunState.Phone(PhoneStep.Linked(returning = false)), vm.state.value)
        }

    @Test
    fun `linking later skips Welcome and starts looking at once`() =
        runTest(dispatcher) {
            val link = MutableStateFlow<WatchLinkRecord?>(null)
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.Connected("n1", "Pixel")),
                    link = link,
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                    beginWithPhone = true,
                )
            assertTrue(vm.state.value is FirstRunState.Phone)
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.Linking), vm.state.value)
            link.value = pairRecord("n1")
            advanceUntilIdle()
            assertEquals(FirstRunState.Phone(PhoneStep.Linked(returning = false)), vm.state.value)
        }

    @Test
    fun `a link that never arrives ends in link failed`() =
        runTest(dispatcher) {
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.Connected("n1", "Pixel")),
                    link = MutableStateFlow(null),
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                )
            vm.start()
            advanceUntilIdle()
            assertEquals(FirstRunState.Phone(PhoneStep.LinkFailed), vm.state.value)
        }

    @Test
    fun `a phone without LogDate asks for the app`() =
        runTest(dispatcher) {
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.AppMissing("n1")),
                    link = MutableStateFlow(null),
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                )
            vm.start()
            advanceUntilIdle()
            assertEquals(FirstRunState.Phone(PhoneStep.GetApp("n1")), vm.state.value)
        }

    @Test
    fun `a pending install gives up after its deadline and asks again`() =
        runTest(dispatcher) {
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.AppMissing("n1")),
                    link = MutableStateFlow(null),
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                )
            vm.start()
            advanceUntilIdle()
            vm.getApp()
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.Installing), vm.state.value)
            advanceUntilIdle()
            assertEquals(FirstRunState.Phone(PhoneStep.GetApp("n1")), vm.state.value)
        }

    @Test
    fun `a failed Play listing says so and can be tried again`() =
        runTest(dispatcher) {
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.AppMissing("n1")),
                    link = MutableStateFlow(null),
                    openAppListing = { HandoffResult.FAILED },
                    store = FakeStore(),
                )
            vm.start()
            advanceUntilIdle()
            vm.getApp()
            advanceUntilIdle()
            assertEquals(FirstRunState.Phone(PhoneStep.GetAppFailed("n1")), vm.state.value)
        }

    @Test
    fun `Bluetooth coming back on moves the first run on by itself`() =
        runTest(dispatcher) {
            val phone = MutableStateFlow<PhoneLink>(PhoneLink.BluetoothOff)
            val link = MutableStateFlow<WatchLinkRecord?>(null)
            val vm =
                FirstRunViewModel(
                    phone = phone,
                    link = link,
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                )
            vm.start()
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.BluetoothOff), vm.state.value)
            phone.value = PhoneLink.AppUnknown("n1")
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.BluetoothOff), vm.state.value)
            phone.value = PhoneLink.Connected("n1", "Pixel")
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.Linking), vm.state.value)
        }

    @Test
    fun `finishing from any step keeps the first run from showing again`() =
        runTest(dispatcher) {
            val store = FakeStore()
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.AppMissing("n1")),
                    link = MutableStateFlow(null),
                    openAppListing = { HandoffResult.SENT },
                    store = store,
                )
            vm.start()
            advanceUntilIdle()
            vm.finish()
            assertEquals(FirstRunState.Finished, vm.state.value)
            assertTrue(store.complete)
        }

    @Test
    fun `a held NotConnected reading is checked again before the phone is called unreachable`() =
        runTest(dispatcher) {
            val vm =
                FirstRunViewModel(
                    phone = MutableStateFlow(PhoneLink.NotConnected),
                    link = MutableStateFlow(null),
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                )
            vm.start()
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.Looking), vm.state.value)
            advanceUntilIdle()
            assertEquals(FirstRunState.Phone(PhoneStep.NotFound), vm.state.value)
        }

    @Test
    fun `Bluetooth coming back on looks again before it gives up`() =
        runTest(dispatcher) {
            val phone = MutableStateFlow<PhoneLink>(PhoneLink.BluetoothOff)
            val vm =
                FirstRunViewModel(
                    phone = phone,
                    link = MutableStateFlow(null),
                    openAppListing = { HandoffResult.SENT },
                    store = FakeStore(),
                )
            vm.start()
            runCurrent()
            phone.value = PhoneLink.NotConnected
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.Looking), vm.state.value)
            phone.value = PhoneLink.Connected("n1", "Pixel")
            runCurrent()
            assertEquals(FirstRunState.Phone(PhoneStep.Linking), vm.state.value)
        }
}
