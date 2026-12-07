package com.streambert.android.feature.player.source

import com.streambert.android.core.network.AniListApi
import com.streambert.android.core.network.SsrfGuard
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.player.model.SubtitleUrlLangExtractor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

enum class HiAnimeStage {
    SEARCH,
    EPISODES,
    STREAM,
}

data class HiAnimeSearchHit(
    val id: String,
    val title: String,
    val jname: String? = null,
)

data class HiAnimeEpisode(
    val epId: String,
    val number: String,
)

data class ParsedEmbedConfig(
    val masterUrl: String,
    val subtitleUrl: String? = null,
    val subtitles: List<SubtitleTrack> = emptyList(),
)

data class HiAnimeStreamResult(
    val masterUrl: String,
    val referer: String,
    val subtitleUrl: String? = null,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val malId: Int? = null,
    val matchedTitle: String,
    val sourceName: String = HiAnimeScraper.SERVER_NAME,
)

class CloudflareBlockedException : Exception("Blocked by Cloudflare (HiAnime)")

interface AnimeStreamResolver {
    suspend fun resolveStream(
        title: String,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        isMovie: Boolean = false,
        dubMode: String = "sub",
        onStage: (HiAnimeStage) -> Unit = {},
    ): Result<HiAnimeStreamResult>
}

class HiAnimeScraper(
    client: OkHttpClient,
    private val aniListApi: AniListApi,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val dnsResolver: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val fallbackBaseUrls: List<String> = if (baseUrl == DEFAULT_BASE_URL) FALLBACK_BASE_URLS else emptyList(),
) : AnimeStreamResolver {
    private val noRedirectClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private data class FoundShow(val hit: HiAnimeSearchHit, val rootUrl: String)
    private data class CachedEpisodes(val ts: Long, val episodes: List<HiAnimeEpisode>)
    private data class CachedShow(val ts: Long, val found: FoundShow)

    private val episodeCache = ConcurrentHashMap<String, CachedEpisodes>()
    private val showCache = ConcurrentHashMap<String, CachedShow>()

    override suspend fun resolveStream(
        title: String,
        seasonNumber: Int,
        episodeNumber: Int,
        isMovie: Boolean,
        dubMode: String,
        onStage: (HiAnimeStage) -> Unit,
    ): Result<HiAnimeStreamResult> = withContext(ioDispatcher) {
        runCatching {
            val cleanInput = title.trim()
            require(cleanInput.isNotEmpty()) { "Missing title" }

            val season = seasonNumber.coerceAtLeast(1)
            val epNum = episodeNumber.coerceAtLeast(1)
            val mode = if (dubMode == "dub") "dub" else "sub"

            onStage(HiAnimeStage.SEARCH)

            val anilistInfo = if (isMovie) {
                SeasonTitleInfo(title = cleanInput)
            } else {
                resolveSeasonTitle(cleanInput, season)
            }

            var searchTitle = anilistInfo.title
            var adjustedEp = epNum
            if (!isMovie && anilistInfo.episodes != null && epNum > anilistInfo.episodes && anilistInfo.nextTitle != null) {
                adjustedEp = epNum - anilistInfo.episodes
                searchTitle = anilistInfo.nextTitle
            }

            val candidates = linkedSetOf<String>().apply {
                add(searchTitle)
                add(sanitizeTitle(searchTitle))
                if (anilistInfo.romaji != null && searchTitle == anilistInfo.title) {
                    add(anilistInfo.romaji)
                }
                if (anilistInfo.nextRomaji != null && searchTitle == anilistInfo.nextTitle) {
                    add(anilistInfo.nextRomaji)
                }
                add(cleanInput)
                add(sanitizeTitle(cleanInput))
            }.filter { it.isNotBlank() }

            val found = findShow(candidates)
                ?: throw IllegalStateException("No results for: $searchTitle")
            val show = found.hit
            val activeRoot = found.rootUrl

            onStage(HiAnimeStage.EPISODES)
            val episodes = fetchEpisodesCached(show.id, activeRoot)
            if (episodes.isEmpty()) {
                throw IllegalStateException("No episodes found for: ${show.title}")
            }

            val wantedNumber = if (isMovie) "1" else adjustedEp.toString()
            val episode = episodes.firstOrNull { it.number == wantedNumber }
                ?: episodes.firstOrNull { it.number.toDoubleOrNull() == wantedNumber.toDoubleOrNull() }
                ?: (if (isMovie) episodes.firstOrNull() else null)
                ?: throw IllegalStateException("Episode $wantedNumber not found")

            onStage(HiAnimeStage.STREAM)
            fetchEpisodeStream(episode.epId, mode, show.title, activeRoot)
        }
    }

    private data class SeasonTitleInfo(
        val title: String,
        val romaji: String? = null,
        val episodes: Int? = null,
        val nextTitle: String? = null,
        val nextRomaji: String? = null,
    )

    private suspend fun resolveSeasonTitle(baseTitle: String, seasonNumber: Int): SeasonTitleInfo {
        val media = aniListApi.fetchAnime(baseTitle) ?: return SeasonTitleInfo(title = baseTitle)
        val s1Romaji = media.title?.romaji
        val sequels = media.relations?.edges.orEmpty()
            .filter { edge ->
                edge.relationType == "SEQUEL" &&
                    edge.node?.type == "ANIME" &&
                    (edge.node.format == "TV" || edge.node.format == "TV_SHORT")
            }
            .sortedBy { edge ->
                edge.node?.startDate?.year ?: edge.node?.seasonYear ?: 9999
            }

        if (seasonNumber <= 1) {
            val next = sequels.firstOrNull()?.node
            return SeasonTitleInfo(
                title = media.title?.english ?: baseTitle,
                romaji = s1Romaji,
                episodes = media.episodes,
                nextTitle = next?.title?.english ?: next?.title?.romaji,
                nextRomaji = next?.title?.romaji,
            )
        }

        val target = sequels.getOrNull(seasonNumber - 2)?.node
            ?: return SeasonTitleInfo(title = baseTitle, romaji = s1Romaji)
        val nextNode = sequels.getOrNull(seasonNumber - 1)?.node
        return SeasonTitleInfo(
            title = target.title?.english ?: target.title?.romaji ?: baseTitle,
            romaji = target.title?.romaji ?: s1Romaji,
            episodes = target.episodes,
            nextTitle = nextNode?.title?.english ?: nextNode?.title?.romaji,
            nextRomaji = nextNode?.title?.romaji,
        )
    }

    private suspend fun findShow(candidates: List<String>): FoundShow? {
        val seenNorm = LinkedHashSet<String>()
        val unique = candidates.filter { c ->
            val n = normalizeTitle(c)
            if (n.isEmpty() || !seenNorm.add(n)) false else true
        }
        if (unique.isEmpty()) return null

        val candidateRoots = (listOf(baseUrl) + fallbackBaseUrls)
            .map { it.trim().trimEnd('/') }
            .filter { it.isNotBlank() }
            .distinct()
        val cacheKey = "${candidateRoots.firstOrNull().orEmpty()}|${seenNorm.joinToString("|")}"
        val now = clock()
        showCache[cacheKey]?.let { hit ->
            if (now - hit.ts < SHOW_LOOKUP_TTL_MS) return hit.found
        }

        var chosen: FoundShow? = null
        var anyHttpSuccess = false
        var lastError: Throwable? = null

        for (root in candidateRoots) {
            var rootFallback: HiAnimeSearchHit? = null
            var rootExact: HiAnimeSearchHit? = null
            var rootReachable = false

            for (candidate in unique) {
                val encoded = URLEncoder.encode(candidate, StandardCharsets.UTF_8.name())
                val html = try {
                    httpGet("$root/search?keyword=$encoded", accept = "text/html")
                } catch (e: CloudflareBlockedException) {
                    lastError = e
                    break
                } catch (e: Exception) {
                    lastError = e
                    continue
                }
                rootReachable = true
                anyHttpSuccess = true

                val hits = parseSearchResults(html)
                if (hits.isEmpty()) continue

                rootExact = hits.firstOrNull { r ->
                    seenNorm.contains(normalizeTitle(r.title)) ||
                        (r.jname != null && seenNorm.contains(normalizeTitle(r.jname)))
                }
                if (rootExact != null) break
                if (rootFallback == null) rootFallback = hits.first()
            }

            val hit = rootExact ?: rootFallback
            if (hit != null) {
                chosen = FoundShow(hit = hit, rootUrl = root)
                break
            }
            if (rootReachable) {
                // Mirror ini bisa diakses dan tidak memblokir, tidak perlu jatuh ke mirror berikutnya hanya untuk 0 hasil.
                break
            }
        }

        if (chosen == null && !anyHttpSuccess && lastError != null) {
            throw lastError
        }

        if (chosen != null) {
            if (showCache.size > 200) {
                showCache.keys.firstOrNull()?.let { showCache.remove(it) }
            }
            showCache[cacheKey] = CachedShow(clock(), chosen)
        }
        return chosen
    }

    private suspend fun fetchEpisodesCached(showId: String, rootUrl: String): List<HiAnimeEpisode> {
        val now = clock()
        val cacheKey = "$rootUrl|$showId"
        episodeCache[cacheKey]?.let { hit ->
            if (now - hit.ts < EPISODE_CACHE_TTL_MS) return hit.episodes
        }
        val numericId = showId.substringAfterLast('-')
        require(numericId.matches(Regex("^\\d+$"))) { "Invalid show id" }
        val body = httpGet(
            "$rootUrl/api/theme/episode/list/$numericId",
            referer = "$rootUrl/",
        )
        val episodes = parseEpisodeList(body, showId)
        if (episodes.isNotEmpty()) {
            episodeCache[cacheKey] = CachedEpisodes(clock(), episodes)
        }
        return episodes
    }

    private suspend fun fetchEpisodeStream(
        epId: String,
        mode: String,
        matchedTitle: String,
        rootUrl: String,
    ): HiAnimeStreamResult {
        val serversBody = httpGet(
            "$rootUrl/api/theme/episode/servers?episodeId=$epId",
            referer = "$rootUrl/",
        )
        val hash = extractServerHash(serversBody, mode)
            ?: throw IllegalStateException("No $SERVER_NAME server for $mode")

        val embedUrl = String(Base64.getDecoder().decode(hash.trim()), Charsets.UTF_8).trim()
        require(embedUrl.startsWith("http://", true) || embedUrl.startsWith("https://", true)) {
            "Invalid embed url"
        }

        val embedUri = SsrfGuard.assertPublicUrl(embedUrl, dnsResolver)
        val portSuffix = if (embedUri.port != -1) ":${embedUri.port}" else ""
        val referer = "${embedUri.scheme}://${embedUri.host}$portSuffix/"
        val malMatch = Regex("/mal/(\\d+)/").find(embedUrl)
        val malId = malMatch?.groupValues?.get(1)?.toIntOrNull()

        val embedHtml = httpGet(embedUrl)
        val cfg = parseEmbedConfig(embedHtml)

        return HiAnimeStreamResult(
            masterUrl = cfg.masterUrl,
            referer = referer,
            subtitleUrl = cfg.subtitleUrl,
            subtitles = cfg.subtitles,
            malId = malId,
            matchedTitle = matchedTitle,
        )
    }

    private suspend fun httpGet(
        urlStr: String,
        referer: String? = null,
        accept: String = "*/*",
        hops: Int = 0,
    ): String = withContext(ioDispatcher) {
        SsrfGuard.assertPublicUrl(urlStr, dnsResolver)

        val builder = Request.Builder()
            .url(urlStr)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Accept", accept)
            .header("Accept-Language", "en-US,en;q=0.9")
        if (!referer.isNullOrBlank()) {
            builder.header("Referer", referer)
        }

        noRedirectClient.newCall(builder.build()).execute().use { res ->
            val status = res.code
            if (status in 300..399) {
                val loc = res.header("Location")
                if (!loc.isNullOrBlank() && hops < MAX_REDIRECT_HOPS) {
                    val resolved = URI(urlStr).resolve(loc).toString()
                    return@withContext httpGet(resolved, referer, accept, hops + 1)
                }
            }

            val contentLength = res.header("Content-Length")?.toLongOrNull() ?: 0L
            if (contentLength > MAX_TEXT_BYTES) {
                throw IOException("Response too large")
            }

            val bodyBytes = res.body?.source()?.let { source ->
                source.request(MAX_TEXT_BYTES.toLong() + 1L)
                if (source.buffer.size > MAX_TEXT_BYTES) {
                    throw IOException("Response too large")
                }
                source.readByteArray()
            } ?: ByteArray(0)

            val bodyText = String(bodyBytes, Charsets.UTF_8)
            if (CLOUDFLARE_TITLE_REGEX.containsMatchIn(bodyText)) {
                throw CloudflareBlockedException()
            }
            if (status !in 200..299) {
                throw IOException("Request failed: HTTP $status from $urlStr")
            }
            bodyText
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://hianime.fm"
        val FALLBACK_BASE_URLS: List<String> = listOf("https://hianime.at")
        const val SERVER_NAME = "ZokoAnime"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val MAX_TEXT_BYTES = 5 * 1024 * 1024
        private const val MAX_REDIRECT_HOPS = 8
        private const val EPISODE_CACHE_TTL_MS = 10 * 60 * 1000L
        private const val SHOW_LOOKUP_TTL_MS = 30 * 60 * 1000L

        private val OBFUSCATION_KEY = "otaku-embed-v1".toByteArray(Charsets.UTF_8)
        private val CLOUDFLARE_TITLE_REGEX = Regex("<title>\\s*Just a moment", RegexOption.IGNORE_CASE)
        private val EMBED_BLOB_REGEX = Regex("""window\.__P="([^"]*)"""")

        fun sanitizeTitle(t: String): String = t
            .replace(Regex("['’`´]"), "")
            .replace(Regex("[:!.]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        fun normalizeTitle(t: String?): String = (t ?: "")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

        fun deobfuscateBlob(blob: String): String {
            val buf = Base64.getDecoder().decode(blob.trim())
            val out = ByteArray(buf.size)
            for (i in buf.indices) {
                out[i] = (buf[i].toInt() xor OBFUSCATION_KEY[i % OBFUSCATION_KEY.size].toInt()).toByte()
            }
            return String(out, Charsets.UTF_8)
        }

        fun unwrapApiHtml(body: String): String {
            var text = body
            runCatching {
                val parsed = Json.parseToJsonElement(body)
                val parts = mutableListOf<String>()
                fun walk(el: JsonElement) {
                    when (el) {
                        is JsonPrimitive -> if (el.isString) parts.add(el.content)
                        is JsonArray -> el.forEach(::walk)
                        is JsonObject -> el.values.forEach(::walk)
                    }
                }
                walk(parsed)
                if (parts.isNotEmpty()) text = parts.joinToString("\n")
            }
            return text
                .replace("\\\"", "\"")
                .replace("\\/", "/")
                .replace("\\", "")
        }

        fun parseSearchResults(html: String): List<HiAnimeSearchHit> {
            val main = html.substringBefore("""id="main-sidebar"""")
            val doc = Jsoup.parse(main)
            return doc.select("h3.film-name a[href][title]").mapNotNull { anchor ->
                val href = anchor.attr("href").trim()
                val title = anchor.attr("title").trim()
                if (href.isEmpty() || title.isEmpty()) return@mapNotNull null
                val id = href.substringBefore('?').trimEnd('/').substringAfterLast('/')
                if (id.isEmpty()) return@mapNotNull null
                val jname = anchor.attr("data-jname").trim().takeIf(String::isNotEmpty)
                HiAnimeSearchHit(id = id, title = title, jname = jname)
            }
        }

        fun parseEpisodeList(rawBody: String, showId: String): List<HiAnimeEpisode> {
            val html = unwrapApiHtml(rawBody)
            val doc = Jsoup.parseBodyFragment(html)
            return doc.select(".ep-item").mapNotNull { el ->
                val number = el.attr("data-number").trim()
                val epId = el.attr("data-id").trim()
                if (number.isEmpty() || !epId.matches(Regex("^\\d+$"))) return@mapNotNull null
                val outer = el.outerHtml()
                if (!outer.contains("/watch/$showId?ep=")) return@mapNotNull null
                HiAnimeEpisode(epId = epId, number = number)
            }
        }

        fun extractServerHash(rawBody: String, mode: String): String? {
            val html = unwrapApiHtml(rawBody)
            val doc = Jsoup.parseBodyFragment(html)
            return doc.select(".server-item")
                .firstOrNull { el ->
                    el.attr("data-type") == mode &&
                        el.attr("data-server-name") == SERVER_NAME &&
                        el.attr("data-hash").isNotBlank()
                }
                ?.attr("data-hash")
                ?.trim()
        }

        private fun inferSubtitleLang(
            label: String?,
            rawLang: String?,
            url: String,
        ): String {
            val candidate = (rawLang?.takeIf { it.isNotBlank() } ?: label)?.trim()?.lowercase().orEmpty()
            return when {
                candidate == "en" || candidate == "eng" || candidate.startsWith("en-") ||
                    candidate.startsWith("english") -> "en"
                candidate == "id" || candidate == "ind" || candidate == "in" ||
                    candidate.startsWith("id-") || candidate.startsWith("indonesian") -> "id"
                candidate.matches(Regex("^[a-z]{2,3}(-[a-z]{2})?$")) -> candidate
                else -> SubtitleUrlLangExtractor.extract(url)
            }
        }

        private fun isEnglishTrack(track: SubtitleTrack): Boolean {
            val lang = track.lang.lowercase()
            val label = track.label?.lowercase().orEmpty()
            return lang == "en" || lang == "eng" || lang.startsWith("en-") ||
                label.startsWith("english") || label.contains("english")
        }

        private fun isThumbnailSubtitleEntry(
            kind: String?,
            label: String?,
            url: String,
        ): Boolean {
            if (kind.equals("thumbnails", ignoreCase = true)) return true
            val labelLower = label?.lowercase().orEmpty()
            if (labelLower.contains("thumb") || labelLower.contains("sprite")) return true
            val pathLower = url.substringBefore('?').substringBefore('#').lowercase()
            return pathLower.endsWith(".jpg") || pathLower.endsWith(".jpeg") ||
                pathLower.endsWith(".png") || pathLower.endsWith(".webp")
        }

        fun parseEmbedConfig(embedHtml: String): ParsedEmbedConfig {
            val blobMatch = EMBED_BLOB_REGEX.find(embedHtml)
                ?: throw IllegalStateException("Embed config not found")
            val jsonText = deobfuscateBlob(blobMatch.groupValues[1])

            var masterUrl: String? = null
            var fallbackSubUrl: String? = null
            val parsedEntries = mutableListOf<Pair<SubtitleTrack, Boolean>>()

            val parsedRoot = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull()
            if (parsedRoot != null) {
                fun findM3u8(el: JsonElement): String? {
                    return when (el) {
                        is JsonPrimitive -> el.contentOrNull?.takeIf {
                            Regex("\\.m3u8", RegexOption.IGNORE_CASE).containsMatchIn(it)
                        }
                        is JsonArray -> el.firstNotNullOfOrNull(::findM3u8)
                        is JsonObject -> {
                            val srcVal = (el["src"] as? JsonPrimitive)?.contentOrNull
                            if (srcVal != null && Regex("\\.m3u8", RegexOption.IGNORE_CASE).containsMatchIn(srcVal)) {
                                srcVal
                            } else {
                                el.values.firstNotNullOfOrNull(::findM3u8)
                            }
                        }
                    }
                }
                masterUrl = findM3u8(parsedRoot)
                val subs = (parsedRoot as? JsonObject)?.get("subtitles") as? JsonArray
                subs?.forEach { item ->
                    val obj = item as? JsonObject ?: return@forEach
                    val rawSrc = (obj["src"] as? JsonPrimitive)?.contentOrNull
                        ?.replace("\\/", "/")
                        ?.trim()
                        ?.takeIf(String::isNotBlank)
                        ?: return@forEach
                    val kind = (obj["kind"] as? JsonPrimitive)?.contentOrNull
                    val label = (obj["label"] as? JsonPrimitive)?.contentOrNull
                        ?.trim()
                        ?.takeIf(String::isNotBlank)
                    if (isThumbnailSubtitleEntry(kind, label, rawSrc)) return@forEach

                    val rawLang = ((obj["lang"] ?: obj["srclang"]) as? JsonPrimitive)?.contentOrNull
                    val isDef = (obj["default"] as? JsonPrimitive)?.booleanOrNull == true
                    val inferredLang = inferSubtitleLang(label = label, rawLang = rawLang, url = rawSrc)
                    parsedEntries.add(
                        SubtitleTrack(
                            url = rawSrc,
                            lang = inferredLang,
                            label = label ?: inferredLang.uppercase(),
                        ) to isDef,
                    )
                }
            } else {
                masterUrl = Regex(""""src":"([^"]*\.m3u8[^"]*)"""").find(jsonText)?.groupValues?.get(1)
                val subChunk = jsonText.split(Regex("""\},\s*\{"""))
                    .firstOrNull { it.contains(""""default":true""") && it.contains(""""src":"""") }
                fallbackSubUrl = subChunk?.let {
                    Regex(""""src":"([^"]*)"""").find(it)?.groupValues?.get(1)
                }
            }

            val finalMaster = masterUrl?.replace("\\/", "/")?.takeIf(String::isNotBlank)
                ?: throw IllegalStateException("No m3u8 source in embed config")

            val sortedTracks = parsedEntries
                .sortedWith(
                    compareBy<Pair<SubtitleTrack, Boolean>>(
                        { (track, _) -> if (isEnglishTrack(track)) 0 else 1 },
                        { (_, isDef) -> if (isDef) 0 else 1 },
                    ),
                )
                .map { it.first }
                .distinctBy { it.url }

            val tracks = if (sortedTracks.isNotEmpty()) {
                sortedTracks
            } else {
                val cleanSub = fallbackSubUrl?.replace("\\/", "/")?.takeIf(String::isNotBlank)
                if (cleanSub != null) {
                    listOf(
                        SubtitleTrack(
                            url = cleanSub,
                            lang = SubtitleUrlLangExtractor.extract(cleanSub),
                            label = "Default",
                        ),
                    )
                } else {
                    emptyList()
                }
            }

            val finalSub = tracks.firstOrNull()?.url
            return ParsedEmbedConfig(
                masterUrl = finalMaster,
                subtitleUrl = finalSub,
                subtitles = tracks,
            )
        }
    }
}
