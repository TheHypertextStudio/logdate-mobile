@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.logdate.client.text.toUiText
import app.logdate.feature.rewind.ui.RewindDetailUiState
import app.logdate.feature.rewind.ui.RewindPanelUiState
import app.logdate.feature.rewind.ui.SubtitledRewindPanelUiState
import app.logdate.feature.rewind.ui.TextNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.UndoHideState
import app.logdate.feature.rewind.ui.detail.AudioNotePanel
import app.logdate.feature.rewind.ui.detail.ImageNotePanel
import app.logdate.feature.rewind.ui.detail.RewindCurationControls
import app.logdate.feature.rewind.ui.detail.RewindDetailScreenContent
import app.logdate.feature.rewind.ui.detail.RewindStoryActionKind
import app.logdate.feature.rewind.ui.detail.RewindStoryEvent
import app.logdate.feature.rewind.ui.detail.RewindStoryView
import app.logdate.shared.model.Transcript
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class RewindPlaybackInteractionTest {
    @Test fun audioDateAndDurationStayVisibleAtLargeTextSizes() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                    LogDateTheme {
                        AudioNotePanel(
                            sourceId = Uuid.parse("00000000-0000-0000-0000-000000000001"),
                            uri = "fixture://audio",
                            durationMs = 42000,
                            transcript = Transcript.Available("A peaceful afternoon on the walk home."),
                            dateFormatted = "Thursday, September 24",
                            recordedAt = Instant.parse("2026-09-24T15:00:00Z"),
                            cachedAmplitudes = listOf(0.2f, 0.8f),
                            isPlaying = false,
                            playbackProgress = 0f,
                            onTogglePlayback = { _, _ -> },
                        )
                    }
                }
            }
            onNodeWithText("0:42").assertIsDisplayed()
            onNodeWithText("Thursday, September 24").assertIsDisplayed()
            val transcript = onNodeWithText("A peaceful afternoon on the walk home.").captureToImage().toPixelMap()
            val hasLightText =
                (0 until transcript.width).any { x ->
                    (0 until transcript.height).any { y ->
                        val pixel = transcript[x, y]
                        pixel.red > 0.9f && pixel.green > 0.9f && pixel.blue > 0.9f
                    }
                }
            assertTrue(hasLightText, "Audio transcripts need light text on their dark story background")
        }

    @Test fun interactiveStoryContentReceivesTapsWithoutAdvancing() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var taps = 0
            setContent {
                LogDateTheme {
                    RewindStoryView(panels, onExit = {}, externalPause = true) { panel ->
                        Box(Modifier.fillMaxSize()) {
                            androidx.compose.material3.TextButton(
                                onClick = { taps++ },
                                modifier = Modifier.testTag("audio_play"),
                            ) { Text((panel as SubtitledRewindPanelUiState).title) }
                        }
                    }
                }
            }
            onNodeWithTag("audio_play").performTouchInput { click() }
            assertEquals(1, taps)
            onNodeWithText("First moment").assertIsDisplayed()
        }

    @Test fun videoLabelSitsBelowPlaybackActions() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme {
                    RewindStoryView(
                        panels,
                        onExit = {},
                        externalPause = true,
                        enabledActions = setOf(RewindStoryActionKind.SHARE_PANEL),
                    ) {
                        ImageNotePanel("fixture://video-frame", "Afternoon outside", "Thursday", isVideoFrame = true)
                    }
                }
            }
            val badge = onNodeWithText("Video still").fetchSemanticsNode().boundsInRoot
            val close = onNodeWithContentDescription("Close rewind").fetchSemanticsNode().boundsInRoot
            assertTrue(badge.bottom < close.top, "Video card must clear bottom playback dock")
        }

    @Test fun narrowPlaybackKeepsCloseFullyReachable() =
        runDesktopComposeUiTest(width = 200, height = 891) {
            var shares = 0
            var exits = 0
            setContent {
                LogDateTheme {
                    RewindStoryView(
                        panels,
                        onExit = { exits++ },
                        externalPause = true,
                        enabledActions =
                            setOf(
                                RewindStoryActionKind.SHARE_PANEL,
                                RewindStoryActionKind.SHARE_STATS,
                                RewindStoryActionKind.DELETE_REWIND,
                            ),
                        onStoryEvent = { event ->
                            if (event is RewindStoryEvent.SharePanel) shares++
                        },
                    ) { Text((it as SubtitledRewindPanelUiState).title) }
                }
            }
            val close = onNodeWithContentDescription("Close rewind").fetchSemanticsNode().boundsInRoot
            assertTrue(close.width >= 48f, "Close's visible button must not clip: $close")
            onNodeWithContentDescription("More rewind actions").performClick()
            onNodeWithText("Share this moment").performClick()
            assertEquals(1, shares)
            onNodeWithText("First moment").assertIsDisplayed()
            onRoot().performTouchInput { click(Offset(close.left + 1f, close.center.y)) }
            assertEquals(1, exits, "Close keeps its full 48dp touch area")
        }

    @Test fun narrowActionMenuPausesPlaybackWhileChoosingAnAction() =
        runDesktopComposeUiTest(width = 200, height = 891) {
            mainClock.autoAdvance = false
            setContent {
                LogDateTheme {
                    RewindStoryView(
                        panels,
                        onExit = {},
                        enabledActions =
                            setOf(
                                RewindStoryActionKind.SHARE_PANEL,
                                RewindStoryActionKind.SHARE_STATS,
                                RewindStoryActionKind.DELETE_REWIND,
                            ),
                    ) {
                        Text((it as SubtitledRewindPanelUiState).title)
                    }
                }
            }
            onNodeWithContentDescription("More rewind actions").performClick()
            mainClock.advanceTimeBy(6000)
            onNodeWithText("First moment").assertIsDisplayed()
        }

    @Test fun closeIsClickableAboveTheStoryTapLayer() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var exits = 0
            setContent { Story(onExit = { exits++ }) }
            onNodeWithContentDescription("Close rewind").performClick()
            assertEquals(1, exits)
            onNodeWithText("First moment").assertIsDisplayed()
        }

    @Test fun sharingTargetsTheActivePanelWithoutAdvancingIt() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            var shared: RewindPanelUiState? = null
            setContent { Story(onShare = { shared = it }) }
            onNodeWithTag("moment").performTouchInput { click(Offset(width * 0.75f, height * 0.5f)) }
            onNodeWithText("Second moment").assertIsDisplayed()
            onNodeWithContentDescription("Share this moment").performClick()
            assertEquals(panels[1], shared)
            onNodeWithText("Second moment").assertIsDisplayed()
        }

    @Test fun foldingKeepsTheCurrentMoment() =
        runDesktopComposeUiTest(width = 1200, height = 800) {
            val fold = mutableStateOf(FoldableLayoutInfo())
            setContent {
                provideFoldableLayoutInfo(fold.value) { Story() }
            }
            onNodeWithTag("moment").performTouchInput { click(Offset(width * 0.75f, height * 0.5f)) }
            onNodeWithText("Second moment").assertIsDisplayed()
            runOnIdle {
                fold.value =
                    FoldableLayoutInfo(
                        isFoldable = true,
                        hinge =
                            FoldableHingeInfo(
                                FoldableHingeOrientation.Vertical,
                                FoldableHingeState.HalfOpened,
                                FoldableOcclusionType.Full,
                                FoldableHingeBounds(590.dp, 0.dp, 610.dp, 800.dp, 20.dp, 800.dp),
                                true,
                            ),
                    )
            }
            onNodeWithText("Second moment").assertIsDisplayed()
            val momentBounds = onNodeWithTag("moment").fetchSemanticsNode().boundsInRoot
            assertTrue(momentBounds.right <= 590f, "The story must stay clear of the hinge")
            assertTrue(momentBounds.width > 500f)
            runOnIdle { fold.value = FoldableLayoutInfo() }
            onNodeWithText("Second moment").assertIsDisplayed()
            onNodeWithTag("moment").performTouchInput { click(Offset(width * 0.25f, height * 0.5f)) }
            onNodeWithText("First moment").assertIsDisplayed()
        }

    @Test fun externalSheetsPauseAutoAdvanceUntilDismissed() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            mainClock.autoAdvance = false
            val paused = mutableStateOf(true)
            setContent { Story(paused = paused.value) }
            onNodeWithContentDescription("Play").performClick()
            mainClock.advanceTimeBy(6000)
            onNodeWithText("First moment").assertIsDisplayed()
            runOnIdle { paused.value = false }
            mainClock.advanceTimeBy(6000)
            onNodeWithText("Second moment").assertIsDisplayed()
        }

    @Test fun chaptersOverlayJumpsDirectlyToSelectedPanel() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val noteOne = textPanel("00000000-0000-0000-0000-000000000011", "Signed lease on Hawthorne")
            val noteTwo = textPanel("00000000-0000-0000-0000-000000000012", "Walked to Laurelhurst Park")
            val noteThree = textPanel("00000000-0000-0000-0000-000000000013", "Cooked dinner after unpacking")
            setContent {
                LogDateTheme {
                    RewindDetailScreenContent(
                        uiState = RewindDetailUiState.Success(listOf(noteOne, noteTwo, noteThree)),
                        onExitRewind = {},
                        externalPause = true,
                    )
                }
            }

            onNodeWithText("Signed lease on Hawthorne").assertIsDisplayed()
            onNodeWithContentDescription("Chapters").performClick()
            onNodeWithText("03").assertIsDisplayed()
            onNodeWithText("Cooked dinner after unpacking").performClick()
            onNodeWithText("Cooked dinner after unpacking").assertIsDisplayed()
        }

    @Test fun inspectSheetHidesMemoryAndUndoRestoresIt() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val hiddenId = Uuid.parse("00000000-0000-0000-0000-000000000021")
            val noteOne = textPanel(hiddenId.toString(), "Missed the morning train in rain")
            val noteTwo = textPanel("00000000-0000-0000-0000-000000000022", "Met Sam at Division Co-op")
            val recordedHides = mutableListOf<Uuid>()
            val undoState = mutableStateOf<UndoHideState>(UndoHideState.Hidden)
            var undoClicks = 0

            setContent {
                LogDateTheme {
                    RewindDetailScreenContent(
                        uiState = RewindDetailUiState.Success(listOf(noteOne, noteTwo)),
                        onExitRewind = {},
                        externalPause = true,
                        curation =
                            RewindCurationControls.Enabled(
                                onHideSource = { id ->
                                    recordedHides += id
                                    undoState.value = UndoHideState.Available(id)
                                },
                                undoState = undoState.value,
                                onUndoHide = {
                                    undoClicks++
                                    undoState.value = UndoHideState.Hidden
                                },
                            ),
                    )
                }
            }

            onNodeWithContentDescription("Inspect entry").performClick()
            onNodeWithText("Hide from this Rewind").performClick()
            assertEquals(listOf(hiddenId), recordedHides)

            onNodeWithText("Removed from this Rewind").assertIsDisplayed()
            onNodeWithText("Undo").performClick()
            assertEquals(1, undoClicks)
        }

    @Test fun tappingPeekingRearCardPromotesItDirectlyToFront() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Story(paused = false) }
            onNodeWithText("First moment").assertIsDisplayed()
            val frontBounds = onNodeWithTag("moment").fetchSemanticsNode().boundsInRoot
            val rearBounds = onNodeWithContentDescription("Second moment").fetchSemanticsNode().boundsInRoot
            val exposedX =
                if (rearBounds.left < frontBounds.left) {
                    rearBounds.left + 12f
                } else {
                    rearBounds.right - 12f
                }
            onRoot().performTouchInput { click(Offset(exposedX, rearBounds.center.y)) }
            onNodeWithText("Second moment").assertIsDisplayed()
        }

    @Test fun draggingFrontCardPastThresholdDismissesForwardAndBackward() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Story(paused = false) }
            onNodeWithText("First moment").assertIsDisplayed()
            onNodeWithTag("moment").performTouchInput { swipeLeft() }
            onNodeWithText("Second moment").assertIsDisplayed()
            onNodeWithTag("moment").performTouchInput { swipeRight() }
            onNodeWithText("First moment").assertIsDisplayed()
        }

    @Test fun autoAdvanceIsOptInThroughBottomDockPlayButton() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            mainClock.autoAdvance = false
            setContent { Story(paused = false) }
            mainClock.advanceTimeBy(6000)
            onNodeWithText("First moment").assertIsDisplayed()
            onNodeWithContentDescription("Play").performClick()
            mainClock.advanceTimeBy(6000)
            onNodeWithText("Second moment").assertIsDisplayed()
        }

    private fun textPanel(
        id: String,
        body: String,
    ): TextNoteRewindPanelUiState =
        TextNoteRewindPanelUiState(
            sourceId = Uuid.parse(id),
            timestamp = Instant.parse("2026-09-24T15:00:00Z"),
            content = body,
            dateFormatted = "Thursday, September 24".toUiText(),
        )

    @Composable
    private fun Story(
        paused: Boolean = true,
        onExit: () -> Unit = {},
        onShare: ((RewindPanelUiState) -> Unit)? = null,
    ) {
        LogDateTheme {
            RewindStoryView(
                panels = panels,
                modifier = Modifier.fillMaxSize(),
                onExit = onExit,
                externalPause = paused,
                enabledActions = if (onShare != null) setOf(RewindStoryActionKind.SHARE_PANEL) else emptySet(),
                onStoryEvent = { event ->
                    if (event is RewindStoryEvent.SharePanel) onShare?.invoke(event.panel)
                },
            ) { panel ->
                Box(Modifier.fillMaxSize().testTag("moment")) {
                    Text((panel as SubtitledRewindPanelUiState).title)
                }
            }
        }
    }

    private val panels =
        listOf(
            SubtitledRewindPanelUiState("First moment", "Monday".toUiText()),
            SubtitledRewindPanelUiState("Second moment", "Tuesday".toUiText()),
            SubtitledRewindPanelUiState("Third moment", "Wednesday".toUiText()),
        )
}
