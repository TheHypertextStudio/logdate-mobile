package app.logdate.feature.events.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.events.ui.EventDetailScreen
import app.logdate.ui.navigation.taggedEntry
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class EventDetailRoute(
    val eventId: String,
) : NavKey {
    constructor(eventId: Uuid) : this(eventId.toString())
}

/** Pushes the event detail viewer for the given event id. */
fun NavBackStack<NavKey>.navigateToEventDetail(eventId: Uuid) {
    add(EventDetailRoute(eventId))
}

/**
 * Registers the event detail entry.
 *
 * @param gated wraps the viewer so the caller decides whether it is shown; it receives the viewer as
 *   its content and shows it as is by default.
 */
fun EntryProviderScope<NavKey>.eventDetailEntry(
    onGoBack: () -> Unit,
    gated: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() },
) {
    taggedEntry<EventDetailRoute> { route ->
        gated {
            EventDetailScreen(
                eventId = Uuid.parse(route.eventId),
                onGoBack = onGoBack,
            )
        }
    }
}
