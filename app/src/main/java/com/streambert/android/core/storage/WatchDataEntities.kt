package com.streambert.android.core.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

object WatchKeyBuilder {
    fun progressKey(
        mediaType: String,
        tmdbId: Int,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
    ): String {
        return if (mediaType == "movie") {
            "movie_$tmdbId"
        } else {
            "tv_${tmdbId}_s${seasonNumber}e${episodeNumber}"
        }
    }

    fun mediaKey(mediaType: String, tmdbId: Int): String = "${mediaType}_$tmdbId"
}

@Entity(tableName = "watch_progress")
data class WatchProgressEntity(
    @PrimaryKey val progressKey: String,
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String?,
    val positionMs: Long,
    val durationMs: Long,
    val progressPercent: Int,
    val isAnime: Boolean,
    val anilistId: Int?,
    val malId: Int?,
    val updatedAt: Long,
)

@Entity(tableName = "watched_status")
data class WatchedStatusEntity(
    @PrimaryKey val progressKey: String,
    val mediaType: String,
    val tmdbId: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val watchedAt: Long,
)

@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
    @PrimaryKey val itemKey: String,
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val lastSeasonNumber: Int,
    val lastEpisodeNumber: Int,
    val lastProgressKey: String,
    val updatedAt: Long,
)

data class WatchProgressItem(
    val progressKey: String,
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val episodeTitle: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progressPercent: Int = 0,
    val isAnime: Boolean = false,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val updatedAt: Long = 0L,
)

data class WatchedStatusItem(
    val progressKey: String,
    val mediaType: String,
    val tmdbId: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val watchedAt: Long,
)

data class WatchHistoryItem(
    val itemKey: String,
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val lastSeasonNumber: Int = 1,
    val lastEpisodeNumber: Int = 1,
    val lastProgressKey: String,
    val updatedAt: Long = 0L,
)

fun WatchProgressEntity.toDomain(): WatchProgressItem = WatchProgressItem(
    progressKey = progressKey,
    mediaType = mediaType,
    tmdbId = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    episodeTitle = episodeTitle,
    positionMs = positionMs,
    durationMs = durationMs,
    progressPercent = progressPercent,
    isAnime = isAnime,
    anilistId = anilistId,
    malId = malId,
    updatedAt = updatedAt,
)

fun WatchProgressItem.toEntity(updatedAtOverride: Long = updatedAt): WatchProgressEntity = WatchProgressEntity(
    progressKey = progressKey,
    mediaType = mediaType,
    tmdbId = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    episodeTitle = episodeTitle,
    positionMs = positionMs,
    durationMs = durationMs,
    progressPercent = progressPercent,
    isAnime = isAnime,
    anilistId = anilistId,
    malId = malId,
    updatedAt = updatedAtOverride,
)

fun WatchHistoryEntity.toDomain(): WatchHistoryItem = WatchHistoryItem(
    itemKey = itemKey,
    mediaType = mediaType,
    tmdbId = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    lastSeasonNumber = lastSeasonNumber,
    lastEpisodeNumber = lastEpisodeNumber,
    lastProgressKey = lastProgressKey,
    updatedAt = updatedAt,
)

fun WatchHistoryItem.toEntity(updatedAtOverride: Long = updatedAt): WatchHistoryEntity = WatchHistoryEntity(
    itemKey = itemKey,
    mediaType = mediaType,
    tmdbId = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    lastSeasonNumber = lastSeasonNumber,
    lastEpisodeNumber = lastEpisodeNumber,
    lastProgressKey = lastProgressKey,
    updatedAt = updatedAtOverride,
)
