package com.streambert.android.feature.detail

import com.streambert.android.core.network.AniListDate
import com.streambert.android.core.network.AniListMedia
import com.streambert.android.core.network.AniListRelatedNode
import com.streambert.android.core.network.AniListRelationEdge
import com.streambert.android.core.network.AniListRelations
import com.streambert.android.core.network.AniListTitle
import com.streambert.android.core.network.OkHttpAniListClient
import com.streambert.android.core.network.TmdbEpisodeGroup
import com.streambert.android.core.network.TmdbEpisodeGroupEntry
import com.streambert.android.core.network.TmdbEpisodeGroupResponse
import com.streambert.android.core.network.buildAnilistSeasons
import com.streambert.android.core.network.cleanAnilistDescription
import com.streambert.android.core.network.isAnimeContent
import com.streambert.android.core.storage.PersistentCacheStore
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
import java.time.LocalDate

class EpisodeGroupMapperTest {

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

    private class FakePersistentCacheStore : PersistentCacheStore {
        private val map = mutableMapOf<String, String>()
        override suspend fun get(key: String, maxAgeMs: Long): String? = map[key]
        override suspend fun put(key: String, payloadJson: String) {
            map[key] = payloadJson
        }
        override suspend fun remove(key: String) {
            map.remove(key)
        }
    }

    @Test
    fun buildsAndAppliesEpisodeGroupMappingAndIncludesLaCasaDePapel() {
        assertEquals("5eb730dfca7ec6001f7beb51", EPISODE_GROUP_IDS[71446])

        val response = TmdbEpisodeGroupResponse(
            id = "5eb730dfca7ec6001f7beb51",
            groups = listOf(
                TmdbEpisodeGroup(
                    order = 2,
                    episodes = listOf(
                        TmdbEpisodeGroupEntry(order = 1, seasonNumber = 1, episodeNumber = 14),
                    ),
                ),
                TmdbEpisodeGroup(
                    order = 1,
                    episodes = listOf(
                        TmdbEpisodeGroupEntry(order = 2, seasonNumber = 1, episodeNumber = 2),
                        TmdbEpisodeGroupEntry(order = 1, seasonNumber = 1, episodeNumber = 1),
                    ),
                ),
            ),
        )

        val map = buildEpisodeGroupMap(response)
        assertEquals(MappedEpisode(1, 1), applyEpisodeMapping(1, 1, map))
        assertEquals(MappedEpisode(1, 2), applyEpisodeMapping(1, 2, map))
        assertEquals(MappedEpisode(2, 1), applyEpisodeMapping(1, 14, map))
        assertEquals(MappedEpisode(3, 5), applyEpisodeMapping(3, 5, map))
    }

    @Test
    fun detectsUnreleasedEpisodesAndDaysUntilRelease() {
        val today = LocalDate.of(2026, 12, 7)

        assertFalse(isEpisodeUnreleased("2026-12-06", today))
        assertFalse(isEpisodeUnreleased("2026-12-07", today))
        assertTrue(isEpisodeUnreleased("2026-12-10", today))
        assertFalse(isEpisodeUnreleased(null, today))
        assertFalse(isEpisodeUnreleased("invalid-date", today))

        assertEquals(3L, daysUntilRelease("2026-12-10", today))
        assertNull(daysUntilRelease("2026-12-07", today))
        assertNull(daysUntilRelease("2026-12-01", today))
    }

    @Test
    fun detectsAnimeCleansDescriptionAndBuildsSeasons() {
        assertTrue(isAnimeContent(listOf(16, 18), "ja", listOf("JP")))
        assertTrue(isAnimeContent(listOf(16), "en", listOf("JP")))
        assertFalse(isAnimeContent(listOf(18), "ja", listOf("JP")))
        assertFalse(isAnimeContent(listOf(16), "en", listOf("US")))

        val dirty = "Hero story <br><i>part</i> <b>two</b>. (Source: AniDB)\nNote: Extra info"
        assertEquals("Hero story part two.", cleanAnilistDescription(dirty))

        val media = AniListMedia(
            id = 100,
            title = AniListTitle(english = "Frieren", romaji = "Sousou no Frieren"),
            episodes = 28,
            startDate = AniListDate(year = 2023, month = 9),
            relations = AniListRelations(
                edges = listOf(
                    AniListRelationEdge(
                        relationType = "SEQUEL",
                        node = AniListRelatedNode(
                            id = 200,
                            type = "ANIME",
                            format = "TV",
                            title = AniListTitle(english = "Frieren Season 2"),
                            episodes = 12,
                            startDate = AniListDate(year = 2026, month = 1),
                        ),
                    ),
                    AniListRelationEdge(
                        relationType = "SIDE_STORY",
                        node = AniListRelatedNode(
                            id = 300,
                            type = "ANIME",
                            format = "OVA",
                            title = AniListTitle(english = "Frieren OVA"),
                        ),
                    ),
                ),
            ),
        )

        val seasons = buildAnilistSeasons(media)
        assertEquals(2, seasons.size)
        assertEquals(1, seasons[0].seasonNum)
        assertEquals("Frieren", seasons[0].title)
        assertEquals(2, seasons[1].seasonNum)
        assertEquals("Frieren Season 2", seasons[1].title)
    }

    @Test
    fun aniListClientPostsGraphQlCaches7DaysAndEvictsMismatch() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":{"Media":{"id":154587,"idMal":52991,"title":{"english":"Frieren: Beyond Journey's End","romaji":"Sousou no Frieren"}}}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":{"Media":{"id":999,"idMal":999,"title":{"english":"Another Anime","romaji":"Another"}}}}""",
            ),
        )

        val cache = FakePersistentCacheStore()
        val client = OkHttpAniListClient(
            client = OkHttpClient(),
            cacheStore = cache,
            baseUrl = server.url("/").toString(),
        )

        val first = client.fetchAnime("Frieren", tmdbId = 209867)
        assertEquals(154587, first?.id)
        assertEquals(52991, first?.idMal)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertTrue(recorded.body.readUtf8().contains("Frieren"))

        // Same title + tmdbId hits cache -> no second request
        val second = client.fetchAnime("Frieren", tmdbId = 209867)
        assertEquals(154587, second?.id)
        assertEquals(1, server.requestCount)

        // Different title for same tmdbId triggers mismatch eviction -> fetches server again
        val third = client.fetchAnime("Completely Different Title", tmdbId = 209867)
        assertEquals(999, third?.id)
        assertEquals(2, server.requestCount)
    }
}
