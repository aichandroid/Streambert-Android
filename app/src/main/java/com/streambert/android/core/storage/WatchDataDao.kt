package com.streambert.android.core.storage

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Dao
interface WatchDataDao {
    @Query(
        "SELECT * FROM watch_progress " +
            "WHERE progressPercent > 0 AND progressPercent < 95 " +
            "AND progressKey NOT IN (SELECT progressKey FROM watched_status) " +
            "ORDER BY updatedAt DESC LIMIT :limit",
    )
    fun observeContinueWatchingRaw(limit: Int = 60): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE mediaType = :mediaType AND tmdbId = :tmdbId ORDER BY updatedAt DESC")
    fun observeProgressForMedia(mediaType: String, tmdbId: Int): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress ORDER BY updatedAt DESC")
    suspend fun getAllProgress(): List<WatchProgressEntity>

    @Query("SELECT * FROM watched_status WHERE mediaType = :mediaType AND tmdbId = :tmdbId")
    fun observeWatchedForMedia(mediaType: String, tmdbId: Int): Flow<List<WatchedStatusEntity>>

    @Query("SELECT * FROM watched_status")
    suspend fun getAllWatched(): List<WatchedStatusEntity>

    @Query("SELECT * FROM watch_progress WHERE progressKey = :progressKey LIMIT 1")
    suspend fun getProgress(progressKey: String): WatchProgressEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM watched_status WHERE progressKey = :progressKey)")
    suspend fun isWatched(progressKey: String): Boolean

    @Upsert
    suspend fun upsertProgress(entity: WatchProgressEntity)

    @Upsert
    suspend fun upsertAllProgress(entities: List<WatchProgressEntity>)

    @Query("DELETE FROM watch_progress WHERE progressKey = :progressKey")
    suspend fun deleteProgress(progressKey: String)

    @Query("DELETE FROM watch_progress")
    suspend fun clearAllProgress()

    @Upsert
    suspend fun upsertWatched(entity: WatchedStatusEntity)

    @Upsert
    suspend fun upsertAllWatched(entities: List<WatchedStatusEntity>)

    @Query("DELETE FROM watched_status WHERE progressKey = :progressKey")
    suspend fun deleteWatched(progressKey: String)

    @Query("DELETE FROM watched_status")
    suspend fun clearAllWatched()

    @Upsert
    suspend fun upsertHistory(entity: WatchHistoryEntity)

    @Upsert
    suspend fun upsertAllHistory(entities: List<WatchHistoryEntity>)

    @Query("SELECT * FROM watch_history ORDER BY updatedAt DESC LIMIT :limit")
    fun observeHistory(limit: Int = 50): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history ORDER BY updatedAt DESC")
    suspend fun getAllHistory(): List<WatchHistoryEntity>

    @Query("DELETE FROM watch_history WHERE itemKey = :itemKey")
    suspend fun deleteHistoryItem(itemKey: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearHistory()
}

interface WatchDataStore {
    fun observeContinueWatching(limit: Int = 15): Flow<List<WatchProgressItem>>
    fun observeProgressForMedia(mediaType: String, tmdbId: Int): Flow<List<WatchProgressItem>>
    fun observeWatchedForMedia(mediaType: String, tmdbId: Int): Flow<Set<String>>
    fun observeHistory(limit: Int = 50): Flow<List<WatchHistoryItem>>
    suspend fun getAllProgress(): List<WatchProgressItem>
    suspend fun getAllWatched(): List<WatchedStatusItem>
    suspend fun getAllHistory(): List<WatchHistoryItem>
    suspend fun getProgress(progressKey: String): WatchProgressItem?
    suspend fun isWatched(progressKey: String): Boolean
    suspend fun saveProgress(item: WatchProgressItem)
    suspend fun markWatched(
        progressKey: String,
        mediaType: String,
        tmdbId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
    )
    suspend fun clearWatched(progressKey: String)
    suspend fun recordHistory(item: WatchHistoryItem)
    suspend fun deleteHistoryItem(itemKey: String)
    suspend fun clearHistory()
    suspend fun clearAllWatchData()
    suspend fun replaceAllWatchData(
        progress: List<WatchProgressItem>,
        watched: List<WatchedStatusItem>,
        history: List<WatchHistoryItem>,
    )
}

class RoomWatchDataStore(
    private val dao: WatchDataDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : WatchDataStore {

    override fun observeContinueWatching(limit: Int): Flow<List<WatchProgressItem>> =
        dao.observeContinueWatchingRaw(limit = maxOf(limit * 4, 60)).map { rows ->
            rows.asSequence()
                .map { it.toDomain() }
                .distinctBy { WatchKeyBuilder.mediaKey(it.mediaType, it.tmdbId) }
                .take(limit)
                .toList()
        }

    override fun observeProgressForMedia(mediaType: String, tmdbId: Int): Flow<List<WatchProgressItem>> =
        dao.observeProgressForMedia(mediaType, tmdbId).map { rows -> rows.map { it.toDomain() } }

    override fun observeWatchedForMedia(mediaType: String, tmdbId: Int): Flow<Set<String>> =
        dao.observeWatchedForMedia(mediaType, tmdbId).map { rows -> rows.map { it.progressKey }.toSet() }

    override fun observeHistory(limit: Int): Flow<List<WatchHistoryItem>> =
        dao.observeHistory(limit).map { rows -> rows.map { it.toDomain() } }

    override suspend fun getAllProgress(): List<WatchProgressItem> =
        dao.getAllProgress().map { it.toDomain() }

    override suspend fun getAllWatched(): List<WatchedStatusItem> =
        dao.getAllWatched().map {
            WatchedStatusItem(
                progressKey = it.progressKey,
                mediaType = it.mediaType,
                tmdbId = it.tmdbId,
                seasonNumber = it.seasonNumber,
                episodeNumber = it.episodeNumber,
                watchedAt = it.watchedAt,
            )
        }

    override suspend fun getAllHistory(): List<WatchHistoryItem> =
        dao.getAllHistory().map { it.toDomain() }

    override suspend fun getProgress(progressKey: String): WatchProgressItem? =
        dao.getProgress(progressKey)?.toDomain()

    override suspend fun isWatched(progressKey: String): Boolean =
        dao.isWatched(progressKey)

    override suspend fun saveProgress(item: WatchProgressItem) {
        val ts = if (item.updatedAt > 0L) item.updatedAt else clock()
        dao.upsertProgress(item.toEntity(updatedAtOverride = ts))
    }

    override suspend fun markWatched(
        progressKey: String,
        mediaType: String,
        tmdbId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
    ) {
        dao.upsertWatched(
            WatchedStatusEntity(
                progressKey = progressKey,
                mediaType = mediaType,
                tmdbId = tmdbId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                watchedAt = clock(),
            ),
        )
    }

    override suspend fun clearWatched(progressKey: String) {
        dao.deleteWatched(progressKey)
    }

    override suspend fun recordHistory(item: WatchHistoryItem) {
        val ts = if (item.updatedAt > 0L) item.updatedAt else clock()
        dao.upsertHistory(item.toEntity(updatedAtOverride = ts))
    }

    override suspend fun deleteHistoryItem(itemKey: String) {
        dao.deleteHistoryItem(itemKey)
    }

    override suspend fun clearHistory() {
        dao.clearHistory()
    }

    override suspend fun clearAllWatchData() {
        dao.clearAllProgress()
        dao.clearAllWatched()
        dao.clearHistory()
    }

    override suspend fun replaceAllWatchData(
        progress: List<WatchProgressItem>,
        watched: List<WatchedStatusItem>,
        history: List<WatchHistoryItem>,
    ) {
        clearAllWatchData()
        if (progress.isNotEmpty()) {
            dao.upsertAllProgress(progress.map { it.toEntity() })
        }
        if (watched.isNotEmpty()) {
            dao.upsertAllWatched(
                watched.map {
                    WatchedStatusEntity(
                        progressKey = it.progressKey,
                        mediaType = it.mediaType,
                        tmdbId = it.tmdbId,
                        seasonNumber = it.seasonNumber,
                        episodeNumber = it.episodeNumber,
                        watchedAt = it.watchedAt,
                    )
                },
            )
        }
        if (history.isNotEmpty()) {
            dao.upsertAllHistory(history.map { it.toEntity() })
        }
    }
}

class InMemoryWatchDataStore(
    private val clock: () -> Long = System::currentTimeMillis,
) : WatchDataStore {
    private val mutex = Mutex()
    private val progressMap = MutableStateFlow<Map<String, WatchProgressItem>>(emptyMap())
    private val watchedMap = MutableStateFlow<Map<String, WatchedStatusItem>>(emptyMap())
    private val historyMap = MutableStateFlow<Map<String, WatchHistoryItem>>(emptyMap())

    override fun observeContinueWatching(limit: Int): Flow<List<WatchProgressItem>> =
        combine(progressMap, watchedMap) { prog, watched ->
            prog.values.asSequence()
                .filter { it.progressPercent in 1..94 && !watched.containsKey(it.progressKey) }
                .sortedByDescending { it.updatedAt }
                .distinctBy { WatchKeyBuilder.mediaKey(it.mediaType, it.tmdbId) }
                .take(limit)
                .toList()
        }

    override fun observeProgressForMedia(mediaType: String, tmdbId: Int): Flow<List<WatchProgressItem>> =
        progressMap.map { map ->
            map.values
                .filter { it.mediaType == mediaType && it.tmdbId == tmdbId }
                .sortedByDescending { it.updatedAt }
        }

    override fun observeWatchedForMedia(mediaType: String, tmdbId: Int): Flow<Set<String>> =
        watchedMap.map { map ->
            map.values
                .filter { it.mediaType == mediaType && it.tmdbId == tmdbId }
                .map { it.progressKey }
                .toSet()
        }

    override fun observeHistory(limit: Int): Flow<List<WatchHistoryItem>> =
        historyMap.map { map ->
            map.values.sortedByDescending { it.updatedAt }.take(limit)
        }

    override suspend fun getAllProgress(): List<WatchProgressItem> =
        progressMap.value.values.sortedByDescending { it.updatedAt }

    override suspend fun getAllWatched(): List<WatchedStatusItem> =
        watchedMap.value.values.toList()

    override suspend fun getAllHistory(): List<WatchHistoryItem> =
        historyMap.value.values.sortedByDescending { it.updatedAt }

    override suspend fun getProgress(progressKey: String): WatchProgressItem? =
        progressMap.value[progressKey]

    override suspend fun isWatched(progressKey: String): Boolean =
        watchedMap.value.containsKey(progressKey)

    override suspend fun saveProgress(item: WatchProgressItem) {
        mutex.withLock {
            val ts = if (item.updatedAt > 0L) item.updatedAt else clock()
            progressMap.value = progressMap.value + (item.progressKey to item.copy(updatedAt = ts))
        }
    }

    override suspend fun markWatched(
        progressKey: String,
        mediaType: String,
        tmdbId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
    ) {
        mutex.withLock {
            watchedMap.value = watchedMap.value + (
                progressKey to WatchedStatusItem(
                    progressKey = progressKey,
                    mediaType = mediaType,
                    tmdbId = tmdbId,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    watchedAt = clock(),
                )
            )
        }
    }

    override suspend fun clearWatched(progressKey: String) {
        mutex.withLock {
            watchedMap.value = watchedMap.value - progressKey
        }
    }

    override suspend fun recordHistory(item: WatchHistoryItem) {
        mutex.withLock {
            val ts = if (item.updatedAt > 0L) item.updatedAt else clock()
            historyMap.value = historyMap.value + (item.itemKey to item.copy(updatedAt = ts))
        }
    }

    override suspend fun deleteHistoryItem(itemKey: String) {
        mutex.withLock {
            historyMap.value = historyMap.value - itemKey
        }
    }

    override suspend fun clearHistory() {
        mutex.withLock {
            historyMap.value = emptyMap()
        }
    }

    override suspend fun clearAllWatchData() {
        mutex.withLock {
            progressMap.value = emptyMap()
            watchedMap.value = emptyMap()
            historyMap.value = emptyMap()
        }
    }

    override suspend fun replaceAllWatchData(
        progress: List<WatchProgressItem>,
        watched: List<WatchedStatusItem>,
        history: List<WatchHistoryItem>,
    ) {
        mutex.withLock {
            progressMap.value = progress.associateBy { it.progressKey }
            watchedMap.value = watched.associateBy { it.progressKey }
            historyMap.value = history.associateBy { it.itemKey }
        }
    }
}
