package app.logdate.navigation.scenes

import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import app.logdate.feature.core.settings.navigation.SETTINGS_CATEGORIES_METADATA_KEY
import app.logdate.feature.core.settings.navigation.SETTINGS_CATEGORY_ROOT_METADATA_KEY
import app.logdate.feature.core.settings.navigation.SettingsActivityCategories
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.activityPresentation

/**
 * Composes the Settings list with the Settings page open beside it.
 *
 * A scene is built when a Settings page is on top, and when only the Settings root is on top and
 * the window holds two panes or folds, so the list stays to one side of the hinge. In two panes the scene's previous entries skip the root beneath the
 * page, because the list is already visible: Back from a category leaves Settings. With one pane,
 * Back from a category returns to the list.
 *
 * @param supportsDualPane whether the window holds the list and a page side by side
 * @param openFirstCategory opens the first category beside the list when Settings opens on the root
 *   with room for two panes
 */
class SettingsActivitySceneStrategy<T : NavKey>(
    private val supportsDualPane: () -> Boolean,
    private val foldableSplitLayout: () -> FoldableSplitLayout = { FoldableSplitLayout.None },
    private val openFirstCategory: (NavKey) -> Unit = {},
) : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val top = entries.lastOrNull() ?: return null
        val categories = top.metadata[SETTINGS_CATEGORIES_METADATA_KEY] as? SettingsActivityCategories ?: return null
        val twoPanes = supportsDualPane()
        val activityEntries =
            entries.takeLastWhile {
                it.activityPresentation() is ActivityPresentation.SettingsDetail ||
                    it.activityPresentation() == ActivityPresentation.SettingsRoot
            }
        val root = activityEntries.lastOrNull { it.activityPresentation() == ActivityPresentation.SettingsRoot }
        return when (val presentation = top.activityPresentation()) {
            is ActivityPresentation.SettingsDetail -> {
                val below = entries.dropLast(1)
                val belowIsRoot = below.lastOrNull()?.activityPresentation() == ActivityPresentation.SettingsRoot
                val isCategoryRoot = top.metadata[SETTINGS_CATEGORY_ROOT_METADATA_KEY] as? Boolean ?: false
                SettingsActivityScene(
                    key = sceneKey(twoPanes, root, top),
                    previousEntries = if (twoPanes && belowIsRoot) below.dropLast(1) else below,
                    // Only the page is drawn: the list comes from the page's categories metadata, never
                    // from the root entry. Claiming the root here let a leftover two-pane scene keep
                    // it after the window shrank, so Back to the list showed an empty screen.
                    entries = listOf(top),
                    detail = top,
                    selectedSection = presentation.section,
                    categories = categories,
                    supportsDualPane = twoPanes,
                    foldableSplitLayout = foldableSplitLayout(),
                    isCategoryRoot = isCategoryRoot,
                    openFirstCategory = openFirstCategory,
                )
            }

            ActivityPresentation.SettingsRoot -> {
                val split = foldableSplitLayout()
                // One pane on a flat window needs no scene. On a fold the scene still keeps the list
                // to one side of the hinge.
                if (!twoPanes && split == FoldableSplitLayout.None) return null
                SettingsActivityScene(
                    key = sceneKey(twoPanes, root, top),
                    previousEntries = entries.dropLast(1),
                    entries = listOf(top),
                    detail = null,
                    selectedSection = null,
                    categories = categories,
                    supportsDualPane = twoPanes,
                    foldableSplitLayout = split,
                    openFirstCategory = openFirstCategory,
                )
            }

            else -> {
                null
            }
        }
    }

    private fun sceneKey(
        twoPanes: Boolean,
        root: NavEntry<T>?,
        top: NavEntry<T>,
    ): Any = if (twoPanes) Pair("SettingsActivityTwoPanes", root?.contentKey) else Pair("SettingsActivityScene", top.contentKey)
}
