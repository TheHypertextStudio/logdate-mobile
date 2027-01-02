@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.client.repository.search.SearchContentType
import app.logdate.client.ui.navigation.SearchRoute
import app.logdate.feature.core.account.navigation.CloudAccountSetupRoute
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.core.main.HomeScreen
import app.logdate.feature.core.settings.navigation.CloudPlanRoute
import app.logdate.feature.core.settings.navigation.DataSettingsRoute
import app.logdate.feature.core.settings.navigation.ExportSettingsRoute
import app.logdate.feature.core.settings.navigation.RecoveryPhraseEntrySettingsRoute
import app.logdate.feature.core.settings.navigation.SettingsRoute
import app.logdate.feature.core.settings.navigation.StreakSettingsRoute
import app.logdate.feature.core.settings.navigation.SyncSettingsRoute
import app.logdate.feature.core.settings.navigation.WatchSettingsRoute
import app.logdate.feature.core.sync.navigation.SyncIssuesRoute
import app.logdate.feature.editor.navigation.EditorLaunchMode
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.journals.navigation.JournalCreationRoute
import app.logdate.feature.journals.navigation.JournalDetailsRoute
import app.logdate.feature.journals.navigation.JournalsOverviewRoute
import app.logdate.feature.journals.navigation.navigateToNoteDetail
import app.logdate.feature.library.ui.LibraryScreen
import app.logdate.feature.location.timeline.ui.LocationTimelineScreen
import app.logdate.feature.rewind.navigation.RewindDetailRoute
import app.logdate.ui.creation.EntryCreationLauncher
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import kotlin.uuid.Uuid

internal fun EntryProviderScope<NavKey>.homeEntry(
    backStack: MutableList<NavKey>,
    creationLauncher: EntryCreationLauncher,
    cloudPlansEnabled: Boolean,
    hasPendingRetainedJournalRecovery: Boolean,
    canvases: CanvasNavigation?,
    printing: PrintNavigation?,
    library: LibraryNavigation,
    gridLeavesHalfEmpty: Boolean,
    makeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)?,
) {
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
            onOpenNote = { backStack.navigateToNoteDetail(it) },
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
                HomeLibraryContent(
                    backStack = backStack,
                    library = library,
                    gridLeavesHalfEmpty = gridLeavesHalfEmpty,
                    makeSticker = makeSticker,
                    addToLibrary = addToLibrary,
                    canvases = canvases,
                    modifier = modifier,
                )
            },
            locationContent = { modifier ->
                HomeLocationContent(backStack = backStack, modifier = modifier)
            },
        )
    }
}

@Composable
private fun HomeLocationContent(
    backStack: MutableList<NavKey>,
    modifier: Modifier = Modifier,
) {
    LocationTimelineScreen(
        onAddMemory = { backStack.add(EntryEditorRoute(visitContext = it)) },
        onOpenNote = { backStack.navigateToNoteDetail(it) },
        modifier = modifier,
    )
}

@Composable
private fun HomeLibraryContent(
    backStack: MutableList<NavKey>,
    library: LibraryNavigation,
    gridLeavesHalfEmpty: Boolean,
    makeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)?,
    addToLibrary: () -> Unit,
    canvases: CanvasNavigation?,
    modifier: Modifier = Modifier,
) {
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
}
