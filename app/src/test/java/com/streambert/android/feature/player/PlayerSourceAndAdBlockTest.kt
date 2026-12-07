package com.streambert.android.feature.player

import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.network.TmdbCollectionDetail
import com.streambert.android.core.network.TmdbCreditsResponse
import com.streambert.android.core.network.TmdbEpisodeGroupResponse
import com.streambert.android.core.network.TmdbExternalIdsResponse
import com.streambert.android.core.network.TmdbMediaItem
import com.streambert.android.core.network.TmdbMovieDetail
import com.streambert.android.core.network.TmdbSeasonDetail
import com.streambert.android.core.network.TmdbTvDetail
import com.streambert.android.core.network.TmdbVideo
import com.streambert.android.feature.player.adblock.AdBlockRegistry
import com.streambert.android.feature.player.adblock.BlockStatsTracker
import com.streambert.android.feature.player.source.DefaultExternalIdResolver
import com.streambert.android.feature.player.source.PlayerSourceRegistry
import com.streambert.android.feature.player.source.SourceIdType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlayerSourceAndAdBlockTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun buildsUrlsCorrectlyAcrossAllTenSources() {
        assertEquals(10, PlayerSourceRegistry.SOURCES.size)

        assertEquals(
            "https://vsembed.su/embed/movie/550?autoplay=1&ds_lang=en",
            PlayerSourceRegistry.buildSourceUrl("vidsrc", "movie", "550", subtitleLang = "en"),
        )
        assertEquals(
            "https://vidfast.vc/tv/1396/1/2?autoPlay=true&poster=true&title=true&pip=hide&theme=e50914&sub=id",
            PlayerSourceRegistry.buildSourceUrl("vidfast", "tv", "1396", 1, 2, "#e50914", "id"),
        )
        assertEquals(
            "https://player.vidlove.cc/embed/movie/550?autoplay=true&autonext=false&tour=true&showNextEpisode=false&hideautonext=true&hidenextbutton=true&primarycolor=2563eb",
            PlayerSourceRegistry.buildSourceUrl("vidlove", "movie", "550", accentHex = "2563eb"),
        )
        assertEquals(
            "https://aether.ist/media/tmdb-tv-1396/2/5",
            PlayerSourceRegistry.buildSourceUrl("aether", "tv", "1396", 2, 5),
        )
        assertEquals(
            "https://embed.vidrift.net/embed/movie/550?title=true&hide=next%2Cepisodes%2Ccast&brandColor=e50914&sub=de",
            PlayerSourceRegistry.buildSourceUrl("vidrift", "movie", "550", accentHex = "#e50914", subtitleLang = "de"),
        )
        assertEquals(
            "https://vidnest.fun/anime/154587/3/dub",
            PlayerSourceRegistry.buildAnimeSourceUrl("vidnest", 154587, 3, "dub"),
        )
        assertEquals(
            "https://devideosrc.co/custom/movie/tt0137523?autoplay=1&muted=0&color=%23e50914",
            PlayerSourceRegistry.buildSourceUrl("devideosrc", "movie", "tt0137523", accentHex = "e50914"),
        )
        assertEquals(
            "https://frembed.uno/embed/serie/1396?sa=1&epi=4",
            PlayerSourceRegistry.buildSourceUrl("frembed", "tv", "1396", 1, 4),
        )
        assertEquals(
            "https://on.kinohub.vip/movie/326",
            PlayerSourceRegistry.buildSourceUrl("kinohub", "movie", "326"),
        )
        assertNull(PlayerSourceRegistry.buildSourceUrl("kinohub", "tv", "326", 1, 1))
        assertEquals(SourceIdType.IMDB, PlayerSourceRegistry.find("devideosrc").idType)
        assertEquals(SourceIdType.KINOPOISK, PlayerSourceRegistry.find("kinohub").idType)
        assertTrue(PlayerSourceRegistry.find("hianime").isAsyncScraper)
    }

    @Test
    fun adBlockRegistryBlocksExactWildcardAndPathRulesAndTracksStats() {
        val registry = AdBlockRegistry()
        val tracker = BlockStatsTracker()

        assertTrue(registry.isBlocked("https://www.google-analytics.com/analytics.js"))
        assertTrue(registry.isBlocked("https://sub.doubleclick.net/pixel"))
        assertTrue(registry.isBlocked("https://doubleclick.net/ad"))
        assertTrue(registry.isBlocked("https://yt3.ggpht.com/ytc/avatar.jpg"))
        assertFalse(registry.isBlocked("https://yt3.ggpht.com/other/avatar.jpg"))
        assertFalse(registry.isBlocked("https://api.themoviedb.org/3/movie/550"))
        assertFalse(registry.isBlocked("https://vsembed.su/embed/movie/550"))

        tracker.recordBlocked("https://www.google-analytics.com/g/collect")
        tracker.recordBlocked("https://sub.doubleclick.net/ad")
        tracker.recordBlocked("https://sub.doubleclick.net/ad2")

        val snap = tracker.stats.value
        assertEquals(3, snap.sessionTotal)
        assertEquals(3, snap.allTimeTotal)
        assertEquals(1, snap.sessionDomains["google-analytics.com"])
        assertEquals(2, snap.sessionDomains["sub.doubleclick.net"])

        tracker.resetSession()
        assertEquals(0, tracker.stats.value.sessionTotal)
        assertEquals(3, tracker.stats.value.allTimeTotal)
    }

    @Test
    fun externalIdResolverCachesDeduplicatesAndFallsBackToImdbForKinopoisk() = runTest {
        var tmdbExtCalls = 0
        val fakeTmdb = object : TmdbApi {
            override suspend fun getExternalIds(mediaType: String, id: Int): TmdbExternalIdsResponse {
                tmdbExtCalls++
                return TmdbExternalIdsResponse(imdbId = "tt0133093")
            }
            override suspend fun getTrendingMovies() = emptyList<TmdbMediaItem>()
            override suspend fun getTrendingTv() = emptyList<TmdbMediaItem>()
            override suspend fun getTopRatedMovies() = emptyList<TmdbMediaItem>()
            override suspend fun getTopRatedTv() = emptyList<TmdbMediaItem>()
            override suspend fun searchMulti(query: String) = emptyList<TmdbMediaItem>()
            override suspend fun getMovieDetail(id: Int): TmdbMovieDetail = error("unused")
            override suspend fun getTvDetail(id: Int): TmdbTvDetail = error("unused")
            override suspend fun getTvSeason(tvId: Int, seasonNumber: Int): TmdbSeasonDetail = error("unused")
            override suspend fun getCollection(collectionId: Int): TmdbCollectionDetail = error("unused")
            override suspend fun getCredits(mediaType: String, id: Int): TmdbCreditsResponse = error("unused")
            override suspend fun getVideos(mediaType: String, id: Int) = emptyList<TmdbVideo>()
            override suspend fun getEpisodeGroup(groupId: String): TmdbEpisodeGroupResponse = error("unused")
            override fun clearCache() {}
        }

        // First Wikidata query by TMDB ID returns empty -> falls back to IMDb ID -> returns 301
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"results":{"bindings":[]}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"results":{"bindings":[{"kp":{"value":"301"}}]}}"""))

        val resolver = DefaultExternalIdResolver(
            tmdbApi = fakeTmdb,
            okHttpClient = OkHttpClient(),
            wikidataUrl = server.url("/sparql").toString(),
        )

        val parallelImdb = (1..4).map {
            async { resolver.resolveImdbId("movie", 603) }
        }.awaitAll()
        assertTrue(parallelImdb.all { it == "tt0133093" })
        assertEquals(1, tmdbExtCalls)

        val kp1 = resolver.resolveKinopoiskId("movie", 603)
        val kp2 = resolver.resolveKinopoiskId("movie", 603)
        assertEquals("301", kp1)
        assertEquals("301", kp2)
        assertEquals(2, server.requestCount)
    }
}
