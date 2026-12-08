package app.logdate.client.watch

import app.logdate.client.sync.v2.link.PhoneLinkFailure
import app.logdate.feature.core.settings.ui.watch.DiscoveredWatch
import app.logdate.feature.core.settings.ui.watch.WatchConnectionState
import app.logdate.feature.core.settings.ui.watch.WatchLinkProblem
import app.logdate.feature.core.settings.ui.watch.WatchLinking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class WearAppConnectionTest {
    private val watch = WatchNodeSnapshot("watch-a", "Pixel Watch", true)
    private val discovered = listOf(DiscoveredWatch("watch-a", "Pixel Watch", isNearby = true, appInstalled = true))
    private val transport = WatchTransportSnapshot(listOf(watch), listOf(watch))

    @Test
    fun `reachable installed app still requires verified link`() {
        assertEquals(
            WatchConnectionState.NeedsAssociation("Pixel Watch", "watch-a", WatchLinking(), availableWatches = discovered),
            resolveWearAppConnection(transport, emptySet()),
        )
    }

    @Test
    fun `verified exact peer is connected without manufacturer CDM privileges`() {
        assertEquals(
            WatchConnectionState.Connected("Pixel Watch", "watch-a", discovered),
            resolveWearAppConnection(transport, setOf("watch-a")),
        )
    }

    @Test
    fun `another watch cannot satisfy selected peers link`() {
        assertEquals(
            WatchConnectionState.NeedsAssociation("Pixel Watch", "watch-a", WatchLinking(), availableWatches = discovered),
            resolveWearAppConnection(transport, setOf("watch-b")),
        )
    }

    @Test
    fun `a linked watch that misses one check stays linked and says LogDate isn't answering`() {
        val missingApp = WatchTransportSnapshot(connectedNodes = listOf(watch))
        assertEquals(
            WatchConnectionState.AppNotResponding(watchName = "Pixel Watch", nodeId = "watch-a", isNearby = true),
            resolveWearAppConnection(missingApp, setOf("watch-a")),
        )
    }

    @Test
    fun `a nearby watch is chosen over one reachable only through the cloud`() {
        val oldWatch = WatchNodeSnapshot("old-watch", "Google Pixel Watch", isNearby = false)
        val newWatch = WatchNodeSnapshot("new-watch", "Pixel Watch 4", isNearby = true)
        val state = resolveWearAppConnection(WatchTransportSnapshot(connectedNodes = listOf(oldWatch, newWatch)), emptySet())
        assertEquals("new-watch", state.nodeId)
    }

    @Test
    fun `with Bluetooth off an unlinked watch asks for Bluetooth instead of an install`() {
        val oldWatch = WatchNodeSnapshot("old-watch", "Google Pixel Watch", isNearby = false)
        assertEquals(
            WatchConnectionState.BluetoothOff,
            resolveWearAppConnection(WatchTransportSnapshot(connectedNodes = listOf(oldWatch), bluetoothEnabled = false), emptySet()),
        )
        assertEquals(
            WatchConnectionState.BluetoothOff,
            resolveWearAppConnection(WatchTransportSnapshot(bluetoothEnabled = false), emptySet()),
        )
    }

    @Test
    fun `with Bluetooth off a linked watch that works through the cloud stays connected`() {
        val cloudOnly = WatchNodeSnapshot("watch-a", "Pixel Watch", isNearby = false)
        val state =
            resolveWearAppConnection(
                WatchTransportSnapshot(listOf(cloudOnly), listOf(cloudOnly), bluetoothEnabled = false),
                setOf("watch-a"),
            )
        assertEquals("watch-a", (state as WatchConnectionState.Connected).nodeId)
    }

    @Test
    fun `verified disconnected watch remains known instead of returning to setup`() {
        val disconnected = WatchTransportSnapshot(appNodes = listOf(watch))
        assertEquals(
            WatchConnectionState.OutOfRange("Pixel Watch", "watch-a"),
            resolveWearAppConnection(disconnected, setOf("watch-a")),
        )
    }

    @Test
    fun `missing advertisement is not proof an app is absent`() {
        val unconfirmed = WatchTransportSnapshot(connectedNodes = listOf(watch))
        assertFalse(resolveWearAppConnection(unconfirmed, emptySet()) is WatchConnectionState.AppNotInstalled)
    }

    @Test
    fun `only failures the person can act on get their own explanation`() {
        assertEquals(WatchLinkProblem.ANOTHER_ACCOUNT, PhoneLinkFailure.WATCH_BOUND_TO_ANOTHER_ACCOUNT.toWatchLinkProblem())
        assertEquals(WatchLinkProblem.DEVICE_LIMIT, PhoneLinkFailure.DEVICE_LIMIT_REACHED.toWatchLinkProblem())
        assertEquals(WatchLinkProblem.SET_UP_AGAIN, PhoneLinkFailure.WATCH_KEY_CONFLICT.toWatchLinkProblem())
        assertEquals(WatchLinkProblem.SET_UP_AGAIN, PhoneLinkFailure.WATCH_INSTALL_FAILED.toWatchLinkProblem())
        assertEquals(WatchLinkProblem.RETRYING, PhoneLinkFailure.WATCH_UNREACHABLE.toWatchLinkProblem())
        assertEquals(WatchLinkProblem.RETRYING, PhoneLinkFailure.SIGNED_OUT.toWatchLinkProblem())
    }
}
