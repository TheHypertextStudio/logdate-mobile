@file:OptIn(ExperimentalSharedTransitionApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.datastore.featureflags.PHONE_ACTIVITY_CONSENT_STORE
import app.logdate.client.repository.search.SearchContentType
import app.logdate.client.repository.search.SearchResult
import app.logdate.client.sensor.GyroSensorProvider
import app.logdate.client.ui.LockableContent
import app.logdate.client.ui.navigation.DeepLinkAction
import app.logdate.client.ui.navigation.DeepLinkBus
import app.logdate.client.ui.navigation.LocationTimelineRoute
import app.logdate.client.ui.navigation.SearchRoute
import app.logdate.feature.core.GlobalAppUiLoadedState
import app.logdate.feature.core.account.navigation.BlueskySignInRoute
import app.logdate.feature.core.account.navigation.CloudAccountSetupRoute
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.core.main.HomeScreen
import app.logdate.feature.core.main.rememberWatchPlaybackHandoff
import app.logdate.feature.core.navigation.BaseRoute
import app.logdate.feature.core.profile.navigation.ProfileRoute
import app.logdate.feature.core.profile.navigation.profileEntry
import app.logdate.feature.core.requiresUnlock
import app.logdate.feature.core.settings.account.plan.StorageReview
import app.logdate.feature.core.settings.navigation.AvailableFeatureRoute
import app.logdate.feature.core.settings.navigation.BirthdaySettingsRoute
import app.logdate.feature.core.settings.navigation.CloudPlanRoute
import app.logdate.feature.core.settings.navigation.DataSettingsRoute
import app.logdate.feature.core.settings.navigation.ExportSettingsRoute
import app.logdate.feature.core.settings.navigation.RecoveryPhraseEntrySettingsRoute
import app.logdate.feature.core.settings.navigation.SettingsRoute
import app.logdate.feature.core.settings.navigation.StreakSettingsRoute
import app.logdate.feature.core.settings.navigation.SyncSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchNotificationSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchTroubleshootingRoute
import app.logdate.feature.core.settings.navigation.closeSettingsPage
import app.logdate.feature.core.settings.navigation.leaveSettings
import app.logdate.feature.core.settings.navigation.navigateToSettingsCategory
import app.logdate.feature.core.settings.navigation.openDefaultSettingsCategory
import app.logdate.feature.core.settings.navigation.settingsEntries
import app.logdate.feature.core.settings.navigation.watchEntries
import app.logdate.feature.core.sync.navigation.SyncIssuesRoute
import app.logdate.feature.core.sync.navigation.syncIssuesEntry
import app.logdate.feature.core.watch.continuity.watchHandoffEntries
import app.logdate.feature.editor.navigation.EditorLaunchMode
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.editor.navigation.completeEditorVisit
import app.logdate.feature.editor.navigation.editorEntry
import app.logdate.feature.events.navigation.EventDetailRoute
import app.logdate.feature.events.navigation.eventDetailEntry
import app.logdate.feature.journals.navigation.JournalContentPickerRoute
import app.logdate.feature.journals.navigation.JournalCreationRoute
import app.logdate.feature.journals.navigation.JournalDetailsRoute
import app.logdate.feature.journals.navigation.JournalMergeRoute
import app.logdate.feature.journals.navigation.JournalSettingsRoute
import app.logdate.feature.journals.navigation.JournalsOverviewRoute
import app.logdate.feature.journals.navigation.NoteDetailRoute
import app.logdate.feature.journals.navigation.ShareJournalRoute
import app.logdate.feature.journals.navigation.completeJournalMerge
import app.logdate.feature.journals.navigation.journalEntries
import app.logdate.feature.journals.navigation.navigateToNoteDetail
import app.logdate.feature.journals.navigation.openCreatedJournal
import app.logdate.feature.journals.navigation.redirectJournalDetail
import app.logdate.feature.journals.navigation.replaceNoteDetail
import app.logdate.feature.journals.navigation.selectJournal
import app.logdate.feature.journals.navigation.selectJournalNote
import app.logdate.feature.library.navigation.LibraryOverviewRoute
import app.logdate.feature.library.navigation.libraryEntries
import app.logdate.feature.library.ui.LibraryScreen
import app.logdate.feature.location.timeline.ui.LocationTimelineScreen
import app.logdate.feature.onboarding.navigation.onboardingEntries
import app.logdate.feature.postcards.navigation.PostcardEditorRoute
import app.logdate.feature.postcards.navigation.PostcardViewerRoute
import app.logdate.feature.postcards.navigation.postcardsEntries
import app.logdate.feature.print.navigation.printEntries
import app.logdate.feature.rewind.navigation.RewindDetailRoute
import app.logdate.feature.rewind.navigation.rewindDetailEntry
import app.logdate.feature.search.ui.SearchScreen
import app.logdate.feature.stickers.navigation.stickerMakerEntry
import app.logdate.feature.timeline.ui.details.PlaceLocationMap
import app.logdate.navigation.scenes.RelatedContentSceneStrategy
import app.logdate.ui.LocalNavAnimatedVisibilityScope
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.audio.AudioPlaybackProvider
import app.logdate.ui.creation.EntryCreationLauncher
import app.logdate.ui.creation.LocalEntryCreationLauncher
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.keyboard.AppKeyboardShortcut
import app.logdate.ui.keyboard.AppShortcutScope
import app.logdate.ui.motion.LocalGyroSensorProvider
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import app.logdate.ui.platform.DefaultLogDateHaptics
import app.logdate.ui.platform.LocalLogDateHaptics
import app.logdate.ui.platform.LocalPlatformHaptics
import app.logdate.ui.platform.iosEdgeSwipeBack
import app.logdate.ui.platform.rememberPlatformHapticsController
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.provenance.LocalActivityContextVisible
import app.logdate.ui.provenance.LocalWatchProvenanceVisible
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalDate
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import org.koin.core.qualifier.named

/**
 * Multiplatform Navigation 3 root. Feature entry helpers and inline [taggedEntry]
 * registrations declare presentation and related-content metadata for [RelatedContentSceneStrategy].
 * Every concrete NavKey must be registered in [appNavSavedStateConfiguration] for restoration.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun LogDateNavDisplay(
    appUiState: GlobalAppUiLoadedState,
    onShowUnlockPrompt: () -> Unit,
    pendingNavKey: NavKey? = null,
    hasPendingRetainedJournalRecovery: Boolean = false,
    onPendingNavKeyConsumed: () -> Unit = {},
    onCurrentNavKeyChanged: (NavKey?) -> Unit = {},
    onShareSearchResult: ((SearchResult) -> Unit)? = null,
    onCloudSignIn: () -> Unit = {},
    sceneStrategy: SceneStrategy<NavKey> = rememberRelatedContentSceneStrategy(),
    shortcutRequests: AppShortcutRequests? = null,
    onAutomaticUnlockPrompt: () -> Unit = onShowUnlockPrompt,
) {
    val creationLauncher = remember { EntryCreationLauncher() }
    val workspaceFlags: FeatureFlagStore = koinInject()
    val gyroSensor: GyroSensorProvider = koinInject()
    val watchExperienceEnabled by remember(workspaceFlags) { workspaceFlags.observe(FeatureFlag.WATCH_EXPERIENCE_V2) }
        .collectAsState(initial = FeatureFlag.WATCH_EXPERIENCE_V2.defaultEnabled)
    val koin = getKoin()
    val activityAwarenessEnabled by remember(koin) {
        koin
            .getOrNull<FeatureFlagStore>(named(PHONE_ACTIVITY_CONSENT_STORE))
            ?.observe(FeatureFlag.ACTIVITY_AWARENESS) ?: flowOf(false)
    }.collectAsState(initial = false)
    val adaptiveSearchEnabled by remember(workspaceFlags) { workspaceFlags.observe(FeatureFlag.ADAPTIVE_SEARCH) }
        .collectAsState(initial = FeatureFlag.ADAPTIVE_SEARCH.defaultEnabled)
    val peopleEnabled by remember(workspaceFlags) { workspaceFlags.observe(FeatureFlag.PEOPLE) }
        .collectAsState(initial = false)
    val cloudPlansEnabled by remember(workspaceFlags) { workspaceFlags.observe(FeatureFlag.CLOUD_PLANS) }
        .collectAsState(initial = FeatureFlag.CLOUD_PLANS.defaultEnabled)
    val backStack =
        rememberNavBackStack(
            appNavSavedStateConfiguration,
            initialNavRoot(
                isOnboarded = appUiState.isOnboarded,
                requiresUnlock = appUiState.requiresUnlock,
                pendingNavKey = pendingNavKey,
            ),
        )
    val makeSticker = rememberMakeStickerAction { route -> backStack.pushIfNotTop(route) }
    val placesEnabled by rememberPlacesBetaNavigation(workspaceFlags, backStack, appUiState.isOnboarded, appUiState.requiresUnlock)

    val canvases = rememberCanvasNavigation(workspaceFlags, backStack)
    val printing = rememberPrintNavigation(workspaceFlags, backStack)
    // A sheet needs stickers, so it is offered only where they can be made.
    val sheetPrinting = printing.takeIf { makeSticker != null }

    NavBootstrapEffect(
        backStack = backStack,
        pendingNavKey = pendingNavKey,
        placesEnabled = placesEnabled,
        isOnboarded = appUiState.isOnboarded,
        requiresUnlock = appUiState.requiresUnlock,
        onPendingNavKeyConsumed = onPendingNavKeyConsumed,
    )

    LifecycleResumeEffect(appUiState.isOnboarded, appUiState.requiresUnlock) {
        if (appUiState.isOnboarded && appUiState.requiresUnlock) {
            onAutomaticUnlockPrompt()
        }
        onPauseOrDispose {}
    }

    LaunchedEffect(backStack.lastOrNull()) {
        onCurrentNavKeyChanged(backStack.lastOrNull())
    }

    LaunchedEffect(backStack, appUiState.isOnboarded, appUiState.requiresUnlock) {
        if (!appUiState.isOnboarded || appUiState.requiresUnlock) return@LaunchedEffect
        DeepLinkBus.actions.collect { action ->
            when (action) {
                is DeepLinkAction.OpenJournal -> backStack.add(JournalDetailsRoute(action.id))
                is DeepLinkAction.OpenNote -> backStack.add(NoteDetailRoute(action.id))
                is DeepLinkAction.OpenRewind -> backStack.add(RewindDetailRoute(action.id))
                DeepLinkAction.OpenLocationTimeline -> openPlacesDeepLink(workspaceFlags, backStack)
            }
        }
    }

    val currentAppUiState by rememberUpdatedState(appUiState)
    val opensBesideHome = rememberHomeDetailFits()
    val gridLeavesHalfEmpty = opensBesideHome && rememberFoldableLayoutInfo().hinge?.isSeparating == true
    val library = rememberLibraryNavigation(backStack, gridLeavesHalfEmpty)
    val settingsTwoPanes by rememberUpdatedState(rememberSettingsPanesFit())
    // Opens an app-wide shortcut's screen, from its keys or from a request such as a menu item.
    val openShortcut: (AppKeyboardShortcut) -> Boolean =
        remember(backStack) {
            { shortcut ->
                val target = shortcut.appRoute()
                if (target == null || currentAppUiState.requiresUnlock || !currentAppUiState.isOnboarded) {
                    false
                } else {
                    applyPendingDestination(backStack, target)
                    true
                }
            }
        }
    LaunchedEffect(shortcutRequests) {
        shortcutRequests?.requests?.collect { openShortcut(it) }
    }

    val haptics = rememberPlatformHapticsController()
    val reduceMotion = rememberSystemReduceMotion()
    val logDateHaptics = remember(haptics) { DefaultLogDateHaptics(haptics) { reduceMotion.value } }
    LogDateTheme {
        SharedTransitionLayout {
            CompositionLocalProvider(
                LocalSharedTransitionScope provides this,
                LocalEntryCreationLauncher provides creationLauncher,
                LocalWatchProvenanceVisible provides watchExperienceEnabled,
                LocalActivityContextVisible provides activityAwarenessEnabled,
                app.logdate.ui.workspace.LocalWorkspaceSearchAction provides { backStack.add(SearchRoute()) },
                LocalPlatformHaptics provides haptics,
                LocalLogDateHaptics provides logDateHaptics,
                LocalGyroSensorProvider provides gyroSensor,
            ) {
                val entryDecorators =
                    listOf<NavEntryDecorator<NavKey>>(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberPerVisitViewModelsDecorator(),
                        rememberNavAnimatedVisibilityScopeEntryDecorator(),
                        rememberWorkspaceRouteDecorator(),
                        rememberStickerEntryPointDecorator(enabled = makeSticker != null),
                    )
                LockableContent(
                    isLocked = appUiState.requiresUnlock,
                    authState = appUiState.authState,
                    unlockState = appUiState.unlockState,
                    displayName = appUiState.displayName,
                    onUsePasscode = onShowUnlockPrompt,
                ) {
                    AudioPlaybackProvider(handoff = rememberWatchPlaybackHandoff()) {
                        NavDisplay(
                            backStack = backStack,
                            onBack = { backStack.removeLastOrNull() },
                            sceneStrategies =
                                listOf(
                                    rememberSettingsActivitySceneStrategy(
                                        openFirstCategory = { backStack.openDefaultSettingsCategory(it) },
                                    ),
                                    rememberHomeSceneStrategy(supportsDetail = opensBesideHome),
                                    sceneStrategy,
                                ),
                            modifier =
                                Modifier
                                    .iosEdgeSwipeBack(
                                        enabled = backStack.size > 1,
                                        onBack = { backStack.closeSettingsPage(settingsTwoPanes) },
                                    ).onPreviewKeyEvent { event ->
                                        AppKeyboardShortcut.match(event, AppShortcutScope.App)?.let(openShortcut) ?: false
                                    },
                            entryDecorators = entryDecorators,
                            entryProvider =
                                entryProvider {
                                    taggedEntry<BaseRoute> { /* loading placeholder */ }
                                    taggedEntry<HomeRoute>(
                                        metadata = ActivityPresentation.Home.asMetadata() + homeRouteTransitionMetadata,
                                    ) {
                                        val addToLibrary = rememberLibraryPicker()
                                        val homeMessages = remember { SnackbarHostState() }
                                        HomeScreen(
                                            onNewEntry = backStack.homeEntryCreation(creationLauncher),
                                            newEntryDrop = rememberNewEntryDrop(homeMessages) { backStack.add(it) },
                                            snackbarHostState = homeMessages,
                                            onAddToLibrary = addToLibrary,
                                            onWriteMark = { backStack.add(EntryEditorRoute(markId = it.toString())) },
                                            onRecordVoice = { backStack.add(EntryEditorRoute(launchMode = EditorLaunchMode.Voice)) },
                                            onOpenJournal = { backStack.add(JournalDetailsRoute(it)) },
                                            onCreateJournal = { backStack.add(JournalCreationRoute()) },
                                            onBrowseJournals = { backStack.add(JournalsOverviewRoute) },
                                            onOpenRewind = { backStack.add(RewindDetailRoute(it)) },
                                            onOpenSettings = { backStack.add(SettingsRoute()) },
                                            onOpenSearch = { backStack.add(SearchRoute()) },
                                            onOpenDraft = { draftId ->
                                                backStack.add(EntryEditorRoute(draftId = draftId))
                                            },
                                            onImportBackup = { backStack.add(ExportSettingsRoute) },
                                            onSignInToRestoreAccount = {
                                                backStack.add(CloudAccountSetupRoute(startOnSignIn = true))
                                            },
                                            onOpenSyncSettings = { backStack.add(SyncSettingsRoute) },
                                            onManageStorage = { backStack.add(if (cloudPlansEnabled) CloudPlanRoute else SettingsRoute()) },
                                            onEnterRecoveryPhrase = { backStack.add(RecoveryPhraseEntrySettingsRoute) },
                                            onOpenWatch = { backStack.pushIfNotTop(WatchSettingsRoute) },
                                            onOpenSyncIssues = { backStack.add(SyncIssuesRoute) },
                                            onOpenDay = { date -> backStack.add(TimelineDetailRoute(date.toString())) },
                                            onOpenTextNote = { backStack.navigateToNoteDetail(it) },
                                            onOpenStreak = { backStack.add(StreakSettingsRoute) },
                                            onOpenOrders = printing?.let { it::openOrders },
                                            hasRetainedJournalRecovery = hasPendingRetainedJournalRecovery,
                                            onOpenRecoveryOptions = { backStack.add(DataSettingsRoute) },
                                            aboveRewindWeeks = canvases?.let { { YearCarousel(it) } },
                                            onLeaveDestination = library::onLeaveLibrary,
                                            libraryContent = { modifier ->
                                                StickerModelPrefetchEffect(enabled = makeSticker != null)
                                                LibraryScreen(
                                                    onOpenMediaDetail = library::open,
                                                    openItem = library.openItem,
                                                    onFillOtherHalf = if (gridLeavesHalfEmpty) library::openForFold else null,
                                                    onMakeSticker = makeSticker,
                                                    onOpenSearch = {
                                                        backStack.add(
                                                            SearchRoute(
                                                                typeFtsValues =
                                                                    listOf(
                                                                        SearchContentType.MEDIA_CAPTION.ftsValue,
                                                                        SearchContentType.TRANSCRIPTION.ftsValue,
                                                                    ),
                                                            ),
                                                        )
                                                    },
                                                    modifier = modifier,
                                                    onAddPhotos = addToLibrary,
                                                    onWriteAbout = { backStack.add(EntryEditorRoute(attachments = it)) },
                                                    onCreateJournal = { backStack.add(JournalCreationRoute()) },
                                                    onOpenCanvas = { canvases?.open(it) },
                                                    onNewPostcard = canvases?.newPostcard,
                                                    onMakePostcard = canvases?.let { it::makePostcard },
                                                    onMakeCarousel = canvases?.let { it::makeCarousel },
                                                )
                                            },
                                            locationContent = { modifier ->
                                                LocationTimelineScreen(
                                                    onAddMemory = { backStack.add(EntryEditorRoute(visitContext = it)) },
                                                    onOpenNote = { backStack.navigateToNoteDetail(it) },
                                                    modifier = modifier,
                                                )
                                            },
                                        )
                                    }
                                    syncIssuesEntry(onBack = { backStack.removeLastOrNull() })
                                    journalEntries(
                                        onOpenJournal = { backStack.selectJournal(it) },
                                        onCreateJournal = { backStack.add(JournalCreationRoute()) },
                                        onJournalCreated = { backStack.openCreatedJournal(it) },
                                        onBack = { backStack.removeLastOrNull() },
                                        onJournalDeleted = {
                                            backStack.clear()
                                            backStack.add(JournalsOverviewRoute)
                                        },
                                        onOpenNote = { noteId, journalId -> backStack.selectJournalNote(noteId, journalId) },
                                        onNavigateToNote = { noteId, journalId -> backStack.replaceNoteDetail(noteId, journalId) },
                                        onEditNote = { backStack.add(EntryEditorRoute(entryId = it.toString())) },
                                        onOpenEditorForJournal = { journalId ->
                                            backStack.add(EntryEditorRoute(journalIds = listOf(journalId.toString())))
                                        },
                                        onOpenContentPickerForJournal = { journalId ->
                                            backStack.add(JournalContentPickerRoute(journalId))
                                        },
                                        onOpenJournalSettings = { backStack.add(JournalSettingsRoute(it)) },
                                        onShareJournal = { backStack.add(ShareJournalRoute(it)) },
                                        onPrintBook = printing?.let { it::printJournal },
                                        onMergeJournal = { backStack.add(JournalMergeRoute(it.toString())) },
                                        onJournalMerged = { backStack.completeJournalMerge(it) },
                                        onOpenLocationTimeline = placesLocationAction(placesEnabled, backStack),
                                        onJournalRedirected = { sourceId, destinationId ->
                                            backStack.redirectJournalDetail(sourceId, destinationId)
                                        },
                                        onMakeSticker = makeSticker,
                                    )
                                    libraryEntries(
                                        openItem = library.openItem,
                                        onOpenMediaDetail = library::open,
                                        onMediaShown = library::onShown,
                                        onOpenFullScreen = library::openFullScreen,
                                        onOpenDay = { day -> backStack.add(TimelineDetailRoute(day.toString())) },
                                        onOpenJournal = { backStack.add(JournalDetailsRoute(it)) },
                                        onWriteAbout = { backStack.add(EntryEditorRoute(attachments = it)) },
                                        onCreateJournal = { backStack.add(JournalCreationRoute()) },
                                        onOpenCanvas = { canvases?.open(it) },
                                        onNewPostcard = canvases?.newPostcard,
                                        onMakePostcard = canvases?.let { it::makePostcard },
                                        onMakeCarousel = canvases?.let { it::makeCarousel },
                                        onPrintPhoto = printing?.let { it::mailPhoto },
                                        onBack = { backStack.removeLastOrNull() },
                                        onMakeSticker = makeSticker,
                                    )
                                    editorEntry(
                                        onNavigateBack = { backStack.removeLastOrNull() },
                                        onEntrySaved = { saved ->
                                            if (appUiState.isOnboarded) {
                                                backStack.completeEditorVisit(saved, HomeRoute)
                                            } else {
                                                backStack.completeFirstEntry(saved)
                                            }
                                        },
                                        metadata = editorRouteTransitionMetadata,
                                        onMakeSticker = makeSticker,
                                    )
                                    eventDetailEntry(
                                        onGoBack = { backStack.removeLastOrNull() },
                                        gated = { content ->
                                            AvailableFeatureRoute(
                                                FeatureFlag.EVENTS,
                                                onExit = { backStack.removeLastOrNull() },
                                                content = content,
                                            )
                                        },
                                    )
                                    profileEntry(
                                        onBack = { backStack.removeLastOrNull() },
                                        onNavigateToBirthday = { backStack.add(BirthdaySettingsRoute) },
                                    )
                                    rewindDetailEntry(onExitRewind = { backStack.removeLastOrNull() })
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
                                        onBack = { backStack.removeLastOrNull() },
                                    )
                                    accountSetupEntries(
                                        backStack = backStack,
                                        isOnboarded = appUiState.isOnboarded,
                                        onSignedIn = {
                                            onCloudSignIn()
                                            backStack.removeLastOrNull()
                                        },
                                        metadata = onboardingRouteTransitionMetadata,
                                    )
                                    onboardingFirstEntry(
                                        onBack = { backStack.removeLastOrNull() },
                                        onSaved = { backStack.completeFirstEntry() },
                                        metadata = firstEntryRouteTransitionMetadata,
                                    )
                                    onboardingEntries(
                                        onContinueWithBluesky = { backStack.add(BlueskySignInRoute()) },
                                        onNavigateBack = { backStack.removeLastOrNull() },
                                        onWelcomeBack = {
                                            onCloudSignIn()
                                            backStack.clear()
                                            backStack.add(HomeRoute)
                                        },
                                        onOnboardingComplete = {
                                            backStack.clear()
                                            backStack.add(HomeRoute)
                                        },
                                        metadata = onboardingRouteTransitionMetadata,
                                        onCreateFirstEntry = { backStack.add(OnboardingFirstEntryRoute) },
                                        onGoToItem = { route -> backStack.add(route) },
                                        onReplaceItem = { route -> backStack.replaceTop(route) },
                                        canNavigateBack = { backStack.size > 1 },
                                    )
                                    postcardsEntries(
                                        onOpenPostcard = { backStack.add(PostcardViewerRoute(it)) },
                                        onEditPostcard = { backStack.add(PostcardEditorRoute(it)) },
                                        onCreateNew = { backStack.add(PostcardEditorRoute()) },
                                        onNavigateBack = { backStack.removeLastOrNull() },
                                        onOpenDay = { day -> backStack.add(TimelineDetailRoute(day.toString())) },
                                        onPrint = printing?.let { it::mailFinished },
                                    )
                                    printEntries(
                                        onBack = { backStack.removeLastOrNull() },
                                        onOrderAgain = { backStack.add(it) },
                                        onNewBook = { printing?.startBook() },
                                        onNewSheet = sheetPrinting?.let { it::startSheet },
                                        onNewSticker = sheetPrinting?.let { it::makeStickerForSheet },
                                    )
                                    stickerMakerEntry(
                                        onClose = { backStack.removeLastOrNull() },
                                        onPrint = printing?.let { it::printSticker },
                                    )
                                    // Search
                                    taggedEntry<SearchRoute> { route ->
                                        SearchScreen(
                                            onGoBack = { backStack.removeLastOrNull() },
                                            onResultClick = { result -> backStack.add(searchResultRoute(result)) },
                                            onResultOpenDay = { result -> backStack.add(searchResultDayRoute(result)) },
                                            onShareResult = onShareSearchResult,
                                            initialQuery = route.query,
                                            initialTypeFtsValues = route.typeFtsValues,
                                            initialDateRangeName = route.dateRangeName,
                                            adaptive = adaptiveSearchEnabled,
                                            showPeople = peopleEnabled,
                                            placeMap = {
                                                name,
                                                latitude,
                                                longitude,
                                                modifier,
                                                ->
                                                PlaceLocationMap(name, latitude, longitude, modifier)
                                            },
                                            dayPreview = { date, highlight ->
                                                TimelineDetailEntry(
                                                    date = date,
                                                    scrollToEntryId = highlight?.uid?.toString(),
                                                    onClose = {},
                                                    onOpenLocations = { backStack.add(LocationTimelineRoute) },
                                                    onOpenEvent = { backStack.add(EventDetailRoute(it)) },
                                                    onOpenNote = { backStack.add(NoteDetailRoute(it)) },
                                                )
                                            },
                                        )
                                    }
                                    // Location timeline (top-level)
                                    locationTimelineEntry(
                                        placesEnabled = placesEnabled,
                                        onAddMemory = { backStack.add(EntryEditorRoute(visitContext = it)) },
                                        onOpenNote = { backStack.navigateToNoteDetail(it) },
                                    )
                                    // Timeline per-day detail
                                    taggedEntry<TimelineDetailRoute>(
                                        metadata = ActivityPresentation.Detail("timeline").asMetadata(),
                                    ) { route ->
                                        TimelineDetailEntry(
                                            date = LocalDate.parse(route.dateIso),
                                            scrollToEntryId = route.entryId,
                                            onClose = { backStack.removeLastOrNull() },
                                            onOpenLocations = placesLocationAction(placesEnabled, backStack),
                                            onOpenEvent = { backStack.add(EventDetailRoute(it)) },
                                            onOpenNote = { backStack.navigateToNoteDetail(it) },
                                            canvases = canvases,
                                        )
                                    }
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T : Any> rememberNavAnimatedVisibilityScopeEntryDecorator(): NavEntryDecorator<T> =
    remember {
        NavEntryDecorator { entry ->
            CompositionLocalProvider(
                LocalNavAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
            ) {
                entry.Content()
            }
        }
    }

private fun MutableList<NavKey>.pushIfNotTop(route: NavKey) {
    if (lastOrNull() != route) add(route)
}
