package app.logdate.client.e2e

import androidx.navigation3.runtime.NavKey
import app.logdate.client.domain.storage.StoredKind
import app.logdate.client.ui.navigation.LocationTimelineDayRoute
import app.logdate.client.ui.navigation.LocationTimelineRoute
import app.logdate.client.ui.navigation.SearchRoute
import app.logdate.feature.core.account.navigation.BlueskySignInRoute
import app.logdate.feature.core.account.navigation.CloudAccountSetupRoute
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.core.navigation.BaseRoute
import app.logdate.feature.core.profile.navigation.ProfileRoute
import app.logdate.feature.core.settings.navigation.AccountSettingsRoute
import app.logdate.feature.core.settings.navigation.AdvancedSettingsRoute
import app.logdate.feature.core.settings.navigation.AndroidAssistantsSettingsRoute
import app.logdate.feature.core.settings.navigation.BirthdaySettingsRoute
import app.logdate.feature.core.settings.navigation.CalendarSyncActivityRoute
import app.logdate.feature.core.settings.navigation.CalendarSyncCalendarsRoute
import app.logdate.feature.core.settings.navigation.CalendarSyncSettingsRoute
import app.logdate.feature.core.settings.navigation.ClearDataSettingsRoute
import app.logdate.feature.core.settings.navigation.CloudPlanRoute
import app.logdate.feature.core.settings.navigation.ConnectedAppsRoute
import app.logdate.feature.core.settings.navigation.DataSettingsRoute
import app.logdate.feature.core.settings.navigation.DayBoundarySettingsRoute
import app.logdate.feature.core.settings.navigation.DeleteAccountRoute
import app.logdate.feature.core.settings.navigation.DeveloperToolsRoute
import app.logdate.feature.core.settings.navigation.DevicesRoute
import app.logdate.feature.core.settings.navigation.EventsCalendarRoute
import app.logdate.feature.core.settings.navigation.EventsSettingsRoute
import app.logdate.feature.core.settings.navigation.ExportSettingsRoute
import app.logdate.feature.core.settings.navigation.HostingRoute
import app.logdate.feature.core.settings.navigation.LabsSettingsRoute
import app.logdate.feature.core.settings.navigation.LibrarySettingsRoute
import app.logdate.feature.core.settings.navigation.LocationAdvancedRoute
import app.logdate.feature.core.settings.navigation.LocationIntervalRoute
import app.logdate.feature.core.settings.navigation.LocationSettingsRoute
import app.logdate.feature.core.settings.navigation.LocationTrackingOptionsRoute
import app.logdate.feature.core.settings.navigation.MemoriesSettingsRoute
import app.logdate.feature.core.settings.navigation.MoveServerRoute
import app.logdate.feature.core.settings.navigation.PeopleDirectoryRoute
import app.logdate.feature.core.settings.navigation.PeopleInboxRoute
import app.logdate.feature.core.settings.navigation.PeopleSettingsRoute
import app.logdate.feature.core.settings.navigation.PersonDetailRoute
import app.logdate.feature.core.settings.navigation.PrivacySettingsRoute
import app.logdate.feature.core.settings.navigation.PublishIdentityRoute
import app.logdate.feature.core.settings.navigation.RecommendationSettingsRoute
import app.logdate.feature.core.settings.navigation.RecoveryPhraseEntrySettingsRoute
import app.logdate.feature.core.settings.navigation.RecoveryPhraseRoute
import app.logdate.feature.core.settings.navigation.ResetAppSettingsRoute
import app.logdate.feature.core.settings.navigation.ResetSettingsRoute
import app.logdate.feature.core.settings.navigation.RewindSettingsRoute
import app.logdate.feature.core.settings.navigation.SettingsRoute
import app.logdate.feature.core.settings.navigation.SignInMethodsRoute
import app.logdate.feature.core.settings.navigation.SoundRecognitionSettingsRoute
import app.logdate.feature.core.settings.navigation.StorageCleanupRoute
import app.logdate.feature.core.settings.navigation.StreakSettingsRoute
import app.logdate.feature.core.settings.navigation.SyncSettingsRoute
import app.logdate.feature.core.settings.navigation.TimelineSettingsRoute
import app.logdate.feature.core.settings.navigation.TranscriptionSettingsRoute
import app.logdate.feature.core.settings.navigation.VoiceNotesSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchCheckConnectionRoute
import app.logdate.feature.core.settings.navigation.WatchLibraryRoute
import app.logdate.feature.core.settings.navigation.WatchMicrophoneRoute
import app.logdate.feature.core.settings.navigation.WatchNotificationSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchRemovalRoute
import app.logdate.feature.core.settings.navigation.WatchSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchTilesRoute
import app.logdate.feature.core.settings.navigation.WatchTroubleshootingRoute
import app.logdate.feature.core.sync.navigation.SyncIssuesRoute
import app.logdate.feature.core.watch.continuity.WatchHandoffRoute
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.events.navigation.EventDetailRoute
import app.logdate.feature.journals.navigation.JournalContentPickerRoute
import app.logdate.feature.journals.navigation.JournalCreationRoute
import app.logdate.feature.journals.navigation.JournalDetailsRoute
import app.logdate.feature.journals.navigation.JournalMergeRoute
import app.logdate.feature.journals.navigation.JournalSettingsRoute
import app.logdate.feature.journals.navigation.JournalsOverviewRoute
import app.logdate.feature.journals.navigation.NoteDetailRoute
import app.logdate.feature.journals.navigation.ShareJournalRoute
import app.logdate.feature.library.navigation.LibraryOverviewRoute
import app.logdate.feature.library.navigation.MediaDetailRoute
import app.logdate.feature.onboarding.navigation.AccountCreation
import app.logdate.feature.onboarding.navigation.AfterFirstEntry
import app.logdate.feature.onboarding.navigation.AppOverview
import app.logdate.feature.onboarding.navigation.BirthdayIntro
import app.logdate.feature.onboarding.navigation.FeatureDayBoundaries
import app.logdate.feature.onboarding.navigation.FeatureLocationTimeline
import app.logdate.feature.onboarding.navigation.FeatureNotifications
import app.logdate.feature.onboarding.navigation.FeatureRecommendations
import app.logdate.feature.onboarding.navigation.FeatureWatch
import app.logdate.feature.onboarding.navigation.FirstEntryImportOffer
import app.logdate.feature.onboarding.navigation.FirstEntryMemorySelection
import app.logdate.feature.onboarding.navigation.MemoryImport
import app.logdate.feature.onboarding.navigation.MemorySelection
import app.logdate.feature.onboarding.navigation.OnboardingComplete
import app.logdate.feature.onboarding.navigation.OnboardingRoute
import app.logdate.feature.onboarding.navigation.OnboardingStart
import app.logdate.feature.onboarding.navigation.PersonalIntro
import app.logdate.feature.onboarding.navigation.RecoveryPhrase
import app.logdate.feature.onboarding.navigation.SignIn
import app.logdate.feature.onboarding.navigation.WelcomeBack
import app.logdate.feature.postcards.navigation.PostcardEditorRoute
import app.logdate.feature.postcards.navigation.PostcardViewerRoute
import app.logdate.feature.print.navigation.BookRoute
import app.logdate.feature.print.navigation.PostcardMailRoute
import app.logdate.feature.print.navigation.PrintOrdersRoute
import app.logdate.feature.print.navigation.StickerSheetRoute
import app.logdate.feature.rewind.navigation.RewindDetailRoute
import app.logdate.feature.stickers.navigation.StickerMakerRoute
import app.logdate.navigation.OnboardingFirstEntryRoute
import app.logdate.navigation.TimelineDetailRoute

/**
 * One instance of every destination registered in `appNavSavedStateConfiguration`, for [RouteSmokeE2ETest].
 *
 * Destinations that point at stored data use an id that does not exist, so each one must draw its not-found,
 * error or empty state rather than nothing. [RouteSmokeCoverageTest] fails when a registered destination is missing
 * here, so a new route cannot skip the smoke suite.
 */
internal object RouteSmokeCases {
    const val MISSING_ID = "00000000-0000-4000-8000-00000000dead"

    val all: List<NavKey> =
        listOf(
            AccountCreation,
            AccountSettingsRoute,
            AdvancedSettingsRoute,
            AfterFirstEntry,
            AndroidAssistantsSettingsRoute,
            AppOverview,
            BaseRoute,
            BirthdayIntro,
            BirthdaySettingsRoute,
            BlueskySignInRoute(),
            BookRoute(),
            CalendarSyncActivityRoute,
            CalendarSyncCalendarsRoute,
            CalendarSyncSettingsRoute,
            ClearDataSettingsRoute,
            CloudAccountSetupRoute(),
            CloudPlanRoute,
            ConnectedAppsRoute,
            DataSettingsRoute,
            DayBoundarySettingsRoute,
            DeleteAccountRoute,
            DeveloperToolsRoute,
            DevicesRoute(),
            EntryEditorRoute(),
            EventDetailRoute(eventId = MISSING_ID),
            EventsCalendarRoute,
            EventsSettingsRoute,
            ExportSettingsRoute,
            FeatureDayBoundaries,
            FeatureLocationTimeline,
            FeatureNotifications,
            FeatureRecommendations,
            FeatureWatch,
            FirstEntryImportOffer,
            FirstEntryMemorySelection,
            HomeRoute,
            HostingRoute,
            JournalContentPickerRoute(journalId = MISSING_ID),
            JournalCreationRoute(),
            JournalDetailsRoute(journalId = MISSING_ID),
            JournalMergeRoute(sourceId = MISSING_ID),
            JournalSettingsRoute(journalId = MISSING_ID),
            JournalsOverviewRoute,
            LabsSettingsRoute,
            LibraryOverviewRoute,
            LibrarySettingsRoute,
            LocationAdvancedRoute,
            LocationIntervalRoute,
            LocationSettingsRoute,
            LocationTimelineDayRoute(dateIso = "2026-12-01"),
            LocationTimelineRoute,
            LocationTrackingOptionsRoute,
            MediaDetailRoute(id = MISSING_ID),
            MemoriesSettingsRoute,
            MemoryImport,
            MemorySelection,
            MoveServerRoute,
            NoteDetailRoute(noteId = MISSING_ID),
            OnboardingComplete,
            OnboardingFirstEntryRoute,
            OnboardingRoute,
            OnboardingStart,
            PeopleDirectoryRoute,
            PeopleInboxRoute,
            PeopleSettingsRoute,
            PersonDetailRoute(personId = MISSING_ID),
            PersonalIntro,
            PostcardEditorRoute(),
            PostcardMailRoute(photoUri = "file:///missing/photo.jpg"),
            PostcardViewerRoute(postcardId = MISSING_ID),
            PrintOrdersRoute,
            PrivacySettingsRoute,
            ProfileRoute,
            PublishIdentityRoute,
            RecommendationSettingsRoute,
            RecoveryPhrase,
            RecoveryPhraseEntrySettingsRoute,
            RecoveryPhraseRoute,
            ResetAppSettingsRoute,
            ResetSettingsRoute,
            RewindDetailRoute(id = MISSING_ID),
            RewindSettingsRoute,
            SearchRoute(),
            SettingsRoute(),
            ShareJournalRoute(journalId = MISSING_ID),
            SignIn,
            SignInMethodsRoute,
            SoundRecognitionSettingsRoute,
            StickerMakerRoute(),
            StickerSheetRoute(),
            StorageCleanupRoute(kind = StoredKind.Photos),
            StreakSettingsRoute,
            SyncIssuesRoute,
            SyncSettingsRoute,
            TimelineDetailRoute(dateIso = "2026-12-01"),
            TimelineSettingsRoute,
            TranscriptionSettingsRoute,
            VoiceNotesSettingsRoute,
            WatchCheckConnectionRoute,
            WatchHandoffRoute(noteId = MISSING_ID),
            WatchLibraryRoute,
            WatchMicrophoneRoute,
            WatchNotificationSettingsRoute,
            WatchRemovalRoute,
            WatchSettingsRoute,
            WatchTilesRoute,
            WatchTroubleshootingRoute,
            WelcomeBack,
        )
}
