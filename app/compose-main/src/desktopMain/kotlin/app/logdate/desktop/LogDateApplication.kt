package app.logdate.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.window.ApplicationScope
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason

@Suppress("ktlint:standard:function-naming")
@Composable
fun ApplicationScope.LogDateApplication(state: LogDateApplicationState) {
    LaunchedEffect(state.shouldExitApplication) {
        if (state.shouldExitApplication) {
            exitApplication()
        }
    }

    if (state.shouldExitApplication) {
        return
    }

    for (window in state.windows) {
        key(window) {
            @StaticBranch(StaticBranchReason.Platform)
            when (window) {
                is MainWindowState -> {
                    MainWindow(
                        appState = state,
                        state = window,
                    )
                }

                is EntryEditorWindowState -> {
                    EntryEditorWindow(
                        appState = state,
                        state = window,
                    )
                }
            }
        }
    }
}
