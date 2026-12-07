package com.streambert.android.core.network

import com.streambert.android.core.storage.PersistentCacheStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgeRatingTest {

    private class FakePersistentCache : PersistentCacheStore {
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

    private class StubTmdbApi : TmdbApi {
        var movieReleaseCalls = 0
        var tvRatingsCalls = 0
        var movieResponse = TmdbMovieReleaseDatesResponse()
        var tvResponse = TmdbTvContentRatingsResponse()

        override suspend fun getTrendingMovies(): List<TmdbMediaItem> = emptyList()
        override suspend fun getTrendingTv(): List<TmdbMediaItem> = emptyList()
        override suspend fun getTopRatedMovies(): List<TmdbMediaItem> = emptyList()
        override suspend fun getTopRatedTv(): List<TmdbMediaItem> = emptyList()
        override suspend fun searchMulti(query: String): List<TmdbMediaItem> = emptyList()
        override suspend fun getMovieDetail(id: Int): TmdbMovieDetail = TmdbMovieDetail(id = id)
        override suspend fun getTvDetail(id: Int): TmdbTvDetail = TmdbTvDetail(id = id)
        override suspend fun getTvSeason(tvId: Int, seasonNumber: Int): TmdbSeasonDetail = TmdbSeasonDetail()
        override suspend fun getCollection(collectionId: Int): TmdbCollectionDetail = TmdbCollectionDetail(id = collectionId)
        override suspend fun getCredits(mediaType: String, id: Int): TmdbCreditsResponse = TmdbCreditsResponse()
        override suspend fun getVideos(mediaType: String, id: Int): List<TmdbVideo> = emptyList()
        override suspend fun getEpisodeGroup(groupId: String): TmdbEpisodeGroupResponse = TmdbEpisodeGroupResponse()
        override suspend fun getExternalIds(mediaType: String, id: Int): TmdbExternalIdsResponse = TmdbExternalIdsResponse()
        override fun clearCache() = Unit

        override suspend fun getMovieReleaseDates(id: Int): TmdbMovieReleaseDatesResponse {
            movieReleaseCalls++
            return movieResponse
        }

        override suspend fun getTvContentRatings(id: Int): TmdbTvContentRatingsResponse {
            tvRatingsCalls++
            return tvResponse
        }
    }

    @Test
    fun `catalog contains all 9 expected certification countries`() {
        val codes = AgeRatingCatalog.RATING_COUNTRIES.map { it.code }.toSet()
        assertEquals(9, codes.size)
        assertEquals(setOf("US", "DE", "GB", "FR", "AU", "NZ", "BR", "CA", "JP"), codes)
    }

    @Test
    fun `certToMinAge maps country certifications accurately`() {
        assertEquals(13, AgeRatingCatalog.certToMinAge("PG-13", "US"))
        assertEquals(18, AgeRatingCatalog.certToMinAge("TV-MA", "US"))
        assertEquals(12, AgeRatingCatalog.certToMinAge("fsk12", "DE"))
        assertEquals(16, AgeRatingCatalog.certToMinAge("ab 16", "DE"))
        assertEquals(12, AgeRatingCatalog.certToMinAge("12A", "GB"))
        assertEquals(15, AgeRatingCatalog.certToMinAge("R-15", "JP"))
        assertEquals(14, AgeRatingCatalog.certToMinAge("14", "BR"))
        assertNull(AgeRatingCatalog.certToMinAge("", "US"))
    }

    @Test
    fun `isAgeRestricted enforces boundary strictly`() {
        assertFalse(AgeRatingCatalog.isAgeRestricted(contentMinAge = 18, ageLimitSetting = null))
        assertFalse(AgeRatingCatalog.isAgeRestricted(contentMinAge = null, ageLimitSetting = 13))
        assertFalse(AgeRatingCatalog.isAgeRestricted(contentMinAge = 13, ageLimitSetting = 13))
        assertTrue(AgeRatingCatalog.isAgeRestricted(contentMinAge = 16, ageLimitSetting = 13))
    }

    @Test
    fun `DefaultAgeRatingRepository prefers theatrical release fallback to US and caches results`() = runTest {
        val cache = FakePersistentCache()
        val api = StubTmdbApi().apply {
            movieResponse = TmdbMovieReleaseDatesResponse(
                results = listOf(
                    TmdbMovieReleaseDateCountry(
                        isoCountry = "DE",
                        releaseDates = listOf(
                            TmdbReleaseDateEntry(certification = "FSK 12", type = 4),
                            TmdbReleaseDateEntry(certification = "FSK 16", type = 3),
                        ),
                    ),
                    TmdbMovieReleaseDateCountry(
                        isoCountry = "US",
                        releaseDates = listOf(
                            TmdbReleaseDateEntry(certification = "R", type = 3),
                        ),
                    ),
                ),
            )
            tvResponse = TmdbTvContentRatingsResponse(
                results = listOf(
                    TmdbTvRatingEntry(isoCountry = "US", rating = "TV-MA"),
                ),
            )
        }

        val repo = DefaultAgeRatingRepository(api, cache)

        val deMovie = repo.getRating("movie", 550, "DE")
        assertEquals("FSK 16", deMovie.certification)
        assertEquals(16, deMovie.minAge)

        // Hit kedua harus dari cache, tanpa memanggil API lagi
        val deMovieCached = repo.getRating("movie", 550, "DE")
        assertEquals(deMovie, deMovieCached)
        assertEquals(1, api.movieReleaseCalls)

        // Negara target ("FR") tidak ada -> fallback ke "US"
        val frTv = repo.getRating("tv", 1396, "FR")
        assertEquals("TV-MA", frTv.certification)
        assertEquals(18, frTv.minAge)
        assertEquals(1, api.tvRatingsCalls)
    }
}
