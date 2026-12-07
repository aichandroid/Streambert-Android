package com.streambert.android.feature.subtitles

import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.storage.SecureKeyStore
import com.streambert.android.core.storage.SecureKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface SubtitleCatalogRepository {
    suspend fun search(
        tmdbId: Int,
        mediaType: String,
        season: Int? = null,
        episode: Int? = null,
        languageCode: String? = null,
    ): SubtitleSearchResult

    suspend fun downloadToCache(item: SubtitleSearchItem): Result<DownloadedSubtitleFile>
}

@Serializable
private data class SubDlEntryDto(
    @SerialName("sd_id") val sdId: Long = 0L,
    val url: String = "",
    val name: String? = null,
    @SerialName("release_name") val releaseName: String? = null,
    val lang: String? = null,
    val author: String? = null,
    val downloads: Int = 0,
    val hi: Boolean = false,
)

@Serializable
private data class SubDlResponseDto(
    val status: Boolean = false,
    val subtitles: List<SubDlEntryDto> = emptyList(),
)

@Serializable
private data class WyzieEntryDto(
    val url: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val name: String? = null,
    @SerialName("release_name") val releaseName: String? = null,
    val title: String? = null,
    @SerialName("SubFileName") val subFileName: String? = null,
    val fileName: String? = null,
    val language: String? = null,
    val isHearingImpaired: Boolean = false,
    val isAiTranslated: Boolean = false,
    val source: String? = null,
)

/**
 * Mengelola pencarian subtitle (SubDL sebagai prioritas bila key tersedia, lalu Wyzie)
 * dan ekstraksi aman file subtitle ke direktori cache aplikasi.
 */
class DefaultSubtitleRepository(
    private val client: OkHttpClient,
    private val secureKeyStore: SecureKeyStore,
    private val cacheDir: File,
    private val subdlApiBase: String = DEFAULT_SUBDL_API_BASE,
    private val subdlDownloadBase: String = DEFAULT_SUBDL_DL_BASE,
    private val wyzieKeyBase: String = DEFAULT_WYZIE_KEY_BASE,
    private val wyzieFreeBase: String = DEFAULT_WYZIE_FREE_BASE,
    private val clock: () -> Long = System::currentTimeMillis,
) : SubtitleCatalogRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    override suspend fun search(
        tmdbId: Int,
        mediaType: String,
        season: Int?,
        episode: Int?,
        languageCode: String?,
    ): SubtitleSearchResult {
        if (tmdbId <= 0) {
            return SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoInvalidTmdbId)
        }

        val subdlKey = secureKeyStore.get(SecureKeys.SUBDL_API_KEY)?.trim().orEmpty()
        val wyzieKey = secureKeyStore.get(SecureKeys.WYZIE_API_KEY)?.trim().orEmpty()
        val errors = mutableListOf<String>()

        if (subdlKey.isNotEmpty()) {
            when (val subdlResult = searchSubDl(subdlKey, tmdbId, mediaType, season, episode, languageCode)) {
                is SubtitleSearchResult.Success -> return subdlResult
                is SubtitleSearchResult.Error -> errors.add(subdlResult.message)
            }
        }

        when (val wyzieResult = searchWyzie(wyzieKey, tmdbId, mediaType, season, episode, languageCode)) {
            is SubtitleSearchResult.Success -> return wyzieResult
            is SubtitleSearchResult.Error -> {
                errors.add(wyzieResult.message)
                return SubtitleSearchResult.Error(
                    message = errors.joinToString(" · "),
                    isWyzieAuthError = wyzieResult.isWyzieAuthError,
                )
            }
        }
    }

    override suspend fun downloadToCache(item: SubtitleSearchItem): Result<DownloadedSubtitleFile> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val subDir = File(cacheDir, "subtitles").apply { mkdirs() }
                cleanupExpiredFiles(subDir)

                when (item.provider) {
                    SubtitleProvider.SUBDL -> {
                        val rawPath = item.subdlDownloadPath
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() && !it.contains("..") }
                            ?: error(AppLanguageHolder.strings.subRepoInvalidSubdlPath)
                        val normalizedPath = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
                        val downloadUrl = "${subdlDownloadBase.trimEnd('/')}$normalizedPath"
                        downloadUrl.toHttpUrlOrNull() ?: error(AppLanguageHolder.strings.subRepoInvalidSubdlUrl)

                        val req = Request.Builder()
                            .url(downloadUrl)
                            .get()
                            .header("User-Agent", USER_AGENT)
                            .build()
                        val zipBytes = executeBinaryCall(req)
                        val extracted = SubtitleZipExtractor.extractFirstSubtitle(zipBytes)
                            ?: error(AppLanguageHolder.strings.subRepoNotFoundInZip)

                        val target = File(subDir, "sub_${clock()}_${extracted.fileName}")
                        target.writeBytes(extracted.bytes)

                        val lang = item.language.ifBlank { "unknown" }
                        val label = item.releaseName.ifBlank { extracted.fileName }
                        DownloadedSubtitleFile(
                            id = item.id,
                            fileName = extracted.fileName,
                            fileUriString = target.toURI().toString(),
                            language = lang,
                            label = label,
                            provider = SubtitleProvider.SUBDL,
                        )
                    }

                    SubtitleProvider.WYZIE -> {
                        val url = item.directUrl?.trim()
                            ?.takeIf { it.toHttpUrlOrNull() != null }
                            ?: error(AppLanguageHolder.strings.subRepoInvalidWyzieUrl)

                        val req = Request.Builder()
                            .url(url)
                            .get()
                            .header("User-Agent", USER_AGENT)
                            .build()
                        val bytes = executeBinaryCall(req)
                        if (bytes.isEmpty()) error(AppLanguageHolder.strings.subRepoEmptyWyzie)

                        val ext = if (url.contains(".vtt", ignoreCase = true)) {
                            "vtt"
                        } else {
                            "srt"
                        }
                        val target = File(subDir, "wyzie_${clock()}.${ext}")
                        target.writeBytes(bytes)

                        val lang = item.language.ifBlank { "unknown" }
                        val label = item.releaseName.ifBlank { "${lang.uppercase(Locale.US)} · Wyzie" }
                        DownloadedSubtitleFile(
                            id = item.id,
                            fileName = target.name,
                            fileUriString = target.toURI().toString(),
                            language = lang,
                            label = label,
                            provider = SubtitleProvider.WYZIE,
                        )
                    }
                }
            }
        }
    }

    private suspend fun searchSubDl(
        apiKey: String,
        tmdbId: Int,
        mediaType: String,
        season: Int?,
        episode: Int?,
        languageCode: String?,
    ): SubtitleSearchResult {
        val baseHttp = subdlApiBase.toHttpUrlOrNull()
            ?: return SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoInvalidSubdlConfig)
        val builder = baseHttp.newBuilder()
            .addQueryParameter("api_key", apiKey)
            .addQueryParameter("tmdb_id", tmdbId.toString())
            .addQueryParameter("type", if (mediaType == "tv") "tv" else "movie")
            .addQueryParameter("subs_per_page", "30")

        if (mediaType == "tv" && season != null) {
            builder.addQueryParameter("season_number", season.toString())
        }
        if (mediaType == "tv" && episode != null) {
            builder.addQueryParameter("episode_number", episode.toString())
        }
        if (!languageCode.isNullOrBlank()) {
            builder.addQueryParameter(
                "languages",
                languageCode.substringBefore('-').uppercase(Locale.US),
            )
        }

        val request = Request.Builder()
            .url(builder.build())
            .get()
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            val (code, body) = executeTextCall(request)
            if (code !in 200..299) {
                return SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoSubdlErr(code))
            }
            val parsed = runCatching { json.decodeFromString<SubDlResponseDto>(body) }.getOrNull()
                ?: return SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoInvalidSubdlResp)
            if (!parsed.status || parsed.subtitles.isEmpty()) {
                return SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoSubdlNoResults)
            }

            val items = parsed.subtitles
                .filter { it.url.isNotBlank() }
                .map { entry ->
                    val encodedPath = URLEncoder.encode(entry.url, StandardCharsets.UTF_8.name())
                    val release = entry.releaseName?.takeIf { it.isNotBlank() }
                        ?: entry.name?.takeIf { it.isNotBlank() }
                        ?: "SubDL #${entry.sdId}"
                    SubtitleSearchItem(
                        id = "subdl_${entry.sdId}_$encodedPath",
                        provider = SubtitleProvider.SUBDL,
                        fileName = entry.name ?: release,
                        releaseName = release,
                        language = entry.lang.orEmpty().lowercase(Locale.US),
                        uploader = entry.author?.takeIf { it.isNotBlank() } ?: "SubDL",
                        downloadCount = entry.downloads,
                        isHearingImpaired = entry.hi,
                        subdlDownloadPath = entry.url,
                    )
                }

            if (items.isEmpty()) {
                SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoSubdlNoResults)
            } else {
                SubtitleSearchResult.Success(items, SubtitleProvider.SUBDL)
            }
        } catch (e: Exception) {
            SubtitleSearchResult.Error(e.message ?: AppLanguageHolder.strings.subRepoSubdlSearchFailed)
        }
    }

    private suspend fun searchWyzie(
        apiKey: String,
        tmdbId: Int,
        mediaType: String,
        season: Int?,
        episode: Int?,
        languageCode: String?,
    ): SubtitleSearchResult {
        val rawBase = if (apiKey.isNotEmpty()) wyzieKeyBase else wyzieFreeBase
        val baseHttp = rawBase.toHttpUrlOrNull()
            ?: return SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoInvalidWyzieConfig)

        val builder = baseHttp.newBuilder()
            .addQueryParameter("id", tmdbId.toString())
            .addQueryParameter("format", "srt")

        if (!languageCode.isNullOrBlank()) {
            builder.addQueryParameter("language", languageCode)
        }
        if (mediaType == "tv" && season != null) {
            builder.addQueryParameter("season", season.toString())
        }
        if (mediaType == "tv" && episode != null) {
            builder.addQueryParameter("episode", episode.toString())
        }
        if (apiKey.isNotEmpty()) {
            builder.addQueryParameter("key", apiKey)
        }

        val originBase = extractOrigin(baseHttp)
        val request = Request.Builder()
            .url(builder.build())
            .get()
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            val (code, body) = executeTextCall(request)
            if (code == 401 || code == 403) {
                return SubtitleSearchResult.Error(
                    message = AppLanguageHolder.strings.subRepoWyzieKeyInvalid(code),
                    isWyzieAuthError = true,
                )
            }
            if (code !in 200..299) {
                return SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoWyzieErr(code))
            }

            val entries = runCatching { json.decodeFromString<List<WyzieEntryDto>>(body) }.getOrNull()
                ?: return SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoInvalidWyzieResp)

            val items = entries
                .filter { !it.url.isNullOrBlank() }
                .mapIndexed { idx, entry ->
                    val rawUrl = entry.url.orEmpty()
                    val fullUrl = if (rawUrl.startsWith("http://", ignoreCase = true) ||
                        rawUrl.startsWith("https://", ignoreCase = true)
                    ) {
                        rawUrl
                    } else {
                        val slash = if (rawUrl.startsWith("/")) "" else "/"
                        "$originBase$slash$rawUrl"
                    }
                    val lang = entry.language.orEmpty()
                    val displayName = listOf(
                        entry.displayName,
                        entry.name,
                        entry.releaseName,
                        entry.title,
                        entry.subFileName,
                        entry.fileName,
                    ).firstOrNull { !it.isNullOrBlank() }
                    val fallback = buildString {
                        append(lang.uppercase(Locale.US).ifBlank { "SUB" })
                        append(" subtitle")
                        if (entry.isHearingImpaired) append(" [HI]")
                        if (entry.isAiTranslated) append(" [AI]")
                        entry.source?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                        append(" #${idx + 1}")
                    }
                    val release = displayName ?: fallback
                    val encoded = URLEncoder.encode(fullUrl, StandardCharsets.UTF_8.name())

                    SubtitleSearchItem(
                        id = "wyzie_${idx}_$encoded",
                        provider = SubtitleProvider.WYZIE,
                        fileName = release,
                        releaseName = release,
                        language = lang.lowercase(Locale.US),
                        uploader = "Wyzie",
                        isHearingImpaired = entry.isHearingImpaired,
                        isAiTranslated = entry.isAiTranslated,
                        originalSource = entry.source.orEmpty(),
                        directUrl = fullUrl,
                    )
                }

            if (items.isEmpty()) {
                SubtitleSearchResult.Error(AppLanguageHolder.strings.subRepoWyzieNoResults)
            } else {
                SubtitleSearchResult.Success(items, SubtitleProvider.WYZIE)
            }
        } catch (e: Exception) {
            SubtitleSearchResult.Error(e.message ?: AppLanguageHolder.strings.subRepoWyzieSearchFailed)
        }
    }

    private fun extractOrigin(httpUrl: HttpUrl): String {
        val portSuffix = if (httpUrl.port != HttpUrl.defaultPort(httpUrl.scheme)) ":${httpUrl.port}" else ""
        return "${httpUrl.scheme}://${httpUrl.host}$portSuffix"
    }

    private fun cleanupExpiredFiles(dir: File) {
        val cutoff = clock() - CACHE_FILE_TTL_MS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    private suspend fun executeTextCall(request: Request): Pair<Int, String> =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        if (!cont.isActive) return
                        val body = try {
                            res.body?.string().orEmpty()
                        } catch (e: IOException) {
                            cont.resumeWithException(e)
                            return
                        }
                        cont.resume(res.code to body)
                    }
                }
            })
        }

    private suspend fun executeBinaryCall(request: Request): ByteArray =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        if (!cont.isActive) return
                        if (!res.isSuccessful) {
                            cont.resumeWithException(IOException("HTTP ${res.code}"))
                            return
                        }
                        val contentLen = res.body?.contentLength() ?: -1L
                        if (contentLen > SubtitleZipExtractor.MAX_DECOMPRESSED_BYTES) {
                            cont.resumeWithException(
                                ZipBombException(AppLanguageHolder.strings.subRepoExceedsLimit),
                            )
                            return
                        }
                        try {
                            val stream = res.body?.byteStream()
                            if (stream == null) {
                                cont.resume(ByteArray(0))
                                return
                            }
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0L
                            while (true) {
                                val count = stream.read(buf)
                                if (count <= 0) break
                                total += count
                                if (total > SubtitleZipExtractor.MAX_DECOMPRESSED_BYTES) {
                                    cont.resumeWithException(
                                        ZipBombException(AppLanguageHolder.strings.subRepoExceedsLimit),
                                    )
                                    return
                                }
                                out.write(buf, 0, count)
                            }
                            cont.resume(out.toByteArray())
                        } catch (e: IOException) {
                            cont.resumeWithException(e)
                        }
                    }
                }
            })
        }

    companion object {
        const val DEFAULT_SUBDL_API_BASE = "https://api.subdl.com/api/v1/subtitles"
        const val DEFAULT_SUBDL_DL_BASE = "https://dl.subdl.com"
        const val DEFAULT_WYZIE_KEY_BASE = "https://sub.wyzie.io/search"
        const val DEFAULT_WYZIE_FREE_BASE = "https://subs.wyzie.ru/search"
        private const val USER_AGENT = "Streambert"
        private const val CACHE_FILE_TTL_MS = 24L * 60 * 60 * 1000L
    }
}
