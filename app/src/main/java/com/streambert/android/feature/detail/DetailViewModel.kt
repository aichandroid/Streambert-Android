package com.streambert.android.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.streambert.android.core.network.AgeRatingCatalog
import com.streambert.android.core.network.AgeRatingProvider
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.network.AniListApi
import com.streambert.android.core.network.AniListMedia
import com.streambert.android.core.network.AniListSeasonEntry
import com.streambert.android.core.network.OkHttpAniListClient
import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.network.TmdbCollectionDetail
import com.streambert.android.core.network.TmdbCreditsResponse
import com.streambert.android.core.network.TmdbEpisodeGroupResponse
import com.streambert.android.core.network.TmdbMovieDetail
import com.streambert.android.core.network.TmdbSeasonDetail
import com.streambert.android.core.network.TmdbSeasonSummary
import com.streambert.android.core.network.TmdbTvDetail
import com.streambert.android.core.network.buildAnilistSeasons
import com.streambert.android.core.network.isAnimeContent
import com.streambert.android.core.storage.InMemorySavedItemsStore
import com.streambert.android.core.storage.InMemoryWatchDataStore
import com.streambert.android.core.storage.PersistentCacheStore
import com.streambert.android.core.storage.SavedItem
import com.streambert.android.core.storage.SavedItemsStore
import com.streambert.android.core.storage.UserPreferencesStore
import com.streambert.android.core.storage.WatchDataStore
import com.streambert.android.core.storage.WatchKeyBuilder
import com.streambert.android.core.storage.WatchProgressItem
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class DetailUiState(
    val isLoading: Boolean = true,
    val mediaType: String = "movie",
    val tmdbId: Int = 0,
    val movieDetail: TmdbMovieDetail? = null,
    val tvDetail: TmdbTvDetail? = null,
    val isAnime: Boolean = false,
    val anilistData: AniListMedia? = null,
    val anilistSeasons: List<AniListSeasonEntry> = emptyList(),
    val seasons: List<TmdbSeasonSummary> = emptyList(),
    val selectedSeasonNumber: Int = 1,
    val selectedSeasonDetail: TmdbSeasonDetail? = null,
    val isLoadingSeason: Boolean = false,
    val episodeGroupMap: Map<String, MappedEpisode> = emptyMap(),
    val collection: TmdbCollectionDetail? = null,
    val credits: TmdbCreditsResponse = TmdbCreditsResponse(),
    val trailerKey: String? = null,
    val progressByKey: Map<String, WatchProgressItem> = emptyMap(),
    val watchedKeys: Set<String> = emptySet(),
    val isSaved: Boolean = false,
    val ageCertification: String? = null,
    val isAgeRestricted: Boolean = false,
    val errorMessage: String? = null,
)

class DetailViewModel(
    private val mediaType: String,
    private val tmdbId: Int,
    private val tmdbApi: TmdbApi,
    private val aniListApi: AniListApi,
    private val cacheStore: PersistentCacheStore,
    private val watchDataStore: WatchDataStore = InMemoryWatchDataStore(),
    private val savedItemsStore: SavedItemsStore = InMemorySavedItemsStore(),
    private val ageRatingProvider: AgeRatingProvider? = null,
    private val preferencesStore: UserPreferencesStore? = null,
) : ViewModel() {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val mediaKey = WatchKeyBuilder.mediaKey(mediaType, tmdbId)

    private val _uiState = MutableStateFlow(
        DetailUiState(mediaType = mediaType, tmdbId = tmdbId),
    )
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    private val seasonCache = mutableMapOf<Int, TmdbSeasonDetail>()

    init {
        viewModelScope.launch {
            watchDataStore.observeProgressForMedia(mediaType, tmdbId).collect { list ->
                _uiState.update { it.copy(progressByKey = list.associateBy { p -> p.progressKey }) }
            }
        }
        viewModelScope.launch {
            watchDataStore.observeWatchedForMedia(mediaType, tmdbId).collect { watched ->
                _uiState.update { it.copy(watchedKeys = watched) }
            }
        }
        viewModelScope.launch {
            savedItemsStore.observeKeys().collect { keys ->
                _uiState.update { it.copy(isSaved = mediaKey in keys) }
            }
        }
        loadDetail()
    }

    fun refresh() {
        loadDetail()
    }

    fun toggleBookmark() {
        val cur = _uiState.value
        val movie = cur.movieDetail
        val tv = cur.tvDetail
        val title = movie?.displayTitle ?: tv?.displayTitle ?: return
        val item = SavedItem(
            itemKey = mediaKey,
            mediaType = mediaType,
            tmdbId = tmdbId,
            title = title,
            posterPath = movie?.posterPath ?: tv?.posterPath,
            backdropPath = movie?.backdropPath ?: tv?.backdropPath,
            releaseYear = movie?.releaseYear ?: tv?.releaseYear,
            voteAverage = movie?.voteAverage ?: tv?.voteAverage ?: 0.0,
            isAnime = cur.isAnime,
        )
        viewModelScope.launch {
            savedItemsStore.toggle(item)
        }
    }

    private fun loadDetail() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                if (mediaType == "tv") {
                    loadTv()
                } else {
                    loadMovie()
                }
                loadAgeRating()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: AppLanguageHolder.strings.detailLoadFailed,
                    )
                }
            }
        }
    }

    private suspend fun loadAgeRating() {
        val provider = ageRatingProvider ?: return
        val settings = runCatching { preferencesStore?.playbackSettings?.first() }.getOrNull()
        val country = settings?.ratingCountry ?: "US"
        val limit = settings?.ageLimit
        val rating = runCatching { provider.getRating(mediaType, tmdbId, country) }.getOrNull() ?: return
        _uiState.update {
            it.copy(
                ageCertification = rating.certification,
                isAgeRestricted = AgeRatingCatalog.isAgeRestricted(rating.minAge, limit),
            )
        }
    }

    private suspend fun loadMovie() = coroutineScope {
        val detailDeferred = async { tmdbApi.getMovieDetail(tmdbId) }
        val creditsDeferred = async { runCatching { tmdbApi.getCredits("movie", tmdbId) }.getOrNull() }
        val videosDeferred = async { runCatching { tmdbApi.getVideos("movie", tmdbId) }.getOrDefault(emptyList()) }

        val detail = detailDeferred.await()
        val credits = creditsDeferred.await() ?: TmdbCreditsResponse()
        val videos = videosDeferred.await()

        val trailer = videos.firstOrNull { it.type == "Trailer" && it.site == "YouTube" }
            ?: videos.firstOrNull { it.site == "YouTube" }

        val collectionDeferred = detail.belongsToCollection?.id?.let { colId ->
            async {
                runCatching { tmdbApi.getCollection(colId) }.getOrNull()?.let { col ->
                    val sorted = col.parts
                        .map { it.copy(mediaType = "movie") }
                        .sortedBy { it.releaseDate.orEmpty() }
                    if (sorted.size > 1) col.copy(parts = sorted) else null
                }
            }
        }

        val anime = isAnimeContent(
            genreIds = detail.genres.map { it.id },
            originalLanguage = detail.originalLanguage,
            originCountry = detail.originCountry,
            productionCountries = detail.productionCountries.map { it.iso },
        )
        val anilistDeferred = if (anime) {
            async { aniListApi.fetchAnime(detail.displayTitle, tmdbId = tmdbId) }
        } else {
            null
        }

        val collection = collectionDeferred?.await()
        val anilist = anilistDeferred?.await()

        _uiState.update {
            it.copy(
                isLoading = false,
                mediaType = "movie",
                tmdbId = tmdbId,
                movieDetail = detail,
                isAnime = anime,
                anilistData = anilist,
                collection = collection,
                credits = credits,
                trailerKey = trailer?.key?.takeIf(String::isNotBlank),
            )
        }
    }

    private suspend fun loadTv() = coroutineScope {
        val detailDeferred = async { tmdbApi.getTvDetail(tmdbId) }
        val creditsDeferred = async { runCatching { tmdbApi.getCredits("tv", tmdbId) }.getOrNull() }
        val videosDeferred = async { runCatching { tmdbApi.getVideos("tv", tmdbId) }.getOrDefault(emptyList()) }

        val detail = detailDeferred.await()
        val credits = creditsDeferred.await() ?: TmdbCreditsResponse()
        val videos = videosDeferred.await()

        val trailer = videos.firstOrNull { it.type == "Trailer" && it.site == "YouTube" }
            ?: videos.firstOrNull { it.site == "YouTube" }

        val validSeasons = detail.seasons.filter { it.seasonNumber >= 0 }
        val initialSeasonNum = validSeasons.firstOrNull { it.seasonNumber > 0 }?.seasonNumber
            ?: validSeasons.firstOrNull()?.seasonNumber
            ?: 1

        val seasonDeferred = async {
            runCatching { tmdbApi.getTvSeason(tmdbId, initialSeasonNum) }.getOrNull()
        }

        val groupId = EPISODE_GROUP_IDS[tmdbId]
        val groupMapDeferred = groupId?.let { gid ->
            async { loadEpisodeGroupMap(gid) }
        }

        val anime = isAnimeContent(
            genreIds = detail.genres.map { it.id },
            originalLanguage = detail.originalLanguage,
            originCountry = detail.originCountry,
            productionCountries = detail.productionCountries.map { it.iso },
        )
        val anilistDeferred = if (anime) {
            async { aniListApi.fetchAnime(detail.displayTitle, tmdbId = tmdbId) }
        } else {
            null
        }

        val initialSeason = seasonDeferred.await()
        if (initialSeason != null) {
            seasonCache[initialSeasonNum] = initialSeason
        }
        val groupMap = groupMapDeferred?.await() ?: emptyMap()
        val anilist = anilistDeferred?.await()

        _uiState.update {
            it.copy(
                isLoading = false,
                mediaType = "tv",
                tmdbId = tmdbId,
                tvDetail = detail,
                isAnime = anime,
                anilistData = anilist,
                anilistSeasons = buildAnilistSeasons(anilist),
                seasons = validSeasons,
                selectedSeasonNumber = initialSeasonNum,
                selectedSeasonDetail = initialSeason,
                episodeGroupMap = groupMap,
                credits = credits,
                trailerKey = trailer?.key?.takeIf(String::isNotBlank),
            )
        }
    }

    private suspend fun loadEpisodeGroupMap(groupId: String): Map<String, MappedEpisode> {
        val cacheKey = "eg_$groupId"
        val cached = cacheStore.get(cacheKey, OkHttpAniListClient.SEVEN_DAYS_MS)
        if (cached != null) {
            val decoded = runCatching { json.decodeFromString<TmdbEpisodeGroupResponse>(cached) }.getOrNull()
            if (decoded != null) return buildEpisodeGroupMap(decoded)
        }
        val fetched = runCatching { tmdbApi.getEpisodeGroup(groupId) }.getOrNull() ?: return emptyMap()
        runCatching { cacheStore.put(cacheKey, json.encodeToString(fetched)) }
        return buildEpisodeGroupMap(fetched)
    }

    fun selectSeason(seasonNumber: Int) {
        if (seasonNumber == _uiState.value.selectedSeasonNumber && _uiState.value.selectedSeasonDetail != null) {
            return
        }
        val cached = seasonCache[seasonNumber]
        if (cached != null) {
            _uiState.update {
                it.copy(
                    selectedSeasonNumber = seasonNumber,
                    selectedSeasonDetail = cached,
                    isLoadingSeason = false,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(selectedSeasonNumber = seasonNumber, isLoadingSeason = true)
            }
            val loaded = runCatching { tmdbApi.getTvSeason(tmdbId, seasonNumber) }.getOrNull()
            if (loaded != null) {
                seasonCache[seasonNumber] = loaded
            }
            _uiState.update {
                it.copy(
                    selectedSeasonDetail = loaded,
                    isLoadingSeason = false,
                )
            }
        }
    }

    fun resolveMappedEpisode(season: Int, episode: Int): MappedEpisode {
        return applyEpisodeMapping(season, episode, _uiState.value.episodeGroupMap)
    }
}
