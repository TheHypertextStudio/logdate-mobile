package app.logdate.feature.print.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TurningLeafTest {
    @Test
    fun aLeafLiesFlatOnTheRightBeforeAndOnTheLeftAfter() {
        val before = turningLeaf(0f, isStiff = false)
        assertTrue(before.all { it.showsFront && it.height < NEARLY })
        assertEquals(1f, before.maxOf { it.endX }, NEARLY)

        val after = turningLeaf(1f, isStiff = false)
        assertTrue(after.none { it.showsFront })
        assertEquals(-1f, after.minOf { it.endX }, NEARLY)
    }

    @Test
    fun theLooseEdgeGoesFirst() {
        val halfway = turningLeaf(0.5f, isStiff = false).sortedBy { it.from }

        assertTrue(halfway.first().showsFront, "The spine lags behind")
        assertTrue(!halfway.last().showsFront)
    }

    @Test
    fun aCoverStaysInOnePiece() {
        val cover = turningLeaf(0.5f, isStiff = true).single()

        assertEquals(0f, cover.endX, NEARLY)
        assertEquals(1f, cover.slope, NEARLY)
    }

    private companion object {
        const val NEARLY = 0.001f
    }
}
