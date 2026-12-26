package app.logdate.feature.journals.ui

import androidx.compose.ui.unit.dp
import app.logdate.ui.common.AspectRatios
import kotlin.test.Test
import kotlin.test.assertNull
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

    @Test fun aSidewaysPhoneShowsWholeCoversInTheSameShape() {
        val width = checkNotNull(journalGridCompactCoverWidth(panelWidth = 891.dp, visibleHeight = 178.dp, fontScale = 1f))

        assertTrue(width / AspectRatios.JOURNAL_COVER <= 178.1.dp)
        assertTrue(width >= 96.dp)
    }

    @Test fun aPanelWithRoomKeepsFullCovers() {
        assertNull(journalGridCompactCoverWidth(411.dp, visibleHeight = 640.dp, fontScale = 1f))
    }

    @Test fun coversWiderThanTheMinimumStillShowWhole() {
        val width = checkNotNull(journalGridCompactCoverWidth(panelWidth = 360.dp, visibleHeight = 250.dp, fontScale = 1f))

        assertTrue(width in 132.dp..141.dp)
    }

    @Test fun largeTextKeepsCoversWideEnoughToRead() {
        assertTrue(checkNotNull(journalGridCompactCoverWidth(891.dp, visibleHeight = 178.dp, fontScale = 2f)) >= 190.dp)
    }

    @Test fun compactCoversAreNeverWiderThanFullOnes() {
        val compact = checkNotNull(journalGridCompactCoverWidth(320.dp, visibleHeight = 178.dp, fontScale = 2f))
        assertTrue(compact <= 136.dp)
    }
}
