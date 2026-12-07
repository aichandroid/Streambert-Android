package com.streambert.android.core.network

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class ResilientDnsTest {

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
    fun returnsSystemDnsDirectlyWhenAvailableWithoutQueryingDoh() {
        val systemAddr = InetAddress.getByAddress("hianime.fm", byteArrayOf(104, 21, 30, 128.toByte()))
        val dns = ResilientDns(
            systemDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = listOf(systemAddr)
            },
            dohClient = OkHttpClient(),
            dohEndpoints = listOf(server.url("/dns-query").toString()),
        )

        val resolved = dns.lookup("hianime.fm")
        assertEquals(listOf(systemAddr), resolved)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun fallsBackToDohJsonWhenSystemDnsFailsAndCachesResultByTtl() {
        var nowMs = 1_000L
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "Status": 0,
                  "Answer": [
                    {"name": "zokoanime.video.", "type": 5, "TTL": 300, "data": "alias.example."},
                    {"name": "zokoanime.video.", "type": 1, "TTL": 120, "data": "5.253.86.249"}
                  ]
                }
                """.trimIndent(),
            ),
        )

        val dns = ResilientDns(
            systemDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    throw UnknownHostException("ISP DNS blocked: $hostname")
                }
            },
            dohClient = OkHttpClient(),
            dohEndpoints = listOf(server.url("/dns-query").toString()),
            clock = { nowMs },
        )

        val first = dns.lookup("zokoanime.video")
        assertEquals(1, first.size)
        assertEquals("5.253.86.249", first.first().hostAddress)
        assertEquals("zokoanime.video", first.first().hostName)
        assertEquals(1, server.requestCount)

        val req = server.takeRequest()
        assertTrue(req.path.orEmpty().contains("name=zokoanime.video"))
        assertTrue(req.path.orEmpty().contains("type=A"))

        // Subsequent lookup within 120s TTL is served from cache
        nowMs += 30_000L
        val second = dns.lookup("zokoanime.video")
        assertEquals("5.253.86.249", second.first().hostAddress)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun skipsDohForLocalhostAndThrowsOnInvalidDohAnswer() {
        val dns = ResilientDns(
            systemDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    throw UnknownHostException(hostname)
                }
            },
            dohClient = OkHttpClient(),
            dohEndpoints = listOf(server.url("/dns-query").toString()),
        )

        val localEx = runCatching { dns.lookup("localhost") }.exceptionOrNull()
        assertTrue(localEx is UnknownHostException)
        assertEquals(0, server.requestCount)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"Status":3,"Answer":[]}"""))
        val badEx = runCatching { dns.lookup("missing.invalid") }.exceptionOrNull()
        assertTrue(badEx is UnknownHostException)
        assertEquals(1, server.requestCount)
    }
}
