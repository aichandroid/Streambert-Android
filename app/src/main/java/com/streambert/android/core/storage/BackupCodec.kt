package com.streambert.android.core.storage

import com.streambert.android.core.designsystem.AccentPreset
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.network.TmdbImageUrl
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * Codec backup JSON yang kompatibel 1:1 dengan skema desktop (`src/utils/backup.js`).
 */
object BackupCodec {
    val BACKUP_KEYS: Set<String> = setOf(
        // Watch data
        "saved",
        "savedOrder",
        "history",
        "progress",
        "watched",
        // UI / layout preferences
        "homeRowOrder",
        "homeRowVisible",
        "homeViewMode",
        "startPage",
        // Player preferences
        "playerSource",
        "hianimeDubMode",
        "introSkipMode",
        // Other Stuff
        "ageLimit",
        "ratingCountry",
        "watchedThreshold",
        "autoplayNextEnabled",
        "autoplayNextDuration",
        "autoplayNextLayout",
        // Subtitles
        "subtitleDownload",
        "subtitleLang",
        // Paths & folders
        "downloadPath",
        "downloaderFolder",
        // Misc settings
        "invidiousBase",
        "autoCheckUpdates",
        // Search history
        "searchHistory",
        // Appearance & behaviour
        "accentColor",
        "fontSize",
        "compactMode",
        "reduceAnimations",
        "librarySort",
        "historyEnabled",
        // TMDB metadata language
        "tmdbLang",
        // Notification preferences
        "notifyDownloadComplete",
        "notifyNewEpisode",
        // Episode-release cache
        "episodeReleaseCache",
    )

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val rawJson = Json {
        ignoreUnknownKeys = true
    }

    fun encodeBackup(
        dataMap: Map<String, JsonElement>,
        exportedAtIso: String = Instant.now().toString(),
    ): String {
        val filtered = buildJsonObject {
            for ((key, value) in dataMap) {
                if (key in BACKUP_KEYS && value !is JsonNull) {
                    put(key, value)
                }
            }
        }
        val envelope = buildJsonObject {
            put("version", 1)
            put("exportedAt", exportedAtIso)
            put("data", filtered)
        }
        return prettyJson.encodeToString(envelope)
    }

    fun decodeAndFilterBackup(rawText: String): Result<Map<String, JsonElement>> {
        return runCatching {
            val root = rawJson.parseToJsonElement(rawText) as? JsonObject
                ?: error(AppLanguageHolder.strings.backupInvalidJsonObj)
            val dataObj = when {
                root.containsKey("data") -> root["data"] as? JsonObject
                    ?: error(AppLanguageHolder.strings.backupInvalidDataField)
                else -> root
            }
            buildMap {
                for ((key, value) in dataObj) {
                    if (key in BACKUP_KEYS && value !is JsonNull) {
                        put(key, value)
                    }
                }
            }
        }
    }
}

interface BackupCoordinator {
    suspend fun exportBackupJson(): String
    suspend fun importBackupJson(rawJson: String): Result<Int>
}

class DefaultBackupCoordinator(
    private val savedItemsStore: SavedItemsStore,
    private val watchDataStore: WatchDataStore,
    private val searchHistoryStore: SearchHistoryStore,
    private val preferencesStore: UserPreferencesStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : BackupCoordinator {

    override suspend fun exportBackupJson(): String {
        val appearance = preferencesStore.appearance.first()
        val playback = preferencesStore.playbackSettings.first()
        val saved = savedItemsStore.getAll()
        val progress = watchDataStore.getAllProgress()
        val watched = watchDataStore.getAllWatched()
        val history = watchDataStore.getAllHistory()
        val searchQueries = searchHistoryStore.observeRecent(50).first().map { it.query }

        val dataMap = linkedMapOf<String, JsonElement>()

        dataMap["saved"] = buildJsonArray {
            saved.forEach { item ->
                add(
                    buildJsonObject {
                        put("id", item.tmdbId)
                        put("media_type", item.mediaType)
                        put("title", item.title)
                        item.posterPath?.let { put("poster_path", it) }
                        item.backdropPath?.let { put("backdrop_path", it) }
                        item.releaseYear?.let { put("release_year", it) }
                        put("vote_average", item.voteAverage)
                        put("isAnime", item.isAnime)
                        put("addedAt", item.addedAt)
                    },
                )
            }
        }
        dataMap["savedOrder"] = buildJsonArray {
            saved.forEach { add(JsonPrimitive(it.itemKey)) }
        }
        dataMap["history"] = buildJsonArray {
            history.forEach { entry ->
                add(
                    buildJsonObject {
                        put("itemKey", entry.itemKey)
                        put("mediaType", entry.mediaType)
                        put("tmdbId", entry.tmdbId)
                        put("title", entry.title)
                        entry.posterPath?.let { put("poster_path", it) }
                        entry.backdropPath?.let { put("backdrop_path", it) }
                        put("lastSeasonNumber", entry.lastSeasonNumber)
                        put("lastEpisodeNumber", entry.lastEpisodeNumber)
                        put("lastProgressKey", entry.lastProgressKey)
                        put("updatedAt", entry.updatedAt)
                    },
                )
            }
        }
        dataMap["progress"] = buildJsonObject {
            progress.forEach { p ->
                put(
                    p.progressKey,
                    buildJsonObject {
                        put("mediaType", p.mediaType)
                        put("tmdbId", p.tmdbId)
                        put("title", p.title)
                        p.posterPath?.let { put("posterPath", it) }
                        p.backdropPath?.let { put("backdropPath", it) }
                        put("seasonNumber", p.seasonNumber)
                        put("episodeNumber", p.episodeNumber)
                        p.episodeTitle?.let { put("episodeTitle", it) }
                        put("positionMs", p.positionMs)
                        put("durationMs", p.durationMs)
                        put("pct", p.progressPercent)
                        put("isAnime", p.isAnime)
                        p.anilistId?.let { put("anilistId", it) }
                        p.malId?.let { put("malId", it) }
                        put("updatedAt", p.updatedAt)
                    },
                )
            }
        }
        dataMap["watched"] = buildJsonObject {
            watched.forEach { w ->
                put(
                    w.progressKey,
                    buildJsonObject {
                        put("mediaType", w.mediaType)
                        put("tmdbId", w.tmdbId)
                        put("seasonNumber", w.seasonNumber)
                        put("episodeNumber", w.episodeNumber)
                        put("watchedAt", w.watchedAt)
                    },
                )
            }
        }
        dataMap["searchHistory"] = buildJsonArray {
            searchQueries.forEach { add(JsonPrimitive(it)) }
        }
        dataMap["homeRowOrder"] = buildJsonArray {
            playback.homeRowOrder.forEach { add(JsonPrimitive(it)) }
        }
        dataMap["homeRowVisible"] = buildJsonObject {
            playback.homeRowVisible.forEach { (k, v) -> put(k, v) }
        }
        dataMap["playerSource"] = JsonPrimitive(playback.defaultSourceId)
        dataMap["hianimeDubMode"] = JsonPrimitive(playback.defaultDubMode)
        dataMap["introSkipMode"] = JsonPrimitive(playback.aniSkipMode.id)
        playback.ageLimit?.let { dataMap["ageLimit"] = JsonPrimitive(it) }
        dataMap["ratingCountry"] = JsonPrimitive(playback.ratingCountry)
        dataMap["watchedThreshold"] = JsonPrimitive(playback.watchedThresholdSeconds)
        dataMap["autoplayNextEnabled"] = JsonPrimitive(playback.autoplayNextEnabled)
        dataMap["autoplayNextDuration"] = JsonPrimitive(playback.autoplayCountdownSeconds)
        dataMap["subtitleLang"] = JsonPrimitive(playback.preferredSubtitleLang)
        dataMap["invidiousBase"] = JsonPrimitive(playback.invidiousBaseUrl)
        dataMap["accentColor"] = JsonPrimitive(appearance.accentId)
        dataMap["fontSize"] = JsonPrimitive(appearance.fontScale)
        dataMap["compactMode"] = JsonPrimitive(appearance.compactMode)
        dataMap["reduceAnimations"] = JsonPrimitive(appearance.reduceAnimations)
        dataMap["tmdbLang"] = JsonPrimitive(appearance.tmdbLanguage)
        dataMap["notifyDownloadComplete"] = JsonPrimitive(playback.notifyDownloadComplete)
        dataMap["notifyNewEpisode"] = JsonPrimitive(playback.notifyNewEpisode)

        return BackupCodec.encodeBackup(dataMap, Instant.ofEpochMilli(clock()).toString())
    }

    override suspend fun importBackupJson(rawJson: String): Result<Int> {
        val decoded = BackupCodec.decodeAndFilterBackup(rawJson).getOrElse {
            return Result.failure(it)
        }
        var appliedCount = 0

        decoded["accentColor"]?.jsonPrimitive?.contentOrNull?.let { accent ->
            val presetId = AccentPreset.entries.firstOrNull { it.id.equals(accent, true) }?.id
                ?: AccentPreset.RED.id
            preferencesStore.setAccent(presetId)
            appliedCount++
        }
        decoded["fontSize"]?.jsonPrimitive?.floatOrNull?.let { scale ->
            preferencesStore.setFontScale(scale)
            appliedCount++
        }
        decoded["compactMode"]?.jsonPrimitive?.booleanOrNull?.let { compact ->
            preferencesStore.setCompactMode(compact)
            appliedCount++
        }
        decoded["reduceAnimations"]?.jsonPrimitive?.booleanOrNull?.let { reduce ->
            preferencesStore.setReduceAnimations(reduce)
            appliedCount++
        }
        decoded["tmdbLang"]?.jsonPrimitive?.contentOrNull?.let { lang ->
            preferencesStore.setTmdbLanguage(lang)
            appliedCount++
        }
        decoded["playerSource"]?.jsonPrimitive?.contentOrNull?.let { src ->
            preferencesStore.setDefaultSourceId(src)
            appliedCount++
        }
        decoded["hianimeDubMode"]?.jsonPrimitive?.contentOrNull?.let { dub ->
            preferencesStore.setDefaultDubMode(dub)
            appliedCount++
        }
        decoded["introSkipMode"]?.jsonPrimitive?.contentOrNull?.let { mode ->
            preferencesStore.setAniSkipMode(AniSkipMode.fromId(mode))
            appliedCount++
        }
        if ("ageLimit" in decoded) {
            preferencesStore.setAgeLimit(decoded["ageLimit"]?.jsonPrimitive?.intOrNull)
            appliedCount++
        }
        decoded["ratingCountry"]?.jsonPrimitive?.contentOrNull?.let { country ->
            preferencesStore.setRatingCountry(country)
            appliedCount++
        }
        decoded["watchedThreshold"]?.jsonPrimitive?.intOrNull?.let { sec ->
            preferencesStore.setWatchedThreshold(sec)
            appliedCount++
        }
        decoded["autoplayNextEnabled"]?.jsonPrimitive?.booleanOrNull?.let { enabled ->
            preferencesStore.setAutoplayNextEnabled(enabled)
            appliedCount++
        }
        decoded["autoplayNextDuration"]?.jsonPrimitive?.intOrNull?.let { sec ->
            preferencesStore.setAutoplayCountdownSeconds(sec)
            appliedCount++
        }
        decoded["subtitleLang"]?.jsonPrimitive?.contentOrNull?.let { lang ->
            preferencesStore.setPreferredSubtitleLang(lang)
            appliedCount++
        }
        decoded["invidiousBase"]?.jsonPrimitive?.contentOrNull?.let { url ->
            preferencesStore.setInvidiousBaseUrl(url)
            appliedCount++
        }
        decoded["notifyDownloadComplete"]?.jsonPrimitive?.booleanOrNull?.let { enabled ->
            preferencesStore.setNotifyDownloadComplete(enabled)
            appliedCount++
        }
        decoded["notifyNewEpisode"]?.jsonPrimitive?.booleanOrNull?.let { enabled ->
            preferencesStore.setNotifyNewEpisode(enabled)
            appliedCount++
        }

        val order = (decoded["homeRowOrder"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
        val visible = (decoded["homeRowVisible"] as? JsonObject)
            ?.mapNotNull { (k, v) -> v.jsonPrimitive.booleanOrNull?.let { k to it } }
            ?.toMap()
        if (order != null || visible != null) {
            val cur = preferencesStore.playbackSettings.first()
            preferencesStore.setHomeLayout(order ?: cur.homeRowOrder, visible ?: cur.homeRowVisible)
            appliedCount++
        }

        val savedArray = decoded["saved"] as? JsonArray
        if (savedArray != null) {
            val orderList = (decoded["savedOrder"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                .orEmpty()
            val parsedSaved = savedArray.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val mediaType = obj["media_type"]?.jsonPrimitive?.contentOrNull ?: "movie"
                val title = obj["title"]?.jsonPrimitive?.contentOrNull
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull
                    ?: AppLanguageHolder.strings.untitled
                SavedItem(
                    itemKey = WatchKeyBuilder.mediaKey(mediaType, id),
                    mediaType = mediaType,
                    tmdbId = id,
                    title = title,
                    posterPath = obj["poster_path"]?.jsonPrimitive?.contentOrNull,
                    backdropPath = obj["backdrop_path"]?.jsonPrimitive?.contentOrNull,
                    releaseYear = obj["release_year"]?.jsonPrimitive?.contentOrNull,
                    voteAverage = obj["vote_average"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    isAnime = obj["isAnime"]?.jsonPrimitive?.booleanOrNull ?: false,
                    addedAt = obj["addedAt"]?.jsonPrimitive?.longOrNull ?: clock(),
                )
            }
            val ordered = if (orderList.isNotEmpty()) {
                val map = parsedSaved.associateBy { it.itemKey }.toMutableMap()
                buildList {
                    orderList.forEach { key -> map.remove(key)?.let(::add) }
                    addAll(map.values)
                }
            } else {
                parsedSaved
            }
            savedItemsStore.replaceAll(ordered)
            appliedCount++
        }

        val hasWatchRestore = "progress" in decoded || "watched" in decoded || "history" in decoded
        if (hasWatchRestore) {
            val existingProgress = watchDataStore.getAllProgress()
            val existingWatched = watchDataStore.getAllWatched()
            val existingHistory = watchDataStore.getAllHistory()

            val restoredProgress = (decoded["progress"] as? JsonObject)?.entries?.mapNotNull { (key, value) ->
                val (fallbackType, fallbackId, fallbackSeason, fallbackEp) = parseProgressKey(key)
                when (value) {
                    is JsonObject -> WatchProgressItem(
                        progressKey = key,
                        mediaType = value["mediaType"]?.jsonPrimitive?.contentOrNull ?: fallbackType,
                        tmdbId = value["tmdbId"]?.jsonPrimitive?.intOrNull ?: fallbackId,
                        title = value["title"]?.jsonPrimitive?.contentOrNull ?: "Media",
                        posterPath = value["posterPath"]?.jsonPrimitive?.contentOrNull,
                        backdropPath = value["backdropPath"]?.jsonPrimitive?.contentOrNull,
                        seasonNumber = value["seasonNumber"]?.jsonPrimitive?.intOrNull ?: fallbackSeason,
                        episodeNumber = value["episodeNumber"]?.jsonPrimitive?.intOrNull ?: fallbackEp,
                        episodeTitle = value["episodeTitle"]?.jsonPrimitive?.contentOrNull,
                        positionMs = value["positionMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                        durationMs = value["durationMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                        progressPercent = value["pct"]?.jsonPrimitive?.intOrNull ?: 0,
                        isAnime = value["isAnime"]?.jsonPrimitive?.booleanOrNull ?: false,
                        anilistId = value["anilistId"]?.jsonPrimitive?.intOrNull,
                        malId = value["malId"]?.jsonPrimitive?.intOrNull,
                        updatedAt = value["updatedAt"]?.jsonPrimitive?.longOrNull ?: clock(),
                    )
                    is JsonPrimitive -> value.intOrNull?.let { pct ->
                        if (fallbackId <= 0) null else WatchProgressItem(
                            progressKey = key,
                            mediaType = fallbackType,
                            tmdbId = fallbackId,
                            title = "Media #$fallbackId",
                            seasonNumber = fallbackSeason,
                            episodeNumber = fallbackEp,
                            progressPercent = pct.coerceIn(0, 100),
                            updatedAt = clock(),
                        )
                    }
                    else -> null
                }
            } ?: existingProgress

            val restoredWatched = (decoded["watched"] as? JsonObject)?.entries?.mapNotNull { (key, value) ->
                val (fallbackType, fallbackId, fallbackSeason, fallbackEp) = parseProgressKey(key)
                val obj = value as? JsonObject
                val active = obj != null || value.jsonPrimitive.booleanOrNull == true
                if (!active || fallbackId <= 0) return@mapNotNull null
                WatchedStatusItem(
                    progressKey = key,
                    mediaType = obj?.get("mediaType")?.jsonPrimitive?.contentOrNull ?: fallbackType,
                    tmdbId = obj?.get("tmdbId")?.jsonPrimitive?.intOrNull ?: fallbackId,
                    seasonNumber = obj?.get("seasonNumber")?.jsonPrimitive?.intOrNull ?: fallbackSeason,
                    episodeNumber = obj?.get("episodeNumber")?.jsonPrimitive?.intOrNull ?: fallbackEp,
                    watchedAt = obj?.get("watchedAt")?.jsonPrimitive?.longOrNull ?: clock(),
                )
            } ?: existingWatched

            val restoredHistory = (decoded["history"] as? JsonArray)?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val mediaType = obj["mediaType"]?.jsonPrimitive?.contentOrNull
                    ?: obj["media_type"]?.jsonPrimitive?.contentOrNull
                    ?: "movie"
                val tmdbId = obj["tmdbId"]?.jsonPrimitive?.intOrNull
                    ?: obj["id"]?.jsonPrimitive?.intOrNull
                    ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull
                    ?: AppLanguageHolder.strings.backupMediaFallback(tmdbId)
                val seasonNum = obj["lastSeasonNumber"]?.jsonPrimitive?.intOrNull ?: 1
                val epNum = obj["lastEpisodeNumber"]?.jsonPrimitive?.intOrNull ?: 1
                WatchHistoryItem(
                    itemKey = obj["itemKey"]?.jsonPrimitive?.contentOrNull
                        ?: WatchKeyBuilder.mediaKey(mediaType, tmdbId),
                    mediaType = mediaType,
                    tmdbId = tmdbId,
                    title = title,
                    posterPath = obj["poster_path"]?.jsonPrimitive?.contentOrNull
                        ?: obj["posterPath"]?.jsonPrimitive?.contentOrNull,
                    backdropPath = obj["backdrop_path"]?.jsonPrimitive?.contentOrNull
                        ?: obj["backdropPath"]?.jsonPrimitive?.contentOrNull,
                    lastSeasonNumber = seasonNum,
                    lastEpisodeNumber = epNum,
                    lastProgressKey = obj["lastProgressKey"]?.jsonPrimitive?.contentOrNull
                        ?: WatchKeyBuilder.progressKey(mediaType, tmdbId, seasonNum, epNum),
                    updatedAt = obj["updatedAt"]?.jsonPrimitive?.longOrNull ?: clock(),
                )
            } ?: existingHistory

            watchDataStore.replaceAllWatchData(restoredProgress, restoredWatched, restoredHistory)
            appliedCount++
        }

        val searchArray = decoded["searchHistory"] as? JsonArray
        if (searchArray != null) {
            searchHistoryStore.clearAll()
            searchArray.asReversed().forEach { entry ->
                entry.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }?.let { query ->
                    searchHistoryStore.saveQuery(query)
                }
            }
            appliedCount++
        }

        return Result.success(appliedCount)
    }

    private data class ParsedKey(
        val mediaType: String,
        val tmdbId: Int,
        val season: Int,
        val episode: Int,
    )

    private fun parseProgressKey(key: String): ParsedKey {
        val movieMatch = MOVIE_KEY_REGEX.matchEntire(key)
        if (movieMatch != null) {
            return ParsedKey("movie", movieMatch.groupValues[1].toIntOrNull() ?: 0, 1, 1)
        }
        val tvMatch = TV_KEY_REGEX.matchEntire(key)
        if (tvMatch != null) {
            return ParsedKey(
                "tv",
                tvMatch.groupValues[1].toIntOrNull() ?: 0,
                tvMatch.groupValues[2].toIntOrNull() ?: 1,
                tvMatch.groupValues[3].toIntOrNull() ?: 1,
            )
        }
        return ParsedKey("movie", 0, 1, 1)
    }

    private companion object {
        val MOVIE_KEY_REGEX = Regex("^movie_(\\d+)$")
        val TV_KEY_REGEX = Regex("^tv_(\\d+)_s(\\d+)e(\\d+)$")
    }
}
