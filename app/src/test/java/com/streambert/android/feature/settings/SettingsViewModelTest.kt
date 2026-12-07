package com.streambert.android.feature.settings

import com.streambert.android.core.storage.AniSkipMode
import com.streambert.android.core.storage.AppearanceSettings
import com.streambert.android.core.storage.BackupCoordinator
import com.streambert.android.core.storage.InMemorySavedItemsStore
import com.streambert.android.core.storage.InMemoryWatchDataStore
import com.streambert.android.core.storage.PersistentCacheStore
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.core.storage.SavedItem
import com.streambert.android.core.storage.SearchHistoryItem
import com.streambert.android.core.storage.SearchHistoryStore
import com.streambert.android.core.storage.SecureKeyStore
import com.streambert.android.core.storage.SecureKeys
import com.streambert.android.core.storage.UserPreferencesStore
import com.streambert.android.core.storage.WatchHistoryItem
import com.streambert.android.feature.player.adblock.BlockStatsTracker
import com.streambert.android.feature.setup.TmdbAuthResult
import com.streambert.android.feature.setup.TmdbTokenValidator
import com.streambert.android.work.BackgroundWorkScheduler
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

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

    private class FakeKeyStore : SecureKeyStore {
        val map = mutableMapOf<String, String>()
        override suspend fun get(key: String): String? = map[key]
        override suspend fun set(key: String, value: String?) {
            if (value.isNullOrBlank()) map.remove(key) else map[key] = value
        }
        override suspend fun remove(key: String) {
            map.remove(key)
        }
    }

    private class FakePrefsStore : UserPreferencesStore {
        private val _appearance = MutableStateFlow(AppearanceSettings())
        private val _playback = MutableStateFlow(PlaybackSettings())
        var resetCalled = false
        override val appearance: Flow<AppearanceSettings> = _appearance
        override val playbackSettings: Flow<PlaybackSettings> = _playback
        override suspend fun setTheme(themeId: String) { _appearance.update { it.copy(themeId = themeId) } }
        override suspend fun setAccent(accentId: String) { _appearance.update { it.copy(accentId = accentId) } }
        override suspend fun setTmdbLanguage(lang: String) { _appearance.update { it.copy(tmdbLanguage = lang) } }
        override suspend fun setCompactMode(enabled: Boolean) { _appearance.update { it.copy(compactMode = enabled) } }
        override suspend fun setFontScale(scale: Float) { _appearance.update { it.copy(fontScale = scale) } }
        override suspend fun setReduceAnimations(enabled: Boolean) { _appearance.update { it.copy(reduceAnimations = enabled) } }
        override suspend fun setAppLanguage(langCode: String) { _appearance.update { it.copy(appLanguage = langCode) } }
        override suspend fun setWatchedThreshold(seconds: Int) { _playback.update { it.copy(watchedThresholdSeconds = seconds) } }
        override suspend fun setAutoplayNextEnabled(enabled: Boolean) { _playback.update { it.copy(autoplayNextEnabled = enabled) } }
        override suspend fun setAutoplayCountdownSeconds(seconds: Int) { _playback.update { it.copy(autoplayCountdownSeconds = seconds) } }
        override suspend fun setAniSkipMode(mode: AniSkipMode) { _playback.update { it.copy(aniSkipMode = mode) } }
        override suspend fun setInvidiousBaseUrl(url: String) { _playback.update { it.copy(invidiousBaseUrl = url) } }
        override suspend fun setPreferredSubtitleLang(lang: String) { _playback.update { it.copy(preferredSubtitleLang = lang) } }
        override suspend fun setDefaultSourceId(sourceId: String) { _playback.update { it.copy(defaultSourceId = sourceId) } }
        override suspend fun setDefaultDubMode(dubMode: String) { _playback.update { it.copy(defaultDubMode = dubMode) } }
        override suspend fun setAgeLimit(limit: Int?) { _playback.update { it.copy(ageLimit = limit) } }
        override suspend fun setRatingCountry(countryCode: String) { _playback.update { it.copy(ratingCountry = countryCode) } }
        override suspend fun setHomeLayout(order: List<String>, visible: Map<String, Boolean>) {
            _playback.update { it.copy(homeRowOrder = order, homeRowVisible = visible) }
        }
        override suspend fun setNotifyDownloadComplete(enabled: Boolean) { _playback.update { it.copy(notifyDownloadComplete = enabled) } }
        override suspend fun setNotifyNewEpisode(enabled: Boolean) { _playback.update { it.copy(notifyNewEpisode = enabled) } }
        override suspend fun setScheduledBackupConfig(enabled: Boolean, frequency: String, keepCount: Int, folderUri: String) {
            _playback.update {
                it.copy(
                    scheduledBackupEnabled = enabled,
                    scheduledBackupFrequency = frequency,
                    scheduledBackupKeepCount = keepCount,
                    scheduledBackupFolderUri = folderUri,
                )
            }
        }
        override suspend fun setLocalMediaFolderUri(uri: String) { _playback.update { it.copy(localMediaFolderUri = uri) } }
        override suspend fun resetAllPreferences() {
            resetCalled = true
            _appearance.value = AppearanceSettings()
            _playback.value = PlaybackSettings()
        }
    }

    private class FakeCacheStore : PersistentCacheStore {
        var clearCalls = 0
        override suspend fun get(key: String, maxAgeMs: Long): String? = null
        override suspend fun put(key: String, payloadJson: String) = Unit
        override suspend fun remove(key: String) = Unit
        override suspend fun clearAll() { clearCalls++ }
    }

    private class FakeWorkScheduler : BackgroundWorkScheduler {
        val backupSyncs = mutableListOf<Pair<Boolean, String>>()
        val episodeSyncs = mutableListOf<Boolean>()
        override fun syncScheduledBackup(enabled: Boolean, frequency: String) {
            backupSyncs.add(enabled to frequency)
        }
        override fun syncNewEpisodeChecks(enabled: Boolean) {
            episodeSyncs.add(enabled)
        }
    }

    private class FakeSearchHistoryStore : SearchHistoryStore {
        val items = MutableStateFlow(listOf(SearchHistoryItem("dune", "Dune", 10L)))
        override fun observeRecent(limit: Int): Flow<List<SearchHistoryItem>> = items
        override suspend fun saveQuery(rawQuery: String) = Unit
        override suspend fun removeQuery(normalizedQuery: String) = Unit
        override suspend fun clearAll() { items.value = emptyList() }
    }

    @Test
    fun `API keys TMDB language UI locale workers clearCache and resetApp behave as expected`() = runTest(testDispatcher) {
        val prefs = FakePrefsStore()
        val keyStore = FakeKeyStore().apply {
            map[SecureKeys.TMDB_API_KEY] = "old-token"
        }
        var validatorResult: TmdbAuthResult = TmdbAuthResult.Valid
        val validator = object : TmdbTokenValidator {
            override suspend fun validate(token: String): TmdbAuthResult = validatorResult
        }
        val cacheStore = FakeCacheStore()
        val statsTracker = BlockStatsTracker()
        val scheduler = FakeWorkScheduler()
        val watchStore = InMemoryWatchDataStore().apply {
            recordHistory(WatchHistoryItem("movie:1", "movie", 1, "Movie", lastProgressKey = "movie:1"))
        }
        val savedStore = InMemorySavedItemsStore().apply {
            save(SavedItem("movie:1", "movie", 1, "Movie"))
        }
        val searchStore = FakeSearchHistoryStore()
        val appliedLocales = mutableListOf<String>()
        var diskCacheClears = 0
        var webViewClears = 0

        val backupCoord = object : BackupCoordinator {
            override suspend fun exportBackupJson(): String = """{"version":1,"data":{}}"""
            override suspend fun importBackupJson(rawJson: String): Result<Int> = Result.success(2)
        }

        val vm = SettingsViewModel(
            preferencesStore = prefs,
            secureKeyStore = keyStore,
            tmdbValidator = validator,
            persistentCacheStore = cacheStore,
            blockStatsTracker = statsTracker,
            backupCoordinator = backupCoord,
            workScheduler = scheduler,
            watchDataStore = watchStore,
            savedItemsStore = savedStore,
            searchHistoryStore = searchStore,
            onApplyAppLocale = { appliedLocales.add(it) },
            onClearDiskCaches = { diskCacheClears++ },
            onClearWebViewStorage = { webViewClears++ },
        )
        advanceUntilIdle()

        // Invalid TMDB token leaves existing stored key untouched
        validatorResult = TmdbAuthResult.InvalidToken
        vm.onTmdbKeyChanged("bad-token")
        vm.saveAndVerifyTmdbKey()
        advanceUntilIdle()
        assertEquals("old-token", keyStore.map[SecureKeys.TMDB_API_KEY])
        assertNotNull(vm.uiState.value.errorMessage)

        // Valid TMDB token & subtitle keys save cleanly
        validatorResult = TmdbAuthResult.Valid
        vm.onTmdbKeyChanged("fresh-token")
        vm.saveAndVerifyTmdbKey()
        vm.onSubdlKeyChanged("subdl-123")
        vm.onWyzieKeyChanged("wyzie-456")
        vm.saveSubtitleKeys()
        advanceUntilIdle()
        assertEquals("fresh-token", keyStore.map[SecureKeys.TMDB_API_KEY])
        assertEquals("subdl-123", keyStore.map[SecureKeys.SUBDL_API_KEY])
        assertEquals("wyzie-456", keyStore.map[SecureKeys.WYZIE_API_KEY])

        // Changing TMDB language clears persistent metadata cache
        vm.setTmdbLanguage("id-ID")
        advanceUntilIdle()
        assertEquals("id-ID", vm.uiState.value.appearance.tmdbLanguage)
        assertEquals(1, cacheStore.clearCalls)

        // Changing app language triggers AppCompat locale callback and normalizes unsupported "de" to "en"
        vm.setAppLanguage("id")
        advanceUntilIdle()
        assertEquals("id", vm.uiState.value.appearance.appLanguage)

        vm.setAppLanguage("de")
        advanceUntilIdle()
        assertEquals("en", vm.uiState.value.appearance.appLanguage)
        assertEquals(listOf("id", "en"), appliedLocales)

        // Background workers sync on setting changes
        vm.setNotifyNewEpisode(false)
        vm.updateScheduledBackup(enabled = true, frequency = "daily", keepCount = 7, folderUri = "content://tree/bk")
        advanceUntilIdle()
        assertEquals(listOf(false), scheduler.episodeSyncs)
        assertEquals(listOf(true to "daily"), scheduler.backupSyncs)

        // Clear Cache wipes DB cache + disk + WebView
        vm.clearCache()
        advanceUntilIdle()
        assertEquals(2, cacheStore.clearCalls)
        assertEquals(1, diskCacheClears)
        assertEquals(1, webViewClears)

        // Reset App wipes secrets, history, watchlist, prefs, and triggers appResetCompleted
        vm.resetApp()
        advanceUntilIdle()
        assertNull(keyStore.map[SecureKeys.TMDB_API_KEY])
        assertNull(keyStore.map[SecureKeys.SUBDL_API_KEY])
        assertTrue(savedStore.getAll().isEmpty())
        assertTrue(watchStore.getAllHistory().isEmpty())
        assertTrue(searchStore.items.value.isEmpty())
        assertTrue(prefs.resetCalled)
        assertTrue(vm.uiState.value.appResetCompleted)
        vm.consumeAppResetCompleted()
        assertFalse(vm.uiState.value.appResetCompleted)
    }
}
