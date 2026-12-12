@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.ui.watch.v2

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WatchOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.core.settings.ui.watch.DiscoveredWatch
import app.logdate.feature.core.settings.ui.watch.WatchIssue
import app.logdate.feature.core.settings.ui.watch.WatchLinkProblem
import app.logdate.feature.core.settings.ui.watch.WatchRequestFailure
import app.logdate.feature.core.settings.ui.watch.WatchSetupStep
import app.logdate.feature.core.settings.ui.watch.WatchStatus
import app.logdate.feature.core.settings.ui.watch.WatchSystemSetupButton
import app.logdate.feature.core.settings.ui.watch.WatchSystemSetupStyle
import app.logdate.feature.core.settings.ui.watch.messageResource
import app.logdate.feature.core.settings.ui.watch.watchLinkingCopy
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.applyScreenStyles
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepSecondaryButton
import app.logdate.ui.theme.Spacing
import app.logdate.ui.watch.WatchSetupProvider
import app.logdate.ui.watch.rememberBluetoothSettingsLauncher
import app.logdate.ui.watch.rememberWatchSetupLauncher
import kotlinx.coroutines.delay
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_association_pending
import logdate.client.feature.core.generated.resources.watch_association_pending_description
import logdate.client.feature.core.generated.resources.watch_change_watch
import logdate.client.feature.core.generated.resources.watch_handoff_retry
import logdate.client.feature.core.generated.resources.watch_request_failed_no_watch_title
import logdate.client.feature.core.generated.resources.watch_setup_associate_action
import logdate.client.feature.core.generated.resources.watch_setup_associate_description
import logdate.client.feature.core.generated.resources.watch_setup_complete_action
import logdate.client.feature.core.generated.resources.watch_setup_complete_description
import logdate.client.feature.core.generated.resources.watch_setup_device_connected
import logdate.client.feature.core.generated.resources.watch_setup_device_installed_tag
import logdate.client.feature.core.generated.resources.watch_setup_device_nearby
import logdate.client.feature.core.generated.resources.watch_setup_device_out_of_range
import logdate.client.feature.core.generated.resources.watch_setup_device_ready_to_install_tag
import logdate.client.feature.core.generated.resources.watch_setup_install_action
import logdate.client.feature.core.generated.resources.watch_setup_install_description
import logdate.client.feature.core.generated.resources.watch_setup_install_sent_description
import logdate.client.feature.core.generated.resources.watch_setup_open_action
import logdate.client.feature.core.generated.resources.watch_setup_open_description
import logdate.client.feature.core.generated.resources.watch_setup_opening_description
import logdate.client.feature.core.generated.resources.watch_setup_pair_description
import logdate.client.feature.core.generated.resources.watch_setup_pair_title
import logdate.client.feature.core.generated.resources.watch_setup_send_again
import logdate.client.feature.core.generated.resources.watch_setup_send_install_again
import logdate.client.feature.core.generated.resources.watch_setup_send_update_again
import logdate.client.feature.core.generated.resources.watch_setup_start_action
import logdate.client.feature.core.generated.resources.watch_setup_troubleshoot_action
import logdate.client.feature.core.generated.resources.watch_setup_update_phone_action
import logdate.client.feature.core.generated.resources.watch_setup_update_phone_description
import logdate.client.feature.core.generated.resources.watch_setup_update_phone_versions_description
import logdate.client.feature.core.generated.resources.watch_setup_update_sent_description
import logdate.client.feature.core.generated.resources.watch_setup_update_watch_action
import logdate.client.feature.core.generated.resources.watch_setup_update_watch_description
import logdate.client.feature.core.generated.resources.watch_setup_update_watch_versions_description
import logdate.client.feature.core.generated.resources.watch_step_another_account_title
import logdate.client.feature.core.generated.resources.watch_step_bluetooth_action
import logdate.client.feature.core.generated.resources.watch_step_bluetooth_description
import logdate.client.feature.core.generated.resources.watch_step_bluetooth_title
import logdate.client.feature.core.generated.resources.watch_step_cant_connect_description
import logdate.client.feature.core.generated.resources.watch_step_cant_connect_title
import logdate.client.feature.core.generated.resources.watch_step_complete_title
import logdate.client.feature.core.generated.resources.watch_step_connect_title
import logdate.client.feature.core.generated.resources.watch_step_connecting_title
import logdate.client.feature.core.generated.resources.watch_step_device_limit_title
import logdate.client.feature.core.generated.resources.watch_step_find_description
import logdate.client.feature.core.generated.resources.watch_step_find_not_nearby
import logdate.client.feature.core.generated.resources.watch_step_find_title
import logdate.client.feature.core.generated.resources.watch_step_install_sent_title
import logdate.client.feature.core.generated.resources.watch_step_install_title
import logdate.client.feature.core.generated.resources.watch_step_open_title
import logdate.client.feature.core.generated.resources.watch_step_opening_title
import logdate.client.feature.core.generated.resources.watch_step_pair_new
import logdate.client.feature.core.generated.resources.watch_step_removed_title
import logdate.client.feature.core.generated.resources.watch_step_request_installed_title
import logdate.client.feature.core.generated.resources.watch_step_request_no_response_title
import logdate.client.feature.core.generated.resources.watch_step_request_not_installed_title
import logdate.client.feature.core.generated.resources.watch_step_request_open_failed_title
import logdate.client.feature.core.generated.resources.watch_step_request_unknown_title
import logdate.client.feature.core.generated.resources.watch_step_set_up_again_title
import logdate.client.feature.core.generated.resources.watch_step_unavailable_title
import logdate.client.feature.core.generated.resources.watch_step_unsupported_title
import logdate.client.feature.core.generated.resources.watch_step_update_phone_title
import logdate.client.feature.core.generated.resources.watch_step_update_sent_title
import logdate.client.feature.core.generated.resources.watch_step_update_watch_title
import logdate.client.feature.core.generated.resources.watch_step_use_watch
import logdate.client.feature.core.generated.resources.watch_unknown_description
import logdate.client.ui.generated.resources.common_back
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** The colour family a problem or quiet step is drawn in, so its kind reads before any text does. */
internal enum class WatchSetupTone { PROBLEM, QUIET }

internal enum class WatchSetupVisualStep {
    LOADING,
    UNSUPPORTED,
    NO_WATCH,
    BLUETOOTH_OFF,
    FIND_WATCH,
    DISCOVERY_UNAVAILABLE,
    OPEN_WATCH,
    OPENING_WATCH,
    PAIR_PHONE,
    CONFIRM_PHONE,
    NOT_INSTALLED,
    INSTALL_SENT,
    UPDATE_WATCH,
    UPDATE_SENT,
    UPDATE_PHONE,
    REQUEST_FAILED,
    LINKING,
    COMPLETE,
}

internal data class SetupStepProgress(
    val current: Int,
    val total: Int,
    val previousFraction: Float? = null,
) {
    val fraction: Float get() = (current.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

internal data class WatchSetupProgressContext(
    val sawPairing: Boolean = false,
    val sawAppStep: Boolean = false,
)

/** How long a connection may run while the person watches before the step says it failed and why. */
internal const val WATCH_LINK_DEADLINE_MS = 15_000L

/** One setup step together with what it was shown for, so a step on its way out keeps rendering its own state. */
private data class WatchSetupFrame(
    val step: WatchSetupVisualStep,
    val status: WatchStatus?,
    val failure: WatchRequestFailure?,
    val progressContext: WatchSetupProgressContext,
)

private fun WatchSetupVisualStep.isPairingStep(): Boolean =
    this == WatchSetupVisualStep.PAIR_PHONE || this == WatchSetupVisualStep.CONFIRM_PHONE

private fun WatchSetupVisualStep.isAppPromptStep(): Boolean =
    this == WatchSetupVisualStep.OPEN_WATCH ||
        this == WatchSetupVisualStep.NOT_INSTALLED ||
        this == WatchSetupVisualStep.UPDATE_WATCH ||
        this == WatchSetupVisualStep.UPDATE_PHONE ||
        this == WatchSetupVisualStep.REQUEST_FAILED

private fun WatchSetupVisualStep.isAppSentStep(): Boolean =
    this == WatchSetupVisualStep.OPENING_WATCH ||
        this == WatchSetupVisualStep.INSTALL_SENT ||
        this == WatchSetupVisualStep.UPDATE_SENT

private fun WatchSetupVisualStep.isAppStep(): Boolean = isAppPromptStep() || isAppSentStep()

internal fun resolveWatchSetupProgress(
    step: WatchSetupVisualStep,
    status: WatchStatus?,
    context: WatchSetupProgressContext = WatchSetupProgressContext(),
): SetupStepProgress? {
    if (step == WatchSetupVisualStep.LOADING ||
        step == WatchSetupVisualStep.UNSUPPORTED ||
        step == WatchSetupVisualStep.NO_WATCH ||
        step == WatchSetupVisualStep.BLUETOOTH_OFF ||
        step == WatchSetupVisualStep.DISCOVERY_UNAVAILABLE
    ) {
        return null
    }
    if (step == WatchSetupVisualStep.REQUEST_FAILED && !status.hasFailedStepProgressContext()) {
        return null
    }
    val hasPairing = context.sawPairing || step.isPairingStep()
    val hasAppStep = context.sawAppStep || step.isAppStep()
    return if (hasPairing) resolvePairingProgress(step, hasAppStep) else resolveAppProgress(step)
}

private fun WatchStatus?.hasFailedStepProgressContext(): Boolean =
    this is WatchStatus.NotInstalled ||
        (this is WatchStatus.Unknown && nodeId != null) ||
        this is WatchStatus.NeedsAttention

/** Every setup starts on Find your watch, so it is always step 1. */
private fun resolveAppProgress(step: WatchSetupVisualStep): SetupStepProgress? =
    when {
        step == WatchSetupVisualStep.FIND_WATCH -> SetupStepProgress(1, 5)
        step.isAppPromptStep() -> SetupStepProgress(2, 5)
        step.isAppSentStep() -> SetupStepProgress(3, 5)
        step == WatchSetupVisualStep.LINKING -> SetupStepProgress(4, 5)
        step == WatchSetupVisualStep.COMPLETE -> SetupStepProgress(5, 5)
        else -> null
    }

private fun resolvePairingProgress(
    step: WatchSetupVisualStep,
    hasAppStep: Boolean,
): SetupStepProgress? =
    when {
        step == WatchSetupVisualStep.FIND_WATCH -> SetupStepProgress(1, 5)
        step == WatchSetupVisualStep.PAIR_PHONE -> SetupStepProgress(2, 7)
        step == WatchSetupVisualStep.CONFIRM_PHONE -> SetupStepProgress(3, 7)
        step.isAppPromptStep() -> SetupStepProgress(4, 7)
        step.isAppSentStep() -> SetupStepProgress(5, 7)
        step == WatchSetupVisualStep.LINKING -> if (hasAppStep) SetupStepProgress(6, 7) else SetupStepProgress(4, 5)
        step == WatchSetupVisualStep.COMPLETE -> if (hasAppStep) SetupStepProgress(7, 7) else SetupStepProgress(5, 5)
        else -> null
    }

/**
 * First use walks the user through one real device and one clear step at a time, with each step's
 * title in the collapsing Material 3 top bar instead of duplicate page titles.
 */
@Composable
internal fun WatchSetupContent(
    status: WatchStatus?,
    requestFailure: WatchRequestFailure?,
    installRequestSent: Boolean,
    onBack: () -> Unit,
    onAssociate: () -> Unit,
    onInstall: () -> Unit,
    setupLauncher: ((WatchSetupProvider) -> Boolean)?,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onConfirmMissing: (String) -> Unit = {},
    onOpenOnWatch: (() -> Unit)? = null,
    onSelectWatch: (String) -> Unit = {},
    onDiagnostics: (() -> Unit)? = null,
    onCompleteDone: (() -> Unit)? = null,
    onUpdateOnWatch: () -> Unit = onInstall,
    onUpdateOnPhone: (() -> Unit)? = null,
    onClearRequestFailure: () -> Unit = {},
    onClearInstallRequestSent: () -> Unit = {},
    sendingRequest: Boolean = false,
    changingWatch: Boolean = false,
    keptWatchNodeId: String? = null,
    onKeepWatch: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val availableWatches = status.findCandidates()
    var confirmedWatchNodeId by rememberSaveable { mutableStateOf<String?>(null) }
    // The person confirms which watch this is before anything else happens, and again whenever it goes away.
    val watchChoiceConfirmed =
        confirmedWatchNodeId != null && availableWatches.any { it.nodeId == confirmedWatchNodeId }
    var openSentConfirmed by rememberSaveable(status?.nodeId) { mutableStateOf(false) }
    var awaitingOpenResult by remember(status?.nodeId) { mutableStateOf(false) }
    var installSentConfirmed by rememberSaveable(status?.nodeId) { mutableStateOf(false) }
    var awaitingInstallResult by remember(status?.nodeId) { mutableStateOf(false) }
    var failureDismissed by remember(requestFailure) { mutableStateOf(false) }
    var sawPairing by rememberSaveable(status?.nodeId) { mutableStateOf(false) }
    var sawAppStep by rememberSaveable(status?.nodeId) { mutableStateOf(false) }
    var lastProgressFraction by remember { mutableStateOf<Float?>(null) }
    val prepareAction = {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        failureDismissed = false
        onClearRequestFailure()
    }
    LaunchedEffect(requestFailure) {
        if (requestFailure != null) {
            openSentConfirmed = false
            awaitingOpenResult = false
            installSentConfirmed = false
            awaitingInstallResult = false
        }
    }
    LaunchedEffect(awaitingOpenResult, sendingRequest, requestFailure) {
        if (requestFailure != null) {
            awaitingOpenResult = false
            openSentConfirmed = false
        } else if (awaitingOpenResult && !sendingRequest) {
            openSentConfirmed = true
            awaitingOpenResult = false
        }
    }
    LaunchedEffect(awaitingInstallResult, sendingRequest, requestFailure) {
        if (requestFailure != null) {
            awaitingInstallResult = false
            installSentConfirmed = false
        } else if (awaitingInstallResult && !sendingRequest) {
            installSentConfirmed = true
            awaitingInstallResult = false
        }
    }
    val activeFailure = requestFailure.takeUnless { failureDismissed }
    val effectiveOpenSent = openSentConfirmed
    val effectiveInstallSent = installSentConfirmed || (installRequestSent && !sendingRequest)
    val choosesWatch = status.needsWatchChoice(changingWatch) && availableWatches.isNotEmpty()
    val needsFind = choosesWatch && !watchChoiceConfirmed

    val visualStep =
        when {
            needsFind -> {
                WatchSetupVisualStep.FIND_WATCH
            }

            else -> {
                when (status) {
                    null -> {
                        WatchSetupVisualStep.LOADING
                    }

                    WatchStatus.Unsupported -> {
                        WatchSetupVisualStep.UNSUPPORTED
                    }

                    WatchStatus.NoWatch -> {
                        WatchSetupVisualStep.NO_WATCH
                    }

                    WatchStatus.BluetoothOff -> {
                        WatchSetupVisualStep.BLUETOOTH_OFF
                    }

                    is WatchStatus.Unknown -> {
                        when {
                            status.nodeId == null && activeFailure == null -> {
                                WatchSetupVisualStep.DISCOVERY_UNAVAILABLE
                            }

                            activeFailure != null -> {
                                WatchSetupVisualStep.REQUEST_FAILED
                            }

                            effectiveOpenSent && status.nodeId != null -> {
                                WatchSetupVisualStep.OPENING_WATCH
                            }

                            effectiveInstallSent && status.nodeId != null -> {
                                WatchSetupVisualStep.INSTALL_SENT
                            }

                            !status.knownInstalled && status.nodeId != null -> {
                                WatchSetupVisualStep.NOT_INSTALLED
                            }

                            else -> {
                                WatchSetupVisualStep.OPEN_WATCH
                            }
                        }
                    }

                    is WatchStatus.SettingUp -> {
                        when (status.step) {
                            is WatchSetupStep.PairWithPhone -> WatchSetupVisualStep.PAIR_PHONE
                            is WatchSetupStep.ConfirmOnPhone -> WatchSetupVisualStep.CONFIRM_PHONE
                            is WatchSetupStep.Linking -> WatchSetupVisualStep.LINKING
                        }
                    }

                    is WatchStatus.NotInstalled -> {
                        when {
                            activeFailure != null -> WatchSetupVisualStep.REQUEST_FAILED
                            effectiveInstallSent -> WatchSetupVisualStep.INSTALL_SENT
                            else -> WatchSetupVisualStep.NOT_INSTALLED
                        }
                    }

                    is WatchStatus.Ready -> {
                        WatchSetupVisualStep.COMPLETE
                    }

                    is WatchStatus.NeedsAttention -> {
                        when (status.issue) {
                            is WatchIssue.WatchUpdateRequired -> {
                                when {
                                    activeFailure != null -> WatchSetupVisualStep.REQUEST_FAILED
                                    effectiveInstallSent -> WatchSetupVisualStep.UPDATE_SENT
                                    else -> WatchSetupVisualStep.UPDATE_WATCH
                                }
                            }

                            is WatchIssue.PhoneUpdateRequired -> {
                                WatchSetupVisualStep.UPDATE_PHONE
                            }

                            else -> {
                                WatchSetupVisualStep.LINKING
                            }
                        }
                    }
                }
            }
        }

    val canReturnToFind =
        watchChoiceConfirmed &&
            choosesWatch &&
            visualStep != WatchSetupVisualStep.FIND_WATCH &&
            visualStep != WatchSetupVisualStep.COMPLETE
    val canStepBack =
        activeFailure != null ||
            effectiveOpenSent ||
            awaitingOpenResult ||
            effectiveInstallSent ||
            awaitingInstallResult ||
            canReturnToFind ||
            changingWatch

    // Back always walks back one step: a sent request to the step that sent it, any step to Find your watch,
    // and Find your watch out of setup (or, when changing watches, back to the watch the person already has).
    val stepBack: () -> Unit = {
        when {
            activeFailure != null -> {
                failureDismissed = true
                onClearRequestFailure()
            }

            effectiveOpenSent || awaitingOpenResult -> {
                openSentConfirmed = false
                awaitingOpenResult = false
            }

            effectiveInstallSent || awaitingInstallResult -> {
                installSentConfirmed = false
                awaitingInstallResult = false
                onClearInstallRequestSent()
            }

            canReturnToFind -> {
                confirmedWatchNodeId = null
            }

            changingWatch -> {
                onKeepWatch()
            }

            else -> {
                onBack()
            }
        }
    }
    PlatformBackHandler(enabled = canStepBack, onBack = stepBack)
    val progressContext =
        WatchSetupProgressContext(
            sawPairing = sawPairing,
            sawAppStep = sawAppStep,
        )
    val currentProgress = resolveWatchSetupProgress(visualStep, status, progressContext)
    LaunchedEffect(visualStep, availableWatches.size, currentProgress?.fraction) {
        if (visualStep.isPairingStep()) {
            sawPairing = true
        }
        if (visualStep.isAppStep()) {
            sawAppStep = true
        }
        lastProgressFraction = currentProgress?.fraction
        if (visualStep == WatchSetupVisualStep.COMPLETE) {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }

    val switchAction: (() -> Unit)? =
        if (watchChoiceConfirmed) {
            { confirmedWatchNodeId = null }
        } else {
            null
        }

    // The outgoing step keeps the status it was shown for, so it fades out whole instead of going blank.
    ContentSwap(
        targetState = WatchSetupFrame(visualStep, status, activeFailure, progressContext),
        modifier = modifier,
        contentKey = { it.step },
        label = "watch_setup_step",
    ) { frame ->
        val step = frame.step
        val shownStatus = frame.status
        val shownFailure = frame.failure
        val shownWatches = shownStatus.findCandidates()
        val stepProgress = resolveWatchSetupProgress(step, shownStatus, frame.progressContext)
        val enteringStart = remember(step) { lastProgressFraction }
        val animatedStepProgress = stepProgress?.copy(previousFraction = enteringStart)
        when (step) {
            WatchSetupVisualStep.LOADING -> {
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_find_title),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    picture = { SearchingPicture(it) },
                ) {}
            }

            WatchSetupVisualStep.UNSUPPORTED -> {
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_unsupported_title),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    picture = {
                        StoppedPicture(
                            it,
                            MaterialShapes.Slanted.toShape(),
                            WatchSetupTone.QUIET,
                            Icons.Rounded.WatchOff,
                        )
                    },
                ) {}
            }

            WatchSetupVisualStep.NO_WATCH -> {
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_setup_pair_title),
                    description = stringResource(Res.string.watch_setup_pair_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    picture = { IntroPicture(it) },
                ) {
                    WatchSystemSetupButton(
                        launcher = setupLauncher ?: rememberWatchSetupLauncher(),
                        label = stringResource(Res.string.watch_setup_start_action),
                        style = WatchSystemSetupStyle.StepPrimary,
                    )
                }
            }

            WatchSetupVisualStep.BLUETOOTH_OFF -> {
                val openBluetooth = rememberBluetoothSettingsLauncher()
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_bluetooth_title),
                    description = stringResource(Res.string.watch_step_bluetooth_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    picture = {
                        StoppedPicture(
                            it,
                            MaterialShapes.Pill.toShape(),
                            WatchSetupTone.QUIET,
                            Icons.Rounded.Bluetooth,
                            badge = Icons.Rounded.Watch,
                        )
                    },
                ) {
                    WatchSetupAction(
                        label =
                            stringResource(
                                openBluetooth?.let { Res.string.watch_step_bluetooth_action }
                                    ?: Res.string.watch_handoff_retry,
                            ),
                        onClick = {
                            prepareAction()
                            if (openBluetooth?.invoke() != true) onRetry()
                        },
                    )
                }
            }

            WatchSetupVisualStep.FIND_WATCH -> {
                var selectedNodeId by remember(shownWatches) {
                    mutableStateOf(
                        shownStatus?.nodeId?.takeIf { id -> shownWatches.any { it.nodeId == id && it.isNearby } }
                            ?: shownWatches.firstOrNull { it.isNearby }?.nodeId
                            ?: shownWatches.firstOrNull()?.nodeId,
                    )
                }
                val selected = shownWatches.firstOrNull { it.nodeId == selectedNodeId }
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_find_title),
                    description = stringResource(Res.string.watch_step_find_description),
                    onBack = stepBack,
                    progress = animatedStepProgress,
                    modifier = Modifier.fillMaxSize(),
                    secondaryAction = {
                        WatchSystemSetupButton(
                            launcher = setupLauncher ?: rememberWatchSetupLauncher(),
                            label = stringResource(Res.string.watch_step_pair_new),
                            style = WatchSystemSetupStyle.StepSecondary,
                        )
                    },
                    picture =
                        if (shownWatches.size <= 3) {
                            { ChooseWatchPicture(it) }
                        } else {
                            null
                        },
                    bodyContent = {
                        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
                            shownWatches.forEach { watch ->
                                WatchChoiceCard(
                                    watch = watch,
                                    selected = watch.nodeId == selectedNodeId,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedNodeId = watch.nodeId
                                    },
                                )
                            }
                            Presence(visible = selected?.isNearby == false) {
                                Text(
                                    text = stringResource(Res.string.watch_step_find_not_nearby),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                ) {
                    WatchSetupAction(
                        label = stringResource(Res.string.watch_step_use_watch),
                        onClick = {
                            val chosen = selected ?: return@WatchSetupAction
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            if (changingWatch && chosen.nodeId == keptWatchNodeId) {
                                onKeepWatch()
                            } else {
                                onSelectWatch(chosen.nodeId)
                                confirmedWatchNodeId = chosen.nodeId
                            }
                        },
                        enabled = selected?.isNearby == true,
                    )
                }
            }

            WatchSetupVisualStep.DISCOVERY_UNAVAILABLE -> {
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_unavailable_title),
                    description = stringResource(Res.string.watch_unknown_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    picture = {
                        StoppedPicture(
                            it,
                            MaterialShapes.Pentagon.toShape(),
                            WatchSetupTone.QUIET,
                            Icons.Rounded.QuestionMark,
                            badge = Icons.Rounded.Watch,
                        )
                    },
                ) {
                    WatchSetupAction(
                        stringResource(Res.string.watch_handoff_retry),
                        onClick = {
                            prepareAction()
                            onRetry()
                        },
                    )
                }
            }

            WatchSetupVisualStep.OPEN_WATCH -> {
                val unknown = shownStatus as? WatchStatus.Unknown ?: return@ContentSwap
                val watchName = unknown.watchName ?: ""
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_open_title),
                    description = stringResource(Res.string.watch_setup_open_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    picture = { WakeWatchPicture(it) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = watchName,
                            nearby = unknown.nearby,
                            onSwitch = switchAction,
                        )
                    },
                ) {
                    @StaticBranch(StaticBranchReason.OptionalSlot)
                    if (onOpenOnWatch != null) {
                        WatchSetupAction(
                            label = stringResource(Res.string.watch_setup_open_action),
                            onClick = {
                                prepareAction()
                                awaitingOpenResult = true
                                onOpenOnWatch()
                            },
                            enabled = !sendingRequest,
                            busy = sendingRequest,
                        )
                    } else {
                        WatchSetupAction(
                            stringResource(Res.string.watch_handoff_retry),
                            onClick = {
                                prepareAction()
                                onRetry()
                            },
                        )
                    }
                }
            }

            WatchSetupVisualStep.OPENING_WATCH -> {
                val unknown = shownStatus as? WatchStatus.Unknown ?: return@ContentSwap
                val watchName = unknown.watchName ?: ""
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_opening_title),
                    description = stringResource(Res.string.watch_setup_opening_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    announce = true,
                    picture = { WorkingPicture(it, MaterialShapes.Cookie9Sided.toShape(), waiting = false) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = watchName,
                            nearby = unknown.nearby,
                            onSwitch = switchAction,
                        )
                    },
                    secondaryAction = {
                        Presence(value = onOpenOnWatch) { openOnWatch ->
                            StepSecondaryButton(
                                text = stringResource(Res.string.watch_setup_send_again),
                                onClick = {
                                    prepareAction()
                                    openSentConfirmed = true
                                    awaitingOpenResult = true
                                    openOnWatch()
                                },
                                enabled = !sendingRequest,
                                quiet = true,
                            )
                        }
                    },
                )
            }

            WatchSetupVisualStep.PAIR_PHONE -> {
                val settingUp = shownStatus as? WatchStatus.SettingUp ?: return@ContentSwap
                val pair = settingUp.step as? WatchSetupStep.PairWithPhone ?: return@ContentSwap
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_connect_title),
                    description = stringResource(Res.string.watch_setup_associate_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    picture = { ConnectPicture(it) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = pair.watchName,
                            nearby = settingUp.nearby,
                            onSwitch = switchAction,
                        )
                    },
                ) {
                    WatchSetupAction(
                        label = stringResource(Res.string.watch_setup_associate_action),
                        onClick = {
                            prepareAction()
                            onAssociate()
                        },
                    )
                }
            }

            WatchSetupVisualStep.CONFIRM_PHONE -> {
                val settingUp = shownStatus as? WatchStatus.SettingUp
                val confirm = settingUp?.step as? WatchSetupStep.ConfirmOnPhone
                val watchName = confirm?.watchName ?: shownWatches.firstOrNull()?.displayName
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_association_pending),
                    description = stringResource(Res.string.watch_association_pending_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    announce = true,
                    picture = { AllowPicture(it) },
                    devicePill = {
                        Presence(value = watchName) { name ->
                            WatchPresencePill(
                                watchName = name,
                                nearby = settingUp?.nearby ?: true,
                            )
                        }
                    },
                ) {}
            }

            WatchSetupVisualStep.NOT_INSTALLED -> {
                val watchName: String
                val nearby: Boolean
                val nodeId: String?
                when (shownStatus) {
                    is WatchStatus.NotInstalled -> {
                        watchName = shownStatus.watchName
                        nearby = shownStatus.nearby
                        nodeId = shownStatus.nodeId
                    }

                    is WatchStatus.Unknown -> {
                        watchName = shownStatus.watchName ?: ""
                        nearby = shownStatus.nearby
                        nodeId = shownStatus.nodeId
                    }

                    else -> {
                        return@ContentSwap
                    }
                }
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_install_title),
                    description = stringResource(Res.string.watch_setup_install_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    picture = { InstallPicture(it) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = watchName,
                            nearby = nearby,
                            onSwitch = switchAction,
                        )
                    },
                ) {
                    WatchSetupAction(
                        label = stringResource(Res.string.watch_setup_install_action),
                        onClick = {
                            prepareAction()
                            awaitingInstallResult = true
                            if (shownStatus is WatchStatus.Unknown && nodeId != null) {
                                onConfirmMissing(nodeId)
                            } else {
                                onInstall()
                            }
                        },
                        enabled = !sendingRequest,
                        busy = sendingRequest,
                    )
                }
            }

            WatchSetupVisualStep.INSTALL_SENT -> {
                val (watchName, nearby) =
                    when (shownStatus) {
                        is WatchStatus.NotInstalled -> shownStatus.watchName to shownStatus.nearby
                        is WatchStatus.Unknown -> (shownStatus.watchName ?: "") to shownStatus.nearby
                        else -> return@ContentSwap
                    }
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_install_sent_title),
                    description = stringResource(Res.string.watch_setup_install_sent_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    announce = true,
                    picture = { WorkingPicture(it, MaterialShapes.Cookie7Sided.toShape(), waiting = true) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = watchName,
                            nearby = nearby,
                            onSwitch = switchAction,
                        )
                    },
                    secondaryAction = {
                        StepSecondaryButton(
                            text = stringResource(Res.string.watch_setup_send_install_again),
                            onClick = {
                                prepareAction()
                                installSentConfirmed = true
                                awaitingInstallResult = true
                                val nodeId = shownStatus.nodeId
                                if (shownStatus is WatchStatus.Unknown && nodeId != null) {
                                    onConfirmMissing(nodeId)
                                } else {
                                    onInstall()
                                }
                            },
                            enabled = !sendingRequest,
                            quiet = true,
                        )
                    },
                )
            }

            WatchSetupVisualStep.UPDATE_WATCH -> {
                val attention = shownStatus as? WatchStatus.NeedsAttention ?: return@ContentSwap
                val issue = attention.issue as? WatchIssue.WatchUpdateRequired ?: return@ContentSwap
                val description =
                    if (issue.watchVersion != null && issue.phoneVersion != null) {
                        stringResource(
                            Res.string.watch_setup_update_watch_versions_description,
                            issue.watchVersion,
                            issue.phoneVersion,
                        )
                    } else {
                        stringResource(Res.string.watch_setup_update_watch_description)
                    }
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_update_watch_title),
                    description = description,
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    picture = { InstallPicture(it) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = attention.watchName,
                            nearby = attention.nearby,
                            onSwitch = switchAction,
                        )
                    },
                    secondaryAction = {
                        StepSecondaryButton(
                            text =
                                stringResource(
                                    onDiagnostics?.let { Res.string.watch_setup_troubleshoot_action }
                                        ?: Res.string.watch_handoff_retry,
                                ),
                            onClick = {
                                onDiagnostics?.invoke() ?: run {
                                    prepareAction()
                                    onRetry()
                                }
                            },
                            quiet = true,
                        )
                    },
                ) {
                    WatchSetupAction(
                        label = stringResource(Res.string.watch_setup_update_watch_action),
                        onClick = {
                            prepareAction()
                            awaitingInstallResult = true
                            onUpdateOnWatch()
                        },
                        enabled = !sendingRequest,
                        busy = sendingRequest,
                    )
                }
            }

            WatchSetupVisualStep.UPDATE_SENT -> {
                val attention = shownStatus as? WatchStatus.NeedsAttention ?: return@ContentSwap
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_update_sent_title),
                    description = stringResource(Res.string.watch_setup_update_sent_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    announce = true,
                    picture = { WorkingPicture(it, MaterialShapes.Cookie7Sided.toShape(), waiting = true) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = attention.watchName,
                            nearby = attention.nearby,
                            onSwitch = switchAction,
                        )
                    },
                    secondaryAction = {
                        StepSecondaryButton(
                            text = stringResource(Res.string.watch_setup_send_update_again),
                            onClick = {
                                prepareAction()
                                installSentConfirmed = true
                                awaitingInstallResult = true
                                onUpdateOnWatch()
                            },
                            enabled = !sendingRequest,
                            quiet = true,
                        )
                    },
                )
            }

            WatchSetupVisualStep.UPDATE_PHONE -> {
                val attention = shownStatus as? WatchStatus.NeedsAttention ?: return@ContentSwap
                val issue = attention.issue as? WatchIssue.PhoneUpdateRequired ?: return@ContentSwap
                val description =
                    if (issue.watchVersion != null && issue.phoneVersion != null) {
                        stringResource(
                            Res.string.watch_setup_update_phone_versions_description,
                            issue.watchVersion,
                            issue.phoneVersion,
                        )
                    } else {
                        stringResource(Res.string.watch_setup_update_phone_description)
                    }
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_update_phone_title),
                    description = description,
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    picture = { UpdatePhonePicture(it) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = attention.watchName,
                            nearby = attention.nearby,
                            onSwitch = switchAction,
                        )
                    },
                    secondaryAction = {
                        StepSecondaryButton(
                            text =
                                stringResource(
                                    onDiagnostics?.let { Res.string.watch_setup_troubleshoot_action }
                                        ?: Res.string.watch_handoff_retry,
                                ),
                            onClick = {
                                onDiagnostics?.invoke() ?: run {
                                    prepareAction()
                                    onRetry()
                                }
                            },
                            quiet = true,
                        )
                    },
                ) {
                    Presence(value = onUpdateOnPhone) { updateOnPhone ->
                        WatchSetupAction(
                            label = stringResource(Res.string.watch_setup_update_phone_action),
                            onClick = {
                                prepareAction()
                                updateOnPhone()
                            },
                        )
                    }
                }
            }

            WatchSetupVisualStep.REQUEST_FAILED -> {
                val failure = shownFailure ?: return@ContentSwap
                val watchName =
                    when (shownStatus) {
                        is WatchStatus.Unknown -> shownStatus.watchName?.takeIf { it.isNotBlank() }
                        is WatchStatus.NotInstalled -> shownStatus.watchName.takeIf { it.isNotBlank() }
                        is WatchStatus.NeedsAttention -> shownStatus.watchName.takeIf { it.isNotBlank() }
                        else -> null
                    }
                val nearby =
                    when (shownStatus) {
                        is WatchStatus.Unknown -> shownStatus.nearby
                        is WatchStatus.NotInstalled -> shownStatus.nearby
                        is WatchStatus.NeedsAttention -> shownStatus.nearby
                        else -> true
                    }
                WatchFlowScaffold(
                    title = watchRequestFailureTitle(failure),
                    description = stringResource(failure.messageResource()),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    announce = true,
                    picture = {
                        StoppedPicture(
                            side = it,
                            shape = MaterialShapes.SoftBurst.toShape(),
                            tone = WatchSetupTone.PROBLEM,
                            symbol = Icons.Rounded.Watch,
                            badge = Icons.Rounded.PriorityHigh,
                        )
                    },
                    devicePill = {
                        Presence(value = watchName) { name ->
                            WatchPresencePill(
                                watchName = name,
                                nearby = nearby,
                                onSwitch = switchAction,
                            )
                        }
                    },
                    secondaryAction = {
                        Presence(value = onDiagnostics) { openDiagnostics ->
                            StepSecondaryButton(
                                text = stringResource(Res.string.watch_setup_troubleshoot_action),
                                onClick = openDiagnostics,
                                quiet = true,
                            )
                        }
                    },
                ) {
                    ContentSwap(
                        targetState = shownStatus,
                        contentAlignment = Alignment.TopCenter,
                        contentKey = { failedStepAction(it, canOpen = onOpenOnWatch != null) },
                        label = "watch_setup_failed_action",
                    ) { failedStatus ->
                        when (failedStepAction(failedStatus, canOpen = onOpenOnWatch != null)) {
                            FailedStepAction.UPDATE_WATCH -> {
                                WatchSetupAction(
                                    label = stringResource(Res.string.watch_setup_update_watch_action),
                                    onClick = {
                                        prepareAction()
                                        awaitingInstallResult = true
                                        onUpdateOnWatch()
                                    },
                                    enabled = !sendingRequest,
                                    busy = sendingRequest,
                                )
                            }

                            FailedStepAction.INSTALL_MISSING -> {
                                WatchSetupAction(
                                    label = stringResource(Res.string.watch_setup_install_action),
                                    onClick = {
                                        prepareAction()
                                        awaitingInstallResult = true
                                        failedStatus?.nodeId?.let(onConfirmMissing)
                                    },
                                    enabled = !sendingRequest,
                                    busy = sendingRequest,
                                )
                            }

                            FailedStepAction.OPEN -> {
                                WatchSetupAction(
                                    label = stringResource(Res.string.watch_setup_open_action),
                                    onClick = {
                                        prepareAction()
                                        awaitingOpenResult = true
                                        onOpenOnWatch?.invoke()
                                    },
                                    enabled = !sendingRequest,
                                    busy = sendingRequest,
                                )
                            }

                            FailedStepAction.INSTALL -> {
                                WatchSetupAction(
                                    label = stringResource(Res.string.watch_setup_install_action),
                                    onClick = {
                                        prepareAction()
                                        awaitingInstallResult = true
                                        onInstall()
                                    },
                                    enabled = !sendingRequest,
                                    busy = sendingRequest,
                                )
                            }

                            FailedStepAction.RETRY -> {
                                WatchSetupAction(
                                    label = stringResource(Res.string.watch_handoff_retry),
                                    onClick = {
                                        prepareAction()
                                        onRetry()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            WatchSetupVisualStep.LINKING -> {
                val (linking, nearby) =
                    when (shownStatus) {
                        is WatchStatus.SettingUp -> {
                            (shownStatus.step as? WatchSetupStep.Linking ?: return@ContentSwap) to shownStatus.nearby
                        }

                        is WatchStatus.NeedsAttention -> {
                            val problem =
                                if (shownStatus.issue is WatchIssue.SetUpAgain) {
                                    WatchLinkProblem.SET_UP_AGAIN
                                } else {
                                    WatchLinkProblem.RETRYING
                                }
                            WatchSetupStep.Linking(shownStatus.watchName, problem) to shownStatus.nearby
                        }

                        else -> {
                            return@ContentSwap
                        }
                    }
                // While the person watches, a connection gets one deadline. Past it, or after the phone gives up on its
                // own, the step says it failed and offers Try again, which visibly starts a fresh attempt.
                var attempt by rememberSaveable { mutableIntStateOf(0) }
                var expiredAttempt by rememberSaveable { mutableIntStateOf(-1) }
                var retriedAttempt by rememberSaveable { mutableIntStateOf(-1) }
                val rawProblem = linking.problem
                val connecting =
                    expiredAttempt != attempt &&
                        (rawProblem == null || (rawProblem == WatchLinkProblem.RETRYING && retriedAttempt == attempt))
                LaunchedEffect(attempt, connecting) {
                    if (connecting) {
                        delay(WATCH_LINK_DEADLINE_MS)
                        expiredAttempt = attempt
                    }
                }
                val shownProblem = if (connecting) null else rawProblem ?: WatchLinkProblem.RETRYING
                val copy = watchLinkingCopy(linking.copy(problem = shownProblem))
                WatchFlowScaffold(
                    title = stringResource(watchLinkingStepTitle(shownProblem)),
                    description =
                        if (shownProblem == WatchLinkProblem.RETRYING) {
                            stringResource(Res.string.watch_step_cant_connect_description)
                        } else {
                            copy.description
                        },
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    announce = true,
                    picture = { LinkingPicture(it, shownProblem) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = linking.watchName,
                            nearby = nearby,
                            onSwitch = switchAction,
                        )
                    },
                    secondaryAction = {
                        Presence(value = onDiagnostics.takeIf { shownProblem != null }) { openDiagnostics ->
                            StepSecondaryButton(
                                text = stringResource(Res.string.watch_setup_troubleshoot_action),
                                onClick = openDiagnostics,
                                quiet = true,
                            )
                        }
                    },
                ) {
                    Presence(value = copy.action) { actionLabel ->
                        WatchSetupAction(
                            label = actionLabel,
                            onClick = {
                                prepareAction()
                                attempt += 1
                                retriedAttempt = attempt
                                onAssociate()
                            },
                        )
                    }
                }
            }

            WatchSetupVisualStep.COMPLETE -> {
                val ready = shownStatus as? WatchStatus.Ready ?: return@ContentSwap
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_step_complete_title),
                    description = stringResource(Res.string.watch_setup_complete_description),
                    onBack = stepBack,
                    modifier = Modifier.fillMaxSize(),
                    progress = animatedStepProgress,
                    announce = true,
                    picture = { ReadyPicture(it) },
                    devicePill = {
                        WatchPresencePill(
                            watchName = ready.watchName,
                            nearby = ready.nearby,
                            connected = true,
                        )
                    },
                ) {
                    Presence(value = onCompleteDone) { done ->
                        WatchSetupAction(
                            label = stringResource(Res.string.watch_setup_complete_action),
                            onClick = {
                                prepareAction()
                                done()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** A short title for each linking state; the watch's name is in the device chip, not the title. */
private fun watchLinkingStepTitle(problem: WatchLinkProblem?): StringResource =
    when (problem) {
        null -> Res.string.watch_step_connecting_title
        WatchLinkProblem.RETRYING -> Res.string.watch_step_cant_connect_title
        WatchLinkProblem.ANOTHER_ACCOUNT -> Res.string.watch_step_another_account_title
        WatchLinkProblem.DEVICE_LIMIT -> Res.string.watch_step_device_limit_title
        WatchLinkProblem.SET_UP_AGAIN -> Res.string.watch_step_set_up_again_title
        WatchLinkProblem.REMOVED -> Res.string.watch_step_removed_title
    }

/** The one thing to try again on a failed step, so the button swaps only when what it does changes. */
private enum class FailedStepAction { UPDATE_WATCH, INSTALL_MISSING, OPEN, INSTALL, RETRY }

private fun failedStepAction(
    status: WatchStatus?,
    canOpen: Boolean,
): FailedStepAction =
    when {
        status is WatchStatus.NeedsAttention && status.issue is WatchIssue.WatchUpdateRequired -> FailedStepAction.UPDATE_WATCH
        status is WatchStatus.Unknown && !status.knownInstalled && status.nodeId != null -> FailedStepAction.INSTALL_MISSING
        status is WatchStatus.Unknown && status.nodeId != null && canOpen -> FailedStepAction.OPEN
        status is WatchStatus.NotInstalled -> FailedStepAction.INSTALL
        else -> FailedStepAction.RETRY
    }

private fun WatchStatus?.availableWatches(): List<DiscoveredWatch> =
    when (this) {
        is WatchStatus.Unknown -> availableWatches
        is WatchStatus.NotInstalled -> availableWatches
        is WatchStatus.SettingUp -> availableWatches
        is WatchStatus.Ready -> availableWatches
        null, WatchStatus.Unsupported, WatchStatus.NoWatch, WatchStatus.BluetoothOff, is WatchStatus.NeedsAttention -> emptyList()
    }

/** The watches Find your watch offers: every watch the phone sees, or at least the one this status is about. */
internal fun WatchStatus?.findCandidates(): List<DiscoveredWatch> =
    availableWatches().ifEmpty {
        when (this) {
            is WatchStatus.Unknown -> {
                nodeId?.let { id -> listOf(DiscoveredWatch(id, watchName.orEmpty(), nearby, knownInstalled)) }.orEmpty()
            }

            is WatchStatus.NotInstalled -> {
                nodeId?.let { id -> listOf(DiscoveredWatch(id, watchName, nearby, appInstalled = false)) }.orEmpty()
            }

            is WatchStatus.NeedsAttention -> {
                nodeId?.let { id -> listOf(DiscoveredWatch(id, watchName, nearby, appInstalled = true)) }.orEmpty()
            }

            is WatchStatus.Ready -> {
                nodeId?.let { id -> listOf(DiscoveredWatch(id, watchName, nearby, appInstalled = true)) }.orEmpty()
            }

            is WatchStatus.SettingUp -> {
                val name =
                    when (val setupStep = step) {
                        is WatchSetupStep.PairWithPhone -> setupStep.watchName
                        is WatchSetupStep.Linking -> setupStep.watchName
                        is WatchSetupStep.ConfirmOnPhone -> setupStep.watchName.orEmpty()
                    }
                nodeId?.let { id -> listOf(DiscoveredWatch(id, name, nearby)) }.orEmpty()
            }

            null, WatchStatus.Unsupported, WatchStatus.NoWatch, WatchStatus.BluetoothOff -> {
                emptyList()
            }
        }
    }

/**
 * Whether this status is about a particular watch the person hasn't confirmed yet, so setup has to start by
 * asking which watch it is. A finished watch skips it unless the person asked to change watches.
 */
internal fun WatchStatus?.needsWatchChoice(changingWatch: Boolean): Boolean =
    when (this) {
        is WatchStatus.Unknown -> nodeId != null
        is WatchStatus.NotInstalled -> true
        is WatchStatus.SettingUp -> step !is WatchSetupStep.ConfirmOnPhone
        is WatchStatus.NeedsAttention -> true
        is WatchStatus.Ready -> changingWatch
        null, WatchStatus.Unsupported, WatchStatus.NoWatch, WatchStatus.BluetoothOff -> false
    }

@Composable
private fun watchRequestFailureTitle(failure: WatchRequestFailure): String =
    stringResource(
        when (failure) {
            WatchRequestFailure.LOOKUP_UNAVAILABLE -> Res.string.watch_step_unavailable_title
            WatchRequestFailure.ALREADY_INSTALLED -> Res.string.watch_step_request_installed_title
            WatchRequestFailure.INSTALLATION_UNKNOWN -> Res.string.watch_step_request_unknown_title
            WatchRequestFailure.OPEN_FAILED -> Res.string.watch_step_request_open_failed_title
            WatchRequestFailure.NO_WATCH_CONNECTED -> Res.string.watch_request_failed_no_watch_title
            WatchRequestFailure.NOT_INSTALLED_ON_WATCH -> Res.string.watch_step_request_not_installed_title
            WatchRequestFailure.WATCH_DID_NOT_RESPOND -> Res.string.watch_step_request_no_response_title
        },
    )

/** The one thing to do on a setup step, the same size and place on every step. */
@Composable
private fun WatchSetupAction(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    StepPrimaryButton(text = label, onClick = onClick, enabled = enabled, busy = busy)
}

/**
 * Turnkey step screen using Material 3 Expressive's collapsing [LargeFlexibleTopAppBar] so the step's real title owns
 * the header cleanly instead of stacking a generic bar title above a second headline.
 */
@Composable
internal fun WatchFlowScaffold(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    description: String? = null,
    progress: SetupStepProgress? = null,
    announce: Boolean = false,
    picture: (@Composable (Dp) -> Unit)? = null,
    devicePill: (@Composable () -> Unit)? = null,
    bodyContent: (@Composable ColumnScope.() -> Unit)? = null,
    secondaryAction: @Composable () -> Unit = {},
    action: @Composable ColumnScope.() -> Unit = {},
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val largeText = LocalDensity.current.fontScale >= 1.6f
        val short = maxHeight < 480.dp
        val landscape = short && maxWidth >= 600.dp && !largeText
        val compactHeader = landscape || largeText
        val scrollBehavior =
            if (compactHeader) {
                TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
            } else {
                TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
            }
        val sideInset = if (maxWidth > 560.dp) (maxWidth - 560.dp) / 2 else 0.dp
        val titleModifier = if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
        val navigationIcon: @Composable () -> Unit = {
            Presence(value = onBack, axis = PresenceAxis.None) { back ->
                IconButton(onClick = back, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(UiRes.string.common_back))
                }
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize().applyScreenStyles().nestedScroll(scrollBehavior.nestedScrollConnection),
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (compactHeader) {
                    TopAppBar(
                        title = {
                            Text(
                                text = title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = titleModifier,
                            )
                        },
                        navigationIcon = navigationIcon,
                        modifier = Modifier.padding(horizontal = sideInset),
                        scrollBehavior = scrollBehavior,
                    )
                } else {
                    LargeFlexibleTopAppBar(
                        title = {
                            Text(
                                text = title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = titleModifier,
                            )
                        },
                        navigationIcon = navigationIcon,
                        modifier = Modifier.padding(horizontal = sideInset),
                        scrollBehavior = scrollBehavior,
                    )
                }
            },
        ) { insets ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.Center) {
                val availableHeight = this.maxHeight
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (landscape) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = availableHeight)
                                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xl),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            WatchStepWords(description, progress)
                            if (picture == null) {
                                devicePill?.invoke()
                            }
                            bodyContent?.invoke(this)
                        }
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = (availableHeight - Spacing.md * 2).coerceAtLeast(0.dp)),
                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            // A step without a pill gives its picture the whole room, exactly as a lone picture would take it.
                            @StaticBranch(StaticBranchReason.OptionalSlot)
                            if (picture != null) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement =
                                        PresenceArrangement
                                            .spacedBy(Spacing.md, Alignment.CenterVertically),
                                ) {
                                    WatchSetupPicture(picture, Modifier.fillMaxWidth().weight(1f))
                                    Presence(value = devicePill) { pill -> pill() }
                                }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            WatchSetupActions(action, secondaryAction)
                        }
                    }
                } else if (short || largeText) {
                    Column(
                        modifier =
                            Modifier
                                .widthIn(max = 560.dp)
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = availableHeight)
                                .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.sm, bottom = Spacing.lg),
                        verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
                    ) {
                        WatchStepWords(description, progress)
                        bodyContent?.invoke(this)
                        Spacer(Modifier.weight(1f))
                        Presence(value = picture) { shownPicture ->
                            WatchSetupPicture(shownPicture, Modifier.fillMaxWidth().height(160.dp))
                        }
                        Presence(value = devicePill) { pill ->
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                pill()
                            }
                        }
                        @StaticBranch(StaticBranchReason.OptionalSlot)
                        if (picture != null || devicePill != null) {
                            Spacer(Modifier.weight(1f))
                        }
                        WatchSetupActions(action, secondaryAction)
                    }
                } else {
                    val panelHeight = if (maxWidth >= 600.dp) minOf(availableHeight, 760.dp) else availableHeight
                    Column(
                        modifier =
                            Modifier
                                .widthIn(max = 560.dp)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = panelHeight)
                                .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg, bottom = Spacing.xl),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xl),
                    ) {
                        WatchStepWords(description, progress)
                        @StaticBranch(StaticBranchReason.OptionalSlot)
                        when {
                            picture != null && devicePill != null -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(Spacing.lg, Alignment.CenterVertically),
                                ) {
                                    WatchSetupPicture(
                                        picture,
                                        Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 260.dp),
                                    )
                                    devicePill()
                                }
                            }

                            picture != null && bodyContent != null -> {
                                Spacer(Modifier.weight(0.5f))
                                WatchSetupPicture(picture, Modifier.fillMaxWidth().height(148.dp))
                                bodyContent(this)
                                Spacer(Modifier.weight(1f))
                            }

                            picture != null -> {
                                WatchSetupPicture(picture, Modifier.fillMaxWidth().weight(1f))
                            }

                            else -> {
                                Presence(value = devicePill) { pill ->
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        pill()
                                    }
                                }
                                bodyContent?.invoke(this)
                                Spacer(Modifier.weight(1f))
                            }
                        }
                        WatchSetupActions(action, secondaryAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchStepWords(
    description: String?,
    progress: SetupStepProgress?,
    modifier: Modifier = Modifier,
) {
    if (progress == null && description == null) return
    Column(modifier, verticalArrangement = PresenceArrangement.spacedBy(Spacing.xl)) {
        Presence(value = progress) { shownProgress ->
            val reduceMotion by rememberSystemReduceMotion()
            val target = shownProgress.fraction.coerceIn(0f, 1f)
            val initial = if (reduceMotion) target else (shownProgress.previousFraction ?: target).coerceIn(0f, 1f)
            val animatable = remember { Animatable(initial) }
            LaunchedEffect(target, reduceMotion) {
                if (reduceMotion) {
                    animatable.snapTo(target)
                } else {
                    animatable.animateTo(target, tween(durationMillis = 420, easing = FastOutSlowInEasing))
                }
            }
            LinearWavyProgressIndicator(
                progress = { animatable.value },
                modifier = Modifier.fillMaxWidth().testTag("watch_setup_progress"),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
        Presence(value = description) { shownDescription ->
            Text(
                text = shownDescription,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WatchPresencePill(
    watchName: String,
    nearby: Boolean,
    connected: Boolean = false,
    onSwitch: (() -> Unit)? = null,
) {
    val stateText =
        stringResource(
            when {
                connected -> Res.string.watch_setup_device_connected
                nearby -> Res.string.watch_setup_device_nearby
                else -> Res.string.watch_setup_device_out_of_range
            },
        )
    val containerColor =
        if (connected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    val contentColor =
        if (connected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    val dotColor =
        when {
            connected -> MaterialTheme.colorScheme.onSecondaryContainer
            nearby -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.outline
        }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = PresenceArrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContentSwap(targetState = connected, contentAlignment = Alignment.Center, label = "watch_pill_mark") {
                    shownConnected,
                    ->
                    if (shownConnected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = contentColor,
                        )
                    } else {
                        Box(Modifier.size(8.dp).background(dotColor, CircleShape))
                    }
                }
                Text(
                    text = "$watchName · $stateText",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Presence(value = onSwitch) { switch ->
            TextButton(onClick = switch, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.watch_change_watch))
            }
        }
    }
}

@Composable
private fun WatchChoiceCard(
    watch: DiscoveredWatch,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor =
        if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    val contentColor =
        if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    val secondaryText =
        if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    val availability =
        stringResource(
            if (watch.isNearby) Res.string.watch_setup_device_nearby else Res.string.watch_setup_device_out_of_range,
        )
    val installTag =
        stringResource(
            if (watch.appInstalled) Res.string.watch_setup_device_installed_tag else Res.string.watch_setup_device_ready_to_install_tag,
        )
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .clickable(role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        contentColor = contentColor,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Watch,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = watch.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                WatchPresenceLine(
                    text = "$availability · $installTag",
                    nearby = watch.isNearby,
                    emphasized = selected,
                    textColor = secondaryText,
                )
            }
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WatchPresenceLine(
    text: String,
    nearby: Boolean,
    emphasized: Boolean,
    textColor: Color,
) {
    val dotColor =
        when {
            !nearby -> MaterialTheme.colorScheme.outline
            emphasized -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.primary
        }
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.padding(top = 4.dp).size(8.dp).background(dotColor, CircleShape))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = textColor,
        )
    }
}

/** The picture's room, which tells the picture the largest square it can fill. */
@Composable
private fun WatchSetupPicture(
    picture: @Composable (Dp) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.testTag("watch_setup_art"), contentAlignment = Alignment.Center) {
        picture(minOf(maxWidth, maxHeight).coerceIn(96.dp, 320.dp))
    }
}

/**
 * The actions' room: one slot for the main action with one for the other action under it.
 *
 * Both slots keep their size on every step, filled or not, so the main button and the text button
 * under it never trade places or move from one step to the next, and the picture never changes size.
 */
@Composable
private fun WatchSetupActions(
    action: @Composable ColumnScope.() -> Unit,
    secondaryAction: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = ButtonDefaults.MediumContainerHeight)
                    .testTag(WATCH_SETUP_PRIMARY_SLOT_TAG),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = action,
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = WatchSecondaryActionHeight)
                    .testTag(WATCH_SETUP_SECONDARY_SLOT_TAG),
            contentAlignment = Alignment.Center,
        ) {
            secondaryAction()
        }
    }
}

internal const val WATCH_SETUP_PRIMARY_SLOT_TAG = "watch_setup_primary_slot"
internal const val WATCH_SETUP_SECONDARY_SLOT_TAG = "watch_setup_secondary_slot"
private val WatchSecondaryActionHeight = 48.dp

/** One filled shape holding one symbol: the piece every setup picture is built from. */
@Composable
private fun Mark(
    symbol: ImageVector,
    size: Dp,
    shape: Shape,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.size(size), shape = shape, color = container, contentColor = content) {
        Box(contentAlignment = Alignment.Center) {
            Icon(symbol, contentDescription = null, modifier = Modifier.size(size * 0.46f))
        }
    }
}

/** What the watch app is for: the watch, with recording, marking and replaying gathered around it. */
@Composable
internal fun IntroPicture(side: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(side)) {
        Mark(
            Icons.Rounded.Watch,
            side * 0.64f,
            MaterialShapes.Flower.toShape(),
            colors.tertiaryContainer,
            colors.onTertiaryContainer,
            Modifier.align(Alignment.Center),
        )
        Mark(
            Icons.Rounded.Mic,
            side * 0.3f,
            MaterialShapes.Cookie9Sided.toShape(),
            colors.primary,
            colors.onPrimary,
            Modifier.align(Alignment.TopStart),
        )
        Mark(
            Icons.Rounded.Bookmark,
            side * 0.26f,
            MaterialShapes.Arch.toShape(),
            colors.secondaryContainer,
            colors.onSecondaryContainer,
            Modifier.align(Alignment.TopEnd).offset(y = side * 0.1f),
        )
        Mark(
            Icons.Rounded.PlayArrow,
            side * 0.3f,
            MaterialShapes.Slanted.toShape(),
            colors.primaryContainer,
            colors.onPrimaryContainer,
            Modifier.align(Alignment.BottomEnd).offset(x = -side * 0.04f),
        )
    }
}

/** Installing LogDate onto the paired watch. */
@Composable
private fun InstallPicture(side: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(side * 0.78f)) {
        Mark(
            Icons.Rounded.Watch,
            side * 0.7f,
            MaterialShapes.Cookie7Sided.toShape(),
            colors.tertiaryContainer,
            colors.onTertiaryContainer,
            Modifier.align(Alignment.TopStart),
        )
        Mark(
            Icons.Rounded.Download,
            side * 0.26f,
            CircleShape,
            colors.primary,
            colors.onPrimary,
            Modifier.align(Alignment.BottomEnd),
        )
    }
}

/** Updating LogDate on this phone to match a newer watch build. */
@Composable
private fun UpdatePhonePicture(side: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(side * 0.78f)) {
        Mark(
            Icons.Rounded.Smartphone,
            side * 0.7f,
            MaterialShapes.Square.toShape(),
            colors.primaryContainer,
            colors.onPrimaryContainer,
            Modifier.align(Alignment.TopStart),
        )
        Mark(
            Icons.Rounded.Download,
            side * 0.26f,
            CircleShape,
            colors.primary,
            colors.onPrimary,
            Modifier.align(Alignment.BottomEnd),
        )
    }
}

/** Multiple paired watches ready to pick from before connecting. */
@Composable
private fun ChooseWatchPicture(side: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(width = side * 1.05f, height = side * 0.78f)) {
        Mark(
            Icons.Rounded.Watch,
            side * 0.64f,
            MaterialShapes.Flower.toShape(),
            colors.primaryContainer,
            colors.onPrimaryContainer,
            Modifier.align(Alignment.CenterStart),
        )
        Mark(
            Icons.Rounded.Watch,
            side * 0.44f,
            CircleShape,
            colors.tertiaryContainer,
            colors.onTertiaryContainer,
            Modifier.align(Alignment.BottomEnd),
        )
    }
}

/** The phone and the watch as two equal halves, joined where they overlap. */
@Composable
private fun ConnectPicture(side: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(width = side, height = side * 0.56f)) {
        Mark(
            Icons.Rounded.Smartphone,
            side * 0.56f,
            MaterialShapes.Square.toShape(),
            colors.primaryContainer,
            colors.onPrimaryContainer,
            Modifier.align(Alignment.CenterStart),
        )
        Mark(
            Icons.Rounded.Watch,
            side * 0.56f,
            MaterialShapes.Clover4Leaf.toShape(),
            colors.tertiaryContainer,
            colors.onTertiaryContainer,
            Modifier.align(Alignment.CenterEnd),
        )
        Mark(
            Icons.Rounded.Link,
            side * 0.22f,
            CircleShape,
            colors.primary,
            colors.onPrimary,
            Modifier.align(Alignment.Center),
        )
    }
}

/** The phone's own prompt in outline, with the choice to make marked. */
@Composable
private fun AllowPicture(side: Dp) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.width(side),
        shape = RoundedCornerShape(side * 0.1f),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurfaceVariant,
    ) {
        Column(Modifier.padding(side * 0.08f), verticalArrangement = Arrangement.spacedBy(side * 0.05f)) {
            Mark(Icons.Rounded.Watch, side * 0.18f, CircleShape, colors.primaryContainer, colors.onPrimaryContainer)
            Box(Modifier.fillMaxWidth(0.8f).height(side * 0.045f).background(colors.outlineVariant, CircleShape))
            Box(Modifier.fillMaxWidth(0.55f).height(side * 0.045f).background(colors.outlineVariant, CircleShape))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(side * 0.04f, Alignment.End)) {
                Box(
                    Modifier
                        .size(width = side * 0.28f, height = side * 0.14f)
                        .border(2.dp, colors.outline, CircleShape),
                )
                Surface(
                    modifier = Modifier.size(width = side * 0.28f, height = side * 0.14f),
                    shape = CircleShape,
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(side * 0.09f))
                    }
                }
            }
        }
    }
}

/** Nothing found yet: the watch at the middle of the rings the phone is searching. The badge moves unless motion is reduced. */
@Composable
internal fun SearchingPicture(side: Dp) {
    val reduceMotion by rememberSystemReduceMotion()
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        Box(Modifier.size(side).border(2.dp, colors.outlineVariant, CircleShape))
        Box(Modifier.size(side * 0.72f).border(2.dp, colors.outlineVariant, CircleShape))
        Mark(Icons.Rounded.Watch, side * 0.44f, CircleShape, colors.secondaryContainer, colors.onSecondaryContainer)
        ContentSwap(
            targetState = reduceMotion,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = -side * 0.08f, y = side * 0.08f),
            contentAlignment = Alignment.Center,
            label = "watch_searching_badge",
        ) { still ->
            if (still) {
                Mark(Icons.Rounded.Search, side * 0.2f, CircleShape, colors.primary, colors.onPrimary)
            } else {
                Surface(modifier = Modifier.size(side * 0.2f), shape = CircleShape, color = colors.primary) {
                    LoadingIndicator(modifier = Modifier.padding(side * 0.03f), color = colors.onPrimary)
                }
            }
        }
    }
}

/** Linking runs by itself, so its picture has to say whether it is under way, stuck, or stopped. */
@Composable
private fun LinkingPicture(
    side: Dp,
    problem: WatchLinkProblem?,
) {
    ContentSwap(targetState = problem, contentAlignment = Alignment.Center, label = "watch_linking_picture") {
        shownProblem,
        ->
        when (shownProblem) {
            null -> {
                WorkingPicture(side, MaterialShapes.Cookie9Sided.toShape(), waiting = false)
            }

            WatchLinkProblem.RETRYING -> {
                WorkingPicture(side, MaterialShapes.Sunny.toShape(), waiting = true)
            }

            WatchLinkProblem.ANOTHER_ACCOUNT -> {
                StoppedPicture(
                    side,
                    MaterialShapes.SoftBurst.toShape(),
                    WatchSetupTone.PROBLEM,
                    Icons.Rounded.AccountCircle,
                    badge = Icons.Rounded.PriorityHigh,
                )
            }

            WatchLinkProblem.DEVICE_LIMIT -> {
                StoppedPicture(
                    side,
                    MaterialShapes.Cookie6Sided.toShape(),
                    WatchSetupTone.PROBLEM,
                    Icons.Rounded.Devices,
                    badge = Icons.Rounded.PriorityHigh,
                )
            }

            WatchLinkProblem.SET_UP_AGAIN -> {
                StoppedPicture(
                    side,
                    MaterialShapes.Gem.toShape(),
                    WatchSetupTone.PROBLEM,
                    Icons.Rounded.Refresh,
                    badge = Icons.Rounded.Watch,
                )
            }

            WatchLinkProblem.REMOVED -> {
                StoppedPicture(side, MaterialShapes.Bun.toShape(), WatchSetupTone.QUIET, Icons.Rounded.WatchOff)
            }
        }
    }
}

/**
 * The phone and the watch with the work between them. The middle moves unless motion is reduced.
 *
 * @param waiting Whether linking has gone on long enough that the person may need to help it.
 */
@Composable
internal fun WorkingPicture(
    side: Dp,
    shape: Shape,
    waiting: Boolean,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val colors = MaterialTheme.colorScheme
    val container = if (waiting) colors.tertiaryContainer else colors.secondaryContainer
    val content = if (waiting) colors.onTertiaryContainer else colors.onSecondaryContainer
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(side * 0.05f)) {
        Mark(
            Icons.Rounded.Smartphone,
            side * 0.22f,
            CircleShape,
            colors.surfaceContainerHighest,
            colors.onSurfaceVariant,
        )
        Surface(modifier = Modifier.size(side * 0.44f), shape = shape, color = container, contentColor = content) {
            ContentSwap(targetState = reduceMotion, contentAlignment = Alignment.Center, label = "watch_working_mark") {
                still,
                ->
                if (still) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(side * 0.2f))
                } else {
                    LoadingIndicator(modifier = Modifier.size(side * 0.26f), color = content)
                }
            }
        }
        Mark(Icons.Rounded.Watch, side * 0.22f, CircleShape, colors.surfaceContainerHighest, colors.onSurfaceVariant)
    }
}

/** Setup that has stopped: one shape for what stopped it, with a badge for why where there is one. */
@Composable
internal fun StoppedPicture(
    side: Dp,
    shape: Shape,
    tone: WatchSetupTone,
    symbol: ImageVector,
    badge: ImageVector? = null,
) {
    val colors = MaterialTheme.colorScheme
    val problem = tone == WatchSetupTone.PROBLEM
    Box(Modifier.size(side * 0.86f)) {
        Mark(
            symbol,
            side * 0.78f,
            shape,
            if (problem) colors.errorContainer else colors.surfaceContainerHighest,
            if (problem) colors.onErrorContainer else colors.onSurfaceVariant,
            Modifier.align(Alignment.TopStart),
        )
        Presence(value = badge, modifier = Modifier.align(Alignment.BottomEnd), axis = PresenceAxis.None) {
            shownBadge,
            ->
            Mark(
                shownBadge,
                side * 0.28f,
                CircleShape,
                if (problem) colors.error else colors.outline,
                if (problem) colors.onError else colors.surface,
            )
        }
    }
}

/** The phone signalling the watch to open LogDate and finish connecting. */
@Composable
private fun WakeWatchPicture(side: Dp) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(side * 0.05f)) {
        Mark(
            Icons.Rounded.Smartphone,
            side * 0.24f,
            CircleShape,
            colors.surfaceContainerHighest,
            colors.onSurfaceVariant,
        )
        repeat(3) { Box(Modifier.size(side * 0.035f).background(colors.primary, CircleShape)) }
        Box(Modifier.size(side * 0.48f)) {
            Mark(
                Icons.Rounded.Watch,
                side * 0.44f,
                MaterialShapes.Clover4Leaf.toShape(),
                colors.tertiaryContainer,
                colors.onTertiaryContainer,
                Modifier.align(Alignment.Center),
            )
            Mark(
                Icons.Rounded.TouchApp,
                side * 0.17f,
                CircleShape,
                colors.primary,
                colors.onPrimary,
                Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

/** Celebrates a paired, linked watch before entering Watch Settings. */
@Composable
internal fun ReadyPicture(side: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(side * 0.78f)) {
        Mark(
            Icons.Rounded.Watch,
            side * 0.7f,
            MaterialShapes.Flower.toShape(),
            colors.primaryContainer,
            colors.onPrimaryContainer,
            Modifier.align(Alignment.TopStart),
        )
        Mark(
            Icons.Rounded.Check,
            side * 0.26f,
            CircleShape,
            colors.primary,
            colors.onPrimary,
            Modifier.align(Alignment.BottomEnd),
        )
    }
}
