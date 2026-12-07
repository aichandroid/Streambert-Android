package com.streambert.android.feature.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.streambert.android.StreambertApp
import com.streambert.android.core.designsystem.StreambertTheme
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.core.i18n.appStringsFor
import com.streambert.android.core.storage.AppearanceSettings
import com.streambert.android.feature.player.fallback.WebViewFallbackPlayer
import com.streambert.android.feature.player.ui.NativePlayerOverlay
import com.streambert.android.feature.subtitles.SubtitlePickerSheet
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private lateinit var playerController: ExoPlayerController
    private var playerViewModelRef: PlayerViewModel? = null
    private var isInPipState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val args = readArgs(intent)
        val container = (application as StreambertApp).appContainer
        playerController = ExoPlayerController(
            context = this,
            okHttpClient = container.okHttpClient,
            offlineCacheDataSourceFactory = container.downloadManagerHolder.offlineReadDataSourceFactory,
        )

        setContent {
            val appearance by container.userPreferencesRepository.appearance
                .collectAsStateWithLifecycle(initialValue = AppearanceSettings())
            AppLanguageHolder.currentLang = appearance.appLanguage
            val currentStrings = appStringsFor(appearance.appLanguage)
            LaunchedEffect(appearance.appLanguage) {
                AppLanguageHolder.currentLang = appearance.appLanguage
            }
            val vm: PlayerViewModel = viewModel(
                factory = container.playerViewModelFactory(args),
            )
            playerViewModelRef = vm

            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val playbackSnap by playerController.snapshot.collectAsStateWithLifecycle()
            var showSubtitleSheet by remember { mutableStateOf(false) }

            LaunchedEffect(playbackSnap) {
                vm.syncPlayerSnapshot(playbackSnap)
            }

            LaunchedEffect(uiState.playbackMode) {
                if (uiState.playbackMode == PlaybackMode.WEB) {
                    playerController.stop()
                }
            }

            LaunchedEffect(uiState.activePlayback) {
                val req = uiState.activePlayback ?: return@LaunchedEffect
                playerController.loadStream(
                    url = req.url,
                    headers = req.headers,
                    subtitleUrl = req.subtitleUrl,
                    subtitles = req.subtitles,
                    startPositionMs = req.startPositionMs,
                    useOfflineCache = req.useOfflineCache,
                )
            }

            LaunchedEffect(uiState.subtitlesEnabled) {
                playerController.setSubtitleEnabled(uiState.subtitlesEnabled)
            }

            LaunchedEffect(uiState.pendingSeekMs) {
                val seekTarget = uiState.pendingSeekMs ?: return@LaunchedEffect
                playerController.seekTo(seekTarget)
                vm.consumePendingSeek()
            }

            LaunchedEffect(uiState.pendingExternalSubtitle) {
                val track = uiState.pendingExternalSubtitle ?: return@LaunchedEffect
                playerController.attachExternalSubtitle(track)
                vm.consumePendingExternalSubtitle()
            }

            LaunchedEffect(uiState.isPlaying, uiState.playbackMode) {
                val allowAutoPip = uiState.playbackMode == PlaybackMode.NATIVE && uiState.isPlaying
                updateAutoPipState(allowAutoPip)
                while (allowAutoPip) {
                    playerController.refreshState()
                    delay(500L)
                }
            }

            CompositionLocalProvider(LocalAppStrings provides currentStrings) {
                StreambertTheme(
                    themeId = appearance.themeId,
                    accentId = appearance.accentId,
                ) {
                    Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                ) {
                    val webUrl = uiState.webFallbackUrl
                    if (uiState.playbackMode == PlaybackMode.WEB && !uiState.isResolving && webUrl != null) {
                        val subLine = if (uiState.args.mediaType == "tv") {
                            "S${uiState.args.seasonNumber} · E${uiState.args.episodeNumber}"
                        } else {
                            null
                        }
                        WebViewFallbackPlayer(
                            embedUrl = webUrl,
                            sourceId = uiState.selectedSourceId,
                            title = uiState.args.title,
                            subtitleLine = subLine,
                            isAnime = uiState.args.isAnime,
                            isTv = uiState.args.mediaType == "tv",
                            dubMode = uiState.dubMode,
                            useCleanUserAgent = uiState.webUseCleanUserAgent,
                            fallbackNotice = uiState.fallbackNotice,
                            hasCapturedStream = uiState.capturedStream != null,
                            adBlockRegistry = container.adBlockRegistry,
                            blockStatsTracker = container.blockStatsTracker,
                            onStreamCaptured = vm::onWebStreamCaptured,
                            onSubtitleCaptured = vm::onWebSubtitleCaptured,
                            onSwitchToNativeMode = vm::switchToNativeMode,
                            onOpenExternalPlayer = { openExternalPlayer(uiState) },
                            onSelectSource = vm::switchSource,
                            onSwitchDubMode = vm::switchDubMode,
                            onBack = { finish() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = playerController.player
                                    useController = false
                                    keepScreenOn = true
                                    resizeMode = uiState.aspectRatio.resizeMode
                                }
                            },
                            update = { view ->
                                view.resizeMode = uiState.aspectRatio.resizeMode
                            },
                            modifier = Modifier.fillMaxSize(),
                        )

                        NativePlayerOverlay(
                            uiState = uiState,
                            isInPip = isInPipState,
                            initialBrightness = readWindowBrightness(),
                            getVolumeRatio = ::readMediaVolumeRatio,
                            onSetBrightness = ::applyWindowBrightness,
                            onSetVolumeRatio = ::applyMediaVolumeRatio,
                            onBack = { finish() },
                            onPlayPause = { playerController.playPause() },
                            onSeekTo = { playerController.seekTo(it) },
                            onSeekBy = { playerController.seekBy(it) },
                            onEnterPip = ::enterPip,
                            onSelectQuality = { playerController.selectQuality(it) },
                            onSelectSource = vm::switchSource,
                            onSwitchDubMode = vm::switchDubMode,
                            onCycleAspectRatio = vm::cycleAspectRatio,
                            onToggleLock = vm::toggleLock,
                            onToggleSubtitles = vm::toggleSubtitles,
                            onRetry = vm::retry,
                            onSwitchToWebMode = vm::switchToWebMode,
                            onOpenExternalPlayer = { openExternalPlayer(uiState) },
                            onDismissNotice = vm::dismissFallbackNotice,
                            onSkipInterval = vm::onSkipInterval,
                            onCycleAniSkipMode = vm::cycleAniSkipMode,
                            onPlayNextEpisode = vm::playNextEpisodeNow,
                            onCancelAutoplay = vm::cancelAutoplay,
                            onOpenSubtitleSheet = {
                                showSubtitleSheet = true
                                if (uiState.subtitleSearchResults.isEmpty() && !uiState.isSearchingSubtitles) {
                                    vm.searchSubtitles(uiState.subtitleSearchLanguage)
                                }
                            },
                            onDownloadClick = vm::enqueueCurrentStreamDownload,
                        )
                    }

                    if (showSubtitleSheet) {
                        SubtitlePickerSheet(
                            subtitlesEnabled = uiState.subtitlesEnabled,
                            attachedTracks = uiState.capturedSubtitles,
                            activeSubtitleUrl = uiState.activeSubtitleUrl,
                            selectedLanguageCode = uiState.subtitleSearchLanguage.ifBlank { null },
                            isSearching = uiState.isSearchingSubtitles,
                            searchError = uiState.subtitleSearchError,
                            searchResults = uiState.subtitleSearchResults,
                            downloadingId = uiState.downloadingSubtitleId,
                            onToggleSubtitles = vm::toggleSubtitles,
                            onSelectLanguage = { langCode ->
                                vm.searchSubtitles(langCode)
                            },
                            onRefreshSearch = {
                                vm.searchSubtitles(uiState.subtitleSearchLanguage.ifBlank { null })
                            },
                            onSelectAttachedTrack = { track ->
                                vm.selectAttachedSubtitle(track)
                                showSubtitleSheet = false
                            },
                            onDownloadAndAttach = { item ->
                                vm.downloadAndAttachSubtitle(item)
                            },
                            onDismiss = { showSubtitleSheet = false },
                        )
                    }
                }
            }
        }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            val state = playerViewModelRef?.uiState?.value
            if (state != null && state.playbackMode == PlaybackMode.NATIVE && state.isPlaying) {
                enterPip()
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipState = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            enableImmersiveFullscreen()
        }
    }

    override fun onStop() {
        super.onStop()
        playerViewModelRef?.flushWatchProgress()
        if (!isInPictureInPictureMode && !isChangingConfigurations) {
            playerController.pause()
        }
    }

    override fun onDestroy() {
        playerController.release()
        super.onDestroy()
    }

    private fun openExternalPlayer(state: PlayerUiState) {
        val captured = state.capturedStream
        val active = state.activePlayback
        val streamUrl = captured?.url ?: active?.url
        if (streamUrl.isNullOrBlank()) {
            Toast.makeText(
                this,
                AppLanguageHolder.strings.playerNoStreamForExternal,
                Toast.LENGTH_SHORT,
            ).show()
            return
        }

        val headers = captured?.headers ?: active?.headers.orEmpty()
        val subtitles = state.capturedSubtitles.ifEmpty {
            captured?.subtitles ?: active?.subtitles.orEmpty()
        }
        playerController.pause()

        when (
            val result = ExternalPlayerLauncher.launch(
                context = this,
                streamUrl = streamUrl,
                title = state.args.title,
                headers = headers,
                subtitles = subtitles,
                startPositionMs = state.positionMs.takeIf { it > 0L } ?: state.args.startPositionMs,
            )
        ) {
            ExternalPlayerResult.Launched -> Unit
            ExternalPlayerResult.NoPlayerInstalled -> Toast.makeText(
                this,
                AppLanguageHolder.strings.playerNoExternalApp,
                Toast.LENGTH_LONG,
            ).show()
            is ExternalPlayerResult.InvalidUrl -> Toast.makeText(
                this,
                result.reason,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun enterPip() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val state = playerViewModelRef?.uiState?.value
        val autoEnter = state != null && state.playbackMode == PlaybackMode.NATIVE && state.isPlaying
        enterPictureInPictureMode(buildPipParams(autoEnter = autoEnter))
    }

    private fun updateAutoPipState(isPlaying: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            setPictureInPictureParams(buildPipParams(autoEnter = isPlaying))
        }
    }

    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
        }
        return builder.build()
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun readWindowBrightness(): Float {
        val v = window.attributes.screenBrightness
        return if (v < 0f) 0.5f else v.coerceIn(0.05f, 1.0f)
    }

    private fun applyWindowBrightness(ratio: Float) {
        val lp = window.attributes
        lp.screenBrightness = ratio.coerceIn(0.05f, 1.0f)
        window.attributes = lp
    }

    private fun readMediaVolumeRatio(): Float {
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    private fun applyMediaVolumeRatio(ratio: Float) {
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (ratio.coerceIn(0f, 1f) * max).roundToInt()
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    private fun readArgs(intent: Intent): PlayerLaunchArgs {
        val rawAnilistId = intent.getIntExtra(EXTRA_ANILIST_ID, -1)
        val rawMalId = intent.getIntExtra(EXTRA_MAL_ID, -1)
        return PlayerLaunchArgs(
            mediaType = intent.getStringExtra(EXTRA_MEDIA_TYPE) ?: "movie",
            tmdbId = intent.getIntExtra(EXTRA_TMDB_ID, 0),
            title = intent.getStringExtra(EXTRA_TITLE) ?: "Streambert",
            seasonNumber = intent.getIntExtra(EXTRA_SEASON, 1),
            episodeNumber = intent.getIntExtra(EXTRA_EPISODE, 1),
            isAnime = intent.getBooleanExtra(EXTRA_IS_ANIME, false),
            dubMode = intent.getStringExtra(EXTRA_DUB_MODE) ?: "sub",
            startPositionMs = intent.getLongExtra(EXTRA_START_POS_MS, 0L),
            anilistId = rawAnilistId.takeIf { it > 0 },
            posterPath = intent.getStringExtra(EXTRA_POSTER_PATH),
            backdropPath = intent.getStringExtra(EXTRA_BACKDROP_PATH),
            episodeTitle = intent.getStringExtra(EXTRA_EPISODE_TITLE),
            malId = rawMalId.takeIf { it > 0 },
            offlineDownloadId = intent.getStringExtra(EXTRA_OFFLINE_DOWNLOAD_ID),
            localMediaUri = intent.getStringExtra(EXTRA_LOCAL_MEDIA_URI),
        )
    }

    companion object {
        private const val EXTRA_MEDIA_TYPE = "extra_media_type"
        private const val EXTRA_TMDB_ID = "extra_tmdb_id"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_SEASON = "extra_season"
        private const val EXTRA_EPISODE = "extra_episode"
        private const val EXTRA_IS_ANIME = "extra_is_anime"
        private const val EXTRA_DUB_MODE = "extra_dub_mode"
        private const val EXTRA_START_POS_MS = "extra_start_pos_ms"
        private const val EXTRA_ANILIST_ID = "extra_anilist_id"
        private const val EXTRA_POSTER_PATH = "extra_poster_path"
        private const val EXTRA_BACKDROP_PATH = "extra_backdrop_path"
        private const val EXTRA_EPISODE_TITLE = "extra_episode_title"
        private const val EXTRA_MAL_ID = "extra_mal_id"
        private const val EXTRA_OFFLINE_DOWNLOAD_ID = "extra_offline_download_id"
        private const val EXTRA_LOCAL_MEDIA_URI = "extra_local_media_uri"

        fun createIntent(context: Context, args: PlayerLaunchArgs): Intent {
            return Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_MEDIA_TYPE, args.mediaType)
                putExtra(EXTRA_TMDB_ID, args.tmdbId)
                putExtra(EXTRA_TITLE, args.title)
                putExtra(EXTRA_SEASON, args.seasonNumber)
                putExtra(EXTRA_EPISODE, args.episodeNumber)
                putExtra(EXTRA_IS_ANIME, args.isAnime)
                putExtra(EXTRA_DUB_MODE, args.dubMode)
                putExtra(EXTRA_START_POS_MS, args.startPositionMs)
                putExtra(EXTRA_ANILIST_ID, args.anilistId ?: -1)
                putExtra(EXTRA_POSTER_PATH, args.posterPath)
                putExtra(EXTRA_BACKDROP_PATH, args.backdropPath)
                putExtra(EXTRA_EPISODE_TITLE, args.episodeTitle)
                putExtra(EXTRA_MAL_ID, args.malId ?: -1)
                putExtra(EXTRA_OFFLINE_DOWNLOAD_ID, args.offlineDownloadId)
                putExtra(EXTRA_LOCAL_MEDIA_URI, args.localMediaUri)
            }
        }
    }
}
