package app.logdate.wear.presentation.memories

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.wear.R
import app.logdate.wear.playback.AudioOutputState
import app.logdate.wear.presentation.recording.formatDuration
import app.logdate.wear.presentation.timeline.WearPlaybackUiState
import app.logdate.wear.presentation.timeline.formatDayLabel
import app.logdate.wear.v2.playon.OutputPicker
import app.logdate.wear.v2.playon.OutputPickerRoute
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

@Composable
fun WearMemoryPlayerScreen(
    noteId: Uuid,
    viewModel: WearMemoryPlayerViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val outputPicker: OutputPicker = koinInject()
    LaunchedEffect(noteId) { viewModel.open(noteId) }
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }

    WearMemoryPlayerContent(
        state = state,
        onPlayPause = viewModel::onPlayPause,
        onSkipBack = viewModel::onSkipBack,
        onSkipForward = viewModel::onSkipForward,
        onChooseOutput = { outputPicker.open() },
        canChooseOutput = outputPicker.route != OutputPickerRoute.NONE,
    )
}

@Composable
internal fun WearMemoryPlayerContent(
    state: MemoryPlayerUiState,
    onPlayPause: () -> Unit = {},
    onSkipBack: () -> Unit = {},
    onSkipForward: () -> Unit = {},
    onChooseOutput: () -> Unit = {},
    canChooseOutput: Boolean = true,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
) {
    ScreenScaffold(timeText = { TimeText() }) {
        Presence(value = state.playback as? WearPlaybackUiState.Active, axis = PresenceAxis.None) { active ->
            CircularProgressIndicator(
                progress = { active.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxSize().padding(PROGRESS_RING_INSET),
            )
        }
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ContentSwap(
                targetState = state,
                contentAlignment = Alignment.Center,
                contentKey = { !it.isLoaded to (it.memory == null) },
            ) { shown ->
                val memory = shown.memory
                when {
                    !shown.isLoaded -> {}

                    memory == null -> {
                        PlayerMessage(stringResource(R.string.wear_memory_not_found))
                    }

                    else -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            PlayerBody(shown, memory, timeZone, onPlayPause, onSkipBack, onSkipForward, onChooseOutput, canChooseOutput)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerBody(
    state: MemoryPlayerUiState,
    memory: VoiceMemoryItem,
    timeZone: TimeZone,
    onPlayPause: () -> Unit,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onChooseOutput: () -> Unit,
    canChooseOutput: Boolean,
) {
    val playback = state.playback
    val active = playback as? WearPlaybackUiState.Active
    val blocked = playback is WearPlaybackUiState.BlockedOutput || state.output is AudioOutputState.Unavailable
    val controlsEnabled = active != null

    // With the output button below, the player is taller than it is wide at the top, so it sits lower
    // to keep its first line clear of the clock and the curve.
    Spacer(Modifier.height(if (canChooseOutput) TOP_CLEARANCE else 0.dp))
    Box(modifier = Modifier.heightIn(min = HEADER_MIN_HEIGHT).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        PlayerHeader(playback = playback, blocked = blocked, memory = memory, title = memoryTitle(memory, timeZone))
    }
    ButtonGroup(
        modifier =
            Modifier
                .fillMaxWidth(CONTROLS_WIDTH_FRACTION)
                .padding(vertical = 4.dp),
    ) {
        val backSource = remember { MutableInteractionSource() }
        val playSource = remember { MutableInteractionSource() }
        val forwardSource = remember { MutableInteractionSource() }
        PlayerSideButton(
            icon = Icons.Default.Replay10,
            description = R.string.wear_player_skip_back,
            enabled = controlsEnabled,
            onClick = onSkipBack,
            interactionSource = backSource,
            modifier = Modifier.weight(SIDE_WEIGHT).animateWidth(backSource),
        )
        PlayButton(
            playback = playback,
            blocked = blocked,
            onPlayPause = onPlayPause,
            interactionSource = playSource,
            modifier = Modifier.weight(PLAY_WEIGHT).animateWidth(playSource),
        )
        PlayerSideButton(
            icon = Icons.Default.Forward10,
            description = R.string.wear_player_skip_forward,
            enabled = controlsEnabled,
            onClick = onSkipForward,
            interactionSource = forwardSource,
            modifier = Modifier.weight(SIDE_WEIGHT).animateWidth(forwardSource),
        )
    }
    // Four buttons in one row are too narrow to tap on a small watch, so this one has its own.
    @StaticBranch(StaticBranchReason.Platform)
    if (canChooseOutput) {
        PlayerSideButton(
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            description = R.string.wear_audio_output,
            enabled = true,
            onClick = onChooseOutput,
            interactionSource = remember { MutableInteractionSource() },
            modifier = Modifier.width(SIDE_BUTTON_SIZE),
        )
    }
}

@Composable
private fun PlayButton(
    playback: WearPlaybackUiState,
    blocked: Boolean,
    onPlayPause: () -> Unit,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    val active = playback as? WearPlaybackUiState.Active
    val (icon, description) =
        when {
            active != null && !active.isPaused -> Icons.Default.Pause to R.string.wear_player_pause
            else -> Icons.Default.PlayArrow to R.string.wear_player_play
        }
    IconButton(
        onClick = onPlayPause,
        enabled = !blocked && playback !is WearPlaybackUiState.Preparing,
        modifier = modifier.height(PLAY_BUTTON_SIZE),
        interactionSource = interactionSource,
        shapes = IconButtonDefaults.animatedShapes(),
        colors =
            IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
    ) {
        Icon(imageVector = icon, contentDescription = stringResource(description), modifier = Modifier.size(32.dp))
    }
}

@Composable
private fun PlayerSideButton(
    icon: ImageVector,
    description: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(SIDE_BUTTON_SIZE),
        interactionSource = interactionSource,
        shapes = IconButtonDefaults.animatedShapes(),
        colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Icon(imageVector = icon, contentDescription = stringResource(description), modifier = Modifier.size(20.dp))
    }
}

/** The position over the recording's date, or what to do when it can't play. */
@Composable
private fun PlayerHeader(
    playback: WearPlaybackUiState,
    blocked: Boolean,
    memory: VoiceMemoryItem,
    title: String,
) {
    ContentSwap(
        targetState = PlayerStatusState(playback, blocked),
        contentAlignment = Alignment.BottomCenter,
        contentKey = { it.key },
    ) { shown ->
        when {
            shown.blocked -> {
                PlayerMessage(stringResource(R.string.wear_playback_choose_output))
            }

            shown.playback is WearPlaybackUiState.Preparing -> {
                TitledStatus(title) { PlayerMessage(stringResource(R.string.wear_playback_preparing_audio)) }
            }

            shown.playback is WearPlaybackUiState.Error -> {
                PlayerMessage(stringResource(R.string.wear_playback_retry_download))
            }

            shown.playback is WearPlaybackUiState.Active -> {
                val position = (memory.durationMs * shown.playback.progress).toLong()
                TitledStatus(title) {
                    Text(
                        text = stringResource(R.string.wear_player_position, formatDuration(position), formatDuration(memory.durationMs)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            else -> {
                TitledStatus(title) { PlayerMessage(formatDuration(memory.durationMs)) }
            }
        }
    }
}

/** The wider date goes second, where a round screen has more room for it. */
@Composable
private fun TitledStatus(
    title: String,
    status: @Composable () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        status()
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

private data class PlayerStatusState(
    val playback: WearPlaybackUiState,
    val blocked: Boolean,
) {
    /** The status line shown, so the playing position updates in place. */
    val key: Int
        get() =
            when {
                blocked -> 0
                playback is WearPlaybackUiState.Preparing -> 1
                playback is WearPlaybackUiState.Error -> 2
                playback is WearPlaybackUiState.Active -> 3
                else -> 4
            }
}

@Composable
private fun PlayerMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 2,
        modifier = Modifier.padding(horizontal = 24.dp),
    )
}

@Composable
private fun memoryTitle(
    memory: VoiceMemoryItem,
    timeZone: TimeZone,
): String {
    val day = memory.createdAt.toLocalDateTime(timeZone).date
    return "${formatDayLabel(day)}, ${formatMemoryTime(memory, timeZone)}"
}

private val TOP_CLEARANCE = 16.dp
private val HEADER_MIN_HEIGHT = 34.dp
private val PLAY_BUTTON_SIZE = 56.dp
private val SIDE_BUTTON_SIZE = 48.dp
private val PROGRESS_RING_INSET = 2.dp

/** With the weights below, the side buttons are at least 48dp wide on a 192dp screen. */
private const val CONTROLS_WIDTH_FRACTION = 0.9f
private const val SIDE_WEIGHT = 0.75f
private const val PLAY_WEIGHT = 1f
