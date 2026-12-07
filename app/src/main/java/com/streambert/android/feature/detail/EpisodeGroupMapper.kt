package com.streambert.android.feature.detail

import com.streambert.android.core.network.TmdbEpisodeGroupResponse
import java.time.LocalDate
import java.time.temporal.ChronoUnit

val EPISODE_GROUP_IDS: Map<Int, String> = mapOf(
    // Money Heist / La Casa de Papel, urutan Netflix (13+9+8+8+5+5 episode)
    71446 to "5eb730dfca7ec6001f7beb51",
)

data class MappedEpisode(
    val season: Int,
    val episode: Int,
)

fun buildEpisodeGroupMap(groupData: TmdbEpisodeGroupResponse?): Map<String, MappedEpisode> {
    if (groupData == null || groupData.groups.isEmpty()) return emptyMap()
    val result = LinkedHashMap<String, MappedEpisode>()
    val sortedGroups = groupData.groups.sortedBy { it.order }
    sortedGroups.forEachIndexed { groupIndex, group ->
        val sourceSeason = groupIndex + 1
        val sortedEpisodes = group.episodes.sortedBy { it.order }
        sortedEpisodes.forEachIndexed { epIndex, ep ->
            result["${ep.seasonNumber}_${ep.episodeNumber}"] = MappedEpisode(
                season = sourceSeason,
                episode = epIndex + 1,
            )
        }
    }
    return result
}

fun applyEpisodeMapping(
    season: Int,
    episode: Int,
    groupMap: Map<String, MappedEpisode>?,
): MappedEpisode {
    return groupMap?.get("${season}_${episode}") ?: MappedEpisode(season, episode)
}

fun parseLocalAirDate(airDate: String?): LocalDate? {
    val raw = airDate?.trim()?.take(10) ?: return null
    if (raw.length < 10) return null
    return runCatching { LocalDate.parse(raw) }.getOrNull()
}

fun isEpisodeUnreleased(airDate: String?, today: LocalDate = LocalDate.now()): Boolean {
    val date = parseLocalAirDate(airDate) ?: return false
    return date.isAfter(today)
}

fun daysUntilRelease(airDate: String?, today: LocalDate = LocalDate.now()): Long? {
    val date = parseLocalAirDate(airDate) ?: return null
    if (!date.isAfter(today)) return null
    return ChronoUnit.DAYS.between(today, date)
}
