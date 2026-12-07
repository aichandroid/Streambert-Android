package com.streambert.android.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.streambert.android.core.network.AgeRatingCatalog
import com.streambert.android.core.network.AgeRatingProvider
import com.streambert.android.core.storage.SavedItem
import com.streambert.android.core.storage.SavedItemsStore
import com.streambert.android.core.storage.UserPreferencesStore
import com.streambert.android.core.storage.WatchDataStore
import com.streambert.android.core.storage.WatchHistoryItem
import com.streambert.android.core.storage.WatchKeyBuilder
import com.streambert.android.core.storage.WatchProgressItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) {
    WATCHLIST("Watchlist"),
    CONTINUE("Lanjutkan"),
    HISTORY("Riwayat"),
}

enum class WatchlistSortMode(val label: String) {
    MANUAL("Manual"),
    DATE("Terbaru"),
    TITLE("Judul"),
    RATING("Rating"),
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.WATCHLIST,
    val sortMode: WatchlistSortMode = WatchlistSortMode.MANUAL,
    val rawWatchlist: List<SavedItem> = emptyList(),
    val watchlist: List<SavedItem> = emptyList(),
    val continueWatching: List<WatchProgressItem> = emptyList(),
    val history: List<WatchHistoryItem> = emptyList(),
    val restrictedKeys: Set<String> = emptySet(),
    val ageLimit: Int? = null,
    val ratingCountry: String = "US",
)

class LibraryViewModel(
    private val savedItemsStore: SavedItemsStore,
    private val watchDataStore: WatchDataStore,
    private val ageRatingProvider: AgeRatingProvider? = null,
    private val preferencesStore: UserPreferencesStore? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            savedItemsStore.observeAll().collect { items ->
                _uiState.update { cur ->
                    applyWatchlistSort(cur.copy(rawWatchlist = items))
                }
                refreshRestrictedKeys()
            }
        }

        viewModelScope.launch {
            watchDataStore.observeContinueWatching(30).collect { list ->
                _uiState.update { it.copy(continueWatching = list) }
                refreshRestrictedKeys()
            }
        }

        viewModelScope.launch {
            watchDataStore.observeHistory(50).collect { list ->
                _uiState.update { it.copy(history = list) }
                refreshRestrictedKeys()
            }
        }

        preferencesStore?.let { prefs ->
            viewModelScope.launch {
                prefs.playbackSettings.collect { settings ->
                    val changed = _uiState.value.ageLimit != settings.ageLimit ||
                        _uiState.value.ratingCountry != settings.ratingCountry
                    _uiState.update {
                        it.copy(
                            ageLimit = settings.ageLimit,
                            ratingCountry = settings.ratingCountry,
                        )
                    }
                    if (changed) {
                        refreshRestrictedKeys()
                    }
                }
            }
        }
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun setSortMode(mode: WatchlistSortMode) {
        _uiState.update { cur ->
            applyWatchlistSort(cur.copy(sortMode = mode))
        }
    }

    fun moveWatchlistItem(itemKey: String, moveUp: Boolean) {
        val current = _uiState.value.rawWatchlist
        val idx = current.indexOfFirst { it.itemKey == itemKey }
        if (idx < 0) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in current.indices) return

        val reordered = current.toMutableList()
        val picked = reordered.removeAt(idx)
        reordered.add(targetIdx, picked)

        viewModelScope.launch {
            savedItemsStore.reorder(reordered.map { it.itemKey })
        }
    }

    fun removeWatchlistItem(itemKey: String) {
        viewModelScope.launch {
            savedItemsStore.remove(itemKey)
        }
    }

    fun removeHistoryItem(itemKey: String) {
        viewModelScope.launch {
            watchDataStore.deleteHistoryItem(itemKey)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            watchDataStore.clearHistory()
        }
    }

    private fun refreshRestrictedKeys() {
        val provider = ageRatingProvider ?: return
        val state = _uiState.value
        val limit = state.ageLimit
        if (limit == null) {
            if (state.restrictedKeys.isNotEmpty()) {
                _uiState.update { it.copy(restrictedKeys = emptySet()) }
            }
            return
        }

        val country = state.ratingCountry
        val targets = buildSet {
            state.rawWatchlist.forEach { add(it.mediaType to it.tmdbId) }
            state.continueWatching.forEach { add(it.mediaType to it.tmdbId) }
            state.history.forEach { add(it.mediaType to it.tmdbId) }
        }.take(40)

        viewModelScope.launch {
            val restricted = coroutineScope {
                targets.map { (type, id) ->
                    async {
                        val rating = runCatching { provider.getRating(type, id, country) }.getOrNull()
                        if (AgeRatingCatalog.isAgeRestricted(rating?.minAge, limit)) {
                            WatchKeyBuilder.mediaKey(type, id)
                        } else {
                            null
                        }
                    }
                }.awaitAll().filterNotNull().toSet()
            }
            _uiState.update { it.copy(restrictedKeys = restricted) }
        }
    }

    private fun applyWatchlistSort(state: LibraryUiState): LibraryUiState {
        val sorted = when (state.sortMode) {
            WatchlistSortMode.MANUAL -> state.rawWatchlist.sortedWith(
                compareBy<SavedItem> { it.sortOrder }.thenByDescending { it.addedAt },
            )
            WatchlistSortMode.DATE -> state.rawWatchlist.sortedByDescending { it.addedAt }
            WatchlistSortMode.TITLE -> state.rawWatchlist.sortedBy { it.title.lowercase() }
            WatchlistSortMode.RATING -> state.rawWatchlist.sortedByDescending { it.voteAverage }
        }
        return state.copy(watchlist = sorted)
    }
}
