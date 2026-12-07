package com.streambert.android.core.storage

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val normalizedQuery: String,
    val query: String,
    val updatedAt: Long,
)

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 12): Flow<List<SearchHistoryEntity>>

    @Upsert
    suspend fun upsert(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE normalizedQuery = :normalizedQuery")
    suspend fun deleteByNormalizedQuery(normalizedQuery: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()

    @Query(
        "DELETE FROM search_history WHERE normalizedQuery NOT IN " +
            "(SELECT normalizedQuery FROM search_history ORDER BY updatedAt DESC LIMIT :limit)",
    )
    suspend fun trimToLimit(limit: Int = 12)
}

@Entity(tableName = "api_cache")
data class ApiCacheEntity(
    @PrimaryKey val cacheKey: String,
    val payloadJson: String,
    val updatedAt: Long,
)

@Dao
interface ApiCacheDao {
    @Query("SELECT * FROM api_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): ApiCacheEntity?

    @Upsert
    suspend fun upsert(entry: ApiCacheEntity)

    @Query("DELETE FROM api_cache WHERE cacheKey = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM api_cache WHERE updatedAt < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)

    @Query("DELETE FROM api_cache")
    suspend fun clearAll()
}

data class SearchHistoryItem(
    val normalizedQuery: String,
    val query: String,
    val updatedAt: Long,
)

interface SearchHistoryStore {
    fun observeRecent(limit: Int = MAX_HISTORY): Flow<List<SearchHistoryItem>>
    suspend fun saveQuery(rawQuery: String)
    suspend fun removeQuery(normalizedQuery: String)
    suspend fun clearAll()

    companion object {
        const val MAX_HISTORY = 12
    }
}

class RoomSearchHistoryStore(
    private val dao: SearchHistoryDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : SearchHistoryStore {

    override fun observeRecent(limit: Int): Flow<List<SearchHistoryItem>> =
        dao.observeRecent(limit).map { rows ->
            rows.map { SearchHistoryItem(it.normalizedQuery, it.query, it.updatedAt) }
        }

    override suspend fun saveQuery(rawQuery: String) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return
        val normalized = trimmed.lowercase()
        dao.upsert(
            SearchHistoryEntity(
                normalizedQuery = normalized,
                query = trimmed,
                updatedAt = clock(),
            ),
        )
        dao.trimToLimit(SearchHistoryStore.MAX_HISTORY)
    }

    override suspend fun removeQuery(normalizedQuery: String) {
        dao.deleteByNormalizedQuery(normalizedQuery)
    }

    override suspend fun clearAll() {
        dao.clearAll()
    }
}

interface PersistentCacheStore {
    suspend fun get(key: String, maxAgeMs: Long): String?
    suspend fun put(key: String, payloadJson: String)
    suspend fun remove(key: String)
    suspend fun clearAll() = Unit
}

class RoomPersistentCacheStore(
    private val dao: ApiCacheDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : PersistentCacheStore {

    override suspend fun get(key: String, maxAgeMs: Long): String? {
        val hit = dao.get(key) ?: return null
        return if (clock() - hit.updatedAt <= maxAgeMs) {
            hit.payloadJson
        } else {
            dao.delete(key)
            null
        }
    }

    override suspend fun put(key: String, payloadJson: String) {
        dao.upsert(
            ApiCacheEntity(
                cacheKey = key,
                payloadJson = payloadJson,
                updatedAt = clock(),
            ),
        )
    }

    override suspend fun remove(key: String) {
        dao.delete(key)
    }

    override suspend fun clearAll() {
        dao.clearAll()
    }
}
