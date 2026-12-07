package com.streambert.android.feature.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.feature.player.source.HiAnimeScraper
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class DownloadManagerHolder(
    context: Context,
    okHttpClient: OkHttpClient,
) {
    private val appContext = context.applicationContext

    val downloadCacheDir: File = File(appContext.filesDir, "media3_downloads").apply { mkdirs() }
    val sidecarSubtitleDir: File = File(appContext.filesDir, "download_subtitles").apply { mkdirs() }

    private val urlHeaders = ConcurrentHashMap<String, Map<String, String>>()
    private val hostHeaders = ConcurrentHashMap<String, Map<String, String>>()

    private val databaseProvider: DatabaseProvider = StandaloneDatabaseProvider(appContext)
    val downloadCache: Cache = SimpleCache(downloadCacheDir, NoOpCacheEvictor(), databaseProvider)

    private val rawHttpFactory = OkHttpDataSource.Factory(okHttpClient)
        .setUserAgent(HiAnimeScraper.USER_AGENT)

    val headerAwareHttpFactory: HttpDataSource.Factory = object : HttpDataSource.Factory {
        private val defaultProps = HashMap<String, String>()

        override fun createDataSource(): HttpDataSource {
            val delegate = rawHttpFactory.createDataSource()
            defaultProps.forEach { (k, v) -> delegate.setRequestProperty(k, v) }
            return HeaderInjectingHttpDataSource(delegate)
        }

        override fun setDefaultRequestProperties(defaultRequestProperties: MutableMap<String, String>): HttpDataSource.Factory {
            defaultProps.clear()
            defaultProps.putAll(defaultRequestProperties)
            return this
        }
    }

    val offlineReadDataSourceFactory: DataSource.Factory = CacheDataSource.Factory()
        .setCache(downloadCache)
        .setUpstreamDataSourceFactory(DefaultDataSource.Factory(appContext, headerAwareHttpFactory))
        .setCacheWriteDataSinkFactory(null)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    val downloadManager: DownloadManager by lazy {
        ensureNotificationChannel()
        DownloadManager(
            appContext,
            databaseProvider,
            downloadCache,
            headerAwareHttpFactory,
            Executors.newFixedThreadPool(3),
        ).apply {
            maxParallelDownloads = 2
        }
    }

    val notificationHelper: DownloadNotificationHelper by lazy {
        ensureNotificationChannel()
        DownloadNotificationHelper(appContext, PROGRESS_CHANNEL_ID)
    }

    fun registerHeaders(streamUrl: String, headers: Map<String, String>) {
        if (headers.isEmpty()) return
        val clean = headers.filterKeys { !it.equals("Cookie", ignoreCase = true) }
        if (clean.isEmpty()) return
        urlHeaders[streamUrl] = clean
        streamUrl.toHttpUrlOrNull()?.host?.lowercase()?.let { host ->
            hostHeaders[host] = clean
        }
    }

    fun resolveHeadersForUrl(url: String): Map<String, String> {
        urlHeaders[url]?.let { return it }
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return emptyMap()
        return hostHeaders[host].orEmpty()
    }

    fun calculateCacheSizeBytes(): Long = directorySizeBytes(downloadCacheDir)

    fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val strings = AppLanguageHolder.strings
        if (manager.getNotificationChannel(PROGRESS_CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    PROGRESS_CHANNEL_ID,
                    strings.downloadChannelName,
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = strings.downloadChannelDesc
                },
            )
        }
        if (manager.getNotificationChannel(COMPLETION_CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    COMPLETION_CHANNEL_ID,
                    strings.alertsChannelName,
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = strings.alertsChannelDesc
                },
            )
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) {
                total += file.length()
            }
        }
        return total
    }

    private inner class HeaderInjectingHttpDataSource(
        private val delegate: HttpDataSource,
    ) : HttpDataSource {
        override fun addTransferListener(transferListener: TransferListener) {
            delegate.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val headers = resolveHeadersForUrl(dataSpec.uri.toString())
            headers.forEach { (key, value) ->
                delegate.setRequestProperty(key, value)
            }
            return delegate.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate.read(buffer, offset, length)

        override fun getUri(): Uri? = delegate.uri

        override fun getResponseHeaders(): MutableMap<String, MutableList<String>> =
            delegate.responseHeaders

        override fun close() = delegate.close()

        override fun setRequestProperty(name: String, value: String) =
            delegate.setRequestProperty(name, value)

        override fun clearRequestProperty(name: String) =
            delegate.clearRequestProperty(name)

        override fun clearAllRequestProperties() =
            delegate.clearAllRequestProperties()

        override fun getResponseCode(): Int = delegate.responseCode
    }

    companion object {
        const val PROGRESS_CHANNEL_ID = "streambert_downloads"
        const val COMPLETION_CHANNEL_ID = "streambert_alerts"
        const val FOREGROUND_NOTIFICATION_ID = 4101
    }
}
