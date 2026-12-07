package com.streambert.android.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.feature.player.AutoplayState
import com.streambert.android.feature.player.PlayerUiState
import com.streambert.android.feature.player.QualityOption
import com.streambert.android.feature.player.source.PlayerSourceRegistry
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NativePlayerOverlay(
    uiState: PlayerUiState,
    isInPip: Boolean,
    initialBrightness: Float,
    getVolumeRatio: () -> Float,
    onSetBrightness: (Float) -> Unit,
    onSetVolumeRatio: (Float) -> Unit,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onEnterPip: () -> Unit,
    onSelectQuality: (QualityOption) -> Unit,
    onSelectSource: (String) -> Unit,
    onSwitchDubMode: (String) -> Unit,
    onCycleAspectRatio: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onRetry: () -> Unit,
    onSwitchToWebMode: () -> Unit = {},
    onOpenExternalPlayer: () -> Unit = {},
    onDismissNotice: () -> Unit = {},
    onSkipInterval: () -> Unit = {},
    onCycleAniSkipMode: () -> Unit = {},
    onPlayNextEpisode: () -> Unit = {},
    onCancelAutoplay: () -> Unit = {},
    onOpenSubtitleSheet: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (isInPip) return

    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    var controlsVisible by remember { mutableStateOf(true) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var hudMessage by remember { mutableStateOf<String?>(null) }
    var hudIconIsBrightness by remember { mutableStateOf(true) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var brightnessLevel by remember { mutableFloatStateOf(initialBrightness) }
    var dragVolumeLevel by remember { mutableFloatStateOf(getVolumeRatio()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(controlsVisible, uiState.isPlaying, showQualityDialog, showSourceDialog, isScrubbing) {
        if (controlsVisible && uiState.isPlaying && !showQualityDialog && !showSourceDialog && !isScrubbing) {
            delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(hudMessage) {
        if (hudMessage != null) {
            delay(1000L)
            hudMessage = null
        }
    }

    LaunchedEffect(uiState.fallbackNotice) {
        if (uiState.fallbackNotice != null) {
            delay(4000L)
            onDismissNotice()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(uiState.isLocked) {
                detectTapGestures(
                    onTap = {
                        controlsVisible = !controlsVisible
                    },
                    onDoubleTap = { offset ->
                        if (uiState.isLocked || boxSize.width <= 0) return@detectTapGestures
                        if (offset.x < boxSize.width / 2f) {
                            onSeekBy(-10_000L)
                            hudMessage = strings.playerSeekBackHud
                        } else {
                            onSeekBy(10_000L)
                            hudMessage = strings.playerSeekForwardHud
                        }
                    },
                )
            }
            .pointerInput(uiState.isLocked) {
                var dragLeftSide = true
                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        if (uiState.isLocked || boxSize.width <= 0) return@detectVerticalDragGestures
                        dragLeftSide = startOffset.x < boxSize.width / 2f
                        dragVolumeLevel = getVolumeRatio()
                    },
                    onVerticalDrag = { _, dragAmount ->
                        if (uiState.isLocked || boxSize.height <= 0) return@detectVerticalDragGestures
                        val delta = -dragAmount / (boxSize.height * 0.7f)
                        if (dragLeftSide) {
                            brightnessLevel = (brightnessLevel + delta).coerceIn(0.05f, 1.0f)
                            onSetBrightness(brightnessLevel)
                            hudIconIsBrightness = true
                            hudMessage = strings.playerBrightnessPct((brightnessLevel * 100).roundToInt())
                        } else {
                            dragVolumeLevel = (dragVolumeLevel + delta).coerceIn(0f, 1f)
                            onSetVolumeRatio(dragVolumeLevel)
                            hudIconIsBrightness = false
                            hudMessage = strings.playerVolumePct((dragVolumeLevel * 100).roundToInt())
                        }
                    },
                )
            },
    ) {
        if (uiState.isResolving) {
            ResolvingOverlay(
                stageText = uiState.resolvingStageText,
                onBack = onBack,
            )
            return@Box
        }

        if (uiState.errorMessage != null && uiState.activePlayback == null) {
            ErrorOverlay(
                message = uiState.errorMessage,
                onRetry = onRetry,
                onOpenSources = { showSourceDialog = true },
                onSwitchToWebMode = onSwitchToWebMode,
                onBack = onBack,
            )
            if (showSourceDialog) {
                SourcePickerDialog(
                    selectedSourceId = uiState.selectedSourceId,
                    isAnime = uiState.args.isAnime,
                    isTv = uiState.args.mediaType == "tv",
                    onSelect = {
                        showSourceDialog = false
                        onSelectSource(it)
                    },
                    onDismiss = { showSourceDialog = false },
                )
            }
            return@Box
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                if (uiState.isLocked) {
                    IconButton(
                        onClick = onToggleLock,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .background(Color(0x88000000), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = strings.playerUnlockScreen,
                            tint = Color.White,
                        )
                    }
                } else {
                    // Top Bar
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = strings.back,
                                    tint = Color.White,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.args.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (uiState.args.mediaType == "tv") {
                                    Text(
                                        text = "S${uiState.args.seasonNumber} · E${uiState.args.episodeNumber}",
                                        color = Color.White.copy(alpha = 0.75f),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (uiState.args.isAnime) {
                                TextButton(
                                    onClick = onCycleAniSkipMode,
                                ) {
                                    Text(
                                        text = strings.playerAniSkipChip(strings.aniSkipLabel(uiState.aniSkipMode)),
                                        color = Color.White.copy(alpha = 0.9f),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        val nextMode = if (uiState.dubMode == "sub") "dub" else "sub"
                                        onSwitchDubMode(nextMode)
                                    },
                                ) {
                                    Text(
                                        text = uiState.dubMode.uppercase(Locale.US),
                                        color = palette.accent2,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            if (uiState.args.offlineDownloadId == null &&
                                uiState.args.localMediaUri == null &&
                                (uiState.capturedStream != null || uiState.activePlayback != null)
                            ) {
                                IconButton(onClick = onDownloadClick) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = strings.playerDownloadOffline,
                                        tint = Color.White,
                                    )
                                }
                            }
                            if (uiState.capturedStream != null || uiState.activePlayback != null) {
                                IconButton(onClick = onOpenExternalPlayer) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = strings.playerExternalPlayer,
                                        tint = Color.White,
                                    )
                                }
                            }
                            IconButton(onClick = onEnterPip) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = strings.playerPip,
                                    tint = Color.White,
                                )
                            }
                            IconButton(onClick = { showQualityDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.HighQuality,
                                    contentDescription = strings.playerQuality,
                                    tint = Color.White,
                                )
                            }
                            IconButton(onClick = onToggleLock) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = strings.playerLockScreen,
                                    tint = Color.White,
                                )
                            }
                        }
                    }

                    // Center Controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                    ) {
                        IconButton(
                            onClick = { onSeekBy(-10_000L) },
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color(0x66000000), CircleShape),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = strings.playerSeekBack,
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(palette.accent, CircleShape)
                                .clickable(onClick = onPlayPause),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (uiState.isBuffering) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(28.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = if (uiState.isPlaying) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = if (uiState.isPlaying) strings.pause else strings.play,
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }

                        IconButton(
                            onClick = { onSeekBy(10_000L) },
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color(0x66000000), CircleShape),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = strings.playerSeekForward,
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    // Bottom Controls
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                    ) {
                        val duration = uiState.durationMs.coerceAtLeast(1L)
                        val displayPos = if (isScrubbing) scrubPositionMs else uiState.positionMs

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = formatPlayerTime(displayPos),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Slider(
                                value = displayPos.toFloat().coerceIn(0f, duration.toFloat()),
                                onValueChange = { next ->
                                    isScrubbing = true
                                    scrubPositionMs = next.toLong()
                                },
                                onValueChangeFinished = {
                                    onSeekTo(scrubPositionMs)
                                    isScrubbing = false
                                },
                                valueRange = 0f..duration.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = palette.accent,
                                    activeTrackColor = palette.accent,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatPlayerTime(uiState.durationMs),
                                color = Color.White.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(onClick = onToggleSubtitles) {
                                    Icon(
                                        imageVector = if (uiState.subtitlesEnabled) {
                                            Icons.Rounded.ClosedCaption
                                        } else {
                                            Icons.Rounded.ClosedCaptionDisabled
                                        },
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (uiState.subtitlesEnabled) strings.playerSubOn else strings.playerSubOff,
                                        color = Color.White,
                                    )
                                }
                                TextButton(onClick = onOpenSubtitleSheet) {
                                    Text(strings.playerSearchSub, color = palette.accent2)
                                }
                                TextButton(onClick = onCycleAspectRatio) {
                                    Icon(
                                        imageVector = Icons.Rounded.AspectRatio,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(uiState.aspectRatio.label, color = Color.White)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(onClick = onSwitchToWebMode) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = palette.accent2,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.playerWebMode, color = Color.White)
                                }
                                TextButton(onClick = { showSourceDialog = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = palette.accent2,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = strings.playerSourceChip(PlayerSourceRegistry.find(uiState.selectedSourceId).label),
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (uiState.autoplayState is AutoplayState.Hidden) {
            SkipIntervalButton(
                activeSkip = uiState.activeSkipInterval,
                onSkip = { onSkipInterval() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 92.dp),
            )
        }

        AutoplayNextOverlay(
            state = uiState.autoplayState,
            onPlayNow = onPlayNextEpisode,
            onCancel = onCancelAutoplay,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 84.dp),
        )

        uiState.fallbackNotice?.let { notice ->
            Card(
                onClick = onDismissNotice,
                colors = CardDefaults.cardColors(containerColor = Color(0xBB161616)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp, start = 20.dp, end = 20.dp),
            ) {
                Text(
                    text = notice,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        hudMessage?.let { msg ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xBB000000)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (msg.startsWith(strings.playerBrightnessLabel) || msg.startsWith("Volume")) {
                        Icon(
                            imageVector = if (hudIconIsBrightness) {
                                Icons.Rounded.Brightness6
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = msg,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        if (showQualityDialog) {
            AlertDialog(
                onDismissRequest = { showQualityDialog = false },
                containerColor = palette.surface,
                title = { Text(strings.playerChooseQuality, color = palette.text) },
                text = {
                    LazyColumn {
                        items(uiState.qualities, key = { it.id }) { option ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectQuality(option)
                                        showQualityDialog = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = option.id == uiState.selectedQualityId,
                                    onClick = {
                                        onSelectQuality(option)
                                        showQualityDialog = false
                                    },
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(option.label, color = palette.text)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showQualityDialog = false }) {
                        Text(strings.close, color = palette.accent2)
                    }
                },
            )
        }

        if (showSourceDialog) {
            SourcePickerDialog(
                selectedSourceId = uiState.selectedSourceId,
                isAnime = uiState.args.isAnime,
                isTv = uiState.args.mediaType == "tv",
                onSelect = {
                    showSourceDialog = false
                    onSelectSource(it)
                },
                onDismiss = { showSourceDialog = false },
            )
        }
    }
}

@Composable
private fun ResolvingOverlay(
    stageText: String,
    onBack: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = strings.back,
                tint = Color.White,
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(color = palette.accent)
            Text(
                text = stageText.ifBlank { strings.playerPreparingStream },
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ErrorOverlay(
    message: String,
    onRetry: () -> Unit,
    onOpenSources: () -> Unit,
    onSwitchToWebMode: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = palette.surface),
            border = BorderStroke(1.dp, palette.border),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = message,
                    color = palette.text,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onBack) {
                        Text(strings.back, color = palette.text)
                    }
                    OutlinedButton(onClick = onOpenSources) {
                        Text(strings.playerChooseSourceBtn, color = palette.text)
                    }
                    OutlinedButton(onClick = onSwitchToWebMode) {
                        Text(strings.playerWebMode, color = palette.accent2)
                    }
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.retry)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SourcePickerDialog(
    selectedSourceId: String,
    isAnime: Boolean,
    isTv: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val sources = remember(isAnime, isTv) {
        PlayerSourceRegistry.SOURCES.filter { src ->
            if (!isAnime && src.tag == "ANIME") return@filter false
            if (isTv && src.movieOnly) return@filter false
            true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text(strings.playerChooseSourceTitle, color = palette.text) },
        text = {
            LazyColumn {
                items(sources, key = { it.id }) { src ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(src.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = src.id == selectedSourceId,
                            onClick = { onSelect(src.id) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = buildString {
                                append(src.label)
                                src.note?.let { append(" ($it)") }
                                src.tag?.let { append(" [$it]") }
                            },
                            color = palette.text,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.close, color = palette.accent2)
            }
        },
    )
}

fun formatPlayerTime(ms: Long): String {
    val totalSecs = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSecs / 3600L
    val m = (totalSecs % 3600L) / 60L
    val s = totalSecs % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
