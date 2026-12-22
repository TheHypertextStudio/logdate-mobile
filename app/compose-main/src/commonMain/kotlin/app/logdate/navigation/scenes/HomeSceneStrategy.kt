package app.logdate.navigation.scenes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import app.logdate.feature.core.main.LocalHomeDetail
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.activityPresentation

/** The [ActivityPresentation.Detail.context] of what opens beside one of Home's own lists: the Library's. */
private const val HOME_DETAIL_CONTEXT = "library"

/**
 * Draws Home, with an item opened from it beside its list when the window has room.
 *
 * Home keeps its navigation, and only the item comes and goes: Home alone and Home with an item are
 * the same scene, so nothing around them moves. Without room, the item gets a page of its own.
 */
class HomeSceneStrategy<T : NavKey>(
    private val supportsDetail: () -> Boolean,
) : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val top = entries.lastOrNull() ?: return null
        if (top.activityPresentation() == ActivityPresentation.Home) return HomeScene(top, null, entries.dropLast(1))
        val presentation = top.activityPresentation() as? ActivityPresentation.Detail ?: return null
        val home = entries.getOrNull(entries.lastIndex - 1) ?: return null
        val opensBesideHome =
            presentation.context == HOME_DETAIL_CONTEXT && home.activityPresentation() == ActivityPresentation.Home
        return if (opensBesideHome && supportsDetail()) HomeScene(home, top, entries.dropLast(1)) else null
    }
}

/** Home, and the item open beside its list. */
class HomeScene<T : NavKey>(
    private val home: NavEntry<T>,
    val detail: NavEntry<T>?,
    override val previousEntries: List<NavEntry<T>>,
) : Scene<T> {
    override val key: Any = home.contentKey
    override val entries: List<NavEntry<T>> = listOfNotNull(home, detail)
    override val metadata: Map<String, Any> = home.metadata
    override val content: @Composable () -> Unit = {
        val open: (@Composable () -> Unit)? = detail?.let { entry -> { entry.Content() } }
        CompositionLocalProvider(LocalHomeDetail provides open) { home.Content() }
    }
}
