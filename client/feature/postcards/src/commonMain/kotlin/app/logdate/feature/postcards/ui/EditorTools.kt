@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterFrames
import androidx.compose.material.icons.outlined.FlipToFront
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.motion.ContentSwap
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_arrange
import logdate.client.feature.postcards.generated.resources.postcards_caption
import logdate.client.feature.postcards.generated.resources.postcards_change_size
import logdate.client.feature.postcards.generated.resources.postcards_edit_words
import logdate.client.feature.postcards.generated.resources.postcards_framed
import logdate.client.feature.postcards.generated.resources.postcards_open_day
import logdate.client.feature.postcards.generated.resources.postcards_redo
import logdate.client.feature.postcards.generated.resources.postcards_replace
import logdate.client.feature.postcards.generated.resources.postcards_to_front
import logdate.client.feature.postcards.generated.resources.postcards_tool_add
import logdate.client.feature.postcards.generated.resources.postcards_tool_background
import logdate.client.feature.postcards.generated.resources.postcards_tool_draw
import logdate.client.feature.postcards.generated.resources.postcards_tool_slides
import logdate.client.feature.postcards.generated.resources.postcards_tool_text
import logdate.client.feature.postcards.generated.resources.postcards_undo
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_done
import logdate.client.ui.generated.resources.common_preview
import logdate.client.ui.generated.resources.common_remove
import logdate.client.ui.generated.resources.common_share
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** The tools in the main toolbar. */
internal enum class EditorTool {
    ADD,
    TEXT,
    DRAW,
    SLIDES,
    BACKGROUND,
}

/** What can be done with the selected element. */
internal class SelectionActions(
    val onPresentation: (PhotoPresentation) -> Unit,
    val onCaption: () -> Unit,
    val onReplace: () -> Unit,
    /** Null where there is no day to go to. */
    val onOpenDay: (() -> Unit)?,
    val onEditWords: () -> Unit,
    val onToFront: () -> Unit,
    val onRemove: () -> Unit,
    /** Leaves the element as it is and brings the tools back. */
    val onDone: () -> Unit,
)

/**
 * The main toolbar. It holds the tools, and while something is selected what can be done with that instead, so
 * neither ever takes more room from the canvas.
 *
 * @param tools the tools, from [toolActions]
 * @param selectionActions what each action does to an element
 */
@Composable
internal fun CanvasToolbar(
    selected: CanvasElement?,
    tools: List<EditorAction>,
    selectionActions: (CanvasElement) -> SelectionActions,
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
) {
    ContentSwap(selected, modifier, contentAlignment = Alignment.Center, contentKey = {
        it?.let { element ->
            element::class
        }
    }) { element ->
        EditorToolbar(
            actions = element?.let { selectionActions(it).toolbarActions(it) } ?: tools,
            isVertical = isVertical,
            isForSelection = element != null,
        )
    }
}

/**
 * The tools for what is being made.
 *
 * @param openTool the tool whose controls are open
 * @param isMaterialOpen photos and words are already beside the tools, so there is no button for them
 */
@Composable
internal fun toolActions(
    state: CanvasEditorState,
    openTool: EditorTool?,
    isMaterialOpen: Boolean,
    onTool: (EditorTool) -> Unit,
    onArrange: () -> Unit,
): List<EditorAction> {
    val isCarousel = state.document.frame.format == CanvasFormat.CAROUSEL
    val hasPhotos = state.document.elements.any { it is CanvasElement.Photo }

    @Composable
    fun tool(tool: EditorTool): EditorAction =
        EditorAction(
            icon =
                when (tool) {
                    EditorTool.ADD -> Icons.Outlined.AddPhotoAlternate
                    EditorTool.TEXT -> Icons.Outlined.TextFields
                    EditorTool.DRAW -> Icons.Outlined.Draw
                    EditorTool.SLIDES -> Icons.Outlined.ViewCarousel
                    EditorTool.BACKGROUND -> Icons.Outlined.Wallpaper
                },
            label =
                stringResource(
                    when (tool) {
                        EditorTool.ADD -> Res.string.postcards_tool_add
                        EditorTool.TEXT -> Res.string.postcards_tool_text
                        EditorTool.DRAW -> Res.string.postcards_tool_draw
                        EditorTool.SLIDES -> Res.string.postcards_tool_slides
                        EditorTool.BACKGROUND -> Res.string.postcards_tool_background
                    },
                ),
            isSelected = tool == openTool,
            isEnabled = state.isReady,
        ) { onTool(tool) }
    val arrange =
        EditorAction(
            Icons.Outlined.AutoAwesomeMosaic,
            stringResource(Res.string.postcards_arrange),
            isEnabled = hasPhotos,
            onClick = onArrange,
        )
    return listOfNotNull(
        tool(EditorTool.ADD).takeUnless { isMaterialOpen },
        tool(EditorTool.TEXT),
        tool(EditorTool.DRAW),
        if (isCarousel) tool(EditorTool.SLIDES) else arrange,
        tool(EditorTool.BACKGROUND),
    )
}

/** The most used actions first, since the last ones go in a menu where there is little room. */
@Composable
private fun SelectionActions.toolbarActions(element: CanvasElement): List<EditorAction> {
    val toFront = EditorAction(Icons.Outlined.FlipToFront, stringResource(Res.string.postcards_to_front), onClick = onToFront)
    val remove = EditorAction(Icons.Outlined.Delete, stringResource(UiRes.string.common_remove), onClick = onRemove)
    val done = EditorAction(Icons.Outlined.Close, stringResource(UiRes.string.common_done), onClick = onDone)
    return when (element) {
        is CanvasElement.Photo -> {
            val isFramed = element.presentation == PhotoPresentation.Framed
            listOfNotNull(
                done,
                EditorAction(Icons.Outlined.FilterFrames, stringResource(Res.string.postcards_framed), isSelected = isFramed) {
                    onPresentation(if (isFramed) PhotoPresentation.EdgeToEdge else PhotoPresentation.Framed)
                },
                EditorAction(Icons.Outlined.Subtitles, stringResource(Res.string.postcards_caption), onClick = onCaption),
                EditorAction(Icons.Outlined.SwapHoriz, stringResource(Res.string.postcards_replace), onClick = onReplace),
                remove,
                toFront,
                onOpenDay?.let { open ->
                    EditorAction(Icons.Outlined.CalendarToday, stringResource(Res.string.postcards_open_day), onClick = open)
                },
            )
        }

        is CanvasElement.Text -> {
            listOf(
                done,
                EditorAction(Icons.Outlined.Edit, stringResource(Res.string.postcards_edit_words), onClick = onEditWords),
                toFront,
                remove,
            )
        }

        else -> {
            listOf(done, toFront, remove)
        }
    }
}

/** Where a short window has no height for a top bar, its actions stand at the side. */
@Composable
internal fun EditorSideBar(
    actions: TopBarActions,
    modifier: Modifier = Modifier,
) = EditorToolbar(
    actions =
        listOf(
            EditorAction(
                Icons.Outlined.Share,
                stringResource(UiRes.string.common_share),
                isMain = true,
                isEnabled = actions.canShow,
                onClick = actions.onShare,
            ),
            EditorAction(
                Icons.Outlined.Visibility,
                stringResource(UiRes.string.common_preview),
                isEnabled = actions.canShow,
                onClick = actions.onPreview,
            ),
            EditorAction(
                Icons.Outlined.AspectRatio,
                stringResource(Res.string.postcards_change_size),
                isSelected = actions.isSizeOpen,
                onClick = actions.onSize,
            ),
            EditorAction(
                Icons.AutoMirrored.Outlined.Undo,
                stringResource(Res.string.postcards_undo),
                isEnabled = actions.canUndo,
                onClick = actions.onUndo,
            ),
            EditorAction(
                Icons.AutoMirrored.Outlined.Redo,
                stringResource(Res.string.postcards_redo),
                isEnabled = actions.canRedo,
                onClick = actions.onRedo,
            ),
        ),
    modifier = modifier,
    isVertical = true,
)

/** The way back, floating over the canvas. */
@Composable
internal fun FloatingBackButton(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = stringResource(UiRes.string.common_back)
    Box(modifier) {
        IconTooltip(name, isBeside = true) {
            FilledTonalIconButton(
                onClick = onBack,
                shapes = IconButtonDefaults.shapes(),
                colors =
                    IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, name) }
        }
    }
}
