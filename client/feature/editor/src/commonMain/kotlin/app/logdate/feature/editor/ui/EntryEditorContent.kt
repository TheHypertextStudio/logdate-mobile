@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
)

package app.logdate.feature.editor.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import app.logdate.client.text.resolve
import app.logdate.feature.editor.navigation.LocalEntryFloater
import app.logdate.feature.editor.ui.content.blockType
import app.logdate.feature.editor.ui.content.entryDayContext
import app.logdate.feature.editor.ui.dialog.DraftsBottomSheet
import app.logdate.feature.editor.ui.dialog.alert.ConfirmEntryExitDialog
import app.logdate.feature.editor.ui.drop.EntryKeyboardContentReceiver
import app.logdate.feature.editor.ui.drop.MediaImportProblem
import app.logdate.feature.editor.ui.drop.entryDropTarget
import app.logdate.feature.editor.ui.drop.entryPasteTarget
import app.logdate.feature.editor.ui.editor.DraftState
import app.logdate.feature.editor.ui.editor.EditorAudioCaptureStartGate
import app.logdate.feature.editor.ui.editor.EditorBackgroundSaveEffect
import app.logdate.feature.editor.ui.editor.EditorExitReason
import app.logdate.feature.editor.ui.editor.EditorState
import app.logdate.feature.editor.ui.editor.EntryEditorViewModel
import app.logdate.feature.editor.ui.editor.LocalAudioCaptureStartGate
import app.logdate.feature.editor.ui.editor.LocalEditorInputTokens
import app.logdate.feature.editor.ui.editor.cancelDraftReveal
import app.logdate.feature.editor.ui.editor.consumeDraftReveal
import app.logdate.feature.editor.ui.editor.delegate.DefaultAudioBlockFinalizer
import app.logdate.feature.editor.ui.editor.dismissOwnedEditorFocus
import app.logdate.feature.editor.ui.editor.rememberEditorAutoSave
import app.logdate.feature.editor.ui.handwriting.CameraPlaceUi
import app.logdate.feature.editor.ui.handwriting.EntryPageChrome
import app.logdate.feature.editor.ui.handwriting.EntryPageOverview
import app.logdate.feature.editor.ui.handwriting.LocalCameraPlace
import app.logdate.feature.editor.ui.handwriting.StoryCaptureMode
import app.logdate.feature.editor.ui.handwriting.blockType
import app.logdate.feature.editor.ui.handwriting.rememberEntryPageState
import app.logdate.feature.editor.ui.handwriting.rememberHandwritingBlockPresentations
import app.logdate.feature.editor.ui.layout.EditorFocus
import app.logdate.feature.editor.ui.layout.editorFocus
import app.logdate.feature.editor.ui.layout.openPhotoId
import app.logdate.feature.editor.ui.state.rememberBlocksUiState
import app.logdate.feature.editor.ui.text.LocalEditorTextInputSession
import app.logdate.feature.editor.ui.text.editorTextInputSession
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberLogDateHaptics
import app.logdate.ui.provenance.CapturedOnWatchBanner
import app.logdate.ui.provenance.showsWatchProvenance
import io.github.aakira.napier.Napier
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.draft_deleted
import logdate.client.feature.editor.generated.resources.undo
import org.jetbrains.compose.resources.getString
import org.koin.compose.viewmodel.koinViewModel

val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@Suppress("ktlint:standard:function-naming")
@Composable
fun EntryEditorContent(
    onNavigateBack: () -> Unit,
    onEntrySaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EntryEditorViewModel = koinViewModel(),
    handwritingEnabled: Boolean = false,
    attachmentProblem: MediaImportProblem? = null,
) {
    val editorState by viewModel.editorState.collectAsState()
    val renderedInputTokens = editorState.creationInputTokens
    val audioCaptureStartGate =
        remember(viewModel, renderedInputTokens) {
            EditorAudioCaptureStartGate(viewModel, renderedInputTokens)
        }
    val defaultStartMode by viewModel.defaultEntryMode.collectAsState()
    val focus = editorState.editorFocus()
    val page = rememberEntryPageState()
    val snackbarHostState = remember { SnackbarHostState() }
    AttachmentProblemEffect(attachmentProblem, snackbarHostState)
    val shouldReturnToPickerOnBack = editorState.shouldReturnToPickerOnBack()
    val haptics = rememberLogDateHaptics()

    var handwritingProgress by remember { mutableStateOf(0f) }
    var handwritingTarget by remember { mutableStateOf(false) }
    var contextAvailable by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val updateBlock = blockUpdateCallback(editorState.blocks, renderedInputTokens, viewModel::updateBlockFromInput)
    val bindAudioResolver =
        audioResolverCallback(renderedInputTokens, { viewModel.mutableEditorState.value }) { id, resolver ->
            viewModel.bindAudioBlockFinalizer(id, DefaultAudioBlockFinalizer(resolver))
        }
    val handwritingPresentations =
        rememberHandwritingBlockPresentations(
            editorState,
            updateBlock,
            handwritingProgress,
            contextAvailable,
            adaptToTheme = true,
            keepInkBelowControls = true,
        )
    val activeHandwriting = focus is EditorFocus.Drawing
    LaunchedEffect(activeHandwriting) {
        if (activeHandwriting) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }
    // A photo that takes over from a piece being typed into leaves that piece's keyboard up with
    // nothing to type into. A photo that was already open when this was composed is left alone, so
    // a caption being typed keeps its keyboard when the window is recreated.
    val openPhoto = openPhotoId(editorState.blocks, editorState.expandedBlockId)
    var settledPhoto by remember { mutableStateOf(openPhoto) }
    LaunchedEffect(openPhoto) {
        if (openPhoto != null && openPhoto != settledPhoto) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
        settledPhoto = openPhoto
    }
    val uiState =
        rememberBlocksUiState(
            editorState = editorState,
            onUpdateBlock = updateBlock,
            blockPresentations = handwritingPresentations,
            allowHandwritingCreation = handwritingEnabled,
            onFocusBlock = { id -> viewModel.setExpandedBlockId(id) },
            onCreateBlock = { type, id -> viewModel.createNewBlock(type, id) },
            onConsumeDraftReveal = { viewModel.consumeDraftReveal(it) },
            onCancelDraftReveal = { viewModel.cancelDraftReveal() },
            onDeleteBlock = viewModel::removeBlock,
            onUpdateJournalSelection = viewModel::setSelectedJournals,
            onPersistAudioRecordingTarget = viewModel::persistAudioRecordingTarget,
            onPersistCameraCaptureTarget = viewModel::persistCameraCaptureTarget,
        )

    // Only live camera capture takes over the entry chrome.
    val activeCamera = focus is EditorFocus.Camera
    val isImmersiveBlockActive = activeCamera || handwritingTarget
    val scope = rememberCoroutineScope()

    var showExitConfirmation by remember { mutableStateOf(false) }
    var showDraftsDialog by remember { mutableStateOf(false) }
    var isExitDraftSaving by remember { mutableStateOf(false) }

    val saveDraftAndExit: () -> Unit = {
        if (!isExitDraftSaving) {
            isExitDraftSaving = true
            scope.launch {
                // Read the latest state at click time. The dialog can remain composed
                // while the text field is dispatching its final edit, so the captured
                // composition value may otherwise persist stale content.
                val saved = viewModel.saveAsDraft(viewModel.editorState.value)
                isExitDraftSaving = false
                if (saved) {
                    showExitConfirmation = false
                    onNavigateBack()
                }
            }
        }
    }

    val floater = LocalEntryFloater.current
    // Floating from here also reports the draft as floated, so both ask to leave. Only the first may.
    var leftForFloatingWindow by remember { mutableStateOf(false) }
    val leaveForFloatingWindow: () -> Unit = {
        if (!leftForFloatingWindow) {
            leftForFloatingWindow = true
            onNavigateBack()
        }
    }
    val floatEntry: (() -> Unit)? =
        floater?.let { windows ->
            {
                if (!isExitDraftSaving) {
                    isExitDraftSaving = true
                    scope.launch {
                        val floated =
                            if (viewModel.editorState.value.leavesUntouchedOnBack()) {
                                windows.float(draftId = null)
                            } else {
                                viewModel.saveAsDraft(viewModel.editorState.value) &&
                                    windows.float((viewModel.editorState.value.draftState as? DraftState.Active)?.id)
                            }
                        isExitDraftSaving = false
                        if (floated) leaveForFloatingWindow()
                    }
                }
            }
        }
    // The entry moved into a floating window from elsewhere, such as the recording notification: it
    // continues there, so this copy leaves without asking anything.
    LaunchedEffect(floater) {
        floater?.floated?.collect { floatedDraft ->
            if ((viewModel.editorState.value.draftState as? DraftState.Active)?.id == floatedDraft) leaveForFloatingWindow()
        }
    }

    val goBack: (EditorState) -> Unit = { state ->
        val focusNow = state.editorFocus()
        Napier.d(
            "Entry editor Back: saving=${state.isSaving}, exiting=${state.shouldExit}, focus=${focusNow::class.simpleName}, " +
                "expanded=${state.expandedBlockId != null}, asks=${!state.canExitWithoutSaving}",
        )
        when {
            state.isSaving || state.shouldExit -> {}

            state.leavesUntouchedOnBack() -> {
                onNavigateBack()
            }

            focusNow is EditorFocus.Camera || focusNow is EditorFocus.Drawing || state.expandedBlockId != null -> {
                viewModel.dismissExpandedBlockOrClearSingleEmpty()
            }

            state.shouldReturnToPickerOnBack() -> {
                viewModel.clearSingleEmptyBlock()
            }

            viewModel.keepsReopenedDraftOnBack() -> {
                saveDraftAndExit()
            }

            !state.canExitWithoutSaving -> {
                showExitConfirmation = true
            }

            else -> {
                onNavigateBack()
            }
        }
    }

    // Back while a recording is still starting cancels that start, then goes back from
    // whatever the editor shows once it has settled.
    val handleEditorBack: () -> Unit = {
        audioCaptureStartGate.runCancellingStarts(scope) { goBack(viewModel.editorState.value) }
    }

    val leavesOnBack = editorState.leavesUntouchedOnBack()
    val exitBackModifier =
        rememberEntryEditorExitBack(
            enabled =
                !page.earlierExpanded &&
                    (leavesOnBack || (!activeCamera && !activeHandwriting && editorState.expandedBlockId == null)),
            onCommit = handleEditorBack,
        )

    EditorBackgroundSaveEffect { viewModel.autoSaveLatestEntry() }

    val autoSaveState =
        rememberEditorAutoSave(
            editorState = editorState,
            onAutoSave = { state -> viewModel.persistDraft(state) != null },
            enabled = !editorState.isSaving && !editorState.shouldExit,
        )

    EntryEditConflictFeedback(
        editorState.entryEditConflict,
        snackbarHostState,
        viewModel::saveConflictingVersionSeparately,
        viewModel::dismissEntryEditConflict,
    )
    LaunchedEffect(editorState.errorMessage) {
        editorState.errorMessage?.let { error ->
            snackbarHostState.showSnackbar(error.resolve())
        }
    }

    LaunchedEffect(editorState.shouldExit, editorState.exitReason) {
        if (editorState.shouldExit) {
            when (editorState.exitReason) {
                EditorExitReason.DISCARDED -> {
                    onNavigateBack()
                }

                EditorExitReason.ENTRY_SAVED -> {
                    haptics.saveSucceeded()
                    onEntrySaved()
                }

                null -> {
                    onEntrySaved()
                }
            }
        }
    }

    if (showExitConfirmation) {
        ConfirmEntryExitDialog(
            onCancel = {
                if (!isExitDraftSaving) showExitConfirmation = false
            },
            onConfirm = {
                if (!isExitDraftSaving) {
                    isExitDraftSaving = true
                    scope.launch {
                        val discarded = viewModel.discardAndExit()
                        isExitDraftSaving = false
                        if (discarded) {
                            showExitConfirmation = false
                        }
                    }
                }
            },
            onSaveAsDraft = saveDraftAndExit,
            actionsEnabled = !isExitDraftSaving && !editorState.isSaving,
        )
    }

    if (showDraftsDialog) {
        DraftsBottomSheet(
            drafts = editorState.draftsWithContent,
            isLoading = editorState.isLoadingDrafts,
            onDismiss = { showDraftsDialog = false },
            onDraftSelected = { draft ->
                viewModel.loadDraft(draft.id)
                showDraftsDialog = false
            },
            onDraftDeleted = { draftId ->
                viewModel.deleteDraft(draftId)
                scope.launch {
                    val result =
                        snackbarHostState.showSnackbar(
                            message = getString(Res.string.draft_deleted),
                            actionLabel = getString(Res.string.undo),
                            duration = SnackbarDuration.Short,
                        )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.loadDraft(draftId)
                    }
                }
            },
            onDeleteAllDrafts = viewModel::deleteAllDrafts,
        )
    }

    var dropActive by remember { mutableStateOf(false) }
    val canSave = editorState.canSaveFocusedEntry(focus)
    val onMediaImport = entryMediaImportHandler(viewModel, snackbarHostState, scope)
    val focusedBlock = editorState.blocks.firstOrNull { it.id == editorState.expandedBlockId }
    val returnToEntry =
        editorReturnToEntry(
            { viewModel.editorState.value },
            page,
            audioCaptureStartGate,
            focusManager,
            keyboard,
            dismiss = focusDismissCallback(focusedBlock?.id, renderedInputTokens, viewModel::dismissOwnedEditorFocus),
        )
    // An untouched new entry has nothing to return to, so its back arrow leaves.
    val returnOrLeave: () -> Unit = {
        if (viewModel.editorState.value.leavesUntouchedOnBack()) handleEditorBack() else returnToEntry()
    }
    val chooseCapture: (StoryCaptureMode) -> Unit = { mode ->
        viewModel.chooseCreationType(focusedBlock?.id, mode.blockType())
    }
    val capturePlace by viewModel.cameraPlace.collectAsState()
    val capturePlaceSaving by viewModel.cameraPlaceTagging.collectAsState()
    val cameraPlace =
        capturePlace?.name?.let { name ->
            remember(name, capturePlaceSaving) { CameraPlaceUi(name, capturePlaceSaving, viewModel::setCameraPlaceTagging) }
        }
    SharedTransitionLayout {
        CompositionLocalProvider(
            LocalSharedTransitionScope provides this,
            LocalAudioCaptureStartGate provides audioCaptureStartGate,
            LocalEditorInputTokens provides renderedInputTokens,
            LocalEditorTextInputSession provides editorTextInputSession(viewModel, editorState.contentRevision),
            LocalCameraPlace provides cameraPlace,
        ) {
            EntryKeyboardContentReceiver(onMediaImported = onMediaImport) {
                EntryPageChrome(
                    editor = editorState,
                    overview = page,
                    defaultMode = defaultStartMode,
                    onReturn = returnOrLeave,
                    onExit = handleEditorBack,
                    onCapture = chooseCapture,
                    onAddMemory = { viewModel.beginBlockCreation(defaultStartMode.blockType()) },
                    modifier =
                        modifier
                            .then(exitBackModifier)
                            .onSizeChanged { contextAvailable = with(density) { it.width.toDp() >= 840.dp } }
                            .entryDropTarget(
                                onText = { viewModel.appendTextBlock(it) },
                                onMediaImported = onMediaImport,
                                onActiveChanged = { dropActive = it },
                            ).entryPasteTarget(onMediaImported = onMediaImport)
                            .then(
                                if (dropActive) {
                                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large)
                                } else {
                                    Modifier
                                },
                            ).entryEditorShortcuts(canSave, handleEditorBack) {
                                viewModel.saveEntry(viewModel.editorState.value)
                            },
                    header = {
                        EntryEditorTopBar(
                            editorState,
                            editorState.expandedBlockId != null,
                            autoSaveState.status,
                            onBack = handleEditorBack,
                            onReturnToEntry = returnOrLeave,
                            onShowDrafts = { showDraftsDialog = true },
                            onFloat = floatEntry,
                            onSave = {
                                viewModel.saveEntry(viewModel.editorState.value)
                            },
                            onCaptureMode = chooseCapture,
                            onJournalSelection = viewModel::setSelectedJournals,
                        )
                    },
                    focusProgress = handwritingProgress,
                ) {
                    Column(Modifier.fillMaxSize()) {
                        Presence(visible = !isImmersiveBlockActive) {
                            Column(Modifier.fillMaxWidth()) {
                                Presence(value = editorState.markId) {
                                    MarkContextBanner(it, editorState.errorMessage, viewModel::continueWithoutMarkedMoment)
                                }
                                Presence(value = editorState.visitContext) { VisitMemoryContextBanner(it) }
                                Presence(visible = showsWatchProvenance(editorState.capturedOnWatch)) {
                                    CapturedOnWatchBanner()
                                }
                            }
                        }
                        MainEditorContent(
                            floatingChrome = true,
                            overviewContent = { blocks ->
                                EntryPageOverview(
                                    blocks,
                                    editorState.todayNotes,
                                    page,
                                    defaultStartMode,
                                    onAudioResolverReady = bindAudioResolver,
                                )
                            },
                            expandAnySelectedBlock = true,
                            defaultStartMode = defaultStartMode,
                            todayNotes = editorState.todayNotes,
                            entryContext = entryDayContext(editorState),
                            onOpenEntry = { viewModel.loadExistingEntry(it) },
                            modifier = Modifier.weight(1f),
                            uiState = uiState,
                            focusState = focus,
                            shouldReturnToPickerOnBack = shouldReturnToPickerOnBack,
                            onDismissExpanded = { returnToEntry() },
                            onDismissFocusedInput = returnToEntry,
                            focusBackEnabled = !leavesOnBack,
                            onBlockFocusTransitionProgress = { handwritingProgress = it },
                            onBlockFocusTargetChanged = { expanded -> handwritingTarget = expanded && activeHandwriting },
                            onAudioResolverReady = bindAudioResolver,
                        )
                    }
                }
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) { data -> Snackbar(snackbarData = data, actionOnNewLine = true) }
    }
}
