package app.logdate.wear.v2.phone

import androidx.wear.phone.interactions.PhoneTypeHelper
import app.logdate.wear.sync.WearDataLayerClient
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.NodeClient
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Where the watch stands with the phone it is paired with. */
sealed interface PhoneLink {
    /** A phone running LogDate is in reach. */
    data class Connected(
        val nodeId: String,
        val phoneName: String,
    ) : PhoneLink

    /** No phone running LogDate is in reach, or the watch cannot tell. */
    data object NotConnected : PhoneLink

    /** Discovery has not completed or could not be read; installation is unknown. */
    data object Unknown : PhoneLink

    /** A phone is connected but doesn't advertise LogDate yet; one lookup can't tell a missing app from a slow one. */
    data class AppUnknown(
        val nodeId: String,
    ) : PhoneLink

    /** The nearby phone runs Android and has gone without LogDate for [PhoneLinkRepository.ABSENCE_CONFIRMATION]. */
    data class AppMissing(
        val nodeId: String,
    ) : PhoneLink

    /** The paired phone is an iPhone, which LogDate does not run on. */
    data object Unsupported : PhoneLink

    /** No phone with LogDate is in reach and the watch's Bluetooth is off, so turning it on is the next step. */
    data object BluetoothOff : PhoneLink
}

/**
 * Follows [PhoneLink] without polling: Play services announces each change to the phone's
 * [WearDataLayerClient.PHONE_CAPABILITY], and the link is looked up again on each one.
 * [phoneType] is `PhoneTypeHelper.getPhoneDeviceType(context)` outside tests.
 *
 * Every call to Play services is bounded by [LOOKUP_TIMEOUT], so a stalled Play services reports the
 * phone as not connected instead of holding back the screens that show the link.
 *
 * A nearby Android phone that advertises no LogDate install, reachable or not, is reported as
 * [PhoneLink.AppMissing] only once it has stayed that way for [ABSENCE_CONFIRMATION]; until then it
 * is [PhoneLink.AppUnknown], so a capability that is still propagating never reads as a missing app.
 * [bluetoothEnabled] is null when the watch can't tell.
 */
class PhoneLinkRepository(
    private val capabilityClient: CapabilityClient,
    private val nodeClient: NodeClient,
    private val phoneType: () -> Int,
    private val ioDispatcher: CoroutineDispatcher,
    private val bluetoothEnabled: () -> Boolean? = { null },
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val lookups = Mutex()

    /** The nearby phone last seen without LogDate, and when that was first seen. */
    private var absence: Pair<String, TimeMark>? = null

    /** When the last lookup that could confirm an absence ran; a wait is restarted after a long silence. */
    private var lastLookup: TimeMark? = null

    fun observe(): Flow<PhoneLink> =
        callbackFlow {
            send(current())
            val listener = CapabilityClient.OnCapabilityChangedListener { launch { send(current()) } }
            // A change between the first lookup and the listener is caught by looking up once more.
            if (startListening(listener)) send(current())
            val refresh =
                launch {
                    while (isActive) {
                        delay(3_000)
                        send(current())
                    }
                }
            awaitClose {
                refresh.cancel()
                // A listener Play services added after the wait timed out is removed too.
                capabilityClient.removeListener(listener, WearDataLayerClient.PHONE_CAPABILITY)
            }
        }.distinctUntilChanged()

    suspend fun current(): PhoneLink =
        lookups.withLock {
            try {
                withTimeoutOrNull(LOOKUP_TIMEOUT) { withContext(ioDispatcher) { lookUp() } }
                    ?: unknownAfterMiss(
                        "Play services didn't answer the phone lookup in time; reporting it as not connected",
                    )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Couldn't look up the paired phone; reporting it as not connected", e)
                unknownAfterMiss(null)
            }
        }

    /** A lookup that failed says nothing about the app, so any wait for it starts over. */
    private fun unknownAfterMiss(message: String?): PhoneLink {
        absence = null
        lastLookup = null
        message?.let(Napier::w)
        return PhoneLink.Unknown
    }

    private suspend fun lookUp(): PhoneLink {
        val link = resolve()
        if (link !is PhoneLink.AppUnknown && link !is PhoneLink.AppMissing) absence = null
        return link
    }

    private suspend fun resolve(): PhoneLink {
        val type = phoneType()
        if (type == PhoneTypeHelper.DEVICE_TYPE_IOS) return PhoneLink.Unsupported
        val withLogDate =
            capabilityClient
                .getCapability(WearDataLayerClient.PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                .await()
                .nodes
        val phone = withLogDate.firstOrNull(Node::isNearby) ?: withLogDate.firstOrNull()
        if (phone != null) return PhoneLink.Connected(nodeId = phone.id, phoneName = phone.displayName)
        if (bluetoothEnabled() == false) return PhoneLink.BluetoothOff
        val connected = nodeClient.connectedNodes.await()
        val paired = connected.firstOrNull(Node::isNearby) ?: connected.firstOrNull() ?: return PhoneLink.NotConnected
        if (type != PhoneTypeHelper.DEVICE_TYPE_ANDROID) return PhoneLink.NotConnected
        if (!paired.isNearby || advertisesLogDate(paired.id)) {
            absence = null
            return PhoneLink.AppUnknown(nodeId = paired.id)
        }
        return if (absenceConfirmed(paired.id)) {
            PhoneLink.AppMissing(nodeId = paired.id)
        } else {
            PhoneLink
                .AppUnknown(nodeId = paired.id)
        }
    }

    /** Whether [nodeId] advertises LogDate at all, even while it can't be reached. */
    private suspend fun advertisesLogDate(nodeId: String): Boolean =
        capabilityClient
            .getCapability(WearDataLayerClient.PHONE_CAPABILITY, CapabilityClient.FILTER_ALL)
            .await()
            .nodes
            .any { it.id == nodeId }

    /** Records that [nodeId] lacks LogDate and says whether it has for long enough to trust. */
    private fun absenceConfirmed(nodeId: String): Boolean {
        val gap = lastLookup?.elapsedNow()
        lastLookup = timeSource.markNow()
        val kept = absence?.takeIf { it.first == nodeId && (gap == null || gap <= ABSENCE_GAP) }
        val seen = kept ?: (nodeId to timeSource.markNow()).also { absence = it }
        return seen.second.elapsedNow() >= ABSENCE_CONFIRMATION
    }

    private suspend fun startListening(listener: CapabilityClient.OnCapabilityChangedListener): Boolean =
        try {
            withTimeoutOrNull(LOOKUP_TIMEOUT) {
                capabilityClient.addListener(listener, WearDataLayerClient.PHONE_CAPABILITY).await()
                true
            }
                ?: false.also {
                    Napier
                        .w(
                            "Play services didn't add the phone listener in time; the phone link is reported as of now only",
                        )
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Couldn't follow the phone's LogDate install; the phone link is reported as of now only", e)
            false
        }

    companion object {
        /** How long a Play services call may take before the phone counts as not connected. */
        private val LOOKUP_TIMEOUT = 5.seconds

        /** How long a nearby phone must go without LogDate before the watch says the app is missing. */
        val ABSENCE_CONFIRMATION = 3.seconds

        /** A longer silence than this between lookups restarts the wait, so an old lookup never counts toward a new one. */
        private val ABSENCE_GAP = 10.seconds
    }
}

/**
 * Whether this is an answer the watch can act on. [PhoneLink.AppUnknown] and [PhoneLink.Unknown] are
 * not: the first one can't yet tell a missing app from a slow one, and the second means the lookup failed.
 */
fun PhoneLink.isSettled(): Boolean = this != PhoneLink.Unknown && this !is PhoneLink.AppUnknown
