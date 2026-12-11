package app.logdate.wear.presentation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.SdCardAlert
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.logdate.ui.motion.ContentSwap
import app.logdate.wear.R
import app.logdate.wear.launch.WearStartupState
import app.logdate.wear.v2.permissions.openStorageSettings
import app.logdate.wear.v2.theme.LogDateWearTheme
import app.logdate.wear.v2.theme.WearShapes
import app.logdate.wear.v2.ui.LoadingMessage
import app.logdate.wear.v2.ui.MarkTone
import app.logdate.wear.v2.ui.StatusMessage
import io.github.aakira.napier.Napier

/**
 * What the watch shows until its journal opens. Startup handles every cause itself except two the
 * person ends: a full watch (open storage) and a journal from a newer version (update). Both check
 * again when the person comes back to the app.
 */
@Composable
internal fun WearStartupScreen(state: WearStartupState = WearStartupState.Loading) {
    val context = LocalContext.current
    LogDateWearTheme {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            ContentSwap(targetState = state, label = "startup") { shown ->
                when (shown) {
                    WearStartupState.StorageFull -> {
                        FixMessage(
                            text = stringResource(R.string.wear_startup_storage_full),
                            icon = Icons.Rounded.SdCardAlert,
                            shape = WearShapes.Burst,
                            action = stringResource(R.string.wear_startup_storage_full_action),
                            onAction = { openStorageSettings(context) },
                        )
                    }

                    WearStartupState.NeedsUpdate -> {
                        FixMessage(
                            text = stringResource(R.string.wear_startup_needs_update),
                            icon = Icons.Rounded.SystemUpdate,
                            shape = WearShapes.Sunny,
                            action = stringResource(R.string.wear_startup_needs_update_action),
                            onAction = { openStoreListing(context) },
                        )
                    }

                    WearStartupState.Loading, WearStartupState.Ready -> {
                        LoadingMessage(
                            text = stringResource(R.string.wear_startup_opening),
                            icon = Icons.Rounded.AutoStories,
                            tone = MarkTone.Primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FixMessage(
    text: String,
    icon: ImageVector,
    shape: RoundedPolygon,
    action: String,
    onAction: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StatusMessage(text = text, icon = icon, shape = shape, tone = MarkTone.Error, live = true)
        Button(onClick = onAction, label = { Text(action) })
    }
}

/** Opens this app's store page on the watch, where the update is. */
private fun openStoreListing(context: Context) {
    val listing = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}"))
    try {
        context.startActivity(listing.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Napier.e("No store on this watch to update the app from", e)
    }
}
