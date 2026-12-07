package com.streambert.android.feature.player.model

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class SubtitleTrack(
    val url: String,
    val lang: String = "unknown",
    val label: String? = null,
)

data class ResolvedStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val malId: Int? = null,
    val matchedTitle: String? = null,
    val sourceId: String,
)

enum class MediaInterceptKind {
    HLS,
    MP4,
    SUBTITLE,
    NONE,
}

/**
 * Mengekstrak kode bahasa subtitle dari URL (porting dari subtitles.js desktop).
 */
object SubtitleUrlLangExtractor {
    private val QUERY_KEYS = listOf("lang", "language", "locale", "sub", "l")
    private val EXT_STRIP_REGEX = Regex("\\.(vtt|srt|ass|ssa)$", RegexOption.IGNORE_CASE)
    private val FILE_LANG_REGEX = Regex("[._-]([a-z]{2,3})$", RegexOption.IGNORE_CASE)
    private val SEGMENT_LANG_REGEX = Regex("^[a-z]{2,3}(-[A-Z]{2})?$")

    fun extract(url: String): String {
        val httpUrl = url.toHttpUrlOrNull() ?: return "unknown"
        for (param in QUERY_KEYS) {
            val value = httpUrl.queryParameter(param)
            if (!value.isNullOrBlank() && value.length in 2..20) {
                return value.lowercase()
            }
        }
        val segments = httpUrl.pathSegments.filter { it.isNotEmpty() }
        val filename = segments.lastOrNull().orEmpty()
        val baseName = EXT_STRIP_REGEX.replace(filename, "")
        FILE_LANG_REGEX.find(baseName)?.groupValues?.getOrNull(1)?.let { code ->
            return code.lowercase()
        }
        for (segment in segments.dropLast(1)) {
            if (SEGMENT_LANG_REGEX.matches(segment)) {
                return segment.lowercase()
            }
        }
        return "unknown"
    }
}

/**
 * Mengklasifikasikan URL hasil intersepsi WebView dan membersihkan header stream.
 */
object StreamUrlMatcher {
    private val HLS_URL_REGEX = Regex("\\.m3u8([?&#/]|$)")
    private val VTT_URL_REGEX = Regex("\\.vtt([?&#]|$)")
    private val NON_VIDEO_MP4_HINTS = listOf(
        "ads",
        "ad_",
        "banner",
        "logo",
        "thumb",
        "preview",
        "sprite",
        "pixel",
        "promo",
    )
    private val CONTROL_CHARS_REGEX = Regex("[\\u0000-\\u001f\\u007f]")
    private val CLOUDFLARE_MARKERS = listOf(
        "just a moment",
        "attention required",
        "checking your browser",
        "cf-turnstile",
        "challenge-platform",
    )

    fun classify(url: String): MediaInterceptKind {
        val httpUrl = url.toHttpUrlOrNull() ?: return MediaInterceptKind.NONE
        val pathLower = httpUrl.encodedPath.lowercase()
        val fullLower = url.lowercase()
        val decodedQueryLower = httpUrl.query?.lowercase()

        if (pathLower.contains(".m3u8") ||
            HLS_URL_REGEX.containsMatchIn(fullLower) ||
            (decodedQueryLower != null && HLS_URL_REGEX.containsMatchIn(decodedQueryLower))
        ) {
            return MediaInterceptKind.HLS
        }

        if (pathLower.contains(".vtt") ||
            VTT_URL_REGEX.containsMatchIn(fullLower) ||
            (decodedQueryLower != null && VTT_URL_REGEX.containsMatchIn(decodedQueryLower))
        ) {
            return MediaInterceptKind.SUBTITLE
        }

        if (pathLower.endsWith(".mp4") && NON_VIDEO_MP4_HINTS.none { pathLower.contains(it) }) {
            return MediaInterceptKind.MP4
        }

        return MediaInterceptKind.NONE
    }

    fun sanitizeHeaderValue(value: String?, maxLen: Int = 2048): String {
        return value
            ?.replace(CONTROL_CHARS_REGEX, "")
            ?.trim()
            ?.take(maxLen)
            .orEmpty()
    }

    fun buildSafeStreamHeaders(
        requestHeaders: Map<String, String>?,
        fallbackPageUrl: String,
        fallbackUserAgent: String?,
    ): Map<String, String> {
        val raw = requestHeaders.orEmpty()
        fun findHeader(name: String): String? =
            raw.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

        val rawReferer = findHeader("Referer")
        val rawOrigin = findHeader("Origin")
        val rawUa = findHeader("User-Agent")

        val validFallbackPage = fallbackPageUrl.takeIf { it.toHttpUrlOrNull() != null }
        val refererSource = when {
            rawReferer?.toHttpUrlOrNull() != null -> rawReferer
            else -> validFallbackPage
        }
        val referer = sanitizeHeaderValue(refererSource, maxLen = 2048)

        val originSource = when {
            rawOrigin?.toHttpUrlOrNull() != null -> rawOrigin
            else -> extractOrigin(referer) ?: extractOrigin(validFallbackPage)
        }
        val origin = sanitizeHeaderValue(originSource, maxLen = 512)
        val userAgent = sanitizeHeaderValue(rawUa ?: fallbackUserAgent, maxLen = 512)

        return buildMap {
            if (referer.isNotBlank()) put("Referer", referer)
            if (origin.isNotBlank()) put("Origin", origin)
            if (userAgent.isNotBlank()) put("User-Agent", userAgent)
        }
    }

    fun isCloudflareChallengeHtml(title: String?, bodySnippet: String?): Boolean {
        val combined = "${title.orEmpty()}\n${bodySnippet.orEmpty()}".lowercase()
        return CLOUDFLARE_MARKERS.any { combined.contains(it) }
    }

    private fun extractOrigin(url: String?): String? {
        val parsed = url?.toHttpUrlOrNull() ?: return null
        val portSuffix = if (parsed.port != HttpUrl.defaultPort(parsed.scheme)) ":${parsed.port}" else ""
        return "${parsed.scheme}://${parsed.host}$portSuffix"
    }
}

/**
 * Membersihkan penanda WebView dari User-Agent default untuk sumber yang sensitif.
 */
object WebViewConfigHelper {
    private val VERSION_TOKEN_REGEX = Regex("\\s*Version/\\S+")
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

    fun buildCleanMobileUserAgent(defaultUa: String): String {
        return defaultUa
            .replace("; wv", "")
            .replace(VERSION_TOKEN_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }
}
