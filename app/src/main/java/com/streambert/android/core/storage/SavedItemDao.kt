package com.streambert.android.core.storage

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SavedItem(
    val itemKey: String,
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseYear: String? = null,
    val voteAverage: Double = 0.0,
    val isAnime: Boolean = false,
    val sortOrder: Int = 0,
    val addedAt: Long = 0L,
)

@Entity(tableName = "saved_items")
data class SavedItemEntity(
    @PrimaryKey val itemKey: String,
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseYear: String?,
    val voteAverage: Double,
    val isAnime: Boolean,
    val sortOrder: Int,
    val addedAt: Long,
)

fun SavedItemEntity.toDomain(): SavedItem = SavedItem(
    itemKey = itemKey,
    mediaType = mediaType,
    tmdbId = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    releaseYear = releaseYear,
    voteAverage = voteAverage,
    isAnime = isAnime,
    sortOrder = sortOrder,
    addedAt = addedAt,
)

fun SavedItem.toEntity(): SavedItemEntity = SavedItemEntity(
    itemKey = itemKey,
    mediaType = mediaType,
    tmdbId = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    releaseYear = releaseYear,
    voteAverage = voteAverage,
    isAnime = isAnime,
    sortOrder = sortOrder,
    addedAt = addedAt,
)

@Dao
interface SavedItemDao {
    @Query("SELECT * FROM saved_items ORDER BY sortOrder ASC, addedAt DESC")
    fun observeAll(): Flow<List<SavedItemEntity>>

    @Query("SELECT * FROM saved_items ORDER BY sortOrder ASC, addedAt DESC")
    suspend fun getAll(): List<SavedItemEntity>

    @Query("SELECT MAX(sortOrder) FROM saved_items")
    suspend fun getMaxSortOrder(): Int?

    @Query("SELECT EXISTS(SELECT 1 FROM saved_items WHERE itemKey = :itemKey)")
    suspend fun exists(itemKey: String): Boolean

    @Upsert
    suspend fun upsert(entity: SavedItemEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SavedItemEntity>)

    @Query("DELETE FROM saved_items WHERE itemKey = :itemKey")
    suspend fun deleteByKey(itemKey: String)

    @Query("DELETE FROM saved_items")
    suspend fun clearAll()
}

interface SavedItemsStore {
    fun observeAll(): Flow<List<SavedItem>>
    fun observeKeys(): Flow<Set<String>>
    suspend fun getAll(): List<SavedItem>
    suspend fun isSaved(itemKey: String): Boolean
    suspend fun save(item: SavedItem)
    suspend fun remove(itemKey: String)
    suspend fun toggle(item: SavedItem): Boolean
    suspend fun reorder(orderedKeys: List<String>)
    suspend fun replaceAll(items: List<SavedItem>)
    suspend fun clearAll()
}

class RoomSavedItemsStore(
    private val dao: SavedItemDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : SavedItemsStore {

    override fun observeAll(): Flow<List<SavedItem>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeKeys(): Flow<Set<String>> =
        dao.observeAll().map { rows -> rows.map { it.itemKey }.toSet() }

    override suspend fun getAll(): List<SavedItem> =
        dao.getAll().map { it.toDomain() }

    override suspend fun isSaved(itemKey: String): Boolean =
        dao.exists(itemKey)

    override suspend fun save(item: SavedItem) {
        val existing = dao.getAll().firstOrNull { it.itemKey == item.itemKey }
        val nextOrder = existing?.sortOrder ?: ((dao.getMaxSortOrder() ?: -1) + 1)
        val added = existing?.addedAt ?: (if (item.addedAt > 0L) item.addedAt else clock())
        dao.upsert(item.copy(sortOrder = nextOrder, addedAt = added).toEntity())
    }

    override suspend fun remove(itemKey: String) {
        dao.deleteByKey(itemKey)
    }

    override suspend fun toggle(item: SavedItem): Boolean {
        return if (dao.exists(item.itemKey)) {
            dao.deleteByKey(item.itemKey)
            false
        } else {
            save(item)
            true
        }
    }

    override suspend fun reorder(orderedKeys: List<String>) {
        val current = dao.getAll().associateBy { it.itemKey }.toMutableMap()
        val updated = mutableListOf<SavedItemEntity>()
        orderedKeys.forEachIndexed { idx, key ->
            current.remove(key)?.let { entity ->
                updated.add(entity.copy(sortOrder = idx))
            }
        }
        var trailing = updated.size
        current.values.sortedBy { it.sortOrder }.forEach { entity ->
            updated.add(entity.copy(sortOrder = trailing++))
        }
        if (updated.isNotEmpty()) {
            dao.upsertAll(updated)
        }
    }

    override suspend fun replaceAll(items: List<SavedItem>) {
        dao.clearAll()
        if (items.isNotEmpty()) {
            dao.upsertAll(
                items.mapIndexed { index, item ->
                    item.copy(
                        sortOrder = index,
                        addedAt = if (item.addedAt > 0L) item.addedAt else clock(),
                    ).toEntity()
                },
            )
        }
    }

    override suspend fun clearAll() {
        dao.clearAll()
    }
}

class InMemorySavedItemsStore(
    private val clock: () -> Long = System::currentTimeMillis,
) : SavedItemsStore {
    private val mutex = Mutex()
    private val items = MutableStateFlow<Map<String, SavedItem>>(emptyMap())

    override fun observeAll(): Flow<List<SavedItem>> =
        items.map { map ->
            map.values.sortedWith(compareBy<SavedItem> { it.sortOrder }.thenByDescending { it.addedAt })
        }

    override fun observeKeys(): Flow<Set<String>> =
        items.map { it.keys }

    override suspend fun getAll(): List<SavedItem> =
        items.value.values.sortedWith(compareBy<SavedItem> { it.sortOrder }.thenByDescending { it.addedAt })

    override suspend fun isSaved(itemKey: String): Boolean =
        items.value.containsKey(itemKey)

    override suspend fun save(item: SavedItem) {
        mutex.withLock {
            val existing = items.value[item.itemKey]
            val nextOrder = existing?.sortOrder ?: ((items.value.values.maxOfOrNull { it.sortOrder } ?: -1) + 1)
            val added = existing?.addedAt ?: (if (item.addedAt > 0L) item.addedAt else clock())
            items.value = items.value + (item.itemKey to item.copy(sortOrder = nextOrder, addedAt = added))
        }
    }

    override suspend fun remove(itemKey: String) {
        mutex.withLock {
            items.value = items.value - itemKey
        }
    }

    override suspend fun toggle(item: SavedItem): Boolean {
        val alreadySaved = isSaved(item.itemKey)
        return if (alreadySaved) {
            remove(item.itemKey)
            false
        } else {
            save(item)
            true
        }
    }

    override suspend fun reorder(orderedKeys: List<String>) {
        mutex.withLock {
            val current = items.value.toMutableMap()
            val updated = linkedMapOf<String, SavedItem>()
            orderedKeys.forEachIndexed { idx, key ->
                current.remove(key)?.let { updated[key] = it.copy(sortOrder = idx) }
            }
            var trailing = updated.size
            current.values.sortedBy { it.sortOrder }.forEach {
                updated[it.itemKey] = it.copy(sortOrder = trailing++)
            }
            items.value = updated
        }
    }

    override suspend fun replaceAll(items: List<SavedItem>) {
        mutex.withLock {
            val now = clock()
            this.items.value = items.mapIndexed { index, item ->
                item.itemKey to item.copy(
                    sortOrder = index,
                    addedAt = if (item.addedAt > 0L) item.addedAt else now,
                )
            }.toMap()
        }
    }

    override suspend fun clearAll() {
        mutex.withLock {
            items.value = emptyMap()
        }
    }
}
