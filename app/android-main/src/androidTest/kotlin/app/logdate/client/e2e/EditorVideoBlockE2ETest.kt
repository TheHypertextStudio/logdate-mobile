package app.logdate.client.e2e

import android.content.Context
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.logdate.feature.editor.ui.MainEditorContent
import app.logdate.feature.editor.ui.editor.BlockType
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import app.logdate.feature.editor.ui.state.BlocksUiState
import app.logdate.feature.editor.ui.video.VideoPlayerTags
import app.logdate.shared.model.Journal
import app.logdate.ui.theme.LogDateTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertFalse
import kotlin.uuid.Uuid

@RunWith(AndroidJUnit4::class)
class EditorVideoBlockE2ETest {
    val composeRule = createAndroidComposeRule<VideoPlaybackHostActivity>()

    private val outputRoutes = PlaybackOutputRouteRule()
    private val videoBlockId = Uuid.random()

    @get:Rule
    val rules: RuleChain =
        RuleChain
            .outerRule(composeRule)
            .around(outputRoutes)
            .around(ComposeFailureEvidenceRule(composeRule))

    @Test
    fun `compact editor video block exposes playback route and pip controls`() {
        assumeTrue(screenWidthDp() < 600)
        setEditorVideoContent(expandVideoBlock = false)

        composeRule.waitForIdle()
        assertEditorVideoControlsAreUsable()
    }

    @Test
    fun `expanded editor video block exposes playback route and pip controls`() {
        assumeTrue(screenWidthDp() >= 600)
        setEditorVideoContent(expandVideoBlock = true)

        composeRule.waitForIdle()
        assertEditorVideoControlsAreUsable()
    }

    private fun assertEditorVideoControlsAreUsable() {
        // A memory that is not open is one tappable card, so the player's frame merges into the
        // card's semantics; its own controls stay separate.
        composeRule.onNodeWithTag(VideoPlayerTags.ROOT, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(VideoPlayerTags.PIP_BUTTON).assertIsDisplayed().assertHasClickAction()
        assertBlockMenuLeavesPictureInPictureReachable()
        composeRule.assertPlaybackMovesToHeadphones(outputRoutes.routes)
    }

    private fun assertBlockMenuLeavesPictureInPictureReachable() {
        val menu =
            composeRule.onAllNodesWithTag("block_menu_$videoBlockId").fetchSemanticsNodes().firstOrNull() ?: return
        val pip = composeRule.onNodeWithTag(VideoPlayerTags.PIP_BUTTON).fetchSemanticsNode().boundsInRoot
        val overlaps = menu.boundsInRoot.overlaps(pip)
        assertFalse(overlaps, "The block menu at ${menu.boundsInRoot} covers picture-in-picture at $pip")
    }

    private fun setEditorVideoContent(expandVideoBlock: Boolean) {
        val videoBlock =
            VideoBlockUiState(
                id = videoBlockId,
                uri = emptyVideoFileUri(),
                caption = "Walkthrough clip",
                durationMs = 84_000L,
            )
        val journal = Journal(title = "Field notes")

        composeRule.runOnUiThread {
            composeRule.activity.setContent {
                LogDateTheme(dynamicColor = false) {
                    MainEditorContent(
                        uiState =
                            BlocksUiState(
                                blocks = listOf(videoBlock),
                                expandedBlockId = if (expandVideoBlock) videoBlockId else null,
                                availableJournals = listOf(journal),
                                selectedJournalIds = listOf(journal.id),
                                onBlockFocused = {},
                                onJournalSelectionChanged = {},
                                onUpdateBlock = {},
                                onCreateBlock = { _: BlockType, id: Uuid -> TextBlockUiState(id = id) },
                                onDeleteBlock = {},
                            ),
                        shouldReturnToPickerOnBack = false,
                        onDismissExpanded = {},
                    )
                }
            }
        }
    }

    private fun emptyVideoFileUri(): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "editor-video-block.mp4")
        if (!file.exists()) {
            file.writeBytes(ByteArray(0))
        }
        return Uri.fromFile(file).toString()
    }

    private fun screenWidthDp(): Int =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext
            .resources
            .configuration
            .screenWidthDp
}
