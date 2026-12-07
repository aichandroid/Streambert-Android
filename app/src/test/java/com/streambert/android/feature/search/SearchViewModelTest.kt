package com.streambert.android.feature.search

import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.network.TmdbCollectionDetail
import com.streambert.android.core.network.TmdbCreditsResponse
import com.streambert.android.core.network.TmdbEpisodeGroupResponse
import com.streambert.android.core.network.TmdbMediaItem
import com.streambert.android.core.network.TmdbMovieDetail
import com.streambert.android.core.network.TmdbSeasonDetail
import com.streambert.android.core.network.TmdbTvDetail
import com.streambert.android.core.network.TmdbVideo
import com.streambert.android.core.storage.SearchHistoryItem
import com.streambert.android.core.storage.SearchHistoryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = object : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(testDispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    private class FakeSearchTmdbApi(
        private val resultsProvider: (String) -> List<TmdbMediaItem> = { emptyList() },
    ) : TmdbApi {
        val searchQueries = mutableListOf<String>()

        override suspend fun searchMulti(query: String): List<TmdbMediaItem> {
            searchQueries += query
            return resultsProvider(query)
        }

        override suspend fun getTrendingMovies() = emptyList<TmdbMediaItem>()
        override suspend fun getTrendingTv() = emptyList<TmdbMediaItem>()
        override suspend fun getTopRatedMovies() = emptyList<TmdbMediaItem>()
        override suspend fun getTopRatedTv() = emptyList<TmdbMediaItem>()
        override suspend fun getMovieDetail(id: Int) = error("unused")
        override suspend fun getTvDetail(id: Int) = error("unused")
        override suspend fun getTvSeason(tvId: Int, seasonNumber: Int): TmdbSeasonDetail = error("unused")
        override suspend fun getCollection(collectionId: Int): TmdbCollectionDetail = error("unused")
        override suspend fun getCredits(mediaType: String, id: Int): TmdbCreditsResponse = error("unused")
        override suspend fun getVideos(mediaType: String, id: Int) = emptyList<TmdbVideo>()
        override suspend fun getEpisodeGroup(groupId: String): TmdbEpisodeGroupResponse = error("unused")
        override suspend fun getExternalIds(mediaType: String, id: Int) = error("unused")
        override fun clearCache() {}
    }

    private class FakeSearchHistoryStore : SearchHistoryStore {
        private val flow = MutableStateFlow<List<SearchHistoryItem>>(emptyList())
        private var seq = 1L

        override fun observeRecent(limit: Int): Flow<List<SearchHistoryItem>> =
            flow.map { it.take(limit) }

        override suspend fun saveQuery(rawQuery: String) {
            val trimmed = rawQuery.trim()
            if (trimmed.isEmpty()) return
            val norm = trimmed.lowercase()
            val updated = listOf(SearchHistoryItem(norm, trimmed, seq++)) +
                flow.value.filterNot { it.normalizedQuery == norm }
            flow.value = updated.take(12)
        }

        override suspend fun removeQuery(normalizedQuery: String) {
            flow.value = flow.value.filterNot { it.normalizedQuery == normalizedQuery }
        }

        override suspend fun clearAll() {
            flow.value = emptyList()
        }
    }

    @Test
    fun rapidTypingDebounces380MsAndTriggersSingleApiCall() = runTest(testDispatcher) {
        val api = FakeSearchTmdbApi {
            listOf(TmdbMediaItem(id = 1, title = "Inception", mediaType = "movie"))
        }
        val vm = SearchViewModel(api, FakeSearchHistoryStore())
        advanceTimeBy(100)

        vm.onQueryChanged("inc")
        advanceTimeBy(200)
        vm.onQueryChanged("incep")
        advanceTimeBy(200)
        assertEquals(0, api.searchQueries.size)

        advanceTimeBy(200)
        advanceUntilIdle()

        assertEquals(listOf("incep"), api.searchQueries)
        assertEquals(1, vm.uiState.value.results.size)
        assertEquals("Inception", vm.uiState.value.results[0].displayTitle)
    }

    @Test
    fun filtersOutPersonResultsAndCapsTo12Items() = runTest(testDispatcher) {
        val mixed = listOf(
            TmdbMediaItem(id = 100, name = "Christopher Nolan", mediaType = "person"),
        ) + (1..15).map { idx ->
            TmdbMediaItem(id = idx, title = "Movie $idx", mediaType = "movie")
        }
        val api = FakeSearchTmdbApi { mixed }
        val vm = SearchViewModel(api, FakeSearchHistoryStore())

        vm.onQueryChanged("nolan")
        advanceTimeBy(400)
        advanceUntilIdle()

        assertEquals(12, vm.uiState.value.results.size)
        assertTrue(vm.uiState.value.results.none { it.mediaType == "person" })
    }

    @Test
    fun savesRemovesAndClearsSearchHistory() = runTest(testDispatcher) {
        val history = FakeSearchHistoryStore()
        val vm = SearchViewModel(FakeSearchTmdbApi(), history)

        vm.onQueryChanged("Frieren")
        vm.onSubmitSearch()
        advanceUntilIdle()

        vm.onQueryChanged("Dune")
        vm.onSelectResult()
        advanceUntilIdle()

        assertEquals(listOf("Dune", "Frieren"), vm.uiState.value.history.map { it.query })

        vm.onRemoveHistory("frieren")
        advanceUntilIdle()
        assertEquals(listOf("Dune"), vm.uiState.value.history.map { it.query })

        vm.onClearHistory()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.history.isEmpty())
    }
}
