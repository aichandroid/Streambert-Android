package com.streambert.android.core.network

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TmdbMissingTokenException : Exception("TMDB API token is missing")
class TmdbAuthException(val statusCode: Int) : Exception("TMDB authentication failed ($statusCode)")
class TmdbUnreachableException(cause: Throwable) : Exception("TMDB unreachable", cause)
class TmdbHttpException(val statusCode: Int) : Exception("TMDB HTTP $statusCode")

interface TmdbApi {
    suspend fun getTrendingMovies(): List<TmdbMediaItem>
    suspend fun getTrendingTv(): List<TmdbMediaItem>
    suspend fun getTopRatedMovies(): List<TmdbMediaItem>
    suspend fun getTopRatedTv(): List<TmdbMediaItem>
    suspend fun searchMulti(query: String): List<TmdbMediaItem>
    suspend fun getMovieDetail(id: Int): TmdbMovieDetail
    suspend fun getTvDetail(id: Int): TmdbTvDetail
    suspend fun getTvSeason(tvId: Int, seasonNumber: Int): TmdbSeasonDetail
    suspend fun getCollection(collectionId: Int): TmdbCollectionDetail
    suspend fun getCredits(mediaType: String, id: Int): TmdbCreditsResponse
    suspend fun getVideos(mediaType: String, id: Int): List<TmdbVideo>
    suspend fun getEpisodeGroup(groupId: String): TmdbEpisodeGroupResponse
    suspend fun getExternalIds(mediaType: String, id: Int): TmdbExternalIdsResponse
    suspend fun getMovieReleaseDates(id: Int): TmdbMovieReleaseDatesResponse = TmdbMovieReleaseDatesResponse()
    suspend fun getTvContentRatings(id: Int): TmdbTvContentRatingsResponse = TmdbTvContentRatingsResponse()
    suspend fun getRecommendations(mediaType: String, id: Int): List<TmdbMediaItem> = emptyList()
    fun clearCache()
}

class OkHttpTmdbClient(
    private val client: OkHttpClient,
    private val tokenProvider: suspend () -> String?,
    private val languageProvider: suspend () -> String,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val clock: () -> Long = System::currentTimeMillis,
    maxInflight: Int = MAX_INFLIGHT,
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
) : TmdbApi {

    private data class CacheEntry(
        val body: String,
        val expiresAt: Long,
    )

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val semaphore = Semaphore(maxInflight)
    private val cache = ConcurrentHashMap<String, CacheEntry>()

    override suspend fun getTrendingMovies(): List<TmdbMediaItem> {
        val page: TmdbPageResponse<TmdbMediaItem> = fetchJson("/trending/movie/week")
        return page.results.map { it.copy(mediaType = "movie") }
    }

    override suspend fun getTrendingTv(): List<TmdbMediaItem> {
        val page: TmdbPageResponse<TmdbMediaItem> = fetchJson("/trending/tv/week")
        return page.results.map { it.copy(mediaType = "tv") }
    }

    override suspend fun getTopRatedMovies(): List<TmdbMediaItem> {
        val page: TmdbPageResponse<TmdbMediaItem> = fetchJson("/movie/top_rated?page=1")
        return page.results.map { it.copy(mediaType = "movie") }
    }

    override suspend fun getTopRatedTv(): List<TmdbMediaItem> {
        val page: TmdbPageResponse<TmdbMediaItem> = fetchJson("/tv/top_rated?page=1")
        return page.results.map { it.copy(mediaType = "tv") }
    }

    override suspend fun searchMulti(query: String): List<TmdbMediaItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        val page: TmdbPageResponse<TmdbMediaItem> = fetchJson("/search/multi?query=$encoded&page=1")
        return page.results
    }

    override suspend fun getMovieDetail(id: Int): TmdbMovieDetail =
        fetchJson("/movie/$id")

    override suspend fun getTvDetail(id: Int): TmdbTvDetail =
        fetchJson("/tv/$id")

    override suspend fun getTvSeason(tvId: Int, seasonNumber: Int): TmdbSeasonDetail =
        fetchJson("/tv/$tvId/season/$seasonNumber")

    override suspend fun getCollection(collectionId: Int): TmdbCollectionDetail =
        fetchJson("/collection/$collectionId")

    override suspend fun getCredits(mediaType: String, id: Int): TmdbCreditsResponse {
        val path = if (mediaType == "tv") {
            "/tv/$id/aggregate_credits"
        } else {
            "/movie/$id/credits"
        }
        return fetchJson(path)
    }

    override suspend fun getVideos(mediaType: String, id: Int): List<TmdbVideo> {
        val kind = if (mediaType == "tv") "tv" else "movie"
        val res: TmdbVideosResponse = fetchJson("/$kind/$id/videos")
        return res.results
    }

    override suspend fun getEpisodeGroup(groupId: String): TmdbEpisodeGroupResponse =
        fetchJson("/tv/episode_group/$groupId")

    override suspend fun getExternalIds(mediaType: String, id: Int): TmdbExternalIdsResponse {
        val kind = if (mediaType == "tv") "tv" else "movie"
        return fetchJson("/$kind/$id/external_ids")
    }

    override suspend fun getMovieReleaseDates(id: Int): TmdbMovieReleaseDatesResponse =
        fetchJson("/movie/$id/release_dates")

    override suspend fun getTvContentRatings(id: Int): TmdbTvContentRatingsResponse =
        fetchJson("/tv/$id/content_ratings")

    override suspend fun getRecommendations(mediaType: String, id: Int): List<TmdbMediaItem> {
        val kind = if (mediaType == "tv") "tv" else "movie"
        val page: TmdbPageResponse<TmdbMediaItem> = fetchJson("/$kind/$id/recommendations?page=1")
        return page.results.map { it.copy(mediaType = kind) }
    }

    override fun clearCache() {
        cache.clear()
    }

    private suspend inline fun <reified T> fetchJson(path: String): T {
        val raw = fetchRaw(path)
        return json.decodeFromString<T>(raw)
    }

    private suspend fun fetchRaw(path: String): String {
        val token = tokenProvider()?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw TmdbMissingTokenException()
        val language = languageProvider().ifBlank { "en-US" }
        val sep = if ('?' in path) "&" else "?"
        val localizedPath = "$path${sep}language=$language"
        val cacheKey = "$token|$localizedPath"

        val now = clock()
        val cached = cache[cacheKey]
        if (cached != null && now < cached.expiresAt) {
            return cached.body
        }

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$localizedPath")
            .get()
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()

        // Tahan permit hanya selama HTTP request + baca body; lepas sebelum parsing JSON.
        val responseBody = semaphore.withPermit {
            executeCancellable(request)
        }

        val writeTime = clock()
        cache[cacheKey] = CacheEntry(
            body = responseBody,
            expiresAt = writeTime + cacheTtlMs,
        )
        if (cache.size > MAX_CACHE_ENTRIES) {
            cache.entries.removeIf { it.value.expiresAt <= writeTime }
        }
        return responseBody
    }

    private suspend fun executeCancellable(request: Request): String =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(TmdbUnreachableException(e))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        if (!cont.isActive) return
                        when {
                            res.code == 401 || res.code == 403 -> {
                                cont.resumeWithException(TmdbAuthException(res.code))
                            }
                            !res.isSuccessful -> {
                                cont.resumeWithException(TmdbHttpException(res.code))
                            }
                            else -> {
                                val text = try {
                                    res.body?.string() ?: "{}"
                                } catch (e: IOException) {
                                    cont.resumeWithException(TmdbUnreachableException(e))
                                    return
                                }
                                cont.resume(text)
                            }
                        }
                    }
                }
            })
        }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.themoviedb.org/3"
        const val MAX_INFLIGHT = 4
        const val DEFAULT_CACHE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_CACHE_ENTRIES = 80
    }
}
