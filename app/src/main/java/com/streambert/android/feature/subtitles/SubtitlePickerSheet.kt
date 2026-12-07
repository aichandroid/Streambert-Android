package com.streambert.android.feature.subtitles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.feature.player.model.SubtitleTrack
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitlePickerSheet(
    subtitlesEnabled: Boolean,
    attachedTracks: List<SubtitleTrack>,
    activeSubtitleUrl: String?,
    selectedLanguageCode: String?,
    isSearching: Boolean,
    searchError: String?,
    searchResults: List<SubtitleSearchItem>,
    downloadingId: String?,
    onToggleSubtitles: () -> Unit,
    onSelectLanguage: (String?) -> Unit,
    onRefreshSearch: () -> Unit,
    onSelectAttachedTrack: (SubtitleTrack) -> Unit,
    onDownloadAndAttach: (SubtitleSearchItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ClosedCaption,
                        contentDescription = null,
                        tint = palette.accent2,
                    )
                    Text(
                        text = strings.subSheetTitle,
                        color = palette.text,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (subtitlesEnabled) strings.subOn else strings.subOff,
                        color = palette.text2,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Switch(
                        checked = subtitlesEnabled,
                        onCheckedChange = { onToggleSubtitles() },
                    )
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                item(key = "all_langs") {
                    FilterChip(
                        selected = selectedLanguageCode == null,
                        onClick = { onSelectLanguage(null) },
                        label = { Text(strings.subAll) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.accentDim,
                            selectedLabelColor = palette.accent2,
                        ),
                    )
                }
                items(SUBTITLE_LANGUAGES, key = { it.code }) { lang ->
                    FilterChip(
                        selected = selectedLanguageCode == lang.code,
                        onClick = { onSelectLanguage(lang.code) },
                        label = { Text(lang.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.accentDim,
                            selectedLabelColor = palette.accent2,
                        ),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (attachedTracks.isNotEmpty()) {
                    item(key = "header_attached") {
                        Text(
                            text = strings.subAttachedSection,
                            color = palette.text2,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    items(attachedTracks, key = { "track_${it.url}" }) { track ->
                        val isActive = track.url == activeSubtitleUrl
                        Card(
                            onClick = { onSelectAttachedTrack(track) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isActive) palette.accentDim else palette.surface2,
                            ),
                            border = BorderStroke(1.dp, if (isActive) palette.accent else palette.border),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = track.label?.takeIf { it.isNotBlank() }
                                        ?: track.lang.uppercase(Locale.US),
                                    color = palette.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isActive) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = strings.subActiveBadge,
                                        tint = palette.accent2,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                    item(key = "divider_online") {
                        HorizontalDivider(
                            color = palette.border,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                }

                item(key = "header_online") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.subSearchOnline,
                            color = palette.text2,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        IconButton(onClick = onRefreshSearch, enabled = !isSearching) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = strings.subReloadSearch,
                                tint = palette.accent2,
                            )
                        }
                    }
                }

                when {
                    isSearching -> {
                        item(key = "searching_indicator") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(28.dp))
                            }
                        }
                    }

                    searchError != null -> {
                        item(key = "search_error") {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = palette.surface2),
                                border = BorderStroke(1.dp, palette.border),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = searchError,
                                        color = palette.text2,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = onRefreshSearch) {
                                        Text(strings.retry, color = palette.accent2)
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        items(searchResults, key = { it.id }) { item ->
                            SubtitleResultRow(
                                item = item,
                                isDownloading = downloadingId == item.id,
                                onClick = { onDownloadAndAttach(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleResultRow(
    item: SubtitleSearchItem,
    isDownloading: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val isSubDl = item.provider == SubtitleProvider.SUBDL
    val badgeBg = if (isSubDl) Color(0x266395FF) else Color(0x26B482FF)
    val badgeFg = if (isSubDl) Color(0xFF6395FF) else Color(0xFFB482FF)

    Card(
        onClick = { if (!isDownloading) onClick() },
        colors = CardDefaults.cardColors(containerColor = palette.surface2),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.releaseName,
                    color = palette.text,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.provider.label.uppercase(Locale.US),
                        color = badgeFg,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(badgeBg, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    if (item.language.isNotBlank()) {
                        Text(
                            text = item.language.uppercase(Locale.US),
                            color = palette.text3,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (item.isHearingImpaired) {
                        SubtitleFlagBadge("HI")
                    }
                    if (item.isAiTranslated) {
                        SubtitleFlagBadge("AI")
                    }
                }
            }

            Spacer(modifier = Modifier.width(4.dp))
            if (isDownloading) {
                CircularProgressIndicator(
                    color = palette.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = strings.subAttachBtn,
                    tint = palette.accent2,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun SubtitleFlagBadge(text: String) {
    val palette = LocalStreambertPalette.current
    Text(
        text = text,
        color = palette.text2,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(palette.surface3, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
