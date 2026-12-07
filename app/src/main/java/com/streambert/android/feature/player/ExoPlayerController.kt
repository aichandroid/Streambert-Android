package com.streambert.android.feature.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.player.source.HiAnimeScraper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import java.util.Locale

data class QualityOption(
    val id: String,
    val label: String,
    val height: Int,
    val groupIndex: Int = -1,
    val trackIndex: Int = -1,
) {
    companion object {
        val AUTO = QualityOption(id = "auto", label = "Auto", height = Int.MAX_VALUE)
    }
}

@OptIn(UnstableApi::class)
enum class PlayerAspectRatio(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL),
}

data class ExoPlayerSnapshot(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val qualities: List<QualityOption> = listOf(QualityOption.AUTO),
    val selectedQualityId: String = QualityOption.AUTO.id,
    val playerError: String? = null,
)

@OptIn(UnstableApi::class)
class ExoPlayerController(
    context: Context,
    private val okHttpClient: OkHttpClient,
    private val offlineCacheDataSourceFactory: DataSource.Factory? = null,
) {
    private val appContext = context.applicationContext
    val player: ExoPlayer = ExoPlayer.Builder(appContext).build()
    private val mediaSession: MediaSession = MediaSession.Builder(appContext, player).build()

    private val _snapshot = MutableStateFlow(ExoPlayerSnapshot())
    val snapshot: StateFlow<ExoPlayerSnapshot> = _snapshot.asStateFlow()

    private var lastUrl: String? = null
    private var lastHeaders: Map<String, String> = emptyMap()
    private var lastSubtitles: List<SubtitleTrack> = emptyList()
    private var lastUseOfflineCache: Boolean = false

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            refreshState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            refreshState()
        }

        override fun onTracksChanged(tracks: Tracks) {
            val options = extractQualities(tracks)
            _snapshot.update { cur ->
                val validSelected = if (options.any { it.id == cur.selectedQualityId }) {
                    cur.selectedQualityId
                } else {
                    QualityOption.AUTO.id
                }
                cur.copy(qualities = options, selectedQualityId = validSelected)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _snapshot.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    playerError = error.localizedMessage
                        ?: AppLanguageHolder.strings.playerErrorCode(error.errorCodeName),
                )
            }
        }
    }

    init {
        player.addListener(listener)
    }

    fun loadStream(
        url: String,
        headers: Map<String, String>,
        subtitleUrl: String? = null,
        subtitles: List<SubtitleTrack> = emptyList(),
        startPositionMs: Long = 0L,
        useOfflineCache: Boolean = false,
    ) {
        val mergedSubtitles = buildList {
            subtitles.filter { it.url.isNotBlank() }.forEach(::add)
            subtitleUrl?.takeIf { it.isNotBlank() }?.let {
                add(SubtitleTrack(url = it, lang = "en", label = "Default"))
            }
        }.distinctBy { it.url }

        prepareSource(
            url = url,
            headers = headers,
            subtitles = mergedSubtitles,
            startPositionMs = startPositionMs,
            autoPlay = true,
            resetQualitySelection = true,
            useOfflineCache = useOfflineCache,
        )
    }

    /**
     * Memasang subtitle eksternal (termasuk URI `file://` hasil ekstrak SubDL/Wyzie)
     * dengan mempertahankan posisi tonton saat ini.
     */
    fun attachExternalSubtitle(track: SubtitleTrack) {
        val url = lastUrl ?: return
        if (track.url.isBlank()) return
        val resumePosMs = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady
        val updatedSubtitles = (listOf(track) + lastSubtitles).distinctBy { it.url }

        prepareSource(
            url = url,
            headers = lastHeaders,
            subtitles = updatedSubtitles,
            startPositionMs = resumePosMs,
            autoPlay = wasPlaying,
            resetQualitySelection = false,
            useOfflineCache = lastUseOfflineCache,
        )
        setSubtitleEnabled(true)
    }

    private fun prepareSource(
        url: String,
        headers: Map<String, String>,
        subtitles: List<SubtitleTrack>,
        startPositionMs: Long,
        autoPlay: Boolean,
        resetQualitySelection: Boolean,
        useOfflineCache: Boolean,
    ) {
        lastUrl = url
        lastHeaders = headers
        lastSubtitles = subtitles
        lastUseOfflineCache = useOfflineCache

        val dataSourceFactory: DataSource.Factory = if (useOfflineCache && offlineCacheDataSourceFactory != null) {
            offlineCacheDataSourceFactory
        } else {
            val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                ?: HiAnimeScraper.USER_AGENT
            val extraHeaders = headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }

            val okHttpFactory = OkHttpDataSource.Factory(okHttpClient)
                .setUserAgent(ua)
                .setDefaultRequestProperties(extraHeaders)
            DefaultDataSource.Factory(appContext, okHttpFactory)
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val itemBuilder = MediaItem.Builder().setUri(url)
        if (subtitles.isNotEmpty()) {
            val subConfigs = subtitles.mapIndexed { index, track ->
                val subMime = when {
                    track.url.contains(".vtt", ignoreCase = true) -> MimeTypes.TEXT_VTT
                    track.url.contains(".ass", ignoreCase = true) ||
                        track.url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
                    else -> MimeTypes.APPLICATION_SUBRIP
                }
                val lang = track.lang.takeUnless { it.isBlank() || it == "unknown" } ?: "en"
                val label = track.label?.takeIf { it.isNotBlank() } ?: lang.uppercase(Locale.US)
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.url))
                    .setMimeType(subMime)
                    .setLanguage(lang)
                    .setLabel(label)
                    .apply {
                        if (index == 0) {
                            setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        }
                    }
                    .build()
            }
            itemBuilder.setSubtitleConfigurations(subConfigs)
        }

        _snapshot.update { cur ->
            cur.copy(
                playerError = null,
                isBuffering = true,
                isEnded = false,
                selectedQualityId = if (resetQualitySelection) QualityOption.AUTO.id else cur.selectedQualityId,
            )
        }

        val mediaSource = mediaSourceFactory.createMediaSource(itemBuilder.build())
        if (startPositionMs > 0L) {
            player.setMediaSource(mediaSource, startPositionMs)
        } else {
            player.setMediaSource(mediaSource)
        }
        player.prepare()
        player.playWhenReady = autoPlay
    }

    fun playPause() {
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    fun pause() {
        player.pause()
    }

    fun stop() {
        player.playWhenReady = false
        player.stop()
        _snapshot.update {
            it.copy(isPlaying = false, isBuffering = false, isEnded = false)
        }
    }

    fun seekTo(positionMs: Long) {
        val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        player.seekTo(positionMs.coerceIn(0L, duration))
        refreshState()
    }

    fun seekBy(deltaMs: Long) {
        seekTo(player.currentPosition + deltaMs)
    }

    fun selectQuality(option: QualityOption) {
        val currentParams = player.trackSelectionParameters
        if (option.id == QualityOption.AUTO.id) {
            player.trackSelectionParameters = currentParams.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .build()
            _snapshot.update { it.copy(selectedQualityId = option.id) }
            return
        }

        val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        val override = TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex)
        player.trackSelectionParameters = currentParams.buildUpon()
            .setOverrideForType(override)
            .build()
        _snapshot.update { it.copy(selectedQualityId = option.id) }
    }

    fun setSubtitleEnabled(enabled: Boolean) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .build()
    }

    fun refreshState() {
        val duration = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
        val pos = player.currentPosition.coerceAtLeast(0L)
        _snapshot.update { cur ->
            cur.copy(
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                isEnded = player.playbackState == Player.STATE_ENDED,
                positionMs = pos,
                durationMs = duration,
            )
        }
    }

    fun release() {
        player.removeListener(listener)
        mediaSession.release()
        player.release()
    }

    private fun extractQualities(tracks: Tracks): List<QualityOption> {
        val seenHeights = LinkedHashMap<Int, QualityOption>()
        tracks.groups.forEachIndexed { gIndex, group ->
            if (group.type != C.TRACK_TYPE_VIDEO) return@forEachIndexed
            for (tIndex in 0 until group.length) {
                if (!group.isTrackSupported(tIndex)) continue
                val height = group.getTrackFormat(tIndex).height
                if (height > 0 && !seenHeights.containsKey(height)) {
                    seenHeights[height] = QualityOption(
                        id = "${height}p",
                        label = "${height}p",
                        height = height,
                        groupIndex = gIndex,
                        trackIndex = tIndex,
                    )
                }
            }
        }
        val sorted = seenHeights.values.sortedByDescending { it.height }
        return listOf(QualityOption.AUTO) + sorted
    }
}
