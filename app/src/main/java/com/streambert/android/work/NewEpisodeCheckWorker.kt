package com.streambert.android.work

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.streambert.android.R
import com.streambert.android.StreambertApp
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.storage.PersistentCacheStore
import com.streambert.android.core.storage.SavedItemsStore
import com.streambert.android.feature.downloads.DownloadManagerHolder
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

data class NewEpisodeAlert(
    val tmdbId: Int,
    val title: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeName: String,
    val episodeKey: String,
    val airDate: String,
)

/**
 * Memeriksa serial TV pada Watchlist terhadap `last_episode_to_air` TMDB.
 * Pada pengecekan pertama tidak mengirim alert palsu; alert hanya terpicu
 * jika muncul episode baru yang tayang dalam 7 hari terakhir.
 */
class NewEpisodeChecker(
    private val tmdbApi: TmdbApi,
    private val savedItemsStore: SavedItemsStore,
    private val cacheStore: PersistentCacheStore,
    private val todayProvider: () -> LocalDate = LocalDate::now,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    suspend fun checkForNewEpisodes(): List<NewEpisodeAlert> {
        val tvItems = savedItemsStore.getAll().filter { it.mediaType == "tv" }
        if (tvItems.isEmpty()) return emptyList()

        val cacheMap = loadCache().toMutableMap()
        val today = todayProvider()
        val windowStart = today.minusDays(WINDOW_DAYS)
        val alerts = mutableListOf<NewEpisodeAlert>()
        var cacheDirty = false

        for (item in tvItems) {
            val detail = runCatching { tmdbApi.getTvDetail(item.tmdbId) }.getOrNull() ?: continue
            val lastEp = detail.lastEpisodeToAir ?: continue
            if (lastEp.episodeNumber <= 0) continue

            val key = "S${lastEp.seasonNumber}E${lastEp.episodeNumber}"
            val idStr = item.tmdbId.toString()
            val prevKey = cacheMap[idStr]

            if (prevKey == null) {
                cacheMap[idStr] = key
                cacheDirty = true
                continue
            }

            if (prevKey != key) {
                cacheMap[idStr] = key
                cacheDirty = true

                val airDateStr = lastEp.airDate?.trim()?.take(10).orEmpty()
                val parsedDate = runCatching { LocalDate.parse(airDateStr) }.getOrNull()
                if (parsedDate != null && !parsedDate.isAfter(today) && !parsedDate.isBefore(windowStart)) {
                    alerts.add(
                        NewEpisodeAlert(
                            tmdbId = item.tmdbId,
                            title = detail.displayTitle.ifBlank { item.title },
                            seasonNumber = lastEp.seasonNumber,
                            episodeNumber = lastEp.episodeNumber,
                            episodeName = lastEp.name.ifBlank { "Episode ${lastEp.episodeNumber}" },
                            episodeKey = key,
                            airDate = airDateStr,
                        ),
                    )
                }
            }
        }

        if (cacheDirty) {
            runCatching { cacheStore.put(CACHE_KEY, json.encodeToString(cacheMap)) }
        }
        return alerts
    }

    private suspend fun loadCache(): Map<String, String> {
        val raw = cacheStore.get(CACHE_KEY, Long.MAX_VALUE / 2) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }

    companion object {
        const val CACHE_KEY = "episode_release_cache"
        private const val WINDOW_DAYS = 7L
    }
}

class NewEpisodeCheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as StreambertApp).appContainer
        val settings = container.userPreferencesRepository.playbackSettings.first()
        if (!settings.notifyNewEpisode) {
            return Result.success()
        }

        val checker = NewEpisodeChecker(
            tmdbApi = container.tmdbApi,
            savedItemsStore = container.savedItemsStore,
            cacheStore = container.persistentCacheStore,
        )
        val alerts = checker.checkForNewEpisodes()
        if (alerts.isEmpty()) return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        container.downloadManagerHolder.ensureNotificationChannel()
        val manager = NotificationManagerCompat.from(applicationContext)
        alerts.forEach { alert ->
            val notification = NotificationCompat.Builder(applicationContext, DownloadManagerHolder.COMPLETION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle("${alert.title} · ${alert.episodeKey}")
                .setContentText(AppLanguageHolder.strings.newEpisodeBody(alert.episodeName))
                .setAutoCancel(true)
                .build()
            runCatching {
                manager.notify("ep_${alert.tmdbId}".hashCode(), notification)
            }
        }
        return Result.success()
    }
}
