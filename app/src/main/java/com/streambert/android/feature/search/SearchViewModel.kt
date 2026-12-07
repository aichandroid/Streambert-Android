package com.streambert.android.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.network.TmdbAuthException
import com.streambert.android.core.network.TmdbMediaItem
import com.streambert.android.core.network.TmdbMissingTokenException
import com.streambert.android.core.network.TmdbUnreachableException
import com.streambert.android.core.storage.SearchHistoryItem
import com.streambert.android.core.storage.SearchHistoryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val results: List<TmdbMediaItem> = emptyList(),
    val history: List<SearchHistoryItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hasSearched: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val tmdbApi: TmdbApi,
    private val historyStore: SearchHistoryStore,
) : ViewModel() {

    private data class SearchFetchState(
        val results: List<TmdbMediaItem> = emptyList(),
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
        val hasSearched: Boolean = false,
    )

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val queryFlow = MutableStateFlow("")

    init {
        historyStore.observeRecent()
            .onEach { list ->
                _uiState.update { it.copy(history = list) }
            }
            .launchIn(viewModelScope)

        queryFlow
            .debounce(DEBOUNCE_MS)
            .map { it.trim() }
            .distinctUntilChanged()
            .flatMapLatest { q ->
                flow {
                    if (q.isEmpty()) {
                        emit(SearchFetchState())
                    } else {
                        emit(SearchFetchState(isLoading = true, hasSearched = true))
                        try {
                            val filtered = tmdbApi.searchMulti(q)
                                .filter { it.mediaType != "person" }
                                .take(MAX_RESULTS)
                            emit(
                                SearchFetchState(
                                    results = filtered,
                                    isLoading = false,
                                    hasSearched = true,
                                ),
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: TmdbMissingTokenException) {
                            emit(
                                SearchFetchState(
                                    errorMessage = AppLanguageHolder.strings.searchErrMissingToken,
                                    isLoading = false,
                                    hasSearched = true,
                                ),
                            )
                        } catch (_: TmdbAuthException) {
                            emit(
                                SearchFetchState(
                                    errorMessage = AppLanguageHolder.strings.searchErrAuth,
                                    isLoading = false,
                                    hasSearched = true,
                                ),
                            )
                        } catch (_: TmdbUnreachableException) {
                            emit(
                                SearchFetchState(
                                    errorMessage = AppLanguageHolder.strings.searchErrOffline,
                                    isLoading = false,
                                    hasSearched = true,
                                ),
                            )
                        } catch (e: Exception) {
                            emit(
                                SearchFetchState(
                                    errorMessage = e.message ?: AppLanguageHolder.strings.searchErrFailed,
                                    isLoading = false,
                                    hasSearched = true,
                                ),
                            )
                        }
                    }
                }
            }
            .onEach { fetched ->
                _uiState.update { state ->
                    state.copy(
                        results = fetched.results,
                        isLoading = fetched.isLoading,
                        errorMessage = fetched.errorMessage,
                        hasSearched = fetched.hasSearched,
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    fun onQueryChanged(value: String) {
        queryFlow.value = value
        _uiState.update { state ->
            if (value.isBlank()) {
                state.copy(
                    query = value,
                    results = emptyList(),
                    isLoading = false,
                    errorMessage = null,
                    hasSearched = false,
                )
            } else {
                state.copy(query = value)
            }
        }
    }

    fun onSubmitSearch() {
        val q = _uiState.value.query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch {
            historyStore.saveQuery(q)
        }
    }

    fun onSelectResult() {
        val q = _uiState.value.query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch {
            historyStore.saveQuery(q)
        }
    }

    fun onSelectHistory(query: String) {
        onQueryChanged(query)
    }

    fun onRemoveHistory(normalizedQuery: String) {
        viewModelScope.launch {
            historyStore.removeQuery(normalizedQuery)
        }
    }

    fun onClearHistory() {
        viewModelScope.launch {
            historyStore.clearAll()
        }
    }

    companion object {
        const val DEBOUNCE_MS = 380L
        const val MAX_RESULTS = 12
    }
}
