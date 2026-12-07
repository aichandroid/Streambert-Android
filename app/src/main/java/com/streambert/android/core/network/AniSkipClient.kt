package com.streambert.android.core.network

import com.streambert.android.core.storage.PersistentCacheStore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class SkipInterval(
    val startTimeSeconds: Double,
    val endTimeSeconds: Double,
) {
    val startMs: Long get() = (startTimeSeconds * 1000.0).toLong()
    val endMs: Long get() = (endTimeSeconds * 1000.0).toLong()
}

enum class SkipIntervalType {
    INTRO,
    OUTRO,
}

data class ActiveSkipInterval(
    val type: SkipIntervalType,
    val interval: SkipInterval,
)

data class AniSkipTimings(
    val intro: SkipInterval? = null,
    val outro: SkipInterval? = null,
) {
    fun activeAt(positionMs: Long): ActiveSkipInterval? {
        val posSec = positionMs / 1000.0
        intro?.let { op ->
            if (posSec >= op.startTimeSeconds && posSec < (op.endTimeSeconds - END_GUARD_SECONDS)) {
                return ActiveSkipInterval(SkipIntervalType.INTRO, op)
            }
        }
        outro?.let { ed ->
            if (posSec >= ed.startTimeSeconds && posSec < (ed.endTimeSeconds - END_GUARD_SECONDS)) {
                return ActiveSkipInterval(SkipIntervalType.OUTRO, ed)
            }
        }
        return null
    }

    private companion object {
        const val END_GUARD_SECONDS = 0.5
    }
}

interface AniSkipApi {
    suspend fun getSkipTimings(malId: Int, episodeNumber: Int): AniSkipTimings?
}

@Serializable
private data class AniSkipIntervalDto(
    val startTime: Double = 0.0,
    val endTime: Double = 0.0,
)

@Serializable
private data class AniSkipResultItemDto(
    val interval: AniSkipIntervalDto? = null,
    val skipType: String = "",
)

@Serializable
private data class AniSkipResponseDto(
    val found: Boolean = false,
    val results: List<AniSkipResultItemDto> = emptyList(),
)

@Serializable
private data class CachedAniSkipEntry(
    val found: Boolean,
    val introStart: Double? = null,
    val introEnd: Double? = null,
    val outroStart: Double? = null,
    val outroEnd: Double? = null,
) {
    fun toDomainOrNull(): AniSkipTimings? {
        if (!found) return null
        val intro = if (introStart != null && introEnd != null) {
            SkipInterval(introStart, introEnd)
        } else {
            null
        }
        val outro = if (outroStart != null && outroEnd != null) {
            SkipInterval(outroStart, outroEnd)
        } else {
            null
        }
        return if (intro != null || outro != null) {
            AniSkipTimings(intro = intro, outro = outro)
        } else {
            null
        }
    }
}

/**
 * Klien AniSkip API v2 dengan cache Room 7 hari (termasuk hasil 404).
 */
class OkHttpAniSkipClient(
    private val client: OkHttpClient,
    private val cacheStore: PersistentCacheStore,
    private val baseUrl: String = DEFAULT_BASE_URL,
) : AniSkipApi {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    override suspend fun getSkipTimings(malId: Int, episodeNumber: Int): AniSkipTimings? {
        if (malId <= 0 || episodeNumber <= 0) return null

        val cacheKey = "aniskip_${malId}_$episodeNumber"
        cacheStore.get(cacheKey, SEVEN_DAYS_MS)?.let { cachedJson ->
            val decoded = runCatching {
                json.decodeFromString<CachedAniSkipEntry>(cachedJson)
            }.getOrNull()
            if (decoded != null) {
                return decoded.toDomainOrNull()
            }
        }

        val url = "${baseUrl.trimEnd('/')}/skip-times/$malId/$episodeNumber" +
            "?types[]=op&types[]=ed&types[]=mixed-op&types[]=mixed-ed&episodeLength=0"

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .build()

        return try {
            val (code, body) = executeCall(request)
            if (code == 404) {
                cacheNegative(cacheKey)
                return null
            }
            if (code !in 200..299) {
                return null
            }

            val parsed = runCatching {
                json.decodeFromString<AniSkipResponseDto>(body)
            }.getOrNull() ?: return null

            if (!parsed.found || parsed.results.isEmpty()) {
                cacheNegative(cacheKey)
                return null
            }

            var intro: SkipInterval? = null
            var outro: SkipInterval? = null
            for (entry in parsed.results) {
                val iv = entry.interval ?: continue
                if (iv.endTime <= iv.startTime) continue
                when (entry.skipType) {
                    "op", "mixed-op" -> intro = SkipInterval(iv.startTime, iv.endTime)
                    "ed", "mixed-ed" -> outro = SkipInterval(iv.startTime, iv.endTime)
                }
            }

            if (intro == null && outro == null) {
                cacheNegative(cacheKey)
                return null
            }

            val cacheEntry = CachedAniSkipEntry(
                found = true,
                introStart = intro?.startTimeSeconds,
                introEnd = intro?.endTimeSeconds,
                outroStart = outro?.startTimeSeconds,
                outroEnd = outro?.endTimeSeconds,
            )
            runCatching { cacheStore.put(cacheKey, json.encodeToString(cacheEntry)) }
            AniSkipTimings(intro = intro, outro = outro)
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun cacheNegative(cacheKey: String) {
        runCatching {
            cacheStore.put(cacheKey, json.encodeToString(CachedAniSkipEntry(found = false)))
        }
    }

    private suspend fun executeCall(request: Request): Pair<Int, String> =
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

    companion object {
        const val DEFAULT_BASE_URL = "https://api.aniskip.com/v2"
        const val SEVEN_DAYS_MS = 7L * 24 * 60 * 60 * 1000L
    }
}
