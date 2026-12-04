package app.logdate.client.e2e

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.logdate.feature.editor.ui.MainEditorContent
import app.logdate.feature.editor.ui.editor.AudioBlockUiState
import app.logdate.feature.editor.ui.editor.AudioCaptureState
import app.logdate.feature.editor.ui.editor.BlockType
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.state.BlocksUiState
import app.logdate.shared.model.Journal
import app.logdate.ui.media.MediaDeviceSelectorTags
import app.logdate.ui.theme.LogDateTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import kotlin.uuid.Uuid

@RunWith(AndroidJUnit4::class)
class EditorAudioBlockE2ETest {
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(composeRule).around(ComposeFailureEvidenceRule(composeRule))

    @Test
    fun `compact editor audio block exposes playback route controls`() {
        assumeTrue(screenWidthDp() < 600)
        setEditorAudioContent()

        composeRule.waitForIdle()
        assertPlaybackRouteControlsAreUsable()
    }

    @Test
    fun `expanded editor audio block exposes playback route controls`() {
        assumeTrue(screenWidthDp() >= 600)
        setEditorAudioContent()

        composeRule.waitForIdle()
        assertPlaybackRouteControlsAreUsable()
    }

    private fun assertPlaybackRouteControlsAreUsable() {
        composeRule
            .onAllNodesWithTag(MediaDeviceSelectorTags.chip("Audio output"))[0]
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()

        composeRule.onNodeWithText("Open output switcher").assertIsDisplayed()
        composeRule
            .onNodeWithTag(MediaDeviceSelectorTags.systemSettingsButton("Audio output"))
            .assertIsDisplayed()
            .assertHasClickAction()

        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
    }

    private fun setEditorAudioContent() {
        val audioBlockId = Uuid.random()
        val audioBlock =
            AudioBlockUiState(
                id = audioBlockId,
                captureState =
                    AudioCaptureState.Ready(
                        uri = emptyAudioFileUri(),
                        durationMs = 84_000L,
                    ),
                caption = "Walkthrough audio",
            )
        val journal = Journal(title = "Field notes")

        composeRule.runOnUiThread {
            composeRule.activity.setContent {
                LogDateTheme(dynamicColor = false) {
                    MainEditorContent(
                        uiState =
                            BlocksUiState(
                                blocks = listOf(audioBlock),
                                expandedBlockId = audioBlockId,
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

    private fun emptyAudioFileUri(): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "editor-audio-block.m4a")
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
