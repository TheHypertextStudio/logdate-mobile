@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepSecondaryButton
import app.logdate.ui.watch.WatchSetupProvider
import app.logdate.ui.watch.rememberWatchSetupLauncher
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_system_setup
import logdate.client.feature.core.generated.resources.watch_system_setup_choose
import logdate.client.feature.core.generated.resources.watch_system_setup_close
import logdate.client.feature.core.generated.resources.watch_system_setup_failed
import logdate.client.feature.core.generated.resources.watch_system_setup_galaxy
import logdate.client.feature.core.generated.resources.watch_system_setup_other
import logdate.client.feature.core.generated.resources.watch_system_setup_other_help
import logdate.client.feature.core.generated.resources.watch_system_setup_pixel
import org.jetbrains.compose.resources.stringResource

/** How the manufacturer setup button looks where it sits. */
internal enum class WatchSystemSetupStyle {
    /** A plain button inside a card. */
    Plain,

    /** A step's main action. */
    StepPrimary,

    /** A step's other action, in plain text under the main one. */
    StepSecondary,
}

/** Manufacturer setup precedes LogDate's separate companion association permission. */
@Composable
internal fun WatchSystemSetupButton(
    label: String? = null,
    style: WatchSystemSetupStyle = WatchSystemSetupStyle.Plain,
    launcher: ((WatchSetupProvider) -> Boolean)? = rememberWatchSetupLauncher(),
) {
    var choosing by remember { mutableStateOf(false) }
    var manufacturerHelp by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val text = label ?: stringResource(Res.string.watch_system_setup)
    ContentSwap(targetState = style, contentAlignment = Alignment.TopCenter, label = "watch_system_setup_button") { shownStyle ->
        when (shownStyle) {
            WatchSystemSetupStyle.StepPrimary -> {
                StepPrimaryButton(text, onClick = { choosing = true }, enabled = launcher != null)
            }

            WatchSystemSetupStyle.StepSecondary -> {
                StepSecondaryButton(text, onClick = { choosing = true }, enabled = launcher != null)
            }

            WatchSystemSetupStyle.Plain -> {
                Button(onClick = { choosing = true }, enabled = launcher != null, shapes = ButtonDefaults.shapes()) { Text(text) }
            }
        }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(Res.string.watch_system_setup_choose), modifier = Modifier.headingText()) },
            text = {
                Column {
                    WatchSetupProvider.entries.forEach { provider ->
                        SimpleSettingsItem(
                            title =
                                stringResource(
                                    if (provider ==
                                        WatchSetupProvider.PIXEL
                                    ) {
                                        Res.string.watch_system_setup_pixel
                                    } else {
                                        Res.string.watch_system_setup_galaxy
                                    },
                                ),
                            description = "",
                            onClick = {
                                failed = launcher?.invoke(provider) != true
                                if (!failed) choosing = false
                            },
                            action = {},
                        )
                    }
                    SimpleSettingsItem(
                        title = stringResource(Res.string.watch_system_setup_other),
                        description = "",
                        onClick = {
                            choosing = false
                            manufacturerHelp = true
                        },
                        action = {},
                    )
                    Presence(visible = failed) {
                        Text(stringResource(Res.string.watch_system_setup_failed), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { choosing = false },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(Res.string.watch_system_setup_close)) }
            },
        )
    }
    if (manufacturerHelp) {
        AlertDialog(
            onDismissRequest = { manufacturerHelp = false },
            title = { Text(stringResource(Res.string.watch_system_setup_other), modifier = Modifier.headingText()) },
            text = { Text(stringResource(Res.string.watch_system_setup_other_help)) },
            confirmButton = {
                TextButton(
                    onClick = { manufacturerHelp = false },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(Res.string.watch_system_setup_close)) }
            },
        )
    }
}
