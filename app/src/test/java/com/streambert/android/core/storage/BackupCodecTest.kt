package com.streambert.android.core.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private class FakePrefsStore : UserPreferencesStore {
        private val _appearance = MutableStateFlow(AppearanceSettings())
        private val _playback = MutableStateFlow(PlaybackSettings())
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
            _appearance.value = AppearanceSettings()
            _playback.value = PlaybackSettings()
        }
    }

    private class FakeSearchHistoryStore : SearchHistoryStore {
        private val items = MutableStateFlow<List<SearchHistoryItem>>(emptyList())
        override fun observeRecent(limit: Int): Flow<List<SearchHistoryItem>> = items
        override suspend fun saveQuery(rawQuery: String) {
            val trimmed = rawQuery.trim()
            if (trimmed.isEmpty()) return
            items.update { listOf(SearchHistoryItem(trimmed.lowercase(), trimmed, 1L)) + it }
        }
        override suspend fun removeQuery(normalizedQuery: String) {
            items.update { list -> list.filterNot { it.normalizedQuery == normalizedQuery } }
        }
        override suspend fun clearAll() {
            items.value = emptyList()
        }
    }

    @Test
    fun `BACKUP_KEYS matches desktop 35 allowlisted keys and strips secrets`() {
        assertEquals(35, BackupCodec.BACKUP_KEYS.size)
        assertTrue(BackupCodec.BACKUP_KEYS.contains("saved"))
        assertTrue(BackupCodec.BACKUP_KEYS.contains("episodeReleaseCache"))
        assertFalse(BackupCodec.BACKUP_KEYS.contains("apikey"))

        val encoded = BackupCodec.encodeBackup(
            dataMap = mapOf(
                "accentColor" to JsonPrimitive("blue"),
                "apikey" to JsonPrimitive("SECRET_SHOULD_BE_STRIPPED"),
                "subdlApiKey" to JsonPrimitive("SECRET_SUBDL"),
                "maliciousUnknownKey" to JsonPrimitive("nope"),
            ),
            exportedAtIso = "2026-05-01T10:00:00Z",
        )

        val root = Json.parseToJsonElement(encoded).jsonObject
        assertEquals("1", root["version"]?.jsonPrimitive?.content)
        val dataObj = root["data"]!!.jsonObject
        assertEquals("blue", dataObj["accentColor"]?.jsonPrimitive?.content)
        assertFalse(dataObj.containsKey("apikey"))
        assertFalse(dataObj.containsKey("subdlApiKey"))
        assertFalse(dataObj.containsKey("maliciousUnknownKey"))
    }

    @Test
    fun `decodeAndFilterBackup supports enveloped and flat JSON and rejects malformed text`() {
        val flatJson = """{"accentColor":"green","tmdbLang":"de-DE","apikey":"hidden"}"""
        val decoded = BackupCodec.decodeAndFilterBackup(flatJson).getOrThrow()
        assertEquals(2, decoded.size)
        assertFalse(decoded.containsKey("apikey"))

        val malformed = BackupCodec.decodeAndFilterBackup("[1, 2, 3]")
        assertTrue(malformed.isFailure)
    }

    @Test
    fun `DefaultBackupCoordinator full round trip exports and restores watchlist progress history and prefs`() = runTest {
        val savedStore = InMemorySavedItemsStore()
        val watchStore = InMemoryWatchDataStore()
        val searchStore = FakeSearchHistoryStore()
        val prefsStore = FakePrefsStore()

        savedStore.save(SavedItem("movie_550", "movie", 550, "Fight Club", voteAverage = 8.4))
        savedStore.save(SavedItem("tv_1396", "tv", 1396, "Breaking Bad", voteAverage = 9.5))
        savedStore.reorder(listOf("tv_1396", "movie_550"))

        watchStore.saveProgress(
            WatchProgressItem(
                progressKey = "tv_1396_s2e3",
                mediaType = "tv",
                tmdbId = 1396,
                title = "Breaking Bad",
                seasonNumber = 2,
                episodeNumber = 3,
                positionMs = 120_000L,
                durationMs = 2_400_000L,
                progressPercent = 5,
            ),
        )
        watchStore.markWatched("movie_550", "movie", 550, 1, 1)
        watchStore.recordHistory(
            WatchHistoryItem(
                itemKey = "tv_1396",
                mediaType = "tv",
                tmdbId = 1396,
                title = "Breaking Bad",
                lastSeasonNumber = 2,
                lastEpisodeNumber = 3,
                lastProgressKey = "tv_1396_s2e3",
            ),
        )
        searchStore.saveQuery("Andor")
        searchStore.saveQuery("Severance")

        prefsStore.setAccent("purple")
        prefsStore.setTmdbLanguage("id-ID")
        prefsStore.setCompactMode(true)
        prefsStore.setDefaultSourceId("vidfast")
        prefsStore.setDefaultDubMode("dub")
        prefsStore.setAgeLimit(13)
        prefsStore.setRatingCountry("DE")
        prefsStore.setNotifyNewEpisode(false)

        val coordinator = DefaultBackupCoordinator(
            savedItemsStore = savedStore,
            watchDataStore = watchStore,
            searchHistoryStore = searchStore,
            preferencesStore = prefsStore,
            clock = { 99_999L },
        )

        val jsonPayload = coordinator.exportBackupJson()

        // Reset target stores completely before import
        val targetSaved = InMemorySavedItemsStore()
        val targetWatch = InMemoryWatchDataStore()
        val targetSearch = FakeSearchHistoryStore()
        val targetPrefs = FakePrefsStore()
        val targetCoordinator = DefaultBackupCoordinator(
            savedItemsStore = targetSaved,
            watchDataStore = targetWatch,
            searchHistoryStore = targetSearch,
            preferencesStore = targetPrefs,
            clock = { 100_000L },
        )

        val importResult = targetCoordinator.importBackupJson(jsonPayload)
        assertTrue(importResult.isSuccess)
        assertTrue(importResult.getOrThrow() > 10)

        assertEquals(listOf("tv_1396", "movie_550"), targetSaved.getAll().map { it.itemKey })
        assertTrue(targetWatch.isWatched("movie_550"))
        assertEquals(120_000L, targetWatch.getProgress("tv_1396_s2e3")?.positionMs)
        assertEquals(listOf("tv_1396"), targetWatch.getAllHistory().map { it.itemKey })

        val appearance = targetPrefs.appearance.first()
        val playback = targetPrefs.playbackSettings.first()
        assertEquals("purple", appearance.accentId)
        assertEquals("id-ID", appearance.tmdbLanguage)
        assertTrue(appearance.compactMode)
        assertEquals("vidfast", playback.defaultSourceId)
        assertEquals("dub", playback.defaultDubMode)
        assertEquals(13, playback.ageLimit)
        assertEquals("DE", playback.ratingCountry)
        assertFalse(playback.notifyNewEpisode)
    }
}
