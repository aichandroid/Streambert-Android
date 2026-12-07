package com.streambert.android.feature.player

import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.storage.PersistentCacheStore
import com.streambert.android.feature.player.model.ResolvedStream
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.player.model.SubtitleUrlLangExtractor
import com.streambert.android.feature.player.sniff.SniffResult
import com.streambert.android.feature.player.sniff.StreamSniffer
import com.streambert.android.feature.player.source.AnimeStreamResolver
import com.streambert.android.feature.player.source.ExternalIdResolver
import com.streambert.android.feature.player.source.HiAnimeScraper
import com.streambert.android.feature.player.source.HiAnimeStage
import com.streambert.android.feature.player.source.PlayerSourceRegistry
import com.streambert.android.feature.player.source.SourceIdType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface FailoverSourceCache {
    suspend fun get(episodeKey: String): String?
    suspend fun put(episodeKey: String, sourceId: String)
    suspend fun clear(episodeKey: String)
}

class InMemoryFailoverSourceCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) : FailoverSourceCache {
    private val mutex = Mutex()
    private val cache = LinkedHashMap<String, String>()

    override suspend fun get(episodeKey: String): String? = mutex.withLock {
        cache[episodeKey]
    }

    override suspend fun put(episodeKey: String, sourceId: String) {
        mutex.withLock {
            if (!cache.containsKey(episodeKey) && cache.size >= maxEntries) {
                val oldestKey = cache.keys.firstOrNull()
                if (oldestKey != null) cache.remove(oldestKey)
            }
            cache[episodeKey] = sourceId
        }
    }

    override suspend fun clear(episodeKey: String) {
        mutex.withLock {
            cache.remove(episodeKey)
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 200
    }
}

@Serializable
private data class FailoverCacheEntry(
    val sourceId: String,
    val ts: Long,
)

class PersistentFailoverSourceCache(
    private val persistentCacheStore: PersistentCacheStore,
    private val maxEntries: Int = InMemoryFailoverSourceCache.DEFAULT_MAX_ENTRIES,
    private val clock: () -> Long = System::currentTimeMillis,
) : FailoverSourceCache {
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private var loaded = false
    private val entries = LinkedHashMap<String, FailoverCacheEntry>()

    override suspend fun get(episodeKey: String): String? = mutex.withLock {
        ensureLoaded()
        entries[episodeKey]?.sourceId
    }

    override suspend fun put(episodeKey: String, sourceId: String) {
        mutex.withLock {
            ensureLoaded()
            if (!entries.containsKey(episodeKey) && entries.size >= maxEntries) {
                val oldestKey = entries.keys.firstOrNull()
                if (oldestKey != null) entries.remove(oldestKey)
            }
            entries[episodeKey] = FailoverCacheEntry(sourceId = sourceId, ts = clock())
            persist()
        }
    }

    override suspend fun clear(episodeKey: String) {
        mutex.withLock {
            ensureLoaded()
            if (entries.remove(episodeKey) != null) {
                persist()
            }
        }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val raw = persistentCacheStore.get(CACHE_KEY, MAX_AGE_MS) ?: return
        val decoded = runCatching {
            json.decodeFromString<Map<String, FailoverCacheEntry>>(raw)
        }.getOrNull() ?: return
        entries.clear()
        decoded.entries.take(maxEntries).forEach { (k, v) ->
            entries[k] = v
        }
    }

    private suspend fun persist() {
        runCatching {
            persistentCacheStore.put(CACHE_KEY, json.encodeToString(entries.toMap()))
        }
    }

    private companion object {
        const val CACHE_KEY = "source_failover_cache_v2"
        const val MAX_AGE_MS = 6L * 60 * 60 * 1000L
    }
}

sealed interface HybridPlaybackDecision {
    data class PlayNative(
        val sourceId: String,
        val stream: ResolvedStream,
        val embedUrl: String? = null,
        val failoverFromSourceId: String? = null,
    ) : HybridPlaybackDecision

    data class FallbackToWeb(
        val sourceId: String,
        val embedUrl: String,
        val useCleanUserAgent: Boolean,
        val reason: String? = null,
        val failoverFromSourceId: String? = null,
    ) : HybridPlaybackDecision

    data class Error(
        val sourceId: String,
        val message: String,
    ) : HybridPlaybackDecision
}

/**
 * Mengorkestrasi pemutaran Hybrid: HiAnime native scraper, sniffer embed offscreen
 * ke Media3 ExoPlayer, failover otomatis, serta fallback ke Mode WebView.
 */
class HybridPlaybackOrchestrator(
    private val animeStreamResolver: AnimeStreamResolver,
    private val externalIdResolver: ExternalIdResolver,
    private val streamSniffer: StreamSniffer,
    private val failoverCache: FailoverSourceCache,
    private val sniffTimeoutMs: Long = StreamSniffer.DEFAULT_TIMEOUT_MS,
) {

    fun buildEpisodeKey(args: PlayerLaunchArgs, dubMode: String): String {
        val normalizedDub = if (dubMode == "dub") "dub" else "sub"
        return if (args.mediaType == "movie") {
            "movie_${args.tmdbId}_$normalizedDub"
        } else {
            "tv_${args.tmdbId}_s${args.seasonNumber}e${args.episodeNumber}_$normalizedDub"
        }
    }

    suspend fun resolve(
        args: PlayerLaunchArgs,
        sourceId: String,
        dubMode: String,
        accentHex: String? = null,
        subtitleLang: String? = null,
        preferWebMode: Boolean = false,
        manualSourceSelection: Boolean = false,
        onStage: (String) -> Unit = {},
    ): HybridPlaybackDecision {
        val epKey = buildEpisodeKey(args, dubMode)

        if (sourceId == PlayerSourceRegistry.ANIME_DEFAULT_SOURCE) {
            if (!manualSourceSelection) {
                val cachedFallback = failoverCache.get(epKey)
                if (cachedFallback != null && cachedFallback != sourceId) {
                    val label = PlayerSourceRegistry.find(cachedFallback).label
                    onStage(AppLanguageHolder.strings.playerSwitchingBackup(label))
                    return resolveEmbedSource(
                        args = args,
                        sourceId = cachedFallback,
                        dubMode = dubMode,
                        accentHex = accentHex,
                        subtitleLang = subtitleLang,
                        preferWebMode = preferWebMode,
                        failoverFromSourceId = sourceId,
                        onStage = onStage,
                    )
                }
            }

            val result = animeStreamResolver.resolveStream(
                title = args.title,
                seasonNumber = args.seasonNumber,
                episodeNumber = args.episodeNumber,
                isMovie = args.mediaType == "movie",
                dubMode = dubMode,
                onStage = { stage ->
                    val label = when (stage) {
                        HiAnimeStage.SEARCH -> AppLanguageHolder.strings.playerSearchingHiAnime
                        HiAnimeStage.EPISODES -> AppLanguageHolder.strings.playerLoadingEpisodes
                        HiAnimeStage.STREAM -> AppLanguageHolder.strings.playerFetchingStream
                    }
                    onStage(label)
                },
            )

            return result.fold(
                onSuccess = { stream ->
                    failoverCache.clear(epKey)
                    val subtitles = stream.subtitles.ifEmpty {
                        stream.subtitleUrl?.takeIf { it.isNotBlank() }?.let { subUrl ->
                            listOf(
                                SubtitleTrack(
                                    url = subUrl,
                                    lang = SubtitleUrlLangExtractor.extract(subUrl),
                                    label = "Default",
                                ),
                            )
                        }.orEmpty()
                    }
                    HybridPlaybackDecision.PlayNative(
                        sourceId = sourceId,
                        stream = ResolvedStream(
                            url = stream.masterUrl,
                            headers = mapOf(
                                "Referer" to stream.referer,
                                "User-Agent" to HiAnimeScraper.USER_AGENT,
                            ),
                            subtitles = subtitles,
                            malId = stream.malId,
                            matchedTitle = stream.matchedTitle,
                            sourceId = sourceId,
                        ),
                    )
                },
                onFailure = { error ->
                    if (!manualSourceSelection) {
                        val nextSource = PlayerSourceRegistry.getNextNonAsyncSource(sourceId)
                        if (nextSource != null) {
                            failoverCache.put(epKey, nextSource)
                            val nextLabel = PlayerSourceRegistry.find(nextSource).label
                            onStage(AppLanguageHolder.strings.playerHiAnimeFallback(nextLabel))
                            return resolveEmbedSource(
                                args = args,
                                sourceId = nextSource,
                                dubMode = dubMode,
                                accentHex = accentHex,
                                subtitleLang = subtitleLang,
                                preferWebMode = preferWebMode,
                                failoverFromSourceId = sourceId,
                                onStage = onStage,
                            )
                        }
                    }
                    HybridPlaybackDecision.Error(
                        sourceId = sourceId,
                        message = error.message ?: AppLanguageHolder.strings.playerHiAnimeFailed,
                    )
                },
            )
        }

        return resolveEmbedSource(
            args = args,
            sourceId = sourceId,
            dubMode = dubMode,
            accentHex = accentHex,
            subtitleLang = subtitleLang,
            preferWebMode = preferWebMode,
            failoverFromSourceId = null,
            onStage = onStage,
        )
    }

    private suspend fun resolveEmbedSource(
        args: PlayerLaunchArgs,
        sourceId: String,
        dubMode: String,
        accentHex: String?,
        subtitleLang: String?,
        preferWebMode: Boolean,
        failoverFromSourceId: String?,
        onStage: (String) -> Unit,
    ): HybridPlaybackDecision {
        val src = PlayerSourceRegistry.find(sourceId)
        if (args.mediaType == "tv" && src.movieOnly) {
            return HybridPlaybackDecision.Error(
                sourceId = src.id,
                message = AppLanguageHolder.strings.playerMovieOnly(src.label),
            )
        }

        val animeUrl = if (args.isAnime && src.supportsAnimeRoute && args.anilistId != null) {
            PlayerSourceRegistry.buildAnimeSourceUrl(
                sourceId = src.id,
                anilistId = args.anilistId,
                episode = if (args.mediaType == "movie") 1 else args.episodeNumber,
                dubMode = dubMode,
            )
        } else {
            null
        }

        val embedUrl = animeUrl ?: run {
            val externalId = when (src.idType) {
                SourceIdType.TMDB -> args.tmdbId.toString()
                SourceIdType.IMDB -> {
                    onStage(AppLanguageHolder.strings.playerSearchingImdb)
                    externalIdResolver.resolveImdbId(args.mediaType, args.tmdbId)
                        ?: return HybridPlaybackDecision.Error(
                            sourceId = src.id,
                            message = AppLanguageHolder.strings.playerImdbMissing(src.label),
                        )
                }
                SourceIdType.KINOPOISK -> {
                    onStage(AppLanguageHolder.strings.playerSearchingKp)
                    externalIdResolver.resolveKinopoiskId(args.mediaType, args.tmdbId)
                        ?: return HybridPlaybackDecision.Error(
                            sourceId = src.id,
                            message = AppLanguageHolder.strings.playerKpMissing(src.label),
                        )
                }
            }

            PlayerSourceRegistry.buildSourceUrl(
                sourceId = src.id,
                mediaType = args.mediaType,
                externalId = externalId,
                season = args.seasonNumber,
                episode = args.episodeNumber,
                accentHex = accentHex,
                subtitleLang = subtitleLang,
            ) ?: return HybridPlaybackDecision.Error(
                sourceId = src.id,
                message = AppLanguageHolder.strings.playerEmbedBuildFailed(src.label),
            )
        }

        if (preferWebMode) {
            return HybridPlaybackDecision.FallbackToWeb(
                sourceId = src.id,
                embedUrl = embedUrl,
                useCleanUserAgent = src.cleanUserAgent,
                reason = failoverFromLabel(failoverFromSourceId, src.label),
                failoverFromSourceId = failoverFromSourceId,
            )
        }

        onStage(AppLanguageHolder.strings.playerFindingStreamFrom(src.label))
        return when (val sniffResult = streamSniffer.sniff(embedUrl, src.id, src.cleanUserAgent, sniffTimeoutMs)) {
            is SniffResult.Success -> HybridPlaybackDecision.PlayNative(
                sourceId = src.id,
                stream = sniffResult.stream,
                embedUrl = embedUrl,
                failoverFromSourceId = failoverFromSourceId,
            )
            is SniffResult.ChallengeDetected -> HybridPlaybackDecision.FallbackToWeb(
                sourceId = src.id,
                embedUrl = embedUrl,
                useCleanUserAgent = src.cleanUserAgent,
                reason = sniffResult.reason,
                failoverFromSourceId = failoverFromSourceId,
            )
            is SniffResult.Timeout -> HybridPlaybackDecision.FallbackToWeb(
                sourceId = src.id,
                embedUrl = embedUrl,
                useCleanUserAgent = src.cleanUserAgent,
                reason = AppLanguageHolder.strings.playerSniffTimeoutFallback(sniffTimeoutMs / 1000),
                failoverFromSourceId = failoverFromSourceId,
            )
            is SniffResult.Failed -> HybridPlaybackDecision.FallbackToWeb(
                sourceId = src.id,
                embedUrl = embedUrl,
                useCleanUserAgent = src.cleanUserAgent,
                reason = sniffResult.reason,
                failoverFromSourceId = failoverFromSourceId,
            )
        }
    }

    private fun failoverFromLabel(fromId: String?, toLabel: String): String? {
        return fromId?.let {
            AppLanguageHolder.strings.playerSourceFallback(PlayerSourceRegistry.find(it).label, toLabel)
        }
    }
}
