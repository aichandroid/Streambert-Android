package com.streambert.android.feature.player.source

import com.streambert.android.core.network.AniListApi
import com.streambert.android.core.network.AniListMedia
import com.streambert.android.core.network.SsrfGuard
import com.streambert.android.core.network.isAnimeContent
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Base64
import java.util.concurrent.Executors

class HiAnimeScraperTest {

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
    fun ssrfGuardBlocksPrivateAndAllowsPublicAddresses() {
        assertFalse(SsrfGuard.isPrivateIp("93.184.216.34"))
        assertTrue(SsrfGuard.isPrivateIp("127.0.0.1"))
        assertTrue(SsrfGuard.isPrivateIp("10.0.0.1"))
        assertTrue(SsrfGuard.isPrivateIp("172.16.0.1"))
        assertTrue(SsrfGuard.isPrivateIp("192.168.1.1"))
        assertTrue(SsrfGuard.isPrivateIp("169.254.169.254"))
        assertTrue(SsrfGuard.isPrivateIp("100.64.0.1"))
        assertTrue(SsrfGuard.isPrivateIp("::1"))
        assertTrue(SsrfGuard.isPrivateIp("fc00::1"))
        assertTrue(SsrfGuard.isPrivateIp("::ffff:127.0.0.1"))

        val publicDns: (String) -> List<InetAddress> = {
            listOf(InetAddress.getByAddress(it, byteArrayOf(93, 184.toByte(), 216.toByte(), 34)))
        }
        val privateDns: (String) -> List<InetAddress> = {
            listOf(InetAddress.getByAddress(it, byteArrayOf(127, 0, 0, 1)))
        }

        val ok = SsrfGuard.assertPublicUrl("https://example.com/watch", publicDns)
        assertEquals("example.com", ok.host)

        for (blocked in listOf(
            "file:///etc/passwd",
            "http://localhost/test",
            "http://127.0.0.1:8080/",
            "http://192.168.0.10/stream",
            "http://[::1]/stream",
        )) {
            val threw = runCatching { SsrfGuard.assertPublicUrl(blocked, publicDns) }.isFailure
            assertTrue("Expected block for $blocked", threw)
        }

        val blockedByDns = runCatching {
            SsrfGuard.assertPublicUrl("https://rebind.evil.test/", privateDns)
        }.isFailure
        assertTrue(blockedByDns)
    }

    @Test
    fun parsesHtmlAndDeobfuscatesZokoAnimeBlob() {
        val rawJson = """{"src":"https:\/\/cdn.example.com\/master.m3u8","subtitles":[{"src":"https:\/\/cdn.example.com\/en.vtt","default":true}]}"""
        val encoded = obfuscate(rawJson)
        assertEquals(rawJson, HiAnimeScraper.deobfuscateBlob(encoded))

        val embedHtml = """<html><script>window.__P="$encoded";</script></html>"""
        val cfg = HiAnimeScraper.parseEmbedConfig(embedHtml)
        assertEquals("https://cdn.example.com/master.m3u8", cfg.masterUrl)
        assertEquals("https://cdn.example.com/en.vtt", cfg.subtitleUrl)

        val searchHtml = """
            <div id="content">
              <h3 class="film-name"><a href="/watch/frieren-18542" title="Frieren &amp; Beyond" data-jname="Sousou no Frieren">Frieren</a></h3>
            </div>
            <div id="main-sidebar">
              <h3 class="film-name"><a href="/watch/sidebar-99" title="Ignored Sidebar">Sidebar</a></h3>
            </div>
        """.trimIndent()
        val hits = HiAnimeScraper.parseSearchResults(searchHtml)
        assertEquals(1, hits.size)
        assertEquals("frieren-18542", hits[0].id)
        assertEquals("Frieren & Beyond", hits[0].title)
        assertEquals("Sousou no Frieren", hits[0].jname)

        val episodesPayload = """{"html":"<a class=\"ep-item\" data-number=\"1\" data-id=\"1101\" href=\"\/watch\/frieren-18542?ep=1101\">1<\/a><a class=\"ep-item\" data-number=\"2\" data-id=\"1102\" href=\"\/watch\/other-show?ep=1102\">2<\/a>"}"""
        val episodes = HiAnimeScraper.parseEpisodeList(episodesPayload, "frieren-18542")
        assertEquals(1, episodes.size)
        assertEquals("1101", episodes[0].epId)
        assertEquals("1", episodes[0].number)

        val embedTarget = Base64.getEncoder().encodeToString("https://embed.example.net/mal/52991/1".toByteArray())
        val serversPayload = """{"html":"<div class=\"server-item\" data-type=\"sub\" data-server-name=\"Other\" data-hash=\"abc\"><\/div><div class=\"server-item\" data-type=\"sub\" data-server-name=\"ZokoAnime\" data-hash=\"$embedTarget\"><\/div>"}"""
        assertEquals(embedTarget, HiAnimeScraper.extractServerHash(serversPayload, "sub"))
    }

    @Test
    fun resolveStreamCompletesFullFlowAndDetectsCloudflare() = runTest {
        val fakeAniList = object : AniListApi {
            override suspend fun fetchAnime(title: String, tmdbId: Int?, type: String): AniListMedia? = null
        }
        val allowTestServerDns: (String) -> List<InetAddress> = {
            listOf(InetAddress.getByAddress(it, byteArrayOf(93, 184.toByte(), 216.toByte(), 34)))
        }
        val testHttpClient = OkHttpClient.Builder()
            .dns(
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
                },
            )
            .build()

        val port = server.port
        val embedUrl = "http://embed.test:$port/mal/52991/embed"
        val embedHash = Base64.getEncoder().encodeToString(embedUrl.toByteArray())
        val blob = obfuscate("""{"src":"https://stream.cdn.test/ep1/master.m3u8","subtitles":[{"src":"https://stream.cdn.test/en.vtt","default":true}]}""")

        // 1. Search HTML
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """<h3 class="film-name"><a href="/watch/frieren-18542" title="Frieren">Frieren</a></h3>""",
            ),
        )
        // 2. Episode list JSON
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"html":"<a class=\"ep-item\" data-number=\"1\" data-id=\"1101\" href=\"/watch/frieren-18542?ep=1101\">1</a>"}""",
            ),
        )
        // 3. Servers JSON
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"html":"<div class=\"server-item\" data-type=\"sub\" data-server-name=\"ZokoAnime\" data-hash=\"$embedHash\"></div>"}""",
            ),
        )
        // 4. Embed HTML
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """<html><script>window.__P="$blob";</script></html>""",
            ),
        )

        val scraper = HiAnimeScraper(
            client = testHttpClient,
            aniListApi = fakeAniList,
            baseUrl = "http://hianime.test:$port",
            dnsResolver = allowTestServerDns,
        )

        val stages = mutableListOf<HiAnimeStage>()
        val result = scraper.resolveStream(
            title = "Frieren",
            seasonNumber = 1,
            episodeNumber = 1,
            dubMode = "sub",
            onStage = { stages += it },
        )

        assertTrue(result.isSuccess)
        val stream = result.getOrThrow()
        assertEquals("https://stream.cdn.test/ep1/master.m3u8", stream.masterUrl)
        assertEquals("https://stream.cdn.test/en.vtt", stream.subtitleUrl)
        assertEquals(52991, stream.malId)
        assertEquals(listOf(HiAnimeStage.SEARCH, HiAnimeStage.EPISODES, HiAnimeStage.STREAM), stages)

        // Next call hits Cloudflare challenge
        server.enqueue(MockResponse().setResponseCode(403).setBody("<title>Just a moment...</title>"))
        val cfFail = scraper.resolveStream("Other Anime", 1, 1)
        assertTrue(cfFail.isFailure)
        assertTrue(cfFail.exceptionOrNull() is CloudflareBlockedException)
    }

    @Test
    fun allDnsResolutionsDuringResolveStreamRunOffCallerThread() = runTest {
        val fakeAniList = object : AniListApi {
            override suspend fun fetchAnime(title: String, tmdbId: Int?, type: String): AniListMedia? = null
        }
        val callerThreadName = Thread.currentThread().name
        val dnsThreads = mutableListOf<String>()
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-io-worker").apply { isDaemon = true }
        }
        try {
            val testHttpClient = OkHttpClient.Builder()
                .dns(
                    object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> =
                            listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
                    },
                )
                .build()

            val port = server.port
            val embedUrl = "http://zoko.test:$port/mal/20/embed"
            val embedHash = Base64.getEncoder().encodeToString(embedUrl.toByteArray())
            val blob = obfuscate("""{"src":"https://cdn.example.net/master.m3u8"}""")

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """<h3 class="film-name"><a href="/watch/naruto-1335" title="Naruto">Naruto</a></h3>""",
                ),
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"html":"<a class=\"ep-item\" data-number=\"1\" data-id=\"22676\" href=\"/watch/naruto-1335?ep=22676\">1</a>"}""",
                ),
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"html":"<div class=\"server-item\" data-type=\"sub\" data-server-name=\"ZokoAnime\" data-hash=\"$embedHash\"></div>"}""",
                ),
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """<html><script>window.__P="$blob";</script></html>""",
                ),
            )

            val scraper = HiAnimeScraper(
                client = testHttpClient,
                aniListApi = fakeAniList,
                baseUrl = "http://hianime.test:$port",
                dnsResolver = { host ->
                    dnsThreads.add(Thread.currentThread().name)
                    listOf(InetAddress.getByAddress(host, byteArrayOf(93, 184.toByte(), 216.toByte(), 34)))
                },
                ioDispatcher = ioExecutor.asCoroutineDispatcher(),
            )

            val result = scraper.resolveStream("Naruto", 1, 1)
            assertTrue(result.isSuccess)
            assertTrue(dnsThreads.isNotEmpty())
            assertTrue(dnsThreads.all { it == "test-io-worker" })
            assertNotEquals(callerThreadName, dnsThreads.first())
        } finally {
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun fallsBackToSecondaryBaseUrlWhenPrimaryFailsAndPreservesSsrfCause() = runTest {
        val rootCause = UnknownHostException("nexus broken")
        val secEx = runCatching {
            SsrfGuard.assertPublicUrl("https://embed.example.net/") { throw rootCause }
        }.exceptionOrNull()
        assertTrue(secEx is SecurityException)
        assertSame(rootCause, secEx?.cause)

        val fakeAniList = object : AniListApi {
            override suspend fun fetchAnime(title: String, tmdbId: Int?, type: String): AniListMedia? = null
        }
        val testHttpClient = OkHttpClient.Builder()
            .dns(
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
                },
            )
            .build()

        val port = server.port
        val embedUrl = "http://embed.test:$port/mal/1/embed"
        val embedHash = Base64.getEncoder().encodeToString(embedUrl.toByteArray())
        val blob = obfuscate("""{"src":"https://stream.cdn.test/fallback/master.m3u8"}""")

        // Primary host ("dead.invalid") fails DNS immediately; fallback mirror hits MockWebServer:
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """<h3 class="film-name"><a href="/watch/bleach-10" title="Bleach">Bleach</a></h3>""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"html":"<a class=\"ep-item\" data-number=\"1\" data-id=\"501\" href=\"/watch/bleach-10?ep=501\">1</a>"}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"html":"<div class=\"server-item\" data-type=\"sub\" data-server-name=\"ZokoAnime\" data-hash=\"$embedHash\"></div>"}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """<html><script>window.__P="$blob";</script></html>""",
            ),
        )

        val scraper = HiAnimeScraper(
            client = testHttpClient,
            aniListApi = fakeAniList,
            baseUrl = "https://dead.invalid",
            fallbackBaseUrls = listOf("http://mirror.test:$port"),
            dnsResolver = { host ->
                if (host == "dead.invalid") throw UnknownHostException(host)
                listOf(InetAddress.getByAddress(host, byteArrayOf(93, 184.toByte(), 216.toByte(), 34)))
            },
        )

        val result = scraper.resolveStream("Bleach", 1, 1)
        assertTrue(result.isSuccess)
        assertEquals("https://stream.cdn.test/fallback/master.m3u8", result.getOrThrow().masterUrl)
    }

    @Test
    fun parseEmbedConfigExtractsAllSubtitlesPrioritizesEnglishAndSkipsThumbnails() {
        val json = """
            {
              "src": "https://cdn.example.net/master.m3u8",
              "subtitles": [
                {"src": "https://cdn.example.net/thumbs.jpg", "kind": "thumbnails", "label": "Thumbnails"},
                {"src": "https://cdn.example.net/ar.vtt", "kind": "captions", "label": "Arabic", "default": true},
                {"src": "https://cdn.example.net/en-alt.vtt", "kind": "captions", "label": "English"},
                {"src": "https://cdn.example.net/en-main.vtt", "kind": "captions", "label": "English", "default": true},
                {"src": "https://cdn.example.net/es.vtt", "kind": "captions", "label": "Spanish"}
              ]
            }
        """.trimIndent()
        val blob = obfuscate(json)
        val html = """<html><script>window.__P="$blob";</script></html>"""

        val cfg = HiAnimeScraper.parseEmbedConfig(html)
        assertEquals("https://cdn.example.net/master.m3u8", cfg.masterUrl)
        assertEquals("https://cdn.example.net/en-main.vtt", cfg.subtitleUrl)
        assertEquals(4, cfg.subtitles.size)
        assertFalse(cfg.subtitles.any { it.url.endsWith(".jpg") })
        assertEquals("https://cdn.example.net/en-main.vtt", cfg.subtitles[0].url)
        assertEquals("en", cfg.subtitles[0].lang)
        assertEquals("https://cdn.example.net/en-alt.vtt", cfg.subtitles[1].url)
        assertEquals("https://cdn.example.net/ar.vtt", cfg.subtitles[2].url)
        assertEquals("https://cdn.example.net/es.vtt", cfg.subtitles[3].url)
    }

    @Test
    fun isAnimeContentDetectsAnimeMovieViaProductionCountriesJP() {
        assertTrue(
            isAnimeContent(
                genreIds = listOf(16, 18),
                originalLanguage = "en",
                originCountry = emptyList(),
                productionCountries = listOf("JP"),
            ),
        )
        assertFalse(
            isAnimeContent(
                genreIds = listOf(16, 18),
                originalLanguage = "en",
                originCountry = emptyList(),
                productionCountries = listOf("US"),
            ),
        )
    }

    private fun obfuscate(plain: String): String {
        val key = "otaku-embed-v1".toByteArray(Charsets.UTF_8)
        val bytes = plain.toByteArray(Charsets.UTF_8)
        val out = ByteArray(bytes.size)
        for (i in bytes.indices) {
            out[i] = (bytes[i].toInt() xor key[i % key.size].toInt()).toByte()
        }
        return Base64.getEncoder().encodeToString(out)
    }
}
