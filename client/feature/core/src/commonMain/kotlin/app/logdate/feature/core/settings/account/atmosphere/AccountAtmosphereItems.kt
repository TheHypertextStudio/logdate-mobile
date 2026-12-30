@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.atmosphere

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import app.logdate.client.repository.account.PublicationState
import app.logdate.ui.common.SettingsNavigationItem
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.connected_apps_entry_description_count
import logdate.client.feature.core.generated.resources.connected_apps_entry_description_default
import logdate.client.feature.core.generated.resources.connected_apps_entry_title
import logdate.client.feature.core.generated.resources.identity_publish_check_status_title
import logdate.client.feature.core.generated.resources.identity_publish_entry_title
import logdate.client.feature.core.generated.resources.identity_publish_review_again_title
import logdate.client.feature.core.generated.resources.identity_publish_status_attention
import logdate.client.feature.core.generated.resources.identity_publish_status_pending
import logdate.client.feature.core.generated.resources.identity_publish_status_private
import logdate.client.feature.core.generated.resources.identity_publish_status_public
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Account navigation row opening the full-stage public identity flow. */
@Composable
internal fun PublishIdentityAccountItem(
    publicationState: PublicationState,
    username: String,
    onClick: () -> Unit,
) {
    val handle = formattedHandle(username)
    SettingsNavigationItem(
        title =
            stringResource(
                when (publicationState) {
                    PublicationState.PENDING -> Res.string.identity_publish_check_status_title
                    PublicationState.NEEDS_ATTENTION -> Res.string.identity_publish_review_again_title
                    else -> Res.string.identity_publish_entry_title
                },
            ),
        description =
            stringResource(
                when (publicationState) {
                    PublicationState.PRIVATE -> Res.string.identity_publish_status_private
                    PublicationState.PENDING -> Res.string.identity_publish_status_pending
                    PublicationState.PUBLIC -> Res.string.identity_publish_status_public
                    PublicationState.NEEDS_ATTENTION -> Res.string.identity_publish_status_attention
                },
                handle,
            ),
        icon = { Icon(Icons.Rounded.Public, contentDescription = null) },
        onClick = onClick,
    )
}

/** Account navigation row opening the Connected apps destination. */
@Composable
internal fun ConnectedAppsAccountItem(
    connectedAppCount: Int?,
    onClick: () -> Unit,
) {
    SettingsNavigationItem(
        title = stringResource(Res.string.connected_apps_entry_title),
        description =
            if (connectedAppCount != null && connectedAppCount > 0) {
                pluralStringResource(Res.plurals.connected_apps_entry_description_count, connectedAppCount, connectedAppCount)
            } else {
                stringResource(Res.string.connected_apps_entry_description_default)
            },
        icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
        onClick = onClick,
    )
}
