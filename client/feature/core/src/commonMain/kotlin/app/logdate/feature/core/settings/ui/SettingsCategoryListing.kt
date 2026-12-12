@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey
import app.logdate.client.domain.identity.ObserveUserIdentityUseCase
import app.logdate.feature.core.settings.navigation.SettingsCategory
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.about_logdate
import logdate.client.feature.core.generated.resources.account_title
import logdate.client.feature.core.generated.resources.devices
import logdate.client.feature.core.generated.resources.events_settings
import logdate.client.feature.core.generated.resources.export_and_import
import logdate.client.feature.core.generated.resources.library_settings
import logdate.client.feature.core.generated.resources.location_settings
import logdate.client.feature.core.generated.resources.memories
import logdate.client.feature.core.generated.resources.people_title
import logdate.client.feature.core.generated.resources.privacy_and_security
import logdate.client.feature.core.generated.resources.reset
import logdate.client.feature.core.generated.resources.rewind_settings_overview_title
import logdate.client.feature.core.generated.resources.streaks
import logdate.client.feature.core.generated.resources.sync_and_backup
import logdate.client.feature.core.generated.resources.timeline_settings
import logdate.client.feature.core.generated.resources.voice_notes_settings
import logdate.client.feature.core.generated.resources.watch_settings
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * The Settings categories in the order the overview lists their rows, top to bottom.
 */
internal val settingsOverviewOrder: List<SettingsCategory> =
    listOf(
        SettingsCategory.Memories,
        SettingsCategory.VoiceNotes,
        SettingsCategory.Timeline,
        SettingsCategory.Streaks,
        SettingsCategory.Rewind,
        SettingsCategory.Events,
        SettingsCategory.People,
        SettingsCategory.Library,
        SettingsCategory.Privacy,
        SettingsCategory.Account,
        SettingsCategory.Devices,
        SettingsCategory.Location,
        SettingsCategory.Watch,
        SettingsCategory.Backup,
        SettingsCategory.Export,
        SettingsCategory.Reset,
        SettingsCategory.About,
    )

/**
 * Whether the overview lists the Account or Devices row: once the person is signed in, and while that
 * section is the open one so a direct link keeps its row.
 */
internal fun isAccountRowListed(
    isAuthenticated: Boolean,
    category: SettingsCategory,
    selectedSection: String?,
): Boolean = isAuthenticated || category.id == selectedSection

private enum class OverviewGroup { Personal, Privacy, Data, About }

private fun SettingsCategory.overviewGroup(): OverviewGroup =
    when (this) {
        SettingsCategory.Memories, SettingsCategory.VoiceNotes, SettingsCategory.Timeline, SettingsCategory.Streaks,
        SettingsCategory.Rewind, SettingsCategory.Events, SettingsCategory.People, SettingsCategory.Library,
        -> OverviewGroup.Personal

        SettingsCategory.Privacy, SettingsCategory.Account, SettingsCategory.Devices, SettingsCategory.Location,
        SettingsCategory.Watch,
        -> OverviewGroup.Privacy

        SettingsCategory.Backup, SettingsCategory.Export, SettingsCategory.Reset -> OverviewGroup.Data

        SettingsCategory.About -> OverviewGroup.About
    }

/**
 * The index, among the overview list's items, of the group that holds [sectionId]'s row; null when
 * the id names no category. The identity card is the first item and the device cards, when shown,
 * the second.
 */
internal fun overviewItemIndex(
    sectionId: String,
    hasDeviceCards: Boolean,
): Int? {
    val category = SettingsCategory.entries.firstOrNull { it.id == sectionId } ?: return null
    return 1 + (if (hasDeviceCards) 1 else 0) + category.overviewGroup().ordinal
}

/**
 * What decides which category rows the Settings overview lists for this person.
 *
 * @param isAuthenticated whether the person is signed in to LogDate Cloud
 * @param showEvents whether Events has launched and is turned on
 * @param showPeople whether People is turned on in Labs
 * @param hasWatch whether this platform offers watch settings
 */
internal data class SettingsCategoryVisibility(
    val isAuthenticated: Boolean,
    val showEvents: Boolean,
    val showPeople: Boolean,
    val hasWatch: Boolean,
) {
    /** Whether the overview lists a row for [category] while [selectedSection] is open. */
    fun isListed(
        category: SettingsCategory,
        selectedSection: String?,
    ): Boolean =
        when (category) {
            SettingsCategory.Account, SettingsCategory.Devices -> {
                isAccountRowListed(
                    isAuthenticated,
                    category,
                    selectedSection,
                )
            }

            SettingsCategory.Events -> {
                showEvents
            }

            SettingsCategory.People -> {
                showPeople
            }

            SettingsCategory.Watch -> {
                hasWatch
            }

            else -> {
                true
            }
        }

    /** The first category the overview lists, which is the page Settings opens beside the list. */
    fun firstListed(): SettingsCategory? = settingsOverviewOrder.firstOrNull { isListed(it, selectedSection = null) }
}

/**
 * The route of the first category the overview lists for this person, or null until it is known.
 *
 * @param hasWatch whether this platform offers watch settings
 */
@Composable
internal fun rememberFirstSettingsCategoryRoute(
    hasWatch: Boolean,
    observeUserIdentity: ObserveUserIdentityUseCase = koinInject(),
    featureSwitches: FeatureSwitches = koinInject(),
): NavKey? {
    val identity by remember(observeUserIdentity) { observeUserIdentity() }.collectAsState(initial = null)
    val optionalRows = rememberOptionalSettingsRows(featureSwitches)
    return SettingsCategoryVisibility(
        isAuthenticated = identity?.isAuthenticated == true,
        showEvents = optionalRows.events,
        showPeople = optionalRows.people,
        hasWatch = hasWatch,
    ).firstListed()?.route
}

@Composable
internal fun settingsCategoryTitle(category: SettingsCategory): String =
    when (category) {
        SettingsCategory.Account -> stringResource(Res.string.account_title)
        SettingsCategory.Memories -> stringResource(Res.string.memories)
        SettingsCategory.VoiceNotes -> stringResource(Res.string.voice_notes_settings)
        SettingsCategory.Timeline -> stringResource(Res.string.timeline_settings)
        SettingsCategory.Streaks -> stringResource(Res.string.streaks)
        SettingsCategory.Rewind -> stringResource(Res.string.rewind_settings_overview_title)
        SettingsCategory.Events -> stringResource(Res.string.events_settings)
        SettingsCategory.People -> stringResource(Res.string.people_title)
        SettingsCategory.Library -> stringResource(Res.string.library_settings)
        SettingsCategory.Privacy -> stringResource(Res.string.privacy_and_security)
        SettingsCategory.Devices -> stringResource(Res.string.devices)
        SettingsCategory.Location -> stringResource(Res.string.location_settings)
        SettingsCategory.Watch -> stringResource(Res.string.watch_settings)
        SettingsCategory.Backup -> stringResource(Res.string.sync_and_backup)
        SettingsCategory.Export -> stringResource(Res.string.export_and_import)
        SettingsCategory.Reset -> stringResource(Res.string.reset)
        SettingsCategory.About -> stringResource(Res.string.about_logdate)
    }
