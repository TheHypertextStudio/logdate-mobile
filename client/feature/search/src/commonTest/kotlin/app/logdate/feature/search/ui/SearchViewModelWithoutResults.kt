package app.logdate.feature.search.ui

import androidx.lifecycle.SavedStateHandle
import app.logdate.client.domain.search.ObserveRecentSearchesUseCase
import app.logdate.client.domain.search.ObserveSearchFacetsUseCase
import app.logdate.client.domain.search.UniversalSearchUseCase
import app.logdate.client.repository.search.RecentSearchesRepository
import app.logdate.client.repository.search.SearchFacetLabels
import app.logdate.client.repository.search.SearchFacets
import app.logdate.client.repository.search.SearchRepository
import app.logdate.client.repository.search.SearchResult
import app.logdate.client.repository.search.SearchResultDetail
import app.logdate.client.repository.search.SearchResultDetailsRepository
import app.logdate.client.repository.search.SearchResultKey
import app.logdate.client.repository.search.SearchScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.uuid.Uuid

/** A real view model over an empty journal, so a test sees which words were searched and nothing else. */
internal fun searchViewModelWithoutResults(
    saved: SavedStateHandle = SavedStateHandle(),
    recentSearches: List<String> = emptyList(),
): SearchViewModel {
    val repository = EmptyRepository()
    return SearchViewModel(
        universalSearchUseCase = UniversalSearchUseCase(repository),
        observeRecentSearchesUseCase = ObserveRecentSearchesUseCase(FixedRecents(recentSearches)),
        searchResultDetailsRepository = NoDetails(),
        observeSearchFacetsUseCase = ObserveSearchFacetsUseCase(repository),
        savedStateHandle = saved,
    )
}

private class NoDetails : SearchResultDetailsRepository {
    override suspend fun describe(results: List<SearchResult>): Map<SearchResultKey, SearchResultDetail> = emptyMap()

    override suspend fun labelFacets(
        personIds: Collection<Uuid>,
        placeIds: Collection<Uuid>,
    ): SearchFacetLabels = SearchFacetLabels.Empty
}

private class EmptyRepository : SearchRepository {
    override fun search(query: String): Flow<List<SearchResult>> = flowOf(emptyList())

    override fun searchWithLimit(
        query: String,
        limit: Int,
    ): Flow<List<SearchResult>> = search(query)

    override fun searchWithSnippets(query: String): Flow<List<SearchResult>> = search(query)

    override fun searchRanked(
        query: String,
        limit: Int,
    ): Flow<List<SearchResult>> = search(query)

    override fun searchScoped(
        query: String,
        scope: SearchScope,
        limit: Int,
    ): Flow<List<SearchResult>> = search(query)

    override fun observeFacets(
        query: String,
        scope: SearchScope,
    ): Flow<SearchFacets> = flowOf(SearchFacets.Empty)

    override fun searchInJournal(
        query: String,
        journalId: Uuid,
        limit: Int,
    ): Flow<List<SearchResult>> = search(query)
}

private class FixedRecents(
    private val queries: List<String>,
) : RecentSearchesRepository {
    override fun observeRecentSearches(): Flow<List<String>> = flowOf(queries)

    override suspend fun addRecentSearch(query: String) = Unit

    override suspend fun removeRecentSearch(query: String) = Unit

    override suspend fun clearRecentSearches() = Unit
}
