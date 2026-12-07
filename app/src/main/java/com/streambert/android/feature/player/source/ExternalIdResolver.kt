package com.streambert.android.feature.player.source

import com.streambert.android.core.network.TmdbApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface ExternalIdResolver {
    suspend fun resolveImdbId(mediaType: String, tmdbId: Int): String?
    suspend fun resolveKinopoiskId(mediaType: String, tmdbId: Int): String?
}

@Serializable
private data class WikidataBindingValue(
    val value: String? = null,
)

@Serializable
private data class WikidataBinding(
    val kp: WikidataBindingValue? = null,
)

@Serializable
private data class WikidataResults(
    val bindings: List<WikidataBinding> = emptyList(),
)

@Serializable
private data class WikidataResponse(
    val results: WikidataResults? = null,
)

class DefaultExternalIdResolver(
    private val tmdbApi: TmdbApi,
    private val okHttpClient: OkHttpClient,
    private val wikidataUrl: String = DEFAULT_WIKIDATA_SPARQL,
) : ExternalIdResolver {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val imdbCache = ConcurrentHashMap<String, String>()
    private val imdbMutex = Mutex()
    private val imdbInflight = mutableMapOf<String, CompletableDeferred<String?>>()

    private val kpCache = ConcurrentHashMap<String, String>()
    private val kpMutex = Mutex()
    private val kpInflight = mutableMapOf<String, CompletableDeferred<String?>>()

    override suspend fun resolveImdbId(mediaType: String, tmdbId: Int): String? {
        val kind = if (mediaType == "tv") "tv" else "movie"
        val key = "$kind:$tmdbId"
        imdbCache[key]?.let { return it }

        return deduped(imdbMutex, imdbInflight, key) {
            val imdb = runCatching { tmdbApi.getExternalIds(kind, tmdbId).imdbId }
                .getOrNull()
                ?.takeIf { IMDB_REGEX.matches(it) }
            if (imdb != null) imdbCache[key] = imdb
            imdb
        }
    }

    override suspend fun resolveKinopoiskId(mediaType: String, tmdbId: Int): String? {
        if (tmdbId <= 0) return null
        val kind = if (mediaType == "tv") "tv" else "movie"
        val key = "$kind:$tmdbId"
        kpCache[key]?.let { return it }

        return deduped(kpMutex, kpInflight, key) {
            val tmdbProp = if (kind == "movie") "P4947" else "P4983"
            var kp = queryWikidataKinopoisk(tmdbProp, tmdbId.toString())
            if (kp == null) {
                val imdb = resolveImdbId(kind, tmdbId)
                if (imdb != null) {
                    kp = queryWikidataKinopoisk("P345", imdb)
                }
            }
            if (kp != null) kpCache[key] = kp
            kp
        }
    }

    private suspend fun deduped(
        mutex: Mutex,
        inflight: MutableMap<String, CompletableDeferred<String?>>,
        key: String,
        loader: suspend () -> String?,
    ): String? = coroutineScope {
        val existing: CompletableDeferred<String?>?
        val created: CompletableDeferred<String?>?
        mutex.withLock {
            val active = inflight[key]
            if (active != null) {
                existing = active
                created = null
            } else {
                existing = null
                created = CompletableDeferred<String?>().also { inflight[key] = it }
            }
        }
        if (existing != null) return@coroutineScope existing.await()

        val deferred = created!!
        try {
            val value = loader()
            deferred.complete(value)
            value
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            mutex.withLock {
                if (inflight[key] === deferred) inflight.remove(key)
            }
        }
    }

    private suspend fun queryWikidataKinopoisk(prop: String, value: String): String? {
        val sparql = """SELECT ?kp WHERE { ?item wdt:$prop "$value" . ?item wdt:P2603 ?kp . } LIMIT 1"""
        val url = wikidataUrl.toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("format", "json")
            ?.addQueryParameter("query", sparql)
            ?.build()
            ?: return null

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/sparql-results+json, application/json")
            .header("User-Agent", "Streambert-Android/0.1")
            .build()

        return runCatching {
            val body = executeCall(request)
            val kp = json.decodeFromString<WikidataResponse>(body)
                .results?.bindings?.firstOrNull()?.kp?.value
            kp?.takeIf { DIGITS_REGEX.matches(it) }
        }.getOrNull()
    }

    private suspend fun executeCall(request: Request): String =
        suspendCancellableCoroutine { cont ->
            val call = okHttpClient.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        if (!cont.isActive) return
                        if (!res.isSuccessful) {
                            cont.resumeWithException(IOException("Wikidata HTTP ${res.code}"))
                            return
                        }
                        val text = try {
                            res.body?.string().orEmpty()
                        } catch (e: IOException) {
                            cont.resumeWithException(e)
                            return
                        }
                        cont.resume(text)
                    }
                }
            })
        }

    companion object {
        const val DEFAULT_WIKIDATA_SPARQL = "https://query.wikidata.org/sparql"
        private val IMDB_REGEX = Regex("^tt\\d+$")
        private val DIGITS_REGEX = Regex("^\\d+$")
    }
}
