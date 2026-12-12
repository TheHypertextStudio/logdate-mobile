package app.logdate.wear.v2.firstrun

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.sync.datalayer.v2.LinkMode
import app.logdate.client.sync.peer.state.PeerLinkState
import app.logdate.wear.sync.v2.link.WatchLinkRecord
import app.logdate.wear.sync.v2.link.peerLinkState
import app.logdate.wear.v2.phone.HandoffResult
import app.logdate.wear.v2.phone.PhoneLink
import app.logdate.wear.v2.phone.isSettled
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The redesigned watch app's first run: Welcome, then the phone. Nothing here asks for a permission
 * or an account, and every step can be left with Not now.
 *
 * Looking for the phone ends within [LOOKUP_DEADLINE], in a step that says what to do. Linking ends
 * within [LINK_DEADLINE]. Bluetooth off and a missing LogDate move on by themselves once the phone
 * reports the change; a pending install gives up after [INSTALL_DEADLINE] and asks again.
 *
 * With [beginWithPhone] it skips Welcome and starts looking at once: that is how an unlinked watch links
 * later, from More space in Settings or the storage card on Today.
 */
class FirstRunViewModel(
    phone: Flow<PhoneLink>,
    private val link: Flow<WatchLinkRecord?>,
    private val openAppListing: suspend (nodeId: String) -> HandoffResult,
    private val store: FirstRunStore,
    beginWithPhone: Boolean = false,
) : ViewModel() {
    private val mutableState =
        MutableStateFlow(if (beginWithPhone) FirstRunState.Phone(PhoneStep.Looking) else FirstRunState.Welcome)
    val state: StateFlow<FirstRunState> = mutableState.asStateFlow()

    private val latestPhone: StateFlow<PhoneLink?> = phone.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private var work: Job? = null

    /** True while the Play listing is being opened, so a second tap doesn't open it again. */
    private var opening = false

    init {
        if (beginWithPhone) look()
    }

    /** Leaves Welcome and looks for the phone. */
    fun start() {
        if (mutableState.value != FirstRunState.Welcome) return
        look()
    }

    /** Looks for the phone and links again, after a step that failed. */
    fun retry() {
        val step = (mutableState.value as? FirstRunState.Phone)?.step ?: return
        if (step != PhoneStep.NotFound && step != PhoneStep.LinkFailed) return
        look()
    }

    /** Opens LogDate's Play listing on the phone, then waits for the install. */
    fun getApp() {
        val nodeId =
            when (val step = (mutableState.value as? FirstRunState.Phone)?.step) {
                is PhoneStep.GetApp -> step.nodeId
                is PhoneStep.GetAppFailed -> step.nodeId
                else -> return
            }
        if (opening) return
        work?.cancel()
        work =
            viewModelScope.launch {
                val seen = PhoneLink.AppMissing(nodeId)
                opening = true
                val result =
                    try {
                        openAppListing(nodeId)
                    } finally {
                        opening = false
                    }
                when (result) {
                    HandoffResult.SENT -> {
                        show(PhoneStep.Installing)
                        val next = awaitPhoneChange(seen, INSTALL_DEADLINE)
                        route(if (next == null) PhoneLink.AppMissing(nodeId) else lookUp())
                    }

                    HandoffResult.FAILED -> {
                        show(PhoneStep.GetAppFailed(nodeId))
                        awaitPhoneChange(seen)
                        route(lookUp())
                    }
                }
            }
    }

    /** Ends the first run from any step. It doesn't come back once ended. */
    fun finish() {
        if (mutableState.value == FirstRunState.Finished) return
        work?.cancel()
        store.markComplete()
        mutableState.value = FirstRunState.Finished
    }

    private fun look() {
        work?.cancel()
        work = viewModelScope.launch { route(lookUp()) }
    }

    /**
     * The phone's answer for a fresh look. A held answer that already means something (a phone in reach,
     * a missing app, Bluetooth off) is used at once. Any other held answer is stale until the phone
     * reports something new, so the look waits for that change within [LOOKUP_DEADLINE].
     */
    private suspend fun lookUp(): PhoneLink? {
        show(PhoneStep.Looking)
        val held = latestPhone.value
        if (held.isFinal()) return held
        return withTimeoutOrNull(LOOKUP_DEADLINE) { latestPhone.filterNotNull().first { it.isSettled() && it != held } }
    }

    private suspend fun route(phone: PhoneLink?) {
        when (phone) {
            is PhoneLink.Connected -> {
                linkWith(phone.nodeId)
            }

            is PhoneLink.AppMissing -> {
                show(PhoneStep.GetApp(phone.nodeId))
                route(awaitPhoneChange(phone))
            }

            PhoneLink.Unsupported -> {
                show(PhoneStep.Unsupported)
            }

            PhoneLink.BluetoothOff -> {
                show(PhoneStep.BluetoothOff)
                awaitPhoneChange(PhoneLink.BluetoothOff)
                route(lookUp())
            }

            else -> {
                show(PhoneStep.NotFound)
            }
        }
    }

    /**
     * The next phone state that is settled and differs from [seen], or null once [deadline] passes.
     * Without a deadline it waits for as long as the step is up.
     */
    private suspend fun awaitPhoneChange(
        seen: PhoneLink?,
        deadline: Duration? = null,
    ): PhoneLink? {
        val change: suspend () -> PhoneLink = { latestPhone.filterNotNull().first { it.isSettled() && it != seen } }
        return if (deadline == null) change() else withTimeoutOrNull(deadline) { change() }
    }

    private suspend fun linkWith(nodeId: String) {
        show(PhoneStep.Linking)
        val record = withTimeoutOrNull(LINK_DEADLINE) { link.first { it.isLinkedWith(nodeId) } }
        if (record == null) {
            show(PhoneStep.LinkFailed)
        } else {
            show(PhoneStep.Linked(returning = record.isAccount()))
        }
    }

    private fun show(step: PhoneStep) {
        if (mutableState.value == FirstRunState.Finished) return
        mutableState.value = FirstRunState.Phone(step)
    }

    companion object {
        /** How long the watch looks for its phone before saying it can't reach it. */
        val LOOKUP_DEADLINE = 5.seconds

        /** How long the phone has to link this watch; the phone's own setup gives up at the same time. */
        val LINK_DEADLINE = 15.seconds

        /** How long a Play install may take before the step asks the person to open the listing again. */
        val INSTALL_DEADLINE = 2.minutes
    }
}

/** Answers that need no more waiting: a phone in reach, a missing app, Bluetooth off, or an iPhone. */
private fun PhoneLink?.isFinal(): Boolean =
    this is PhoneLink.Connected || this is PhoneLink.AppMissing || this == PhoneLink.BluetoothOff ||
        this == PhoneLink.Unsupported

private fun WatchLinkRecord?.isLinkedWith(nodeId: String): Boolean =
    this != null && phoneNode == nodeId &&
        peerLinkState().let { it == PeerLinkState.PAIRED || it == PeerLinkState.LINKED }

private fun WatchLinkRecord?.isAccount(): Boolean = this != null && mode == LinkMode.CLOUD && !installing
