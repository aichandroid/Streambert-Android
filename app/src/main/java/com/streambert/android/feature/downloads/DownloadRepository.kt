package com.streambert.android.feature.downloads

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.streambert.android.core.storage.DownloadRecord
import com.streambert.android.core.storage.DownloadStatus
import com.streambert.android.core.storage.DownloadStore
import com.streambert.android.core.storage.DownloadSubtitleSidecar
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.subtitles.DownloadedSubtitleFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.net.URI

data class EnqueueDownloadRequest(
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
    val subtitles: List<SubtitleTrack> = emptyList(),
    val isAnime: Boolean = false,
    val anilistId: Int? = null,
    val malId: Int? = null,
)

interface MediaDownloadEngine {
    fun enqueue(downloadId: String, streamUrl: String, headers: Map<String, String>)
    fun pause(downloadId: String)
    fun resume(downloadId: String)
    fun remove(downloadId: String)
    fun removeAll()
    fun calculateCacheBytes(): Long
}

@OptIn(UnstableApi::class)
class Media3DownloadEngine(
    context: Context,
    private val holder: DownloadManagerHolder,
) : MediaDownloadEngine {
    private val appContext = context.applicationContext

    override fun enqueue(downloadId: String, streamUrl: String, headers: Map<String, String>) {
        holder.registerHeaders(streamUrl, headers)
        val builder = DownloadRequest.Builder(downloadId, Uri.parse(streamUrl))
        if (streamUrl.contains(".m3u8", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        DownloadService.sendAddDownload(
            appContext,
            StreambertDownloadService::class.java,
            builder.build(),
            /* foreground = */ false,
        )
    }

    override fun pause(downloadId: String) {
        DownloadService.sendSetStopReason(
            appContext,
            StreambertDownloadService::class.java,
            downloadId,
            STOP_REASON_PAUSED,
            /* foreground = */ false,
        )
    }

    override fun resume(downloadId: String) {
        DownloadService.sendSetStopReason(
            appContext,
            StreambertDownloadService::class.java,
            downloadId,
            Download.STOP_REASON_NONE,
            /* foreground = */ false,
        )
    }

    override fun remove(downloadId: String) {
        DownloadService.sendRemoveDownload(
            appContext,
            StreambertDownloadService::class.java,
            downloadId,
            /* foreground = */ false,
        )
    }

    override fun removeAll() {
        DownloadService.sendRemoveAllDownloads(
            appContext,
            StreambertDownloadService::class.java,
            /* foreground = */ false,
        )
    }

    override fun calculateCacheBytes(): Long = holder.calculateCacheSizeBytes()

    private companion object {
        const val STOP_REASON_PAUSED = 1
    }
}

/**
 * Mengelola antrean unduhan Media3, penyimpanan sidecar subtitle lokal,
 * penghapusan satuan/semua, serta perhitungan total ruang penyimpanan terpakai.
 */
class DownloadRepository(
    private val downloadStore: DownloadStore,
    private val engine: MediaDownloadEngine,
    private val sidecarDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    fun observeAll(): Flow<List<DownloadRecord>> = downloadStore.observeAll()

    suspend fun getById(downloadId: String): DownloadRecord? = downloadStore.getById(downloadId)

    suspend fun enqueueDownload(request: EnqueueDownloadRequest): Result<DownloadRecord> {
        if (request.streamUrl.toHttpUrlOrNull() == null) {
            return Result.failure(IllegalArgumentException("URL stream tidak valid untuk diunduh."))
        }
        val downloadId = buildDownloadId(
            mediaType = request.mediaType,
            tmdbId = request.tmdbId,
            seasonNumber = request.seasonNumber,
            episodeNumber = request.episodeNumber,
        )

        val sidecars = copySubtitleSidecars(downloadId, request.subtitles)
        val now = clock()
        val record = DownloadRecord(
            downloadId = downloadId,
            mediaType = request.mediaType,
            tmdbId = request.tmdbId,
            title = request.title,
            posterPath = request.posterPath,
            backdropPath = request.backdropPath,
            seasonNumber = request.seasonNumber,
            episodeNumber = request.episodeNumber,
            episodeTitle = request.episodeTitle,
            streamUrl = request.streamUrl,
            headers = request.headers.filterKeys { !it.equals("Cookie", ignoreCase = true) },
            subtitles = sidecars,
            status = DownloadStatus.QUEUED,
            progressPercent = 0,
            createdAt = now,
            updatedAt = now,
            isAnime = request.isAnime,
            anilistId = request.anilistId,
            malId = request.malId,
        )

        downloadStore.upsert(record)
        engine.enqueue(downloadId, request.streamUrl, record.headers)
        return Result.success(record)
    }

    suspend fun pauseDownload(downloadId: String) {
        val existing = downloadStore.getById(downloadId) ?: return
        engine.pause(downloadId)
        downloadStore.updateProgress(
            downloadId = downloadId,
            status = DownloadStatus.PAUSED,
            progressPercent = existing.progressPercent,
            bytesDownloaded = existing.bytesDownloaded,
            totalBytes = existing.totalBytes,
        )
    }

    suspend fun resumeDownload(downloadId: String) {
        val existing = downloadStore.getById(downloadId) ?: return
        engine.resume(downloadId)
        downloadStore.updateProgress(
            downloadId = downloadId,
            status = DownloadStatus.QUEUED,
            progressPercent = existing.progressPercent,
            bytesDownloaded = existing.bytesDownloaded,
            totalBytes = existing.totalBytes,
        )
    }

    suspend fun deleteDownload(downloadId: String) {
        val existing = downloadStore.getById(downloadId)
        engine.remove(downloadId)
        withContext(ioDispatcher) {
            existing?.subtitles?.forEach { sidecar ->
                runCatching { File(sidecar.filePath).delete() }
            }
            sidecarDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.startsWith("${downloadId}_")) {
                    runCatching { file.delete() }
                }
            }
        }
        downloadStore.deleteById(downloadId)
    }

    suspend fun deleteAllDownloads() {
        engine.removeAll()
        withContext(ioDispatcher) {
            if (sidecarDir.exists()) {
                sidecarDir.listFiles()?.forEach { file ->
                    if (file.isFile) runCatching { file.delete() }
                }
            }
        }
        downloadStore.deleteAll()
    }

    suspend fun attachSidecarSubtitle(
        downloadId: String,
        downloaded: DownloadedSubtitleFile,
    ): Result<DownloadSubtitleSidecar> {
        val existing = downloadStore.getById(downloadId)
            ?: return Result.failure(IllegalStateException("Data unduhan tidak ditemukan."))

        return withContext(ioDispatcher) {
            runCatching {
                sidecarDir.mkdirs()
                val sourceFile = File(URI(downloaded.fileUriString))
                if (!sourceFile.exists()) error("File subtitle sumber tidak ditemukan.")
                val ext = downloaded.fileName.substringAfterLast('.', "srt").ifBlank { "srt" }
                val destFile = File(sidecarDir, "${downloadId}_${clock()}_${downloaded.language}.$ext")
                sourceFile.copyTo(destFile, overwrite = true)

                val sidecar = DownloadSubtitleSidecar(
                    filePath = destFile.absolutePath,
                    fileUriString = destFile.toURI().toString(),
                    language = downloaded.language,
                    label = downloaded.label,
                )
                val updatedList = (existing.subtitles + sidecar).distinctBy { it.filePath }
                downloadStore.updateSubtitles(downloadId, updatedList)
                sidecar
            }
        }
    }

    fun getTotalStorageBytes(): Long {
        val sidecarBytes = if (sidecarDir.exists()) {
            sidecarDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        } else {
            0L
        }
        return engine.calculateCacheBytes() + sidecarBytes
    }

    private suspend fun copySubtitleSidecars(
        downloadId: String,
        subtitles: List<SubtitleTrack>,
    ): List<DownloadSubtitleSidecar> = withContext(ioDispatcher) {
        if (subtitles.isEmpty()) return@withContext emptyList()
        sidecarDir.mkdirs()
        val copied = mutableListOf<DownloadSubtitleSidecar>()
        subtitles.forEachIndexed { idx, track ->
            if (!track.url.startsWith("file:", ignoreCase = true)) return@forEachIndexed
            runCatching {
                val src = File(URI(track.url))
                if (src.exists()) {
                    val ext = src.extension.ifBlank { "srt" }
                    val dest = File(sidecarDir, "${downloadId}_init_${idx}_${track.lang}.$ext")
                    src.copyTo(dest, overwrite = true)
                    copied.add(
                        DownloadSubtitleSidecar(
                            filePath = dest.absolutePath,
                            fileUriString = dest.toURI().toString(),
                            language = track.lang,
                            label = track.label ?: track.lang.uppercase(),
                        ),
                    )
                }
            }
        }
        copied
    }

    companion object {
        fun buildDownloadId(
            mediaType: String,
            tmdbId: Int,
            seasonNumber: Int,
            episodeNumber: Int,
        ): String {
            return if (mediaType == "movie") {
                "dl_movie_$tmdbId"
            } else {
                "dl_tv_${tmdbId}_s${seasonNumber}e${episodeNumber}"
            }
        }
    }
}
