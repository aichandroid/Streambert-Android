package com.streambert.android.core.storage

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun preferencesRepositoryReadsDefaultsAndPersistsUpdates() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("test_prefs.preferences_pb") },
        )
        val repo = DataStoreUserPreferencesRepository(dataStore)

        val initial = repo.appearance.first()
        assertEquals("dark", initial.themeId)
        assertEquals("red", initial.accentId)
        assertEquals("en-US", initial.tmdbLanguage)
        assertEquals(false, initial.compactMode)

        repo.setTheme("amoled")
        repo.setAccent("blue")
        repo.setTmdbLanguage("id-ID")
        repo.setCompactMode(true)

        val updated = repo.appearance.first()
        assertEquals("amoled", updated.themeId)
        assertEquals("blue", updated.accentId)
        assertEquals("id-ID", updated.tmdbLanguage)
        assertEquals(true, updated.compactMode)

        val defaultPlayback = repo.playbackSettings.first()
        assertEquals(20, defaultPlayback.watchedThresholdSeconds)
        assertEquals(true, defaultPlayback.autoplayNextEnabled)
        assertEquals(5, defaultPlayback.autoplayCountdownSeconds)
        assertEquals(AniSkipMode.MANUAL, defaultPlayback.aniSkipMode)

        repo.setWatchedThreshold(30)
        repo.setAutoplayNextEnabled(false)
        repo.setAutoplayCountdownSeconds(0)
        repo.setAniSkipMode(AniSkipMode.AUTO)
        repo.setInvidiousBaseUrl("https://inv.tux.pizza/")
        repo.setPreferredSubtitleLang("id")

        val updatedPlayback = repo.playbackSettings.first()
        assertEquals(30, updatedPlayback.watchedThresholdSeconds)
        assertEquals(false, updatedPlayback.autoplayNextEnabled)
        assertEquals(0, updatedPlayback.autoplayCountdownSeconds)
        assertEquals(AniSkipMode.AUTO, updatedPlayback.aniSkipMode)
        assertEquals("https://inv.tux.pizza", updatedPlayback.invidiousBaseUrl)
        assertEquals("id", updatedPlayback.preferredSubtitleLang)
    }

    @Test
    fun tinkCipherEncryptsDecryptsAndRejectsTamperedData() {
        AeadConfig.register()
        val handle = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM)
        val aead = handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        val cipher = TinkCipher(aead)

        val token = "eyJhbGciOiJIUzI1NiJ9.sample-tmdb-token"
        val encrypted = cipher.encrypt(token, SecureKeys.TMDB_API_KEY)

        assertNotEquals(token, encrypted)
        assertEquals(token, cipher.decrypt(encrypted, SecureKeys.TMDB_API_KEY))
        assertNull(cipher.decrypt(encrypted, SecureKeys.SUBDL_API_KEY))
        assertNull(cipher.decrypt("not-valid-base64!!!", SecureKeys.TMDB_API_KEY))
    }
}
