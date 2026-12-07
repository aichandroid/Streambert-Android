package com.streambert.android.feature.library

import com.streambert.android.core.network.AgeRatingProvider
import com.streambert.android.core.network.ContentAgeRating
import com.streambert.android.core.storage.AniSkipMode
import com.streambert.android.core.storage.AppearanceSettings
import com.streambert.android.core.storage.InMemorySavedItemsStore
import com.streambert.android.core.storage.InMemoryWatchDataStore
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.core.storage.SavedItem
import com.streambert.android.core.storage.UserPreferencesStore
import com.streambert.android.core.storage.WatchHistoryItem
import com.streambert.android.core.storage.WatchProgressItem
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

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

    private class FakePreferencesStore(
        initialAgeLimit: Int? = 13,
    ) : UserPreferencesStore {
        private val _appearance = MutableStateFlow(AppearanceSettings())
        private val _playback = MutableStateFlow(PlaybackSettings(ageLimit = initialAgeLimit, ratingCountry = "US"))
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
        override suspend fun setAgeLimit(limit: Int?) {
            _playback.update { it.copy(ageLimit = limit) }
        }
        override suspend fun setRatingCountry(countryCode: String) = Unit
        override suspend fun setHomeLayout(order: List<String>, visible: Map<String, Boolean>) = Unit
        override suspend fun setNotifyDownloadComplete(enabled: Boolean) = Unit
        override suspend fun setNotifyNewEpisode(enabled: Boolean) = Unit
        override suspend fun setScheduledBackupConfig(enabled: Boolean, frequency: String, keepCount: Int, folderUri: String) = Unit
        override suspend fun setLocalMediaFolderUri(uri: String) = Unit
        override suspend fun resetAllPreferences() = Unit
    }

    @Test
    fun `watchlist sorting reordering and history removal reflect immediately`() = runTest(testDispatcher) {
        val savedStore = InMemorySavedItemsStore()
        savedStore.save(
            SavedItem(itemKey = "movie_1", mediaType = "movie", tmdbId = 1, title = "Charlie", voteAverage = 7.2, addedAt = 100L),
        )
        savedStore.save(
            SavedItem(itemKey = "tv_2", mediaType = "tv", tmdbId = 2, title = "Alpha", voteAverage = 9.1, addedAt = 300L),
        )
        savedStore.save(
            SavedItem(itemKey = "movie_3", mediaType = "movie", tmdbId = 3, title = "Bravo", voteAverage = 8.4, addedAt = 200L),
        )

        val watchStore = InMemoryWatchDataStore()
        watchStore.saveProgress(
            WatchProgressItem(
                progressKey = "movie_1",
                mediaType = "movie",
                tmdbId = 1,
                title = "Charlie",
                positionMs = 15_000L,
                durationMs = 100_000L,
                progressPercent = 15,
            ),
        )
        watchStore.recordHistory(
            WatchHistoryItem(
                itemKey = "movie_1",
                mediaType = "movie",
                tmdbId = 1,
                title = "Charlie",
                lastProgressKey = "movie_1",
            ),
        )
        watchStore.recordHistory(
            WatchHistoryItem(
                itemKey = "tv_2",
                mediaType = "tv",
                tmdbId = 2,
                title = "Alpha",
                lastProgressKey = "tv_2_s1e1",
            ),
        )

        val ratingProvider = object : AgeRatingProvider {
            override suspend fun getRating(mediaType: String, tmdbId: Int, countryCode: String): ContentAgeRating {
                return when (tmdbId) {
                    1 -> ContentAgeRating("R", 17)
                    2 -> ContentAgeRating("PG", 7)
                    else -> ContentAgeRating("PG-13", 13)
                }
            }
        }
        val prefs = FakePreferencesStore(initialAgeLimit = 13)

        val vm = LibraryViewModel(savedStore, watchStore, ratingProvider, prefs)
        advanceUntilIdle()

        // Default MANUAL order: movie_1, tv_2, movie_3
        assertEquals(listOf("movie_1", "tv_2", "movie_3"), vm.uiState.value.watchlist.map { it.itemKey })
        // Age limit 13 marks movie_1 (17) as restricted, leaving tv_2 (7) & movie_3 (13) unrestricted
        assertEquals(setOf("movie_1"), vm.uiState.value.restrictedKeys)

        // Sorting checks
        vm.setSortMode(WatchlistSortMode.TITLE)
        assertEquals(listOf("tv_2", "movie_3", "movie_1"), vm.uiState.value.watchlist.map { it.itemKey })

        vm.setSortMode(WatchlistSortMode.RATING)
        assertEquals(listOf("tv_2", "movie_3", "movie_1"), vm.uiState.value.watchlist.map { it.itemKey })

        vm.setSortMode(WatchlistSortMode.DATE)
        assertEquals(listOf("tv_2", "movie_3", "movie_1"), vm.uiState.value.watchlist.map { it.itemKey })

        // Reorder manual item
        vm.setSortMode(WatchlistSortMode.MANUAL)
        vm.moveWatchlistItem("tv_2", moveUp = true)
        advanceUntilIdle()
        assertEquals(listOf("tv_2", "movie_1", "movie_3"), vm.uiState.value.watchlist.map { it.itemKey })

        // Remove watchlist & history
        vm.removeWatchlistItem("movie_3")
        vm.removeHistoryItem("movie_1")
        advanceUntilIdle()
        assertEquals(listOf("tv_2", "movie_1"), vm.uiState.value.watchlist.map { it.itemKey })
        assertEquals(listOf("tv_2"), vm.uiState.value.history.map { it.itemKey })

        vm.clearHistory()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.history.isEmpty())

        // Clearing age limit removes restrictedKeys
        prefs.setAgeLimit(null)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.restrictedKeys.isEmpty())
    }
}
