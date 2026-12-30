@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.ui.watch.v2

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WatchOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.logdate.feature.core.settings.ui.watch.WatchSystemSetupButton
import app.logdate.feature.core.settings.ui.watch.WatchSystemSetupStyle
import app.logdate.feature.core.settings.ui.watch.messageResource
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.clickableButton
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepSecondaryButton
import app.logdate.ui.theme.Spacing
import app.logdate.ui.watch.rememberPhonePlayStoreLauncher
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_companion_versions
import logdate.client.feature.core.generated.resources.watch_diagnostics_prerequisite
import logdate.client.feature.core.generated.resources.watch_setup_complete_action
import logdate.client.feature.core.generated.resources.watch_setup_pair_title
import logdate.client.feature.core.generated.resources.watch_v2_action_failed
import logdate.client.feature.core.generated.resources.watch_v2_check_again
import logdate.client.feature.core.generated.resources.watch_v2_check_error
import logdate.client.feature.core.generated.resources.watch_v2_check_error_title
import logdate.client.feature.core.generated.resources.watch_v2_check_running
import logdate.client.feature.core.generated.resources.watch_v2_diagnostics
import logdate.client.feature.core.generated.resources.watch_v2_diagnostics_all_good
import logdate.client.feature.core.generated.resources.watch_v2_diagnostics_all_passed_summary
import logdate.client.feature.core.generated.resources.watch_v2_diagnostics_passed_count
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun WatchCheckConnectionScreen(
    onBack: () -> Unit,
    model: WatchDiagnosticsViewModel = koinViewModel(),
) {
    val state by model.state.collectAsState()
    val busy by model.busy.collectAsState()
    val phoneStoreLauncher = rememberPhonePlayStoreLauncher()
    var hasPaused by remember { mutableStateOf(false) }
    LifecycleResumeEffect(model) {
        if (hasPaused) model.check()
        onPauseOrDispose { hasPaused = true }
    }
    WatchDiagnosticsContent(
        state = state,
        busy = busy,
        onCheck = model::check,
        onFix = { fix ->
            if (fix == WatchDiagnosticFix.UPDATE_PHONE) {
                model.reportLocalAction(fix, phoneStoreLauncher?.invoke() == true)
            } else {
                model.fix(fix)
            }
        },
        onBack = onBack,
    )
}

@Composable
fun WatchDiagnosticsContent(
    state: WatchDiagnosticsState,
    busy: Boolean,
    onCheck: () -> Unit,
    onFix: (WatchDiagnosticFix) -> Unit,
    onBack: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val checkWithHaptic = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onCheck()
    }
    val fixWithHaptic: (WatchDiagnosticFix) -> Unit = { fix ->
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        onFix(fix)
    }
    ContentSwap(targetState = state, contentKey = { it::class }, label = "watch_diagnostics") { current ->
        when (current) {
            WatchDiagnosticsState.Checking -> {
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_v2_check_running),
                    onBack = onBack,
                    modifier = Modifier.fillMaxSize(),
                    picture = { SearchingPicture(it) },
                ) {}
            }

            WatchDiagnosticsState.NeedsWatch -> {
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_setup_pair_title),
                    description = stringResource(Res.string.watch_diagnostics_prerequisite),
                    onBack = onBack,
                    modifier = Modifier.fillMaxSize(),
                    picture = { IntroPicture(it) },
                ) {
                    WatchSystemSetupButton(style = WatchSystemSetupStyle.StepPrimary)
                    StepSecondaryButton(
                        text = stringResource(Res.string.watch_v2_check_again),
                        onClick = onCheck,
                        enabled = !busy,
                        quiet = true,
                    )
                }
            }

            WatchDiagnosticsState.Failed -> {
                WatchFlowScaffold(
                    title = stringResource(Res.string.watch_v2_check_error_title),
                    description = stringResource(Res.string.watch_v2_check_error),
                    onBack = onBack,
                    modifier = Modifier.fillMaxSize(),
                    announce = true,
                    picture = {
                        StoppedPicture(
                            side = it,
                            shape = MaterialShapes.SoftBurst.toShape(),
                            tone = WatchSetupTone.PROBLEM,
                            symbol = Icons.Rounded.WatchOff,
                            badge = Icons.Rounded.PriorityHigh,
                        )
                    },
                ) {
                    StepPrimaryButton(
                        text = stringResource(Res.string.watch_v2_check_again),
                        onClick = onCheck,
                        enabled = !busy,
                        busy = busy,
                    )
                }
            }

            is WatchDiagnosticsState.Ready -> {
                WatchDiagnosticsReady(current, busy, onCheck, onBack, checkWithHaptic, fixWithHaptic)
            }
        }
    }
}

@Composable
private fun WatchDiagnosticsReady(
    state: WatchDiagnosticsState.Ready,
    busy: Boolean,
    onCheck: () -> Unit,
    onBack: () -> Unit,
    checkWithHaptic: () -> Unit,
    fixWithHaptic: (WatchDiagnosticFix) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    ContentSwap(targetState = state, contentKey = { it.allClear() }, label = "watch_diagnostics_report") { current ->
        val actionSteps = current.steps.filter { it.outcome == WatchDiagnosticOutcome.NEEDS_ACTION }
        val waitingSteps = current.steps.filter { it.outcome == WatchDiagnosticOutcome.WAITING }
        val passedSteps = current.steps.filter { it.outcome == WatchDiagnosticOutcome.PASSED }
        if (current.allClear()) {
            val summary =
                if (current.watchVersion != null && current.phoneVersion != null) {
                    val versionLine = stringResource(Res.string.watch_companion_versions, current.watchVersion, current.phoneVersion)
                    "${stringResource(Res.string.watch_v2_diagnostics_all_passed_summary, current.steps.size)}\n$versionLine"
                } else {
                    stringResource(Res.string.watch_v2_diagnostics_all_passed_summary, current.steps.size)
                }
            WatchFlowScaffold(
                title = stringResource(Res.string.watch_v2_diagnostics_all_good),
                description = summary,
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
                announce = true,
                picture = { ReadyPicture(it) },
            ) {
                StepPrimaryButton(text = stringResource(Res.string.watch_setup_complete_action), onClick = onBack)
                StepSecondaryButton(
                    text = stringResource(Res.string.watch_v2_check_again),
                    onClick = onCheck,
                    enabled = !busy,
                    quiet = true,
                )
            }
        } else {
            var showPassed by rememberSaveable { mutableStateOf(false) }
            SettingsScaffold(
                title = stringResource(Res.string.watch_v2_diagnostics),
                onBack = onBack,
                actions = {
                    ContentSwap(targetState = busy, contentAlignment = Alignment.Center, label = "watch_diagnostics_refresh") { checking ->
                        if (checking) {
                            LoadingIndicator(modifier = Modifier.padding(end = Spacing.md).size(SettingsDefaults.IconSize))
                        } else {
                            IconButton(onClick = checkWithHaptic) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(Res.string.watch_v2_check_again),
                                )
                            }
                        }
                    }
                },
            ) {
                if (current.watchName != null || (current.watchVersion != null && current.phoneVersion != null)) {
                    item {
                        DiagnosticDeviceHeader(current.watchName, current.watchVersion, current.phoneVersion)
                    }
                }
                item {
                    Presence(value = current.feedback) { feedback -> DiagnosticFeedbackBanner(feedback) }
                }
                if (actionSteps.isNotEmpty()) {
                    item {
                        MaterialContainer(Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)) {
                            actionSteps.forEach { step -> WatchDiagnosticRow(step = step, busy = busy, onFix = fixWithHaptic) }
                        }
                    }
                }
                if (waitingSteps.isNotEmpty()) {
                    item {
                        MaterialContainer(Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)) {
                            waitingSteps.forEach { step -> WatchDiagnosticRow(step = step, busy = busy, onFix = fixWithHaptic) }
                        }
                    }
                }
                if (passedSteps.isNotEmpty()) {
                    item {
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (showPassed) 180f else 0f,
                            label = "diagnostics_passed_chevron",
                        )
                        MaterialContainer(Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)) {
                            SettingsRow(
                                leadingContent = {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                },
                                headlineContent = {
                                    Text(
                                        pluralStringResource(
                                            Res.plurals.watch_v2_diagnostics_passed_count,
                                            passedSteps.size,
                                            passedSteps.size,
                                        ),
                                    )
                                },
                                trailingContent = {
                                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.rotate(chevronRotation))
                                },
                                modifier =
                                    Modifier.clickableButton {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showPassed = !showPassed
                                    },
                            )
                            Presence(visible = showPassed) {
                                Column {
                                    passedSteps.forEach { step -> WatchDiagnosticRow(step = step, busy = busy, onFix = fixWithHaptic) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun WatchDiagnosticsState.Ready.allClear(): Boolean =
    steps.none { it.outcome == WatchDiagnosticOutcome.NEEDS_ACTION || it.outcome == WatchDiagnosticOutcome.WAITING }

@Composable
private fun DiagnosticDeviceHeader(
    watchName: String?,
    watchVersion: String?,
    phoneVersion: String?,
) {
    val versionsText =
        if (watchVersion != null && phoneVersion != null) {
            stringResource(Res.string.watch_companion_versions, watchVersion, phoneVersion)
        } else {
            ""
        }
    SettingsSummaryCard(modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)) {
        SettingsFactRow(
            icon = Icons.Rounded.Watch,
            title = watchName,
            text = versionsText,
        )
    }
}

@Composable
private fun DiagnosticFeedbackBanner(feedback: WatchDiagnosticFeedback) {
    val (container, content, message) =
        when (feedback) {
            is WatchDiagnosticFeedback.Sent -> {
                Triple(
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer,
                    stringResource(feedback.fix.sentResource()),
                )
            }

            is WatchDiagnosticFeedback.Failed -> {
                Triple(
                    MaterialTheme.colorScheme.errorContainer,
                    MaterialTheme.colorScheme.onErrorContainer,
                    stringResource(feedback.reason?.messageResource() ?: Res.string.watch_v2_action_failed),
                )
            }
        }
    SettingsSummaryCard(
        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
        containerColor = container,
        contentColor = content,
    ) {
        Text(text = message, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun WatchDiagnosticRow(
    step: WatchDiagnosticStep,
    busy: Boolean,
    onFix: (WatchDiagnosticFix) -> Unit,
) {
    val largeText = LocalDensity.current.fontScale >= 1.6f
    val statusText = step.detail.message()
    val fix = step.fix
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stackActionBelow = largeText || maxWidth < SettingsDefaults.CompactHeaderMaxHeight
        SettingsRow(
            enabled = !busy && step.outcome != WatchDiagnosticOutcome.WAITING,
            leadingContent = { DiagnosticStatusBadge(step.outcome) },
            headlineContent = { Text(stringResource(step.check.title())) },
            supportingContent = {
                ContentSwap(
                    targetState = fix.takeIf { stackActionBelow },
                    contentKey = { it != null },
                    label = "watch_diagnostic_fix",
                ) { stackedFix ->
                    if (stackedFix != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            Text(statusText)
                            DiagnosticFixButton(fix = stackedFix, busy = busy, onFix = onFix)
                        }
                    } else {
                        Text(statusText)
                    }
                }
            },
            trailingContent =
                if (!stackActionBelow && fix != null) {
                    { DiagnosticFixButton(fix = fix, busy = busy, onFix = onFix) }
                } else {
                    null
                },
        )
    }
}

@Composable
private fun DiagnosticStatusBadge(outcome: WatchDiagnosticOutcome) {
    ContentSwap(targetState = outcome, contentAlignment = Alignment.Center, label = "watch_diagnostic_badge") { shownOutcome ->
        when (shownOutcome) {
            WatchDiagnosticOutcome.PASSED -> {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }

            WatchDiagnosticOutcome.WAITING -> {
                Icon(Icons.Rounded.HourglassEmpty, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            WatchDiagnosticOutcome.NEEDS_ACTION -> {
                Surface(
                    modifier = Modifier.size(SettingsDefaults.IconBadgeSize),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            modifier = Modifier.size(SettingsDefaults.IconBadgeGlyphSize),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticFixButton(
    fix: WatchDiagnosticFix,
    busy: Boolean,
    onFix: (WatchDiagnosticFix) -> Unit,
) {
    FilledTonalButton(onClick = { onFix(fix) }, enabled = !busy, shapes = ButtonDefaults.shapes()) {
        Text(stringResource(fix.label()))
    }
}
