package com.streambert.android.feature.player.source

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class SourceIdType {
    TMDB,
    IMDB,
    KINOPOISK,
}

data class PlayerSource(
    val id: String,
    val label: String,
    val tag: String? = null,
    val note: String? = null,
    val idType: SourceIdType = SourceIdType.TMDB,
    val cleanUserAgent: Boolean = false,
    val supportsAnimeRoute: Boolean = false,
    val movieOnly: Boolean = false,
    val isAsyncScraper: Boolean = false,
    val colorParam: String? = null,
    val colorWithHash: Boolean = false,
    val langParam: String? = null,
    val defaultParams: Map<String, String> = emptyMap(),
    val movieUrlBuilder: (String) -> String,
    val tvUrlBuilder: ((String, Int, Int) -> String)? = null,
    val animeUrlBuilder: ((String, Int, String) -> String)? = null,
)

object PlayerSourceRegistry {
    const val ANIME_DEFAULT_SOURCE = "hianime"
    const val NON_ANIME_DEFAULT_SOURCE = "vidrift"

    val SOURCES: List<PlayerSource> = listOf(
        PlayerSource(
            id = "vidsrc",
            label = "VidSrc",
            langParam = "ds_lang",
            defaultParams = mapOf("autoplay" to "1"),
            movieUrlBuilder = { id -> "https://vsembed.su/embed/movie/$id" },
            tvUrlBuilder = { id, season, ep -> "https://vsembed.su/embed/tv/$id/$season/$ep" },
        ),
        PlayerSource(
            id = "vidfast",
            label = "Vidfast",
            cleanUserAgent = true,
            colorParam = "theme",
            langParam = "sub",
            defaultParams = mapOf(
                "autoPlay" to "true",
                "poster" to "true",
                "title" to "true",
                "pip" to "hide",
            ),
            movieUrlBuilder = { id -> "https://vidfast.vc/movie/$id" },
            tvUrlBuilder = { id, season, ep -> "https://vidfast.vc/tv/$id/$season/$ep" },
        ),
        PlayerSource(
            id = "vidlove",
            label = "Vidlove",
            colorParam = "primarycolor",
            defaultParams = mapOf(
                "autoplay" to "true",
                "autonext" to "false",
                "tour" to "true",
                "showNextEpisode" to "false",
                "hideautonext" to "true",
                "hidenextbutton" to "true",
            ),
            movieUrlBuilder = { id -> "https://player.vidlove.cc/embed/movie/$id" },
            tvUrlBuilder = { id, season, ep -> "https://player.vidlove.cc/embed/tv/$id/$season/$ep" },
        ),
        PlayerSource(
            id = "aether",
            label = "Aether",
            note = "Multi Lang",
            movieUrlBuilder = { id -> "https://aether.ist/media/tmdb-movie-$id" },
            tvUrlBuilder = { id, season, ep -> "https://aether.ist/media/tmdb-tv-$id/$season/$ep" },
        ),
        PlayerSource(
            id = "vidrift",
            label = "Vidrift",
            note = "Multi Lang, Anime",
            colorParam = "brandColor",
            langParam = "sub",
            defaultParams = mapOf(
                "title" to "true",
                "hide" to "next,episodes,cast",
            ),
            movieUrlBuilder = { id -> "https://embed.vidrift.net/embed/movie/$id" },
            tvUrlBuilder = { id, season, ep -> "https://embed.vidrift.net/embed/tv/$id/$season/$ep" },
        ),
        PlayerSource(
            id = "vidnest",
            label = "Vidnest",
            note = "Anime",
            supportsAnimeRoute = true,
            movieUrlBuilder = { id -> "https://vidnest.fun/movie/$id" },
            tvUrlBuilder = { id, season, ep -> "https://vidnest.fun/tv/$id/$season/$ep" },
            animeUrlBuilder = { anilistId, ep, lang -> "https://vidnest.fun/anime/$anilistId/$ep/$lang" },
        ),
        PlayerSource(
            id = "devideosrc",
            label = "DeVideoSrc",
            note = "DE",
            idType = SourceIdType.IMDB,
            colorParam = "color",
            colorWithHash = true,
            defaultParams = mapOf(
                "autoplay" to "1",
                "muted" to "0",
            ),
            movieUrlBuilder = { id -> "https://devideosrc.co/custom/movie/$id" },
            tvUrlBuilder = { id, season, ep -> "https://devideosrc.co/custom/serial/$id/$season/$ep" },
        ),
        PlayerSource(
            id = "frembed",
            label = "Frembed",
            note = "FR",
            movieUrlBuilder = { id -> "https://frembed.uno/embed/movie/$id" },
            tvUrlBuilder = { id, season, ep -> "https://frembed.uno/embed/serie/$id?sa=$season&epi=$ep" },
        ),
        PlayerSource(
            id = "kinohub",
            label = "KinoHub",
            note = "RU",
            idType = SourceIdType.KINOPOISK,
            movieOnly = true,
            movieUrlBuilder = { id -> "https://on.kinohub.vip/movie/$id" },
            tvUrlBuilder = null,
        ),
        PlayerSource(
            id = "hianime",
            label = "HiAnime",
            tag = "ANIME",
            isAsyncScraper = true,
            movieUrlBuilder = { _ -> "https://hianime.at" },
            tvUrlBuilder = { _, _, _ -> "https://hianime.at" },
        ),
    )

    fun find(sourceId: String?): PlayerSource =
        SOURCES.firstOrNull { it.id == sourceId } ?: SOURCES.first()

    fun isAnimeCapable(sourceId: String?): Boolean {
        val src = SOURCES.firstOrNull { it.id == sourceId } ?: return false
        return src.tag != null || src.supportsAnimeRoute
    }

    fun getNextNonAsyncSource(currentId: String): String? {
        val nonAsync = SOURCES.filterNot { it.isAsyncScraper }
        if (nonAsync.isEmpty()) return null
        val idx = nonAsync.indexOfFirst { it.id == currentId }
        return if (idx < 0) nonAsync.first().id else nonAsync[(idx + 1) % nonAsync.size].id
    }

    fun buildSourceUrl(
        sourceId: String,
        mediaType: String,
        externalId: String?,
        season: Int? = null,
        episode: Int? = null,
        accentHex: String? = null,
        subtitleLang: String? = null,
    ): String? {
        if (externalId.isNullOrBlank()) return null
        val src = find(sourceId)
        val rawUrl = if (mediaType == "movie") {
            src.movieUrlBuilder(externalId)
        } else {
            val tvBuilder = src.tvUrlBuilder ?: return null
            tvBuilder(externalId, season ?: 1, episode ?: 1)
        }
        val httpUrl = rawUrl.toHttpUrlOrNull() ?: return null
        val builder = httpUrl.newBuilder()

        src.defaultParams.forEach { (k, v) ->
            builder.setQueryParameter(k, v)
        }

        if (!accentHex.isNullOrBlank() && src.colorParam != null) {
            val hex = accentHex.removePrefix("#")
            builder.setQueryParameter(src.colorParam, if (src.colorWithHash) "#$hex" else hex)
        }

        if (!subtitleLang.isNullOrBlank() && src.langParam != null) {
            builder.setQueryParameter(src.langParam, subtitleLang)
        }

        return builder.build().toString()
    }

    fun buildAnimeSourceUrl(
        sourceId: String,
        anilistId: Int?,
        episode: Int,
        dubMode: String = "sub",
    ): String? {
        if (anilistId == null || anilistId <= 0 || episode <= 0) return null
        val src = SOURCES.firstOrNull { it.id == sourceId } ?: return null
        val animeBuilder = src.animeUrlBuilder ?: return null
        val mode = if (dubMode == "dub") "dub" else "sub"
        val httpUrl = animeBuilder(anilistId.toString(), episode, mode).toHttpUrlOrNull() ?: return null
        val builder = httpUrl.newBuilder()
        src.defaultParams.forEach { (k, v) ->
            builder.setQueryParameter(k, v)
        }
        return builder.build().toString()
    }
}
