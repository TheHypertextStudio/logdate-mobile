package app.logdate.ui.navigation

import androidx.navigation3.runtime.NavEntry

sealed interface ActivityPresentation {
    data object Replacement : ActivityPresentation

    data object Home : ActivityPresentation

    data class Collection(
        val context: String,
    ) : ActivityPresentation

    /**
     * One item, shown beside the collection or detail below it when that has the same context.
     *
     * @property fillsScreen on its own page it draws to every edge of the screen and keeps clear of
     *   the system bars itself, instead of sitting in a framed panel.
     */
    data class Detail(
        val context: String,
        val childContext: String? = null,
        val fillsScreen: Boolean = false,
    ) : ActivityPresentation

    data object SettingsRoot : ActivityPresentation

    data class SettingsDetail(
        val section: String,
    ) : ActivityPresentation
}

fun ActivityPresentation.asMetadata(): Map<String, Any> = mapOf("logdate.activityPresentation" to this)

fun NavEntry<*>.activityPresentation(): ActivityPresentation =
    metadata["logdate.activityPresentation"] as? ActivityPresentation ?: ActivityPresentation.Replacement
