package com.streambert.android.core.storage

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Base64

object SecureKeys {
    const val TMDB_API_KEY = "apikey"
    const val SUBDL_API_KEY = "subdlApiKey"
    const val WYZIE_API_KEY = "wyzieApiKey"
}

interface SecureKeyStore {
    suspend fun get(key: String): String?
    suspend fun set(key: String, value: String?)
    suspend fun remove(key: String)
}

/**
 * Pembungkus enkripsi AEAD berbasis Google Tink yang murni memakai JVM Base64
 * agar dapat diuji langsung lewat unit test tanpa ketergantungan framework Android.
 */
class TinkCipher(private val aead: Aead) {
    fun encrypt(plaintext: String, associatedData: String): String {
        val cipherBytes = aead.encrypt(
            plaintext.toByteArray(Charsets.UTF_8),
            associatedData.toByteArray(Charsets.UTF_8),
        )
        return Base64.getEncoder().encodeToString(cipherBytes)
    }

    fun decrypt(ciphertextBase64: String, associatedData: String): String? {
        return try {
            val cipherBytes = Base64.getDecoder().decode(ciphertextBase64)
            val plainBytes = aead.decrypt(
                cipherBytes,
                associatedData.toByteArray(Charsets.UTF_8),
            )
            plainBytes.toString(Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}

class TinkSecureKeyStore(context: Context) : SecureKeyStore {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(VALUES_PREFS, Context.MODE_PRIVATE)
    }
    private val initMutex = Mutex()
    @Volatile
    private var cachedCipher: TinkCipher? = null

    private suspend fun getCipher(): TinkCipher {
        cachedCipher?.let { return it }
        return initMutex.withLock {
            cachedCipher?.let { return it }
            AeadConfig.register()
            val keysetHandle = AndroidKeysetManager.Builder()
                .withSharedPref(appContext, KEYSET_NAME, KEYSET_PREFS)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri(MASTER_KEY_URI)
                .build()
                .keysetHandle
            val aead = keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
            TinkCipher(aead).also { cachedCipher = it }
        }
    }

    override suspend fun get(key: String): String? = withContext(Dispatchers.IO) {
        val encoded = prefs.getString(key, null) ?: return@withContext null
        getCipher().decrypt(encoded, key)
    }

    override suspend fun set(key: String, value: String?) {
        withContext(Dispatchers.IO) {
            if (value.isNullOrBlank()) {
                prefs.edit().remove(key).commit()
            } else {
                val encrypted = getCipher().encrypt(value, key)
                prefs.edit().putString(key, encrypted).commit()
            }
        }
    }

    override suspend fun remove(key: String) {
        withContext(Dispatchers.IO) {
            prefs.edit().remove(key).commit()
        }
    }

    private companion object {
        const val KEYSET_NAME = "streambert_master_keyset"
        const val KEYSET_PREFS = "streambert_secure_keyset"
        const val VALUES_PREFS = "streambert_secure_values"
        const val MASTER_KEY_URI = "android-keystore://streambert_master_key"
    }
}
