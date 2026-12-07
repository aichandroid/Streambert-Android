package com.streambert.android.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.network.ActiveSkipInterval
import com.streambert.android.core.network.AniSkipApi
import com.streambert.android.core.network.AniSkipTimings
import com.streambert.android.core.network.SkipIntervalType
import com.streambert.android.core.storage.AniSkipMode
import com.streambert.android.core.storage.DownloadStore
import com.streambert.android.core.storage.InMemoryWatchDataStore
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.core.storage.WatchDataStore
import com.streambert.android.core.storage.WatchKeyBuilder
import com.streambert.android.feature.downloads.DownloadRepository
import com.streambert.android.feature.downloads.EnqueueDownloadRequest
import com.streambert.android.feature.player.model.ResolvedStream
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.player.source.PlayerSourceRegistry
import com.streambert.android.feature.subtitles.SubtitleCatalogRepository
import com.streambert.android.feature.subtitles.SubtitleSearchItem
import com.streambert.android.feature.subtitles.SubtitleSearchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerLaunchArgs(
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val isAnime: Boolean = false,
    val dubMode: String = "sub",
    val startPositionMs: Long = 0L,
    val anilistId: Int? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val episodeTitle: String? = null,
    val malId: Int? = null,
    val offlineDownloadId: String? = null,
    val localMediaUri: String? = null,
)

data class PlaybackRequest(
    val url: String,
    val headers: Map<String, String>,
    val subtitleUrl: String? = null,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val startPositionMs: Long = 0L,
    val malId: Int? = null,
    val useOfflineCache: Boolean = false,
)

enum class PlaybackMode {
    NATIVE,
    WEB,
}

data class PlayerUiState(
    val args: PlayerLaunchArgs,
    val selectedSourceId: String,
    val dubMode: String,
    val playbackMode: PlaybackMode = PlaybackMode.NATIVE,
    val isResolving: Boolean = false,
    val resolvingStageText: String = "",
    val activePlayback: PlaybackRequest? = null,
    val webFallbackUrl: String? = null,
    val webUseCleanUserAgent: Boolean = false,
    val fallbackNotice: String? = null,
    val capturedStream: ResolvedStream? = null,
    val capturedSubtitles: List<SubtitleTrack> = emptyList(),
    val errorMessage: String? = null,
    val aspectRatio: PlayerAspectRatio = PlayerAspectRatio.FIT,
    val isLocked: Boolean = false,
    val subtitlesEnabled: Boolean = true,
    val qualities: List<QualityOption> = listOf(QualityOption.AUTO),
    val selectedQualityId: String = QualityOption.AUTO.id,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val aniSkipMode: AniSkipMode = AniSkipMode.MANUAL,
    val aniSkipTimings: AniSkipTimings? = null,
    val activeSkipInterval: ActiveSkipInterval? = null,
    val pendingSeekMs: Long? = null,
    val autoplayState: AutoplayState = AutoplayState.Hidden,
    val subtitleSearchLanguage: String = "en",
    val isSearchingSubtitles: Boolean = false,
    val subtitleSearchResults: List<SubtitleSearchItem> = emptyList(),
    val subtitleSearchError: String? = null,
    val downloadingSubtitleId: String? = null,
    val activeSubtitleUrl: String? = null,
    val pendingExternalSubtitle: SubtitleTrack? = null,
)

class PlayerViewModel(
    args: PlayerLaunchArgs,
    private val orchestrator: HybridPlaybackOrchestrator,
    private val accentHexProvider: suspend () -> String? = { null },
    private val subtitleLangProvider: suspend () -> String? = { null },
    private val watchDataStore: WatchDataStore = InMemoryWatchDataStore(),
    private val aniSkipApi: AniSkipApi? = null,
    private val subtitleRepository: SubtitleCatalogRepository? = null,
    private val nextEpisodeResolver: NextEpisodeResolver? = null,
    private val playbackSettingsFlow: Flow<PlaybackSettings> = flowOf(PlaybackSettings()),
    private val downloadStore: DownloadStore? = null,
    private val downloadRepository: DownloadRepository? = null,
) : ViewModel() {

    private var currentArgs: PlayerLaunchArgs = args
    private var latestPlaybackSettings: PlaybackSettings = PlaybackSettings()
    private var nextEpisodeCandidate: NextEpisodeCandidate? = null
    private var loadedAniSkipKey: String? = null
    private var manualAniSkipOverride: AniSkipMode? = null
    private val autoSkippedTypes = mutableSetOf<SkipIntervalType>()

    private val watchTracker = WatchProgressTracker(watchDataStore)
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val initialSourceId = if (args.isAnime) {
        PlayerSourceRegistry.ANIME_DEFAULT_SOURCE
    } else {
        PlayerSourceRegistry.NON_ANIME_DEFAULT_SOURCE
    }

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            args = args,
            selectedSourceId = initialSourceId,
            dubMode = if (args.dubMode == "dub") "dub" else "sub",
        ),
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val autoplayController = AutoplayCountdownController(viewModelScope, ::advanceToNextEpisode)

    private var resolveJob: Job? = null
    private var subtitleSearchJob: Job? = null
    private var tickJob: Job? = null

    init {
        viewModelScope.launch {
            playbackSettingsFlow.collect { settings ->
                latestPlaybackSettings = settings
                _uiState.update { cur ->
                    cur.copy(
                        aniSkipMode = manualAniSkipOverride ?: settings.aniSkipMode,
                        subtitleSearchLanguage = cur.subtitleSearchLanguage.ifBlank {
                            settings.preferredSubtitleLang
                        },
                    )
                }
            }
        }

        viewModelScope.launch {
            autoplayController.state.collect { autoplay ->
                _uiState.update { cur ->
                    val nextActiveSkip = if (autoplay is AutoplayState.Countdown) null else cur.activeSkipInterval
                    cur.copy(autoplayState = autoplay, activeSkipInterval = nextActiveSkip)
                }
            }
        }

        prepareMediaAndResolve(preferWebMode = false, manualSourceSelection = false)
    }

    fun retry() {
        resolveCurrentSource(
            preferWebMode = _uiState.value.playbackMode == PlaybackMode.WEB,
            manualSourceSelection = true,
        )
    }

    fun switchDubMode(mode: String) {
        val normalized = if (mode == "dub") "dub" else "sub"
        if (normalized == _uiState.value.dubMode) return
        val keepWeb = _uiState.value.playbackMode == PlaybackMode.WEB
        _uiState.update {
            it.copy(
                dubMode = normalized,
                capturedStream = null,
                capturedSubtitles = emptyList(),
                fallbackNotice = null,
                errorMessage = null,
            )
        }
        resolveCurrentSource(preferWebMode = keepWeb, manualSourceSelection = false)
    }

    fun switchSource(sourceId: String) {
        if (sourceId == _uiState.value.selectedSourceId) return
        val nextMode = if (sourceId == PlayerSourceRegistry.ANIME_DEFAULT_SOURCE) {
            PlaybackMode.NATIVE
        } else {
            _uiState.value.playbackMode
        }
        _uiState.update {
            it.copy(
                selectedSourceId = sourceId,
                playbackMode = nextMode,
                capturedStream = null,
                capturedSubtitles = emptyList(),
                fallbackNotice = null,
                activePlayback = null,
                webFallbackUrl = null,
                errorMessage = null,
            )
        }
        resolveCurrentSource(
            preferWebMode = nextMode == PlaybackMode.WEB,
            manualSourceSelection = true,
        )
    }

    fun switchToWebMode() {
        val cur = _uiState.value
        val targetSource = if (cur.selectedSourceId == PlayerSourceRegistry.ANIME_DEFAULT_SOURCE) {
            PlayerSourceRegistry.getNextNonAsyncSource(PlayerSourceRegistry.ANIME_DEFAULT_SOURCE)
                ?: PlayerSourceRegistry.NON_ANIME_DEFAULT_SOURCE
        } else {
            cur.selectedSourceId
        }
        val sourceChanged = targetSource != cur.selectedSourceId
        _uiState.update {
            it.copy(
                selectedSourceId = targetSource,
                playbackMode = PlaybackMode.WEB,
                activePlayback = null,
                errorMessage = null,
                capturedStream = if (sourceChanged) null else cur.capturedStream,
                capturedSubtitles = if (sourceChanged) emptyList() else cur.capturedSubtitles,
            )
        }
        resolveCurrentSource(preferWebMode = true, manualSourceSelection = true)
    }

    fun switchToNativeMode() {
        val cur = _uiState.value
        val captured = cur.capturedStream
        if (captured != null) {
            resolveJob?.cancel()
            val mergedSubs = mergeSubtitles(cur.capturedSubtitles, captured.subtitles)
            val resumePos = cur.positionMs.takeIf { it > 0L } ?: currentArgs.startPositionMs
            _uiState.update {
                it.copy(
                    playbackMode = PlaybackMode.NATIVE,
                    isResolving = false,
                    resolvingStageText = "",
                    errorMessage = null,
                    capturedSubtitles = mergedSubs,
                    capturedStream = captured.copy(subtitles = mergedSubs),
                    activeSubtitleUrl = it.activeSubtitleUrl ?: mergedSubs.firstOrNull()?.url,
                    activePlayback = PlaybackRequest(
                        url = captured.url,
                        headers = captured.headers,
                        subtitleUrl = mergedSubs.firstOrNull()?.url,
                        subtitles = mergedSubs,
                        startPositionMs = resumePos,
                        malId = captured.malId ?: currentArgs.malId,
                    ),
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                playbackMode = PlaybackMode.NATIVE,
                errorMessage = null,
            )
        }
        resolveCurrentSource(preferWebMode = false, manualSourceSelection = true)
    }

    fun onWebStreamCaptured(stream: ResolvedStream) {
        _uiState.update { cur ->
            val mergedSubs = mergeSubtitles(cur.capturedSubtitles, stream.subtitles)
            val updatedStream = stream.copy(subtitles = mergedSubs)
            cur.copy(
                capturedStream = updatedStream,
                capturedSubtitles = mergedSubs,
            )
        }
    }

    fun onWebSubtitleCaptured(track: SubtitleTrack) {
        _uiState.update { cur ->
            val mergedSubs = mergeSubtitles(cur.capturedSubtitles, listOf(track))
            cur.copy(
                capturedSubtitles = mergedSubs,
                capturedStream = cur.capturedStream?.copy(subtitles = mergedSubs),
            )
        }
    }

    fun dismissFallbackNotice() {
        _uiState.update { it.copy(fallbackNotice = null) }
    }

    fun cycleAspectRatio() {
        val ratios = PlayerAspectRatio.entries
        _uiState.update { cur ->
            val nextIdx = (ratios.indexOf(cur.aspectRatio) + 1) % ratios.size
            cur.copy(aspectRatio = ratios[nextIdx])
        }
    }

    fun toggleLock() {
        _uiState.update { it.copy(isLocked = !it.isLocked) }
    }

    fun toggleSubtitles() {
        _uiState.update { it.copy(subtitlesEnabled = !it.subtitlesEnabled) }
    }

    fun cycleAniSkipMode() {
        val modes = AniSkipMode.entries
        val cur = _uiState.value.aniSkipMode
        val next = modes[(modes.indexOf(cur) + 1) % modes.size]
        manualAniSkipOverride = next
        _uiState.update { state ->
            state.copy(
                aniSkipMode = next,
                activeSkipInterval = if (next == AniSkipMode.MANUAL) {
                    state.aniSkipTimings?.activeAt(state.positionMs)
                } else {
                    null
                },
                fallbackNotice = AppLanguageHolder.strings.playerAniSkipToast(
                    AppLanguageHolder.strings.aniSkipLabel(next),
                ),
            )
        }
    }

    fun onSkipInterval() {
        val active = _uiState.value.activeSkipInterval ?: return
        autoSkippedTypes.add(active.type)
        _uiState.update {
            it.copy(
                activeSkipInterval = null,
                pendingSeekMs = active.interval.endMs,
            )
        }
    }

    fun consumePendingSeek() {
        _uiState.update { it.copy(pendingSeekMs = null) }
    }

    fun playNextEpisodeNow() {
        autoplayController.playNow()
    }

    fun cancelAutoplay() {
        autoplayController.cancel()
    }

    fun searchSubtitles(languageCode: String? = _uiState.value.subtitleSearchLanguage) {
        val normalizedLang = languageCode?.trim().orEmpty()
        _uiState.update { it.copy(subtitleSearchLanguage = normalizedLang) }
        val repo = subtitleRepository
        if (repo == null) {
            _uiState.update {
                it.copy(
                    isSearchingSubtitles = false,
                    subtitleSearchError = AppLanguageHolder.strings.playerSubServiceUnavailable,
                )
            }
            return
        }

        subtitleSearchJob?.cancel()
        subtitleSearchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSearchingSubtitles = true,
                    subtitleSearchError = null,
                )
            }
            val result = repo.search(
                tmdbId = currentArgs.tmdbId,
                mediaType = currentArgs.mediaType,
                season = if (currentArgs.mediaType == "tv") currentArgs.seasonNumber else null,
                episode = if (currentArgs.mediaType == "tv") currentArgs.episodeNumber else null,
                languageCode = normalizedLang.takeIf { it.isNotBlank() },
            )
            when (result) {
                is SubtitleSearchResult.Success -> _uiState.update {
                    it.copy(
                        isSearchingSubtitles = false,
                        subtitleSearchResults = result.items,
                        subtitleSearchError = null,
                    )
                }
                is SubtitleSearchResult.Error -> _uiState.update {
                    it.copy(
                        isSearchingSubtitles = false,
                        subtitleSearchResults = emptyList(),
                        subtitleSearchError = result.message,
                    )
                }
            }
        }
    }

    fun downloadAndAttachSubtitle(item: SubtitleSearchItem) {
        val repo = subtitleRepository ?: return
        if (_uiState.value.downloadingSubtitleId != null) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    downloadingSubtitleId = item.id,
                    subtitleSearchError = null,
                )
            }
            val result = repo.downloadToCache(item)
            result.fold(
                onSuccess = { downloaded ->
                    val track = SubtitleTrack(
                        url = downloaded.fileUriString,
                        lang = downloaded.language,
                        label = downloaded.label,
                    )
                    _uiState.update { cur ->
                        val merged = mergeSubtitles(cur.capturedSubtitles, listOf(track))
                        cur.copy(
                            downloadingSubtitleId = null,
                            capturedSubtitles = merged,
                            capturedStream = cur.capturedStream?.copy(subtitles = merged),
                            subtitlesEnabled = true,
                            activeSubtitleUrl = track.url,
                            pendingExternalSubtitle = track,
                            fallbackNotice = AppLanguageHolder.strings.playerSubAttached(
                                track.label ?: track.lang,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            downloadingSubtitleId = null,
                            subtitleSearchError = error.message
                                ?: AppLanguageHolder.strings.playerSubDownloadFailed,
                        )
                    }
                },
            )
        }
    }

    fun selectAttachedSubtitle(track: SubtitleTrack) {
        _uiState.update {
            it.copy(
                subtitlesEnabled = true,
                activeSubtitleUrl = track.url,
                pendingExternalSubtitle = track,
            )
        }
    }

    fun consumePendingExternalSubtitle() {
        _uiState.update { it.copy(pendingExternalSubtitle = null) }
    }

    fun enqueueCurrentStreamDownload() {
        val repo = downloadRepository ?: return
        val cur = _uiState.value
        val activeUrl = cur.capturedStream?.url ?: cur.activePlayback?.url ?: return
        val headers = cur.capturedStream?.headers ?: cur.activePlayback?.headers.orEmpty()
        val subs = (
            cur.capturedSubtitles +
                cur.capturedStream?.subtitles.orEmpty() +
                cur.activePlayback?.subtitles.orEmpty()
            )
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url }

        viewModelScope.launch {
            val res = repo.enqueueDownload(
                EnqueueDownloadRequest(
                    mediaType = currentArgs.mediaType,
                    tmdbId = currentArgs.tmdbId,
                    title = currentArgs.title,
                    posterPath = currentArgs.posterPath,
                    backdropPath = currentArgs.backdropPath,
                    seasonNumber = currentArgs.seasonNumber,
                    episodeNumber = currentArgs.episodeNumber,
                    episodeTitle = currentArgs.episodeTitle,
                    streamUrl = activeUrl,
                    headers = headers,
                    subtitles = subs,
                    isAnime = currentArgs.isAnime,
                    anilistId = currentArgs.anilistId,
                    malId = cur.activePlayback?.malId ?: currentArgs.malId,
                ),
            )
            res.fold(
                onSuccess = { record ->
                    val hasEnglishSub = record.subtitles.any {
                        it.language.equals("en", ignoreCase = true) ||
                            it.language.equals("eng", ignoreCase = true) ||
                            (it.label?.contains("english", ignoreCase = true) == true)
                    }
                    val msg = if (hasEnglishSub) {
                        AppLanguageHolder.strings.playerDownloadStartedWithSub(currentArgs.title)
                    } else {
                        AppLanguageHolder.strings.playerDownloadStarted(currentArgs.title)
                    }
                    _uiState.update { it.copy(fallbackNotice = msg) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            fallbackNotice = err.message
                                ?: AppLanguageHolder.strings.playerDownloadStartFailed,
                        )
                    }
                },
            )
        }
    }

    fun flushWatchProgress() {
        val snapshotArgs = currentArgs
        val snapshotSettings = latestPlaybackSettings
        persistScope.launch {
            watchTracker.flushOnExit(snapshotArgs, snapshotSettings)
        }
    }

    fun syncPlayerSnapshot(snapshot: ExoPlayerSnapshot) {
        var newPendingSeek: Long? = null
        var newSkipNotice: String? = null
        var resolvedActiveSkip: ActiveSkipInterval? = null

        val curState = _uiState.value
        val allowAniSkip = curState.playbackMode == PlaybackMode.NATIVE &&
            curState.autoplayState is AutoplayState.Hidden
        val candidateSkip = if (allowAniSkip) {
            curState.aniSkipTimings?.activeAt(snapshot.positionMs)
        } else {
            null
        }

        if (candidateSkip != null) {
            when (curState.aniSkipMode) {
                AniSkipMode.OFF -> resolvedActiveSkip = null
                AniSkipMode.MANUAL -> resolvedActiveSkip = candidateSkip
                AniSkipMode.AUTO -> {
                    if (autoSkippedTypes.add(candidateSkip.type)) {
                        newPendingSeek = candidateSkip.interval.endMs
                        newSkipNotice = if (candidateSkip.type == SkipIntervalType.INTRO) {
                            AppLanguageHolder.strings.playerAutoSkippedIntro
                        } else {
                            AppLanguageHolder.strings.playerAutoSkippedOutro
                        }
                    }
                }
            }
        }

        _uiState.update { cur ->
            cur.copy(
                isPlaying = snapshot.isPlaying,
                isBuffering = snapshot.isBuffering,
                positionMs = snapshot.positionMs,
                durationMs = snapshot.durationMs,
                qualities = snapshot.qualities,
                selectedQualityId = snapshot.selectedQualityId,
                errorMessage = snapshot.playerError ?: cur.errorMessage,
                activeSkipInterval = resolvedActiveSkip,
                pendingSeekMs = newPendingSeek ?: cur.pendingSeekMs,
                fallbackNotice = newSkipNotice ?: cur.fallbackNotice,
            )
        }

        if (curState.playbackMode == PlaybackMode.NATIVE && snapshot.durationMs > 0L && currentArgs.tmdbId > 0) {
            val activeArgs = currentArgs
            val activeSettings = latestPlaybackSettings
            val nextCandidate = nextEpisodeCandidate
            tickJob = viewModelScope.launch {
                val outcome = watchTracker.onPositionTick(
                    args = activeArgs,
                    positionMs = snapshot.positionMs,
                    durationMs = snapshot.durationMs,
                    isEnded = snapshot.isEnded,
                    settings = activeSettings,
                    nextEpisode = nextCandidate,
                )
                if (outcome.shouldTriggerAutoplay && nextCandidate != null) {
                    autoplayController.start(nextCandidate, activeSettings.autoplayCountdownSeconds)
                }
            }
        }
    }

    private fun prepareMediaAndResolve(
        preferWebMode: Boolean,
        manualSourceSelection: Boolean,
    ) {
        resolveJob?.cancel()
        val argsSnapshot = currentArgs

        if (argsSnapshot.isAnime && argsSnapshot.malId != null) {
            loadAniSkipIfNeeded(argsSnapshot.malId, argsSnapshot.episodeNumber)
        }

        if (argsSnapshot.mediaType == "tv" && nextEpisodeResolver != null) {
            viewModelScope.launch {
                nextEpisodeCandidate = runCatching {
                    nextEpisodeResolver.resolveNextEpisode(argsSnapshot)
                }.getOrNull()
            }
        }

        resolveJob = viewModelScope.launch {
            val localUri = currentArgs.localMediaUri
            if (!localUri.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        playbackMode = PlaybackMode.NATIVE,
                        isResolving = false,
                        resolvingStageText = "",
                        errorMessage = null,
                        activePlayback = PlaybackRequest(
                            url = localUri,
                            headers = emptyMap(),
                            startPositionMs = currentArgs.startPositionMs,
                            useOfflineCache = false,
                        ),
                    )
                }
                return@launch
            }

            if (currentArgs.startPositionMs == 0L && currentArgs.tmdbId > 0) {
                val key = WatchKeyBuilder.progressKey(
                    currentArgs.mediaType,
                    currentArgs.tmdbId,
                    currentArgs.seasonNumber,
                    currentArgs.episodeNumber,
                )
                val watched = runCatching { watchDataStore.isWatched(key) }.getOrDefault(false)
                val savedPos = if (!watched) {
                    runCatching { watchDataStore.getProgress(key)?.positionMs ?: 0L }.getOrDefault(0L)
                } else {
                    0L
                }
                if (savedPos > 0L) {
                    currentArgs = currentArgs.copy(startPositionMs = savedPos)
                    _uiState.update { it.copy(args = currentArgs) }
                }
            }

            val dlId = currentArgs.offlineDownloadId
            if (!dlId.isNullOrBlank()) {
                val rec = runCatching { downloadStore?.getById(dlId) }.getOrNull()
                if (rec == null) {
                    _uiState.update {
                        it.copy(
                            isResolving = false,
                            errorMessage = AppLanguageHolder.strings.playerOfflineNotFound,
                        )
                    }
                } else {
                    val subTracks = rec.subtitles.map { sub ->
                        SubtitleTrack(url = sub.fileUriString, lang = sub.language, label = sub.label)
                    }
                    _uiState.update {
                        it.copy(
                            playbackMode = PlaybackMode.NATIVE,
                            isResolving = false,
                            resolvingStageText = "",
                            errorMessage = null,
                            capturedSubtitles = subTracks,
                            activeSubtitleUrl = subTracks.firstOrNull()?.url,
                            activePlayback = PlaybackRequest(
                                url = rec.streamUrl,
                                headers = emptyMap(),
                                subtitleUrl = subTracks.firstOrNull()?.url,
                                subtitles = subTracks,
                                startPositionMs = currentArgs.startPositionMs,
                                malId = rec.malId ?: currentArgs.malId,
                                useOfflineCache = true,
                            ),
                        )
                    }
                }
                return@launch
            }

            if (!manualSourceSelection) {
                val initialSettings = runCatching { playbackSettingsFlow.firstOrNull() }.getOrNull()
                if (initialSettings != null) {
                    if (currentArgs.isAnime) {
                        val resolvedDub = if (currentArgs.dubMode == "dub" ||
                            initialSettings.defaultDubMode == "dub"
                        ) {
                            "dub"
                        } else {
                            "sub"
                        }
                        _uiState.update {
                            it.copy(
                                selectedSourceId = PlayerSourceRegistry.ANIME_DEFAULT_SOURCE,
                                dubMode = resolvedDub,
                            )
                        }
                    } else if (initialSettings.defaultSourceId.isNotBlank() &&
                        initialSettings.defaultSourceId != PlayerSourceRegistry.ANIME_DEFAULT_SOURCE
                    ) {
                        _uiState.update { cur ->
                            if (cur.selectedSourceId == PlayerSourceRegistry.NON_ANIME_DEFAULT_SOURCE) {
                                cur.copy(selectedSourceId = initialSettings.defaultSourceId)
                            } else {
                                cur
                            }
                        }
                    }
                }
            }

            executeResolution(preferWebMode = preferWebMode, manualSourceSelection = manualSourceSelection)
        }
    }

    private fun resolveCurrentSource(
        preferWebMode: Boolean,
        manualSourceSelection: Boolean,
    ) {
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            if (!manualSourceSelection) {
                val initialSettings = runCatching { playbackSettingsFlow.firstOrNull() }.getOrNull()
                if (initialSettings != null) {
                    if (currentArgs.isAnime) {
                        val resolvedDub = if (currentArgs.dubMode == "dub" ||
                            initialSettings.defaultDubMode == "dub"
                        ) {
                            "dub"
                        } else {
                            "sub"
                        }
                        _uiState.update {
                            it.copy(
                                selectedSourceId = PlayerSourceRegistry.ANIME_DEFAULT_SOURCE,
                                dubMode = resolvedDub,
                            )
                        }
                    } else if (initialSettings.defaultSourceId.isNotBlank() &&
                        initialSettings.defaultSourceId != PlayerSourceRegistry.ANIME_DEFAULT_SOURCE
                    ) {
                        _uiState.update { cur ->
                            if (cur.selectedSourceId == PlayerSourceRegistry.NON_ANIME_DEFAULT_SOURCE) {
                                cur.copy(selectedSourceId = initialSettings.defaultSourceId)
                            } else {
                                cur
                            }
                        }
                    }
                }
            }

            executeResolution(preferWebMode = preferWebMode, manualSourceSelection = manualSourceSelection)
        }
    }

    private suspend fun executeResolution(
        preferWebMode: Boolean,
        manualSourceSelection: Boolean,
    ) {
        val state = _uiState.value
        val sourceId = state.selectedSourceId
        val dubMode = state.dubMode

        _uiState.update {
            it.copy(
                isResolving = true,
                resolvingStageText = AppLanguageHolder.strings.playerPreparingSource(
                    PlayerSourceRegistry.find(sourceId).label,
                ),
                activePlayback = null,
                errorMessage = null,
            )
        }

        val accentHex = runCatching { accentHexProvider() }.getOrNull()
        val subtitleLang = runCatching { subtitleLangProvider() }.getOrNull()

        val decision = orchestrator.resolve(
            args = currentArgs,
            sourceId = sourceId,
            dubMode = dubMode,
            accentHex = accentHex,
            subtitleLang = subtitleLang,
            preferWebMode = preferWebMode,
            manualSourceSelection = manualSourceSelection,
            onStage = { stageLabel ->
                _uiState.update { it.copy(resolvingStageText = stageLabel) }
            },
        )

        when (decision) {
            is HybridPlaybackDecision.PlayNative -> {
                val resumePos = _uiState.value.positionMs.takeIf { it > 0L } ?: currentArgs.startPositionMs
                val resolvedMalId = decision.stream.malId ?: currentArgs.malId
                if (currentArgs.isAnime && resolvedMalId != null) {
                    loadAniSkipIfNeeded(resolvedMalId, currentArgs.episodeNumber)
                }
                val notice = decision.failoverFromSourceId?.let { fromId ->
                    val fromLabel = PlayerSourceRegistry.find(fromId).label
                    val toLabel = PlayerSourceRegistry.find(decision.sourceId).label
                    AppLanguageHolder.strings.playerSourceFallback(fromLabel, toLabel)
                }
                _uiState.update {
                    it.copy(
                        selectedSourceId = decision.sourceId,
                        playbackMode = PlaybackMode.NATIVE,
                        isResolving = false,
                        resolvingStageText = "",
                        errorMessage = null,
                        webFallbackUrl = decision.embedUrl ?: it.webFallbackUrl,
                        capturedStream = decision.stream,
                        capturedSubtitles = decision.stream.subtitles,
                        activeSubtitleUrl = decision.stream.subtitles.firstOrNull()?.url,
                        fallbackNotice = notice,
                        activePlayback = PlaybackRequest(
                            url = decision.stream.url,
                            headers = decision.stream.headers,
                            subtitleUrl = decision.stream.subtitles.firstOrNull()?.url,
                            subtitles = decision.stream.subtitles,
                            startPositionMs = resumePos,
                            malId = resolvedMalId,
                        ),
                    )
                }
            }

            is HybridPlaybackDecision.FallbackToWeb -> {
                val notice = decision.reason ?: decision.failoverFromSourceId?.let { fromId ->
                    val fromLabel = PlayerSourceRegistry.find(fromId).label
                    val toLabel = PlayerSourceRegistry.find(decision.sourceId).label
                    "$fromLabel tidak tersedia, beralih ke $toLabel."
                }
                _uiState.update {
                    it.copy(
                        selectedSourceId = decision.sourceId,
                        playbackMode = PlaybackMode.WEB,
                        isResolving = false,
                        resolvingStageText = "",
                        activePlayback = null,
                        webFallbackUrl = decision.embedUrl,
                        webUseCleanUserAgent = decision.useCleanUserAgent,
                        fallbackNotice = notice,
                        errorMessage = null,
                    )
                }
            }

            is HybridPlaybackDecision.Error -> {
                _uiState.update {
                    it.copy(
                        selectedSourceId = decision.sourceId,
                        playbackMode = PlaybackMode.NATIVE,
                        isResolving = false,
                        resolvingStageText = "",
                        activePlayback = null,
                        errorMessage = decision.message,
                    )
                }
            }
        }
    }

    private fun advanceToNextEpisode(next: NextEpisodeCandidate) {
        autoplayController.cancel()
        tickJob?.cancel()
        persistScope.launch {
            watchTracker.flushOnExit(currentArgs, latestPlaybackSettings)
        }
        watchTracker.resetForNewMedia()
        autoSkippedTypes.clear()
        loadedAniSkipKey = null
        nextEpisodeCandidate = null

        currentArgs = currentArgs.copy(
            seasonNumber = next.mappedSeason,
            episodeNumber = next.mappedEpisode,
            episodeTitle = next.title,
            startPositionMs = 0L,
            anilistId = next.anilistId ?: currentArgs.anilistId,
            malId = next.malId ?: currentArgs.malId,
        )

        _uiState.update {
            it.copy(
                args = currentArgs,
                playbackMode = PlaybackMode.NATIVE,
                positionMs = 0L,
                durationMs = 0L,
                aniSkipTimings = null,
                activeSkipInterval = null,
                autoplayState = AutoplayState.Hidden,
                capturedStream = null,
                capturedSubtitles = emptyList(),
                activeSubtitleUrl = null,
                subtitleSearchResults = emptyList(),
                subtitleSearchError = null,
                pendingExternalSubtitle = null,
                pendingSeekMs = null,
                fallbackNotice = null,
            )
        }

        prepareMediaAndResolve(preferWebMode = false, manualSourceSelection = false)
    }

    private fun loadAniSkipIfNeeded(malId: Int, episodeNumber: Int) {
        val api = aniSkipApi ?: return
        if (malId <= 0 || episodeNumber <= 0) return
        val key = "${malId}_$episodeNumber"
        if (loadedAniSkipKey == key) return
        loadedAniSkipKey = key

        viewModelScope.launch {
            val timings = runCatching { api.getSkipTimings(malId, episodeNumber) }.getOrNull()
            _uiState.update { it.copy(aniSkipTimings = timings) }
        }
    }

    private fun mergeSubtitles(
        existing: List<SubtitleTrack>,
        incoming: List<SubtitleTrack>,
    ): List<SubtitleTrack> {
        if (incoming.isEmpty()) return existing
        return (existing + incoming).distinctBy { it.url }
    }
}
