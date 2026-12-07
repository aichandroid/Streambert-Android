package com.streambert.android.feature.downloads

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.core.network.TmdbImageUrl
import com.streambert.android.core.storage.DownloadRecord
import com.streambert.android.core.storage.DownloadStatus
import com.streambert.android.feature.player.PlayerLaunchArgs
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.subtitles.SubtitlePickerSheet

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onPlayOffline: (PlayerLaunchArgs) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.scanLocalFolder(uri.toString())
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.downloadsTitle,
                            color = palette.text,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = strings.downloadsStorageUsed(
                                LocalMediaFileFilter.formatByteCount(uiState.totalStorageBytes),
                            ),
                            color = palette.text3,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    if (uiState.allDownloads.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { confirmDeleteAll = true },
                            border = BorderStroke(1.dp, palette.border),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                tint = palette.accent2,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.deleteAll, color = palette.accent2)
                        }
                    }
                }

                uiState.statusMessage?.let { msg ->
                    Card(
                        onClick = viewModel::dismissMessage,
                        colors = CardDefaults.cardColors(containerColor = palette.surface2),
                        border = BorderStroke(1.dp, palette.border),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = msg,
                            color = palette.accent2,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text(strings.downloadsSearchHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DownloadSortMode.entries, key = { it.name }) { mode ->
                        val sortLabel = when (mode) {
                            DownloadSortMode.DATE -> strings.downloadsSortDate
                            DownloadSortMode.NAME -> strings.downloadsSortName
                            DownloadSortMode.SIZE -> strings.downloadsSortSize
                            DownloadSortMode.TYPE -> strings.downloadsSortType
                        }
                        FilterChip(
                            selected = uiState.sortMode == mode,
                            onClick = { viewModel.setSortMode(mode) },
                            label = { Text(sortLabel) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.accentDim,
                                selectedLabelColor = palette.accent2,
                            ),
                        )
                    }
                }
            }
        }

        if (uiState.visibleDownloads.isEmpty()) {
            item(key = "empty_downloads") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = null,
                            tint = palette.text3,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = if (uiState.searchQuery.isBlank()) {
                                strings.downloadsEmptyTitle
                            } else {
                                strings.downloadsEmptyFilteredTitle
                            },
                            color = palette.text,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = strings.downloadsEmptySubtitle,
                            color = palette.text3,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        } else {
            items(uiState.visibleDownloads, key = { it.downloadId }) { record ->
                DownloadItemCard(
                    record = record,
                    onPlayOffline = {
                        onPlayOffline(
                            PlayerLaunchArgs(
                                mediaType = record.mediaType,
                                tmdbId = record.tmdbId,
                                title = record.title,
                                seasonNumber = record.seasonNumber,
                                episodeNumber = record.episodeNumber,
                                isAnime = record.isAnime,
                                anilistId = record.anilistId,
                                posterPath = record.posterPath,
                                backdropPath = record.backdropPath,
                                episodeTitle = record.episodeTitle,
                                malId = record.malId,
                                offlineDownloadId = record.downloadId,
                            ),
                        )
                    },
                    onPause = { viewModel.pauseDownload(record.downloadId) },
                    onResume = { viewModel.resumeDownload(record.downloadId) },
                    onManageSubtitles = { viewModel.openSubtitlePicker(record.downloadId) },
                    onDelete = { confirmDeleteId = record.downloadId },
                )
            }
        }

        item(key = "local_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.downloadsLocalSection,
                        color = palette.text,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    val localCountText = if (strings.languageCode == "id") {
                        "${uiState.visibleLocalFiles.size} file terdeteksi"
                    } else {
                        "${uiState.visibleLocalFiles.size} file(s) detected"
                    }
                    Text(
                        text = localCountText,
                        color = palette.text3,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                OutlinedButton(
                    onClick = { folderPicker.launch(null) },
                    border = BorderStroke(1.dp, palette.border),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = palette.text,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.downloadsScanFolder, color = palette.text)
                }
            }
        }

        if (uiState.isScanningLocal) {
            item(key = "scanning_local") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(28.dp))
                }
            }
        } else if (uiState.visibleLocalFiles.isNotEmpty()) {
            items(uiState.visibleLocalFiles, key = { it.uriString }) { file ->
                Card(
                    onClick = {
                        onPlayOffline(
                            PlayerLaunchArgs(
                                mediaType = "movie",
                                tmdbId = 0,
                                title = file.displayName,
                                localMediaUri = file.uriString,
                            ),
                        )
                    },
                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = palette.accent2,
                            modifier = Modifier.size(28.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.displayName,
                                color = palette.text,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val dur = LocalMediaFileFilter.formatDurationMs(file.durationMs)
                            val size = LocalMediaFileFilter.formatByteCount(file.sizeBytes)
                            Text(
                                text = if (dur.isNotBlank()) "$dur · $size" else size,
                                color = palette.text3,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = strings.downloadsPlayLocal,
                            tint = palette.text,
                        )
                    }
                }
            }
        }
    }

    confirmDeleteId?.let { targetId ->
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            containerColor = palette.surface,
            title = { Text(strings.downloadsDeleteTitle, color = palette.text) },
            text = { Text(strings.downloadsDeleteBody, color = palette.text2) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteDownload(targetId)
                        confirmDeleteId = null
                    },
                ) {
                    Text(strings.delete, color = palette.accent2)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) {
                    Text(strings.cancel, color = palette.text)
                }
            },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            containerColor = palette.surface,
            title = { Text(strings.downloadsDeleteAllTitle, color = palette.text) },
            text = { Text(strings.downloadsDeleteAllBody, color = palette.text2) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteAllDownloads()
                        confirmDeleteAll = false
                    },
                ) {
                    Text(strings.deleteAll, color = palette.accent2)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text(strings.cancel, color = palette.text)
                }
            },
        )
    }

    val activeSubTarget = uiState.allDownloads.firstOrNull { it.downloadId == uiState.subtitleSheetDownloadId }
    if (activeSubTarget != null) {
        SubtitlePickerSheet(
            subtitlesEnabled = true,
            attachedTracks = activeSubTarget.subtitles.map {
                SubtitleTrack(url = it.fileUriString, lang = it.language, label = it.label)
            },
            activeSubtitleUrl = activeSubTarget.subtitles.firstOrNull()?.fileUriString,
            selectedLanguageCode = uiState.subtitleSearchLanguage.ifBlank { null },
            isSearching = uiState.isSearchingSubtitles,
            searchError = uiState.subtitleSearchError,
            searchResults = uiState.subtitleSearchResults,
            downloadingId = uiState.downloadingSubtitleId,
            onToggleSubtitles = {},
            onSelectLanguage = { viewModel.searchSubtitlesForDownload(it) },
            onRefreshSearch = {
                viewModel.searchSubtitlesForDownload(uiState.subtitleSearchLanguage.ifBlank { null })
            },
            onSelectAttachedTrack = {},
            onDownloadAndAttach = { viewModel.downloadAndAttachSubtitle(it) },
            onDismiss = viewModel::closeSubtitlePicker,
        )
    }
}

@Composable
private fun DownloadItemCard(
    record: DownloadRecord,
    onPlayOffline: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onManageSubtitles: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val thumbUrl = TmdbImageUrl.url(record.backdropPath ?: record.posterPath, "w300")

    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surface2),
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumbUrl != null) {
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = record.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Rounded.Movie, contentDescription = null, tint = palette.text3)
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = record.title,
                        color = palette.text,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val strings = LocalAppStrings.current
                    val meta = buildString {
                        if (record.mediaType == "tv") {
                            append(strings.downloadsEpisodeMeta(record.seasonNumber, record.episodeNumber))
                        }
                        append(
                            when (record.status) {
                                DownloadStatus.QUEUED -> strings.downloadsStatusQueued
                                DownloadStatus.DOWNLOADING -> strings.downloadsStatusDownloading
                                DownloadStatus.PAUSED -> strings.downloadsStatusPaused
                                DownloadStatus.COMPLETED -> strings.downloadsStatusCompleted
                                DownloadStatus.FAILED -> strings.downloadsStatusFailed
                            },
                        )
                        if (record.bytesDownloaded > 0L) {
                            append(" · ")
                            append(LocalMediaFileFilter.formatByteCount(record.bytesDownloaded))
                        }
                    }
                    Text(
                        text = meta,
                        color = palette.text3,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                    record.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                        Text(
                            text = err,
                            color = palette.accent2,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }

                val strings = LocalAppStrings.current
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = strings.downloadsDeleteDesc,
                        tint = palette.text3,
                    )
                }
            }

            if (record.status == DownloadStatus.QUEUED ||
                record.status == DownloadStatus.DOWNLOADING ||
                record.status == DownloadStatus.PAUSED
            ) {
                LinearProgressIndicator(
                    progress = { (record.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = palette.accent,
                    trackColor = palette.surface3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val strings = LocalAppStrings.current
                when (record.status) {
                    DownloadStatus.COMPLETED -> {
                        Button(
                            onClick = onPlayOffline,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.downloadsPlayOffline)
                        }
                        OutlinedButton(
                            onClick = onManageSubtitles,
                            border = BorderStroke(1.dp, palette.border),
                        ) {
                            Icon(Icons.Rounded.ClosedCaption, contentDescription = null, tint = palette.text, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.downloadsSubCount(record.subtitles.size), color = palette.text)
                        }
                    }
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        OutlinedButton(
                            onClick = onPause,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, tint = palette.text, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.downloadsPausePct(record.progressPercent), color = palette.text)
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        Button(
                            onClick = onResume,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.resume, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
