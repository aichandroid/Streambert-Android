package com.streambert.android.feature.downloads

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class LocalVideoFile(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val lastModifiedMs: Long,
)

object LocalMediaFileFilter {
    val SUPPORTED_EXTENSIONS: Set<String> = setOf(
        "mp4",
        "mkv",
        "webm",
        "mov",
        "avi",
        "m4v",
        "ts",
        "m2ts",
    )

    fun isSupportedVideoFileName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in SUPPORTED_EXTENSIONS
    }

    fun formatByteCount(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatDurationMs(ms: Long): String {
        if (ms <= 0L) return ""
        val totalSecs = ms / 1000L
        val h = totalSecs / 3600L
        val m = (totalSecs % 3600L) / 60L
        val s = totalSecs % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }
}

interface LocalMediaScanner {
    suspend fun scanTreeUri(treeUriString: String): List<LocalVideoFile>
}

class AndroidSafLocalMediaScanner(
    context: Context,
) : LocalMediaScanner {
    private val appContext = context.applicationContext

    override suspend fun scanTreeUri(treeUriString: String): List<LocalVideoFile> = withContext(Dispatchers.IO) {
        if (treeUriString.isBlank()) return@withContext emptyList()
        val root = runCatching {
            DocumentFile.fromTreeUri(appContext, Uri.parse(treeUriString))
        }.getOrNull() ?: return@withContext emptyList()

        val found = mutableListOf<LocalVideoFile>()
        walkDirectory(root, depth = 0, out = found)
        found.sortedByDescending { it.lastModifiedMs }
    }

    private fun walkDirectory(
        dir: DocumentFile,
        depth: Int,
        out: MutableList<LocalVideoFile>,
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES || !dir.isDirectory) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (out.size >= MAX_FILES) break
            if (child.isDirectory) {
                walkDirectory(child, depth + 1, out)
            } else if (child.isFile) {
                val name = child.name.orEmpty()
                if (LocalMediaFileFilter.isSupportedVideoFileName(name)) {
                    out.add(
                        LocalVideoFile(
                            uriString = child.uri.toString(),
                            displayName = name,
                            sizeBytes = child.length().coerceAtLeast(0L),
                            durationMs = extractDurationMs(child.uri),
                            lastModifiedMs = child.lastModified().coerceAtLeast(0L),
                        ),
                    )
                }
            }
        }
    }

    private fun extractDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private companion object {
        const val MAX_DEPTH = 3
        const val MAX_FILES = 500
    }
}
