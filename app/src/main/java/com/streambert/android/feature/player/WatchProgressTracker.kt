package com.streambert.android.feature.player

import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.core.storage.WatchDataStore
import com.streambert.android.core.storage.WatchHistoryItem
import com.streambert.android.core.storage.WatchKeyBuilder
import com.streambert.android.core.storage.WatchProgressItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

data class NextEpisodeCandidate(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val airDate: String? = null,
    val mappedSeason: Int = seasonNumber,
    val mappedEpisode: Int = episodeNumber,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val isAgeRestricted: Boolean = false,
)

sealed interface AutoplayState {
    data object Hidden : AutoplayState
    data class Countdown(
        val nextEpisode: NextEpisodeCandidate,
        val secondsRemaining: Int,
        val isManualOnly: Boolean,
    ) : AutoplayState
}

data class WatchTickOutcome(
    val saved: Boolean = false,
    val justMarkedWatched: Boolean = false,
    val shouldTriggerAutoplay: Boolean = false,
)

fun isAirDateUnreleased(
    airDate: String?,
    today: LocalDate = LocalDate.now(),
): Boolean {
    val clean = airDate?.trim()?.take(10)
    if (clean.isNullOrBlank()) return false
    val parsed = runCatching { LocalDate.parse(clean) }.getOrNull() ?: return false
    return parsed.isAfter(today)
}

fun isNextEpisodeEligible(
    candidate: NextEpisodeCandidate?,
    today: LocalDate = LocalDate.now(),
): Boolean {
    if (candidate == null) return false
    if (candidate.isAgeRestricted) return false
    return !isAirDateUnreleased(candidate.airDate, today)
}

/**
 * Melacak posisi pemutaran video ke Room per interval (default 5 detik), menandai
 * status watched saat mendekati akhir, dan memberi sinyal hitung mundur Autoplay Next.
 */
class WatchProgressTracker(
    private val watchDataStore: WatchDataStore,
    private val saveIntervalMs: Long = 5_000L,
    private val clock: () -> Long = System::currentTimeMillis,
    private val todayProvider: () -> LocalDate = LocalDate::now,
) {
    private var lastSavedAtMs: Long = -1L
    private var lastPositionMs: Long = 0L
    private var lastDurationMs: Long = 0L
    private var markedWatchedKey: String? = null
    private var autoplayTriggeredKey: String? = null

    fun resetForNewMedia() {
        lastSavedAtMs = -1L
        lastPositionMs = 0L
        lastDurationMs = 0L
        markedWatchedKey = null
        autoplayTriggeredKey = null
    }

    suspend fun onPositionTick(
        args: PlayerLaunchArgs,
        positionMs: Long,
        durationMs: Long,
        isEnded: Boolean,
        settings: PlaybackSettings,
        nextEpisode: NextEpisodeCandidate?,
        forceSave: Boolean = false,
    ): WatchTickOutcome {
        if (durationMs <= 0L) return WatchTickOutcome()

        val clampedPos = positionMs.coerceIn(0L, durationMs)
        lastPositionMs = clampedPos
        lastDurationMs = durationMs

        val progressKey = WatchKeyBuilder.progressKey(
            mediaType = args.mediaType,
            tmdbId = args.tmdbId,
            seasonNumber = args.seasonNumber,
            episodeNumber = args.episodeNumber,
        )
        val percent = ((clampedPos * 100L) / durationMs).toInt().coerceIn(0, 100)
        val remainingSec = (durationMs - clampedPos).coerceAtLeast(0L) / 1000L
        val thresholdSec = settings.watchedThresholdSeconds.coerceAtLeast(1)
        val nearEnd = isEnded || (durationMs > thresholdSec * 1000L && remainingSec <= thresholdSec)

        var justMarkedWatched = false
        if (nearEnd && markedWatchedKey != progressKey) {
            markedWatchedKey = progressKey
            watchDataStore.markWatched(
                progressKey = progressKey,
                mediaType = args.mediaType,
                tmdbId = args.tmdbId,
                seasonNumber = if (args.mediaType == "movie") 0 else args.seasonNumber,
                episodeNumber = if (args.mediaType == "movie") 0 else args.episodeNumber,
            )
            justMarkedWatched = true
        }

        val now = clock()
        val intervalElapsed = lastSavedAtMs < 0L || (now - lastSavedAtMs) >= saveIntervalMs
        val shouldSave = forceSave || justMarkedWatched || (clampedPos >= 1_000L && intervalElapsed)

        var saved = false
        if (shouldSave) {
            watchDataStore.saveProgress(
                WatchProgressItem(
                    progressKey = progressKey,
                    mediaType = args.mediaType,
                    tmdbId = args.tmdbId,
                    title = args.title,
                    posterPath = args.posterPath,
                    backdropPath = args.backdropPath,
                    seasonNumber = args.seasonNumber,
                    episodeNumber = args.episodeNumber,
                    episodeTitle = args.episodeTitle,
                    positionMs = clampedPos,
                    durationMs = durationMs,
                    progressPercent = percent,
                    isAnime = args.isAnime,
                    anilistId = args.anilistId,
                    malId = args.malId,
                    updatedAt = now,
                ),
            )
            watchDataStore.recordHistory(
                WatchHistoryItem(
                    itemKey = WatchKeyBuilder.mediaKey(args.mediaType, args.tmdbId),
                    mediaType = args.mediaType,
                    tmdbId = args.tmdbId,
                    title = args.title,
                    posterPath = args.posterPath,
                    backdropPath = args.backdropPath,
                    lastSeasonNumber = if (args.mediaType == "movie") 0 else args.seasonNumber,
                    lastEpisodeNumber = if (args.mediaType == "movie") 0 else args.episodeNumber,
                    lastProgressKey = progressKey,
                    updatedAt = now,
                ),
            )
            lastSavedAtMs = now
            saved = true
        }

        var shouldTriggerAutoplay = false
        if (args.mediaType == "tv" &&
            settings.autoplayNextEnabled &&
            nearEnd &&
            autoplayTriggeredKey != progressKey &&
            isNextEpisodeEligible(nextEpisode, todayProvider())
        ) {
            autoplayTriggeredKey = progressKey
            shouldTriggerAutoplay = true
        }

        return WatchTickOutcome(
            saved = saved,
            justMarkedWatched = justMarkedWatched,
            shouldTriggerAutoplay = shouldTriggerAutoplay,
        )
    }

    suspend fun flushOnExit(
        args: PlayerLaunchArgs,
        settings: PlaybackSettings,
    ) {
        if (lastDurationMs > 0L && lastPositionMs >= 1_000L) {
            onPositionTick(
                args = args,
                positionMs = lastPositionMs,
                durationMs = lastDurationMs,
                isEnded = false,
                settings = settings,
                nextEpisode = null,
                forceSave = true,
            )
        }
    }
}

/**
 * Mengatur hitung mundur overlay Autoplay Next Episode pada serial/anime.
 */
class AutoplayCountdownController(
    private val scope: CoroutineScope,
    private val onAutoPlayNow: (NextEpisodeCandidate) -> Unit,
) {
    private val _state = MutableStateFlow<AutoplayState>(AutoplayState.Hidden)
    val state: StateFlow<AutoplayState> = _state.asStateFlow()

    private var timerJob: Job? = null

    fun start(
        nextEpisode: NextEpisodeCandidate,
        countdownSeconds: Int,
    ) {
        timerJob?.cancel()
        if (countdownSeconds <= 0) {
            _state.value = AutoplayState.Countdown(
                nextEpisode = nextEpisode,
                secondsRemaining = 0,
                isManualOnly = true,
            )
            return
        }

        timerJob = scope.launch {
            for (remaining in countdownSeconds downTo 1) {
                _state.value = AutoplayState.Countdown(
                    nextEpisode = nextEpisode,
                    secondsRemaining = remaining,
                    isManualOnly = false,
                )
                delay(1_000L)
            }
            _state.value = AutoplayState.Hidden
            onAutoPlayNow(nextEpisode)
        }
    }

    fun playNow() {
        val current = _state.value as? AutoplayState.Countdown ?: return
        timerJob?.cancel()
        timerJob = null
        _state.value = AutoplayState.Hidden
        onAutoPlayNow(current.nextEpisode)
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _state.value = AutoplayState.Hidden
    }
}

interface NextEpisodeResolver {
    suspend fun resolveNextEpisode(args: PlayerLaunchArgs): NextEpisodeCandidate?
}

class TmdbNextEpisodeResolver(
    private val tmdbApi: TmdbApi,
) : NextEpisodeResolver {
    override suspend fun resolveNextEpisode(args: PlayerLaunchArgs): NextEpisodeCandidate? {
        if (args.mediaType != "tv") return null

        val currentSeason = runCatching {
            tmdbApi.getTvSeason(args.tmdbId, args.seasonNumber)
        }.getOrNull()

        val nextSameSeason = currentSeason?.episodes
            ?.filter { it.episodeNumber > args.episodeNumber }
            ?.minByOrNull { it.episodeNumber }

        if (nextSameSeason != null) {
            return NextEpisodeCandidate(
                seasonNumber = nextSameSeason.seasonNumber,
                episodeNumber = nextSameSeason.episodeNumber,
                title = nextSameSeason.name.ifBlank { "Episode ${nextSameSeason.episodeNumber}" },
                airDate = nextSameSeason.airDate,
                mappedSeason = nextSameSeason.seasonNumber,
                mappedEpisode = nextSameSeason.episodeNumber,
                anilistId = args.anilistId,
                malId = args.malId,
            )
        }

        val nextSeason = runCatching {
            tmdbApi.getTvSeason(args.tmdbId, args.seasonNumber + 1)
        }.getOrNull()

        val firstNextSeason = nextSeason?.episodes?.minByOrNull { it.episodeNumber } ?: return null
        return NextEpisodeCandidate(
            seasonNumber = firstNextSeason.seasonNumber,
            episodeNumber = firstNextSeason.episodeNumber,
            title = firstNextSeason.name.ifBlank { "Episode ${firstNextSeason.episodeNumber}" },
            airDate = firstNextSeason.airDate,
            mappedSeason = firstNextSeason.seasonNumber,
            mappedEpisode = firstNextSeason.episodeNumber,
            anilistId = null,
            malId = null,
        )
    }
}
