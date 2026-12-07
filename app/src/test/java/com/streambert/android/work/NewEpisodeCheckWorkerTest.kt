package com.streambert.android.work

import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.network.TmdbCollectionDetail
import com.streambert.android.core.network.TmdbCreditsResponse
import com.streambert.android.core.network.TmdbEpisodeGroupResponse
import com.streambert.android.core.network.TmdbExternalIdsResponse
import com.streambert.android.core.network.TmdbLastEpisodeToAir
import com.streambert.android.core.network.TmdbMediaItem
import com.streambert.android.core.network.TmdbMovieDetail
import com.streambert.android.core.network.TmdbSeasonDetail
import com.streambert.android.core.network.TmdbTvDetail
import com.streambert.android.core.network.TmdbVideo
import com.streambert.android.core.storage.InMemorySavedItemsStore
import com.streambert.android.core.storage.PersistentCacheStore
import com.streambert.android.core.storage.SavedItem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NewEpisodeCheckWorkerTest {

    private class FakeCacheStore : PersistentCacheStore {
        private val map = mutableMapOf<String, String>()
        override suspend fun get(key: String, maxAgeMs: Long): String? = map[key]
        override suspend fun put(key: String, payloadJson: String) {
            map[key] = payloadJson
        }
        override suspend fun remove(key: String) {
            map.remove(key)
        }
        override suspend fun clearAll() {
            map.clear()
        }
    }

    private class FakeTvTmdbApi : TmdbApi {
        val tvDetails = mutableMapOf<Int, TmdbTvDetail>()

        override suspend fun getTrendingMovies(): List<TmdbMediaItem> = emptyList()
        override suspend fun getTrendingTv(): List<TmdbMediaItem> = emptyList()
        override suspend fun getTopRatedMovies(): List<TmdbMediaItem> = emptyList()
        override suspend fun getTopRatedTv(): List<TmdbMediaItem> = emptyList()
        override suspend fun searchMulti(query: String): List<TmdbMediaItem> = emptyList()
        override suspend fun getMovieDetail(id: Int): TmdbMovieDetail = TmdbMovieDetail(id = id)
        override suspend fun getTvDetail(id: Int): TmdbTvDetail = tvDetails[id] ?: TmdbTvDetail(id = id)
        override suspend fun getTvSeason(tvId: Int, seasonNumber: Int): TmdbSeasonDetail = TmdbSeasonDetail()
        override suspend fun getCollection(collectionId: Int): TmdbCollectionDetail = TmdbCollectionDetail(id = collectionId)
        override suspend fun getCredits(mediaType: String, id: Int): TmdbCreditsResponse = TmdbCreditsResponse()
        override suspend fun getVideos(mediaType: String, id: Int): List<TmdbVideo> = emptyList()
        override suspend fun getEpisodeGroup(groupId: String): TmdbEpisodeGroupResponse = TmdbEpisodeGroupResponse()
        override suspend fun getExternalIds(mediaType: String, id: Int): TmdbExternalIdsResponse = TmdbExternalIdsResponse()
        override fun clearCache() = Unit
    }

    @Test
    fun `NewEpisodeChecker suppresses initial check and triggers only on new recent episode`() = runTest {
        val today = LocalDate.of(2026, 5, 10)
        val savedStore = InMemorySavedItemsStore()
        savedStore.save(
            SavedItem(itemKey = "tv:101", mediaType = "tv", tmdbId = 101, title = "Show A"),
        )
        savedStore.save(
            SavedItem(itemKey = "tv:102", mediaType = "tv", tmdbId = 102, title = "Show Old"),
        )
        savedStore.save(
            SavedItem(itemKey = "movie:201", mediaType = "movie", tmdbId = 201, title = "Movie Ignored"),
        )

        val api = FakeTvTmdbApi()
        api.tvDetails[101] = TmdbTvDetail(
            id = 101,
            name = "Show A",
            lastEpisodeToAir = TmdbLastEpisodeToAir(
                seasonNumber = 1,
                episodeNumber = 5,
                name = "Ep 5",
                airDate = "2026-05-03",
            ),
        )
        api.tvDetails[102] = TmdbTvDetail(
            id = 102,
            name = "Show Old",
            lastEpisodeToAir = TmdbLastEpisodeToAir(
                seasonNumber = 2,
                episodeNumber = 1,
                name = "Old Ep",
                airDate = "2026-04-01",
            ),
        )

        val cache = FakeCacheStore()
        val checker = NewEpisodeChecker(api, savedStore, cache, todayProvider = { today })

        // Pengecekan pertama -> hanya mengisi cache, tidak ada alert palsu
        val firstAlerts = checker.checkForNewEpisodes()
        assertTrue(firstAlerts.isEmpty())

        // Episode belum berubah -> tidak ada alert
        val secondAlerts = checker.checkForNewEpisodes()
        assertTrue(secondAlerts.isEmpty())

        // Show A rilis S1E6 2 hari lalu (masuk jendela 7 hari), Show Old rilis 20 hari lalu (di luar 7 hari)
        api.tvDetails[101] = TmdbTvDetail(
            id = 101,
            name = "Show A",
            lastEpisodeToAir = TmdbLastEpisodeToAir(
                seasonNumber = 1,
                episodeNumber = 6,
                name = "Finale",
                airDate = "2026-05-08",
            ),
        )
        api.tvDetails[102] = TmdbTvDetail(
            id = 102,
            name = "Show Old",
            lastEpisodeToAir = TmdbLastEpisodeToAir(
                seasonNumber = 2,
                episodeNumber = 2,
                name = "Old Ep 2",
                airDate = "2026-04-20",
            ),
        )

        val thirdAlerts = checker.checkForNewEpisodes()
        assertEquals(1, thirdAlerts.size)
        assertEquals(101, thirdAlerts.first().tmdbId)
        assertEquals("S1E6", thirdAlerts.first().episodeKey)
        assertEquals("Finale", thirdAlerts.first().episodeName)
    }

    @Test
    fun `ScheduledBackupPruner keeps newest backups up to keepCount and ignores unrelated files`() {
        val files = listOf(
            BackupFileMeta("u1", "streambert_backup_1000.json", 1000L),
            BackupFileMeta("u2", "streambert_backup_3000.json", 3000L),
            BackupFileMeta("u3", "streambert_backup_2000.json", 2000L),
            BackupFileMeta("u4", "streambert_backup_4000.json", 4000L),
            BackupFileMeta("u5", "notes.txt", 500L),
        )

        val toDelete = ScheduledBackupPruner.selectFilesToDelete(files, keepCount = 2)
        assertEquals(setOf("u1", "u3"), toDelete.map { it.uriOrId }.toSet())
    }
}
