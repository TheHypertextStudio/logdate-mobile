package app.logdate.wear.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.logdate.wear.R
import app.logdate.wear.v2.theme.LogDateWearTheme
import app.logdate.wear.v2.ui.LoadingMessage
import app.logdate.wear.v2.ui.MarkTone

/**
 * What the watch shows if storage takes longer to open than the splash screen lasts. Startup retries
 * on its own until it opens, so there is nothing to tap and no way for this screen to fail.
 */
@Composable
internal fun WearStartupScreen() {
    LogDateWearTheme {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            LoadingMessage(
                text = stringResource(R.string.wear_startup_opening),
                icon = Icons.Rounded.AutoStories,
                tone = MarkTone.Primary,
            )
        }
    }
}
