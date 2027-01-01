@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation.scenes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import app.logdate.feature.core.settings.navigation.SettingsActivityCategories
import app.logdate.ui.common.LocalSettingsPaneContext
import app.logdate.ui.common.SettingsPaneContext
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.foldable.rememberWindowOrigin
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing

/**
 * The Settings list beside a Settings page, or alone when the window cannot hold both.
 *
 * The list is the Settings overview attached to the entries as [SettingsActivityCategories], with
 * the open category selected. While only the Settings root is on top and the window holds two
 * panes, the page beside the list is the person's first category, opened through
 * [openFirstCategory] once.
 *
 * @param detail the open Settings page, or null while only the Settings root is on top
 * @param selectedSection the id of the open category, or null while only the Settings root is on top
 * @param openFirstCategory opens the given category's page beside the list
 */
class SettingsActivityScene<T : NavKey>(
    override val key: Any,
    override val previousEntries: List<NavEntry<T>>,
    override val entries: List<NavEntry<T>>,
    private val detail: NavEntry<T>?,
    private val selectedSection: String?,
    private val categories: SettingsActivityCategories,
    private val supportsDualPane: Boolean,
    private val foldableSplitLayout: FoldableSplitLayout,
    private val isCategoryRoot: Boolean = false,
    private val openFirstCategory: (NavKey) -> Unit = {},
) : Scene<T> {
    override val content: @Composable () -> Unit = {
        val firstCategory = categories.firstCategory()
        val page: (@Composable () -> Unit)? = detail?.let { entry -> @Composable { entry.Content() } }
        SettingsActivityLayout(
            supportsDualPane = supportsDualPane,
            foldableSplitLayout = foldableSplitLayout,
            categories = { categories.content(selectedSection) },
            detail = page,
            isDetailCategoryRoot = isCategoryRoot,
            onTwoPanes = {
                if (detail == null && firstCategory != null) openFirstCategory(firstCategory)
            },
        )
    }
}

/**
 * Whether the Settings list and a page fit side by side in a window of [width] by [height], using
 * the same minimums as [SettingsActivityLayout]: 280dp for the list, 360dp for the page and 480dp
 * of height, each multiplied by the font scale, plus the 16dp gutters around each pane. A vertical
 * hinge must leave room on each side; a horizontal hinge never holds two panes.
 *
 * @param originX the window position of the container's left edge, which the hinge is measured from
 */
fun settingsPanesFit(
    width: Dp,
    height: Dp,
    fontScale: Float,
    split: FoldableSplitLayout,
    direction: LayoutDirection,
    originX: Dp = 0.dp,
): Boolean {
    val scale = fontScale.coerceAtLeast(1f)
    val minimumCategories = 280.dp * scale
    val minimumDetail = 360.dp * scale
    if (height < 480.dp * scale) return false
    return when (split) {
        is FoldableSplitLayout.Vertical -> {
            val widths = verticalPaneWidths(split, originX, width)
            val categoriesOnLeft = direction == LayoutDirection.Ltr
            val categoryWidth = if (categoriesOnLeft) widths.left else widths.right
            val detailWidth = if (categoriesOnLeft) widths.right else widths.left
            categoryWidth >= minimumCategories + Spacing.lg * 2 && detailWidth >= minimumDetail + Spacing.lg * 2
        }

        is FoldableSplitLayout.Horizontal -> {
            false
        }

        FoldableSplitLayout.None -> {
            width >= minimumCategories + minimumDetail + Spacing.lg * 3
        }
    }
}

private class VerticalPaneWidths(
    val left: Dp,
    val hingeEnd: Dp,
    val right: Dp,
)

private fun verticalPaneWidths(
    split: FoldableSplitLayout.Vertical,
    originX: Dp,
    width: Dp,
): VerticalPaneWidths {
    val left = (split.hingeBounds.left - originX).coerceIn(0.dp, width)
    val hingeEnd = (split.hingeBounds.right - originX).coerceIn(0.dp, width)
    return VerticalPaneWidths(left, hingeEnd, width - hingeEnd)
}

/**
 * Places the Settings list and a page. When the two fit they sit side by side, the list at the
 * start; otherwise the page fills the available side of the window, or the list does while there is
 * no page. A vertical hinge keeps each pane on its own side, and a horizontal hinge uses the larger
 * half.
 *
 * @param detail the open page, or null while only the list is open; the second pane stays empty
 *   until a page opens
 * @param onTwoPanes called once each time two panes are laid out
 */
@Composable
internal fun SettingsActivityLayout(
    supportsDualPane: Boolean,
    foldableSplitLayout: FoldableSplitLayout,
    categories: @Composable () -> Unit,
    detail: (@Composable () -> Unit)?,
    isDetailCategoryRoot: Boolean = false,
    onTwoPanes: () -> Unit = {},
) {
    val single: @Composable () -> Unit = detail ?: categories
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val minimumCategories = 280.dp * fontScale
    val (origin, originModifier) = rememberWindowOrigin()
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize().then(originModifier), contentAlignment = AbsoluteAlignment.TopLeft) {
        val containerWidth = maxWidth
        val fits =
            supportsDualPane &&
                settingsPanesFit(maxWidth, maxHeight, fontScale, foldableSplitLayout, direction, origin.x)
        @StaticBranch(StaticBranchReason.LayoutStructure)
        when (val split = foldableSplitLayout) {
            is FoldableSplitLayout.Vertical -> {
                val widths = verticalPaneWidths(split, origin.x, maxWidth)
                val leftWidth = widths.left
                val hingeEnd = widths.hingeEnd
                val rightWidth = widths.right
                val categoriesOnLeft = direction == LayoutDirection.Ltr
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (fits) {
                    LaunchedEffect(Unit) { onTwoPanes() }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(Modifier.fillMaxSize().testTag("settings_activity_two_pane")) {
                            Surface(Modifier.width(leftWidth).fillMaxHeight().padding(Spacing.lg)) {
                                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                    @StaticBranch(StaticBranchReason.LayoutStructure)
                                    if (categoriesOnLeft) categories() else DetailPane(detail, isDetailCategoryRoot)
                                }
                            }
                            Spacer(Modifier.width(hingeEnd - leftWidth))
                            Surface(Modifier.width(rightWidth).fillMaxHeight().padding(Spacing.lg)) {
                                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                    @StaticBranch(StaticBranchReason.LayoutStructure)
                                    if (categoriesOnLeft) DetailPane(detail, isDetailCategoryRoot) else categories()
                                }
                            }
                        }
                    }
                } else {
                    val useLeft = leftWidth >= rightWidth
                    Box(
                        Modifier
                            .absoluteOffset(x = if (useLeft) 0.dp else hingeEnd)
                            .width(if (useLeft) leftWidth else rightWidth)
                            .fillMaxHeight(),
                    ) { single() }
                }
            }

            is FoldableSplitLayout.Horizontal -> {
                val topHeight = (split.hingeBounds.top - origin.y).coerceIn(0.dp, maxHeight)
                val hingeEnd = (split.hingeBounds.bottom - origin.y).coerceIn(0.dp, maxHeight)
                val bottomHeight = maxHeight - hingeEnd
                val useTop = topHeight >= bottomHeight
                Box(
                    Modifier
                        .absoluteOffset(y = if (useTop) 0.dp else hingeEnd)
                        .height(if (useTop) topHeight else bottomHeight)
                        .width(maxWidth),
                ) { single() }
            }

            FoldableSplitLayout.None -> {
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (fits) {
                    LaunchedEffect(Unit) { onTwoPanes() }
                    Row(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(Spacing.lg)
                                .testTag("settings_activity_two_pane"),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                    ) {
                        Surface(
                            Modifier.width((containerWidth * 0.28f).coerceIn(minimumCategories, 360.dp * fontScale)).fillMaxHeight(),
                            shape = MaterialTheme.shapes.extraLarge,
                        ) { categories() }
                        Surface(Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.extraLarge) {
                            DetailPane(detail, isDetailCategoryRoot)
                        }
                    }
                } else {
                    single()
                }
            }
        }
    }
}

@Composable
private fun DetailPane(
    detail: (@Composable () -> Unit)?,
    isCategoryRoot: Boolean,
) {
    Presence(value = detail) { shown ->
        CompositionLocalProvider(
            LocalSettingsPaneContext provides SettingsPaneContext(isDualPane = true, isCategoryRoot = isCategoryRoot),
        ) {
            shown()
        }
    }
}
