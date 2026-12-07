package com.streambert.android.feature.library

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.core.network.TmdbImageUrl
import com.streambert.android.core.storage.SavedItem
import com.streambert.android.core.storage.WatchHistoryItem
import com.streambert.android.core.storage.WatchKeyBuilder
import com.streambert.android.core.storage.WatchProgressItem
import com.streambert.android.feature.player.PlayerLaunchArgs

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onSelectMedia: (mediaType: String, tmdbId: Int) -> Unit,
    onResumeMedia: (PlayerLaunchArgs) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmClearHistory by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Text(
            text = strings.libraryTitle,
            color = palette.text,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        )

        TabRow(
            selectedTabIndex = uiState.selectedTab.ordinal,
            containerColor = palette.surface,
            contentColor = palette.accent2,
        ) {
            LibraryTab.entries.forEach { tab ->
                val tabLabel = when (tab) {
                    LibraryTab.WATCHLIST -> strings.libraryTabWatchlist
                    LibraryTab.CONTINUE -> strings.libraryTabContinue
                    LibraryTab.HISTORY -> strings.libraryTabHistory
                }
                Tab(
                    selected = uiState.selectedTab == tab,
                    onClick = { viewModel.selectTab(tab) },
                    text = { Text(tabLabel, maxLines = 1) },
                )
            }
        }

        when (uiState.selectedTab) {
            LibraryTab.WATCHLIST -> {
                WatchlistContent(
                    items = uiState.watchlist,
                    sortMode = uiState.sortMode,
                    restrictedKeys = uiState.restrictedKeys,
                    onSortChange = viewModel::setSortMode,
                    onMove = viewModel::moveWatchlistItem,
                    onRemove = viewModel::removeWatchlistItem,
                    onSelectMedia = onSelectMedia,
                )
            }

            LibraryTab.CONTINUE -> {
                ContinueContent(
                    items = uiState.continueWatching,
                    restrictedKeys = uiState.restrictedKeys,
                    onResumeMedia = onResumeMedia,
                    onSelectMedia = onSelectMedia,
                )
            }

            LibraryTab.HISTORY -> {
                HistoryContent(
                    items = uiState.history,
                    restrictedKeys = uiState.restrictedKeys,
                    onSelectMedia = onSelectMedia,
                    onDeleteOne = viewModel::removeHistoryItem,
                    onRequestClearAll = { confirmClearHistory = true },
                )
            }
        }
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            containerColor = palette.surface,
            title = { Text(strings.libraryClearAllHistoryTitle, color = palette.text) },
            text = { Text(strings.libraryClearAllHistoryBody, color = palette.text2) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory()
                        confirmClearHistory = false
                    },
                ) {
                    Text(strings.delete, color = palette.accent2)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) {
                    Text(strings.cancel, color = palette.text)
                }
            },
        )
    }
}

@Composable
private fun WatchlistContent(
    items: List<SavedItem>,
    sortMode: WatchlistSortMode,
    restrictedKeys: Set<String>,
    onSortChange: (WatchlistSortMode) -> Unit,
    onMove: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onSelectMedia: (String, Int) -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "sort_row") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(WatchlistSortMode.entries, key = { it.name }) { mode ->
                    val modeLabel = when (mode) {
                        WatchlistSortMode.MANUAL -> strings.librarySortManual
                        WatchlistSortMode.DATE -> strings.librarySortDate
                        WatchlistSortMode.TITLE -> strings.librarySortTitle
                        WatchlistSortMode.RATING -> strings.librarySortRating
                    }
                    FilterChip(
                        selected = sortMode == mode,
                        onClick = { onSortChange(mode) },
                        label = { Text(modeLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.accentDim,
                            selectedLabelColor = palette.accent2,
                        ),
                    )
                }
            }
        }

        if (items.isEmpty()) {
            item(key = "empty_watchlist") {
                LibraryEmptyCard(
                    icon = Icons.Rounded.BookmarkBorder,
                    title = strings.libraryEmptyWatchlistTitle,
                    subtitle = strings.libraryEmptyWatchlistSubtitle,
                )
            }
        } else {
            itemsIndexed(items, key = { _, item -> item.itemKey }) { idx, item ->
                val isRestricted = item.itemKey in restrictedKeys
                Card(
                    onClick = { onSelectMedia(item.mediaType, item.tmdbId) },
                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PosterThumbnail(posterPath = item.posterPath, title = item.title, isRestricted = isRestricted)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = item.title,
                                color = palette.text,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildString {
                                append(if (item.mediaType == "tv") strings.seriesLabel else strings.movieLabel)
                                item.releaseYear?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                                if (isRestricted) append(strings.libraryRestrictedSuffix)
                            }
                            Text(
                                text = meta,
                                color = if (isRestricted) palette.accent2 else palette.text3,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }

                        if (sortMode == WatchlistSortMode.MANUAL) {
                            IconButton(
                                onClick = { onMove(item.itemKey, true) },
                                enabled = idx > 0,
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Naikkan", tint = palette.text2)
                            }
                            IconButton(
                                onClick = { onMove(item.itemKey, false) },
                                enabled = idx < items.lastIndex,
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Turunkan", tint = palette.text2)
                            }
                        }

                        IconButton(onClick = { onRemove(item.itemKey) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.libraryRemoveBookmark, tint = palette.text3)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueContent(
    items: List<WatchProgressItem>,
    restrictedKeys: Set<String>,
    onResumeMedia: (PlayerLaunchArgs) -> Unit,
    onSelectMedia: (String, Int) -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (items.isEmpty()) {
            item(key = "empty_continue") {
                LibraryEmptyCard(
                    icon = Icons.Rounded.PlayArrow,
                    title = strings.libraryEmptyContinueTitle,
                    subtitle = strings.libraryEmptyContinueSubtitle,
                )
            }
        } else {
            items(items, key = { it.progressKey }) { item ->
                val isRestricted = WatchKeyBuilder.mediaKey(item.mediaType, item.tmdbId) in restrictedKeys
                Card(
                    onClick = { onSelectMedia(item.mediaType, item.tmdbId) },
                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PosterThumbnail(posterPath = item.posterPath, title = item.title, isRestricted = isRestricted)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = item.title,
                                    color = palette.text,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = if (item.mediaType == "tv") {
                                    strings.homeProgressEpisode(item.seasonNumber, item.episodeNumber, item.progressPercent)
                                } else {
                                    strings.homeProgressPct(item.progressPercent)
                                }
                                Text(text = sub, color = palette.text3, style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(
                                onClick = {
                                    onResumeMedia(
                                        PlayerLaunchArgs(
                                            mediaType = item.mediaType,
                                            tmdbId = item.tmdbId,
                                            title = item.title,
                                            seasonNumber = item.seasonNumber,
                                            episodeNumber = item.episodeNumber,
                                            isAnime = item.isAnime,
                                            startPositionMs = item.positionMs,
                                            anilistId = item.anilistId,
                                            posterPath = item.posterPath,
                                            backdropPath = item.backdropPath,
                                            episodeTitle = item.episodeTitle,
                                            malId = item.malId,
                                        ),
                                    )
                                },
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = strings.resume, tint = palette.accent2)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                            color = palette.accent,
                            trackColor = palette.surface3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryContent(
    items: List<WatchHistoryItem>,
    restrictedKeys: Set<String>,
    onSelectMedia: (String, Int) -> Unit,
    onDeleteOne: (String) -> Unit,
    onRequestClearAll: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (items.isNotEmpty()) {
            item(key = "history_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(
                        onClick = onRequestClearAll,
                        border = BorderStroke(1.dp, palette.border),
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = palette.accent2, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.libraryClearHistoryCta, color = palette.accent2)
                    }
                }
            }
        }

        if (items.isEmpty()) {
            item(key = "empty_history") {
                LibraryEmptyCard(
                    icon = Icons.Rounded.History,
                    title = strings.libraryEmptyHistoryTitle,
                    subtitle = strings.libraryEmptyHistorySubtitle,
                )
            }
        } else {
            items(items, key = { it.itemKey }) { item ->
                val isRestricted = item.itemKey in restrictedKeys
                Card(
                    onClick = { onSelectMedia(item.mediaType, item.tmdbId) },
                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PosterThumbnail(posterPath = item.posterPath, title = item.title, isRestricted = isRestricted)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.title,
                                color = palette.text,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = if (item.mediaType == "tv") {
                                strings.libraryHistoryLast(item.lastSeasonNumber, item.lastEpisodeNumber)
                            } else {
                                strings.movieLabel
                            }
                            Text(text = sub, color = palette.text3, style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { onDeleteOne(item.itemKey) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.libraryRemoveHistory, tint = palette.text3)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterThumbnail(
    posterPath: String?,
    title: String,
    isRestricted: Boolean,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val url = TmdbImageUrl.url(posterPath, "w185")

    Box(
        modifier = Modifier
            .width(54.dp)
            .height(78.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surface2),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(Icons.Rounded.Movie, contentDescription = null, tint = palette.text3)
        }
        if (isRestricted) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                    .padding(2.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = strings.detailAgeRestricted,
                    tint = palette.accent2,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryEmptyCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    val palette = LocalStreambertPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = palette.text3, modifier = Modifier.size(34.dp))
            Text(title, color = palette.text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = palette.text3, style = MaterialTheme.typography.bodySmall)
        }
    }
}
