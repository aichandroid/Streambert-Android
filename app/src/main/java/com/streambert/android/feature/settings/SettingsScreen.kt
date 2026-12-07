package com.streambert.android.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.streambert.android.BuildConfig
import com.streambert.android.R
import com.streambert.android.core.designsystem.AccentPreset
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.designsystem.ThemePreset
import com.streambert.android.core.i18n.AppStrings
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.core.network.AgeRatingCatalog
import com.streambert.android.core.storage.AniSkipMode
import com.streambert.android.core.storage.HomeRowIds
import com.streambert.android.feature.detail.TrailerInvidiousRegistry
import com.streambert.android.feature.player.source.PlayerSourceRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onAppResetCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var showBlockedStats by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showLicenseDialog by remember { mutableStateOf(false) }
    var invidiousDraft by remember(uiState.playback.invidiousBaseUrl) {
        mutableStateOf(uiState.playback.invidiousBaseUrl)
    }
    var pendingNotificationEnable by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadSecretsAndStorage()
    }

    LaunchedEffect(uiState.appResetCompleted) {
        if (uiState.appResetCompleted) {
            viewModel.consumeAppResetCompleted()
            onAppResetCompleted()
        }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        pendingNotificationEnable?.invoke()
        pendingNotificationEnable = null
        if (!granted) {
            viewModel.reportStatus(strings.settingsNotifPermHint)
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val payload = viewModel.exportBackupJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error(strings.settingsWriteFileErr)
                }
            }.onSuccess {
                viewModel.reportStatus(strings.settingsExportOk)
            }.onFailure { err ->
                viewModel.reportError(err.message ?: strings.settingsExportErr)
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    } ?: error(strings.settingsReadFileErr)
                }
            }.onSuccess { rawJson ->
                viewModel.importBackupJson(rawJson)
            }.onFailure { err ->
                viewModel.reportError(err.message ?: strings.settingsOpenFileErr)
            }
        }
    }

    val scheduledBackupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
        viewModel.updateScheduledBackup(folderUri = uri.toString())
        viewModel.reportStatus(strings.settingsBackupFolderSelected)
    }

    fun requestNotificationAndRun(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotificationEnable = action
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = strings.settingsTitle,
                color = palette.text,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        if (!uiState.statusMessage.isNullOrBlank() || !uiState.errorMessage.isNullOrBlank()) {
            item {
                val isError = !uiState.errorMessage.isNullOrBlank()
                val textMsg = uiState.errorMessage ?: uiState.statusMessage.orEmpty()
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else palette.accentDim,
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (isError) MaterialTheme.colorScheme.error else palette.accent.copy(alpha = 0.4f),
                    ),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = textMsg,
                            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else palette.text,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::dismissBanner) {
                            Text(strings.settingsDismiss)
                        }
                    }
                }
            }
        }

        // 1. API Keys & TMDB Metadata
        item {
            SettingsSectionCard(
                title = strings.settingsApiSectionTitle,
                icon = Icons.Rounded.Key,
            ) {
                MaskedKeyField(
                    label = strings.settingsTmdbTokenLabel,
                    value = uiState.tmdbKeyInput,
                    onValueChange = viewModel::onTmdbKeyChanged,
                    strings = strings,
                )
                Button(
                    onClick = viewModel::saveAndVerifyTmdbKey,
                    enabled = !uiState.isValidatingTmdb,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                ) {
                    if (uiState.isValidatingTmdb) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(strings.settingsVerifySaveTmdb)
                }

                HorizontalDivider(color = palette.border)

                MaskedKeyField(
                    label = strings.settingsSubdlKeyLabel,
                    value = uiState.subdlKeyInput,
                    onValueChange = viewModel::onSubdlKeyChanged,
                    strings = strings,
                )
                MaskedKeyField(
                    label = strings.settingsWyzieKeyLabel,
                    value = uiState.wyzieKeyInput,
                    onValueChange = viewModel::onWyzieKeyChanged,
                    strings = strings,
                )
                OutlinedButton(onClick = viewModel::saveSubtitleKeys) {
                    Text(strings.settingsSaveSubKeys)
                }

                HorizontalDivider(color = palette.border)

                Text(
                    text = strings.settingsTmdbLangTitle,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SettingsViewModel.TMDB_LANGUAGES, key = { it.code }) { opt ->
                        SettingsChoiceChip(
                            label = opt.label,
                            selected = uiState.appearance.tmdbLanguage == opt.code,
                            onClick = { viewModel.setTmdbLanguage(opt.code) },
                        )
                    }
                }
            }
        }

        // 2. Theme, UI Language & Home Layout
        item {
            SettingsSectionCard(
                title = strings.settingsThemeLayoutTitle,
                icon = Icons.Rounded.Palette,
            ) {
                Text(
                    text = strings.settingsThemePresets,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        ThemePreset.entries.filter { it != ThemePreset.CUSTOM },
                        key = { it.id },
                    ) { preset ->
                        SettingsChoiceChip(
                            label = preset.label,
                            selected = uiState.appearance.themeId == preset.id,
                            onClick = { viewModel.setTheme(preset.id) },
                        )
                    }
                }

                Text(
                    text = strings.settingsAccentColors,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(AccentPreset.entries, key = { it.id }) { accent ->
                        val selected = uiState.appearance.accentId == accent.id
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accent.color)
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) palette.text else palette.border,
                                    shape = CircleShape,
                                )
                                .clickable { viewModel.setAccent(accent.id) },
                        )
                    }
                }

                Text(
                    text = strings.settingsUiLanguage,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SettingsViewModel.UI_LANGUAGES, key = { it.code }) { lang ->
                        SettingsChoiceChip(
                            label = lang.label,
                            selected = uiState.appearance.appLanguage == lang.code,
                            onClick = { viewModel.setAppLanguage(lang.code) },
                        )
                    }
                }

                val scaleText = String.format(Locale.US, "%.2fx", uiState.appearance.fontScale)
                Text(
                    text = strings.settingsFontScale(scaleText),
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = uiState.appearance.fontScale,
                    onValueChange = viewModel::setFontScale,
                    valueRange = 0.85f..1.30f,
                )

                SettingsSwitchRow(
                    title = strings.settingsCompactTitle,
                    subtitle = strings.settingsCompactSub,
                    checked = uiState.appearance.compactMode,
                    onCheckedChange = viewModel::setCompactMode,
                )
                SettingsSwitchRow(
                    title = strings.settingsReduceAnimTitle,
                    subtitle = strings.settingsReduceAnimSub,
                    checked = uiState.appearance.reduceAnimations,
                    onCheckedChange = viewModel::setReduceAnimations,
                )

                HorizontalDivider(color = palette.border)
                Text(
                    text = strings.settingsHomeRowsTitle,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                val order = uiState.playback.homeRowOrder.ifEmpty { HomeRowIds.DEFAULT_ORDER }
                order.forEachIndexed { index, rowId ->
                    val visible = uiState.playback.homeRowVisible[rowId] ?: true
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = homeRowLabel(rowId, strings),
                            color = palette.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { viewModel.moveHomeRow(rowId, -1) },
                            enabled = index > 0,
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = null)
                        }
                        IconButton(
                            onClick = { viewModel.moveHomeRow(rowId, 1) },
                            enabled = index < order.lastIndex,
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = null)
                        }
                        Switch(
                            checked = visible,
                            onCheckedChange = { viewModel.toggleHomeRowVisibility(rowId, it) },
                        )
                    }
                }
            }
        }

        // 3. Playback, Trailers & Parental Control
        item {
            SettingsSectionCard(
                title = strings.settingsPlaybackParentalTitle,
                icon = Icons.Rounded.PlayCircle,
            ) {
                Text(
                    text = strings.settingsDefaultSource,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PlayerSourceRegistry.SOURCES, key = { it.id }) { source ->
                        SettingsChoiceChip(
                            label = source.label,
                            selected = uiState.playback.defaultSourceId == source.id,
                            onClick = { viewModel.setDefaultSourceId(source.id) },
                        )
                    }
                }

                Text(
                    text = strings.settingsDefaultAnimeAudio,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsChoiceChip(
                        label = strings.settingsSubOption,
                        selected = uiState.playback.defaultDubMode == "sub",
                        onClick = { viewModel.setDefaultDubMode("sub") },
                    )
                    SettingsChoiceChip(
                        label = strings.settingsDubOption,
                        selected = uiState.playback.defaultDubMode == "dub",
                        onClick = { viewModel.setDefaultDubMode("dub") },
                    )
                }

                Text(
                    text = strings.settingsPrefSubLang,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SettingsViewModel.SUBTITLE_LANGUAGES, key = { it.code }) { sub ->
                        SettingsChoiceChip(
                            label = sub.label,
                            selected = uiState.playback.preferredSubtitleLang == sub.code,
                            onClick = { viewModel.setPreferredSubtitleLang(sub.code) },
                        )
                    }
                }

                Text(
                    text = strings.settingsAniSkipMode,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AniSkipMode.entries, key = { it.id }) { mode ->
                        SettingsChoiceChip(
                            label = strings.aniSkipLabel(mode),
                            selected = uiState.playback.aniSkipMode == mode,
                            onClick = { viewModel.setAniSkipMode(mode) },
                        )
                    }
                }

                Text(
                    text = strings.settingsWatchedThreshold(uiState.playback.watchedThresholdSeconds),
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = uiState.playback.watchedThresholdSeconds.toFloat(),
                    onValueChange = { viewModel.setWatchedThreshold(it.roundToInt()) },
                    valueRange = 5f..120f,
                )

                SettingsSwitchRow(
                    title = strings.settingsAutoplayNextTitle,
                    subtitle = strings.settingsAutoplayNextSub,
                    checked = uiState.playback.autoplayNextEnabled,
                    onCheckedChange = viewModel::setAutoplayNextEnabled,
                )

                if (uiState.playback.autoplayNextEnabled) {
                    Text(
                        text = strings.settingsAutoplayCountdown(uiState.playback.autoplayCountdownSeconds),
                        color = palette.text2,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Slider(
                        value = uiState.playback.autoplayCountdownSeconds.toFloat(),
                        onValueChange = { viewModel.setAutoplayCountdownSeconds(it.roundToInt()) },
                        valueRange = 0f..20f,
                    )
                }

                HorizontalDivider(color = palette.border)

                OutlinedTextField(
                    value = invidiousDraft,
                    onValueChange = { invidiousDraft = it },
                    label = { Text(strings.settingsInvidiousUrlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val instances = listOf(TrailerInvidiousRegistry.DEFAULT_BASE_URL) +
                        TrailerInvidiousRegistry.FALLBACK_INSTANCES.take(3)
                    items(instances, key = { it }) { base ->
                        SettingsChoiceChip(
                            label = base.removePrefix("https://"),
                            selected = invidiousDraft == base,
                            onClick = {
                                invidiousDraft = base
                                viewModel.setInvidiousBaseUrl(base)
                            },
                        )
                    }
                }
                OutlinedButton(onClick = { viewModel.setInvidiousBaseUrl(invidiousDraft) }) {
                    Text(strings.settingsApplyInvidiousUrl)
                }

                HorizontalDivider(color = palette.border)

                Text(
                    text = strings.settingsAgeLimitTitle,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SettingsViewModel.AGE_LIMIT_OPTIONS, key = { it.second }) { (limit, label) ->
                        SettingsChoiceChip(
                            label = if (limit == null) strings.settingsAgeNoLimit else label,
                            selected = uiState.playback.ageLimit == limit,
                            onClick = { viewModel.setAgeLimit(limit) },
                        )
                    }
                }

                Text(
                    text = strings.settingsRatingCountryTitle,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AgeRatingCatalog.RATING_COUNTRIES, key = { it.code }) { country ->
                        SettingsChoiceChip(
                            label = country.label,
                            selected = uiState.playback.ratingCountry == country.code,
                            onClick = { viewModel.setRatingCountry(country.code) },
                        )
                    }
                }
            }
        }

        // 4. Notifications & Scheduled Backup (WorkManager)
        item {
            SettingsSectionCard(
                title = strings.settingsNotifBackupTitle,
                icon = Icons.Rounded.Notifications,
            ) {
                SettingsSwitchRow(
                    title = strings.settingsNotifyDownloadTitle,
                    subtitle = strings.settingsNotifyDownloadSub,
                    checked = uiState.playback.notifyDownloadComplete,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            requestNotificationAndRun { viewModel.setNotifyDownloadComplete(true) }
                        } else {
                            viewModel.setNotifyDownloadComplete(false)
                        }
                    },
                )
                SettingsSwitchRow(
                    title = strings.settingsNotifyEpisodeTitle,
                    subtitle = strings.settingsNotifyEpisodeSub,
                    checked = uiState.playback.notifyNewEpisode,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            requestNotificationAndRun { viewModel.setNotifyNewEpisode(true) }
                        } else {
                            viewModel.setNotifyNewEpisode(false)
                        }
                    },
                )

                HorizontalDivider(color = palette.border)

                SettingsSwitchRow(
                    title = strings.settingsSchedBackupTitle,
                    subtitle = strings.settingsSchedBackupSub,
                    checked = uiState.playback.scheduledBackupEnabled,
                    onCheckedChange = { viewModel.updateScheduledBackup(enabled = it) },
                )

                Text(
                    text = strings.settingsBackupFreqTitle,
                    color = palette.text2,
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsViewModel.BACKUP_FREQUENCIES.forEach { (freqId, _) ->
                        val label = when (freqId) {
                            "daily" -> strings.settingsFreqDaily
                            "monthly" -> strings.settingsFreqMonthly
                            else -> strings.settingsFreqWeekly
                        }
                        SettingsChoiceChip(
                            label = label,
                            selected = uiState.playback.scheduledBackupFrequency == freqId,
                            onClick = { viewModel.updateScheduledBackup(frequency = freqId) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = strings.settingsBackupKeepCount(uiState.playback.scheduledBackupKeepCount),
                        color = palette.text,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                viewModel.updateScheduledBackup(
                                    keepCount = (uiState.playback.scheduledBackupKeepCount - 1).coerceAtLeast(1),
                                )
                            },
                        ) {
                            Text("-")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.updateScheduledBackup(
                                    keepCount = (uiState.playback.scheduledBackupKeepCount + 1).coerceAtMost(20),
                                )
                            },
                        ) {
                            Text("+")
                        }
                    }
                }

                OutlinedButton(
                    onClick = { scheduledBackupFolderLauncher.launch(null) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatFolderSummary(context, uiState.playback.scheduledBackupFolderUri, strings),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 5. Export & Import Backup JSON
        item {
            SettingsSectionCard(
                title = strings.settingsBackupSectionTitle,
                icon = Icons.Rounded.Backup,
            ) {
                Text(
                    text = strings.settingsBackupSectionDesc,
                    color = palette.text2,
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            exportBackupLauncher.launch("streambert-backup-${System.currentTimeMillis()}.json")
                        },
                        enabled = !uiState.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.settingsExportJson)
                    }
                    OutlinedButton(
                        onClick = {
                            importBackupLauncher.launch(arrayOf("application/json", "text/plain"))
                        },
                        enabled = !uiState.isBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.settingsImportJson)
                    }
                }
            }
        }

        // 6. Adblock, Cache & Reset
        item {
            SettingsSectionCard(
                title = strings.settingsAdblockStorageTitle,
                icon = Icons.Rounded.Shield,
            ) {
                Text(
                    text = strings.settingsTotalDownloadStorage(formatByteSize(uiState.downloadStorageBytes)),
                    color = palette.text2,
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = strings.settingsBlockedCount(uiState.blockStats.sessionTotal, uiState.blockStats.allTimeTotal),
                    color = palette.text2,
                    style = MaterialTheme.typography.bodySmall,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { showBlockedStats = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.settingsAdblockStatsBtn)
                    }
                    OutlinedButton(
                        onClick = viewModel::clearCache,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.settingsClearCacheBtn)
                    }
                }

                Button(
                    onClick = { showResetConfirm = true },
                    enabled = !uiState.isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.settingsResetAllBtn)
                }
            }
        }

        // 7. About & GPL-3.0 License
        item {
            SettingsSectionCard(
                title = strings.settingsAboutTitle,
                icon = Icons.Rounded.Gavel,
            ) {
                Text(
                    text = strings.settingsVersion(BuildConfig.VERSION_NAME),
                    color = palette.text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = strings.settingsAboutDesc,
                    color = palette.text2,
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = strings.settingsTmdbDisclaimer,
                    color = palette.text3,
                    style = MaterialTheme.typography.labelSmall,
                )
                OutlinedButton(onClick = { showLicenseDialog = true }) {
                    Text(strings.settingsViewLicenseBtn)
                }
            }
        }
    }

    if (showBlockedStats) {
        BlockedStatsSheet(
            stats = uiState.blockStats,
            onResetSession = viewModel::resetSessionBlockStats,
            onDismiss = { showBlockedStats = false },
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = palette.surface,
            title = { Text(strings.settingsResetDialogTitle, color = palette.text) },
            text = {
                Text(
                    text = strings.settingsResetDialogBody,
                    color = palette.text2,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        viewModel.resetApp()
                    },
                ) {
                    Text(strings.settingsResetConfirmBtn, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            containerColor = palette.surface,
            title = { Text(strings.settingsLicenseDialogTitle, color = palette.text) },
            text = {
                Text(
                    text = strings.settingsLicenseDialogBody,
                    color = palette.text2,
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicenseDialog = false }) {
                    Text(strings.close)
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalStreambertPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = palette.accent)
                Text(
                    text = title,
                    color = palette.text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            content()
        }
    }
}

@Composable
private fun MaskedKeyField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    strings: AppStrings,
) {
    var revealed by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { revealed = !revealed }) {
                Icon(
                    imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (revealed) strings.hide else strings.show,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SettingsChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = palette.accentDim,
            selectedLabelColor = palette.accent2,
        ),
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalStreambertPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = palette.text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = palette.text3,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun homeRowLabel(rowId: String, strings: AppStrings): String {
    return when (rowId) {
        HomeRowIds.CONTINUE -> strings.settingsRowContinue
        HomeRowIds.RECOMMENDED -> strings.settingsRowRecommended
        HomeRowIds.TRENDING_MOVIES -> strings.settingsRowTrendingMovies
        HomeRowIds.TRENDING_TV -> strings.settingsRowTrendingTv
        HomeRowIds.TOP_RATED -> strings.settingsRowTopRated
        else -> rowId
    }
}

private fun formatFolderSummary(context: Context, uriStr: String, strings: AppStrings): String {
    if (uriStr.isBlank()) return strings.settingsChooseBackupFolder
    return runCatching {
        val uri = Uri.parse(uriStr)
        val doc = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)
        strings.settingsFolderChosen(doc?.name ?: uri.lastPathSegment ?: uriStr)
    }.getOrElse { strings.settingsFolderChosenGeneric }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
