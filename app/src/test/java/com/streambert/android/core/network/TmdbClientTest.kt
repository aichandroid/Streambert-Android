package com.streambert.android.core.network

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class TmdbClientTest {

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
    fun sendsBearerAuthAndLanguageParamAndRespects5MinCache() = runTest {
        var nowMs = 1_000_000L
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"page":1,"results":[{"id":10,"title":"Inception","vote_average":8.4,"release_date":"2010-07-16"}]}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"page":1,"results":[{"id":20,"title":"Dune","vote_average":8.1,"release_date":"2021-10-22"}]}""",
            ),
        )

        val client = OkHttpTmdbClient(
            client = OkHttpClient(),
            tokenProvider = { "jwt-token-abc" },
            languageProvider = { "id-ID" },
            baseUrl = server.url("/3").toString(),
            clock = { nowMs },
        )

        val first = client.getTrendingMovies()
        assertEquals(1, first.size)
        assertEquals("Inception", first[0].title)
        assertEquals("movie", first[0].resolvedMediaType)

        val recorded1 = server.takeRequest()
        assertEquals("Bearer jwt-token-abc", recorded1.getHeader("Authorization"))
        assertEquals("/3/trending/movie/week?language=id-ID", recorded1.path)

        // Within 5 min TTL -> cache hit, no extra network request
        nowMs += 4 * 60 * 1000L
        val second = client.getTrendingMovies()
        assertEquals("Inception", second[0].title)
        assertEquals(1, server.requestCount)

        // Past 5 min TTL -> cache miss, hits server again
        nowMs += 2 * 60 * 1000L
        val third = client.getTrendingMovies()
        assertEquals("Dune", third[0].title)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun limitsConcurrentInflightRequestsToFour() = runTest {
        val active = AtomicInteger(0)
        val maxSeen = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val nowActive = active.incrementAndGet()
                maxSeen.updateAndGet { prev -> maxOf(prev, nowActive) }
                Thread.sleep(60)
                active.decrementAndGet()
                return MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"id":1,"title":"Movie"}""")
            }
        }

        val client = OkHttpTmdbClient(
            client = OkHttpClient(),
            tokenProvider = { "jwt-token-abc" },
            languageProvider = { "en-US" },
            baseUrl = server.url("/3").toString(),
        )

        (1..10).map { id ->
            async { client.getMovieDetail(id) }
        }.awaitAll()

        assertEquals(10, server.requestCount)
        assertTrue("Expected max concurrent <= 4 but was ${maxSeen.get()}", maxSeen.get() <= 4)
        assertTrue("Expected concurrency >= 2 to exercise queue", maxSeen.get() >= 2)
    }

    @Test
    fun maps401ToAuthExceptionAndShutdownToUnreachable() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        val client = OkHttpTmdbClient(
            client = OkHttpClient(),
            tokenProvider = { "bad-token" },
            languageProvider = { "en-US" },
            baseUrl = server.url("/3").toString(),
        )

        var authCaught = false
        try {
            client.getTrendingMovies()
        } catch (e: TmdbAuthException) {
            authCaught = e.statusCode == 401
        }
        assertTrue(authCaught)

        server.shutdown()
        var unreachableCaught = false
        try {
            client.getTrendingTv()
        } catch (_: TmdbUnreachableException) {
            unreachableCaught = true
        }
        assertTrue(unreachableCaught)
    }
}
