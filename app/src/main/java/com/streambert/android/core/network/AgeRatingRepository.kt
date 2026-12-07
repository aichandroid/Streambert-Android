package com.streambert.android.core.network

import com.streambert.android.core.storage.PersistentCacheStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

data class RatingCountryOption(
    val code: String,
    val label: String,
)

@Serializable
data class ContentAgeRating(
    val certification: String? = null,
    val minAge: Int? = null,
)

interface AgeRatingProvider {
    suspend fun getRating(mediaType: String, tmdbId: Int, countryCode: String): ContentAgeRating
}

object AgeRatingCatalog {
    val RATING_COUNTRIES: List<RatingCountryOption> = listOf(
        RatingCountryOption("US", "United States (MPAA / TV Parental)"),
        RatingCountryOption("DE", "Germany (FSK)"),
        RatingCountryOption("GB", "United Kingdom (BBFC)"),
        RatingCountryOption("FR", "France (CNC)"),
        RatingCountryOption("AU", "Australia (ACB)"),
        RatingCountryOption("NZ", "New Zealand (OFLC)"),
        RatingCountryOption("BR", "Brazil (DEJUS)"),
        RatingCountryOption("CA", "Canada (CRTC)"),
        RatingCountryOption("JP", "Japan (EIRIN)"),
    )

    private val CERT_TO_AGE: Map<String, Map<String, Int>> = mapOf(
        "US" to mapOf(
            "g" to 0,
            "nr" to 0,
            "not rated" to 0,
            "unrated" to 0,
            "tv-y" to 0,
            "tv-y7" to 7,
            "tv-g" to 0,
            "pg" to 7,
            "tv-pg" to 7,
            "pg-13" to 13,
            "tv-13" to 13,
            "tv-14" to 14,
            "r" to 17,
            "nc-17" to 18,
            "tv-ma" to 18,
            "x" to 18,
        ),
        "DE" to mapOf(
            "fsk 0" to 0,
            "0" to 0,
            "fsk 6" to 6,
            "6" to 6,
            "fsk 12" to 12,
            "12" to 12,
            "fsk 16" to 16,
            "16" to 16,
            "fsk 18" to 18,
            "18" to 18,
            "ab 0" to 0,
            "ab 6" to 6,
            "ab 12" to 12,
            "ab 16" to 16,
            "ab 18" to 18,
        ),
        "GB" to mapOf(
            "u" to 0,
            "uc" to 0,
            "pg" to 7,
            "12a" to 12,
            "12" to 12,
            "15" to 15,
            "18" to 18,
            "r18" to 18,
        ),
        "FR" to mapOf(
            "u" to 0,
            "g" to 0,
            "tous publics" to 0,
            "10" to 10,
            "12" to 12,
            "16" to 16,
            "18" to 18,
        ),
        "AU" to mapOf(
            "g" to 0,
            "pg" to 7,
            "m" to 15,
            "ma" to 15,
            "ma 15+" to 15,
            "ma15+" to 15,
            "r" to 18,
            "r 18+" to 18,
            "r18+" to 18,
            "x 18+" to 18,
            "x18+" to 18,
            "rc" to 18,
        ),
        "NZ" to mapOf(
            "g" to 0,
            "pg" to 7,
            "m" to 0,
            "r13" to 13,
            "r15" to 15,
            "r16" to 16,
            "r18" to 18,
            "rp13" to 13,
            "rp16" to 16,
        ),
        "BR" to mapOf(
            "l" to 0,
            "livre" to 0,
            "10" to 10,
            "12" to 12,
            "14" to 14,
            "16" to 16,
            "18" to 18,
        ),
        "CA" to mapOf(
            "g" to 0,
            "pg" to 7,
            "14a" to 14,
            "18a" to 18,
            "r" to 18,
            "a" to 18,
            "13+" to 13,
            "16+" to 16,
            "18+" to 18,
        ),
        "JP" to mapOf(
            "g" to 0,
            "pg12" to 12,
            "pg-12" to 12,
            "r15" to 15,
            "r-15" to 15,
            "r18" to 18,
            "r-18" to 18,
            "rz-18" to 18,
        ),
    )

    private val SPACE_REGEX = Regex("\\s+")

    fun certToMinAge(cert: String?, countryCode: String): Int? {
        if (cert.isNullOrBlank()) return null
        val normalizedCountry = countryCode.trim().uppercase(Locale.US)
        val map = CERT_TO_AGE[normalizedCountry] ?: CERT_TO_AGE["US"].orEmpty()
        val key = cert.trim().lowercase(Locale.US)
        map[key]?.let { return it }

        val stripped = key.replace(SPACE_REGEX, "")
        for ((entryKey, age) in map) {
            if (entryKey.replace(SPACE_REGEX, "") == stripped) {
                return age
            }
        }
        return null
    }

    fun isAgeRestricted(contentMinAge: Int?, ageLimitSetting: Int?): Boolean {
        if (ageLimitSetting == null || contentMinAge == null) return false
        return contentMinAge > ageLimitSetting
    }
}

class DefaultAgeRatingRepository(
    private val tmdbApi: TmdbApi,
    private val cacheStore: PersistentCacheStore,
) : AgeRatingProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    override suspend fun getRating(
        mediaType: String,
        tmdbId: Int,
        countryCode: String,
    ): ContentAgeRating {
        if (tmdbId <= 0) return ContentAgeRating()
        val kind = if (mediaType == "tv") "tv" else "movie"
        val normalizedCountry = countryCode.trim().uppercase(Locale.US).ifBlank { "US" }
        val cacheKey = "agerating_${kind}_${tmdbId}_$normalizedCountry"

        cacheStore.get(cacheKey, SEVEN_DAYS_MS)?.let { cachedJson ->
            runCatching { json.decodeFromString<ContentAgeRating>(cachedJson) }
                .getOrNull()
                ?.let { return it }
        }

        val resolved = runCatching {
            if (kind == "tv") {
                resolveTvRating(tmdbId, normalizedCountry)
            } else {
                resolveMovieRating(tmdbId, normalizedCountry)
            }
        }.getOrNull()

        if (resolved != null) {
            runCatching { cacheStore.put(cacheKey, json.encodeToString(resolved)) }
            return resolved
        }

        return ContentAgeRating()
    }

    private suspend fun resolveMovieRating(tmdbId: Int, countryCode: String): ContentAgeRating {
        val res = tmdbApi.getMovieReleaseDates(tmdbId).results
        val codesToTry = if (countryCode != "US") listOf(countryCode, "US") else listOf("US")
        for (code in codesToTry) {
            val entry = res.firstOrNull { it.isoCountry.equals(code, ignoreCase = true) } ?: continue
            val sorted = entry.releaseDates.sortedBy { if (it.type == 3) 0 else 1 }
            val cert = sorted.firstNotNullOfOrNull { it.certification?.trim()?.takeIf(String::isNotEmpty) }
            if (cert != null) {
                return ContentAgeRating(
                    certification = cert,
                    minAge = AgeRatingCatalog.certToMinAge(cert, code),
                )
            }
        }
        return ContentAgeRating()
    }

    private suspend fun resolveTvRating(tmdbId: Int, countryCode: String): ContentAgeRating {
        val res = tmdbApi.getTvContentRatings(tmdbId).results
        val codesToTry = if (countryCode != "US") listOf(countryCode, "US") else listOf("US")
        for (code in codesToTry) {
            val entry = res.firstOrNull { it.isoCountry.equals(code, ignoreCase = true) } ?: continue
            val cert = entry.rating?.trim()?.takeIf(String::isNotEmpty)
            if (cert != null) {
                return ContentAgeRating(
                    certification = cert,
                    minAge = AgeRatingCatalog.certToMinAge(cert, code),
                )
            }
        }
        return ContentAgeRating()
    }

    private companion object {
        const val SEVEN_DAYS_MS = 7L * 24 * 60 * 60 * 1000L
    }
}
