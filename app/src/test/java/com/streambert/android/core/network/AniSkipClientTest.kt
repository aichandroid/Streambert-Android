package com.streambert.android.core.network

import com.streambert.android.core.storage.PersistentCacheStore
import com.streambert.android.feature.detail.TrailerInvidiousRegistry
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AniSkipClientTest {

    private lateinit var server: MockWebServer

    private class FakePersistentCache : PersistentCacheStore {
        val map = mutableMapOf<String, String>()
        override suspend fun get(key: String, maxAgeMs: Long): String? = map[key]
        override suspend fun put(key: String, payloadJson: String) {
            map[key] = payloadJson
        }
        override suspend fun remove(key: String) {
            map.remove(key)
        }
    }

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
    fun parsesSkipTimingsEvaluatesActiveIntervalAndCachesHit() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "found": true,
                      "results": [
                        { "skipType": "op", "interval": { "startTime": 12.0, "endTime": 102.0 } },
                        { "skipType": "mixed-ed", "interval": { "startTime": 1300.0, "endTime": 1390.0 } }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        val cache = FakePersistentCache()
        val client = OkHttpAniSkipClient(
            client = OkHttpClient(),
            cacheStore = cache,
            baseUrl = server.url("/v2").toString(),
        )

        val timings = client.getSkipTimings(malId = 52991, episodeNumber = 1)
        assertNotNull(timings)
        assertEquals(12_000L, timings!!.intro?.startMs)
        assertEquals(102_000L, timings.intro?.endMs)
        assertEquals(1_300_000L, timings.outro?.startMs)

        assertNull(timings.activeAt(5_000L))
        assertEquals(SkipIntervalType.INTRO, timings.activeAt(40_000L)?.type)
        assertNull(timings.activeAt(101_800L))
        assertEquals(SkipIntervalType.OUTRO, timings.activeAt(1_320_000L)?.type)

        // Panggilan kedua memakai cache tanpa HTTP request tambahan
        val cached = client.getSkipTimings(malId = 52991, episodeNumber = 1)
        assertEquals(timings, cached)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun cachesHttp404ForSevenDaysAndDoesNotCacheServerErrors() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "found": true,
                      "results": [
                        { "skipType": "op", "interval": { "startTime": 5.0, "endTime": 95.0 } }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val cache = FakePersistentCache()
        val client = OkHttpAniSkipClient(
            client = OkHttpClient(),
            cacheStore = cache,
            baseUrl = server.url("/v2").toString(),
        )

        // HTTP 404 disimpan sebagai cache negatif; panggilan berikutnya tidak memukul server
        assertNull(client.getSkipTimings(malId = 100, episodeNumber = 1))
        assertNull(client.getSkipTimings(malId = 100, episodeNumber = 1))
        assertEquals(1, server.requestCount)

        // HTTP 500 tidak boleh di-cache sehingga panggilan berikutnya mengulang ke jaringan
        assertNull(client.getSkipTimings(malId = 200, episodeNumber = 2))
        val recovered = client.getSkipTimings(malId = 200, episodeNumber = 2)
        assertNotNull(recovered)
        assertEquals(5.0, recovered!!.intro!!.startTimeSeconds, 0.01)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun trailerInvidiousRegistryOrdersInstancesBuildsUrlsAndDetectsChallenges() {
        val ordered = TrailerInvidiousRegistry.buildOrderedInstances("https://custom.inv.test/")
        assertEquals("https://custom.inv.test", ordered.first())
        assertTrue(ordered.contains("https://invidious.privacyredirect.com"))
        assertEquals(ordered.distinct().size, ordered.size)

        val dedupedFallback = TrailerInvidiousRegistry.buildOrderedInstances("https://inv.tux.pizza/")
        assertEquals("https://inv.tux.pizza", dedupedFallback.first())
        assertEquals(1, dedupedFallback.count { it == "https://inv.tux.pizza" })

        assertEquals(
            "https://inv.nadeko.net/embed/dQw4w9WgXcQ?autoplay=1&listen=0",
            TrailerInvidiousRegistry.buildEmbedUrl("https://inv.nadeko.net/", "dQw4w9WgXcQ"),
        )
        assertEquals(
            "https://inv.nadeko.net/watch?v=dQw4w9WgXcQ",
            TrailerInvidiousRegistry.buildWatchUrl("https://inv.nadeko.net/", "dQw4w9WgXcQ"),
        )

        assertTrue(TrailerInvidiousRegistry.isBotChallengePage("Just a moment...", ""))
        assertTrue(TrailerInvidiousRegistry.isBotChallengePage("Site", "AntiBot verification please wait"))
        assertFalse(TrailerInvidiousRegistry.isBotChallengePage("Movie Trailer", "Video player ready"))
    }
}
