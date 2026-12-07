package com.streambert.android.feature.subtitles

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SubtitleZipExtractorTest {

    private fun buildZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun extractsValidSubtitlesAndSanitizesTraversalPaths() {
        val srtBytes = "1\n00:00:01,000 --> 00:00:03,000\nHalo dunia\n".toByteArray()
        val zipBytes = buildZip(
            "notes/readme.txt" to "ignore".toByteArray(),
            "../../evil/../Frieren Ep 01.en.srt" to srtBytes,
        )

        val extracted = SubtitleZipExtractor.extractFirstSubtitle(zipBytes)
        assertNotNull(extracted)
        assertEquals("Frieren_Ep_01.en.srt", extracted!!.fileName)
        assertEquals("srt", extracted.extension)
        assertArrayEquals(srtBytes, extracted.bytes)
    }

    @Test
    fun ignoresDisallowedExtensionsAndReturnsNullWhenEmpty() {
        val noSubZip = buildZip(
            "payload.exe" to byteArrayOf(1, 2, 3),
            "folder/" to ByteArray(0),
            "info.nfo" to "metadata".toByteArray(),
        )
        assertNull(SubtitleZipExtractor.extractFirstSubtitle(noSubZip))
        assertNull(SubtitleZipExtractor.extractFirstSubtitle(ByteArray(0)))
    }

    @Test
    fun rejectsZipBombExceedingDecompressedLimit() {
        val oversized = ByteArray(1024) { 'A'.code.toByte() }
        val zipBytes = buildZip("huge.vtt" to oversized)

        assertThrows(ZipBombException::class.java) {
            SubtitleZipExtractor.extractFirstSubtitle(zipBytes, maxOutputBytes = 512L)
        }
    }
}
