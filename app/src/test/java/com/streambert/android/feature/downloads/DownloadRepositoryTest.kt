package com.streambert.android.feature.downloads

import com.streambert.android.core.storage.DownloadStatus
import com.streambert.android.core.storage.InMemoryDownloadStore
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.subtitles.DownloadedSubtitleFile
import com.streambert.android.feature.subtitles.SubtitleProvider
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeMediaDownloadEngine(
        var cacheBytes: Long = 2_048L,
    ) : MediaDownloadEngine {
        val enqueued = mutableListOf<Triple<String, String, Map<String, String>>>()
        val paused = mutableListOf<String>()
        val resumed = mutableListOf<String>()
        val removed = mutableListOf<String>()
        var removeAllCount = 0

        override fun enqueue(downloadId: String, streamUrl: String, headers: Map<String, String>) {
            enqueued.add(Triple(downloadId, streamUrl, headers))
        }

        override fun pause(downloadId: String) {
            paused.add(downloadId)
        }

        override fun resume(downloadId: String) {
            resumed.add(downloadId)
        }

        override fun remove(downloadId: String) {
            removed.add(downloadId)
        }

        override fun removeAll() {
            removeAllCount++
        }

        override fun calculateCacheBytes(): Long = cacheBytes
    }

    @Test
    fun `enqueueDownload persists record strips Cookie preserves headers copies sidecar and calls engine`() = runTest {
        val store = InMemoryDownloadStore()
        val engine = FakeMediaDownloadEngine(cacheBytes = 4_096L)
        val sidecarDir = tempFolder.newFolder("sidecars")
        val subSource = tempFolder.newFile("english.vtt").apply {
            writeText("WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHello\n")
        }

        val repo = DownloadRepository(
            downloadStore = store,
            engine = engine,
            sidecarDir = sidecarDir,
            clock = { 10_000L },
        )

        val result = repo.enqueueDownload(
            EnqueueDownloadRequest(
                mediaType = "tv",
                tmdbId = 1396,
                title = "Breaking Bad",
                seasonNumber = 2,
                episodeNumber = 4,
                episodeTitle = "Down",
                streamUrl = "https://cdn.example.com/master.m3u8",
                headers = mapOf(
                    "Referer" to "https://embed.example.com/",
                    "Cookie" to "secret=123",
                    "User-Agent" to "CustomUA",
                ),
                subtitles = listOf(
                    SubtitleTrack(
                        url = subSource.toURI().toString(),
                        lang = "en",
                        label = "English",
                    ),
                ),
            ),
        )

        assertTrue(result.isSuccess)
        val record = result.getOrThrow()
        assertEquals("dl_tv_1396_s2e4", record.downloadId)
        assertEquals(DownloadStatus.QUEUED, record.status)
        assertFalse(record.headers.containsKey("Cookie"))
        assertEquals("https://embed.example.com/", record.headers["Referer"])
        assertEquals("CustomUA", record.headers["User-Agent"])
        assertEquals(1, record.subtitles.size)
        val copiedSidecar = File(record.subtitles.first().filePath)
        assertTrue(copiedSidecar.exists())
        assertTrue(copiedSidecar.readText().contains("Hello"))

        assertEquals(1, engine.enqueued.size)
        assertEquals("dl_tv_1396_s2e4", engine.enqueued.first().first)
        assertNotNull(repo.getById("dl_tv_1396_s2e4"))
        assertTrue(repo.getTotalStorageBytes() >= 4_096L + subSource.length())
    }

    @Test
    fun `enqueueDownload rejects invalid stream URL without calling engine`() = runTest {
        val store = InMemoryDownloadStore()
        val engine = FakeMediaDownloadEngine()
        val repo = DownloadRepository(store, engine, tempFolder.newFolder("sidecars_bad"))

        val result = repo.enqueueDownload(
            EnqueueDownloadRequest(
                mediaType = "movie",
                tmdbId = 10,
                title = "Bad URL Movie",
                streamUrl = "not-a-valid-url",
            ),
        )

        assertTrue(result.isFailure)
        assertTrue(engine.enqueued.isEmpty())
        assertNull(repo.getById("dl_movie_10"))
    }

    @Test
    fun `pause resume delete and deleteAll synchronize engine sidecars and store`() = runTest {
        val store = InMemoryDownloadStore()
        val engine = FakeMediaDownloadEngine(cacheBytes = 1_000L)
        val sidecarDir = tempFolder.newFolder("sidecars_ops")
        val repo = DownloadRepository(store, engine, sidecarDir, clock = { 500L })

        val subFile = tempFolder.newFile("sub.srt").apply {
            writeText("1\n00:00:01,000 --> 00:00:02,000\nHi\n")
        }

        val first = repo.enqueueDownload(
            EnqueueDownloadRequest(
                mediaType = "movie",
                tmdbId = 550,
                title = "Fight Club",
                streamUrl = "https://cdn.example.com/fc.mp4",
            ),
        ).getOrThrow()

        repo.attachSidecarSubtitle(
            first.downloadId,
            DownloadedSubtitleFile(
                id = "sub-1",
                fileName = "sub.srt",
                fileUriString = subFile.toURI().toString(),
                language = "en",
                label = "English",
                provider = SubtitleProvider.SUBDL,
            ),
        )
        val withSub = repo.getById(first.downloadId)!!
        assertEquals(1, withSub.subtitles.size)
        val attachedPath = File(withSub.subtitles.first().filePath)
        assertTrue(attachedPath.exists())

        repo.pauseDownload(first.downloadId)
        assertEquals(listOf(first.downloadId), engine.paused)
        assertEquals(DownloadStatus.PAUSED, repo.getById(first.downloadId)?.status)

        repo.resumeDownload(first.downloadId)
        assertEquals(listOf(first.downloadId), engine.resumed)
        assertEquals(DownloadStatus.QUEUED, repo.getById(first.downloadId)?.status)

        repo.enqueueDownload(
            EnqueueDownloadRequest(
                mediaType = "movie",
                tmdbId = 680,
                title = "Pulp Fiction",
                streamUrl = "https://cdn.example.com/pf.mp4",
            ),
        )

        repo.deleteDownload(first.downloadId)
        assertEquals(listOf(first.downloadId), engine.removed)
        assertNull(repo.getById(first.downloadId))
        assertFalse(attachedPath.exists())
        assertNotNull(repo.getById("dl_movie_680"))

        repo.deleteAllDownloads()
        assertEquals(1, engine.removeAllCount)
        assertNull(repo.getById("dl_movie_680"))
        assertEquals(0, sidecarDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `enqueueDownload downloads remote English subtitles with headers and survives 404 gracefully`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val vttContent = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nEnglish line\n"
            server.enqueue(MockResponse().setResponseCode(200).setBody(vttContent))

            val store = InMemoryDownloadStore()
            val engine = FakeMediaDownloadEngine()
            val sidecarDir = tempFolder.newFolder("sidecars_remote")
            val repo = DownloadRepository(
                downloadStore = store,
                engine = engine,
                sidecarDir = sidecarDir,
                okHttpClient = OkHttpClient(),
                clock = { 12_000L },
            )

            val enUrl = server.url("/subs/english.vtt").toString()
            val esUrl = server.url("/subs/spanish.vtt").toString()
            val result = repo.enqueueDownload(
                EnqueueDownloadRequest(
                    mediaType = "movie",
                    tmdbId = 129,
                    title = "Spirited Away",
                    streamUrl = server.url("/video/master.m3u8").toString(),
                    headers = mapOf(
                        "Referer" to "https://embed.example.test/",
                        "User-Agent" to "StreambertTestUA",
                    ),
                    subtitles = listOf(
                        SubtitleTrack(url = esUrl, lang = "es", label = "Spanish"),
                        SubtitleTrack(url = enUrl, lang = "en", label = "English"),
                        SubtitleTrack(url = server.url("/thumb.jpg").toString(), lang = "unknown", label = "Thumbnails"),
                    ),
                ),
            )

            assertTrue(result.isSuccess)
            val record = result.getOrThrow()
            // Should download English track only and skip Spanish & .jpg
            assertEquals(1, server.requestCount)
            val recordedReq = server.takeRequest()
            assertEquals("/subs/english.vtt", recordedReq.path)
            assertEquals("https://embed.example.test/", recordedReq.getHeader("Referer"))
            assertEquals("StreambertTestUA", recordedReq.getHeader("User-Agent"))
            assertEquals(1, record.subtitles.size)
            assertEquals("en", record.subtitles.first().language)
            val savedFile = File(record.subtitles.first().filePath)
            assertTrue(savedFile.exists())
            assertTrue(savedFile.name.endsWith(".vtt"))
            assertTrue(savedFile.readText().contains("English line"))

            // 404 on remote subtitle should still succeed for the video download
            server.enqueue(MockResponse().setResponseCode(404))
            val missingResult = repo.enqueueDownload(
                EnqueueDownloadRequest(
                    mediaType = "movie",
                    tmdbId = 4935,
                    title = "Howl's Moving Castle",
                    streamUrl = server.url("/video/howl.m3u8").toString(),
                    subtitles = listOf(
                        SubtitleTrack(url = server.url("/subs/missing-en.vtt").toString(), lang = "en", label = "English"),
                    ),
                ),
            )
            assertTrue(missingResult.isSuccess)
            assertEquals(0, missingResult.getOrThrow().subtitles.size)
        } finally {
            server.shutdown()
        }
    }
}
