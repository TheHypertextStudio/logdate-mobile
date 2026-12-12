package app.logdate.feature.editor.ui.image

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.common.MediaFrame
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.foldable.calculateFoldableSplitLayout
import app.logdate.ui.foldable.relativeTo
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.foldable.rememberWindowOrigin

/**
 * Keeps a focused photo and its editable caption together through resizing, folds and keyboard
 * transitions, in the photo's own [MediaFrame] mode. On a book fold the photo stays on one side.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun PhotoEditorLayout(
    aspectRatio: Float,
    presentation: PhotoPresentation,
    modifier: Modifier = Modifier,
    preview: @Composable BoxScope.() -> Unit,
    editor: @Composable (Color) -> Unit,
) {
    val fold = rememberFoldableLayoutInfo()
    val (origin, trackOrigin) = rememberWindowOrigin()
    BoxWithConstraints(modifier.fillMaxSize().then(trackOrigin)) {
        val split =
            calculateFoldableSplitLayout(
                maxWidth,
                maxHeight,
                fold.relativeTo(origin),
                minPaneWidth = 240.dp,
                minPaneHeight = 120.dp,
            )
        val pane =
            when (split) {
                is FoldableSplitLayout.Vertical -> {
                    split.leftPane
                }

                is FoldableSplitLayout.Horizontal -> {
                    split.topPane.takeIf {
                        fold.hinge?.occlusionType == FoldableOcclusionType.Full
                    }
                }

                FoldableSplitLayout.None -> {
                    null
                }
            }
        Box(
            Modifier.size(pane?.width ?: maxWidth, pane?.height ?: maxHeight).padding(16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            MediaFrame(
                presentation = presentation,
                aspectRatio = aspectRatio,
                caption = editor,
                modifier = Modifier.widthIn(max = FocusedPhotoMaxWidth),
                media = preview,
            )
        }
    }
}

private val FocusedPhotoMaxWidth = 640.dp
