package com.streambert.android.feature.setup

import com.streambert.android.core.storage.SecureKeyStore
import com.streambert.android.core.storage.SecureKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = object : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(testDispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    private class FakeSecureKeyStore(
        initial: Map<String, String> = emptyMap(),
    ) : SecureKeyStore {
        private val map = initial.toMutableMap()

        override suspend fun get(key: String): String? = map[key]

        override suspend fun set(key: String, value: String?) {
            if (value.isNullOrBlank()) map.remove(key) else map[key] = value
        }

        override suspend fun remove(key: String) {
            map.remove(key)
        }
    }

    private class FakeValidator(
        var result: TmdbAuthResult = TmdbAuthResult.Valid,
    ) : TmdbTokenValidator {
        var lastToken: String? = null
        override suspend fun validate(token: String): TmdbAuthResult {
            lastToken = token
            return result
        }
    }

    @Test
    fun existingTokenGoesDirectlyToMain() = runTest(testDispatcher) {
        val store = FakeSecureKeyStore(mapOf(SecureKeys.TMDB_API_KEY to "saved-token"))
        val vm = SetupViewModel(store, FakeValidator())

        advanceUntilIdle()

        assertEquals(AppStartDestination.MAIN, vm.uiState.value.startDestination)
    }

    @Test
    fun missingTokenShowsSetupScreen() = runTest(testDispatcher) {
        val store = FakeSecureKeyStore()
        val vm = SetupViewModel(store, FakeValidator())

        advanceUntilIdle()

        assertEquals(AppStartDestination.SETUP, vm.uiState.value.startDestination)
    }

    @Test
    fun invalidTokenShowsErrorWithoutSaving() = runTest(testDispatcher) {
        val store = FakeSecureKeyStore()
        val validator = FakeValidator(TmdbAuthResult.InvalidToken)
        val vm = SetupViewModel(store, validator)
        advanceUntilIdle()

        vm.onTokenChanged("wrong-token")
        vm.submitToken()
        advanceUntilIdle()

        assertEquals(AppStartDestination.SETUP, vm.uiState.value.startDestination)
        assertNotNull(vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isValidating)
        assertNull(store.get(SecureKeys.TMDB_API_KEY))
    }

    @Test
    fun validTokenTrimsSavesAndNavigatesToMain() = runTest(testDispatcher) {
        val store = FakeSecureKeyStore()
        val validator = FakeValidator(TmdbAuthResult.Valid)
        val vm = SetupViewModel(store, validator)
        advanceUntilIdle()

        vm.onTokenChanged("  eyJvalidToken123  ")
        vm.submitToken()
        advanceUntilIdle()

        assertEquals("eyJvalidToken123", validator.lastToken)
        assertEquals("eyJvalidToken123", store.get(SecureKeys.TMDB_API_KEY))
        assertEquals(AppStartDestination.MAIN, vm.uiState.value.startDestination)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun skipSetupNavigatesToMainInOfflineMode() = runTest(testDispatcher) {
        val store = FakeSecureKeyStore()
        val vm = SetupViewModel(store, FakeValidator())
        advanceUntilIdle()

        vm.skipSetup()

        assertEquals(AppStartDestination.MAIN, vm.uiState.value.startDestination)
        assertTrue(vm.uiState.value.isSkippedOffline)
    }
}
