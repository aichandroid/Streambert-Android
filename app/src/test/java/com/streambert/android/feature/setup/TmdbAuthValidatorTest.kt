package com.streambert.android.feature.setup

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class TmdbAuthValidatorTest {

    private lateinit var server: MockWebServer
    private lateinit var validator: OkHttpTmdbTokenValidator

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        validator = OkHttpTmdbTokenValidator(
            client = OkHttpClient(),
            baseUrl = server.url("/3").toString(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun returnsValidAndSendsBearerHeaderOn200() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val result = validator.validate("  my-jwt-token  ")

        assertEquals(TmdbAuthResult.Valid, result)
        val recorded = server.takeRequest()
        assertEquals("/3/configuration", recorded.path)
        assertEquals("Bearer my-jwt-token", recorded.getHeader("Authorization"))
    }

    @Test
    fun returnsInvalidTokenOn401And403() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(TmdbAuthResult.InvalidToken, validator.validate("bad"))

        server.enqueue(MockResponse().setResponseCode(403))
        assertEquals(TmdbAuthResult.InvalidToken, validator.validate("forbidden"))
    }

    @Test
    fun returnsHttpErrorOn500AndUnreachableOnClosedServer() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(TmdbAuthResult.HttpError(500), validator.validate("tok"))

        server.shutdown()
        assertEquals(TmdbAuthResult.Unreachable, validator.validate("tok"))
    }
}
