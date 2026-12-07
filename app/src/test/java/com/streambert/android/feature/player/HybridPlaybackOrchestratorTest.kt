package com.streambert.android.feature.player

import com.streambert.android.feature.player.model.MediaInterceptKind
import com.streambert.android.feature.player.model.ResolvedStream
import com.streambert.android.feature.player.model.StreamUrlMatcher
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.player.model.SubtitleUrlLangExtractor
import com.streambert.android.feature.player.model.WebViewConfigHelper
import com.streambert.android.feature.player.sniff.SniffResult
import com.streambert.android.feature.player.sniff.StreamSniffer
import com.streambert.android.feature.player.source.AnimeStreamResolver
import com.streambert.android.feature.player.source.CloudflareBlockedException
import com.streambert.android.feature.player.source.ExternalIdResolver
import com.streambert.android.feature.player.source.HiAnimeScraper
import com.streambert.android.feature.player.source.HiAnimeStage
import com.streambert.android.feature.player.source.HiAnimeStreamResult
import com.streambert.android.feature.player.source.PlayerSourceRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridPlaybackOrchestratorTest {

    private class FakeAnimeResolver(
        var handler: suspend () -> Result<HiAnimeStreamResult> = { Result.failure(IllegalStateException("unused")) },
    ) : AnimeStreamResolver {
        var calls = 0
        override suspend fun resolveStream(
            title: String,
            seasonNumber: Int,
            episodeNumber: Int,
            isMovie: Boolean,
            dubMode: String,
            onStage: (HiAnimeStage) -> Unit,
        ): Result<HiAnimeStreamResult> {
            calls++
            onStage(HiAnimeStage.SEARCH)
            onStage(HiAnimeStage.STREAM)
            return handler()
        }
    }

    private class FakeExtIdResolver(
        var imdbId: String? = "tt0944947",
        var kpId: String? = "464963",
    ) : ExternalIdResolver {
        override suspend fun resolveImdbId(mediaType: String, tmdbId: Int): String? = imdbId
        override suspend fun resolveKinopoiskId(mediaType: String, tmdbId: Int): String? = kpId
    }

    private class FakeSniffer(
        var handler: suspend (embedUrl: String, sourceId: String, useCleanUa: Boolean) -> SniffResult =
            { url, id, _ -> SniffResult.Timeout(url.ifBlank { id }) },
    ) : StreamSniffer {
        val recordedCalls = mutableListOf<Triple<String, String, Boolean>>()
        override suspend fun sniff(
            embedUrl: String,
            sourceId: String,
            useCleanUserAgent: Boolean,
            timeoutMs: Long,
        ): SniffResult {
            recordedCalls.add(Triple(embedUrl, sourceId, useCleanUserAgent))
            return handler(embedUrl, sourceId, useCleanUserAgent)
        }
    }

    @Test
    fun snifferSuccessReturnsPlayNativeWithHeadersAndSubtitles() = runTest {
        val sniffer = FakeSniffer { url, id, _ ->
            SniffResult.Success(
                ResolvedStream(
                    url = "https://cdn.example.com/master.m3u8",
                    headers = mapOf(
                        "Referer" to url,
                        "Origin" to "https://embed.vidrift.net",
                        "User-Agent" to "TestAgent/1.0",
                    ),
                    subtitles = listOf(SubtitleTrack("https://subs.example.com/en.vtt", "en")),
                    sourceId = id,
                ),
            )
        }
        val orchestrator = HybridPlaybackOrchestrator(
            animeStreamResolver = FakeAnimeResolver(),
            externalIdResolver = FakeExtIdResolver(),
            streamSniffer = sniffer,
            failoverCache = InMemoryFailoverSourceCache(),
        )

        val decision = orchestrator.resolve(
            args = PlayerLaunchArgs(mediaType = "movie", tmdbId = 550, title = "Fight Club"),
            sourceId = "vidrift",
            dubMode = "sub",
            accentHex = "E50914",
            subtitleLang = "en",
        )

        assertTrue(decision is HybridPlaybackDecision.PlayNative)
        val native = decision as HybridPlaybackDecision.PlayNative
        assertEquals("vidrift", native.sourceId)
        assertEquals("https://cdn.example.com/master.m3u8", native.stream.url)
        assertEquals(1, native.stream.subtitles.size)
        assertNotNull(native.embedUrl)
        assertTrue(native.embedUrl!!.contains("brandColor=E50914"))
    }

    @Test
    fun snifferTimeoutAndChallengeFallbackToWebWithCleanUaFlag() = runTest {
        val sniffer = FakeSniffer { url, _, _ -> SniffResult.Timeout(url) }
        val orchestrator = HybridPlaybackOrchestrator(
            animeStreamResolver = FakeAnimeResolver(),
            externalIdResolver = FakeExtIdResolver(),
            streamSniffer = sniffer,
            failoverCache = InMemoryFailoverSourceCache(),
            sniffTimeoutMs = 7_000L,
        )

        val timeoutDecision = orchestrator.resolve(
            args = PlayerLaunchArgs(mediaType = "tv", tmdbId = 1399, title = "GoT", seasonNumber = 1, episodeNumber = 2),
            sourceId = "vidfast",
            dubMode = "sub",
        )
        assertTrue(timeoutDecision is HybridPlaybackDecision.FallbackToWeb)
        val timeoutWeb = timeoutDecision as HybridPlaybackDecision.FallbackToWeb
        assertEquals("vidfast", timeoutWeb.sourceId)
        assertTrue(timeoutWeb.useCleanUserAgent)
        assertTrue(timeoutWeb.embedUrl.startsWith("https://vidfast.vc/tv/1399/1/2"))
        assertTrue(timeoutWeb.reason?.contains("7 detik") == true)

        sniffer.handler = { url, _, _ ->
            SniffResult.ChallengeDetected(url, "Cloudflare challenge terdeteksi")
        }
        val challengeDecision = orchestrator.resolve(
            args = PlayerLaunchArgs(mediaType = "movie", tmdbId = 603, title = "The Matrix"),
            sourceId = "vidsrc",
            dubMode = "sub",
        )
        assertTrue(challengeDecision is HybridPlaybackDecision.FallbackToWeb)
        val challengeWeb = challengeDecision as HybridPlaybackDecision.FallbackToWeb
        assertFalse(challengeWeb.useCleanUserAgent)
        assertEquals("Cloudflare challenge terdeteksi", challengeWeb.reason)
    }

    @Test
    fun preferWebModeSkipsSnifferAndResolvesExternalIdsAndAnimeRoute() = runTest {
        val sniffer = FakeSniffer()
        val orchestrator = HybridPlaybackOrchestrator(
            animeStreamResolver = FakeAnimeResolver(),
            externalIdResolver = FakeExtIdResolver(imdbId = "tt0133093", kpId = "301"),
            streamSniffer = sniffer,
            failoverCache = InMemoryFailoverSourceCache(),
        )

        // DeVideoSrc menggunakan IMDb ID + hex dengan #
        val devideoDecision = orchestrator.resolve(
            args = PlayerLaunchArgs(mediaType = "movie", tmdbId = 603, title = "The Matrix"),
            sourceId = "devideosrc",
            dubMode = "sub",
            accentHex = "2563EB",
            preferWebMode = true,
        )
        assertTrue(devideoDecision is HybridPlaybackDecision.FallbackToWeb)
        val devideoUrl = (devideoDecision as HybridPlaybackDecision.FallbackToWeb).embedUrl
        assertTrue(devideoUrl.startsWith("https://devideosrc.co/custom/movie/tt0133093"))
        assertTrue(devideoUrl.contains("color=%232563EB") || devideoUrl.contains("color=#2563EB"))

        // KinoHub mendukung movie via Kinopoisk ID dan menolak TV
        val kinohubMovie = orchestrator.resolve(
            args = PlayerLaunchArgs(mediaType = "movie", tmdbId = 603, title = "The Matrix"),
            sourceId = "kinohub",
            dubMode = "sub",
            preferWebMode = true,
        )
        assertTrue(kinohubMovie is HybridPlaybackDecision.FallbackToWeb)
        assertEquals("https://on.kinohub.vip/movie/301", (kinohubMovie as HybridPlaybackDecision.FallbackToWeb).embedUrl)

        val kinohubTv = orchestrator.resolve(
            args = PlayerLaunchArgs(mediaType = "tv", tmdbId = 1399, title = "GoT"),
            sourceId = "kinohub",
            dubMode = "sub",
            preferWebMode = true,
        )
        assertTrue(kinohubTv is HybridPlaybackDecision.Error)

        // Vidnest anime route menggunakan AniList ID + dubMode
        val vidnestAnime = orchestrator.resolve(
            args = PlayerLaunchArgs(
                mediaType = "tv",
                tmdbId = 209867,
                title = "Frieren",
                seasonNumber = 1,
                episodeNumber = 5,
                isAnime = true,
                anilistId = 154587,
            ),
            sourceId = "vidnest",
            dubMode = "dub",
            preferWebMode = true,
        )
        assertTrue(vidnestAnime is HybridPlaybackDecision.FallbackToWeb)
        assertEquals(
            "https://vidnest.fun/anime/154587/5/dub",
            (vidnestAnime as HybridPlaybackDecision.FallbackToWeb).embedUrl,
        )
        assertEquals(0, sniffer.recordedCalls.size)
    }

    @Test
    fun hiAnimeFailureAutoFailoversCachesNextSourceAndClearsOnRecovery() = runTest {
        val failoverCache = InMemoryFailoverSourceCache()
        val animeResolver = FakeAnimeResolver { Result.failure(CloudflareBlockedException()) }
        val sniffer = FakeSniffer { url, id, _ ->
            SniffResult.Success(
                ResolvedStream(url = "https://cdn.vidsrc.test/stream.m3u8", sourceId = id),
            )
        }
        val orchestrator = HybridPlaybackOrchestrator(
            animeStreamResolver = animeResolver,
            externalIdResolver = FakeExtIdResolver(),
            streamSniffer = sniffer,
            failoverCache = failoverCache,
        )
        val args = PlayerLaunchArgs(
            mediaType = "tv",
            tmdbId = 209867,
            title = "Frieren",
            seasonNumber = 1,
            episodeNumber = 3,
            isAnime = true,
        )

        // Kegagalan pertama di HiAnime -> auto failover ke non-async source pertama (vidsrc) dan simpan ke cache
        val first = orchestrator.resolve(args, sourceId = PlayerSourceRegistry.ANIME_DEFAULT_SOURCE, dubMode = "sub")
        assertTrue(first is HybridPlaybackDecision.PlayNative)
        val firstPlay = first as HybridPlaybackDecision.PlayNative
        assertEquals("vidsrc", firstPlay.sourceId)
        assertEquals(PlayerSourceRegistry.ANIME_DEFAULT_SOURCE, firstPlay.failoverFromSourceId)
        assertEquals(1, animeResolver.calls)
        assertEquals("vidsrc", failoverCache.get(orchestrator.buildEpisodeKey(args, "sub")))

        // Resolusi otomatis kedua langsung memakai cache failover tanpa memanggil HiAnime lagi
        val second = orchestrator.resolve(args, sourceId = PlayerSourceRegistry.ANIME_DEFAULT_SOURCE, dubMode = "sub")
        assertTrue(second is HybridPlaybackDecision.PlayNative)
        assertEquals("vidsrc", (second as HybridPlaybackDecision.PlayNative).sourceId)
        assertEquals(1, animeResolver.calls)

        // Pemilihan manual HiAnime mengabaikan cache failover dan membersihkan cache saat berhasil
        animeResolver.handler = {
            Result.success(
                HiAnimeStreamResult(
                    masterUrl = "https://cdn.hianime.test/ep3.m3u8",
                    referer = "https://embed.zoko.test/",
                    subtitleUrl = "https://cdn.hianime.test/en.vtt",
                    matchedTitle = "Frieren",
                ),
            )
        }
        val recovered = orchestrator.resolve(
            args,
            sourceId = PlayerSourceRegistry.ANIME_DEFAULT_SOURCE,
            dubMode = "sub",
            manualSourceSelection = true,
        )
        assertTrue(recovered is HybridPlaybackDecision.PlayNative)
        val recPlay = recovered as HybridPlaybackDecision.PlayNative
        assertEquals("hianime", recPlay.sourceId)
        assertEquals(HiAnimeScraper.USER_AGENT, recPlay.stream.headers["User-Agent"])
        assertNull(failoverCache.get(orchestrator.buildEpisodeKey(args, "sub")))
    }

    @Test
    fun streamUrlMatcherAndSubtitleLangExtractorAndCleanUaWorkAccurately() {
        assertEquals(
            MediaInterceptKind.HLS,
            StreamUrlMatcher.classify("https://edge1.cdn.test/hls/master.m3u8?token=abc"),
        )
        assertEquals(
            MediaInterceptKind.HLS,
            StreamUrlMatcher.classify("https://proxy.test/fetch?url=https%3A%2F%2Fcdn.test%2Findex.m3u8"),
        )
        assertEquals(
            MediaInterceptKind.SUBTITLE,
            StreamUrlMatcher.classify("https://cdn.test/subs/movie_en.vtt?v=1"),
        )
        assertEquals(
            MediaInterceptKind.MP4,
            StreamUrlMatcher.classify("https://cdn.test/video/feature_1080p.mp4"),
        )
        assertEquals(
            MediaInterceptKind.NONE,
            StreamUrlMatcher.classify("https://cdn.test/assets/ads_banner_promo.mp4"),
        )
        assertEquals(
            MediaInterceptKind.NONE,
            StreamUrlMatcher.classify("javascript:void(0)"),
        )

        assertEquals("id", SubtitleUrlLangExtractor.extract("https://cdn.test/sub?lang=ID"))
        assertEquals("en", SubtitleUrlLangExtractor.extract("https://cdn.test/subs/episode1.en.vtt"))
        assertEquals("pt-br", SubtitleUrlLangExtractor.extract("https://cdn.test/pt-BR/caption.vtt"))
        assertEquals("unknown", SubtitleUrlLangExtractor.extract("https://cdn.test/tracks/subtitles.vtt"))

        val headers = StreamUrlMatcher.buildSafeStreamHeaders(
            requestHeaders = mapOf(
                "Cookie" to "session=secret",
                "User-Agent" to "Mozilla/5.0\r\nInjected: bad",
            ),
            fallbackPageUrl = "https://embed.vidrift.net/embed/movie/550",
            fallbackUserAgent = "FallbackUA",
        )
        assertFalse(headers.containsKey("Cookie"))
        assertEquals("https://embed.vidrift.net/embed/movie/550", headers["Referer"])
        assertEquals("https://embed.vidrift.net", headers["Origin"])
        assertEquals("Mozilla/5.0Injected: bad", headers["User-Agent"])

        assertTrue(StreamUrlMatcher.isCloudflareChallengeHtml("Just a moment...", "Checking your browser"))
        assertFalse(StreamUrlMatcher.isCloudflareChallengeHtml("Frieren Episode 1", "Now playing"))

        assertEquals(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36",
            WebViewConfigHelper.buildCleanMobileUserAgent(
                "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36",
            ),
        )
    }
}
