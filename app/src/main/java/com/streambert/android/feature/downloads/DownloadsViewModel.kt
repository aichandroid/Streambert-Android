package com.streambert.android.feature.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.storage.DownloadRecord
import com.streambert.android.core.storage.DownloadStatus
import com.streambert.android.core.storage.UserPreferencesStore
import com.streambert.android.feature.subtitles.SubtitleCatalogRepository
import com.streambert.android.feature.subtitles.SubtitleSearchItem
import com.streambert.android.feature.subtitles.SubtitleSearchResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DownloadSortMode(val label: String) {
    DATE("Newest"),
    NAME("Name"),
    SIZE("Size"),
    TYPE("Type"),
}

data class DownloadsUiState(
    val allDownloads: List<DownloadRecord> = emptyList(),
    val visibleDownloads: List<DownloadRecord> = emptyList(),
    val localFiles: List<LocalVideoFile> = emptyList(),
    val visibleLocalFiles: List<LocalVideoFile> = emptyList(),
    val isScanningLocal: Boolean = false,
    val localFolderUri: String = "",
    val searchQuery: String = "",
    val sortMode: DownloadSortMode = DownloadSortMode.DATE,
    val totalStorageBytes: Long = 0L,
    val subtitleSheetDownloadId: String? = null,
    val subtitleSearchLanguage: String = "en",
    val isSearchingSubtitles: Boolean = false,
    val subtitleSearchResults: List<SubtitleSearchItem> = emptyList(),
    val subtitleSearchError: String? = null,
    val downloadingSubtitleId: String? = null,
    val statusMessage: String? = null,
)

class DownloadsViewModel(
    private val downloadRepository: DownloadRepository,
    private val localMediaScanner: LocalMediaScanner,
    private val subtitleRepository: SubtitleCatalogRepository? = null,
    private val preferencesStore: UserPreferencesStore? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DownloadsUiState())
    val uiState: StateFlow<DownloadsUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var subSearchJob: Job? = null
    private var lastAutoScannedUri: String = ""

    init {
        viewModelScope.launch {
            downloadRepository.observeAll().collect { list ->
                val totalBytes = downloadRepository.getTotalStorageBytes()
                _uiState.update { cur ->
                    applyFiltersAndSort(
                        cur.copy(
                            allDownloads = list,
                            totalStorageBytes = totalBytes,
                        ),
                    )
                }
            }
        }

        preferencesStore?.let { prefs ->
            viewModelScope.launch {
                prefs.playbackSettings.collect { settings ->
                    val folder = settings.localMediaFolderUri
                    _uiState.update { cur ->
                        cur.copy(
                            localFolderUri = folder,
                            subtitleSearchLanguage = settings.preferredSubtitleLang,
                        )
                    }
                    if (folder.isNotBlank() && folder != lastAutoScannedUri) {
                        lastAutoScannedUri = folder
                        scanLocalFolder(folder, persistUri = false)
                    }
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { cur ->
            applyFiltersAndSort(cur.copy(searchQuery = query))
        }
    }

    fun setSortMode(mode: DownloadSortMode) {
        _uiState.update { cur ->
            applyFiltersAndSort(cur.copy(sortMode = mode))
        }
    }

    fun pauseDownload(downloadId: String) {
        viewModelScope.launch {
            downloadRepository.pauseDownload(downloadId)
        }
    }

    fun resumeDownload(downloadId: String) {
        viewModelScope.launch {
            downloadRepository.resumeDownload(downloadId)
        }
    }

    fun deleteDownload(downloadId: String) {
        viewModelScope.launch {
            downloadRepository.deleteDownload(downloadId)
            val totalBytes = downloadRepository.getTotalStorageBytes()
            _uiState.update { cur ->
                cur.copy(
                    totalStorageBytes = totalBytes,
                    statusMessage = AppLanguageHolder.strings.downloadsMsgDeleted,
                )
            }
        }
    }

    fun deleteAllDownloads() {
        viewModelScope.launch {
            downloadRepository.deleteAllDownloads()
            val totalBytes = downloadRepository.getTotalStorageBytes()
            _uiState.update { cur ->
                cur.copy(
                    totalStorageBytes = totalBytes,
                    statusMessage = AppLanguageHolder.strings.downloadsMsgAllDeleted,
                )
            }
        }
    }

    fun scanLocalFolder(treeUriString: String, persistUri: Boolean = true) {
        if (treeUriString.isBlank()) return
        lastAutoScannedUri = treeUriString
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            if (persistUri) {
                runCatching { preferencesStore?.setLocalMediaFolderUri(treeUriString) }
            }
            _uiState.update { it.copy(isScanningLocal = true, localFolderUri = treeUriString) }
            val scanned = runCatching { localMediaScanner.scanTreeUri(treeUriString) }
                .getOrDefault(emptyList())
            _uiState.update { cur ->
                applyFiltersAndSort(
                    cur.copy(
                        localFiles = scanned,
                        isScanningLocal = false,
                        statusMessage = if (persistUri) {
                            AppLanguageHolder.strings.downloadsMsgLocalFound(scanned.size)
                        } else {
                            cur.statusMessage
                        },
                    ),
                )
            }
        }
    }

    fun openSubtitlePicker(downloadId: String) {
        val lang = _uiState.value.subtitleSearchLanguage
        _uiState.update {
            it.copy(
                subtitleSheetDownloadId = downloadId,
                subtitleSearchResults = emptyList(),
                subtitleSearchError = null,
            )
        }
        searchSubtitlesForDownload(lang.ifBlank { null })
    }

    fun closeSubtitlePicker() {
        _uiState.update {
            it.copy(
                subtitleSheetDownloadId = null,
                isSearchingSubtitles = false,
                downloadingSubtitleId = null,
            )
        }
    }

    fun searchSubtitlesForDownload(languageCode: String?) {
        val downloadId = _uiState.value.subtitleSheetDownloadId ?: return
        val record = _uiState.value.allDownloads.firstOrNull { it.downloadId == downloadId } ?: return
        val repo = subtitleRepository ?: run {
            _uiState.update { it.copy(subtitleSearchError = AppLanguageHolder.strings.downloadsMsgSubNotAvailable) }
            return
        }

        val normalized = languageCode?.trim().orEmpty()
        _uiState.update {
            it.copy(
                subtitleSearchLanguage = normalized,
                isSearchingSubtitles = true,
                subtitleSearchError = null,
            )
        }

        subSearchJob?.cancel()
        subSearchJob = viewModelScope.launch {
            val result = repo.search(
                tmdbId = record.tmdbId,
                mediaType = record.mediaType,
                season = if (record.mediaType == "tv") record.seasonNumber else null,
                episode = if (record.mediaType == "tv") record.episodeNumber else null,
                languageCode = normalized.takeIf { it.isNotBlank() },
            )
            when (result) {
                is SubtitleSearchResult.Success -> _uiState.update {
                    it.copy(
                        isSearchingSubtitles = false,
                        subtitleSearchResults = result.items,
                        subtitleSearchError = null,
                    )
                }
                is SubtitleSearchResult.Error -> _uiState.update {
                    it.copy(
                        isSearchingSubtitles = false,
                        subtitleSearchResults = emptyList(),
                        subtitleSearchError = result.message,
                    )
                }
            }
        }
    }

    fun downloadAndAttachSubtitle(item: SubtitleSearchItem) {
        val downloadId = _uiState.value.subtitleSheetDownloadId ?: return
        val repo = subtitleRepository ?: return
        if (_uiState.value.downloadingSubtitleId != null) return

        viewModelScope.launch {
            _uiState.update { it.copy(downloadingSubtitleId = item.id, subtitleSearchError = null) }
            val result = repo.downloadToCache(item)
            result.fold(
                onSuccess = { downloaded ->
                    downloadRepository.attachSidecarSubtitle(downloadId, downloaded).fold(
                        onSuccess = {
                            val totalBytes = downloadRepository.getTotalStorageBytes()
                            _uiState.update { cur ->
                                cur.copy(
                                    downloadingSubtitleId = null,
                                    totalStorageBytes = totalBytes,
                                    statusMessage = AppLanguageHolder.strings.downloadsMsgSubAdded,
                                )
                            }
                        },
                        onFailure = { err ->
                            _uiState.update {
                                it.copy(
                                    downloadingSubtitleId = null,
                                    subtitleSearchError = err.message ?: AppLanguageHolder.strings.downloadsMsgSubSaveFailed,
                                )
                            }
                        },
                    )
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            downloadingSubtitleId = null,
                            subtitleSearchError = err.message ?: AppLanguageHolder.strings.downloadsMsgSubDownloadFailed,
                        )
                    }
                },
            )
        }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun applyFiltersAndSort(state: DownloadsUiState): DownloadsUiState {
        val q = state.searchQuery.trim().lowercase()
        val filteredDl = if (q.isEmpty()) {
            state.allDownloads
        } else {
            state.allDownloads.filter {
                it.title.lowercase().contains(q) ||
                    it.episodeTitle.orEmpty().lowercase().contains(q)
            }
        }
        val sortedDl = when (state.sortMode) {
            DownloadSortMode.DATE -> filteredDl.sortedByDescending { it.createdAt }
            DownloadSortMode.NAME -> filteredDl.sortedWith(
                compareBy<DownloadRecord>({ it.title.lowercase() }, { it.seasonNumber }, { it.episodeNumber }),
            )
            DownloadSortMode.SIZE -> filteredDl.sortedByDescending {
                maxOf(it.bytesDownloaded, it.totalBytes)
            }
            DownloadSortMode.TYPE -> filteredDl.sortedWith(
                compareBy<DownloadRecord>(
                    { if (it.mediaType == "movie") 0 else 1 },
                    { it.title.lowercase() },
                    { it.seasonNumber },
                    { it.episodeNumber },
                ),
            )
        }

        val filteredLocal = if (q.isEmpty()) {
            state.localFiles
        } else {
            state.localFiles.filter { it.displayName.lowercase().contains(q) }
        }
        val sortedLocal = when (state.sortMode) {
            DownloadSortMode.DATE -> filteredLocal.sortedByDescending { it.lastModifiedMs }
            DownloadSortMode.NAME, DownloadSortMode.TYPE -> filteredLocal.sortedBy { it.displayName.lowercase() }
            DownloadSortMode.SIZE -> filteredLocal.sortedByDescending { it.sizeBytes }
        }

        return state.copy(
            visibleDownloads = sortedDl,
            visibleLocalFiles = sortedLocal,
        )
    }

    companion object {
        fun statusLabel(status: DownloadStatus): String = when (status) {
            DownloadStatus.QUEUED -> AppLanguageHolder.strings.downloadsStatusQueued
            DownloadStatus.DOWNLOADING -> AppLanguageHolder.strings.downloadsStatusDownloading
            DownloadStatus.PAUSED -> AppLanguageHolder.strings.downloadsStatusPaused
            DownloadStatus.COMPLETED -> AppLanguageHolder.strings.downloadsStatusCompleted
            DownloadStatus.FAILED -> AppLanguageHolder.strings.downloadsStatusFailed
        }
    }
}
