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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
}

@Serializable
data class DownloadSubtitleSidecar(
    val filePath: String,
    val fileUriString: String,
    val language: String,
    val label: String,
)

data class DownloadRecord(
    val downloadId: String,
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val episodeTitle: String? = null,
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<DownloadSubtitleSidecar> = emptyList(),
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progressPercent: Int = 0,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
    val isAnime: Boolean = false,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val downloadId: String,
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String?,
    val streamUrl: String,
    val headersJson: String,
    val subtitlesJson: String,
    val status: String,
    val progressPercent: Int,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val errorMessage: String?,
    val isAnime: Boolean,
    val anilistId: Int?,
    val malId: Int?,
    val createdAt: Long,
    val updatedAt: Long,
)

private val downloadJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

fun DownloadEntity.toDomain(): DownloadRecord {
    val parsedHeaders = runCatching {
        downloadJson.decodeFromString<Map<String, String>>(headersJson)
    }.getOrDefault(emptyMap())
    val parsedSubs = runCatching {
        downloadJson.decodeFromString<List<DownloadSubtitleSidecar>>(subtitlesJson)
    }.getOrDefault(emptyList())
    val parsedStatus = DownloadStatus.entries.firstOrNull { it.name == status }
        ?: DownloadStatus.QUEUED

    return DownloadRecord(
        downloadId = downloadId,
        mediaType = mediaType,
        tmdbId = tmdbId,
        title = title,
        posterPath = posterPath,
        backdropPath = backdropPath,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        streamUrl = streamUrl,
        headers = parsedHeaders,
        subtitles = parsedSubs,
        status = parsedStatus,
        progressPercent = progressPercent,
        bytesDownloaded = bytesDownloaded,
        totalBytes = totalBytes,
        errorMessage = errorMessage,
        isAnime = isAnime,
        anilistId = anilistId,
        malId = malId,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}

fun DownloadRecord.toEntity(): DownloadEntity = DownloadEntity(
    downloadId = downloadId,
    mediaType = mediaType,
    tmdbId = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    episodeTitle = episodeTitle,
    streamUrl = streamUrl,
    headersJson = downloadJson.encodeToString(headers),
    subtitlesJson = downloadJson.encodeToString(subtitles),
    status = status.name,
    progressPercent = progressPercent,
    bytesDownloaded = bytesDownloaded,
    totalBytes = totalBytes,
    errorMessage = errorMessage,
    isAnime = isAnime,
    anilistId = anilistId,
    malId = malId,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE downloadId = :downloadId LIMIT 1")
    suspend fun getById(downloadId: String): DownloadEntity?

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    @Query(
        "UPDATE downloads SET status = :status, progressPercent = :progressPercent, " +
            "bytesDownloaded = :bytesDownloaded, totalBytes = :totalBytes, " +
            "errorMessage = :errorMessage, updatedAt = :updatedAt WHERE downloadId = :downloadId",
    )
    suspend fun updateProgress(
        downloadId: String,
        status: String,
        progressPercent: Int,
        bytesDownloaded: Long,
        totalBytes: Long,
        errorMessage: String?,
        updatedAt: Long,
    )

    @Query("UPDATE downloads SET subtitlesJson = :subtitlesJson, updatedAt = :updatedAt WHERE downloadId = :downloadId")
    suspend fun updateSubtitles(
        downloadId: String,
        subtitlesJson: String,
        updatedAt: Long,
    )

    @Query("DELETE FROM downloads WHERE downloadId = :downloadId")
    suspend fun deleteById(downloadId: String)

    @Query("DELETE FROM downloads")
    suspend fun deleteAll()
}

interface DownloadStore {
    fun observeAll(): Flow<List<DownloadRecord>>
    suspend fun getById(downloadId: String): DownloadRecord?
    suspend fun upsert(record: DownloadRecord)
    suspend fun updateProgress(
        downloadId: String,
        status: DownloadStatus,
        progressPercent: Int,
        bytesDownloaded: Long,
        totalBytes: Long,
        errorMessage: String? = null,
    )
    suspend fun updateSubtitles(
        downloadId: String,
        subtitles: List<DownloadSubtitleSidecar>,
    )
    suspend fun deleteById(downloadId: String)
    suspend fun deleteAll()
}

class RoomDownloadStore(
    private val dao: DownloadDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : DownloadStore {

    override fun observeAll(): Flow<List<DownloadRecord>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getById(downloadId: String): DownloadRecord? =
        dao.getById(downloadId)?.toDomain()

    override suspend fun upsert(record: DownloadRecord) {
        val now = clock()
        val created = if (record.createdAt > 0L) record.createdAt else now
        val updated = if (record.updatedAt > 0L) record.updatedAt else now
        dao.upsert(record.copy(createdAt = created, updatedAt = updated).toEntity())
    }

    override suspend fun updateProgress(
        downloadId: String,
        status: DownloadStatus,
        progressPercent: Int,
        bytesDownloaded: Long,
        totalBytes: Long,
        errorMessage: String?,
    ) {
        dao.updateProgress(
            downloadId = downloadId,
            status = status.name,
            progressPercent = progressPercent.coerceIn(0, 100),
            bytesDownloaded = bytesDownloaded.coerceAtLeast(0L),
            totalBytes = totalBytes.coerceAtLeast(0L),
            errorMessage = errorMessage,
            updatedAt = clock(),
        )
    }

    override suspend fun updateSubtitles(
        downloadId: String,
        subtitles: List<DownloadSubtitleSidecar>,
    ) {
        dao.updateSubtitles(
            downloadId = downloadId,
            subtitlesJson = downloadJson.encodeToString(subtitles),
            updatedAt = clock(),
        )
    }

    override suspend fun deleteById(downloadId: String) {
        dao.deleteById(downloadId)
    }

    override suspend fun deleteAll() {
        dao.deleteAll()
    }
}

class InMemoryDownloadStore(
    private val clock: () -> Long = System::currentTimeMillis,
) : DownloadStore {
    private val mutex = Mutex()
    private val items = MutableStateFlow<Map<String, DownloadRecord>>(emptyMap())

    override fun observeAll(): Flow<List<DownloadRecord>> =
        items.map { map -> map.values.sortedByDescending { it.createdAt } }

    override suspend fun getById(downloadId: String): DownloadRecord? =
        items.value[downloadId]

    override suspend fun upsert(record: DownloadRecord) {
        mutex.withLock {
            val now = clock()
            val normalized = record.copy(
                createdAt = if (record.createdAt > 0L) record.createdAt else now,
                updatedAt = if (record.updatedAt > 0L) record.updatedAt else now,
            )
            items.value = items.value + (normalized.downloadId to normalized)
        }
    }

    override suspend fun updateProgress(
        downloadId: String,
        status: DownloadStatus,
        progressPercent: Int,
        bytesDownloaded: Long,
        totalBytes: Long,
        errorMessage: String?,
    ) {
        mutex.withLock {
            val existing = items.value[downloadId] ?: return
            items.value = items.value + (
                downloadId to existing.copy(
                    status = status,
                    progressPercent = progressPercent.coerceIn(0, 100),
                    bytesDownloaded = bytesDownloaded.coerceAtLeast(0L),
                    totalBytes = totalBytes.coerceAtLeast(0L),
                    errorMessage = errorMessage,
                    updatedAt = clock(),
                )
            )
        }
    }

    override suspend fun updateSubtitles(
        downloadId: String,
        subtitles: List<DownloadSubtitleSidecar>,
    ) {
        mutex.withLock {
            val existing = items.value[downloadId] ?: return
            items.value = items.value + (
                downloadId to existing.copy(
                    subtitles = subtitles,
                    updatedAt = clock(),
                )
            )
        }
    }

    override suspend fun deleteById(downloadId: String) {
        mutex.withLock {
            items.value = items.value - downloadId
        }
    }

    override suspend fun deleteAll() {
        mutex.withLock {
            items.value = emptyMap()
        }
    }
}
