package com.streambert.android.feature.player.fallback

import com.streambert.android.feature.player.ExternalPlayerLauncher
import com.streambert.android.feature.player.model.SubtitleTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteTweaksRegistryTest {

    @Test
    fun matchesAllConfiguredSiteRulesAndSubdomains() {
        val kinohubCss = SiteTweaksRegistry.findCssForUrl("https://on.kinohub.vip/movie/301")
        assertNotNull(kinohubCss)
        assertTrue(kinohubCss!!.contains("section.player_section"))

        val aetherCss = SiteTweaksRegistry.findCssForUrl("https://sub.aether.ist/media/tmdb-movie-550")
        assertNotNull(aetherCss)
        assertTrue(aetherCss!!.contains(".top-content"))

        val vidnestCss = SiteTweaksRegistry.findCssForUrl("https://vidnest.fun/anime/154587/1/sub")
        assertNotNull(vidnestCss)
        assertTrue(vidnestCss!!.contains("#overlay-id"))

        val frembedCss = SiteTweaksRegistry.findCssForUrl("https://frembed.uno/embed/movie/550")
        assertNotNull(frembedCss)
        assertTrue(frembedCss!!.contains(".popup-selector"))

        assertNull(SiteTweaksRegistry.findCssForUrl("https://vsembed.su/embed/movie/550"))
        assertNull(SiteTweaksRegistry.findCssForUrl("not a url"))
    }

    @Test
    fun buildsSafeIdempotentCssInjectionScript() {
        val css = SiteTweaksRegistry.findCssForUrl("https://on.kinohub.vip/movie/1")!!
        val js = SiteTweaksRegistry.buildCssInjectionJs(css)
        assertTrue(js.contains("streambert-site-tweaks"))
        assertTrue(js.contains("document.getElementById(id)"))

        val xssAttempt = SiteTweaksRegistry.buildCssInjectionJs("body { content: \"</style>\"; }")
        assertFalse(xssAttempt.contains("</style>"))
        assertTrue(xssAttempt.contains("\\u003c/style>"))
    }

    @Test
    fun identifiesVidriftPopupStubHostsAndValidatesExternalPlayerSpecs() {
        assertTrue(SiteTweaksRegistry.shouldStubPopup("https://vidrift.net/embed/movie/550"))
        assertTrue(SiteTweaksRegistry.shouldStubPopup("https://embed.vidrift.net/embed/tv/1399/1/1"))
        assertTrue(SiteTweaksRegistry.shouldStubPopup("https://cdn.vidrift.in/player"))
        assertFalse(SiteTweaksRegistry.shouldStubPopup("https://vidfast.vc/movie/550"))

        val stubJs = SiteTweaksRegistry.buildVidriftPopupStubJs()
        assertTrue(stubJs.contains("window.__sbPopupStubbed"))
        assertTrue(stubJs.contains("window.open"))

        assertNull(ExternalPlayerLauncher.prepareSpec("file:///sdcard/movie.mp4", "Movie"))
        assertNull(ExternalPlayerLauncher.prepareSpec("javascript:alert(1)", "Movie"))

        val spec = ExternalPlayerLauncher.prepareSpec(
            streamUrl = "https://cdn.example.com/master.m3u8",
            title = "Frieren\nEpisode 1",
            headers = mapOf(
                "Cookie" to "token=secret",
                "Referer" to "https://embed.vidrift.net/\r\n",
                "User-Agent" to "CleanUA/1.0",
            ),
            subtitles = listOf(
                SubtitleTrack("https://subs.example.com/en.vtt", "en", "English"),
                SubtitleTrack("javascript:evil()", "xx"),
            ),
            startPositionMs = 12_500L,
        )
        assertNotNull(spec)
        assertEquals("Frieren Episode 1", spec!!.title)
        assertFalse(spec.headers.containsKey("Cookie"))
        assertEquals("https://embed.vidrift.net/", spec.headers["Referer"])
        assertEquals(listOf("Referer", "https://embed.vidrift.net/", "User-Agent", "CleanUA/1.0"), spec.headerPairs)
        assertEquals(listOf("https://subs.example.com/en.vtt"), spec.subtitleUrls)
        assertEquals(listOf("English"), spec.subtitleLabels)
        assertEquals(12_500L, spec.startPositionMs)
    }
}
