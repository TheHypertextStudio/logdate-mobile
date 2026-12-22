@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.handwriting

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.editor.AudioBlockUiState
import app.logdate.feature.editor.ui.editor.BlockType
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.EntryBlockUiState
import app.logdate.feature.editor.ui.editor.HandwritingBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import app.logdate.feature.editor.ui.layout.LocalEntryChromeHeight
import app.logdate.shared.model.Journal
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import kotlin.math.abs

internal enum class StoryCaptureMode { Write, Handwrite, Camera, Voice, Photos }

internal val StoryChrome: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
internal val StoryAccent: Color
    @Composable get() = MaterialTheme.colorScheme.primaryContainer
internal val StoryMuted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun EntryFocusPrototypeHeader(
    block: EntryBlockUiState?,
    canvasOnly: Boolean,
    recording: Boolean,
    onReturnToEntry: () -> Unit,
    onExit: () -> Unit,
    journal: Journal?,
    journalSelected: Boolean,
    onJournalSelection: () -> Unit,
    onCaptureMode: (StoryCaptureMode) -> Unit,
    onSave: () -> Unit = {},
    saveEnabled: Boolean = false,
    saveInProgress: Boolean = false,
    availableJournals: List<Journal> = listOfNotNull(journal),
    onSelectJournal: ((Journal) -> Unit)? = null,
    onShowDrafts: (() -> Unit)? = null,
    onFloat: (() -> Unit)? = null,
    draftCount: Int = 0,
    autoSaveStatus: app.logdate.feature.editor.ui.editor.AutoSaveStatus = app.logdate.feature.editor.ui.editor.AutoSaveStatus.IDLE,
    entryBlocks: List<EntryBlockUiState> = emptyList(),
    untouched: Boolean = false,
) {
    val focused = block != null
    // Back leaves an untouched entry, so its options have to be reachable from here.
    val options: @Composable (IconButtonColors) -> Unit = { colors ->
        Presence(value = onShowDrafts?.takeIf { untouched && !recording }, axis = PresenceAxis.Horizontal) { showDrafts ->
            EntryOptionsMenu(draftCount, showDrafts, onFloat, colors = colors)
        }
    }
    val header: @Composable () -> Unit = {
        // An empty camera block shows the camera's header until its shot exists, then the block's own header.
        ContentSwap(
            targetState = block,
            contentKey = { shown ->
                when {
                    shown is CameraBlockUiState && shown.uri == null -> FocusHeader.Camera
                    shown != null -> FocusHeader.Block
                    else -> FocusHeader.None
                }
            },
        ) { shown ->
            if (shown is CameraBlockUiState && shown.uri == null) {
                CameraEntryHeader(
                    camera = shown,
                    entryBlocks = entryBlocks,
                    recording = recording,
                    onDone = onReturnToEntry,
                    options = {
                        options(
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = CameraHeaderGlass,
                                contentColor = Color.White,
                            ),
                        )
                    },
                )
            } else if (shown != null) {
                FocusedEntryHeader(
                    block = shown,
                    recording = recording,
                    onDone = onReturnToEntry,
                    onSave = onSave,
                    saveEnabled = saveEnabled,
                    saving = saveInProgress,
                    draftStatus = autoSaveStatus,
                    options = { options(IconButtonDefaults.filledTonalIconButtonColors()) },
                )
            }
        }
    }
    val overviewHeader: @Composable () -> Unit = {
        EntryJournalHeader(
            journal,
            journalSelected,
            availableJournals,
            onSelectJournal,
            onJournalSelection,
            onExit,
            onSave,
            saveEnabled,
            saveInProgress,
            onShowDrafts,
            draftCount,
            onFloat = onFloat,
            modifier = if (recording || canvasOnly) Modifier else Modifier.captureModeSwipes(null, onCaptureMode),
        )
    }
    FoldableBookLayout(
        modifier = Modifier.fillMaxWidth().height(LocalEntryChromeHeight.current),
        minPaneWidth = 320.dp,
        startPane = { if (focused) header() else overviewHeader() },
        endPane = {},
        standardContent = { if (focused) header() else overviewHeader() },
    )
}

@Composable
internal fun EntryFocusPrototypeTools(
    mode: StoryCaptureMode?,
    onMode: (StoryCaptureMode) -> Unit,
) {
    Box(Modifier.fillMaxWidth().captureModeSwipes(mode, onMode).testTag("entry_capture_tools")) {
        StoriesCaptureModes(mode, onMode)
    }
}

internal fun captureModeForBlock(block: EntryBlockUiState?): StoryCaptureMode? =
    when (block) {
        is TextBlockUiState -> StoryCaptureMode.Write
        is HandwritingBlockUiState -> StoryCaptureMode.Handwrite
        is CameraBlockUiState -> StoryCaptureMode.Camera
        is AudioBlockUiState -> StoryCaptureMode.Voice
        is ImageBlockUiState, is VideoBlockUiState -> StoryCaptureMode.Photos
        null -> null
    }

internal fun StoryCaptureMode.blockType(): BlockType =
    when (this) {
        StoryCaptureMode.Write -> BlockType.TEXT
        StoryCaptureMode.Handwrite -> BlockType.HANDWRITING
        StoryCaptureMode.Camera -> BlockType.CAMERA
        StoryCaptureMode.Voice -> BlockType.AUDIO
        StoryCaptureMode.Photos -> BlockType.IMAGE
    }

@Composable
internal fun Modifier.captureModeSwipes(
    mode: StoryCaptureMode?,
    onMode: (StoryCaptureMode) -> Unit,
): Modifier {
    val latestOnMode by rememberUpdatedState(onMode)
    val direction = LocalLayoutDirection.current
    return pointerInput(mode, direction) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onHorizontalDrag = { _, amount -> distance += amount },
            onDragEnd = {
                if (abs(distance) > size.width * 0.18f) {
                    val forward = if (direction == LayoutDirection.Rtl) distance > 0 else distance < 0
                    val index = ((mode?.ordinal ?: 0) + if (forward) 1 else -1).coerceIn(StoryCaptureMode.entries.indices)
                    latestOnMode(StoryCaptureMode.entries[index])
                }
            },
        )
    }
}

private enum class FocusHeader { Camera, Block, None }
