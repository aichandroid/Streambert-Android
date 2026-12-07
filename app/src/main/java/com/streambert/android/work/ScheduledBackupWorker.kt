package com.streambert.android.work

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.streambert.android.StreambertApp
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

data class BackupFileMeta(
    val uriOrId: String,
    val name: String,
    val lastModifiedMs: Long,
)

object ScheduledBackupPruner {
    const val FILE_PREFIX = "streambert_backup_"
    const val FILE_SUFFIX = ".json"

    fun buildFileName(timestampMs: Long): String = "${FILE_PREFIX}${timestampMs}$FILE_SUFFIX"

    fun selectFilesToDelete(
        files: List<BackupFileMeta>,
        keepCount: Int,
    ): List<BackupFileMeta> {
        val safeKeep = keepCount.coerceAtLeast(1)
        val matching = files
            .filter { it.name.startsWith(FILE_PREFIX) && it.name.endsWith(FILE_SUFFIX) }
            .sortedWith(
                compareByDescending<BackupFileMeta> { it.lastModifiedMs }
                    .thenByDescending { it.name },
            )
        return if (matching.size > safeKeep) {
            matching.drop(safeKeep)
        } else {
            emptyList()
        }
    }
}

interface BackgroundWorkScheduler {
    fun syncScheduledBackup(enabled: Boolean, frequency: String)
    fun syncNewEpisodeChecks(enabled: Boolean)
}

class AndroidWorkScheduler(
    context: Context,
) : BackgroundWorkScheduler {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    override fun syncScheduledBackup(enabled: Boolean, frequency: String) {
        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_BACKUP_WORK)
            return
        }
        val intervalDays = when (frequency.lowercase()) {
            "daily" -> 1L
            "monthly" -> 30L
            else -> 7L
        }
        val request = PeriodicWorkRequestBuilder<ScheduledBackupWorker>(intervalDays, TimeUnit.DAYS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_BACKUP_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    override fun syncNewEpisodeChecks(enabled: Boolean) {
        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_EPISODE_WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<NewEpisodeCheckWorker>(12L, TimeUnit.HOURS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_EPISODE_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    private companion object {
        const val UNIQUE_BACKUP_WORK = "streambert_scheduled_backup"
        const val UNIQUE_EPISODE_WORK = "streambert_new_episode_check"
    }
}

class ScheduledBackupWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as StreambertApp).appContainer
        val settings = container.userPreferencesRepository.playbackSettings.first()
        if (!settings.scheduledBackupEnabled || settings.scheduledBackupFolderUri.isBlank()) {
            return Result.success()
        }

        val folderDoc = runCatching {
            DocumentFile.fromTreeUri(applicationContext, Uri.parse(settings.scheduledBackupFolderUri))
        }.getOrNull() ?: return Result.retry()

        if (!folderDoc.isDirectory || !folderDoc.canWrite()) {
            return Result.failure()
        }

        val jsonText = container.backupRepository.exportBackupJson()
        val fileName = ScheduledBackupPruner.buildFileName(System.currentTimeMillis())
        val created = folderDoc.createFile("application/json", fileName) ?: return Result.retry()

        val written = runCatching {
            applicationContext.contentResolver.openOutputStream(created.uri)?.use { stream ->
                stream.write(jsonText.toByteArray(Charsets.UTF_8))
                true
            } ?: false
        }.getOrDefault(false)

        if (!written) return Result.retry()

        val existingDocs = folderDoc.listFiles().mapNotNull { doc ->
            val name = doc.name ?: return@mapNotNull null
            BackupFileMeta(
                uriOrId = doc.uri.toString(),
                name = name,
                lastModifiedMs = doc.lastModified(),
            )
        }
        val toDeleteUris = ScheduledBackupPruner.selectFilesToDelete(
            files = existingDocs,
            keepCount = settings.scheduledBackupKeepCount,
        ).map { it.uriOrId }.toSet()

        folderDoc.listFiles().forEach { doc ->
            if (doc.uri.toString() in toDeleteUris) {
                runCatching { doc.delete() }
            }
        }

        return Result.success()
    }
}
