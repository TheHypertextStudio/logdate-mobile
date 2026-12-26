package app.logdate.feature.journals.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.AspectRatios
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JournalGridSizingTest {
    @Test fun expandedCollectionUsesRecognizableCoversRatherThanPhoneThumbnails() {
        assertTrue(journalGridMinimumCoverWidth(1168.dp) >= 240.dp)
        assertTrue(journalGridMinimumCoverWidth(720.dp) > journalGridMinimumCoverWidth(411.dp))
    }

    @Test fun compactAndSupportingPanelsStillFitTwoCovers() {
        assertTrue(journalGridMinimumCoverWidth(320.dp) <= 136.dp)
        assertTrue(journalGridMinimumCoverWidth(411.dp) <= 180.dp)
    }

    @Test fun aSidewaysPhoneShowsWholeCovers() {
        val width = journalGridMinimumCoverWidth(panelWidth = 859.dp, visibleHeight = 178.dp, fontScale = 1f)

        assertEquals(132.dp, width)
        assertEquals(178.dp, journalCoverHeight(coverWidth = 152.dp, visibleHeight = 178.dp))
    }

    @Test fun aPanelWithRoomKeepsFullCovers() {
        assertEquals(journalGridMinimumCoverWidth(411.dp), journalGridMinimumCoverWidth(411.dp, visibleHeight = 640.dp, fontScale = 1f))
        assertEquals(160.dp / AspectRatios.JOURNAL_COVER, journalCoverHeight(160.dp, visibleHeight = 640.dp))
        assertEquals(160.dp / AspectRatios.JOURNAL_COVER, journalCoverHeight(160.dp, visibleHeight = Dp.Infinity))
    }

    @Test fun largeTextKeepsCoversWideEnoughToRead() {
        assertTrue(journalGridMinimumCoverWidth(859.dp, visibleHeight = 178.dp, fontScale = 2f) >= 190.dp)
    }

    @Test fun coversNeverLieOnTheirSide() {
        assertTrue(journalCoverHeight(coverWidth = 200.dp, visibleHeight = 90.dp) > 200.dp)
    }
}
