package app.logdate.feature.rewind.ui

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RewindCoverPresentationTest {
    @Test fun pendingCoverLeavesRoomToDiscoverTheNextStory() {
        val cover = pendingRewindCoverSize(DpSize(411.dp, 650.dp))
        assertTrue(cover.height + 48.dp < 650.dp)
        assertTrue(cover.width <= 411.dp - 32.dp)
        assertTrue(cover.height >= 320.dp)
    }

    @Test fun coversStayUprightInEverySpace() {
        val sides = listOf(140, 183, 260, 320, 411, 600, 800, 1000, 1280, 1920).map { it.dp }
        for (width in sides) {
            for (height in sides) {
                val cover = rewindCoverSize(DpSize(width, height))
                val proportions = cover.width / cover.height
                assertTrue(proportions >= NARROWEST_REWIND_COVER - TOLERANCE, "Cover in $width x $height is too narrow: $proportions")
                assertTrue(proportions <= WIDEST_REWIND_COVER + TOLERANCE, "Cover in $width x $height is stretched: $proportions")
                assertTrue(cover.width <= width && cover.height <= height, "$cover is larger than $width x $height")
                val pending = pendingRewindCoverSize(DpSize(width, height))
                assertTrue(pending.width / pending.height <= WIDEST_REWIND_COVER + TOLERANCE, "$pending is stretched")
            }
        }
    }

    @Test fun focusedStoryUsesGentleSeparationAndScrollDepthIsBounded() {
        val focused = rewindCoverElevation(0f, false)
        val distant = rewindCoverElevation(1f, false)
        assertTrue(focused > distant)
        assertTrue(distant >= 1.dp)
        assertEquals(distant, rewindCoverElevation(-5f, false))
    }

    @Test fun reducedMotionKeepsStaticDepthWithoutScrollScaling() {
        val focused = rewindCoverElevation(0f, true)
        assertEquals(focused, rewindCoverElevation(1f, true))
        assertTrue(focused > 0.dp)
    }

    @Test fun depthIsASubtleSeparationRatherThanAnObjectEffect() {
        assertTrue(rewindCoverElevation(0f, false) <= 3.dp)
        assertTrue(rewindCoverElevation(0f, false) - rewindCoverElevation(1f, false) <= 1.dp)
    }

    private companion object {
        const val TOLERANCE = 0.001f
    }
}
