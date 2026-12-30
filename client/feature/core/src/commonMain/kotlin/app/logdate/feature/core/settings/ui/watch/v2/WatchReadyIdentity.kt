@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import app.logdate.feature.core.settings.ui.watch.WatchLinkLine
import app.logdate.feature.core.settings.ui.watch.WatchStatus
import app.logdate.ui.common.MaterialCard
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsIconBadge
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_companion_versions
import logdate.client.feature.core.generated.resources.watch_connected
import logdate.client.feature.core.generated.resources.watch_link_on_its_own
import logdate.client.feature.core.generated.resources.watch_link_through_phone
import logdate.client.feature.core.generated.resources.watch_out_of_range
import logdate.client.feature.core.generated.resources.watch_sync_now
import logdate.client.feature.core.generated.resources.watch_sync_pending
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun WatchReadyIdentity(
    status: WatchStatus.Ready,
    onRequestSync: (() -> Unit)? = null,
) {
    val largeText = LocalDensity.current.fontScale >= 1.6f
    MaterialCard(
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        contentPadding = SettingsDefaults.CardPadding,
    ) {
        @StaticBranch(StaticBranchReason.LayoutStructure)
        if (largeText) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                WatchIdentityBadge()
                WatchIdentityCopy(status, onRequestSync = onRequestSync)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                WatchIdentityBadge()
                WatchIdentityCopy(status, Modifier.weight(1f), onRequestSync = onRequestSync)
            }
        }
    }
}

@Composable
private fun WatchIdentityBadge() {
    SettingsIconBadge(
        icon = Icons.Rounded.Watch,
        modifier = Modifier.testTag("watch_identity_icon"),
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    )
}

@Composable
private fun WatchIdentityCopy(
    status: WatchStatus.Ready,
    modifier: Modifier = Modifier,
    onRequestSync: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val dotColor =
        if (status.nearby) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.5f)
        }
    Column(modifier = modifier, verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(Spacing.sm).background(dotColor, CircleShape))
            Text(
                stringResource(if (status.nearby) Res.string.watch_connected else Res.string.watch_out_of_range),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.headingText(),
            )
        }
        Text(
            status.watchName.replace('_', ' '),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Presence(value = status.link) { link ->
            Text(
                stringResource(
                    if (link ==
                        WatchLinkLine.THROUGH_PHONE
                    ) {
                        Res.string.watch_link_through_phone
                    } else {
                        Res.string.watch_link_on_its_own
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        val versions =
            if (status.watchVersion != null && status.phoneVersion != null && status.watchVersion != status.phoneVersion) {
                status.watchVersion to status.phoneVersion
            } else {
                null
            }
        Presence(value = versions) { (watchVersion, phoneVersion) ->
            Text(
                stringResource(Res.string.watch_companion_versions, watchVersion, phoneVersion),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        val waiting = status.sync?.waiting ?: 0
        Presence(value = waiting.takeIf { it > 0 }) { shownWaiting ->
            Text(
                stringResource(Res.string.watch_sync_pending, shownWaiting),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Presence(value = onRequestSync.takeIf { waiting > 0 && status.nearby }) { requestSync ->
            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    requestSync()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(Res.string.watch_sync_now), modifier = Modifier.padding(start = Spacing.xs))
            }
        }
    }
}
