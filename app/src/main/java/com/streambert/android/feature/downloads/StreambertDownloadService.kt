package com.streambert.android.feature.downloads

import android.Manifest
import android.app.Notification
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.streambert.android.R
import com.streambert.android.StreambertApp
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.storage.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
class StreambertDownloadService : DownloadService(
    DownloadManagerHolder.FOREGROUND_NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    DownloadManagerHolder.PROGRESS_CHANNEL_ID,
    R.string.download_channel_name,
    R.string.download_channel_description,
) {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var progressSyncJob: Job? = null

    private val dmListener = object : DownloadManager.Listener {
        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?,
        ) {
            serviceScope.launch {
                syncOne(download)
                if (download.state == Download.STATE_COMPLETED) {
                    maybeNotifyCompleted(download.request.id)
                }
            }
            ensureProgressSyncRunning(downloadManager)
        }

        override fun onDownloadRemoved(
            downloadManager: DownloadManager,
            download: Download,
        ) {
            serviceScope.launch {
                appContainer().downloadStore.deleteById(download.request.id)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val holder = appContainer().downloadManagerHolder
        holder.ensureNotificationChannel()
        holder.downloadManager.addListener(dmListener)
        ensureProgressSyncRunning(holder.downloadManager)
    }

    override fun onDestroy() {
        progressSyncJob?.cancel()
        runCatching {
            appContainer().downloadManagerHolder.downloadManager.removeListener(dmListener)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun getDownloadManager(): DownloadManager =
        appContainer().downloadManagerHolder.downloadManager

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int,
    ): Notification {
        return appContainer().downloadManagerHolder.notificationHelper.buildProgressNotification(
            this,
            android.R.drawable.stat_sys_download,
            null,
            null,
            downloads,
            notMetRequirements,
        )
    }

    private fun ensureProgressSyncRunning(dm: DownloadManager) {
        if (progressSyncJob?.isActive == true) return
        progressSyncJob = serviceScope.launch {
            while (isActive) {
                val active = dm.currentDownloads
                if (active.isEmpty()) break
                active.forEach { dl -> syncOne(dl) }
                delay(1_000L)
            }
        }
    }

    private suspend fun syncOne(download: Download) {
        val status = when (download.state) {
            Download.STATE_QUEUED -> DownloadStatus.QUEUED
            Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> DownloadStatus.DOWNLOADING
            Download.STATE_STOPPED -> DownloadStatus.PAUSED
            Download.STATE_COMPLETED -> DownloadStatus.COMPLETED
            Download.STATE_FAILED -> DownloadStatus.FAILED
            Download.STATE_REMOVING -> DownloadStatus.PAUSED
            else -> DownloadStatus.QUEUED
        }
        val pct = if (download.state == Download.STATE_COMPLETED) {
            100
        } else {
            download.percentDownloaded.takeIf { it >= 0f }?.roundToInt()?.coerceIn(0, 100) ?: 0
        }
        val total = download.contentLength.takeIf { it > 0L } ?: 0L
        val err = if (download.state == Download.STATE_FAILED) {
            AppLanguageHolder.strings.downloadFailedCode(download.failureReason)
        } else {
            null
        }
        appContainer().downloadStore.updateProgress(
            downloadId = download.request.id,
            status = status,
            progressPercent = pct,
            bytesDownloaded = download.bytesDownloaded.coerceAtLeast(0L),
            totalBytes = total,
            errorMessage = err,
        )
    }

    private suspend fun maybeNotifyCompleted(downloadId: String) {
        val container = appContainer()
        val settings = container.userPreferencesRepository.playbackSettings.first()
        if (!settings.notifyDownloadComplete) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val record = container.downloadStore.getById(downloadId) ?: return
        val label = if (record.mediaType == "tv") {
            AppLanguageHolder.strings.downloadNotifEpisode(
                record.title,
                record.seasonNumber,
                record.episodeNumber,
            )
        } else {
            record.title
        }
        val notification = NotificationCompat.Builder(this, DownloadManagerHolder.COMPLETION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(AppLanguageHolder.strings.downloadCompleteTitle)
            .setContentText(label)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(this).notify(downloadId.hashCode(), notification)
        }
    }

    private fun appContainer() = (application as StreambertApp).appContainer
}
