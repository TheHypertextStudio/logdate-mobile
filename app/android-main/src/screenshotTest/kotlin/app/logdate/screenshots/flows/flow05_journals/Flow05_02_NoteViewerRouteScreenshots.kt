package app.logdate.screenshots.flows.flow05_journals

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import app.logdate.client.R
import app.logdate.client.awareness.daylight.DaylightPeriod
import app.logdate.client.media.device.MediaDeviceCategory
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.client.media.device.MediaDeviceUiState
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.text.toUiText
import app.logdate.feature.editor.ui.video.VideoPlayerContent
import app.logdate.feature.journals.ui.detail.AudioNoteViewerContent
import app.logdate.feature.journals.ui.detail.AudioNoteViewerUiState
import app.logdate.feature.journals.ui.detail.AudioPlaybackUiState
import app.logdate.feature.journals.ui.detail.NoteViewerErrorContent
import app.logdate.feature.journals.ui.detail.NoteViewerLoadingContent
import app.logdate.feature.journals.ui.detail.NoteViewerScaffoldContent
import app.logdate.feature.journals.ui.detail.NoteViewerShared
import app.logdate.feature.journals.ui.detail.TextNoteViewerContent
import app.logdate.screenshots.common.ScreenshotPreviewMatrix
import app.logdate.screenshots.common.ScreenshotTestData
import app.logdate.screenshots.common.ScreenshotTheme
import app.logdate.ui.audio.AudioContext
import app.logdate.ui.audio.AudioPlaybackDisplayInfo
import app.logdate.ui.audio.AudioPlaybackState
import app.logdate.ui.audio.LocalAudioPlaybackState
import com.android.tools.screenshot.PreviewTest
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

private const val sampleMediaUri = "android.resource://studio.hypertext.logdate.debug/mipmap/ic_launcher"

private val sharedNote =
    NoteViewerShared(
        noteId = Uuid.parse("00000000-0000-0000-0000-000000000091"),
        createdAt = ScreenshotTestData.baseInstant,
        lastUpdated = ScreenshotTestData.baseInstant,
        location =
            NoteLocation(
                coordinates = NoteCoordinates(latitude = 37.7749, longitude = -122.4194),
                place =
                    NotePlace(
                        id = Uuid.parse("00000000-0000-0000-0000-000000000092"),
                        name = "Mission District",
                        latitude = 37.7749,
                        longitude = -122.4194,
                    ),
            ),
    )

private val audioContext =
    AudioContext(
        amplitudes = ScreenshotTestData.mockAmplitudes,
        daylightPeriod = DaylightPeriod.GOLDEN_HOUR,
    )

private val controllableOutputSelection =
    MediaDeviceSelectionUiState(
        kind = MediaDeviceKind.AUDIO_OUTPUT,
        devices =
            listOf(
                MediaDeviceUiState(
                    id = "speaker",
                    label = "Phone speaker".toUiText(),
                    kind = MediaDeviceKind.AUDIO_OUTPUT,
                    category = MediaDeviceCategory.BUILT_IN,
                ),
                MediaDeviceUiState(
                    id = "bluetooth",
                    label = "Bluetooth headphones".toUiText(),
                    kind = MediaDeviceKind.AUDIO_OUTPUT,
                    category = MediaDeviceCategory.BLUETOOTH,
                    isExternal = true,
                ),
            ),
        selectedDeviceId = "speaker",
    )

@PreviewTest
@ScreenshotPreviewMatrix
@Composable
fun S01_NoteViewerLoading() {
    ScreenshotTheme {
        NoteViewerLoadingContent()
    }
}

@PreviewTest
@ScreenshotPreviewMatrix
@Composable
fun S02_NoteViewerError() {
    ScreenshotTheme {
        NoteViewerErrorContent(message = "Note not found")
    }
}

@PreviewTest
@ScreenshotPreviewMatrix
@Composable
fun S03_NoteViewerText() {
    ScreenshotTheme {
        NoteViewerScaffoldContent(
            shared = sharedNote,
            onGoBack = {},
        ) {
            TextNoteViewerContent(
                text =
                    """# Train ride home

                        |Captured the details before they blurred. The city felt **quieter than usual**.
                    """.trimMargin(),
                shared = sharedNote,
            )
        }
    }
}

@PreviewTest
@ScreenshotPreviewMatrix
@Composable
fun S04_NoteViewerImage() {
    ScreenshotTheme {
        NoteViewerScaffoldContent(
            shared = sharedNote,
            onGoBack = {},
        ) {
            Image(
                painter = painterResource(R.drawable.sample_note_photo),
                contentDescription = null,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@PreviewTest
@ScreenshotPreviewMatrix
@Composable
fun S05_NoteViewerVideo() {
    ScreenshotTheme {
        NoteViewerScaffoldContent(
            shared = sharedNote,
            onGoBack = {},
        ) {
            VideoPlayerContent(
                uri = sampleMediaUri,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large),
            )
        }
    }
}

@PreviewTest
@ScreenshotPreviewMatrix
@Composable
fun S06_NoteViewerAudio() {
    ScreenshotTheme {
        CompositionLocalProvider(
            LocalAudioPlaybackState provides
                AudioPlaybackState(
                    currentlyPlayingId = Uuid.parse("00000000-0000-0000-0000-000000000141"),
                    currentUri = "preview://note-viewer/audio",
                    isPlaying = true,
                    progress = 0.38f,
                    duration = 182_000L.milliseconds,
                    displayInfo =
                        AudioPlaybackDisplayInfo(
                            title = "Audio note",
                            subtitle = "3:02",
                        ),
                    outputSelection = controllableOutputSelection,
                ),
        ) {
            AudioNoteViewerContent(
                uiState =
                    AudioNoteViewerUiState.Ready(
                        mediaRef = "preview://note-viewer/audio",
                        durationMs = 182_000L,
                        createdAt = ScreenshotTestData.baseInstant,
                        context = audioContext,
                        playbackState = AudioPlaybackUiState(progress = 0.38f, isPlaying = true),
                    ),
                onGoBack = {},
            )
        }
    }
}
