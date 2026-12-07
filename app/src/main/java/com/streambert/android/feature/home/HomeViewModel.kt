package com.streambert.android.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.network.AgeRatingCatalog
import com.streambert.android.core.network.AgeRatingProvider
import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.network.TmdbAuthException
import com.streambert.android.core.network.TmdbMediaItem
import com.streambert.android.core.network.TmdbMissingTokenException
import com.streambert.android.core.network.TmdbUnreachableException
import com.streambert.android.core.storage.HomeRowIds
import com.streambert.android.core.storage.InMemoryWatchDataStore
import com.streambert.android.core.storage.UserPreferencesStore
import com.streambert.android.core.storage.WatchDataStore
import com.streambert.android.core.storage.WatchHistoryItem
import com.streambert.android.core.storage.WatchKeyBuilder
import com.streambert.android.core.storage.WatchProgressItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val hero: TmdbMediaItem? = null,
    val continueWatching: List<WatchProgressItem> = emptyList(),
    val recommendedForYou: List<TmdbMediaItem> = emptyList(),
    val trendingMovies: List<TmdbMediaItem> = emptyList(),
    val trendingTv: List<TmdbMediaItem> = emptyList(),
    val topRated: List<TmdbMediaItem> = emptyList(),
    val homeRowOrder: List<String> = HomeRowIds.DEFAULT_ORDER,
    val homeRowVisible: Map<String, Boolean> = HomeRowIds.DEFAULT_VISIBLE,
    val errorMessage: String? = null,
    val isOffline: Boolean = false,
    val isAuthError: Boolean = false,
    val isMissingToken: Boolean = false,
)

class HomeViewModel(
    private val tmdbApi: TmdbApi,
    private val watchDataStore: WatchDataStore = InMemoryWatchDataStore(),
    private val ageRatingProvider: AgeRatingProvider? = null,
    private val preferencesStore: UserPreferencesStore? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var latestHistory: List<WatchHistoryItem> = emptyList()
    private var latestAgeLimit: Int? = null
    private var latestRatingCountry: String = "US"
    private var recommendationJob: Job? = null

    init {
        viewModelScope.launch {
            watchDataStore.observeContinueWatching(15).collect { items ->
                _uiState.update { it.copy(continueWatching = items) }
            }
        }

        viewModelScope.launch {
            watchDataStore.observeHistory(50).collect { history ->
                latestHistory = history
                refreshRecommendations()
            }
        }

        preferencesStore?.let { prefs ->
            viewModelScope.launch {
                prefs.playbackSettings.collect { settings ->
                    val ratingChanged = latestAgeLimit != settings.ageLimit ||
                        latestRatingCountry != settings.ratingCountry
                    latestAgeLimit = settings.ageLimit
                    latestRatingCountry = settings.ratingCountry
                    _uiState.update {
                        it.copy(
                            homeRowOrder = settings.homeRowOrder,
                            homeRowVisible = settings.homeRowVisible,
                        )
                    }
                    if (ratingChanged && latestHistory.isNotEmpty()) {
                        refreshRecommendations()
                    }
                }
            }
        }

        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    isOffline = false,
                    isAuthError = false,
                    isMissingToken = false,
                )
            }
            try {
                val (movies, tv, topMovies, topTv) = coroutineScope {
                    val m = async { tmdbApi.getTrendingMovies() }
                    val t = async { tmdbApi.getTrendingTv() }
                    val tm = async { tmdbApi.getTopRatedMovies() }
                    val tt = async { tmdbApi.getTopRatedTv() }
                    Quadruple(m.await(), t.await(), tm.await(), tt.await())
                }

                val mergedTopRated = interleave(
                    topMovies.take(8),
                    topTv.take(8),
                )

                _uiState.update { cur ->
                    cur.copy(
                        isLoading = false,
                        hero = movies.firstOrNull() ?: tv.firstOrNull(),
                        trendingMovies = movies.take(15),
                        trendingTv = tv.take(15),
                        topRated = mergedTopRated,
                        errorMessage = null,
                        isOffline = false,
                        isAuthError = false,
                        isMissingToken = false,
                    )
                }
                refreshRecommendations()
            } catch (_: TmdbMissingTokenException) {
                _uiState.update { cur ->
                    cur.copy(
                        isLoading = false,
                        isMissingToken = true,
                        errorMessage = AppLanguageHolder.strings.homeErrMissingToken,
                    )
                }
            } catch (_: TmdbAuthException) {
                _uiState.update { cur ->
                    cur.copy(
                        isLoading = false,
                        isAuthError = true,
                        errorMessage = AppLanguageHolder.strings.homeErrAuth,
                    )
                }
            } catch (_: TmdbUnreachableException) {
                _uiState.update { cur ->
                    cur.copy(
                        isLoading = false,
                        isOffline = true,
                        errorMessage = AppLanguageHolder.strings.homeErrUnreachable,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { cur ->
                    cur.copy(
                        isLoading = false,
                        errorMessage = e.message ?: AppLanguageHolder.strings.homeErrFallback,
                    )
                }
            }
        }
    }

    private fun refreshRecommendations() {
        val cutoff = clock() - THIRTY_DAYS_MS
        val seeds = latestHistory
            .filter { it.updatedAt >= cutoff }
            .take(5)
        if (seeds.isEmpty()) {
            _uiState.update { it.copy(recommendedForYou = emptyList()) }
            return
        }

        val watchedKeys = latestHistory.map { it.itemKey }.toSet()
        val ageLimit = latestAgeLimit
        val ratingCountry = latestRatingCountry

        recommendationJob?.cancel()
        recommendationJob = viewModelScope.launch {
            val rawRecs = coroutineScope {
                seeds.map { seed ->
                    async {
                        runCatching {
                            tmdbApi.getRecommendations(seed.mediaType, seed.tmdbId)
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }

            val merged = rawRecs
                .flatten()
                .distinctBy { WatchKeyBuilder.mediaKey(it.resolvedMediaType, it.id) }
                .filterNot { WatchKeyBuilder.mediaKey(it.resolvedMediaType, it.id) in watchedKeys }
                .take(20)

            val filtered = if (ageLimit != null && ageRatingProvider != null) {
                coroutineScope {
                    merged.map { item ->
                        async {
                            val rating = runCatching {
                                ageRatingProvider.getRating(item.resolvedMediaType, item.id, ratingCountry)
                            }.getOrNull()
                            if (AgeRatingCatalog.isAgeRestricted(rating?.minAge, ageLimit)) null else item
                        }
                    }.awaitAll().filterNotNull()
                }
            } else {
                merged
            }

            _uiState.update { it.copy(recommendedForYou = filtered.take(15)) }
        }
    }

    private fun interleave(
        first: List<TmdbMediaItem>,
        second: List<TmdbMediaItem>,
    ): List<TmdbMediaItem> {
        val out = ArrayList<TmdbMediaItem>(first.size + second.size)
        val maxSize = maxOf(first.size, second.size)
        for (i in 0 until maxSize) {
            if (i < first.size) out.add(first[i])
            if (i < second.size) out.add(second[i])
        }
        return out
    }

    private data class Quadruple<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
    )

    private companion object {
        const val THIRTY_DAYS_MS = 30L * 24 * 60 * 60 * 1000L
    }
}
