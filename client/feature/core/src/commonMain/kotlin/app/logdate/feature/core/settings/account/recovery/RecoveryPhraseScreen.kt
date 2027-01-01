@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.recovery

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.ui.common.SettingsAction
import app.logdate.ui.common.SettingsActionStatus
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformPredictiveBackHandler
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.recovery_phrase_about
import logdate.client.feature.core.generated.resources.recovery_phrase_checking
import logdate.client.feature.core.generated.resources.recovery_phrase_description
import logdate.client.feature.core.generated.resources.recovery_phrase_enter
import logdate.client.feature.core.generated.resources.recovery_phrase_hidden
import logdate.client.feature.core.generated.resources.recovery_phrase_hide
import logdate.client.feature.core.generated.resources.recovery_phrase_keep_private
import logdate.client.feature.core.generated.resources.recovery_phrase_missing_body
import logdate.client.feature.core.generated.resources.recovery_phrase_missing_title
import logdate.client.feature.core.generated.resources.recovery_phrase_prompt_subtitle
import logdate.client.feature.core.generated.resources.recovery_phrase_prompt_title
import logdate.client.feature.core.generated.resources.recovery_phrase_retry
import logdate.client.feature.core.generated.resources.recovery_phrase_show
import logdate.client.feature.core.generated.resources.recovery_phrase_title
import logdate.client.feature.core.generated.resources.recovery_phrase_unreadable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun RecoveryPhraseScreen(
    onBack: () -> Unit,
    onEnterPhrase: () -> Unit,
    viewModel: RecoveryPhraseViewModel = koinViewModel(),
) {
    // Keep this cheap privacy snapshot observed through ON_STOP so it cannot retain secret text.
    val state by viewModel.state.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)
    val accountRecovery by viewModel.accountRecovery.collectAsStateWithLifecycle()
    val identityCustody by viewModel.identityCustody.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var started by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var routeActive by remember { mutableStateOf(true) }
    val leave = {
        routeActive = false
        viewModel.onScreenLeft()
    }
    PlatformPredictiveBackHandler(
        onProgress = {
            if (routeActive) {
                routeActive = false
                viewModel.hide()
            }
        },
        onBack = {
            leave()
            onBack()
        },
        onCancel = { routeActive = true },
    )
    val prompt =
        RevealPrompt(
            title = stringResource(Res.string.recovery_phrase_prompt_title),
            subtitle = stringResource(Res.string.recovery_phrase_prompt_subtitle),
            description = null,
        )
    DisposableEffect(viewModel, lifecycle) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        viewModel.onScreenActive()
                        started = true
                    }

                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                        started = false
                        viewModel.onScreenInactive()
                    }

                    else -> {}
                }
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.onScreenLeft()
        }
    }
    RecoveryPhraseContent(
        state =
            if ((!started || !routeActive) && state is RecoveryPhraseUiState.Available) {
                (state as RecoveryPhraseUiState.Available).copy(reveal = PhraseRevealState.Hidden)
            } else {
                state
            },
        onBack = {
            leave()
            onBack()
        },
        onReveal = { if (started && routeActive) viewModel.reveal(prompt) },
        onHide = viewModel::hide,
        onEnterPhrase = {
            leave()
            onEnterPhrase()
        },
        onRetry = viewModel::check,
        accountRecovery = accountRecovery,
        onFinishAccountRecovery = viewModel::finishAccountRecoverySetup,
        onRetryAccountRecovery = viewModel::checkAccountRecovery,
        identityCustody = identityCustody,
        identityCustodyActions = viewModel.identityCustodyActions,
    )
}

@Composable
fun RecoveryPhraseContent(
    state: RecoveryPhraseUiState,
    onBack: () -> Unit,
    onReveal: () -> Unit,
    onHide: () -> Unit,
    onEnterPhrase: () -> Unit,
    onRetry: () -> Unit = {},
    onCopy: (suspend (List<String>) -> Unit)? = null,
    accountRecovery: AccountRecoveryUiState? = null,
    onFinishAccountRecovery: () -> Unit = {},
    onRetryAccountRecovery: () -> Unit = {},
    identityCustody: IdentityCustodyUiState = IdentityCustodyUiState.Unavailable,
    identityCustodyActions: IdentityCustodyActions = IdentityCustodyActions(),
) {
    var showInfo by remember { mutableStateOf(false) }
    val available = state as? RecoveryPhraseUiState.Available
    val revealed = if (showInfo) null else available?.reveal as? PhraseRevealState.Revealed
    val aboutLabel = stringResource(Res.string.recovery_phrase_about)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compactHeight = maxHeight < SettingsDefaults.CompactHeaderMaxHeight
        SettingsScaffold(
            title = stringResource(Res.string.recovery_phrase_title),
            onBack = onBack,
            compactHeader = compactHeight,
            actions = {
                Presence(visible = revealed != null, axis = PresenceAxis.None) {
                    TextButton(onClick = onHide, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Text(stringResource(Res.string.recovery_phrase_hide), modifier = Modifier.padding(start = Spacing.sm))
                    }
                }
            },
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                    verticalArrangement = PresenceArrangement.spacedBy(if (compactHeight && revealed == null) Spacing.sm else Spacing.lg),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Text(
                            stringResource(Res.string.recovery_phrase_description),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = {
                                if (available != null && available.reveal != PhraseRevealState.Hidden) onHide()
                                showInfo = true
                            },
                            contentPadding = PaddingValues(0.dp),
                            shapes = ButtonDefaults.shapes(),
                        ) { Text(aboutLabel) }
                    }
                    // The phrase's part of the page keeps whatever it was showing while the next part fades in.
                    ContentSwap(
                        targetState = PhraseFrame(state, revealed),
                        contentKey = { it.view },
                        label = "recovery_phrase_view",
                    ) { frame ->
                        val shownRevealed = frame.revealed
                        val spacing = if (compactHeight && shownRevealed == null) Spacing.sm else Spacing.lg
                        when (frame.view) {
                            PhraseView.CHECKING -> {
                                PhraseColumn(spacing) {
                                    RecoveryPhrasePrivacyVisual(
                                        modifier =
                                            Modifier
                                                .align(Alignment.CenterHorizontally)
                                                .padding(vertical = if (compactHeight) Spacing.sm else Spacing.lg),
                                        scale = if (compactHeight) 0.5f else 1f,
                                    )
                                    SettingsAction(
                                        label = stringResource(Res.string.recovery_phrase_show),
                                        busyLabel = stringResource(Res.string.recovery_phrase_checking),
                                        status = SettingsActionStatus.BUSY,
                                        onClick = {},
                                    )
                                }
                            }

                            PhraseView.MISSING -> {
                                PhraseColumn(spacing) {
                                    Text(
                                        stringResource(Res.string.recovery_phrase_missing_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.headingText(),
                                    )
                                    Text(
                                        stringResource(Res.string.recovery_phrase_missing_body),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    SettingsAction(label = stringResource(Res.string.recovery_phrase_enter), onClick = onEnterPhrase)
                                }
                            }

                            PhraseView.UNREADABLE -> {
                                SettingsAction(
                                    label = stringResource(Res.string.recovery_phrase_retry),
                                    status = SettingsActionStatus.FAILED,
                                    error = stringResource(Res.string.recovery_phrase_unreadable),
                                    onClick = onRetry,
                                )
                            }

                            PhraseView.HIDDEN -> {
                                PhraseColumn(spacing) {
                                    @StaticBranch(StaticBranchReason.LayoutStructure)
                                    if (compactHeight) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.md, Alignment.CenterHorizontally),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            RecoveryPhrasePrivacyVisual(scale = 0.5f)
                                            Text(
                                                stringResource(Res.string.recovery_phrase_hidden),
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                                        ) {
                                            RecoveryPhrasePrivacyVisual()
                                            Text(
                                                stringResource(Res.string.recovery_phrase_hidden),
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    val reveal = (frame.state as? RecoveryPhraseUiState.Available)?.reveal ?: PhraseRevealState.Hidden
                                    RevealAction(reveal, onReveal)
                                }
                            }

                            PhraseView.REVEALED -> {
                                val words = shownRevealed?.words.orEmpty()
                                PhraseColumn(spacing) {
                                    SettingsSummaryCard(modifier = Modifier.testTag("recovery-phrase-content")) {
                                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                            PhraseGrid(words, Modifier.fillMaxWidth())
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    Icons.Rounded.VisibilityOff,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(Spacing.lg),
                                                )
                                                Text(
                                                    stringResource(Res.string.recovery_phrase_keep_private),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    CopyPhraseAction(words, onCopy)
                                }
                            }
                        }
                    }
                }
            }
            accountRecovery?.let { recovery ->
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding)) {
                        AccountRecoveryNotice(recovery, onFinishAccountRecovery, onRetryAccountRecovery)
                    }
                }
            }
            item {
                IdentityCustodySection(
                    state = identityCustody,
                    actions = identityCustodyActions,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                )
            }
        }
    }
    if (showInfo) {
        RecoveryPhraseInfoSheet(onDismiss = { showInfo = false })
    }
}

private data class PhraseFrame(
    val state: RecoveryPhraseUiState,
    val revealed: PhraseRevealState.Revealed?,
) {
    val view: PhraseView
        get() =
            when (state) {
                RecoveryPhraseUiState.Checking -> PhraseView.CHECKING
                RecoveryPhraseUiState.NotOnThisDevice -> PhraseView.MISSING
                RecoveryPhraseUiState.Unreadable -> PhraseView.UNREADABLE
                is RecoveryPhraseUiState.Available -> if (revealed == null) PhraseView.HIDDEN else PhraseView.REVEALED
            }
}

private enum class PhraseView { CHECKING, MISSING, UNREADABLE, HIDDEN, REVEALED }

@Composable
private fun PhraseColumn(
    spacing: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
}

@Preview
@Composable
private fun RecoveryPhraseRevealedPreview() {
    RecoveryPhraseContent(
        state = RecoveryPhraseUiState.Available(PhraseRevealState.Revealed(List(12) { "word${it + 1}" })),
        onBack = {},
        onReveal = {},
        onHide = {},
        onEnterPhrase = {},
    )
}
