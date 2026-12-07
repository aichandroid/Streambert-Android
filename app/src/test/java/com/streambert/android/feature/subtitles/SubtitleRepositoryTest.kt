package com.streambert.android.feature.subtitles

import com.streambert.android.core.storage.SecureKeyStore
import com.streambert.android.core.storage.SecureKeys
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SubtitleRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer

    private class FakeKeyStore(
        private val keys: MutableMap<String, String> = mutableMapOf(),
    ) : SecureKeyStore {
        override suspend fun get(key: String): String? = keys[key]
        override suspend fun set(key: String, value: String?) {
            if (value == null) keys.remove(key) else keys[key] = value
        }
        override suspend fun remove(key: String) {
            keys.remove(key)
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
    fun searchesSubdlFirstThenFallsBackToWyzieAndHandlesAuthError() = runTest {
        val keys = FakeKeyStore(mutableMapOf(SecureKeys.SUBDL_API_KEY to "subdl-test-key"))
        val repo = DefaultSubtitleRepository(
            client = OkHttpClient(),
            secureKeyStore = keys,
            cacheDir = tempFolder.root,
            subdlApiBase = server.url("/subdl/search").toString(),
            subdlDownloadBase = server.url("/subdl-dl").toString(),
            wyzieKeyBase = server.url("/wyzie/key").toString(),
            wyzieFreeBase = server.url("/wyzie/free").toString(),
        )

        // 1. SubDL berhasil -> langsung return tanpa memanggil Wyzie
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "status": true,
                  "subtitles": [
                    {
                      "sd_id": 42,
                      "url": "/subtitle/42.zip",
                      "name": "Movie.2024.1080p",
                      "release_name": "Movie.2024.1080p.WEB",
                      "lang": "EN",
                      "author": "Translator",
                      "downloads": 99,
                      "hi": true
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        val subdlRes = repo.search(tmdbId = 550, mediaType = "movie", languageCode = "en")
        assertTrue(subdlRes is SubtitleSearchResult.Success)
        val subdlSuccess = subdlRes as SubtitleSearchResult.Success
        assertEquals(SubtitleProvider.SUBDL, subdlSuccess.provider)
        assertEquals(1, subdlSuccess.items.size)
        assertTrue(subdlSuccess.items[0].isHearingImpaired)
        assertEquals("/subtitle/42.zip", subdlSuccess.items[0].subdlDownloadPath)

        // 2. SubDL gagal -> otomatis fallback ke Wyzie gratis
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [
                  {
                    "url": "/file/movie.id.srt",
                    "display_name": "Indonesian Sync",
                    "language": "id",
                    "isHearingImpaired": false,
                    "isAiTranslated": true,
                    "source": "opensubtitles"
                  }
                ]
                """.trimIndent(),
            ),
        )
        val wyzieRes = repo.search(tmdbId = 1399, mediaType = "tv", season = 1, episode = 2, languageCode = "id")
        assertTrue(wyzieRes is SubtitleSearchResult.Success)
        val wyzieSuccess = wyzieRes as SubtitleSearchResult.Success
        assertEquals(SubtitleProvider.WYZIE, wyzieSuccess.provider)
        assertTrue(wyzieSuccess.items[0].isAiTranslated)
        assertTrue(wyzieSuccess.items[0].directUrl!!.endsWith("/file/movie.id.srt"))

        // 3. Key Wyzie invalid -> menandai isWyzieAuthError = true
        keys.set(SecureKeys.SUBDL_API_KEY, null)
        keys.set(SecureKeys.WYZIE_API_KEY, "bad-wyzie-key")
        server.enqueue(MockResponse().setResponseCode(401))
        val authErr = repo.search(tmdbId = 550, mediaType = "movie")
        assertTrue(authErr is SubtitleSearchResult.Error)
        assertTrue((authErr as SubtitleSearchResult.Error).isWyzieAuthError)
    }

    @Test
    fun downloadsSubdlZipAndWyzieSrtToCacheDirectory() = runTest {
        val repo = DefaultSubtitleRepository(
            client = OkHttpClient(),
            secureKeyStore = FakeKeyStore(),
            cacheDir = tempFolder.root,
            subdlDownloadBase = server.url("/subdl-dl").toString(),
        )

        val srtText = "1\n00:00:01,000 --> 00:00:02,000\nSubDL line\n"
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("movie.en.srt"))
            zos.write(srtText.toByteArray())
            zos.closeEntry()
        }
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(baos.toByteArray())))

        val subdlDownloaded = repo.downloadToCache(
            SubtitleSearchItem(
                id = "subdl_1",
                provider = SubtitleProvider.SUBDL,
                fileName = "movie.en.srt",
                releaseName = "Movie WEB",
                language = "en",
                uploader = "SubDL",
                subdlDownloadPath = "/subtitle/1.zip",
            ),
        ).getOrThrow()

        assertTrue(subdlDownloaded.fileUriString.startsWith("file:"))
        val subdlFile = File(URI(subdlDownloaded.fileUriString))
        assertTrue(subdlFile.exists())
        assertEquals(srtText, subdlFile.readText())

        val vttText = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nWyzie line\n"
        server.enqueue(MockResponse().setResponseCode(200).setBody(vttText))
        val wyzieDownloaded = repo.downloadToCache(
            SubtitleSearchItem(
                id = "wyzie_1",
                provider = SubtitleProvider.WYZIE,
                fileName = "sub.vtt",
                releaseName = "Wyzie VTT",
                language = "id",
                uploader = "Wyzie",
                directUrl = server.url("/subs/id.vtt").toString(),
            ),
        ).getOrThrow()

        assertFalse(wyzieDownloaded.fileName.isBlank())
        assertTrue(wyzieDownloaded.fileName.endsWith(".vtt"))
        assertEquals(vttText, File(URI(wyzieDownloaded.fileUriString)).readText())
    }

    @Test
    fun subtitleLanguageCatalogMatchesExpectedEighteenLanguages() {
        assertEquals(18, SUBTITLE_LANGUAGES.size)
        assertTrue(SUBTITLE_LANGUAGES.any { it.code == "en" && it.label == "English" })
        assertTrue(SUBTITLE_LANGUAGES.any { it.code == "zh-CN" && it.label == "Chinese" })
        assertTrue(SUBTITLE_LANGUAGES.any { it.code == "hu" && it.label == "Hungarian" })
    }
}
