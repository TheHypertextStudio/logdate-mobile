@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.client.sharing.NoOpSharingLauncher
import app.logdate.client.sharing.SharingLauncher
import app.logdate.feature.editor.ui.editor.AudioBlockUiState
import app.logdate.feature.editor.ui.editor.AudioCaptureState
import app.logdate.ui.theme.LogDateTheme
import org.jetbrains.skia.Image
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TranscriptShareSheetTest {
    @Test
    fun `audio block shows share button only when transcript is non blank`() =
        runSkikoComposeUiTest(size = Size(390f, 640f)) {
            val blockWithTranscript =
                AudioBlockUiState(
                    captureState = AudioCaptureState.Ready("file:///walk.m4a", 12000),
                    transcription = "We walked past the bakery as it opened.",
                )
            setContent {
                LogDateTheme(dynamicColor = false) {
                    Column {
                        AudioBlockContent(
                            block = blockWithTranscript,
                            isExpanded = true,
                            isPlaying = false,
                            onPlayPauseClicked = {},
                            onDeleteClicked = {},
                            onSeekPositionChanged = {},
                            onSeekTimestampClicked = {},
                            showDeleteAction = false,
                            modifier = Modifier.fillMaxWidth().height(300.dp),
                        )
                        AudioBlockContent(
                            block = blockWithTranscript.copy(transcription = "   "),
                            isExpanded = true,
                            isPlaying = false,
                            onPlayPauseClicked = {},
                            onDeleteClicked = {},
                            onSeekPositionChanged = {},
                            onSeekTimestampClicked = {},
                            showDeleteAction = false,
                            modifier = Modifier.fillMaxWidth().height(240.dp),
                        )
                    }
                }
            }
            assertEquals(
                1,
                onAllNodes(
                    androidx.compose.ui.test
                        .hasContentDescription("Share transcript"),
                ).fetchSemanticsNodes().size,
            )
            onNodeWithContentDescription("Share transcript").assertIsDisplayed()
        }

    @Test
    fun `transcription ui shows share button for non blank success and opens sheet`() =
        runSkikoComposeUiTest(size = Size(390f, 800f)) {
            val launcher = RecordingSharingLauncher(canShareMedia = true)
            setContent {
                LogDateTheme(dynamicColor = false) {
                    AudioTranscriptionUi(
                        transcriptionState = AudioUiState.TranscriptionState.Success(SAMPLE_TRANSCRIPT),
                        onRequestTranscription = {},
                        audioUri = "file:///morning-walk.m4a",
                        transcriptTitle = SAMPLE_TITLE,
                        transcriptDate = SAMPLE_DATE,
                        sharingLauncher = launcher,
                    )
                }
            }
            onNodeWithContentDescription("Share transcript").assertIsDisplayed().performClick()
            waitForIdle()
            onNodeWithTag("share_option_transcript").assertIsDisplayed()
            onNodeWithTag("share_option_copy").assertIsDisplayed()
            onNodeWithTag("share_option_audio").assertIsDisplayed()
            onNodeWithTag("share_option_audio_and_transcript").assertIsDisplayed()
        }

    @Test
    fun `share sheet invokes sharing launcher for transcript audio and combined options`() =
        runSkikoComposeUiTest(size = Size(390f, 844f)) {
            val launcher = RecordingSharingLauncher(canShareMedia = true)
            var dismissed = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    TranscriptShareSheetContent(
                        transcript = SAMPLE_TRANSCRIPT,
                        sharingLauncher = launcher,
                        audioUri = "file:///morning-walk.m4a",
                        title = SAMPLE_TITLE,
                        date = SAMPLE_DATE,
                        onDismiss = { dismissed++ },
                    )
                }
            }
            val expectedFormatted =
                TranscriptShareFormatter.format(
                    transcript = SAMPLE_TRANSCRIPT,
                    title = SAMPLE_TITLE,
                    date = SAMPLE_DATE,
                )

            onNodeWithTag("share_option_transcript").performClick()
            assertEquals(1, launcher.calls.size)
            assertEquals(expectedFormatted, launcher.calls.last().text)
            assertTrue(
                launcher.calls
                    .last()
                    .mediaUris
                    .isEmpty(),
            )
            assertEquals(SAMPLE_TITLE, launcher.calls.last().title)
            assertEquals(1, dismissed)

            onNodeWithTag("share_option_audio").performClick()
            assertEquals(2, launcher.calls.size)
            assertEquals(null, launcher.calls.last().text)
            assertEquals(listOf("file:///morning-walk.m4a"), launcher.calls.last().mediaUris)
            assertEquals(2, dismissed)

            onNodeWithTag("share_option_audio_and_transcript").performClick()
            assertEquals(3, launcher.calls.size)
            assertEquals(expectedFormatted, launcher.calls.last().text)
            assertEquals(listOf("file:///morning-walk.m4a"), launcher.calls.last().mediaUris)
            assertEquals(3, dismissed)
        }

    @Test
    fun `share sheet hides audio options when media sharing is unavailable`() =
        runSkikoComposeUiTest(size = Size(390f, 844f)) {
            val launcher = RecordingSharingLauncher(canShareMedia = false)
            setContent {
                LogDateTheme(dynamicColor = false) {
                    TranscriptShareSheetContent(
                        transcript = SAMPLE_TRANSCRIPT,
                        sharingLauncher = launcher,
                        audioUri = "file:///morning-walk.m4a",
                        title = SAMPLE_TITLE,
                        date = SAMPLE_DATE,
                        onDismiss = {},
                    )
                }
            }
            onNodeWithTag("share_option_transcript").assertIsDisplayed()
            onNodeWithTag("share_option_copy").assertIsDisplayed()
            onNodeWithTag("share_option_audio").assertDoesNotExist()
            onNodeWithTag("share_option_audio_and_transcript").assertDoesNotExist()
        }

    @Test
    fun `copy transcript writes formatted text to clipboard`() =
        runSkikoComposeUiTest(size = Size(390f, 844f)) {
            val clipboard = RecordingClipboard()
            var copiedCount = 0
            setContent {
                CompositionLocalProvider(LocalClipboard provides clipboard) {
                    LogDateTheme(dynamicColor = false) {
                        TranscriptShareSheetContent(
                            transcript = SAMPLE_TRANSCRIPT,
                            sharingLauncher = RecordingSharingLauncher(canShareMedia = true),
                            audioUri = "file:///morning-walk.m4a",
                            title = SAMPLE_TITLE,
                            date = SAMPLE_DATE,
                            onDismiss = {},
                            onCopied = { copiedCount++ },
                        )
                    }
                }
            }
            onNodeWithTag("share_option_copy").performClick()
            waitForIdle()
            val expectedFormatted =
                TranscriptShareFormatter.format(
                    transcript = SAMPLE_TRANSCRIPT,
                    title = SAMPLE_TITLE,
                    date = SAMPLE_DATE,
                )
            assertEquals(expectedFormatted, clipboard.lastText)
            assertEquals(1, copiedCount)
            onNodeWithText("Copied to clipboard").assertIsDisplayed()
        }

    @Test
    fun `capture transcript share sheet screenshot`() =
        runSkikoComposeUiTest(size = Size(390f, 844f)) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            color = BottomSheetDefaults.ContainerColor,
                            shadowElevation = 6.dp,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outlineVariant)
                                TranscriptShareSheetContent(
                                    transcript = SAMPLE_TRANSCRIPT,
                                    sharingLauncher = RecordingSharingLauncher(canShareMedia = true),
                                    audioUri = "file:///morning-walk.m4a",
                                    title = SAMPLE_TITLE,
                                    date = SAMPLE_DATE,
                                    onDismiss = {},
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()
            val outputPath =
                File(
                    System.getProperty(
                        "logdate.transcript.share.screenshot",
                        "/Users/williecubed/.gemini/antigravity/brain/eb68f848-6c00-433b-8122-f4dac026cef9/transcript-share-sheet.png",
                    ),
                )
            outputPath.parentFile?.mkdirs()
            outputPath.writeBytes(
                requireNotNull(
                    Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(),
                ).bytes,
            )
            assertTrue(outputPath.exists() && outputPath.length() > 0L)
        }

    private data class ShareCall(
        val text: String?,
        val mediaUris: List<String>,
        val title: String?,
        val chooserTitle: String?,
    )

    private class RecordingSharingLauncher(
        override val canShareMedia: Boolean,
    ) : SharingLauncher by NoOpSharingLauncher {
        val calls = mutableListOf<ShareCall>()

        override fun shareContent(
            text: String?,
            mediaUris: List<String>,
            title: String?,
            chooserTitle: String?,
        ) {
            calls += ShareCall(text = text, mediaUris = mediaUris, title = title, chooserTitle = chooserTitle)
        }
    }

    private class RecordingClipboard : Clipboard {
        private var stored: ClipEntry? = null
        val lastText: String?
            get() {
                val transferable = stored?.nativeClipEntry as? Transferable ?: return null
                return if (transferable.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                    transferable.getTransferData(DataFlavor.stringFlavor) as? String
                } else {
                    null
                }
            }

        override suspend fun getClipEntry(): ClipEntry? = stored

        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
            stored = clipEntry
        }

        @Deprecated("Deprecated in Clipboard interface")
        override val nativeClipboard: NativeClipboard
            get() = throw UnsupportedOperationException("Not needed in test")
    }
}

private const val SAMPLE_TITLE = "Morning walk by the pier"
private const val SAMPLE_DATE = "December 29, 2026"
private const val SAMPLE_TRANSCRIPT =
    "The fog lifted right as we reached the end of the pier. " +
        "We grabbed cardamom buns from the corner bakery and watched the ferry pull out across the bay."
