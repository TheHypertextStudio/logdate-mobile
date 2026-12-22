package app.logdate.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.SceneStrategy
import app.logdate.navigation.scenes.HomeSceneStrategy
import app.logdate.navigation.scenes.RelatedContentSceneStrategy
import app.logdate.navigation.scenes.SettingsActivitySceneStrategy
import app.logdate.navigation.scenes.settingsPanesFit
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.foldable.calculateFoldableSplitLayout
import app.logdate.ui.foldable.rememberFoldableLayoutInfo

@Composable
internal fun rememberRelatedContentSceneStrategy(): SceneStrategy<NavKey> {
    val geometry = rememberActivitySceneGeometry()
    return remember(geometry) {
        RelatedContentSceneStrategy(
            supportsDualPane = { geometry.supportsRelatedPanes },
        )
    }
}

@Composable
internal fun rememberHomeSceneStrategy(supportsDetail: Boolean): SceneStrategy<NavKey> =
    remember(supportsDetail) { HomeSceneStrategy(supportsDetail = { supportsDetail }) }

/** Whether the window holds one of Home's lists beside an item opened from it. */
@Composable
internal fun rememberHomeDetailFits(): Boolean = rememberActivitySceneGeometry().supportsHomeDetail

@Composable
internal fun rememberSettingsActivitySceneStrategy(openFirstCategory: (NavKey) -> Unit): SceneStrategy<NavKey> {
    val geometry = rememberActivitySceneGeometry()
    val latestOpenFirstCategory by rememberUpdatedState(openFirstCategory)
    return remember(geometry) {
        SettingsActivitySceneStrategy(
            supportsDualPane = { geometry.supportsSettingsPanes },
            foldableSplitLayout = { geometry.split },
            openFirstCategory = { latestOpenFirstCategory(it) },
        )
    }
}

/**
 * Whether the window holds the Settings list beside a Settings page, as the Settings scene decides
 * it.
 */
@Composable
internal fun rememberSettingsPanesFit(): Boolean = rememberActivitySceneGeometry().supportsSettingsPanes

internal data class ActivitySceneGeometry(
    val supportsRelatedPanes: Boolean,
    val split: FoldableSplitLayout,
    val supportsSettingsPanes: Boolean = false,
    val supportsHomeDetail: Boolean = false,
)

@Composable
private fun rememberActivitySceneGeometry(): ActivitySceneGeometry {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val foldable = rememberFoldableLayoutInfo()
    val direction = LocalLayoutDirection.current
    return with(density) {
        val width = size.width.toDp()
        val height = size.height.toDp()
        activitySceneGeometry(width, height, foldable, fontScale, direction)
    }
}

internal fun activitySceneGeometry(
    width: Dp,
    height: Dp,
    foldable: FoldableLayoutInfo,
    fontScale: Float,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
): ActivitySceneGeometry {
    val scale = fontScale.coerceAtLeast(1f)
    val split = calculateFoldableSplitLayout(width, height, foldable, minPaneWidth = 0.dp, minPaneHeight = 0.dp)
    val supports =
        height >= 480.dp * scale &&
            when (split) {
                is FoldableSplitLayout.Vertical -> split.leftPane.width + split.rightPane.width >= 848.dp * scale
                is FoldableSplitLayout.Horizontal -> false
                FoldableSplitLayout.None -> foldable.hinge?.isSeparating != true && width >= 848.dp * scale
            }
    return ActivitySceneGeometry(
        supports,
        split,
        settingsPanesFit(width, height, fontScale, split, layoutDirection),
        homeDetailFits(width, height, foldable, scale),
    )
}

/**
 * Whether Home's navigation, a list and an open item fit in a window of [width] by [height].
 *
 * Half folded, the list and the item each need one half, beside the rail or between the bars.
 */
private fun homeDetailFits(
    width: Dp,
    height: Dp,
    foldable: FoldableLayoutInfo,
    scale: Float,
): Boolean {
    val hinge = foldable.hinge?.takeIf { it.isSeparating }
    return when (hinge?.orientation) {
        FoldableHingeOrientation.Vertical -> {
            minOf(hinge.bounds.left, width - hinge.bounds.right) >= 408.dp * scale && height >= 480.dp * scale
        }

        FoldableHingeOrientation.Horizontal -> {
            minOf(hinge.bounds.top, height - hinge.bounds.bottom) >= 320.dp * scale && width >= 480.dp * scale
        }

        else -> {
            width >= 800.dp * scale && height >= 480.dp * scale
        }
    }
}
