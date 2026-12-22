@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.journals.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.feature.journals.ui.detail.JournalDetailScreen
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.RouteContent
import app.logdate.ui.navigation.RouteLoad
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

@Serializable
data class JournalDetailsRoute(
    val journalId: String,
    val mergedSourceTitle: String? = null,
) : NavKey {
    constructor(journalId: Uuid) : this(journalId.toString())
}

/** Registers the journal detail entry. */
fun EntryProviderScope<NavKey>.journalDetailsEntry(
    onBack: () -> Unit,
    onJournalDeleted: () -> Unit,
    onOpenNote: (noteId: Uuid, journalId: Uuid) -> Unit,
    onOpenEditor: (Uuid) -> Unit = {},
    onOpenContentPicker: (Uuid) -> Unit = {},
    onOpenSettings: (Uuid) -> Unit = {},
    onShareJournal: (Uuid) -> Unit = {},
    onMergeJournal: (Uuid) -> Unit = {},
    onPrintBook: ((Uuid) -> Unit)? = null,
    onJournalRedirected: (sourceId: Uuid, destinationId: Uuid) -> Unit = { _, _ -> },
) {
    taggedEntry<JournalDetailsRoute>(metadata = { route ->
        ActivityPresentation.Detail("journals", childContext = "journal:${route.journalId}").asMetadata()
    }) { route ->
        val requestedId = Uuid.parse(route.journalId)
        var attempt by remember { mutableIntStateOf(0) }
        val destination = rememberJournalRouteLoad(requestedId, attempt)
        val redirectTarget = (destination as? RouteLoad.Ready)?.value?.takeIf { it != requestedId }
        LaunchedEffect(redirectTarget) {
            redirectTarget?.let { onJournalRedirected(requestedId, it) }
        }
        // A redirect replaces this route; until it does, keep the loading state rather than the old journal.
        val load = if (redirectTarget != null) RouteLoad.Loading else destination
        Box(Modifier.fillMaxSize().openedPageBounds(TransitionKeys.journalContainerTransition(requestedId))) {
            RouteContent(
                load = load,
                route = "JournalDetails",
                onBack = onBack,
                onRetry = { attempt++ },
            ) { journalId ->
                JournalDetailScreen(
                    journalId = journalId,
                    mergedSourceTitle = route.mergedSourceTitle,
                    onNavigateToMerge = onMergeJournal,
                    onPrintBook = onPrintBook,
                    onGoBack = onBack,
                    onJournalDeleted = onJournalDeleted,
                    onNavigateToNoteDetail = { onOpenNote(it, journalId) },
                    onOpenEditor = onOpenEditor,
                    onOpenContentPicker = onOpenContentPicker,
                    onNavigateToSettings = onOpenSettings,
                    onNavigateToShare = onShareJournal,
                )
            }
        }
    }
}

/** Where a journal route leads once merges are resolved. */
internal sealed interface JournalRouteDestination {
    /** The journal to show, which differs from the requested one when it was merged away. */
    data class Found(
        val journalId: Uuid,
    ) : JournalRouteDestination

    /** The journal was merged into one that has not downloaded yet. */
    data object AwaitingDestination : JournalRouteDestination

    /** No journal has the requested id: it was deleted, or never existed on this device. */
    data object Missing : JournalRouteDestination

    /** Resolving the journal failed. */
    data object Failed : JournalRouteDestination
}

private fun JournalRouteDestination.toRouteLoad(): RouteLoad<Uuid> =
    when (this) {
        is JournalRouteDestination.Found -> RouteLoad.Ready(journalId)
        JournalRouteDestination.AwaitingDestination -> RouteLoad.Loading
        JournalRouteDestination.Missing -> RouteLoad.NotFound
        JournalRouteDestination.Failed -> RouteLoad.Failed
    }

internal fun JournalRepository.observeJournalRouteDestination(requestedId: Uuid): Flow<JournalRouteDestination> =
    allJournalsObserved
        .map { journals ->
            val resolved = resolveJournalId(requestedId)
            val present = journals.any { it.id == resolved }
            // A merge redirect is followed once its destination has downloaded; until then the route keeps
            // loading, and times out into a retry.
            when {
                present -> JournalRouteDestination.Found(resolved)
                resolved == requestedId -> JournalRouteDestination.Missing
                else -> JournalRouteDestination.AwaitingDestination
            }
        }.distinctUntilChanged()

fun MutableList<NavKey>.redirectJournalDetail(
    sourceId: Uuid,
    destinationId: Uuid,
) {
    val sourceIndex = indexOfLast { it is JournalDetailsRoute && it.journalId == sourceId.toString() }
    if (sourceIndex >= 0) this[sourceIndex] = JournalDetailsRoute(destinationId)
}

/**
 * Whether a journal route can open: the journal to show, still loading, missing or failed. Every
 * journal route opens through this, so a link to a deleted or unknown journal shows a not-found
 * state instead of crashing the screen that reads it.
 *
 * Once a journal has opened, its own screen handles the journal being deleted (it navigates away),
 * so a later Missing doesn't replace that screen.
 */
@Composable
internal fun rememberJournalRouteLoad(
    requestedId: Uuid,
    attempt: Int,
): RouteLoad<Uuid> {
    val journalRepository: JournalRepository = koinInject()
    val load by produceState<RouteLoad<Uuid>>(RouteLoad.Loading, requestedId, journalRepository, attempt) {
        value = RouteLoad.Loading
        var opened = false
        journalRepository
            .observeJournalRouteDestination(requestedId)
            .catch { error ->
                Napier.e(error) { "Couldn't resolve journal $requestedId" }
                emit(JournalRouteDestination.Failed)
            }.collect { destination ->
                if (destination is JournalRouteDestination.Found) opened = true
                if (!(opened && destination == JournalRouteDestination.Missing)) value = destination.toRouteLoad()
            }
    }
    return load
}

/**
 * Shows a journal route's [content] for the journal it names, following a merge to the journal
 * that replaced it, or the shared loading, not-found and retry states.
 */
@Composable
internal fun JournalRouteContent(
    requestedId: Uuid,
    route: String,
    onBack: () -> Unit,
    content: @Composable (journalId: Uuid) -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    RouteContent(
        load = rememberJournalRouteLoad(requestedId, attempt),
        route = route,
        onBack = onBack,
        onRetry = { attempt++ },
        content = content,
    )
}
