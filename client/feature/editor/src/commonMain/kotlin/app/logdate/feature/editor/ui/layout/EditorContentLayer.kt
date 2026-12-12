@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.layout

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.LocalSharedTransitionScope
import app.logdate.feature.editor.ui.editor.AudioBlockUiState
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.EntryBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState

internal val LocalEntryChromeHeight = compositionLocalOf { 64.dp }

/** Safe layout belongs to the inner document/controls, never the full-window painted surface. */
internal val LocalEntryContentInsets = compositionLocalOf { WindowInsets(0, 0, 0, 0) }
internal val LocalEntryCreationReserve = compositionLocalOf { 0.dp }
internal val LocalEntryHeaderReserve = compositionLocalOf { 0.dp }

/**
 * Chrome clearances (top header height and bottom dock reserve) required
 * for a focused block to avoid occlusion by floating editor chrome.
 */
internal data class FocusedBlockChromeClearance(
    val top: Dp = 0.dp,
    val bottom: Dp = 0.dp,
)

/**
 * Layout policy governing chrome clearance for focused blocks in the editor.
 *
 * Immersive and full-bleed viewports (such as camera capture) render edge-to-edge behind
 * floating chrome, while interactive controls and reading content (such as text editing and
 * idle audio recording controls) require safe clearance above the dock and below the header.
 */
internal object FocusedBlockChromePolicy {
    /**
     * Resolves the top clearance required to keep [block] below the persistent header.
     */
    fun topClearance(
        block: EntryBlockUiState,
        chromeHeight: Dp,
    ): Dp =
        when {
            block is TextBlockUiState || block is AudioBlockUiState -> chromeHeight

            block.isChoosingMedia() -> chromeHeight

            // A photo or clip that has been taken or chosen sits below the header, so the header's
            // back arrow never lands on the picture.
            block.isCapturedMedia() -> chromeHeight

            else -> 0.dp
        }

    /**
     * Resolves the bottom reserve required to keep [block] above the floating creation dock.
     */
    fun bottomClearance(
        block: EntryBlockUiState,
        dockReserve: Dp,
    ): Dp =
        when {
            block is TextBlockUiState -> dockReserve
            block is AudioBlockUiState && block.uri == null -> dockReserve
            block.isChoosingMedia() -> dockReserve
            else -> 0.dp
        }

    /**
     * Whether [block] draws to the window edges and places its own controls inside the safe area
     * when focused. Only the live camera viewfinder does; every other focused block, including
     * the photo picker and a chosen photo or video with its caption and delete controls, gets the
     * editor's safe insets (system bars, cutouts, keyboard) from its container.
     */
    fun ownsWindowInsets(block: EntryBlockUiState): Boolean = block is CameraBlockUiState && block.uri == null

    /**
     * Resolves both top and bottom clearances for [block].
     */
    fun clearanceFor(
        block: EntryBlockUiState,
        chromeHeight: Dp,
        dockReserve: Dp,
    ): FocusedBlockChromeClearance =
        FocusedBlockChromeClearance(
            top = topClearance(block, chromeHeight),
            bottom = bottomClearance(block, dockReserve),
        )
}

/**
 * A photo or video block still offering its picker. Its content is controls, so it keeps clear of
 * system bars and editor chrome like text and audio do, rather than painting edge to edge.
 */
internal fun EntryBlockUiState.isChoosingMedia(): Boolean =
    (this is ImageBlockUiState && uri == null) || (this is VideoBlockUiState && uri == null)

/** A photo or video that exists, as opposed to a picker or the live viewfinder. */
internal fun EntryBlockUiState.isCapturedMedia(): Boolean =
    (this is ImageBlockUiState && uri != null) ||
        (this is VideoBlockUiState && uri != null) ||
        (this is CameraBlockUiState && uri != null)

/** Apply after painting the owning surface; shared by writing and recording's inner layout. */
@Composable
internal fun Modifier.entryContentPadding(
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
): Modifier =
    windowInsetsPadding(LocalEntryContentInsets.current.union(WindowInsets.ime)).padding(top = top, bottom = bottom)

/** Shared block overlays stay inside the content layer, below the frame's interactive chrome. */
@Composable
internal fun EditorContentLayer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SharedTransitionLayout(modifier) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) { content() }
    }
}
