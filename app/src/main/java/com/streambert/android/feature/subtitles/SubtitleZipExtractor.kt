package com.streambert.android.feature.subtitles

import com.streambert.android.core.i18n.AppLanguageHolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipInputStream

class ZipBombException(message: String) : IOException(message)

data class ExtractedSubtitle(
    val fileName: String,
    val extension: String,
    val bytes: ByteArray,
)

/**
 * Mengekstrak file subtitle pertama yang diizinkan dari arsip ZIP SubDL
 * dengan batas ukuran hasil dekompresi 10 MB untuk mencegah zip-bomb.
 */
object SubtitleZipExtractor {
    const val MAX_DECOMPRESSED_BYTES: Long = 10L * 1024L * 1024L
    val ALLOWED_EXTENSIONS: Set<String> = setOf("srt", "vtt", "ass", "ssa")

    private val SAFE_NAME_REGEX = Regex("[^A-Za-z0-9._-]")

    fun extractFirstSubtitle(
        zipBytes: ByteArray,
        maxOutputBytes: Long = MAX_DECOMPRESSED_BYTES,
    ): ExtractedSubtitle? {
        if (zipBytes.isEmpty()) return null

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                try {
                    if (entry.isDirectory) continue

                    val rawBaseName = entry.name
                        .replace('\\', '/')
                        .substringAfterLast('/')
                    val ext = rawBaseName.substringAfterLast('.', "").lowercase(Locale.US)
                    if (ext !in ALLOWED_EXTENSIONS) continue

                    if (entry.size > maxOutputBytes) {
                        throw ZipBombException(AppLanguageHolder.strings.zipDecompressLimitExceeded)
                    }

                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var totalRead = 0L
                    while (true) {
                        val count = zis.read(buffer)
                        if (count <= 0) break
                        totalRead += count
                        if (totalRead > maxOutputBytes) {
                            throw ZipBombException(
                                AppLanguageHolder.strings.zipArchiveExceedsMb(
                                    maxOutputBytes / (1024 * 1024),
                                ),
                            )
                        }
                        out.write(buffer, 0, count)
                    }

                    val safeName = sanitizeBaseName(rawBaseName, ext)
                    return ExtractedSubtitle(
                        fileName = safeName,
                        extension = ext,
                        bytes = out.toByteArray(),
                    )
                } finally {
                    zis.closeEntry()
                }
            }
        }
        return null
    }

    private fun sanitizeBaseName(rawBaseName: String, ext: String): String {
        val cleaned = rawBaseName
            .replace("..", "")
            .replace(SAFE_NAME_REGEX, "_")
            .trimStart('.')
        return if (cleaned.isBlank()) "subtitle.$ext" else cleaned
    }
}
