package com.streambert.android.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.i18n.appStringsFor
import com.streambert.android.core.i18n.normalizeAppLanguageCode
import com.streambert.android.core.storage.AniSkipMode
import com.streambert.android.core.storage.AppearanceSettings
import com.streambert.android.core.storage.BackupCoordinator
import com.streambert.android.core.storage.HomeRowIds
import com.streambert.android.core.storage.InMemorySavedItemsStore
import com.streambert.android.core.storage.InMemoryWatchDataStore
import com.streambert.android.core.storage.PersistentCacheStore
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.core.storage.SavedItemsStore
import com.streambert.android.core.storage.SearchHistoryStore
import com.streambert.android.core.storage.SecureKeyStore
import com.streambert.android.core.storage.SecureKeys
import com.streambert.android.core.storage.UserPreferencesStore
import com.streambert.android.core.storage.WatchDataStore
import com.streambert.android.feature.downloads.DownloadRepository
import com.streambert.android.feature.player.adblock.BlockStatsSnapshot
import com.streambert.android.feature.player.adblock.BlockStatsTracker
import com.streambert.android.feature.setup.TmdbAuthResult
import com.streambert.android.feature.setup.TmdbTokenValidator
import com.streambert.android.work.BackgroundWorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LanguageOption(
    val code: String,
    val label: String,
)

data class SettingsUiState(
    val tmdbKeyInput: String = "",
    val subdlKeyInput: String = "",
    val wyzieKeyInput: String = "",
    val isValidatingTmdb: Boolean = false,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val playback: PlaybackSettings = PlaybackSettings(),
    val blockStats: BlockStatsSnapshot = BlockStatsSnapshot(),
    val downloadStorageBytes: Long = 0L,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val isBusy: Boolean = false,
    val appResetCompleted: Boolean = false,
)

class SettingsViewModel(
    private val preferencesStore: UserPreferencesStore,
    private val secureKeyStore: SecureKeyStore,
    private val tmdbValidator: TmdbTokenValidator,
    private val persistentCacheStore: PersistentCacheStore,
    private val blockStatsTracker: BlockStatsTracker,
    private val backupCoordinator: BackupCoordinator,
    private val workScheduler: BackgroundWorkScheduler,
    private val watchDataStore: WatchDataStore = InMemoryWatchDataStore(),
    private val savedItemsStore: SavedItemsStore = InMemorySavedItemsStore(),
    private val searchHistoryStore: SearchHistoryStore? = null,
    private val downloadRepository: DownloadRepository? = null,
    private val onApplyAppLocale: (String) -> Unit = {},
    private val onClearDiskCaches: suspend () -> Unit = {},
    private val onClearWebViewStorage: () -> Unit = {},
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesStore.appearance.collect { appearance ->
                _uiState.update { it.copy(appearance = appearance) }
            }
        }
        viewModelScope.launch {
            preferencesStore.playbackSettings.collect { playback ->
                _uiState.update { it.copy(playback = playback) }
            }
        }
        viewModelScope.launch {
            blockStatsTracker.stats.collect { stats ->
                _uiState.update { it.copy(blockStats = stats) }
            }
        }
        loadSecretsAndStorage()
    }

    fun loadSecretsAndStorage() {
        viewModelScope.launch {
            val tmdb = secureKeyStore.get(SecureKeys.TMDB_API_KEY).orEmpty()
            val subdl = secureKeyStore.get(SecureKeys.SUBDL_API_KEY).orEmpty()
            val wyzie = secureKeyStore.get(SecureKeys.WYZIE_API_KEY).orEmpty()
            val storageBytes = downloadRepository?.getTotalStorageBytes() ?: 0L
            _uiState.update {
                it.copy(
                    tmdbKeyInput = tmdb,
                    subdlKeyInput = subdl,
                    wyzieKeyInput = wyzie,
                    downloadStorageBytes = storageBytes,
                )
            }
        }
    }

    fun onTmdbKeyChanged(value: String) {
        _uiState.update { it.copy(tmdbKeyInput = value, errorMessage = null, statusMessage = null) }
    }

    fun onSubdlKeyChanged(value: String) {
        _uiState.update { it.copy(subdlKeyInput = value, errorMessage = null, statusMessage = null) }
    }

    fun onWyzieKeyChanged(value: String) {
        _uiState.update { it.copy(wyzieKeyInput = value, errorMessage = null, statusMessage = null) }
    }

    fun saveAndVerifyTmdbKey() {
        val raw = _uiState.value.tmdbKeyInput.trim()
        if (_uiState.value.isValidatingTmdb) return
        if (raw.isEmpty()) {
            viewModelScope.launch {
                secureKeyStore.remove(SecureKeys.TMDB_API_KEY)
                _uiState.update {
                    it.copy(statusMessage = AppLanguageHolder.strings.settingsTmdbRemoved, errorMessage = null)
                }
            }
            return
        }

        _uiState.update { it.copy(isValidatingTmdb = true, errorMessage = null, statusMessage = null) }
        viewModelScope.launch {
            when (val res = tmdbValidator.validate(raw)) {
                TmdbAuthResult.Valid -> {
                    secureKeyStore.set(SecureKeys.TMDB_API_KEY, raw)
                    _uiState.update {
                        it.copy(
                            isValidatingTmdb = false,
                            statusMessage = AppLanguageHolder.strings.settingsTmdbVerified,
                            errorMessage = null,
                        )
                    }
                }

                TmdbAuthResult.InvalidToken -> {
                    _uiState.update {
                        it.copy(
                            isValidatingTmdb = false,
                            errorMessage = AppLanguageHolder.strings.settingsTmdbInvalid,
                        )
                    }
                }

                TmdbAuthResult.Unreachable -> {
                    _uiState.update {
                        it.copy(
                            isValidatingTmdb = false,
                            errorMessage = AppLanguageHolder.strings.settingsTmdbUnreachable,
                        )
                    }
                }

                is TmdbAuthResult.HttpError -> {
                    _uiState.update {
                        it.copy(
                            isValidatingTmdb = false,
                            errorMessage = AppLanguageHolder.strings.settingsTmdbHttpErr(res.code),
                        )
                    }
                }
            }
        }
    }

    fun saveSubtitleKeys() {
        viewModelScope.launch {
            val subdl = _uiState.value.subdlKeyInput.trim().ifBlank { null }
            val wyzie = _uiState.value.wyzieKeyInput.trim().ifBlank { null }
            secureKeyStore.set(SecureKeys.SUBDL_API_KEY, subdl)
            secureKeyStore.set(SecureKeys.WYZIE_API_KEY, wyzie)
            _uiState.update {
                it.copy(statusMessage = AppLanguageHolder.strings.settingsSubKeysSaved, errorMessage = null)
            }
        }
    }

    fun setTheme(themeId: String) {
        viewModelScope.launch { preferencesStore.setTheme(themeId) }
    }

    fun setAccent(accentId: String) {
        viewModelScope.launch { preferencesStore.setAccent(accentId) }
    }

    fun setCompactMode(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setCompactMode(enabled) }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch { preferencesStore.setFontScale(scale) }
    }

    fun setReduceAnimations(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setReduceAnimations(enabled) }
    }

    fun setAppLanguage(langCode: String) {
        val normalized = normalizeAppLanguageCode(langCode)
        viewModelScope.launch {
            AppLanguageHolder.currentLang = normalized
            preferencesStore.setAppLanguage(normalized)
            onApplyAppLocale(normalized)
            _uiState.update {
                it.copy(
                    statusMessage = appStringsFor(normalized).settingsUiLangUpdated(normalized),
                    errorMessage = null,
                )
            }
        }
    }

    fun setTmdbLanguage(langTag: String) {
        viewModelScope.launch {
            preferencesStore.setTmdbLanguage(langTag)
            persistentCacheStore.clearAll()
            _uiState.update {
                it.copy(
                    statusMessage = AppLanguageHolder.strings.settingsTmdbLangUpdated(langTag),
                    errorMessage = null,
                )
            }
        }
    }

    fun setDefaultSourceId(sourceId: String) {
        viewModelScope.launch { preferencesStore.setDefaultSourceId(sourceId) }
    }

    fun setDefaultDubMode(dubMode: String) {
        viewModelScope.launch { preferencesStore.setDefaultDubMode(dubMode) }
    }

    fun setPreferredSubtitleLang(lang: String) {
        viewModelScope.launch { preferencesStore.setPreferredSubtitleLang(lang) }
    }

    fun setAniSkipMode(mode: AniSkipMode) {
        viewModelScope.launch { preferencesStore.setAniSkipMode(mode) }
    }

    fun setWatchedThreshold(seconds: Int) {
        viewModelScope.launch { preferencesStore.setWatchedThreshold(seconds) }
    }

    fun setAutoplayNextEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAutoplayNextEnabled(enabled) }
    }

    fun setAutoplayCountdownSeconds(seconds: Int) {
        viewModelScope.launch { preferencesStore.setAutoplayCountdownSeconds(seconds) }
    }

    fun setInvidiousBaseUrl(url: String) {
        viewModelScope.launch {
            preferencesStore.setInvidiousBaseUrl(url)
            _uiState.update {
                it.copy(statusMessage = AppLanguageHolder.strings.settingsInvidiousSaved, errorMessage = null)
            }
        }
    }

    fun setAgeLimit(limit: Int?) {
        viewModelScope.launch { preferencesStore.setAgeLimit(limit) }
    }

    fun setRatingCountry(countryCode: String) {
        viewModelScope.launch { preferencesStore.setRatingCountry(countryCode) }
    }

    fun toggleHomeRowVisibility(rowId: String, visible: Boolean) {
        viewModelScope.launch {
            val cur = _uiState.value.playback
            val order = cur.homeRowOrder.ifEmpty { HomeRowIds.DEFAULT_ORDER }
            val nextVisible = cur.homeRowVisible.toMutableMap().apply { put(rowId, visible) }
            preferencesStore.setHomeLayout(order, nextVisible)
        }
    }

    fun moveHomeRow(rowId: String, direction: Int) {
        viewModelScope.launch {
            val cur = _uiState.value.playback
            val order = cur.homeRowOrder.ifEmpty { HomeRowIds.DEFAULT_ORDER }.toMutableList()
            val idx = order.indexOf(rowId)
            val targetIdx = idx + direction
            if (idx < 0 || targetIdx !in order.indices) return@launch
            val moved = order.removeAt(idx)
            order.add(targetIdx, moved)
            preferencesStore.setHomeLayout(order, cur.homeRowVisible)
        }
    }

    fun setNotifyDownloadComplete(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyDownloadComplete(enabled) }
    }

    fun setNotifyNewEpisode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setNotifyNewEpisode(enabled)
            workScheduler.syncNewEpisodeChecks(enabled)
        }
    }

    fun updateScheduledBackup(
        enabled: Boolean? = null,
        frequency: String? = null,
        keepCount: Int? = null,
        folderUri: String? = null,
    ) {
        viewModelScope.launch {
            val cur = _uiState.value.playback
            val nextEnabled = enabled ?: cur.scheduledBackupEnabled
            val nextFreq = frequency ?: cur.scheduledBackupFrequency
            val nextKeep = (keepCount ?: cur.scheduledBackupKeepCount).coerceIn(1, 20)
            val nextUri = folderUri ?: cur.scheduledBackupFolderUri

            preferencesStore.setScheduledBackupConfig(
                enabled = nextEnabled,
                frequency = nextFreq,
                keepCount = nextKeep,
                folderUri = nextUri,
            )
            workScheduler.syncScheduledBackup(
                enabled = nextEnabled && nextUri.isNotBlank(),
                frequency = nextFreq,
            )
        }
    }

    suspend fun exportBackupJson(): String {
        return backupCoordinator.exportBackupJson()
    }

    fun importBackupJson(rawText: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val result = backupCoordinator.importBackupJson(rawText)
            if (result.isSuccess) {
                val appliedKeys = result.getOrDefault(0)
                val updatedPlayback = preferencesStore.playbackSettings.first()
                val updatedAppearance = preferencesStore.appearance.first()
                workScheduler.syncNewEpisodeChecks(updatedPlayback.notifyNewEpisode)
                workScheduler.syncScheduledBackup(
                    enabled = updatedPlayback.scheduledBackupEnabled &&
                        updatedPlayback.scheduledBackupFolderUri.isNotBlank(),
                    frequency = updatedPlayback.scheduledBackupFrequency,
                )
                val normalizedLang = normalizeAppLanguageCode(updatedAppearance.appLanguage)
                AppLanguageHolder.currentLang = normalizedLang
                onApplyAppLocale(normalizedLang)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = appStringsFor(normalizedLang).settingsImportOk(appliedKeys),
                        errorMessage = null,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = result.exceptionOrNull()?.message ?: AppLanguageHolder.strings.settingsImportErr,
                    )
                }
            }
        }
    }

    fun reportStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message, errorMessage = null) }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(errorMessage = message, statusMessage = null) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun resetSessionBlockStats() {
        blockStatsTracker.resetSession()
    }

    fun clearCache() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            runCatching {
                persistentCacheStore.clearAll()
                onClearDiskCaches()
                onClearWebViewStorage()
            }
            val bytes = downloadRepository?.getTotalStorageBytes() ?: 0L
            _uiState.update {
                it.copy(
                    isBusy = false,
                    downloadStorageBytes = bytes,
                    statusMessage = AppLanguageHolder.strings.settingsCacheCleared,
                )
            }
        }
    }

    fun resetApp() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            runCatching {
                secureKeyStore.remove(SecureKeys.TMDB_API_KEY)
                secureKeyStore.remove(SecureKeys.SUBDL_API_KEY)
                secureKeyStore.remove(SecureKeys.WYZIE_API_KEY)
                watchDataStore.clearAllWatchData()
                savedItemsStore.clearAll()
                searchHistoryStore?.clearAll()
                persistentCacheStore.clearAll()
                downloadRepository?.deleteAllDownloads()
                preferencesStore.resetAllPreferences()
                workScheduler.syncScheduledBackup(false, "weekly")
                workScheduler.syncNewEpisodeChecks(false)
                blockStatsTracker.resetSession()
                onClearDiskCaches()
                onClearWebViewStorage()
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    tmdbKeyInput = "",
                    subdlKeyInput = "",
                    wyzieKeyInput = "",
                    downloadStorageBytes = 0L,
                    appResetCompleted = true,
                    statusMessage = AppLanguageHolder.strings.settingsAppReset,
                )
            }
        }
    }

    fun consumeAppResetCompleted() {
        _uiState.update { it.copy(appResetCompleted = false) }
    }

    companion object {
        val UI_LANGUAGES: List<LanguageOption> = listOf(
            LanguageOption("en", "English"),
            LanguageOption("id", "Bahasa Indonesia"),
        )

        val TMDB_LANGUAGES: List<LanguageOption> = listOf(
            LanguageOption("en-US", "English (en-US)"),
            LanguageOption("id-ID", "Indonesia (id-ID)"),
            LanguageOption("ja-JP", "Japanese (ja-JP)"),
            LanguageOption("ko-KR", "Korean (ko-KR)"),
            LanguageOption("fr-FR", "French (fr-FR)"),
            LanguageOption("es-ES", "Spanish (es-ES)"),
            LanguageOption("pt-BR", "Portuguese (pt-BR)"),
        )

        val SUBTITLE_LANGUAGES: List<LanguageOption> = listOf(
            LanguageOption("en", "English"),
            LanguageOption("id", "Indonesia"),
            LanguageOption("ja", "Japanese"),
            LanguageOption("ko", "Korean"),
            LanguageOption("es", "Spanish"),
            LanguageOption("fr", "French"),
            LanguageOption("ar", "Arabic"),
        )

        val AGE_LIMIT_OPTIONS: List<Pair<Int?, String>> = listOf(
            null to "No Limit",
            0 to "0+",
            7 to "7+",
            12 to "12+",
            13 to "13+",
            16 to "16+",
            17 to "17+",
            18 to "18+",
        )

        val BACKUP_FREQUENCIES: List<Pair<String, String>> = listOf(
            "daily" to "Daily",
            "weekly" to "Weekly",
            "monthly" to "Monthly",
        )
    }
}
