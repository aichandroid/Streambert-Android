package com.streambert.android.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.feature.player.adblock.BlockStatsSnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedStatsSheet(
    stats: BlockStatsSnapshot,
    onResetSession: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val topDomains = stats.allTimeDomains.entries
        .sortedByDescending { it.value }
        .take(25)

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
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = palette.accent2,
                    )
                    Text(
                        text = strings.blockedStatsTitle,
                        color = palette.text,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                OutlinedButton(
                    onClick = onResetSession,
                    border = BorderStroke(1.dp, palette.border),
                ) {
                    Text(strings.blockedStatsResetSession, color = palette.text)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatSummaryBox(
                    label = strings.blockedStatsSessionLabel,
                    value = stats.sessionTotal.toString(),
                    modifier = Modifier.weight(1f),
                )
                StatSummaryBox(
                    label = strings.blockedStatsAllTimeLabel,
                    value = stats.allTimeTotal.toString(),
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(color = palette.border)

            Text(
                text = strings.blockedStatsTopDomains,
                color = palette.text2,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )

            if (topDomains.isEmpty()) {
                Text(
                    text = strings.blockedStatsEmptySession,
                    color = palette.text3,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(topDomains, key = { it.key }) { (domain, count) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = domain,
                                color = palette.text,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            val countLabel = if (strings.languageCode == "id") "$count blokir" else "$count blocked"
                            Text(
                                text = countLabel,
                                color = palette.accent2,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatSummaryBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStreambertPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface2),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, color = palette.text3, style = MaterialTheme.typography.labelSmall)
            Text(
                text = value,
                color = palette.text,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
