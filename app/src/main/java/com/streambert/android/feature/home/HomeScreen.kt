package com.streambert.android.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.designsystem.MediaPosterCard
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.core.network.TmdbImageUrl
import com.streambert.android.core.network.TmdbMediaItem
import com.streambert.android.core.storage.HomeRowIds
import com.streambert.android.core.storage.WatchProgressItem
import com.streambert.android.feature.player.PlayerLaunchArgs
import java.util.Locale

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onSelectMedia: (mediaType: String, tmdbId: Int) -> Unit,
    onResumeMedia: (PlayerLaunchArgs) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    when {
        uiState.isLoading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(palette.background),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = palette.accent)
            }
        }

        uiState.errorMessage != null && uiState.hero == null -> {
            HomeErrorState(
                uiState = uiState,
                onRetry = viewModel::refresh,
                modifier = modifier,
            )
        }

        else -> {
            LazyColumn(
                modifier = modifier
                    .fillMaxSize()
                    .background(palette.background),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                uiState.hero?.let { hero ->
                    item(key = "hero") {
                        HeroBanner(
                            hero = hero,
                            onSelect = {
                                onSelectMedia(hero.resolvedMediaType, hero.id)
                            },
                        )
                    }
                }

                if (uiState.continueWatching.isNotEmpty() && uiState.homeRowVisible[HomeRowIds.CONTINUE] != false && uiState.homeRowOrder.firstOrNull() == null) {
                    Unit
                }
                uiState.homeRowOrder.forEach { rowId ->
                    if (uiState.homeRowVisible[rowId] == false) return@forEach
                    when (rowId) {
                        HomeRowIds.CONTINUE -> if (uiState.continueWatching.isNotEmpty()) {
                            item(key = "continue_watching") {
                                ContinueWatchingSection(
                                    items = uiState.continueWatching,
                                    onResumeMedia = onResumeMedia,
                                )
                            }
                        }

                        HomeRowIds.RECOMMENDED -> if (uiState.recommendedForYou.isNotEmpty()) {
                            item(key = "recommended_for_you") {
                                MediaCarouselSection(
                                    title = strings.homeRecommended,
                                    items = uiState.recommendedForYou,
                                    onSelectMedia = onSelectMedia,
                                )
                            }
                        }

                        HomeRowIds.TRENDING_MOVIES -> if (uiState.trendingMovies.isNotEmpty()) {
                            item(key = "trending_movies") {
                                MediaCarouselSection(
                                    title = strings.homePopularMovies,
                                    items = uiState.trendingMovies,
                                    onSelectMedia = onSelectMedia,
                                )
                            }
                        }

                        HomeRowIds.TRENDING_TV -> if (uiState.trendingTv.isNotEmpty()) {
                            item(key = "trending_tv") {
                                MediaCarouselSection(
                                    title = strings.homePopularTv,
                                    items = uiState.trendingTv,
                                    onSelectMedia = onSelectMedia,
                                )
                            }
                        }

                        HomeRowIds.TOP_RATED -> if (uiState.topRated.isNotEmpty()) {
                            item(key = "top_rated") {
                                MediaCarouselSection(
                                    title = strings.homeTopRated,
                                    items = uiState.topRated,
                                    onSelectMedia = onSelectMedia,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBanner(
    hero: TmdbMediaItem,
    onSelect: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val backdropUrl = TmdbImageUrl.url(hero.backdropPath ?: hero.posterPath, "w1280")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(380.dp)
            .background(palette.surface),
    ) {
        if (backdropUrl != null) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = hero.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.45f to palette.background.copy(alpha = 0.55f),
                            1.0f to palette.background,
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = strings.homeTrendingBadge,
                color = palette.accent2,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = hero.displayTitle,
                color = palette.text,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (hero.voteAverage > 0.0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFC107),
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f", hero.voteAverage),
                            color = palette.text,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                hero.releaseYear?.let { year ->
                    Text(
                        text = year,
                        color = palette.text2,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Text(
                    text = if (hero.resolvedMediaType == "tv") strings.seriesLabel else strings.movieLabel,
                    color = palette.text3,
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            if (hero.overview.isNotBlank()) {
                Text(
                    text = hero.overview,
                    color = palette.text2,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Button(
                    onClick = onSelect,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.homeWatchNow, fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onSelect,
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = palette.text,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Detail", color = palette.text)
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingSection(
    items: List<WatchProgressItem>,
    onResumeMedia: (PlayerLaunchArgs) -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = strings.homeContinueWatching,
            color = palette.text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                items = items,
                key = { it.progressKey },
            ) { item ->
                ContinueWatchingCard(
                    item = item,
                    onClick = {
                        onResumeMedia(
                            PlayerLaunchArgs(
                                mediaType = item.mediaType,
                                tmdbId = item.tmdbId,
                                title = item.title,
                                seasonNumber = item.seasonNumber,
                                episodeNumber = item.episodeNumber,
                                isAnime = item.isAnime,
                                startPositionMs = item.positionMs,
                                anilistId = item.anilistId,
                                posterPath = item.posterPath,
                                backdropPath = item.backdropPath,
                                episodeTitle = item.episodeTitle,
                                malId = item.malId,
                            ),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    item: WatchProgressItem,
    onClick: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val imageUrl = TmdbImageUrl.url(item.backdropPath ?: item.posterPath, "w500")

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.width(196.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(palette.surface2),
            ) {
                if (imageUrl != null) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.3f to Color.Transparent,
                                    1.0f to Color(0xCC000000),
                                ),
                            ),
                        ),
                )

                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = strings.play,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(34.dp),
                )

                LinearProgressIndicator(
                    progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = palette.accent,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.title,
                    color = palette.text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = if (item.mediaType == "tv") {
                    strings.homeProgressEpisode(item.seasonNumber, item.episodeNumber, item.progressPercent)
                } else {
                    strings.homeProgressPct(item.progressPercent)
                }
                Text(
                    text = subtitle,
                    color = palette.text3,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MediaCarouselSection(
    title: String,
    items: List<TmdbMediaItem>,
    onSelectMedia: (mediaType: String, tmdbId: Int) -> Unit,
) {
    val palette = LocalStreambertPalette.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            color = palette.text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                items = items,
                key = { "${it.resolvedMediaType}_${it.id}" },
            ) { item ->
                MediaPosterCard(
                    item = item,
                    onClick = { onSelectMedia(item.resolvedMediaType, item.id) },
                )
            }
        }
    }
}

@Composable
private fun HomeErrorState(
    uiState: HomeUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = palette.surface),
            border = BorderStroke(1.dp, palette.border),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (uiState.isMissingToken || uiState.isAuthError) {
                        Icons.Rounded.Key
                    } else {
                        Icons.Rounded.CloudOff
                    },
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = if (uiState.isOffline) strings.homeOfflineTitle else strings.homeLoadFailedTitle,
                    color = palette.text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = uiState.errorMessage.orEmpty(),
                    color = palette.text2,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!uiState.isMissingToken) {
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.retry)
                    }
                }
            }
        }
    }
}
