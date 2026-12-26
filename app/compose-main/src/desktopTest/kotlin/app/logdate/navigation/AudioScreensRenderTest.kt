package app.logdate.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.client.awareness.daylight.DaylightPeriod
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.systemControlledSelection
import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.feature.core.main.HomeWorkspaceComposition
import app.logdate.feature.editor.ui.audio.ActiveRecordingDisplay
import app.logdate.feature.editor.ui.audio.AudioRecordingControls
import app.logdate.feature.editor.ui.audio.expansion.ImmersiveAudioScreen
import app.logdate.feature.editor.ui.editor.RecordingState
import app.logdate.feature.library.ui.detail.MediaDetailContent
import app.logdate.feature.library.ui.detail.MediaDetailUiState
import app.logdate.feature.rewind.ui.detail.AudioNotePanel
import app.logdate.shared.model.Transcript
import app.logdate.ui.audio.AudioContextProcessor
import app.logdate.ui.audio.AudioPlaybackDisplayInfo
import app.logdate.ui.audio.AudioPlaybackState
import app.logdate.ui.audio.LocalAudioContextProcessor
import app.logdate.ui.audio.LocalAudioPlaybackState
import app.logdate.ui.audio.MiniAudioPlayer
import app.logdate.ui.audio.WaveformStorage
import app.logdate.ui.audio.expansion.AudioNoteCard
import app.logdate.ui.audio.extraction.AmplitudeExtractor
import app.logdate.ui.audio.extraction.DesktopAmplitudeExtractor
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.LocalFoldableLayoutInfoOverride
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.workspace.WorkspaceDestination
import app.logdate.ui.workspace.WorkspacePanel
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class AudioScreensRenderTest {
    /** Read from a sound file as the app does, so the renders show real loudness and pitch. */
    private val recording = File("../../client/feature/onboarding/src/commonMain/composeResources/files/opening_voice_wish.wav")
    private val voice =
        runBlocking {
            val folder =
                object : MediaDirectories {
                    override fun directory(collection: MediaCollection): String = recording.absoluteFile.parent
                }
            DesktopAmplitudeExtractor(MediaFileResolver(folder)).extractAmplitudes(recording.canonicalPath)
        }

    /** The same voice as it arrives while recording, about ten times a second. */
    private val live = voice.filterIndexed { index, _ -> index % 4 == 0 }.take(48)
    private val recordedAt = Instant.parse("2026-10-13T20:20:00Z")
    private val words = "We walked down to the lake after dinner and nobody wanted to go home."

    private val processor =
        AudioContextProcessor(
            amplitudeExtractor =
                object : AmplitudeExtractor {
                    override suspend fun extractAmplitudes(
                        uri: String,
                        targetSampleCount: Int,
                    ) = voice
                },
            waveformStorage =
                object : WaveformStorage {
                    override suspend fun save(
                        audioUri: String,
                        amplitudes: List<Float>,
                    ) = Unit

                    override suspend fun load(audioUri: String): List<Float>? = null

                    override suspend fun exists(audioUri: String) = true

                    override suspend fun delete(audioUri: String) = Unit
                },
            coroutineContext = Dispatchers.Unconfined,
        )

    private val cards: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AudioNoteCard(voice, 0f, false, 73_000, expanded = false, excerpt = words)
            AudioNoteCard(voice, .4f, true, 73_000, expanded = true, transcript = words)
        }
    }

    private fun shoot(
        name: String,
        width: Int = 411,
        height: Int = 891,
        dark: Boolean = false,
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
        fold: FoldableLayoutInfo = FoldableLayoutInfo(),
        content: @Composable () -> Unit,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            LogDateTheme(darkTheme = dark, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalAudioContextProcessor provides processor,
                    LocalDensity provides Density(1f, fontScale),
                    LocalLayoutDirection provides direction,
                    LocalFoldableLayoutInfoOverride provides fold,
                ) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) { content() }
                }
            }
        }
        mainClock.advanceTimeBy(1_500)
        val pixels = onRoot().captureToImage().toPixelMap()
        val out = BufferedImage(pixels.width, pixels.height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) out.setRGB(x, y, pixels[x, y].toArgb())
        val dir = File(System.getProperty("audio.renders") ?: "build/reports/audio-screens").apply { mkdirs() }
        ImageIO.write(out, "png", File(dir, "$name.png"))
    }

    private val player: @Composable () -> Unit = {
        ImmersiveAudioScreen(
            amplitudes = voice,
            progress = .4f,
            isPlaying = true,
            daylightPeriod = DaylightPeriod.GOLDEN_HOUR,
            durationMs = 73_000,
            createdAt = recordedAt,
            outputSelection = systemControlledSelection(MediaDeviceKind.AUDIO_OUTPUT),
        )
    }

    private fun halfFolded(
        posture: FoldablePosture,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) = FoldableLayoutInfo(
        isFoldable = true,
        posture = posture,
        hinge =
            FoldableHingeInfo(
                if (posture == FoldablePosture.Book) FoldableHingeOrientation.Vertical else FoldableHingeOrientation.Horizontal,
                FoldableHingeState.HalfOpened,
                FoldableOcclusionType.None,
                FoldableHingeBounds(left.dp, top.dp, right.dp, bottom.dp, (right - left).dp, (bottom - top).dp),
                isSeparating = true,
            ),
    )

    @Test
    fun `recording fits a phone on its side, a half-folded phone and a tablet`() {
        val content: @Composable () -> Unit = {
            ActiveRecordingDisplay(live, 42.seconds, {}, {}, {}, Modifier.padding(16.dp), transcriptionText = words)
        }
        shoot("recording-landscape", width = 891, height = 411, content = content)
        shoot("recording-tablet", width = 1280, height = 800, content = content)
        shoot(
            "recording-tabletop",
            width = 840,
            height = 900,
            fold = halfFolded(FoldablePosture.Tabletop, 0, 450, 840, 450),
            content = content,
        )
        shoot("recording-large-text", fontScale = 2f, content = content)
        shoot("recording-rtl", direction = LayoutDirection.Rtl, content = content)
    }

    /** Nobody speaks in most recordings of a place, so there are no words to show and the sound names it. */
    @Test
    fun `a recording with no words is as finished as one with words`() {
        val recordingScreen: @Composable () -> Unit = {
            ActiveRecordingDisplay(live, 42.seconds, {}, {}, {}, Modifier.padding(16.dp))
        }
        shoot("ambient-recording", content = recordingScreen)
        shoot("ambient-recording-dark", dark = true, content = recordingScreen)
        shoot("ambient-recording-landscape", width = 891, height = 411, content = recordingScreen)
        shoot("ambient-recording-tablet", width = 1280, height = 800, content = recordingScreen)
        val tabletop = halfFolded(FoldablePosture.Tabletop, 0, 450, 840, 450)
        shoot("ambient-recording-tabletop", width = 840, height = 900, fold = tabletop, content = recordingScreen)
        shoot("ambient-recording-large-text", fontScale = 2f, content = recordingScreen)
        shoot("ambient-cards", height = 520) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AudioNoteCard(voice, 0f, false, 73_000, expanded = false, soundTitle = "Rain and birds")
                AudioNoteCard(voice, .4f, true, 73_000, expanded = true, soundTitle = "Rain and birds")
                AudioNoteCard(voice, 0f, false, 73_000, expanded = false)
            }
        }
    }

    /** A quiet place is worth recording too, so the last seconds before it saves offer to go on. */
    @Test
    fun `a quiet recording offers to keep going at every size`() {
        val hush = live.map { it.copy(level = it.level * .06f) }
        val recordingScreen: @Composable () -> Unit = {
            ActiveRecordingDisplay(hush, 118.seconds, {}, {}, {}, Modifier.padding(16.dp), quietStopInSeconds = 24)
        }
        shoot("quiet-recording", content = recordingScreen)
        shoot("quiet-recording-dark", dark = true, content = recordingScreen)
        shoot("quiet-recording-landscape", width = 891, height = 411, content = recordingScreen)
        shoot("quiet-recording-tablet", width = 1280, height = 800, content = recordingScreen)
        val tabletop = halfFolded(FoldablePosture.Tabletop, 0, 450, 840, 450)
        shoot("quiet-recording-tabletop", width = 840, height = 900, fold = tabletop, content = recordingScreen)
        shoot("quiet-recording-large-text", fontScale = 2f, content = recordingScreen)
        shoot("quiet-recording-rtl", direction = LayoutDirection.Rtl, content = recordingScreen)
    }

    /** The mini player under the content someone is browsing while a recording plays. */
    @Test
    fun `the mini player keeps a recording in reach at every size`() {
        val playing =
            AudioPlaybackState(
                currentlyPlayingId = Uuid.parse("0194b1c0-0000-7000-8000-000000000001"),
                currentUri = "beach.m4a",
                isPlaying = true,
                progress = .4f,
                duration = 73.seconds,
                displayInfo = AudioPlaybackDisplayInfo("We walked down to the lake after dinner"),
            )
        val home: @Composable () -> Unit = {
            CompositionLocalProvider(LocalAudioPlaybackState provides playing) {
                HomeWorkspaceComposition(
                    destinations =
                        listOf(
                            WorkspaceDestination("Timeline", "Timeline", Icons.Default.Today),
                            WorkspaceDestination("Library", "Library", Icons.Default.PhotoLibrary),
                            WorkspaceDestination("Journals", "Journals", Icons.Default.Book),
                        ),
                    selectedKey = "Timeline",
                    onSelect = {},
                    onCreate = {},
                    onSearch = {},
                    dock = { MiniAudioPlayer(onOpenFullPlayer = {}) },
                ) {
                    WorkspacePanel(Modifier.fillMaxSize()) { cards() }
                }
            }
        }
        shoot("mini-player", content = home)
        shoot("mini-player-dark", dark = true, content = home)
        shoot("mini-player-landscape", width = 891, height = 411, content = home)
        shoot("mini-player-foldable", width = 840, height = 900, content = home)
        shoot("mini-player-tablet", width = 1280, height = 800, content = home)
        val tabletop = halfFolded(FoldablePosture.Tabletop, 0, 450, 840, 450)
        shoot("mini-player-tabletop", width = 840, height = 900, fold = tabletop, content = home)
        shoot("mini-player-large-text", fontScale = 2f, content = home)
        shoot("mini-player-rtl", direction = LayoutDirection.Rtl, content = home)
    }

    @Test
    fun renders() {
        for (dark in listOf(false, true)) {
            val mode = if (dark) "-dark" else ""
            shoot("cards$mode", height = 520, dark = dark, content = cards)
            shoot("player$mode", dark = dark, content = player)
            shoot("recording$mode", dark = dark) {
                ActiveRecordingDisplay(live, 42.seconds, {}, {}, {}, Modifier.padding(16.dp), transcriptionText = words)
            }
            shoot("recording-paused$mode", dark = dark) {
                ActiveRecordingDisplay(live, 42.seconds, {}, {}, {}, Modifier.padding(16.dp), isPaused = true)
            }
            shoot("record-start$mode", dark = dark) {
                AudioRecordingControls(RecordingState.INACTIVE, emptyList(), 0.seconds, {}, {}, Modifier.padding(16.dp))
            }
            shoot("library$mode", dark = dark) {
                MediaDetailContent(
                    state =
                        MediaDetailUiState.AudioContent(
                            mediaId = Uuid.parse("0194b1c0-0000-7000-8000-000000000001"),
                            mediaRef = "voice.m4a",
                            createdAt = recordedAt,
                            durationMs = 73_000,
                            transcript = words,
                            location = null,
                        ),
                    onBack = {},
                    audioProgress = .4f,
                    isAudioPlaying = { true },
                )
            }
            shoot("rewind$mode", dark = dark) {
                AudioNotePanel(
                    sourceId = Uuid.parse("0194b1c0-0000-7000-8000-000000000001"),
                    uri = "voice.m4a",
                    durationMs = 73_000,
                    transcript = Transcript.Available(words),
                    dateFormatted = "October 13",
                    recordedAt = recordedAt,
                    isPlaying = true,
                    playbackProgress = .4f,
                    onTogglePlayback = { _, _ -> },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        shoot("player-tablet", width = 1280, height = 800, content = player)
        shoot("player-foldable", width = 840, height = 900, content = player)
        shoot("player-landscape", width = 891, height = 411, content = player)
        shoot("player-book", width = 840, height = 900, fold = halfFolded(FoldablePosture.Book, 420, 0, 420, 900), content = player)
        shoot("player-tabletop", width = 840, height = 900, fold = halfFolded(FoldablePosture.Tabletop, 0, 450, 840, 450), content = player)
        shoot("player-large-text", fontScale = 2f, content = player)
        shoot("cards-large-text", fontScale = 2f, content = cards)
        shoot("cards-rtl", height = 520, direction = LayoutDirection.Rtl, content = cards)
    }
}
