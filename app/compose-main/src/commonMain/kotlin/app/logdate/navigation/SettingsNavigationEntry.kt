@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.logdate.client.repository.search.SearchContentType
import app.logdate.client.ui.navigation.SearchRoute
import app.logdate.feature.core.account.navigation.CloudAccountSetupRoute
import app.logdate.feature.core.navigation.BaseRoute
import app.logdate.feature.core.profile.navigation.ProfileRoute
import app.logdate.feature.core.settings.account.plan.StorageReview
import app.logdate.feature.core.settings.navigation.SettingsActivityCategories
import app.logdate.feature.core.settings.navigation.WatchNotificationSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchTroubleshootingRoute
import app.logdate.feature.core.settings.navigation.closeSettingsPage
import app.logdate.feature.core.settings.navigation.leaveSettings
import app.logdate.feature.core.settings.navigation.navigateToSettingsCategory
import app.logdate.feature.core.settings.navigation.settingsEntries
import app.logdate.feature.core.settings.navigation.watchEntries
import app.logdate.feature.core.watch.continuity.watchHandoffEntries
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.events.navigation.EventDetailRoute
import app.logdate.feature.journals.navigation.navigateToNoteDetail
import app.logdate.feature.library.navigation.LibraryOverviewRoute

internal fun EntryProviderScope<NavKey>.settingsAndWatchEntries(
    backStack: NavBackStack<NavKey>,
    settingsTwoPanes: Boolean,
    placesEnabled: Boolean?,
) {
    val settingsCategories =
        settingsEntries(
            onBack = { backStack.closeSettingsPage(settingsTwoPanes) },
            onLeaveSettings = { backStack.leaveSettings() },
            onResetApp = {
                backStack.clear()
                backStack.add(BaseRoute)
            },
            onNavigateToProfile = { backStack.add(ProfileRoute) },
            onNavigateToCloudAccountCreation = {
                backStack.add(CloudAccountSetupRoute(startOnSignIn = false))
            },
            onNavigateToSignIn = {
                backStack.add(CloudAccountSetupRoute(startOnSignIn = true))
            },
            onNavigateToEvent = { backStack.add(EventDetailRoute(it.toString())) },
            onNavigateToWatch =
                if (isWatchSupported) {
                    { backStack.pushIfNotTop(WatchSettingsRoute) }
                } else {
                    null
                },
            onNavigateTo = { route -> backStack.add(route) },
            onNavigateToCategory = { backStack.navigateToSettingsCategory(it) },
            onOpenLocationTimeline = placesLocationAction(placesEnabled, backStack),
            onReviewStorage = { kind ->
                backStack.add(
                    when (kind) {
                        StorageReview.Photos, StorageReview.Videos -> {
                            LibraryOverviewRoute
                        }

                        StorageReview.Recordings -> {
                            SearchRoute(typeFtsValues = listOf(SearchContentType.TRANSCRIPTION.ftsValue))
                        }

                        StorageReview.WrittenEntries -> {
                            SearchRoute(typeFtsValues = listOf(SearchContentType.TEXT_NOTE.ftsValue))
                        }
                    },
                )
            },
        )
    watchNavigationEntries(
        backStack = backStack,
        settingsCategories = settingsCategories,
        settingsTwoPanes = settingsTwoPanes,
    )
}

private fun EntryProviderScope<NavKey>.watchNavigationEntries(
    backStack: NavBackStack<NavKey>,
    settingsCategories: SettingsActivityCategories,
    settingsTwoPanes: Boolean,
) {
    if (isWatchSupported) {
        watchEntries(
            categories = settingsCategories,
            onNavigateToDetail = { backStack.pushIfNotTop(it) },
            onBack = { backStack.closeSettingsPage(settingsTwoPanes) },
            onNavigateToNotifications = { backStack.pushIfNotTop(WatchNotificationSettingsRoute) },
            onNavigateToTroubleshooting = { backStack.pushIfNotTop(WatchTroubleshootingRoute) },
        )
    }
    watchHandoffEntries(
        onOpenDay = { day ->
            backStack.removeLastOrNull()
            backStack.add(TimelineDetailRoute(day.toString()))
        },
        onOpenEditor = { id ->
            backStack.removeLastOrNull()
            backStack.add(EntryEditorRoute(entryId = id))
        },
        onOpenPlayback = { id ->
            backStack.removeLastOrNull()
            backStack.navigateToNoteDetail(id)
        },
        onBack = { backStack.goBack() },
    )
}
