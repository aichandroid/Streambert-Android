package com.streambert.android.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.streambert.android.core.designsystem.AccentPreset
import com.streambert.android.core.designsystem.ThemePreset
import com.streambert.android.core.i18n.normalizeAppLanguageCode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.streambertPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "streambert_prefs",
)

data class AppearanceSettings(
    val themeId: String = ThemePreset.DARK.id,
    val accentId: String = AccentPreset.RED.id,
    val tmdbLanguage: String = "en-US",
    val compactMode: Boolean = false,
    val fontScale: Float = 1.0f,
    val reduceAnimations: Boolean = false,
    val appLanguage: String = "en",
)

enum class AniSkipMode(val id: String, val label: String) {
    OFF("off", "Off"),
    MANUAL("manual", "Manual Button"),
    AUTO("auto", "Auto Skip");

    companion object {
        fun fromId(id: String?): AniSkipMode =
            entries.firstOrNull { it.id == id } ?: MANUAL
    }
}

object HomeRowIds {
    const val CONTINUE = "continue"
    const val RECOMMENDED = "recommended"
    const val TRENDING_MOVIES = "trendingMovies"
    const val TRENDING_TV = "trendingTV"
    const val TOP_RATED = "topRated"

    val DEFAULT_ORDER: List<String> = listOf(
        CONTINUE,
        RECOMMENDED,
        TRENDING_MOVIES,
        TRENDING_TV,
        TOP_RATED,
    )

    val DEFAULT_VISIBLE: Map<String, Boolean> = DEFAULT_ORDER.associateWith { true }

    fun normalizeOrder(rawOrder: List<String>?): List<String> {
        if (rawOrder.isNullOrEmpty()) return DEFAULT_ORDER
        val known = DEFAULT_ORDER.toSet()
        val kept = rawOrder.filter { it in known }.distinct()
        val missing = DEFAULT_ORDER.filter { it !in kept }
        return kept + missing
    }

    fun normalizeVisible(rawVisible: Map<String, Boolean>?): Map<String, Boolean> {
        if (rawVisible.isNullOrEmpty()) return DEFAULT_VISIBLE
        return DEFAULT_VISIBLE + rawVisible.filterKeys { it in DEFAULT_ORDER }
    }
}

data class PlaybackSettings(
    val watchedThresholdSeconds: Int = 20,
    val autoplayNextEnabled: Boolean = true,
    val autoplayCountdownSeconds: Int = 5,
    val aniSkipMode: AniSkipMode = AniSkipMode.MANUAL,
    val invidiousBaseUrl: String = DEFAULT_INVIDIOUS_URL,
    val preferredSubtitleLang: String = "en",
    val defaultSourceId: String = "vidrift",
    val defaultDubMode: String = "sub",
    val ageLimit: Int? = null,
    val ratingCountry: String = "US",
    val homeRowOrder: List<String> = HomeRowIds.DEFAULT_ORDER,
    val homeRowVisible: Map<String, Boolean> = HomeRowIds.DEFAULT_VISIBLE,
    val notifyDownloadComplete: Boolean = true,
    val notifyNewEpisode: Boolean = true,
    val scheduledBackupEnabled: Boolean = false,
    val scheduledBackupFrequency: String = "weekly",
    val scheduledBackupKeepCount: Int = 5,
    val scheduledBackupFolderUri: String = "",
    val localMediaFolderUri: String = "",
) {
    companion object {
        const val DEFAULT_INVIDIOUS_URL = "https://inv.nadeko.net"
    }
}

interface UserPreferencesStore {
    val appearance: Flow<AppearanceSettings>
    val playbackSettings: Flow<PlaybackSettings>
    suspend fun setTheme(themeId: String)
    suspend fun setAccent(accentId: String)
    suspend fun setTmdbLanguage(lang: String)
    suspend fun setCompactMode(enabled: Boolean)
    suspend fun setFontScale(scale: Float)
    suspend fun setReduceAnimations(enabled: Boolean)
    suspend fun setAppLanguage(langCode: String)
    suspend fun setWatchedThreshold(seconds: Int)
    suspend fun setAutoplayNextEnabled(enabled: Boolean)
    suspend fun setAutoplayCountdownSeconds(seconds: Int)
    suspend fun setAniSkipMode(mode: AniSkipMode)
    suspend fun setInvidiousBaseUrl(url: String)
    suspend fun setPreferredSubtitleLang(lang: String)
    suspend fun setDefaultSourceId(sourceId: String)
    suspend fun setDefaultDubMode(dubMode: String)
    suspend fun setAgeLimit(limit: Int?)
    suspend fun setRatingCountry(countryCode: String)
    suspend fun setHomeLayout(order: List<String>, visible: Map<String, Boolean>)
    suspend fun setNotifyDownloadComplete(enabled: Boolean)
    suspend fun setNotifyNewEpisode(enabled: Boolean)
    suspend fun setScheduledBackupConfig(
        enabled: Boolean,
        frequency: String,
        keepCount: Int,
        folderUri: String,
    )
    suspend fun setLocalMediaFolderUri(uri: String)
    suspend fun resetAllPreferences()
}

class DataStoreUserPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
) : UserPreferencesStore {

    override val appearance: Flow<AppearanceSettings> = dataStore.data.map { prefs ->
        AppearanceSettings(
            themeId = prefs[KEY_THEME] ?: ThemePreset.DARK.id,
            accentId = prefs[KEY_ACCENT] ?: AccentPreset.RED.id,
            tmdbLanguage = prefs[KEY_TMDB_LANGUAGE] ?: "en-US",
            compactMode = prefs[KEY_COMPACT_MODE] ?: false,
            fontScale = (prefs[KEY_FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.3f),
            reduceAnimations = prefs[KEY_REDUCE_ANIMATIONS] ?: false,
            appLanguage = normalizeAppLanguageCode(prefs[KEY_APP_LANGUAGE]),
        )
    }

    override val playbackSettings: Flow<PlaybackSettings> = dataStore.data.map { prefs ->
        val rawAge = prefs[KEY_AGE_LIMIT] ?: -1
        val rawOrder = prefs[KEY_HOME_ROW_ORDER]?.split(",")?.filter { it.isNotBlank() }
        val rawVisible = prefs[KEY_HOME_ROW_VISIBLE]
            ?.split(",")
            ?.mapNotNull { entry ->
                val parts = entry.split("=")
                if (parts.size == 2) parts[0] to (parts[1] != "false") else null
            }
            ?.toMap()

        PlaybackSettings(
            watchedThresholdSeconds = (prefs[KEY_WATCHED_THRESHOLD] ?: 20).coerceIn(5, 180),
            autoplayNextEnabled = prefs[KEY_AUTOPLAY_NEXT_ENABLED] ?: true,
            autoplayCountdownSeconds = (prefs[KEY_AUTOPLAY_COUNTDOWN_SECONDS] ?: 5).coerceIn(0, 30),
            aniSkipMode = AniSkipMode.fromId(prefs[KEY_ANISKIP_MODE]),
            invidiousBaseUrl = (prefs[KEY_INVIDIOUS_BASE_URL] ?: PlaybackSettings.DEFAULT_INVIDIOUS_URL)
                .trim()
                .trimEnd('/')
                .ifBlank { PlaybackSettings.DEFAULT_INVIDIOUS_URL },
            preferredSubtitleLang = prefs[KEY_PREFERRED_SUB_LANG] ?: "en",
            defaultSourceId = prefs[KEY_DEFAULT_SOURCE_ID] ?: "vidrift",
            defaultDubMode = if (prefs[KEY_DEFAULT_DUB_MODE] == "dub") "dub" else "sub",
            ageLimit = rawAge.takeIf { it >= 0 },
            ratingCountry = prefs[KEY_RATING_COUNTRY] ?: "US",
            homeRowOrder = HomeRowIds.normalizeOrder(rawOrder),
            homeRowVisible = HomeRowIds.normalizeVisible(rawVisible),
            notifyDownloadComplete = prefs[KEY_NOTIFY_DOWNLOAD_COMPLETE] ?: true,
            notifyNewEpisode = prefs[KEY_NOTIFY_NEW_EPISODE] ?: true,
            scheduledBackupEnabled = prefs[KEY_SCHEDULED_BACKUP_ENABLED] ?: false,
            scheduledBackupFrequency = prefs[KEY_SCHEDULED_BACKUP_FREQ] ?: "weekly",
            scheduledBackupKeepCount = (prefs[KEY_SCHEDULED_BACKUP_KEEP] ?: 5).coerceIn(1, 30),
            scheduledBackupFolderUri = prefs[KEY_SCHEDULED_BACKUP_FOLDER] ?: "",
            localMediaFolderUri = prefs[KEY_LOCAL_MEDIA_FOLDER] ?: "",
        )
    }

    override suspend fun setTheme(themeId: String) {
        dataStore.edit { prefs -> prefs[KEY_THEME] = themeId }
    }

    override suspend fun setAccent(accentId: String) {
        dataStore.edit { prefs -> prefs[KEY_ACCENT] = accentId }
    }

    override suspend fun setTmdbLanguage(lang: String) {
        dataStore.edit { prefs -> prefs[KEY_TMDB_LANGUAGE] = lang }
    }

    override suspend fun setCompactMode(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_COMPACT_MODE] = enabled }
    }

    override suspend fun setFontScale(scale: Float) {
        dataStore.edit { prefs -> prefs[KEY_FONT_SCALE] = scale.coerceIn(0.85f, 1.3f) }
    }

    override suspend fun setReduceAnimations(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_REDUCE_ANIMATIONS] = enabled }
    }

    override suspend fun setAppLanguage(langCode: String) {
        dataStore.edit { prefs -> prefs[KEY_APP_LANGUAGE] = normalizeAppLanguageCode(langCode) }
    }

    override suspend fun setWatchedThreshold(seconds: Int) {
        dataStore.edit { prefs -> prefs[KEY_WATCHED_THRESHOLD] = seconds.coerceIn(5, 180) }
    }

    override suspend fun setAutoplayNextEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_AUTOPLAY_NEXT_ENABLED] = enabled }
    }

    override suspend fun setAutoplayCountdownSeconds(seconds: Int) {
        dataStore.edit { prefs -> prefs[KEY_AUTOPLAY_COUNTDOWN_SECONDS] = seconds.coerceIn(0, 30) }
    }

    override suspend fun setAniSkipMode(mode: AniSkipMode) {
        dataStore.edit { prefs -> prefs[KEY_ANISKIP_MODE] = mode.id }
    }

    override suspend fun setInvidiousBaseUrl(url: String) {
        val cleaned = url.trim().trimEnd('/').ifBlank { PlaybackSettings.DEFAULT_INVIDIOUS_URL }
        dataStore.edit { prefs -> prefs[KEY_INVIDIOUS_BASE_URL] = cleaned }
    }

    override suspend fun setPreferredSubtitleLang(lang: String) {
        dataStore.edit { prefs -> prefs[KEY_PREFERRED_SUB_LANG] = lang.trim() }
    }

    override suspend fun setDefaultSourceId(sourceId: String) {
        dataStore.edit { prefs -> prefs[KEY_DEFAULT_SOURCE_ID] = sourceId }
    }

    override suspend fun setDefaultDubMode(dubMode: String) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_DUB_MODE] = if (dubMode == "dub") "dub" else "sub"
        }
    }

    override suspend fun setAgeLimit(limit: Int?) {
        dataStore.edit { prefs -> prefs[KEY_AGE_LIMIT] = limit ?: -1 }
    }

    override suspend fun setRatingCountry(countryCode: String) {
        dataStore.edit { prefs -> prefs[KEY_RATING_COUNTRY] = countryCode.uppercase() }
    }

    override suspend fun setHomeLayout(order: List<String>, visible: Map<String, Boolean>) {
        val normalizedOrder = HomeRowIds.normalizeOrder(order)
        val normalizedVisible = HomeRowIds.normalizeVisible(visible)
        dataStore.edit { prefs ->
            prefs[KEY_HOME_ROW_ORDER] = normalizedOrder.joinToString(",")
            prefs[KEY_HOME_ROW_VISIBLE] = normalizedVisible.entries.joinToString(",") { "${it.key}=${it.value}" }
        }
    }

    override suspend fun setNotifyDownloadComplete(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_NOTIFY_DOWNLOAD_COMPLETE] = enabled }
    }

    override suspend fun setNotifyNewEpisode(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_NOTIFY_NEW_EPISODE] = enabled }
    }

    override suspend fun setScheduledBackupConfig(
        enabled: Boolean,
        frequency: String,
        keepCount: Int,
        folderUri: String,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_SCHEDULED_BACKUP_ENABLED] = enabled
            prefs[KEY_SCHEDULED_BACKUP_FREQ] = frequency
            prefs[KEY_SCHEDULED_BACKUP_KEEP] = keepCount.coerceIn(1, 30)
            prefs[KEY_SCHEDULED_BACKUP_FOLDER] = folderUri
        }
    }

    override suspend fun setLocalMediaFolderUri(uri: String) {
        dataStore.edit { prefs -> prefs[KEY_LOCAL_MEDIA_FOLDER] = uri }
    }

    override suspend fun resetAllPreferences() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_ACCENT = stringPreferencesKey("accentColor")
        val KEY_TMDB_LANGUAGE = stringPreferencesKey("tmdbLang")
        val KEY_COMPACT_MODE = booleanPreferencesKey("compactMode")
        val KEY_FONT_SCALE = floatPreferencesKey("fontScale")
        val KEY_REDUCE_ANIMATIONS = booleanPreferencesKey("reduceAnimations")
        val KEY_APP_LANGUAGE = stringPreferencesKey("appLanguage")
        val KEY_WATCHED_THRESHOLD = intPreferencesKey("watchedThreshold")
        val KEY_AUTOPLAY_NEXT_ENABLED = booleanPreferencesKey("autoplayNextEnabled")
        val KEY_AUTOPLAY_COUNTDOWN_SECONDS = intPreferencesKey("autoplayCountdownSeconds")
        val KEY_ANISKIP_MODE = stringPreferencesKey("aniSkipMode")
        val KEY_INVIDIOUS_BASE_URL = stringPreferencesKey("invidiousBaseUrl")
        val KEY_PREFERRED_SUB_LANG = stringPreferencesKey("preferredSubLang")
        val KEY_DEFAULT_SOURCE_ID = stringPreferencesKey("defaultSourceId")
        val KEY_DEFAULT_DUB_MODE = stringPreferencesKey("defaultDubMode")
        val KEY_AGE_LIMIT = intPreferencesKey("ageLimit")
        val KEY_RATING_COUNTRY = stringPreferencesKey("ratingCountry")
        val KEY_HOME_ROW_ORDER = stringPreferencesKey("homeRowOrder")
        val KEY_HOME_ROW_VISIBLE = stringPreferencesKey("homeRowVisible")
        val KEY_NOTIFY_DOWNLOAD_COMPLETE = booleanPreferencesKey("notifyDownloadComplete")
        val KEY_NOTIFY_NEW_EPISODE = booleanPreferencesKey("notifyNewEpisode")
        val KEY_SCHEDULED_BACKUP_ENABLED = booleanPreferencesKey("scheduledBackupEnabled")
        val KEY_SCHEDULED_BACKUP_FREQ = stringPreferencesKey("scheduledBackupFreq")
        val KEY_SCHEDULED_BACKUP_KEEP = intPreferencesKey("scheduledBackupKeep")
        val KEY_SCHEDULED_BACKUP_FOLDER = stringPreferencesKey("scheduledBackupFolder")
        val KEY_LOCAL_MEDIA_FOLDER = stringPreferencesKey("localMediaFolder")
    }
}
