package app.logdate.navigation

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldableSplitLayout
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ActivitySceneGeometryTest {
    @Test
    fun narrowBookRetainsPhysicalHingeWhenTwoPanesCannotFit() {
        val geometry = activitySceneGeometry(800.dp, 900.dp, book(), 1f)
        assertIs<FoldableSplitLayout.Vertical>(geometry.split)
        assertFalse(geometry.supportsRelatedPanes)
    }

    @Test
    fun largeTextRetainsPhysicalHingeForSingleRegionFallback() {
        val geometry = activitySceneGeometry(800.dp, 900.dp, book(), 2f)
        assertIs<FoldableSplitLayout.Vertical>(geometry.split)
        assertFalse(geometry.supportsRelatedPanes)
    }

    @Test
    fun shortLandscapeDoesNotForceRelatedPanes() {
        assertFalse(activitySceneGeometry(900.dp, 400.dp, FoldableLayoutInfo(), 1f).supportsRelatedPanes)
    }

    @Test
    fun usefulWideBoundsSupportRelatedPanes() {
        assertTrue(activitySceneGeometry(1280.dp, 900.dp, FoldableLayoutInfo(), 1f).supportsRelatedPanes)
    }

    @Test
    fun usefulWideBoundsSupportSettingsPanes() {
        assertTrue(activitySceneGeometry(1280.dp, 900.dp, FoldableLayoutInfo(), 1f).supportsSettingsPanes)
    }

    @Test
    fun narrowWindowsShortWindowsAndLargeTextDoNotSupportSettingsPanes() {
        assertFalse(activitySceneGeometry(411.dp, 891.dp, FoldableLayoutInfo(), 1f).supportsSettingsPanes)
        assertFalse(activitySceneGeometry(900.dp, 400.dp, FoldableLayoutInfo(), 1f).supportsSettingsPanes)
        assertFalse(activitySceneGeometry(1280.dp, 900.dp, FoldableLayoutInfo(), 2f).supportsSettingsPanes)
    }

    @Test
    fun bookWithRoomOnEachSideSupportsSettingsPanes() {
        assertTrue(activitySceneGeometry(1000.dp, 900.dp, book(490, 510), 1f).supportsSettingsPanes)
        assertFalse(activitySceneGeometry(800.dp, 900.dp, book(500, 520), 1f).supportsSettingsPanes)
    }

    @Test
    fun theListSideOfAnUnevenFoldFollowsTheLayoutDirection() {
        val uneven = book(330, 350)
        assertTrue(activitySceneGeometry(1000.dp, 900.dp, uneven, 1f, LayoutDirection.Ltr).supportsSettingsPanes)
        assertFalse(activitySceneGeometry(1000.dp, 900.dp, uneven, 1f, LayoutDirection.Rtl).supportsSettingsPanes)
    }

    private fun book(
        left: Int = 500,
        right: Int = 520,
    ) = FoldableLayoutInfo(
        isFoldable = true,
        hinge =
            FoldableHingeInfo(
                orientation = FoldableHingeOrientation.Vertical,
                state = FoldableHingeState.HalfOpened,
                occlusionType = FoldableOcclusionType.Full,
                bounds = FoldableHingeBounds(left.dp, 0.dp, right.dp, 900.dp, (right - left).dp, 900.dp),
                isSeparating = true,
            ),
    )
}
