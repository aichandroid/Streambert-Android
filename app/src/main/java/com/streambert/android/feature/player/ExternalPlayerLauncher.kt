package com.streambert.android.feature.player

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Parcelable
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.feature.player.model.StreamUrlMatcher
import com.streambert.android.feature.player.model.SubtitleTrack
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

data class ExternalPlayerSpec(
    val streamUrl: String,
    val title: String,
    val headers: Map<String, String>,
    val headerPairs: List<String>,
    val subtitleUrls: List<String>,
    val subtitleLabels: List<String>,
    val startPositionMs: Long,
)

sealed interface ExternalPlayerResult {
    data object Launched : ExternalPlayerResult
    data object NoPlayerInstalled : ExternalPlayerResult
    data class InvalidUrl(val reason: String) : ExternalPlayerResult
}

/**
 * Membangun Intent Android untuk membuka stream di pemutar eksternal (MPV/VLC/MX Player)
 * dengan meneruskan header Referer/Origin/User-Agent serta daftar subtitle secara aman.
 */
object ExternalPlayerLauncher {
    private val NEWLINE_REGEX = Regex("[\\r\\n]+")

    fun prepareSpec(
        streamUrl: String,
        title: String,
        headers: Map<String, String> = emptyMap(),
        subtitles: List<SubtitleTrack> = emptyList(),
        startPositionMs: Long = 0L,
    ): ExternalPlayerSpec? {
        if (streamUrl.toHttpUrlOrNull() == null) return null

        val safeTitle = StreamUrlMatcher.sanitizeHeaderValue(
            title.replace(NEWLINE_REGEX, " "),
            maxLen = 200,
        ).ifBlank { "Streambert" }

        val cleanHeaders = linkedMapOf<String, String>()
        headers.forEach { (rawKey, rawValue) ->
            val key = StreamUrlMatcher.sanitizeHeaderValue(rawKey, maxLen = 64)
            if (key.isBlank() || key.equals("Cookie", ignoreCase = true)) return@forEach
            val maxLen = if (key.equals("Referer", ignoreCase = true)) 2048 else 512
            val value = StreamUrlMatcher.sanitizeHeaderValue(rawValue, maxLen = maxLen)
            if (value.isNotBlank()) {
                cleanHeaders[key] = value
            }
        }

        val headerPairs = buildList {
            cleanHeaders.forEach { (k, v) ->
                add(k)
                add(v)
            }
        }

        val validSubs = subtitles
            .filter { it.url.toHttpUrlOrNull() != null }
            .distinctBy { it.url }

        val subtitleUrls = validSubs.map { it.url }
        val subtitleLabels = validSubs.map { sub ->
            sub.label?.takeIf { it.isNotBlank() } ?: sub.lang.uppercase(Locale.US)
        }

        return ExternalPlayerSpec(
            streamUrl = streamUrl,
            title = safeTitle,
            headers = cleanHeaders,
            headerPairs = headerPairs,
            subtitleUrls = subtitleUrls,
            subtitleLabels = subtitleLabels,
            startPositionMs = startPositionMs.coerceAtLeast(0L),
        )
    }

    fun buildIntent(spec: ExternalPlayerSpec): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(spec.streamUrl), "video/*")
            putExtra("title", spec.title)
            if (spec.headerPairs.isNotEmpty()) {
                putExtra("headers", spec.headerPairs.toTypedArray())
            }
            spec.headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value?.let {
                putExtra("referer", it)
            }
            spec.headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value?.let {
                putExtra("user_agent", it)
            }
            if (spec.startPositionMs > 0L) {
                putExtra("position", spec.startPositionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                putExtra("from_start", false)
            }
            if (spec.subtitleUrls.isNotEmpty()) {
                val subUris = spec.subtitleUrls.map { Uri.parse(it) }.toTypedArray<Parcelable>()
                putExtra("subs", subUris)
                putExtra("subs.name", spec.subtitleLabels.toTypedArray())
                putExtra("subs.enable", arrayOf<Parcelable>(subUris.first()))
                putExtra("subtitles_location", spec.subtitleUrls.first())
            }
        }
    }

    fun launch(
        context: Context,
        streamUrl: String,
        title: String,
        headers: Map<String, String> = emptyMap(),
        subtitles: List<SubtitleTrack> = emptyList(),
        startPositionMs: Long = 0L,
    ): ExternalPlayerResult {
        val spec = prepareSpec(
            streamUrl = streamUrl,
            title = title,
            headers = headers,
            subtitles = subtitles,
            startPositionMs = startPositionMs,
        ) ?: return ExternalPlayerResult.InvalidUrl(AppLanguageHolder.strings.playerExternalInvalidUrl)

        val viewIntent = buildIntent(spec)
        val resolveInfos = context.packageManager.queryIntentActivities(viewIntent, 0)
        if (resolveInfos.isEmpty()) {
            return ExternalPlayerResult.NoPlayerInstalled
        }

        val chooser = Intent.createChooser(viewIntent, AppLanguageHolder.strings.playerOpenExternalTitle).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(chooser)
            ExternalPlayerResult.Launched
        } catch (_: ActivityNotFoundException) {
            ExternalPlayerResult.NoPlayerInstalled
        }
    }
}
