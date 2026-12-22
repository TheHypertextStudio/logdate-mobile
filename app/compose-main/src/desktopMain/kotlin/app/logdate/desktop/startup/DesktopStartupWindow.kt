@file:Suppress("ktlint:standard:function-naming")

package app.logdate.desktop.startup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import app.logdate.desktop.toKeyShortcut
import app.logdate.ui.keyboard.KeyChord
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.delay
import logdate.app.composemain.generated.resources.Res
import logdate.app.composemain.generated.resources.desktop_menu_file
import logdate.app.composemain.generated.resources.desktop_menu_quit
import logdate.app.composemain.generated.resources.desktop_startup_already_open
import logdate.app.composemain.generated.resources.desktop_startup_already_open_title
import logdate.app.composemain.generated.resources.desktop_startup_journal_unreadable
import logdate.app.composemain.generated.resources.desktop_startup_key_unavailable
import logdate.app.composemain.generated.resources.desktop_startup_opening
import logdate.app.composemain.generated.resources.desktop_startup_problem_title
import logdate.app.composemain.generated.resources.desktop_startup_retry
import logdate.app.composemain.generated.resources.desktop_startup_retrying
import logdate.app.composemain.generated.resources.desktop_window_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The window shown while the journal opens, and in place of the app when it cannot be opened. */
@Composable
internal fun DesktopStartupWindow(
    state: DesktopStartupState,
    onRetry: () -> Unit,
    onQuit: () -> Unit,
) {
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(OPENING_WINDOW_DELAY_MS)
        isSlow = true
    }
    Window(
        onCloseRequest = onQuit,
        // Most journals open at once, and a window that flashes past before the app looks like a fault.
        visible = isSlow || state is DesktopStartupState.Blocked,
        state = rememberWindowState(width = 560.dp, height = 360.dp, position = WindowPosition(Alignment.Center)),
        title = stringResource(Res.string.desktop_window_title),
    ) {
        MenuBar {
            Menu(stringResource(Res.string.desktop_menu_file), mnemonic = 'F') {
                Item(
                    stringResource(Res.string.desktop_menu_quit),
                    shortcut = KeyChord(Key.Q, primary = true).toKeyShortcut(),
                    onClick = onQuit,
                )
            }
        }
        LogDateTheme(dynamicColor = false) { DesktopStartupContent(state, onRetry, onQuit) }
    }
}

@Composable
internal fun DesktopStartupContent(
    state: DesktopStartupState,
    onRetry: () -> Unit,
    onQuit: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        ContentSwap(
            targetState = state as? DesktopStartupState.Blocked,
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center,
            // A retry keeps the explanation on screen and only changes the button.
            contentKey = { it?.problem },
        ) { blocked ->
            if (blocked == null) {
                Text(
                    stringResource(Res.string.desktop_startup_opening),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            } else {
                StartupProblem(blocked, onRetry, onQuit)
            }
        }
    }
}

@Composable
private fun StartupProblem(
    blocked: DesktopStartupState.Blocked,
    onRetry: () -> Unit,
    onQuit: () -> Unit,
) {
    val retryFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    // Focusing the button scrolls to it, which would push the explanation out of a window too short for both.
    LaunchedEffect(scroll.maxValue, blocked.retrying) {
        if (scroll.maxValue == 0 && !blocked.retrying) retryFocus.requestFocus()
    }
    Column(
        Modifier.widthIn(max = 480.dp).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(blocked.problem.title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(blocked.problem.explanation), style = MaterialTheme.typography.bodyLarge)
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onQuit) { Text(stringResource(Res.string.desktop_menu_quit)) }
            Button(onClick = onRetry, enabled = !blocked.retrying, modifier = Modifier.focusRequester(retryFocus)) {
                Text(stringResource(if (blocked.retrying) Res.string.desktop_startup_retrying else Res.string.desktop_startup_retry))
            }
        }
    }
}

private val DesktopStartupProblem.title: StringResource
    get() =
        when (this) {
            DesktopStartupProblem.ALREADY_OPEN -> Res.string.desktop_startup_already_open_title
            DesktopStartupProblem.JOURNAL_UNREADABLE, DesktopStartupProblem.KEY_UNAVAILABLE -> Res.string.desktop_startup_problem_title
        }

private val DesktopStartupProblem.explanation: StringResource
    get() =
        when (this) {
            DesktopStartupProblem.ALREADY_OPEN -> Res.string.desktop_startup_already_open
            DesktopStartupProblem.JOURNAL_UNREADABLE -> Res.string.desktop_startup_journal_unreadable
            DesktopStartupProblem.KEY_UNAVAILABLE -> Res.string.desktop_startup_key_unavailable
        }

private const val OPENING_WINDOW_DELAY_MS = 400L
