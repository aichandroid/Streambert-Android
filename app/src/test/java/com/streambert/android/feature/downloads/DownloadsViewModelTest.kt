package com.streambert.android.feature.downloads

import com.streambert.android.core.storage.AniSkipMode
import com.streambert.android.core.storage.AppearanceSettings
import com.streambert.android.core.storage.DownloadRecord
import com.streambert.android.core.storage.DownloadStatus
import com.streambert.android.core.storage.InMemoryDownloadStore
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.core.storage.UserPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = object : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(testDispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeEngine(var cacheBytes: Long = 5_000L) : MediaDownloadEngine {
        val removed = mutableListOf<String>()
        var removeAllCalls = 0
        override fun enqueue(downloadId: String, streamUrl: String, headers: Map<String, String>) = Unit
        override fun pause(downloadId: String) = Unit
        override fun resume(downloadId: String) = Unit
        override fun remove(downloadId: String) {
            removed.add(downloadId)
        }
        override fun removeAll() {
            removeAllCalls++
        }
        override fun calculateCacheBytes(): Long = cacheBytes
    }

    private class FakeScanner(
        var result: List<LocalVideoFile> = emptyList(),
    ) : LocalMediaScanner {
        val scannedUris = mutableListOf<String>()
        override suspend fun scanTreeUri(treeUriString: String): List<LocalVideoFile> {
            scannedUris.add(treeUriString)
            return result
        }
    }

    private class FakePreferencesStore : UserPreferencesStore {
        private val _appearance = MutableStateFlow(AppearanceSettings())
        private val _playback = MutableStateFlow(PlaybackSettings())
        override val appearance: Flow<AppearanceSettings> = _appearance
        override val playbackSettings: Flow<PlaybackSettings> = _playback
        override suspend fun setTheme(themeId: String) = Unit
        override suspend fun setAccent(accentId: String) = Unit
        override suspend fun setTmdbLanguage(lang: String) = Unit
        override suspend fun setCompactMode(enabled: Boolean) = Unit
        override suspend fun setFontScale(scale: Float) = Unit
        override suspend fun setReduceAnimations(enabled: Boolean) = Unit
        override suspend fun setAppLanguage(langCode: String) = Unit
        override suspend fun setWatchedThreshold(seconds: Int) = Unit
        override suspend fun setAutoplayNextEnabled(enabled: Boolean) = Unit
        override suspend fun setAutoplayCountdownSeconds(seconds: Int) = Unit
        override suspend fun setAniSkipMode(mode: AniSkipMode) = Unit
        override suspend fun setInvidiousBaseUrl(url: String) = Unit
        override suspend fun setPreferredSubtitleLang(lang: String) = Unit
        override suspend fun setDefaultSourceId(sourceId: String) = Unit
        override suspend fun setDefaultDubMode(dubMode: String) = Unit
        override suspend fun setAgeLimit(limit: Int?) = Unit
        override suspend fun setRatingCountry(countryCode: String) = Unit
        override suspend fun setHomeLayout(order: List<String>, visible: Map<String, Boolean>) = Unit
        override suspend fun setNotifyDownloadComplete(enabled: Boolean) = Unit
        override suspend fun setNotifyNewEpisode(enabled: Boolean) = Unit
        override suspend fun setScheduledBackupConfig(enabled: Boolean, frequency: String, keepCount: Int, folderUri: String) = Unit
        override suspend fun setLocalMediaFolderUri(uri: String) {
            _playback.update { it.copy(localMediaFolderUri = uri) }
        }
        override suspend fun resetAllPreferences() = Unit
    }

    @Test
    fun `search sort delete and deleteAll update visibleDownloads and storage`() = runTest(testDispatcher) {
        val store = InMemoryDownloadStore()
        store.upsert(
            DownloadRecord(
                downloadId = "dl_tv_1_s1e1",
                mediaType = "tv",
                tmdbId = 1,
                title = "Alpha Series",
                streamUrl = "https://cdn.example.com/a.m3u8",
                status = DownloadStatus.COMPLETED,
                bytesDownloaded = 100L,
                totalBytes = 100L,
                createdAt = 1000L,
            ),
        )
        store.upsert(
            DownloadRecord(
                downloadId = "dl_movie_2",
                mediaType = "movie",
                tmdbId = 2,
                title = "Zulu Movie",
                streamUrl = "https://cdn.example.com/z.mp4",
                status = DownloadStatus.COMPLETED,
                bytesDownloaded = 900L,
                totalBytes = 900L,
                createdAt = 2000L,
            ),
        )
        val engine = FakeEngine(cacheBytes = 10_000L)
        val repo = DownloadRepository(store, engine, tempFolder.newFolder("vm_sidecars"), ioDispatcher = testDispatcher)
        val scanner = FakeScanner()
        val prefs = FakePreferencesStore()

        val vm = DownloadsViewModel(repo, scanner, subtitleRepository = null, preferencesStore = prefs)
        advanceUntilIdle()

        // Default sort DATE: newest first
        assertEquals(listOf("dl_movie_2", "dl_tv_1_s1e1"), vm.uiState.value.visibleDownloads.map { it.downloadId })
        assertEquals(10_000L, vm.uiState.value.totalStorageBytes)

        // Sort NAME ascending
        vm.setSortMode(DownloadSortMode.NAME)
        assertEquals(listOf("dl_tv_1_s1e1", "dl_movie_2"), vm.uiState.value.visibleDownloads.map { it.downloadId })

        // Sort TYPE puts movie before tv
        vm.setSortMode(DownloadSortMode.TYPE)
        assertEquals(listOf("dl_movie_2", "dl_tv_1_s1e1"), vm.uiState.value.visibleDownloads.map { it.downloadId })

        // Search query filters results
        vm.setSearchQuery("alpha")
        assertEquals(listOf("dl_tv_1_s1e1"), vm.uiState.value.visibleDownloads.map { it.downloadId })
        vm.setSearchQuery("")

        // Delete one
        engine.cacheBytes = 2_000L
        vm.deleteDownload("dl_tv_1_s1e1")
        advanceUntilIdle()
        assertEquals(listOf("dl_movie_2"), vm.uiState.value.visibleDownloads.map { it.downloadId })
        assertEquals(2_000L, vm.uiState.value.totalStorageBytes)

        // Delete all
        engine.cacheBytes = 0L
        vm.deleteAllDownloads()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.visibleDownloads.isEmpty())
        assertEquals(0L, vm.uiState.value.totalStorageBytes)
        assertEquals(1, engine.removeAllCalls)
    }

    @Test
    fun `scanLocalFolder scans SAF URI updates visibleLocalFiles and persists URI`() = runTest(testDispatcher) {
        val store = InMemoryDownloadStore()
        val repo = DownloadRepository(store, FakeEngine(), tempFolder.newFolder("vm_local"), ioDispatcher = testDispatcher)
        val scanner = FakeScanner(
            result = listOf(
                LocalVideoFile("content://doc/1", "Inception.mkv", 2_000_000L, 5_400_000L, 100L),
                LocalVideoFile("content://doc/2", "Dune.mp4", 3_000_000L, 6_000_000L, 200L),
            ),
        )
        val prefs = FakePreferencesStore()
        val vm = DownloadsViewModel(repo, scanner, preferencesStore = prefs)
        advanceUntilIdle()

        vm.scanLocalFolder("content://tree/movies", persistUri = true)
        advanceUntilIdle()

        assertEquals(listOf("content://tree/movies"), scanner.scannedUris)
        assertEquals(2, vm.uiState.value.visibleLocalFiles.size)

        vm.setSortMode(DownloadSortMode.SIZE)
        assertEquals("Dune.mp4", vm.uiState.value.visibleLocalFiles.first().displayName)

        vm.setSearchQuery("incep")
        assertEquals(listOf("Inception.mkv"), vm.uiState.value.visibleLocalFiles.map { it.displayName })
    }

    @Test
    fun `LocalMediaFileFilter helpers validate video extensions and format metadata`() {
        assertTrue(LocalMediaFileFilter.isSupportedVideoFileName("episode_01.MKV"))
        assertTrue(LocalMediaFileFilter.isSupportedVideoFileName("movie.mp4"))
        assertFalse(LocalMediaFileFilter.isSupportedVideoFileName("subtitles.srt"))
        assertFalse(LocalMediaFileFilter.isSupportedVideoFileName(null))
        assertEquals("1.5 MB", LocalMediaFileFilter.formatByteCount(1_572_864L))
        assertEquals("01:05", LocalMediaFileFilter.formatDurationMs(65_000L))
        assertEquals("1:01:05", LocalMediaFileFilter.formatDurationMs(3_665_000L))
    }
}
