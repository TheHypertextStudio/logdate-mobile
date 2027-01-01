@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package app.logdate.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.logdate.client.text.toUiText
import app.logdate.feature.rewind.ui.AudioNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.ImageRewindPanelUiState
import app.logdate.feature.rewind.ui.TextNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.detail.ImageNotePanel
import app.logdate.feature.rewind.ui.detail.RewindMemoryFrame
import app.logdate.feature.rewind.ui.detail.RewindMemoryLoadState
import app.logdate.feature.rewind.ui.detail.RewindMemoryStage
import app.logdate.feature.rewind.ui.detail.RewindRichMemoryText
import app.logdate.feature.rewind.ui.detail.RewindStoryContent
import app.logdate.feature.rewind.ui.detail.RewindStoryView
import app.logdate.shared.model.Transcript
import app.logdate.ui.theme.LogDateTheme
import coil3.ColorImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import kotlinx.coroutines.CompletableDeferred
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Populated production-composable renders; these fixtures do not emulate Android system bars. */
@OptIn(ExperimentalTestApi::class)
class RewindViewportCaptureTest {
    @Test fun normalMobileViewport() = capture("normal-mobile-fixture", 411, 891)

    @Test fun foldableSizedMobileViewport() = capture("foldable-sized-mobile-fixture", 674, 900)

    @Test fun landscapeTabletViewport() = capture("tablet-landscape-fixture", 1280, 800)

    @Test fun normalMobileReadingWidth() = capture("normal-mobile-reading", 411, 891, reading = true)

    @Test fun foldableSizedReadingWidth() = capture("foldable-sized-reading", 674, 900, reading = true)

    @Test fun landscapeTabletReadingWidth() = capture("tablet-landscape-reading", 1280, 800, reading = true)

    @Test fun shortWindowLongCaptionKeepsContrastAtSceneEdges() = capture("short-window-long-caption", 411, 480, scrollToEnd = true)

    @Test fun normalMobileAudioWidth() = capture("normal-mobile-audio", 411, 891, reading = true, audio = true)

    @Test fun foldableSizedAudioWidth() = capture("foldable-sized-audio", 674, 900, reading = true, audio = true)

    @Test fun landscapeTabletAudioWidth() = capture("tablet-landscape-audio", 1280, 800, reading = true, audio = true)

    @Test fun tallVideoMemoryFitsBelowChrome() = capture("portrait-video-memory", 411, 891, scrollToEnd = true, portraitVideo = true)

    @Test fun tabletTallVideoMemoryFitsBelowChrome() =
        capture("tablet-portrait-video-memory", 1280, 800, scrollToEnd = true, portraitVideo = true)

    @Test fun boundedMemoryKeepsItsIdentityAndSizeAcrossStates() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val state = mutableStateOf<RewindMemoryLoadState>(RewindMemoryLoadState.Loading)
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    LogDateTheme(dynamicColor = false) {
                        RewindMemoryStage { availableHeight ->
                            RewindMemoryFrame(
                                "stable-bounded-memory",
                                state.value,
                                Modifier
                                    .widthIn(
                                        max = 600.dp,
                                    ).fillMaxWidth()
                                    .heightIn(min = minOf(240.dp, availableHeight), max = availableHeight),
                            ) {
                                RewindRichMemoryText(
                                    "## A bounded memory\n\nThe same block stays mounted.",
                                    Modifier.fillMaxWidth().padding(24.dp),
                                )
                            }
                        }
                    }
                }
            }
            val initial = onNodeWithTag("rewind_memory_stable-bounded-memory").fetchSemanticsNode()
            val initialBounds = initial.boundsInRoot
            assertEquals(600f, initial.boundsInRoot.width)
            assertEquals(240f, initial.boundsInRoot.height)

            fun assertClippedCorner() {
                val pixels = onRoot().captureToImage().toPixelMap()
                assertEquals(Color.Black.toArgb(), pixels[initialBounds.left.toInt() + 1, initialBounds.top.toInt() + 1].toArgb())
            }
            assertClippedCorner()
            for (next in listOf(RewindMemoryLoadState.Ready, RewindMemoryLoadState.Unavailable)) {
                runOnIdle { state.value = next }
                val actual = onNodeWithTag("rewind_memory_stable-bounded-memory").fetchSemanticsNode()
                assertEquals(initial.id, actual.id)
                assertEquals(initialBounds, actual.boundsInRoot)
                assertClippedCorner()
            }
        }

    @Test fun uncaptionedPhotoClipsItsBitmapAtTheWholeMemoryCorner() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                val handler = remember { AsyncImagePreviewHandler { ColorImage(Color.White.toArgb(), 600, 400) } }
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, 1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides handler,
                ) {
                    LogDateTheme(dynamicColor = false) {
                        ImageNotePanel("fixture://bare-photo", null, "Tuesday", memoryId = "bare-photo")
                    }
                }
            }
            waitUntil(timeoutMillis = 5_000) {
                onNodeWithTag("rewind_memory_bare-photo").fetchSemanticsNode().config[SemanticsProperties.StateDescription] ==
                    "Memory loaded"
            }
            val bounds = onNodeWithTag("rewind_memory_bare-photo").fetchSemanticsNode().boundsInRoot
            val pixels = onRoot().captureToImage().toPixelMap()
            val x = bounds.left.toInt()
            val y = bounds.bottom.toInt() - 2
            assertEquals(
                Color.Black.toArgb(),
                pixels[x + 3, y].toArgb(),
                "Clip the decoded bitmap with the uncaptioned memory's 24dp shape",
            )
            assertEquals(Color.White.toArgb(), pixels[x + 30, y].toArgb(), "The bitmap must still reach the flat part of the lower edge")
        }

    @Test fun uncaptionedPhotoTakesThePicturesOwnShape() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                val handler = remember { AsyncImagePreviewHandler { ColorImage(Color.White.toArgb(), 600, 600) } }
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, 1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides handler,
                ) {
                    LogDateTheme(dynamicColor = false) {
                        ImageNotePanel("fixture://square-photo", null, "Tuesday", memoryId = "square-photo")
                    }
                }
            }
            waitUntil(timeoutMillis = 5_000) {
                onNodeWithTag("rewind_memory_square-photo").fetchSemanticsNode().config[SemanticsProperties.StateDescription] ==
                    "Memory loaded"
            }
            waitForIdle()
            val frame = onNodeWithTag("rewind_memory_square-photo").fetchSemanticsNode().boundsInRoot
            assertEquals(1f, frame.width / frame.height, 0.01f)
            val pixels = onRoot().captureToImage().toPixelMap()
            for (x in listOf(frame.left.toInt() + 2, frame.center.x.toInt(), frame.right.toInt() - 3)) {
                assertEquals(Color.White.toArgb(), pixels[x, frame.center.y.toInt()].toArgb(), "The picture reaches the frame's edge at $x")
            }
        }

    @Test fun delayedPortraitKeepsTheActualFrameStable() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val gate = CompletableDeferred<Unit>()
            setContent {
                val handler =
                    remember {
                        AsyncImagePreviewHandler {
                            gate.await()
                            ColorImage(Color.White.toArgb(), 600, 1200)
                        }
                    }
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, 1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides handler,
                ) {
                    LogDateTheme(dynamicColor = false) {
                        ImageNotePanel("fixture://delayed-portrait", "A portrait memory", "Tuesday", memoryId = "delayed-portrait")
                    }
                }
            }
            val initial = onNodeWithTag("rewind_memory_delayed-portrait").fetchSemanticsNode()
            val initialBounds = initial.boundsInRoot
            runOnIdle { gate.complete(Unit) }
            waitUntil(timeoutMillis = 5_000) {
                onNodeWithTag("rewind_memory_delayed-portrait").fetchSemanticsNode().config[SemanticsProperties.StateDescription] ==
                    "Memory loaded"
            }
            onNodeWithText("A portrait memory").assertIsDisplayed()
            val ready = onNodeWithTag("rewind_memory_delayed-portrait").fetchSemanticsNode()
            assertEquals(initial.id, ready.id)
            assertEquals(initialBounds, ready.boundsInRoot, "Actual image completion must not resize its placeholder")
            val media = onNodeWithTag("rewind_media_delayed-portrait").fetchSemanticsNode().boundsInRoot
            val pixels = onRoot().captureToImage().toPixelMap()
            val span =
                (media.left.toInt() until media.right.toInt()).count {
                    pixels[it, media.center.y.toInt()].toArgb() ==
                        Color.White.toArgb()
                }
            assertTrue(
                kotlin.math.abs(span / media.height - 0.5f) < 0.03f,
                "The actual portrait pixels must preserve their 1:2 aspect ratio",
            )
        }

    @Test fun shortPortraitKeepsCaptionReadable() = capture("short-portrait-memory", 411, 400, scrollToEnd = true, portraitVideo = true)

    @Test fun firstEntryKeepsBackgroundAtSceneEdges() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            mainClock.autoAdvance = false
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    LogDateTheme(dynamicColor = false) {
                        RewindStoryView(
                            panels =
                                listOf(
                                    ImageRewindPanelUiState(
                                        Uuid.random(),
                                        Instant.parse("2026-10-20T12:00:00Z"),
                                        "fixture://entry",
                                        "",
                                        "Tuesday".toUiText(),
                                    ),
                                ),
                            onExit = {},
                            isFirstView = true,
                            externalPause = true,
                        ) { Box(Modifier.fillMaxSize().background(Color(0xFFD8EBF7))) }
                    }
                }
            }
            mainClock.advanceTimeBy(1)
            val scene = onNodeWithTag("rewind-story-focus").fetchSemanticsNode().boundsInRoot
            assertEquals(0f, scene.left, "First entry must not shrink the scene background")
            assertEquals(411f, scene.right)
            val pixels = onRoot().captureToImage().toPixelMap()
            assertTrue(pixels[2, 2].luminance() < 0.05f, "Stage backdrop surrounds the card")
            assertEquals(Color(0xFFD8EBF7).toArgb(), pixels[scene.center.x.toInt(), scene.center.y.toInt()].toArgb())
        }

    private fun capture(
        name: String,
        width: Int,
        height: Int,
        scrollToEnd: Boolean = false,
        reading: Boolean = false,
        audio: Boolean = false,
        portraitVideo: Boolean = false,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        val id = Uuid.parse("00000000-0000-0000-0000-000000000038")
        var voiceCard = Color.Unspecified
        setContent {
            val image =
                remember {
                    ColorImage(
                        (
                            if (width ==
                                411
                            ) {
                                Color.White
                            } else {
                                Color(0xFFD8EBF7)
                            }
                        ).toArgb(),
                        600,
                        if (portraitVideo) 1200 else 400,
                    )
                }
            val handler = remember(image) { AsyncImagePreviewHandler { image } }
            CompositionLocalProvider(
                LocalDensity provides Density(1f, 1f),
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides handler,
            ) {
                LogDateTheme(dynamicColor = false) {
                    voiceCard = MaterialTheme.colorScheme.primaryContainer
                    RewindStoryView(
                        panels =
                            listOf(
                                if (audio) {
                                    AudioNoteRewindPanelUiState(
                                        id,
                                        Instant.parse("2026-10-20T12:00:00Z"),
                                        "fixture://audio",
                                        42000,
                                        Transcript.Available("A quiet walk. Room to remember the afternoon."),
                                        "Tuesday".toUiText(),
                                    )
                                } else if (reading) {
                                    TextNoteRewindPanelUiState(
                                        id,
                                        Instant.parse("2026-10-20T12:00:00Z"),
                                        "## A quiet walk\n\nRoom to **remember** the afternoon. A memory should remain readable on a wide display, with a calm leading edge and room around the words.",
                                        "Tuesday".toUiText(),
                                    )
                                } else {
                                    ImageRewindPanelUiState(
                                        id,
                                        Instant.parse("2026-10-20T12:00:00Z"),
                                        "fixture://rewind-photo",
                                        "## A quiet walk\n\nRoom to **remember** the afternoon." +
                                            if (scrollToEnd) {
                                                "\n\n" +
                                                    (1..20).joinToString("\n\n") { "Remembering moment $it on the walk home." } +
                                                    "\n\nLast detail"
                                            } else {
                                                ""
                                            },
                                        "Tuesday".toUiText(),
                                        isVideoFrame = portraitVideo,
                                    )
                                },
                            ),
                        onExit = {},
                        externalPause = true,
                    ) { RewindStoryContent(it) }
                }
            }
        }
        onNodeWithText("A quiet walk", substring = true).assertIsDisplayed()
        val scene = onNodeWithTag("rewind-story-focus").fetchSemanticsNode().boundsInRoot
        run {
            val memory = onNodeWithTag("rewind_memory_$id").fetchSemanticsNode().boundsInRoot
            assertTrue(
                memory.width >= minOf(240f, scene.width * 0.76f),
                "A short viewport must not collapse the whole memory below readable width: $memory",
            )
            assertTrue(memory.width <= if (reading) 600f else 760f, "The whole memory surface must be capped: $memory")
            assertTrue(
                memory.width < scene.width && memory.height <= scene.height * 0.82f,
                "The whole memory must stay inside its scene: memory=$memory scene=$scene",
            )
            assertTrue(
                memory.left > scene.left && memory.right < scene.right && memory.top > scene.top && memory.bottom < scene.bottom,
                "Visible scene background must surround the whole memory",
            )
            assertTrue(kotlin.math.abs(memory.center.x - scene.center.x) <= 1f, "Center the whole memory, not only its text")
        }
        assertEquals(minOf(width, 1200).toFloat(), scene.width)
        assertEquals(height.toFloat(), scene.height)
        if (audio) {
            val transcript = onNodeWithText("A quiet walk", substring = true).fetchSemanticsNode().boundsInRoot
            val toggle = onNodeWithText("Show transcript").fetchSemanticsNode().boundsInRoot
            assertTrue(toggle.top >= transcript.bottom, "Transcript actions must not overlap its text")
        }
        val readable = onAllNodes(hasScrollAction()).fetchSemanticsNodes().maxBy { it.boundsInRoot.width }.boundsInRoot
        assertTrue(readable.width <= if (reading) 600f else 760f, "Memory content needs its own Apple-aligned maximum: $readable")
        assertTrue(kotlin.math.abs(readable.center.x - scene.center.x) <= 1f, "Memory content must be centered inside its scene")
        if (!reading) {
            val media =
                onNode(
                    hasContentDescription(if (portraitVideo) "Tuesday" else "A quiet walk", substring = true),
                ).fetchSemanticsNode().boundsInRoot
            assertTrue(media.width <= 760f, "Media memory must keep its own maximum, independently from the scene: $media")
            val date = onNodeWithText("Tuesday").fetchSemanticsNode().boundsInRoot
            assertTrue(
                date.top >= media.bottom,
                "Date metadata sits cleanly in the instant-print chin below the photo: date=$date media=$media",
            )
            if (portraitVideo) {
                val videoLabel = onNodeWithText("Video still").fetchSemanticsNode().boundsInRoot
                val close = onNode(hasContentDescription("Close rewind")).fetchSemanticsNode().boundsInRoot
                assertTrue(videoLabel.bottom < close.top, "Video metadata must clear the bottom playback dock")
            }
        }
        mainClock.advanceTimeBy(500)
        waitForIdle()
        if (scrollToEnd) onNodeWithText("Last detail").performScrollTo().assertIsDisplayed()
        val image = onRoot().captureToImage()
        val pixels = image.toPixelMap()
        val memoryShape = onNodeWithTag("rewind_memory_$id").fetchSemanticsNode().boundsInRoot

        fun framePixel(
            x: Int,
            y: Int,
        ) = pixels[memoryShape.left.toInt() + x, memoryShape.top.toInt() + y].toArgb()
        if (reading || audio) {
            assertTrue(
                pixels[memoryShape.left.toInt() + 1, memoryShape.top.toInt() + 1].luminance() < 0.05f,
                "Reading/audio memory clips its 24dp corner cleanly against the dark stage",
            )
            val card = if (audio) voiceCard else Color(0xFF1A1A1A)
            assertEquals(card.toArgb(), framePixel(12, 24), "Audio notes use the theme and reading memories keep their dark card")
        } else {
            assertEquals(
                Color(0xFFF9F1E5).toArgb(),
                framePixel(3, 3),
                "Captioned photo adopts instant-print #F9F1E5 paper with 3dp outer corners",
            )
        }
        val edgeX = scene.left.toInt() + 2
        assertTrue(
            pixels[edgeX, height / 2].luminance() < 0.05f,
            "The dark scene backdrop must surround the whole bounded memory card",
        )
        val linkContrast = (darkColorScheme().primary.luminance() + 0.05f) / (pixels[edgeX, height - 2].luminance() + 0.05f)
        assertTrue(linkContrast >= 4.5f, "Shared Markdown links need 4.5:1 contrast against the image caption: $linkContrast")
        for (y in height / 2 + 1 until height) {
            assertTrue(
                kotlin.math.abs(pixels[edgeX, y].red - pixels[edgeX, y - 1].red) < 0.04f,
                "Caption contrast must not introduce a hard horizontal seam at y=$y",
            )
        }
        val directory = System.getenv("LOGDATE_REWIND_CAPTURE_DIR") ?: return@runDesktopComposeUiTest
        val output = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until image.height) for (x in 0 until image.width) output.setRGB(x, y, pixels[x, y].toArgb())
        val target = File(directory, "$name.png")
        target.parentFile.mkdirs()
        check(ImageIO.write(output, "png", target))
        File(
            directory,
            "$name.txt",
        ).writeText(
            "renderer=headless desktop Compose production Rewind composables\nviewport=${width}x${height}dp\ndensity=1\nfontScale=1\nAndroidSystemUI=not emulated\nnativeFoldPosture=not emulated\n",
        )
    }
}
