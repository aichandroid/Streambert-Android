package com.streambert.android.core.network

import com.streambert.android.core.storage.PersistentCacheStore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

fun isAnimeContent(
    genreIds: List<Int>,
    originalLanguage: String?,
    originCountry: List<String>,
    productionCountries: List<String> = emptyList(),
): Boolean {
    val hasAnimation = genreIds.contains(16)
    val isJapanese = originalLanguage.equals("ja", ignoreCase = true) ||
        originCountry.any { it.equals("JP", ignoreCase = true) } ||
        productionCountries.any { it.equals("JP", ignoreCase = true) }
    return hasAnimation && isJapanese
}

fun cleanAnilistDescription(desc: String?): String? {
    if (desc == null) return null
    val withoutTags = desc.split("<")
        .mapIndexed { index, chunk ->
            if (index == 0) chunk
            else {
                val closeIdx = chunk.indexOf('>')
                if (closeIdx >= 0) chunk.substring(closeIdx + 1) else ""
            }
        }
        .joinToString("")
        .replace(">", "")
    return withoutTags
        .replace(Regex("\\(Source:[^)]*\\)", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\bNote:[^\\n]*", RegexOption.IGNORE_CASE), "")
        .trimEnd { it.isWhitespace() || it == '\n' }
        .trim()
}

@Serializable
data class AniListTitle(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null,
)

@Serializable
data class AniListCoverImage(
    val extraLarge: String? = null,
    val large: String? = null,
)

@Serializable
data class AniListStudioNode(
    val name: String = "",
)

@Serializable
data class AniListStudios(
    val nodes: List<AniListStudioNode> = emptyList(),
)

@Serializable
data class AniListDate(
    val year: Int? = null,
    val month: Int? = null,
)

@Serializable
data class AniListRelatedNode(
    val id: Int,
    val type: String? = null,
    val format: String? = null,
    val title: AniListTitle? = null,
    val episodes: Int? = null,
    val startDate: AniListDate? = null,
    val seasonYear: Int? = null,
)

@Serializable
data class AniListRelationEdge(
    val relationType: String? = null,
    val node: AniListRelatedNode? = null,
)

@Serializable
data class AniListRelations(
    val edges: List<AniListRelationEdge> = emptyList(),
)

@Serializable
data class AniListMedia(
    val id: Int,
    val idMal: Int? = null,
    val title: AniListTitle? = null,
    val description: String? = null,
    val coverImage: AniListCoverImage? = null,
    val bannerImage: String? = null,
    val genres: List<String> = emptyList(),
    val averageScore: Int? = null,
    val episodes: Int? = null,
    val status: String? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val studios: AniListStudios? = null,
    val startDate: AniListDate? = null,
    val relations: AniListRelations? = null,
)

@Serializable
private data class AniListGraphQlRequest(
    val query: String,
    val variables: Map<String, String>,
)

@Serializable
private data class AniListGraphQlData(
    @SerialName("Media") val media: AniListMedia? = null,
)

@Serializable
private data class AniListGraphQlResponse(
    val data: AniListGraphQlData? = null,
)

data class AniListSeasonEntry(
    val seasonNum: Int,
    val id: Int,
    val title: String,
    val episodes: Int?,
    val year: Int,
    val month: Int,
)

fun buildAnilistSeasons(anilistData: AniListMedia?): List<AniListSeasonEntry> {
    if (anilistData == null) return emptyList()

    val main = AniListSeasonEntry(
        seasonNum = 1,
        id = anilistData.id,
        title = anilistData.title?.english
            ?: anilistData.title?.romaji
            ?: anilistData.title?.native
            ?: "Season 1",
        episodes = anilistData.episodes,
        year = anilistData.startDate?.year ?: anilistData.seasonYear ?: 9999,
        month = anilistData.startDate?.month ?: 0,
    )

    val sequels = anilistData.relations?.edges.orEmpty()
        .asSequence()
        .filter { edge ->
            edge.relationType == "SEQUEL" &&
                edge.node?.type == "ANIME" &&
                (edge.node.format == "TV" || edge.node.format == "TV_SHORT")
        }
        .mapNotNull { edge ->
            val node = edge.node ?: return@mapNotNull null
            AniListSeasonEntry(
                seasonNum = 1,
                id = node.id,
                title = node.title?.english ?: node.title?.romaji ?: "Season",
                episodes = node.episodes,
                year = node.startDate?.year ?: node.seasonYear ?: 9999,
                month = node.startDate?.month ?: 0,
            )
        }
        .toList()

    return (listOf(main) + sequels)
        .sortedWith(compareBy<AniListSeasonEntry> { it.year }.thenBy { it.month })
        .mapIndexed { idx, entry -> entry.copy(seasonNum = idx + 1) }
}

interface AniListApi {
    suspend fun fetchAnime(title: String, tmdbId: Int? = null, type: String = "ANIME"): AniListMedia?
}

class OkHttpAniListClient(
    private val client: OkHttpClient,
    private val cacheStore: PersistentCacheStore,
    private val baseUrl: String = DEFAULT_ANILIST_URL,
    private val cacheTtlMs: Long = SEVEN_DAYS_MS,
) : AniListApi {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    override suspend fun fetchAnime(
        title: String,
        tmdbId: Int?,
        type: String,
    ): AniListMedia? {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return null

        val cacheKey = if (tmdbId != null) {
            "${type}__tmdb_$tmdbId"
        } else {
            "${type}__${trimmedTitle.lowercase()}"
        }

        val cachedJson = cacheStore.get(cacheKey, cacheTtlMs)
        if (cachedJson != null) {
            val cachedMedia = runCatching { json.decodeFromString<AniListMedia>(cachedJson) }.getOrNull()
            if (cachedMedia != null) {
                val cachedTitles = listOfNotNull(
                    cachedMedia.title?.romaji,
                    cachedMedia.title?.english,
                    cachedMedia.title?.native,
                ).map { it.lowercase() }
                val searchLower = trimmedTitle.lowercase()
                val mismatch = cachedTitles.isNotEmpty() &&
                    cachedTitles.none { it.contains(searchLower) || searchLower.contains(it) }
                if (!mismatch) {
                    return cachedMedia
                }
                cacheStore.remove(cacheKey)
            }
        }

        return try {
            val payload = AniListGraphQlRequest(
                query = ANILIST_QUERY,
                variables = mapOf("search" to trimmedTitle, "type" to type),
            )
            val reqBody = json.encodeToString(payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder()
                .url(baseUrl)
                .post(reqBody)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build()

            val responseBody = executeCall(request)
            val media = json.decodeFromString<AniListGraphQlResponse>(responseBody).data?.media
            if (media != null) {
                cacheStore.put(cacheKey, json.encodeToString(media))
            }
            media
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun executeCall(request: Request): String =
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
                            cont.resumeWithException(IOException("AniList HTTP ${res.code}"))
                            return
                        }
                        val body = try {
                            res.body?.string().orEmpty()
                        } catch (e: IOException) {
                            cont.resumeWithException(e)
                            return
                        }
                        cont.resume(body)
                    }
                }
            })
        }

    companion object {
        const val DEFAULT_ANILIST_URL = "https://graphql.anilist.co"
        const val SEVEN_DAYS_MS = 7L * 24 * 60 * 60 * 1000L

        private val ANILIST_QUERY = """
            query (${'$'}search: String, ${'$'}type: MediaType) {
              Media(search: ${'$'}search, type: ${'$'}type, sort: SEARCH_MATCH) {
                id
                idMal
                title { romaji english native }
                description(asHtml: false)
                coverImage { extraLarge large }
                bannerImage
                genres
                averageScore
                episodes
                status
                season
                seasonYear
                studios(isMain: true) { nodes { name } }
                startDate { year month }
                relations {
                  edges {
                    relationType
                    node {
                      id
                      type
                      format
                      title { romaji english }
                      episodes
                      startDate { year month }
                      seasonYear
                    }
                  }
                }
              }
            }
        """.trimIndent()
    }
}
