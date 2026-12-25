package app.logdate.feature.rewind.ui.components

import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.feature.rewind.ui.overview.RewindSceneMemory
import app.logdate.shared.model.MapPoint
import app.logdate.shared.model.WeatherCategory
import app.logdate.shared.model.WeatherContext
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class RewindWeekSceneArtifactsTest {
    private val sampleId = Uuid.parse("00000000-0000-0000-0000-000000000044")
    private val start = LocalDate(2026, 10, 26)
    private val end = LocalDate(2026, 11, 1)

    @Test
    fun photoLedWeekComposesRealMediaArtifactsWithPhotoFirst() {
        val rewind =
            RewindPreviewUiState(
                message = "A week on the coast.",
                rewindId = sampleId,
                label = "Week 44",
                title = "Big Sur weekend",
                start = start,
                end = end,
                rewindAvailable = true,
                memories =
                    listOf(
                        RewindSceneMemory.Visual("file:///photo1.jpg", "Sunset over cliffs"),
                        RewindSceneMemory.Writing("Stopped at the bluff before the fog rolled in."),
                        RewindSceneMemory.Recording(42_000, "Wind on the bridge."),
                    ),
                weatherContext = WeatherContext(WeatherCategory.SUNNY, 19.0, 22.0, 14.0, 0.0),
            )
        val artifacts = composePortalArtifacts(rewind)
        assertEquals(3, artifacts.size)
        assertTrue(artifacts.first() is PortalArtifact.PhotoPrint)
        assertTrue(artifacts.any { it is PortalArtifact.NoteCard })
        assertTrue(artifacts.any { it is PortalArtifact.VoiceCard })
    }

    @Test
    fun routeLedZeroPhotoWeekComposesRouteCardFirst() {
        val t = Instant.fromEpochSeconds(1_760_000_000)
        val rewind =
            RewindPreviewUiState(
                message = "Walked across three neighborhoods.",
                rewindId = sampleId,
                label = "Week 44",
                title = "Long walks",
                start = start,
                end = end,
                rewindAvailable = true,
                primaryLocation = "San Francisco",
                locationPath =
                    listOf(
                        MapPoint(37.7749, -122.4194, t),
                        MapPoint(37.7694, -122.4862, t),
                        MapPoint(37.7604, -122.4009, t),
                    ),
            )
        val artifacts = composePortalArtifacts(rewind)
        assertEquals(1, artifacts.size)
        assertTrue(artifacts.first() is PortalArtifact.RouteCard)
    }

    @Test
    fun writingOnlyWeekKeepsOnlyRealNotes() {
        val rewind =
            RewindPreviewUiState(
                message = "Quiet week indoors.",
                rewindId = sampleId,
                label = "Week 44",
                title = "Pages by the window",
                start = start,
                end = end,
                rewindAvailable = true,
                memories =
                    listOf(
                        RewindSceneMemory.Writing("Coffee got cold twice while I finished the chapter."),
                        RewindSceneMemory.Writing("A slower start. The walk was worth keeping."),
                    ),
            )
        val artifacts = composePortalArtifacts(rewind)
        assertEquals(2, artifacts.size)
        assertTrue(artifacts.all { it is PortalArtifact.NoteCard })
    }

    @Test
    fun minimalWeekReturnsNoFabricatedArtifacts() {
        val rewind =
            RewindPreviewUiState(
                message = "Your week in review",
                rewindId = sampleId,
                label = "This Week",
                title = "A Week of New Beginnings",
                start = start,
                end = end,
                rewindAvailable = true,
            )
        val artifacts = composePortalArtifacts(rewind)
        assertTrue(artifacts.isEmpty())
    }

    @Test
    fun slotLayoutStaysWithinBoundsOnCompactAndLandscapeViewports() {
        val t = Instant.fromEpochSeconds(1_760_000_000)
        val artifacts =
            listOf(
                PortalArtifact.PhotoPrint("file:///photo.jpg"),
                PortalArtifact.NoteCard("Stopped by the bluff before the fog rolled in."),
                PortalArtifact.VoiceCard(42_000, "Wind on the bridge."),
                PortalArtifact.RouteCard(
                    listOf(
                        MapPoint(37.7749, -122.4194, t),
                        MapPoint(37.7694, -122.4862, t),
                        MapPoint(37.7604, -122.4009, t),
                    ),
                    "San Francisco",
                ),
            )
        val viewports =
            listOf(
                120.dp to 120.dp,
                240.dp to 140.dp,
                280.dp to 180.dp,
                320.dp to 200.dp,
                700.dp to 190.dp,
            )
        viewports.forEach { (maxW, maxH) ->
            val usableW = maxW.coerceAtLeast(120.dp)
            val usableH = maxH.coerceAtLeast(120.dp)
            artifacts.forEach { artifact ->
                (0..2).forEach { depthIndex ->
                    val slot =
                        slotForArtifact(
                            artifact = artifact,
                            depthIndex = depthIndex,
                            totalCount = 3,
                            maxWidth = maxW,
                            maxHeight = maxH,
                            imageAspect = 4f / 3f,
                            direction = 1f,
                            wide = maxW >= 600.dp,
                        )
                    assertTrue(slot.width > 0.dp, "width must be positive for $artifact at $maxW x $maxH depth=$depthIndex")
                    assertTrue(slot.height > 0.dp, "height must be positive for $artifact at $maxW x $maxH depth=$depthIndex")
                    assertTrue(slot.width <= usableW, "width ${slot.width} exceeded $usableW for $artifact depth=$depthIndex")
                    assertTrue(slot.height <= usableH, "height ${slot.height} exceeded $usableH for $artifact depth=$depthIndex")
                }
            }
        }
    }
}
