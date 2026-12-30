package app.logdate.feature.core.settings.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.permissions.rememberContactsPermissionState
import app.logdate.feature.core.assistants.AndroidAssistantsScreen
import app.logdate.feature.core.people.ui.PeopleDirectoryScreen
import app.logdate.feature.core.people.ui.PeopleInboxScreen
import app.logdate.feature.core.people.ui.PeopleSettingsScreen
import app.logdate.feature.core.people.ui.PersonDetailScreen
import app.logdate.feature.core.settings.account.AccountDestinations
import app.logdate.feature.core.settings.account.AccountScreen
import app.logdate.feature.core.settings.account.atmosphere.ConnectedAppsScreen
import app.logdate.feature.core.settings.account.atmosphere.PublishIdentityScreen
import app.logdate.feature.core.settings.account.atmosphere.SignInMethodsWithAppPasswords
import app.logdate.feature.core.settings.account.delete.DeleteAccountScreen
import app.logdate.feature.core.settings.account.hosting.HostingScreen
import app.logdate.feature.core.settings.account.migration.BlueskyMigrationScreen
import app.logdate.feature.core.settings.account.move.MoveServerScreen
import app.logdate.feature.core.settings.account.plan.CloudPlanScreen
import app.logdate.feature.core.settings.account.plan.StorageReview
import app.logdate.feature.core.settings.account.plan.cleanup.StorageCleanupScreen
import app.logdate.feature.core.settings.account.recovery.RecoveryPhraseScreen
import app.logdate.feature.core.settings.ui.AdvancedSettingsScreen
import app.logdate.feature.core.settings.ui.AudioModelSettingsScreen
import app.logdate.feature.core.settings.ui.AudioSettingsCapability
import app.logdate.feature.core.settings.ui.BirthdaySettingsScreen
import app.logdate.feature.core.settings.ui.ClearDataSettingsScreen
import app.logdate.feature.core.settings.ui.DataSettingsScreen
import app.logdate.feature.core.settings.ui.DayBoundarySettingsScreen
import app.logdate.feature.core.settings.ui.DeveloperToolsScreen
import app.logdate.feature.core.settings.ui.ExportSettingsScreen
import app.logdate.feature.core.settings.ui.LibrarySettingsScreen
import app.logdate.feature.core.settings.ui.LocationIntervalScreen
import app.logdate.feature.core.settings.ui.LocationSettingsScreen
import app.logdate.feature.core.settings.ui.LocationTrackingOptionsScreen
import app.logdate.feature.core.settings.ui.MemoriesSettingsScreen
import app.logdate.feature.core.settings.ui.PrivacySettingsScreen
import app.logdate.feature.core.settings.ui.RecommendationSettingsScreen
import app.logdate.feature.core.settings.ui.RecoveryPhraseEntrySettingsScreen
import app.logdate.feature.core.settings.ui.ReminderSettingsFix
import app.logdate.feature.core.settings.ui.ResetAppSettingsScreen
import app.logdate.feature.core.settings.ui.ResetSettingsScreen
import app.logdate.feature.core.settings.ui.SettingsOverviewScreen
import app.logdate.feature.core.settings.ui.StreakSettingsScreen
import app.logdate.feature.core.settings.ui.SyncSettingsScreen
import app.logdate.feature.core.settings.ui.TimelineSettingsScreen
import app.logdate.feature.core.settings.ui.VoiceNotesSettingsScreen
import app.logdate.feature.core.settings.ui.devices.DevicesScreen
import app.logdate.feature.core.settings.ui.labs.LabsSettingsScreen
import app.logdate.feature.core.settings.ui.rememberFirstSettingsCategoryRoute
import app.logdate.feature.events.ui.calendar.EventsCalendarScreen
import app.logdate.feature.events.ui.calendarsync.CalendarSyncActivityScreen
import app.logdate.feature.events.ui.calendarsync.CalendarSyncCalendarsScreen
import app.logdate.feature.events.ui.calendarsync.CalendarSyncSettingsScreen
import app.logdate.feature.events.ui.settings.EventsSettingsScreen
import app.logdate.feature.journals.navigation.JournalMergeRoute
import app.logdate.feature.journals.navigation.NoteDetailRoute
import app.logdate.feature.rewind.ui.settings.RewindSettingsScreen
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.ViewModelsPerVisit
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

internal data class DataSettingsNavigationCallbacks(
    val onNavigateToCloudAccountCreation: () -> Unit,
    val onNavigateToSignIn: () -> Unit,
)

internal fun dataSettingsNavigationCallbacks(
    onNavigateToCloudAccountCreation: () -> Unit,
    onNavigateToSignIn: () -> Unit,
) = DataSettingsNavigationCallbacks(
    onNavigateToCloudAccountCreation = onNavigateToCloudAccountCreation,
    onNavigateToSignIn = onNavigateToSignIn,
)

/**
 * Registers every entry under the Settings umbrella — overview, sub-pages, devices, location
 * sub-screens, people directory + inbox + person detail, events / calendar-sync / rewind
 * settings. Internal sub-navigation between settings screens is handled by this orchestrator;
 * callers only supply lambdas for transitions that leave the settings flow.
 *
 * @param onBack pop the current settings entry off the back stack
 * @param onResetApp invoked from `ResetAppSettings` when the user confirms a full reset
 * @param onNavigateToProfile launch the profile screen from the settings overview tile
 * @param onNavigateToCloudAccountCreation launch the cloud-account onboarding flow at step 1
 * @param onNavigateToSignIn launch the cloud-account onboarding flow on the sign-in step
 * @param onNavigateToEvent open an event's detail screen (used from the events calendar /
 *   calendar-sync activity log)
 * @param onNavigateToWatch supply a callback to expose the Watch tile in settings; pass `null`
 *   to hide it (iOS / desktop)
 * @param onNavigateToNotifications same shape as [onNavigateToWatch] but for the
 *   Notifications tile (currently unwired on every platform)
 * @param onNavigateToCategory open a Settings category from the overview, replacing the category
 *   page already open beside it
 * @param onOpenLocationTimeline exposes history browsing only when available; capture settings remain independent
 * @param onLeaveSettings leave Settings from the overview, whichever category is open beside it
 * @return the overview as the list that accompanies every Settings page, for entries registered
 *   outside this function
 */
fun EntryProviderScope<NavKey>.settingsEntries(
    onBack: () -> Unit,
    onResetApp: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToCloudAccountCreation: () -> Unit,
    onNavigateToSignIn: () -> Unit,
    onNavigateToEvent: (Uuid) -> Unit,
    onNavigateToWatch: (() -> Unit)? = null,
    onNavigateToNotifications: (() -> Unit)? = null,
    onNavigateTo: (NavKey) -> Unit,
    onNavigateToCategory: (NavKey) -> Unit = onNavigateTo,
    onOpenLocationTimeline: (() -> Unit)? = null,
    onReviewStorage: ((StorageReview) -> Unit)? = null,
    onLeaveSettings: () -> Unit = onBack,
): SettingsActivityCategories {
    val categories =
        SettingsActivityCategories(
            firstCategory = { rememberFirstSettingsCategoryRoute(hasWatch = onNavigateToWatch != null) },
        ) { section ->
            SettingsOverviewScreen(
                selectedSection = section,
                onBack = onLeaveSettings,
                onNavigateToProfile = onNavigateToProfile,
                onNavigateToAccount = { onNavigateToCategory(AccountSettingsRoute) },
                onNavigateToDevices = { onNavigateToCategory(DevicesRoute()) },
                onNavigateToWatch = onNavigateToWatch?.let { { onNavigateToCategory(WatchSettingsRoute) } },
                onNavigateToReset = { onNavigateToCategory(ResetSettingsRoute) },
                onNavigateToLocation = { onNavigateToCategory(LocationSettingsRoute) },
                onNavigateToPrivacy = { onNavigateToCategory(PrivacySettingsRoute) },
                onNavigateToLibrarySettings = { onNavigateToCategory(LibrarySettingsRoute) },
                onNavigateToMemories = { onNavigateToCategory(MemoriesSettingsRoute) },
                onNavigateToVoiceNotes = { onNavigateToCategory(VoiceNotesSettingsRoute) },
                onNavigateToNotifications = onNavigateToNotifications?.let { { onNavigateToCategory(WatchNotificationSettingsRoute) } },
                onNavigateToStreaks = { onNavigateToCategory(StreakSettingsRoute) },
                onNavigateToRewindSettings = { onNavigateToCategory(RewindSettingsRoute) },
                onNavigateToEventsSettings = { onNavigateToCategory(EventsSettingsRoute) },
                onNavigateToPeopleSettings = { onNavigateToCategory(PeopleSettingsRoute) },
                onNavigateToTimeline = { onNavigateToCategory(TimelineSettingsRoute) },
                onNavigateToSync = { onNavigateToCategory(SyncSettingsRoute) },
                onNavigateToExport = { onNavigateToCategory(ExportSettingsRoute) },
                onNavigateToAbout = { onNavigateToCategory(AdvancedSettingsRoute) },
                onNavigateToCloudAccountCreation = onNavigateToCloudAccountCreation,
                onNavigateToSignIn = onNavigateToSignIn,
            )
        }
    taggedEntry<SettingsRoute>(
        metadata = ActivityPresentation.SettingsRoot.asMetadata() + (SETTINGS_CATEGORIES_METADATA_KEY to categories),
    ) {
        categories.content(null)
    }
    taggedEntry<AccountSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Account, categories, isCategoryRoot = true) + ViewModelsPerVisit,
    ) {
        AccountScreen(
            destinations =
                AccountDestinations(
                    onBack = onBack,
                    onProfile = onNavigateToProfile,
                    onSignInMethods = { onNavigateTo(SignInMethodsRoute) },
                    onRecoveryPhrase = { onNavigateTo(RecoveryPhraseRoute) },
                    onHosting = { onNavigateTo(HostingRoute) },
                    onPlan = { onNavigateTo(CloudPlanRoute) },
                    onPublishIdentity = { onNavigateTo(PublishIdentityRoute) },
                    onConnectedApps = { onNavigateTo(ConnectedAppsRoute) },
                    onDeleteAccount = { onNavigateTo(DeleteAccountRoute) },
                    onSignIn = onNavigateToSignIn,
                    onCreateAccount = onNavigateToCloudAccountCreation,
                ),
        )
    }
    taggedEntry<SignInMethodsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Account, categories) + ViewModelsPerVisit) {
        SignInMethodsWithAppPasswords(onBack = onBack)
    }
    taggedEntry<RecoveryPhraseRoute>(metadata = settingsDetailMetadata(SettingsCategory.Account, categories) + ViewModelsPerVisit) {
        RecoveryPhraseScreen(
            onBack = onBack,
            onEnterPhrase = { onNavigateTo(RecoveryPhraseEntrySettingsRoute) },
        )
    }
    taggedEntry<HostingRoute>(metadata = settingsDetailMetadata(SettingsCategory.Account, categories) + ViewModelsPerVisit) {
        HostingScreen(
            onBack = onBack,
            onMoveAccount = { onNavigateTo(MoveServerRoute) },
            onMoveAtmosphereAccount = { onNavigateTo(BlueskyMigrationRoute) },
        )
    }
    // StepScaffold wizard runs full-stage (no settingsDetailMetadata), matching MoveServerRoute.
    taggedEntry<PublishIdentityRoute>(metadata = ViewModelsPerVisit) {
        PublishIdentityScreen(onBack = onBack)
    }
    taggedEntry<ConnectedAppsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Account, categories) + ViewModelsPerVisit) {
        ConnectedAppsScreen(onBack = onBack)
    }
    taggedEntry<CloudPlanRoute>(metadata = settingsDetailMetadata(SettingsCategory.Account, categories) + ViewModelsPerVisit) {
        // The clean-up page replaces the Library and search as where a kind of stored thing opens.
        val flags = koinInject<FeatureFlagStore>()
        val cleanUp by remember(flags) { flags.observe(FeatureFlag.STORAGE_CLEANUP) }
            .collectAsStateWithLifecycle(FeatureFlag.STORAGE_CLEANUP.defaultEnabled)
        CloudPlanScreen(
            onBack = onBack,
            onReview = onReviewStorage,
            onCleanUp = if (cleanUp) ({ kind -> onNavigateTo(StorageCleanupRoute(kind)) }) else null,
        )
    }
    taggedEntry<StorageCleanupRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Account, categories) + ViewModelsPerVisit,
    ) { route ->
        StorageCleanupScreen(kind = route.kind, onBack = onBack)
    }
    taggedEntry<MoveServerRoute>(metadata = ViewModelsPerVisit) {
        MoveServerScreen(onClose = onBack)
    }
    taggedEntry<BlueskyMigrationRoute>(metadata = settingsDetailMetadata(SettingsCategory.Account, categories) + ViewModelsPerVisit) {
        BlueskyMigrationScreen(onClose = onBack)
    }
    taggedEntry<DeleteAccountRoute>(metadata = settingsDetailMetadata(SettingsCategory.Account, categories) + ViewModelsPerVisit) {
        DeleteAccountScreen(onBack = onBack, onDeviceErased = onResetApp)
    }
    taggedEntry<PrivacySettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Privacy, categories, isCategoryRoot = true),
    ) {
        PrivacySettingsScreen(
            onBack = onBack,
            onNavigateToLocationSettings = { onNavigateTo(LocationSettingsRoute) },
            onNavigateToAndroidAssistants = { onNavigateTo(AndroidAssistantsSettingsRoute) },
        )
    }
    taggedEntry<AndroidAssistantsSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Privacy, categories)) {
        AndroidAssistantsScreen(onBack = onBack)
    }
    taggedEntry<DataSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Backup, categories)) {
        val cloudCallbacks =
            dataSettingsNavigationCallbacks(
                onNavigateToCloudAccountCreation = onNavigateToCloudAccountCreation,
                onNavigateToSignIn = onNavigateToSignIn,
            )
        DataSettingsScreen(
            onBack = onBack,
            onNavigateToCloudAccountCreation = cloudCallbacks.onNavigateToCloudAccountCreation,
            onNavigateToSignIn = cloudCallbacks.onNavigateToSignIn,
            onNavigateToRecoveryPhrase = { onNavigateTo(RecoveryPhraseEntrySettingsRoute) },
        )
    }
    taggedEntry<AdvancedSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.About, categories, isCategoryRoot = true),
    ) {
        AdvancedSettingsScreen(
            onBack = onBack,
            onNavigateToDeveloperTools = { onNavigateTo(DeveloperToolsRoute) },
            onNavigateToLabs = { onNavigateTo(LabsSettingsRoute) },
        )
    }
    taggedEntry<DeveloperToolsRoute>(metadata = settingsDetailMetadata(SettingsCategory.About, categories)) {
        DeveloperToolsScreen(onBack = onBack)
    }
    taggedEntry<LabsSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.About, categories)) {
        LabsSettingsScreen(onBack = onBack)
    }
    taggedEntry<LocationSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Location, categories, isCategoryRoot = true),
    ) {
        LocationSettingsScreen(
            onBack = onBack,
            onOpenLocationTimeline = onOpenLocationTimeline,
            onNavigateToTrackingOptions = { onNavigateTo(LocationTrackingOptionsRoute) },
            onNavigateToInterval = { onNavigateTo(LocationIntervalRoute) },
        )
    }
    taggedEntry<LocationTrackingOptionsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Location, categories)) {
        LocationTrackingOptionsScreen(onBack = onBack)
    }
    taggedEntry<LocationIntervalRoute>(metadata = settingsDetailMetadata(SettingsCategory.Location, categories)) {
        LocationIntervalScreen(onBack = onBack)
    }
    taggedEntry<LocationAdvancedRoute>(metadata = settingsDetailMetadata(SettingsCategory.Location, categories)) {
        DeveloperToolsScreen(onBack = onBack)
    }
    taggedEntry<MemoriesSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Memories, categories, isCategoryRoot = true),
    ) {
        MemoriesSettingsScreen(
            onBack = onBack,
            onNavigateToRecommendations = { onNavigateTo(RecommendationSettingsRoute) },
        )
    }
    taggedEntry<VoiceNotesSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.VoiceNotes, categories, isCategoryRoot = true),
    ) {
        VoiceNotesSettingsScreen(
            onBack = onBack,
            onOpenTranscription = { onNavigateTo(TranscriptionSettingsRoute) },
            onOpenSoundRecognition = { onNavigateTo(SoundRecognitionSettingsRoute) },
        )
    }
    taggedEntry<TranscriptionSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.VoiceNotes, categories)) {
        AudioModelSettingsScreen(AudioSettingsCapability.Transcription, onBack)
    }
    taggedEntry<SoundRecognitionSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.VoiceNotes, categories)) {
        AudioModelSettingsScreen(AudioSettingsCapability.SoundRecognition, onBack)
    }
    taggedEntry<StreakSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Streaks, categories, isCategoryRoot = true),
    ) {
        StreakSettingsScreen(onBack = onBack)
    }
    taggedEntry<TimelineSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Timeline, categories, isCategoryRoot = true),
    ) {
        TimelineSettingsScreen(
            onBack = onBack,
            onNavigateToDayBoundary = { onNavigateTo(DayBoundarySettingsRoute) },
        )
    }
    taggedEntry<DayBoundarySettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Timeline, categories)) {
        DayBoundarySettingsScreen(onBack = onBack)
    }
    taggedEntry<SyncSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Backup, categories, isCategoryRoot = true),
    ) {
        SyncSettingsScreen(
            onBack = onBack,
            onNavigateToCloudAccountCreation = onNavigateToCloudAccountCreation,
            onNavigateToSignIn = onNavigateToSignIn,
            onNavigateToRecoveryPhrase = { onNavigateTo(RecoveryPhraseEntrySettingsRoute) },
            onNavigateToExport = { onNavigateTo(ExportSettingsRoute) },
            onReviewSavedEdits = { onNavigateTo(app.logdate.feature.core.sync.navigation.SyncIssuesRoute) },
            onRecoverJournalMerge = { operation ->
                onNavigateTo(JournalMergeRoute(operation.sourceId.toString(), operation.operationId.toString()))
            },
        )
    }
    taggedEntry<RecoveryPhraseEntrySettingsRoute> {
        RecoveryPhraseEntrySettingsScreen(
            onBack = onBack,
            onRecovered = onBack,
        )
    }
    taggedEntry<ExportSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Export, categories, isCategoryRoot = true),
    ) {
        ExportSettingsScreen(onBack = onBack)
    }
    taggedEntry<LibrarySettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Library, categories, isCategoryRoot = true),
    ) {
        LibrarySettingsScreen(onBack = onBack)
    }
    taggedEntry<ResetSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Reset, categories, isCategoryRoot = true),
    ) {
        ResetSettingsScreen(
            onBack = onBack,
            onNavigateToClearData = { onNavigateTo(ClearDataSettingsRoute) },
            onNavigateToResetApp = { onNavigateTo(ResetAppSettingsRoute) },
        )
    }
    taggedEntry<ClearDataSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Reset, categories)) {
        ClearDataSettingsScreen(onBack = onBack)
    }
    taggedEntry<ResetAppSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Reset, categories)) {
        ResetAppSettingsScreen(
            onBack = onBack,
            onAppReset = onResetApp,
        )
    }
    taggedEntry<BirthdaySettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Account, categories)) {
        BirthdaySettingsScreen(onBack = onBack)
    }
    taggedEntry<RecommendationSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Memories, categories)) {
        RecommendationSettingsScreen(
            onBack = onBack,
            onReminderFix = { fix ->
                when (fix) {
                    ReminderSettingsFix.PLACES -> onNavigateTo(LocationSettingsRoute)
                    ReminderSettingsFix.STREAKS -> onNavigateTo(StreakSettingsRoute)
                    ReminderSettingsFix.SLEEP -> onNavigateTo(DayBoundarySettingsRoute)
                    ReminderSettingsFix.NOTIFICATIONS -> Unit
                }
            },
        )
    }
    taggedEntry<DevicesRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Devices, categories, isCategoryRoot = true),
    ) {
        DevicesScreen(onBackClick = onBack, onNavigateToWatch = onNavigateToWatch)
    }
    taggedEntry<RewindSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Rewind, categories, isCategoryRoot = true),
    ) {
        RewindSettingsScreen(onBack = onBack)
    }
    taggedEntry<EventsSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.Events, categories, isCategoryRoot = true),
    ) {
        AvailableFeatureRoute(FeatureFlag.EVENTS, onExit = onBack) {
            EventsSettingsScreen(
                onBack = onBack,
                onNavigateToCalendar = { onNavigateTo(EventsCalendarRoute) },
                onNavigateToCalendarSync = { onNavigateTo(CalendarSyncSettingsRoute) },
            )
        }
    }
    taggedEntry<EventsCalendarRoute>(metadata = settingsDetailMetadata(SettingsCategory.Events, categories)) {
        AvailableFeatureRoute(FeatureFlag.EVENTS, onExit = onBack) {
            EventsCalendarScreen(
                onBack = onBack,
                onNavigateToEvent = onNavigateToEvent,
            )
        }
    }
    taggedEntry<CalendarSyncSettingsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Events, categories)) {
        AvailableFeatureRoute(FeatureFlag.EVENTS, onExit = onBack) {
            CalendarSyncSettingsScreen(
                onBack = onBack,
                onNavigateToCalendars = { onNavigateTo(CalendarSyncCalendarsRoute) },
                onNavigateToActivity = { onNavigateTo(CalendarSyncActivityRoute) },
            )
        }
    }
    taggedEntry<CalendarSyncCalendarsRoute>(metadata = settingsDetailMetadata(SettingsCategory.Events, categories)) {
        AvailableFeatureRoute(FeatureFlag.EVENTS, onExit = onBack) {
            CalendarSyncCalendarsScreen(onBack = onBack)
        }
    }
    taggedEntry<CalendarSyncActivityRoute>(metadata = settingsDetailMetadata(SettingsCategory.Events, categories)) {
        AvailableFeatureRoute(FeatureFlag.EVENTS, onExit = onBack) {
            CalendarSyncActivityScreen(
                onBack = onBack,
                onNavigateToEvent = onNavigateToEvent,
            )
        }
    }
    taggedEntry<PeopleSettingsRoute>(
        metadata = settingsDetailMetadata(SettingsCategory.People, categories, isCategoryRoot = true),
    ) {
        FeatureRoute(FeatureFlag.PEOPLE, onExit = onBack) {
            val contactsPermissionState = rememberContactsPermissionState()
            PeopleSettingsScreen(
                onBack = onBack,
                onBrowsePeople = { onNavigateTo(PeopleDirectoryRoute) },
                onOpenReviewInbox = { onNavigateTo(PeopleInboxRoute) },
                contactsPermissionState = contactsPermissionState,
            )
        }
    }
    taggedEntry<PeopleDirectoryRoute>(metadata = settingsDetailMetadata(SettingsCategory.People, categories)) {
        FeatureRoute(FeatureFlag.PEOPLE, onExit = onBack) {
            PeopleDirectoryScreen(
                onBack = onBack,
                onOpenPerson = { onNavigateTo(PersonDetailRoute(it)) },
            )
        }
    }
    taggedEntry<PeopleInboxRoute>(metadata = settingsDetailMetadata(SettingsCategory.People, categories)) {
        FeatureRoute(FeatureFlag.PEOPLE, onExit = onBack) {
            PeopleInboxScreen(onBack = onBack)
        }
    }
    taggedEntry<PersonDetailRoute>(metadata = settingsDetailMetadata(SettingsCategory.People, categories)) { route ->
        FeatureRoute(FeatureFlag.PEOPLE, onExit = onBack) {
            PersonDetailScreen(
                personId = Uuid.parse(route.personId),
                onBack = onBack,
                onOpenEntry = { entryId -> onNavigateTo(NoteDetailRoute(entryId)) },
            )
        }
    }
    return categories
}

/** Closes a route whose feature is not available, as soon as the route opens. */
@Composable
@Suppress("ktlint:standard:function-naming")
internal fun ExitDeferredRoute(onBack: () -> Unit) {
    LaunchedEffect(Unit) { onBack() }
}
