package com.streambert.android.feature.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.streambert.android.core.storage.SecureKeyStore
import com.streambert.android.core.storage.SecureKeys
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppStartDestination {
    LOADING,
    SETUP,
    MAIN,
}

data class SetupUiState(
    val startDestination: AppStartDestination = AppStartDestination.LOADING,
    val tokenInput: String = "",
    val isValidating: Boolean = false,
    val errorMessage: String? = null,
    val isSkippedOffline: Boolean = false,
)

class SetupViewModel(
    private val secureKeyStore: SecureKeyStore,
    private val validator: TmdbTokenValidator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SetupUiState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val existingToken = secureKeyStore.get(SecureKeys.TMDB_API_KEY)
            _uiState.update { state ->
                state.copy(
                    startDestination = if (!existingToken.isNullOrBlank()) {
                        AppStartDestination.MAIN
                    } else {
                        AppStartDestination.SETUP
                    },
                )
            }
        }
    }

    fun onTokenChanged(value: String) {
        _uiState.update { state ->
            state.copy(tokenInput = value, errorMessage = null)
        }
    }

    fun submitToken() {
        val current = _uiState.value
        if (current.isValidating) return

        val trimmed = current.tokenInput.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Masukkan TMDB API Read Access Token terlebih dahulu.")
            }
            return
        }

        _uiState.update { it.copy(isValidating = true, errorMessage = null) }

        viewModelScope.launch {
            when (val result = validator.validate(trimmed)) {
                TmdbAuthResult.Valid -> {
                    secureKeyStore.set(SecureKeys.TMDB_API_KEY, trimmed)
                    _uiState.update {
                        it.copy(
                            isValidating = false,
                            errorMessage = null,
                            isSkippedOffline = false,
                            startDestination = AppStartDestination.MAIN,
                        )
                    }
                }

                TmdbAuthResult.InvalidToken -> {
                    _uiState.update {
                        it.copy(
                            isValidating = false,
                            errorMessage = "Token TMDB tidak valid (401/403). Pastikan Anda memakai API Read Access Token.",
                        )
                    }
                }

                TmdbAuthResult.Unreachable -> {
                    _uiState.update {
                        it.copy(
                            isValidating = false,
                            errorMessage = "Server TMDB tidak dapat dijangkau. Periksa koneksi internet Anda.",
                        )
                    }
                }

                is TmdbAuthResult.HttpError -> {
                    _uiState.update {
                        it.copy(
                            isValidating = false,
                            errorMessage = "TMDB mengembalikan error HTTP ${result.code}.",
                        )
                    }
                }
            }
        }
    }

    fun skipSetup() {
        _uiState.update {
            it.copy(
                isSkippedOffline = true,
                errorMessage = null,
                startDestination = AppStartDestination.MAIN,
            )
        }
    }

    fun resetToSetup() {
        _uiState.value = SetupUiState(
            startDestination = AppStartDestination.SETUP,
            tokenInput = "",
            isValidating = false,
            errorMessage = null,
            isSkippedOffline = false,
        )
    }
}
