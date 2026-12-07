package com.streambert.android.feature.setup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

sealed interface TmdbAuthResult {
    data object Valid : TmdbAuthResult
    data object InvalidToken : TmdbAuthResult
    data object Unreachable : TmdbAuthResult
    data class HttpError(val code: Int) : TmdbAuthResult
}

interface TmdbTokenValidator {
    suspend fun validate(token: String): TmdbAuthResult
}

class OkHttpTmdbTokenValidator(
    private val client: OkHttpClient,
    private val baseUrl: String = DEFAULT_TMDB_BASE_URL,
) : TmdbTokenValidator {

    override suspend fun validate(token: String): TmdbAuthResult = withContext(Dispatchers.IO) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return@withContext TmdbAuthResult.InvalidToken

        val url = "${baseUrl.trimEnd('/')}/configuration"
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $trimmed")
            .header("Accept", "application/json")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> TmdbAuthResult.Valid
                    response.code == 401 || response.code == 403 -> TmdbAuthResult.InvalidToken
                    else -> TmdbAuthResult.HttpError(response.code)
                }
            }
        } catch (_: IOException) {
            TmdbAuthResult.Unreachable
        }
    }

    companion object {
        const val DEFAULT_TMDB_BASE_URL = "https://api.themoviedb.org/3"
    }
}
