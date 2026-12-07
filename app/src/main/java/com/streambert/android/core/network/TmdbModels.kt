package com.streambert.android.core.network

import com.streambert.android.core.i18n.AppLanguageHolder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object TmdbImageUrl {
    private const val IMG_BASE = "https://image.tmdb.org/t/p"

    fun url(path: String?, size: String = "w500"): String? {
        if (path.isNullOrBlank()) return null
        val normalized = if (path.startsWith("/")) path else "/$path"
        return "$IMG_BASE/$size$normalized"
    }
}

@Serializable
data class TmdbPageResponse<T>(
    val page: Int = 1,
    val results: List<T> = emptyList(),
)

@Serializable
data class TmdbMediaItem(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: AppLanguageHolder.strings.untitled

    val resolvedMediaType: String
        get() = mediaType?.takeIf { it.isNotBlank() }
            ?: if (!firstAirDate.isNullOrBlank()) "tv" else "movie"

    val releaseYear: String?
        get() = (releaseDate ?: firstAirDate)?.take(4)?.takeIf { it.length == 4 }
}

@Serializable
data class TmdbGenre(
    val id: Int,
    val name: String,
)

@Serializable
data class TmdbProductionCountry(
    @SerialName("iso_3166_1") val iso: String = "",
    val name: String = "",
)

@Serializable
data class TmdbCollectionRef(
    val id: Int,
    val name: String,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
)

@Serializable
data class TmdbMovieDetail(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("release_date") val releaseDate: String? = null,
    val runtime: Int? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("production_countries") val productionCountries: List<TmdbProductionCountry> = emptyList(),
    @SerialName("belongs_to_collection") val belongsToCollection: TmdbCollectionRef? = null,
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: name ?: AppLanguageHolder.strings.untitled

    val releaseYear: String?
        get() = releaseDate?.take(4)?.takeIf { it.length == 4 }
}

@Serializable
data class TmdbSeasonSummary(
    val id: Int = 0,
    val name: String = "",
    @SerialName("season_number") val seasonNumber: Int,
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
)

@Serializable
data class TmdbCreator(
    val id: Int,
    val name: String,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
data class TmdbLastEpisodeToAir(
    val id: Int = 0,
    val name: String = "",
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
)

@Serializable
data class TmdbTvDetail(
    val id: Int,
    val name: String? = null,
    val title: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("number_of_seasons") val numberOfSeasons: Int = 0,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("production_countries") val productionCountries: List<TmdbProductionCountry> = emptyList(),
    val seasons: List<TmdbSeasonSummary> = emptyList(),
    @SerialName("created_by") val createdBy: List<TmdbCreator> = emptyList(),
    @SerialName("last_episode_to_air") val lastEpisodeToAir: TmdbLastEpisodeToAir? = null,
) {
    val displayTitle: String
        get() = name?.takeIf { it.isNotBlank() } ?: title ?: AppLanguageHolder.strings.untitled

    val releaseYear: String?
        get() = firstAirDate?.take(4)?.takeIf { it.length == 4 }
}

@Serializable
data class TmdbEpisode(
    val id: Int = 0,
    val name: String = "",
    val overview: String = "",
    @SerialName("episode_number") val episodeNumber: Int,
    @SerialName("season_number") val seasonNumber: Int,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
)

@Serializable
data class TmdbSeasonDetail(
    val id: Int = 0,
    val name: String = "",
    @SerialName("season_number") val seasonNumber: Int = 1,
    val episodes: List<TmdbEpisode> = emptyList(),
)

@Serializable
data class TmdbCollectionDetail(
    val id: Int,
    val name: String = "",
    val parts: List<TmdbMediaItem> = emptyList(),
)

@Serializable
data class TmdbVideo(
    val id: String = "",
    val key: String = "",
    val name: String = "",
    val site: String = "",
    val type: String = "",
)

@Serializable
data class TmdbVideosResponse(
    val results: List<TmdbVideo> = emptyList(),
)

@Serializable
data class TmdbRole(
    val character: String = "",
)

@Serializable
data class TmdbJob(
    val job: String = "",
)

@Serializable
data class TmdbCastMember(
    val id: Int,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val character: String? = null,
    val roles: List<TmdbRole> = emptyList(),
) {
    val characterSummary: String
        get() = if (roles.isNotEmpty()) {
            roles.mapNotNull { it.character.takeIf(String::isNotBlank) }.joinToString(", ")
        } else {
            character.orEmpty()
        }
}

@Serializable
data class TmdbCrewMember(
    val id: Int,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val job: String? = null,
    val jobs: List<TmdbJob> = emptyList(),
) {
    val jobList: List<String>
        get() = if (jobs.isNotEmpty()) {
            jobs.mapNotNull { it.job.takeIf(String::isNotBlank) }
        } else {
            listOfNotNull(job?.takeIf(String::isNotBlank))
        }
}

@Serializable
data class TmdbCreditsResponse(
    val cast: List<TmdbCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList(),
)

@Serializable
data class TmdbEpisodeGroupEntry(
    val order: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
)

@Serializable
data class TmdbEpisodeGroup(
    val order: Int = 0,
    val episodes: List<TmdbEpisodeGroupEntry> = emptyList(),
)

@Serializable
data class TmdbEpisodeGroupResponse(
    val id: String = "",
    val name: String = "",
    val groups: List<TmdbEpisodeGroup> = emptyList(),
)

@Serializable
data class TmdbExternalIdsResponse(
    @SerialName("imdb_id") val imdbId: String? = null,
)

@Serializable
data class TmdbReleaseDateEntry(
    val certification: String? = null,
    val type: Int = 0,
)

@Serializable
data class TmdbMovieReleaseDateCountry(
    @SerialName("iso_3166_1") val isoCountry: String = "",
    @SerialName("release_dates") val releaseDates: List<TmdbReleaseDateEntry> = emptyList(),
)

@Serializable
data class TmdbMovieReleaseDatesResponse(
    val results: List<TmdbMovieReleaseDateCountry> = emptyList(),
)

@Serializable
data class TmdbTvRatingEntry(
    @SerialName("iso_3166_1") val isoCountry: String = "",
    val rating: String? = null,
)

@Serializable
data class TmdbTvContentRatingsResponse(
    val results: List<TmdbTvRatingEntry> = emptyList(),
)
