package app.logdate.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.client.repository.search.SearchContentType
import app.logdate.client.repository.search.SearchResult
import app.logdate.client.ui.navigation.SearchRoute
import app.logdate.feature.core.settings.navigation.PersonDetailRoute
import app.logdate.feature.events.navigation.EventDetailRoute
import app.logdate.feature.journals.navigation.JournalDetailsRoute
import app.logdate.feature.journals.navigation.NoteDetailRoute
import app.logdate.feature.library.navigation.MediaDetailRoute
import app.logdate.feature.postcards.navigation.PostcardViewerRoute
import app.logdate.feature.rewind.navigation.RewindDetailRoute
import app.logdate.feature.search.ui.SearchScreen
import app.logdate.feature.timeline.ui.details.PlaceLocationMap
import app.logdate.ui.navigation.taggedEntry
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Dispatches a search-result tap to the most specific entry-detail route available, falling back
 * to the containing day for content types without their own detail screen.
 */
internal fun searchResultRoute(result: SearchResult): NavKey =
    when (result.contentType) {
        SearchContentType.JOURNAL -> JournalDetailsRoute(result.uid)

        SearchContentType.PERSON -> PersonDetailRoute(result.uid)

        SearchContentType.TEXT_NOTE -> NoteDetailRoute(result.uid)

        SearchContentType.POSTCARD -> PostcardViewerRoute(result.uid)

        SearchContentType.REWIND -> RewindDetailRoute(result.uid)

        SearchContentType.MEDIA_CAPTION -> MediaDetailRoute(result.uid)

        SearchContentType.TRANSCRIPTION,
        SearchContentType.AMBIENT_SOUND,
        SearchContentType.STICKER,
        SearchContentType.PLACE,
        -> searchResultDayRoute(result)
    }

/**
 * Resolves a search result's containing day route, threading the entry's UUID so the timeline
 * panel can scroll to the matching entry when that hook lands. Used both as the fallback in
 * [searchResultRoute] and by the long-press "Open day view" action.
 */
internal fun searchResultDayRoute(result: SearchResult): TimelineDetailRoute {
    val date =
        result.created
            .toLocalDateTime(TimeZone.currentSystemDefault())
            .date
    return TimelineDetailRoute(date.toString(), entryId = result.uid.toString())
}

internal fun EntryProviderScope<NavKey>.searchEntry(
    backStack: MutableList<NavKey>,
    onShareSearchResult: ((SearchResult) -> Unit)?,
    adaptiveSearchEnabled: Boolean,
    peopleEnabled: Boolean,
    placesEnabled: Boolean?,
) {
    taggedEntry<SearchRoute> { route ->
        SearchScreen(
            onGoBack = { backStack.goBack() },
            onResultClick = { result -> backStack.add(searchResultRoute(result)) },
            onResultOpenDay = { result -> backStack.add(searchResultDayRoute(result)) },
            onShareResult = onShareSearchResult,
            initialQuery = route.query,
            initialTypeFtsValues = route.typeFtsValues,
            initialDateRangeName = route.dateRangeName,
            adaptive = adaptiveSearchEnabled,
            showPeople = peopleEnabled,
            placeMap = {
                name,
                latitude,
                longitude,
                modifier,
                ->
                PlaceLocationMap(name, latitude, longitude, modifier)
            },
            dayPreview = { date, highlight ->
                TimelineDetailEntry(
                    date = date,
                    scrollToEntryId = highlight?.uid?.toString(),
                    onClose = {},
                    onOpenLocations = placesLocationAction(placesEnabled, backStack, date),
                    onOpenEvent = { backStack.add(EventDetailRoute(it)) },
                    onOpenNote = { backStack.add(NoteDetailRoute(it)) },
                )
            },
        )
    }
}
