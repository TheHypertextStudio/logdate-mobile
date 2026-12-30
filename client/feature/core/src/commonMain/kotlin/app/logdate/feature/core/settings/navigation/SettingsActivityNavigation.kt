package app.logdate.feature.core.settings.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.asMetadata

const val SETTINGS_CATEGORIES_METADATA_KEY = "logdate.settingsCategories"
const val SETTINGS_CATEGORY_ROOT_METADATA_KEY = "logdate.settingsCategoryRoot"

/**
 * The Settings list that accompanies every Settings page: the overview, which is also the Settings
 * root.
 *
 * @param firstCategory the route of the first category the list shows for this person, which opens
 *   beside the list when Settings opens with room for two panes; null until it is known
 * @param content the list, given the id of the open category, or null when none is open
 */
class SettingsActivityCategories(
    val firstCategory: @Composable () -> NavKey? = { null },
    val content: @Composable (String?) -> Unit,
)

enum class SettingsCategory(
    val id: String,
    val route: NavKey,
) {
    Account("account", AccountSettingsRoute),
    Memories("memories", MemoriesSettingsRoute),
    VoiceNotes("voice-notes", VoiceNotesSettingsRoute),
    Timeline("timeline", TimelineSettingsRoute),
    Streaks("streaks", StreakSettingsRoute),
    Rewind("rewind", RewindSettingsRoute),
    Events("events", EventsSettingsRoute),
    People("people", PeopleSettingsRoute),
    Library("library", LibrarySettingsRoute),
    Privacy("privacy", PrivacySettingsRoute),
    Devices("devices", DevicesRoute()),
    Location("location", LocationSettingsRoute),
    Watch("watch", WatchSettingsRoute),
    Backup("backup", SyncSettingsRoute),
    Export("export", ExportSettingsRoute),
    Reset("reset", ResetSettingsRoute),
    About("about", AdvancedSettingsRoute),
}

fun settingsDetailMetadata(
    category: SettingsCategory,
    categories: SettingsActivityCategories,
    isCategoryRoot: Boolean = false,
): Map<String, Any> =
    ActivityPresentation.SettingsDetail(category.id).asMetadata() +
        (SETTINGS_CATEGORIES_METADATA_KEY to categories) +
        (SETTINGS_CATEGORY_ROOT_METADATA_KEY to isCategoryRoot)

fun NavKey.settingsCategory(): SettingsCategory? =
    when (this) {
        AccountSettingsRoute, SignInMethodsRoute, RecoveryPhraseRoute, HostingRoute, PublishIdentityRoute, ConnectedAppsRoute,
        MoveServerRoute, BlueskyMigrationRoute, DeleteAccountRoute, RecoveryPhraseEntrySettingsRoute,
        CloudPlanRoute, is StorageCleanupRoute,
        -> SettingsCategory.Account

        MemoriesSettingsRoute, RecommendationSettingsRoute -> SettingsCategory.Memories

        VoiceNotesSettingsRoute -> SettingsCategory.VoiceNotes

        TimelineSettingsRoute, DayBoundarySettingsRoute -> SettingsCategory.Timeline

        StreakSettingsRoute -> SettingsCategory.Streaks

        RewindSettingsRoute -> SettingsCategory.Rewind

        EventsSettingsRoute, EventsCalendarRoute, CalendarSyncSettingsRoute,
        CalendarSyncCalendarsRoute, CalendarSyncActivityRoute,
        -> SettingsCategory.Events

        PeopleSettingsRoute, PeopleDirectoryRoute, PeopleInboxRoute, is PersonDetailRoute -> SettingsCategory.People

        LibrarySettingsRoute -> SettingsCategory.Library

        PrivacySettingsRoute, AndroidAssistantsSettingsRoute -> SettingsCategory.Privacy

        is DevicesRoute -> SettingsCategory.Devices

        LocationSettingsRoute, LocationTrackingOptionsRoute, LocationIntervalRoute,
        LocationAdvancedRoute,
        -> SettingsCategory.Location

        WatchSettingsRoute,
        WatchNotificationSettingsRoute,
        WatchTroubleshootingRoute,
        WatchRemovalRoute,
        WatchTilesRoute,
        WatchCheckConnectionRoute,
        WatchMicrophoneRoute,
        WatchLibraryRoute,
        -> SettingsCategory.Watch

        SyncSettingsRoute, DataSettingsRoute -> SettingsCategory.Backup

        ExportSettingsRoute -> SettingsCategory.Export

        ResetSettingsRoute, ClearDataSettingsRoute, ResetAppSettingsRoute -> SettingsCategory.Reset

        AdvancedSettingsRoute, DeveloperToolsRoute, LabsSettingsRoute -> SettingsCategory.About

        BirthdaySettingsRoute -> SettingsCategory.Account

        else -> null
    }

fun NavBackStack<NavKey>.navigateToSettingsCategory(route: NavKey) {
    val category = route.settingsCategory() ?: return
    if (lastOrNull()?.settingsCategory() == category) return
    while (lastOrNull()?.settingsCategory() != null) removeAt(lastIndex)
    add(route)
}

/**
 * Closes the open Settings page. With [twoPanes], where the list is already beside the page, a
 * category page closes together with the Settings root beneath it, so Settings is left. The last page on
 * the back stack stays, because navigation can't show an empty one.
 */
fun NavBackStack<NavKey>.closeSettingsPage(twoPanes: Boolean) {
    if (size <= 1) return
    val closed = removeAt(lastIndex)
    if (!twoPanes || closed.settingsCategory() == null) return
    if (size > 1 && lastOrNull() is SettingsRoute) removeAt(lastIndex)
}

/** Leaves Settings: closes every Settings page and the Settings root on top of the back stack, down to its last page. */
fun NavBackStack<NavKey>.leaveSettings() {
    while (size > 1 && (last() is SettingsRoute || last().settingsCategory() != null)) removeAt(lastIndex)
}

/**
 * Opens [route], the first category of the list, beside the Settings root when the root is on top
 * of the back stack. Does nothing once a category page is open, so it never replaces a page the
 * person chose or closed.
 */
fun NavBackStack<NavKey>.openDefaultSettingsCategory(route: NavKey) {
    if (lastOrNull() !is SettingsRoute) return
    navigateToSettingsCategory(route)
}
