package app.logdate.feature.editor.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.foldable.calculateFoldableSplitLayout
import app.logdate.ui.foldable.relativeTo
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.foldable.rememberWindowOrigin
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberScreenCornerRadius
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.BlendedCaptionBar

/**
 * Signals to editor components nested anywhere beneath [ImmersiveEditorLayout] that the
 * available vertical space is too small to render full-size controls. Components should
 * switch to compact variants (e.g. chip instead of card) when this is `true`.
 */
internal val LocalEditorKeyboardVisible = compositionLocalOf { false }

internal val LocalEditorIsCompact = compositionLocalOf { false }

internal val LocalEditorRecordingActive = compositionLocalOf { false }

internal val LocalEditorContextControlsVisible = compositionLocalOf { true }

/**
 * A cross-platform immersive editor layout that provides a focused editing experience.
 *
 * Renders a full-screen dark scrim with editor content centered in a width-constrained
 * column. Context content ([bottomContent]) is shown below the editor and animates
 * away for full-screen camera capture and compact audio recording. Audio keeps the toolbar visible.
 *
 * Uses [BoxWithConstraints] so breakpoints respond to the container's available width
 * rather than physical screen size, which is correct for split-screen and freeform windows.
 *
 * @param topBarContent Content for the top action bar area (back button/navigation)
 * @param editorContent The main editor content displayed in the central area
 * @param bottomContent Context content (journal selector) shown below the editor
 * @param isImmersiveBlockActive Whether full-screen camera capture is active;
 *   hides [bottomContent] and collapses chrome
 * @param immersiveExitProgress Float in [0, 1] driving chrome visibility during immersive
 *   exit (0 = fully immersive, 1 = normal)
 * @param isAudioRecordingActive Whether audio is recording or finalizing; compact layouts hide context controls
 * @param modifier Optional modifier for the root layout
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun ImmersiveEditorLayout(
    topBarContent: @Composable () -> Unit,
    editorContent: @Composable () -> Unit,
    bottomContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    isImmersiveBlockActive: Boolean = false,
    immersiveExitProgress: Float = if (isImmersiveBlockActive) 0f else 1f,
    bottomContentTopPadding: Dp = Spacing.lg,
    isAudioRecordingActive: Boolean = false,
    screenCornerRadius: Dp = rememberScreenCornerRadius(),
    focusState: EditorFocus? = null,
    hasJournalSelection: Boolean = true,
    entryLocked: Boolean = false,
    animateContextControls: Boolean = true,
    drawingBackdrop: Color = Color.White,
) {
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val (windowOrigin, trackWindowOrigin) = rememberWindowOrigin()
    BoxWithConstraints(modifier = modifier.fillMaxSize().then(trackWindowOrigin)) {
        val containerWidth = maxWidth
        val foldableLayoutInfo = rememberFoldableLayoutInfo()
        val bookLayout =
            calculateFoldableSplitLayout(
                containerWidth = containerWidth,
                containerHeight = maxHeight,
                layoutInfo = foldableLayoutInfo.relativeTo(windowOrigin),
                minPaneWidth = 320.dp,
            ) as? FoldableSplitLayout.Vertical
        val focus =
            focusState ?: when {
                isImmersiveBlockActive -> EditorFocus.Camera()
                isAudioRecordingActive -> EditorFocus.Recording()
                else -> EditorFocus.Entry
            }
        val secondaryPaneAvailable = bookLayout != null || containerWidth >= 1000.dp
        val focusPaneWidth =
            bookLayout?.leftPane?.width
                ?: if (secondaryPaneAvailable &&
                    focus is EditorFocus.Recording
                ) {
                    minOf(containerWidth, 1200.dp) / 1.7f
                } else {
                    containerWidth
                }
        val presentation =
            editorFocusPresentation(
                focus,
                focusPaneWidth,
                secondaryPaneAvailable,
                keyboardVisible,
                hasJournalSelection,
                entryLocked,
            )
        val contextControlsVisible = presentation.showJournalContext
        val hasSeparatingHinge = foldableLayoutInfo.hinge?.isSeparating == true
        val maxEditorWidth =
            when {
                focus is EditorFocus.Drawing -> containerWidth
                hasSeparatingHinge -> containerWidth
                else -> 1200.dp
            }

        // In a desktop window the caption bar is transparent over the editor, so content starts below it.
        val topBars = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
        val statusBarTop = topBars.asPaddingValues().calculateTopPadding()
        val topOffset = lerp(0.dp, statusBarTop + 64.dp, immersiveExitProgress)
        val horizontalPadding = lerp(0.dp, Spacing.sm, immersiveExitProgress)
        val bottomPadding = lerp(0.dp, Spacing.lg, immersiveExitProgress)
        val bottomInsets =
            if (isImmersiveBlockActive) {
                WindowInsets.ime
            } else {
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                )
            }
        val backdrop = if (focus is EditorFocus.Drawing) drawingBackdrop else MaterialTheme.colorScheme.surfaceDim
        BlendedCaptionBar(background = backdrop)
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(backdrop),
        ) {
            BoxWithConstraints(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (isImmersiveBlockActive) {
                                Modifier
                            } else {
                                Modifier
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            },
                        ).padding(top = topOffset)
                        .consumeWindowInsets(PaddingValues(top = topOffset))
                        .windowInsetsPadding(bottomInsets),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(
                    LocalEditorFocusPresentation provides presentation,
                    LocalEditorKeyboardVisible provides keyboardVisible,
                    LocalEditorIsCompact provides (maxHeight < 500.dp),
                    LocalEditorContextControlsVisible provides contextControlsVisible,
                    LocalEditorRecordingActive provides presentation.isRecording,
                    LocalEditorCorners provides
                        if (containerWidth < 600.dp && !hasSeparatingHinge) {
                            editorCornerGeometry(screenCornerRadius)
                        } else {
                            EditorCornerGeometry(24.dp, 8.dp)
                        },
                ) {
                    Column(
                        modifier =
                            Modifier
                                .widthIn(max = maxEditorWidth)
                                .fillMaxSize()
                                .padding(horizontal = horizontalPadding)
                                .padding(bottom = bottomPadding),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EditorContentLayer(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                        ) {
                            editorContent()
                        }

                        Presence(visible = !keyboardVisible) {
                            EditorContextVisibility(contextControlsVisible, animateContextControls) {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = bottomContentTopPadding),
                                ) {
                                    Box(
                                        modifier =
                                            (
                                                if (bookLayout != null) {
                                                    Modifier
                                                        .width(
                                                            (bookLayout.leftPane.width - horizontalPadding)
                                                                .coerceAtLeast(0.dp),
                                                        )
                                                } else if (presentation.showSecondaryContext) {
                                                    Modifier
                                                        .width(
                                                            (
                                                                minOf(containerWidth, maxEditorWidth) -
                                                                    horizontalPadding * 2
                                                            ) /
                                                                1.7f,
                                                        )
                                                } else {
                                                    Modifier.fillMaxWidth()
                                                }
                                            ).align(
                                                if (bookLayout != null ||
                                                    presentation.showSecondaryContext
                                                ) {
                                                    Alignment.CenterStart
                                                } else {
                                                    Alignment.Center
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .widthIn(max = EditorColumnMaxWidth)
                                                    .fillMaxWidth()
                                                    .padding(horizontal = EditorSurfaceInset),
                                        ) {
                                            bottomContent()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        ),
                contentAlignment = Alignment.CenterStart,
            ) {
                topBarContent()
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun EditorContextVisibility(
    visible: Boolean,
    animate: Boolean,
    content: @Composable () -> Unit,
) {
    // Hosts that move the controls themselves keep them in place and only fade them.
    Presence(visible = visible, axis = if (animate) PresenceAxis.Vertical else PresenceAxis.None) { content() }
}
