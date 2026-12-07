package com.streambert.android.feature.player

import com.streambert.android.core.network.AniSkipApi
import com.streambert.android.core.network.AniSkipTimings
import com.streambert.android.core.network.SkipInterval
import com.streambert.android.core.network.SkipIntervalType
import com.streambert.android.core.storage.AniSkipMode
import com.streambert.android.core.storage.InMemoryDownloadStore
import com.streambert.android.core.storage.InMemoryWatchDataStore
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.core.storage.WatchProgressItem
import com.streambert.android.feature.downloads.DownloadRepository
import com.streambert.android.feature.downloads.MediaDownloadEngine
import com.streambert.android.feature.player.model.ResolvedStream
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.player.sniff.SniffResult
import com.streambert.android.feature.player.sniff.StreamSniffer
import com.streambert.android.feature.player.source.AnimeStreamResolver
import com.streambert.android.feature.player.source.CloudflareBlockedException
import com.streambert.android.feature.player.source.ExternalIdResolver
import com.streambert.android.feature.player.source.HiAnimeScraper
import com.streambert.android.feature.player.source.HiAnimeStage
import com.streambert.android.feature.player.source.HiAnimeStreamResult
import com.streambert.android.feature.player.source.PlayerSourceRegistry
import com.streambert.android.feature.subtitles.DownloadedSubtitleFile
import com.streambert.android.feature.subtitles.SubtitleCatalogRepository
import com.streambert.android.feature.subtitles.SubtitleProvider
import com.streambert.android.feature.subtitles.SubtitleSearchItem
import com.streambert.android.feature.subtitles.SubtitleSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = object : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(testDispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    private class FakeAnimeStreamResolver(
        var handler: suspend (dubMode: String, onStage: (HiAnimeStage) -> Unit) -> Result<HiAnimeStreamResult>,
    ) : AnimeStreamResolver {
        var callCount = 0
        var lastDubMode: String? = null

        override suspend fun resolveStream(
            title: String,
            seasonNumber: Int,
            episodeNumber: Int,
            isMovie: Boolean,
            dubMode: String,
            onStage: (HiAnimeStage) -> Unit,
        ): Result<HiAnimeStreamResult> {
            callCount++
            lastDubMode = dubMode
            return handler(dubMode, onStage)
        }
    }

    private class FakeExternalIdResolver : ExternalIdResolver {
        override suspend fun resolveImdbId(mediaType: String, tmdbId: Int): String = "tt0944947"
        override suspend fun resolveKinopoiskId(mediaType: String, tmdbId: Int): String = "464963"
    }

    private class FakeStreamSniffer(
        var handler: suspend (embedUrl: String, sourceId: String, useCleanUa: Boolean) -> SniffResult =
            { url, _, _ -> SniffResult.Timeout(url) },
    ) : StreamSniffer {
        var callCount = 0
        override suspend fun sniff(
            embedUrl: String,
            sourceId: String,
            useCleanUserAgent: Boolean,
            timeoutMs: Long,
        ): SniffResult {
            callCount++
            return handler(embedUrl, sourceId, useCleanUserAgent)
        }
    }

    private fun createOrchestrator(
        animeResolver: AnimeStreamResolver,
        sniffer: StreamSniffer = FakeStreamSniffer(),
    ): HybridPlaybackOrchestrator {
        return HybridPlaybackOrchestrator(
            animeStreamResolver = animeResolver,
            externalIdResolver = FakeExternalIdResolver(),
            streamSniffer = sniffer,
            failoverCache = InMemoryFailoverSourceCache(),
        )
    }

    @Test
    fun resolvesHiAnimeStreamWithRefererAndUserAgent() = runTest(testDispatcher) {
        val resolver = FakeAnimeStreamResolver { _, onStage ->
            onStage(HiAnimeStage.SEARCH)
            onStage(HiAnimeStage.EPISODES)
            onStage(HiAnimeStage.STREAM)
            Result.success(
                HiAnimeStreamResult(
                    masterUrl = "https://cdn.zoko.test/master.m3u8",
                    referer = "https://embed.zoko.test/",
                    subtitleUrl = "https://cdn.zoko.test/en.vtt",
                    malId = 52991,
                    matchedTitle = "Frieren",
                ),
            )
        }

        val vm = PlayerViewModel(
            args = PlayerLaunchArgs(
                mediaType = "tv",
                tmdbId = 209867,
                title = "Frieren",
                seasonNumber = 1,
                episodeNumber = 1,
                isAnime = true,
                startPositionMs = 45_000L,
            ),
            orchestrator = createOrchestrator(resolver),
        )
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isResolving)
        assertEquals(PlaybackMode.NATIVE, state.playbackMode)
        assertNull(state.errorMessage)
        val playback = state.activePlayback
        assertNotNull(playback)
        assertEquals("https://cdn.zoko.test/master.m3u8", playback?.url)
        assertEquals("https://embed.zoko.test/", playback?.headers?.get("Referer"))
        assertEquals(HiAnimeScraper.USER_AGENT, playback?.headers?.get("User-Agent"))
        assertEquals("https://cdn.zoko.test/en.vtt", playback?.subtitleUrl)
        assertEquals(45_000L, playback?.startPositionMs)
        assertEquals(52991, playback?.malId)
    }

    @Test
    fun handlesFailureAndRetriesSuccessfully() = runTest(testDispatcher) {
        var shouldFail = true
        val resolver = FakeAnimeStreamResolver { _, _ ->
            if (shouldFail) {
                Result.failure(CloudflareBlockedException())
            } else {
                Result.success(
                    HiAnimeStreamResult(
                        masterUrl = "https://cdn.zoko.test/ep2.m3u8",
                        referer = "https://embed.zoko.test/",
                        matchedTitle = "Frieren",
                    ),
                )
            }
        }
        val sniffer = FakeStreamSniffer { url, id, _ ->
            SniffResult.Success(ResolvedStream(url = "https://cdn.vidrift.test/$url.m3u8", sourceId = id))
        }

        val vm = PlayerViewModel(
            args = PlayerLaunchArgs(
                mediaType = "tv",
                tmdbId = 209867,
                title = "Frieren",
                isAnime = false,
            ),
            orchestrator = createOrchestrator(resolver, sniffer),
        )
        advanceUntilIdle()
        assertEquals(PlaybackMode.NATIVE, vm.uiState.value.playbackMode)

        vm.switchSource(PlayerSourceRegistry.ANIME_DEFAULT_SOURCE)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.errorMessage)
        assertNull(vm.uiState.value.activePlayback)
        assertEquals(1, resolver.callCount)

        shouldFail = false
        vm.retry()
        advanceUntilIdle()

        assertNull(vm.uiState.value.errorMessage)
        assertNotNull(vm.uiState.value.activePlayback)
        assertEquals("https://cdn.zoko.test/ep2.m3u8", vm.uiState.value.activePlayback?.url)
        assertEquals(2, resolver.callCount)
    }

    @Test
    fun hybridFlowHandlesSniffSuccessTimeoutWebCaptureAndControls() = runTest(testDispatcher) {
        val resolver = FakeAnimeStreamResolver { mode, _ ->
            Result.success(
                HiAnimeStreamResult(
                    masterUrl = "https://cdn.zoko.test/$mode.m3u8",
                    referer = "https://embed.zoko.test/",
                    matchedTitle = "Frieren",
                ),
            )
        }
        val sniffer = FakeStreamSniffer { url, sourceId, _ ->
            if (sourceId == "vidrift") {
                SniffResult.Success(
                    ResolvedStream(
                        url = "https://cdn.vidrift.test/master.m3u8",
                        headers = mapOf("Referer" to url),
                        subtitles = listOf(SubtitleTrack("https://cdn.vidrift.test/en.vtt", "en")),
                        sourceId = sourceId,
                    ),
                )
            } else {
                SniffResult.Timeout(url)
            }
        }

        val vm = PlayerViewModel(
            args = PlayerLaunchArgs(
                mediaType = "movie",
                tmdbId = 550,
                title = "Fight Club",
                isAnime = false,
            ),
            orchestrator = createOrchestrator(resolver, sniffer),
            accentHexProvider = { "E50914" },
            subtitleLangProvider = { "id" },
        )
        advanceUntilIdle()

        assertEquals("vidrift", vm.uiState.value.selectedSourceId)
        assertEquals(PlaybackMode.NATIVE, vm.uiState.value.playbackMode)
        assertEquals("https://cdn.vidrift.test/master.m3u8", vm.uiState.value.activePlayback?.url)
        assertEquals(1, sniffer.callCount)

        vm.switchSource("vidfast")
        advanceUntilIdle()
        assertEquals("vidfast", vm.uiState.value.selectedSourceId)
        assertEquals(PlaybackMode.WEB, vm.uiState.value.playbackMode)
        assertTrue(vm.uiState.value.webUseCleanUserAgent)
        assertTrue(vm.uiState.value.webFallbackUrl?.startsWith("https://vidfast.vc/movie/550") == true)
        assertNotNull(vm.uiState.value.fallbackNotice)
        val sniffsBeforeWebCapture = sniffer.callCount

        vm.onWebSubtitleCaptured(SubtitleTrack("https://cdn.vidfast.test/id.vtt", "id"))
        vm.onWebStreamCaptured(
            ResolvedStream(
                url = "https://cdn.vidfast.test/captured.m3u8",
                headers = mapOf("Referer" to "https://vidfast.vc/movie/550"),
                sourceId = "vidfast",
            ),
        )
        vm.switchToNativeMode()
        advanceUntilIdle()

        assertEquals(PlaybackMode.NATIVE, vm.uiState.value.playbackMode)
        assertEquals("https://cdn.vidfast.test/captured.m3u8", vm.uiState.value.activePlayback?.url)
        assertEquals(1, vm.uiState.value.activePlayback?.subtitles?.size)
        assertEquals(sniffsBeforeWebCapture, sniffer.callCount)

        vm.switchToWebMode()
        advanceUntilIdle()
        assertEquals(PlaybackMode.WEB, vm.uiState.value.playbackMode)

        assertEquals(PlayerAspectRatio.FIT, vm.uiState.value.aspectRatio)
        vm.cycleAspectRatio()
        assertEquals(PlayerAspectRatio.ZOOM, vm.uiState.value.aspectRatio)
        vm.cycleAspectRatio()
        assertEquals(PlayerAspectRatio.FILL, vm.uiState.value.aspectRatio)

        assertFalse(vm.uiState.value.isLocked)
        vm.toggleLock()
        assertTrue(vm.uiState.value.isLocked)

        assertTrue(vm.uiState.value.subtitlesEnabled)
        vm.toggleSubtitles()
        assertFalse(vm.uiState.value.subtitlesEnabled)

        vm.switchDubMode("dub")
        advanceUntilIdle()
        assertEquals("dub", vm.uiState.value.dubMode)
    }

    @Test
    fun resumesFromSavedProgressAndEvaluatesAniSkipAndSubtitlesWithoutRestart() = runTest(testDispatcher) {
        val store = InMemoryWatchDataStore()
        store.saveProgress(
            WatchProgressItem(
                progressKey = "tv_209867_s1e4",
                mediaType = "tv",
                tmdbId = 209867,
                title = "Frieren",
                seasonNumber = 1,
                episodeNumber = 4,
                positionMs = 61_000L,
                durationMs = 1_400_000L,
                progressPercent = 4,
                isAnime = true,
            ),
        )

        val resolver = FakeAnimeStreamResolver { _, _ ->
            Result.success(
                HiAnimeStreamResult(
                    masterUrl = "https://cdn.zoko.test/ep4.m3u8",
                    referer = "https://embed.zoko.test/",
                    malId = 52991,
                    matchedTitle = "Frieren",
                ),
            )
        }
        val fakeAniSkip = object : AniSkipApi {
            override suspend fun getSkipTimings(malId: Int, episodeNumber: Int): AniSkipTimings? {
                return if (malId == 52991 && episodeNumber == 4) {
                    AniSkipTimings(
                        intro = SkipInterval(10.0, 95.0),
                        outro = SkipInterval(1200.0, 1300.0),
                    )
                } else {
                    null
                }
            }
        }
        val fakeSubRepo = object : SubtitleCatalogRepository {
            override suspend fun search(
                tmdbId: Int,
                mediaType: String,
                season: Int?,
                episode: Int?,
                languageCode: String?,
            ): SubtitleSearchResult {
                return SubtitleSearchResult.Success(
                    items = listOf(
                        SubtitleSearchItem(
                            id = "sub_1",
                            provider = SubtitleProvider.WYZIE,
                            fileName = "frieren_ep4_id.srt",
                            releaseName = "Frieren E04 Indonesian",
                            language = "id",
                            uploader = "Wyzie",
                            directUrl = "https://subs.test/ep4.srt",
                        ),
                    ),
                    provider = SubtitleProvider.WYZIE,
                )
            }

            override suspend fun downloadToCache(item: SubtitleSearchItem): Result<DownloadedSubtitleFile> {
                return Result.success(
                    DownloadedSubtitleFile(
                        id = item.id,
                        fileName = item.fileName,
                        fileUriString = "file:///cache/subtitles/frieren_ep4_id.srt",
                        language = item.language,
                        label = item.releaseName,
                        provider = item.provider,
                    ),
                )
            }
        }
        val settingsFlow = MutableStateFlow(PlaybackSettings(aniSkipMode = AniSkipMode.MANUAL))

        val vm = PlayerViewModel(
            args = PlayerLaunchArgs(
                mediaType = "tv",
                tmdbId = 209867,
                title = "Frieren",
                seasonNumber = 1,
                episodeNumber = 4,
                isAnime = true,
                startPositionMs = 0L,
            ),
            orchestrator = createOrchestrator(resolver),
            watchDataStore = store,
            aniSkipApi = fakeAniSkip,
            subtitleRepository = fakeSubRepo,
            playbackSettingsFlow = settingsFlow,
        )
        advanceUntilIdle()

        // 1. Auto-resume dari posisi tersimpan 61 detik
        val initialPlayback = vm.uiState.value.activePlayback
        assertNotNull(initialPlayback)
        assertEquals(61_000L, initialPlayback?.startPositionMs)

        // 2. AniSkip MANUAL menampilkan tombol saat berada di interval intro
        vm.syncPlayerSnapshot(
            ExoPlayerSnapshot(
                isPlaying = true,
                positionMs = 30_000L,
                durationMs = 1_400_000L,
            ),
        )
        assertEquals(SkipIntervalType.INTRO, vm.uiState.value.activeSkipInterval?.type)
        vm.onSkipInterval()
        assertEquals(95_000L, vm.uiState.value.pendingSeekMs)
        vm.consumePendingSeek()
        assertNull(vm.uiState.value.pendingSeekMs)

        // 3. AniSkip AUTO memicu seek otomatis saat memasuki outro
        vm.cycleAniSkipMode()
        assertEquals(AniSkipMode.AUTO, vm.uiState.value.aniSkipMode)
        vm.syncPlayerSnapshot(
            ExoPlayerSnapshot(
                isPlaying = true,
                positionMs = 1_210_000L,
                durationMs = 1_400_000L,
            ),
        )
        assertEquals(1_300_000L, vm.uiState.value.pendingSeekMs)
        vm.consumePendingSeek()
        assertNull(vm.uiState.value.pendingSeekMs)

        // 4. Cari dan pasang subtitle eksternal tanpa mengganti activePlayback
        vm.searchSubtitles("id")
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.subtitleSearchResults.size)

        vm.downloadAndAttachSubtitle(vm.uiState.value.subtitleSearchResults.first())
        advanceUntilIdle()

        assertEquals(
            "file:///cache/subtitles/frieren_ep4_id.srt",
            vm.uiState.value.pendingExternalSubtitle?.url,
        )
        assertEquals(initialPlayback, vm.uiState.value.activePlayback)
    }

    @Test
    fun animeMovieAndSeriesDefaultToHiAnimeEvenWhenDefaultSourceDiffersAndDownloadMergesSubtitles() =
        runTest(testDispatcher) {
            val resolver = FakeAnimeStreamResolver { _, _ ->
                Result.success(
                    HiAnimeStreamResult(
                        masterUrl = "https://cdn.zoko.test/anime/master.m3u8",
                        referer = "https://embed.zoko.test/",
                        subtitleUrl = "https://cdn.zoko.test/en.vtt",
                        subtitles = listOf(
                            SubtitleTrack(url = "https://cdn.zoko.test/en.vtt", lang = "en", label = "English"),
                        ),
                        malId = 199,
                        matchedTitle = "Spirited Away",
                    ),
                )
            }
            val sniffer = FakeStreamSniffer { url, id, _ ->
                SniffResult.Success(ResolvedStream(url = "https://cdn.vidsrc.test/$url.m3u8", sourceId = id))
            }
            val settingsFlow = MutableStateFlow(
                PlaybackSettings(defaultSourceId = "vidsrc", defaultDubMode = "sub"),
            )

            // Anime movie still defaults to HiAnime
            val movieVm = PlayerViewModel(
                args = PlayerLaunchArgs(
                    mediaType = "movie",
                    tmdbId = 129,
                    title = "Spirited Away",
                    isAnime = true,
                ),
                orchestrator = createOrchestrator(resolver, sniffer),
                playbackSettingsFlow = settingsFlow,
            )
            advanceUntilIdle()
            assertEquals(PlayerSourceRegistry.ANIME_DEFAULT_SOURCE, movieVm.uiState.value.selectedSourceId)
            assertEquals("https://cdn.zoko.test/anime/master.m3u8", movieVm.uiState.value.activePlayback?.url)

            // Anime series also starts on HiAnime and enqueueCurrentStreamDownload forwards source subtitles
            val downloadStore = InMemoryDownloadStore()
            val sidecarDir = java.nio.file.Files.createTempDirectory("player_vm_dl_test").toFile()
            try {
                val enqueuedUrls = mutableListOf<String>()
                val fakeEngine = object : MediaDownloadEngine {
                    override fun enqueue(downloadId: String, streamUrl: String, headers: Map<String, String>) {
                        enqueuedUrls += streamUrl
                    }
                    override fun pause(downloadId: String) = Unit
                    override fun resume(downloadId: String) = Unit
                    override fun remove(downloadId: String) = Unit
                    override fun removeAll() = Unit
                    override fun calculateCacheBytes(): Long = 0L
                }
                val downloadRepo = DownloadRepository(
                    downloadStore = downloadStore,
                    engine = fakeEngine,
                    sidecarDir = sidecarDir,
                    ioDispatcher = testDispatcher,
                )
                val tvVm = PlayerViewModel(
                    args = PlayerLaunchArgs(
                        mediaType = "tv",
                        tmdbId = 209867,
                        title = "Frieren",
                        seasonNumber = 1,
                        episodeNumber = 1,
                        isAnime = true,
                    ),
                    orchestrator = createOrchestrator(resolver, sniffer),
                    playbackSettingsFlow = settingsFlow,
                    downloadStore = downloadStore,
                    downloadRepository = downloadRepo,
                )
                advanceUntilIdle()
                assertEquals(PlayerSourceRegistry.ANIME_DEFAULT_SOURCE, tvVm.uiState.value.selectedSourceId)

                tvVm.enqueueCurrentStreamDownload()
                advanceUntilIdle()
                assertEquals(1, enqueuedUrls.size)
                assertEquals("https://cdn.zoko.test/anime/master.m3u8", enqueuedUrls.first())
                assertEquals(0, sniffer.callCount)
            } finally {
                sidecarDir.deleteRecursively()
            }
        }
}
