@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.atmosphere

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import app.logdate.client.repository.account.ConnectedApp
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsEntityAvatar
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SimpleSettingsItem
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.connected_apps_open_app_a11y
import logdate.client.feature.core.generated.resources.discover_app_bluesky_description
import logdate.client.feature.core.generated.resources.discover_app_bluesky_name
import logdate.client.feature.core.generated.resources.discover_app_flashes_description
import logdate.client.feature.core.generated.resources.discover_app_flashes_name
import logdate.client.feature.core.generated.resources.discover_app_grain_description
import logdate.client.feature.core.generated.resources.discover_app_grain_name
import logdate.client.feature.core.generated.resources.discover_app_leaflet_description
import logdate.client.feature.core.generated.resources.discover_app_leaflet_name
import logdate.client.feature.core.generated.resources.discover_app_smoke_signal_description
import logdate.client.feature.core.generated.resources.discover_app_smoke_signal_name
import logdate.client.feature.core.generated.resources.discover_apps_section_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Directory section listing Atmosphere apps people can explore outside LogDate. */
@Composable
internal fun DiscoverAtmosphereSection(
    apps: List<DiscoverAppEntry>,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    SettingsSection(
        title = stringResource(Res.string.discover_apps_section_title),
        modifier = modifier,
    ) {
        apps.forEach { entry ->
            val name = stringResource(entry.nameRes)
            SimpleSettingsItem(
                title = name,
                description = stringResource(entry.descriptionRes),
                leadingContent = {
                    SettingsEntityAvatar(
                        label = name,
                        size = SettingsDefaults.IconBadgeSize,
                        containerColor = appTonalColor(name, entry.tonalSlot),
                    )
                },
                onClick = { uriHandler.openUri(entry.url) },
                action = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = stringResource(Res.string.connected_apps_open_app_a11y, name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(SettingsDefaults.IconSize),
                    )
                },
            )
        }
    }
}

internal data class DiscoverAppEntry(
    val matchKeys: List<String>,
    val hostMatch: String,
    val nameRes: StringResource,
    val descriptionRes: StringResource,
    val url: String,
    val tonalSlot: AppTonalSlot,
)

internal fun filterDiscoverApps(connectedApps: List<ConnectedApp>): List<DiscoverAppEntry> {
    if (connectedApps.isEmpty()) return AtmosphereDirectory
    val connectedNames = connectedApps.map { it.clientName.trim().lowercase() }
    val connectedIds = connectedApps.map { it.clientId.trim().lowercase() }
    return AtmosphereDirectory.filterNot { entry ->
        connectedIds.any { id -> id.contains(entry.hostMatch) } ||
            connectedNames.any { name -> entry.matchKeys.any { key -> name.contains(key) } }
    }
}

private val AtmosphereDirectory =
    listOf(
        DiscoverAppEntry(
            matchKeys = listOf("grain"),
            hostMatch = "grain.social",
            nameRes = Res.string.discover_app_grain_name,
            descriptionRes = Res.string.discover_app_grain_description,
            url = "https://grain.social",
            tonalSlot = AppTonalSlot.Sage,
        ),
        DiscoverAppEntry(
            matchKeys = listOf("flashes"),
            hostMatch = "flashes.blue",
            nameRes = Res.string.discover_app_flashes_name,
            descriptionRes = Res.string.discover_app_flashes_description,
            url = "https://flashes.blue",
            tonalSlot = AppTonalSlot.Plum,
        ),
        DiscoverAppEntry(
            matchKeys = listOf("leaflet"),
            hostMatch = "leaflet.pub",
            nameRes = Res.string.discover_app_leaflet_name,
            descriptionRes = Res.string.discover_app_leaflet_description,
            url = "https://leaflet.pub",
            tonalSlot = AppTonalSlot.Tertiary,
        ),
        DiscoverAppEntry(
            matchKeys = listOf("smoke signal", "smokesignal"),
            hostMatch = "smokesignal.events",
            nameRes = Res.string.discover_app_smoke_signal_name,
            descriptionRes = Res.string.discover_app_smoke_signal_description,
            url = "https://smokesignal.events",
            tonalSlot = AppTonalSlot.Secondary,
        ),
        DiscoverAppEntry(
            matchKeys = listOf("bluesky"),
            hostMatch = "bsky.app",
            nameRes = Res.string.discover_app_bluesky_name,
            descriptionRes = Res.string.discover_app_bluesky_description,
            url = "https://bsky.app",
            tonalSlot = AppTonalSlot.Primary,
        ),
    )
