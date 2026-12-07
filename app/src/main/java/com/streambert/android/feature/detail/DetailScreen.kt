package com.streambert.android.feature.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.streambert.android.core.network.TmdbCastMember
import com.streambert.android.core.network.TmdbCreator
import com.streambert.android.core.network.TmdbEpisode
import com.streambert.android.core.network.TmdbImageUrl
import com.streambert.android.core.network.cleanAnilistDescription
import com.streambert.android.core.storage.WatchKeyBuilder
import com.streambert.android.core.storage.WatchProgressItem
import com.streambert.android.feature.player.PlayerLaunchArgs
import com.streambert.android.feature.player.adblock.AdBlockRegistry
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    onBack: () -> Unit,
    onSelectMedia: (mediaType: String, tmdbId: Int) -> Unit,
    onPlayMedia: (PlayerLaunchArgs) -> Unit,
    preferredInvidiousBase: String? = null,
    adBlockRegistry: AdBlockRegistry = AdBlockRegistry(),
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    var showCastSheet by remember { mutableStateOf(false) }
    var showTrailerDialog by remember { mutableStateOf(false) }
    var expandedEpisode by remember { mutableStateOf<TmdbEpisode?>(null) }

    Scaffold(
        containerColor = palette.background,
        modifier = modifier,
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = palette.accent)
                }
            }

            uiState.errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = uiState.errorMessage.orEmpty(),
                            color = palette.text2,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onBack) {
                                Text(strings.back, color = palette.text)
                            }
                            Button(
                                onClick = viewModel::refresh,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.retry)
                            }
                        }
                    }
                }
            }

            else -> {
                val movie = uiState.movieDetail
                val tv = uiState.tvDetail
                val title = movie?.displayTitle ?: tv?.displayTitle ?: ""
                val backdropPath = movie?.backdropPath ?: tv?.backdropPath
                val posterPath = movie?.posterPath ?: tv?.posterPath
                val releaseYear = movie?.releaseYear ?: tv?.releaseYear
                val rawVote = movie?.voteAverage ?: tv?.voteAverage ?: 0.0
                val anilistScore = uiState.anilistData?.averageScore
                val displayRating = when {
                    uiState.isAnime && anilistScore != null && anilistScore > 0 ->
                        String.format(Locale.US, "%.1f", anilistScore / 10.0)
                    rawVote > 0.0 -> String.format(Locale.US, "%.1f", rawVote)
                    else -> null
                }
                val genres = if (uiState.isAnime && !uiState.anilistData?.genres.isNullOrEmpty()) {
                    uiState.anilistData?.genres.orEmpty()
                } else {
                    (movie?.genres ?: tv?.genres).orEmpty().map { it.name }
                }
                val overview = if (uiState.isAnime && !uiState.anilistData?.description.isNullOrBlank()) {
                    cleanAnilistDescription(uiState.anilistData?.description).orEmpty()
                } else {
                    movie?.overview ?: tv?.overview ?: ""
                }
                val originalLanguage = movie?.originalLanguage ?: tv?.originalLanguage
                val typeLabel = when {
                    uiState.isAnime -> "ANIME"
                    uiState.mediaType == "tv" -> strings.detailTvBadge
                    else -> strings.detailMovieBadge
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item(key = "hero") {
                        DetailHeroHeader(
                            title = title,
                            typeLabel = typeLabel,
                            backdropUrl = TmdbImageUrl.url(backdropPath ?: posterPath, "w1280"),
                            posterUrl = TmdbImageUrl.url(posterPath, "w342"),
                            rating = displayRating,
                            year = releaseYear,
                            runtimeMinutes = movie?.runtime,
                            seasonCount = tv?.numberOfSeasons,
                            languageCode = originalLanguage,
                            ageCertification = uiState.ageCertification,
                            isAgeRestricted = uiState.isAgeRestricted,
                            isSaved = uiState.isSaved,
                            onBack = onBack,
                            onToggleBookmark = viewModel::toggleBookmark,
                        )
                    }

                    item(key = "meta_and_actions") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (genres.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    genres.take(6).forEach { genre ->
                                        Text(
                                            text = genre,
                                            color = palette.text2,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier
                                                .background(palette.surface2, RoundedCornerShape(6.dp))
                                                .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            if (overview.isNotBlank()) {
                                Text(
                                    text = overview,
                                    color = palette.text2,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }

                            val movieKey = WatchKeyBuilder.progressKey("movie", uiState.tmdbId)
                            val movieProgress = uiState.progressByKey[movieKey]
                            val movieWatched = movieKey in uiState.watchedKeys
                            val primaryLabel = when {
                                uiState.mediaType != "tv" && movieWatched -> strings.detailReplay
                                uiState.mediaType != "tv" &&
                                    movieProgress != null &&
                                    movieProgress.progressPercent in 1..94 ->
                                    strings.detailResumePct(movieProgress.progressPercent)
                                else -> strings.play
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = {
                                        if (uiState.mediaType == "tv") {
                                            val firstEp = uiState.selectedSeasonDetail?.episodes
                                                ?.firstOrNull { !isEpisodeUnreleased(it.airDate) }
                                                ?: uiState.selectedSeasonDetail?.episodes?.firstOrNull()
                                            val mapped = if (firstEp != null) {
                                                viewModel.resolveMappedEpisode(firstEp.seasonNumber, firstEp.episodeNumber)
                                            } else {
                                                MappedEpisode(uiState.selectedSeasonNumber, 1)
                                            }
                                            val anilistSeasonId = uiState.anilistSeasons
                                                .firstOrNull { it.seasonNum == mapped.season }?.id
                                                ?: uiState.anilistData?.id
                                            val epKey = WatchKeyBuilder.progressKey(
                                                "tv",
                                                uiState.tmdbId,
                                                mapped.season,
                                                mapped.episode,
                                            )
                                            val epProg = uiState.progressByKey[epKey]
                                            val epWatched = epKey in uiState.watchedKeys
                                            onPlayMedia(
                                                PlayerLaunchArgs(
                                                    mediaType = "tv",
                                                    tmdbId = uiState.tmdbId,
                                                    title = title,
                                                    seasonNumber = mapped.season,
                                                    episodeNumber = mapped.episode,
                                                    isAnime = uiState.isAnime,
                                                    startPositionMs = if (!epWatched) epProg?.positionMs ?: 0L else 0L,
                                                    anilistId = anilistSeasonId,
                                                    posterPath = posterPath,
                                                    backdropPath = backdropPath,
                                                    episodeTitle = firstEp?.name,
                                                    malId = uiState.anilistData?.idMal,
                                                ),
                                            )
                                        } else {
                                            onPlayMedia(
                                                PlayerLaunchArgs(
                                                    mediaType = "movie",
                                                    tmdbId = uiState.tmdbId,
                                                    title = title,
                                                    isAnime = uiState.isAnime,
                                                    startPositionMs = if (!movieWatched) movieProgress?.positionMs ?: 0L else 0L,
                                                    anilistId = uiState.anilistData?.id,
                                                    posterPath = posterPath,
                                                    backdropPath = backdropPath,
                                                    malId = uiState.anilistData?.idMal,
                                                ),
                                            )
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = Color.White,
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(primaryLabel, fontWeight = FontWeight.SemiBold)
                                }

                                if (uiState.trailerKey != null) {
                                    OutlinedButton(
                                        onClick = { showTrailerDialog = true },
                                        border = BorderStroke(1.dp, palette.border),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VideoLibrary,
                                            contentDescription = null,
                                            tint = palette.text,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.detailTrailer, color = palette.text)
                                    }
                                }

                                if (uiState.credits.cast.isNotEmpty() || uiState.credits.crew.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { showCastSheet = true },
                                        border = BorderStroke(1.dp, palette.border),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Groups,
                                            contentDescription = null,
                                            tint = palette.text,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.detailCast, color = palette.text)
                                    }
                                }
                            }
                        }
                    }

                    val collection = uiState.collection
                    if (collection != null && collection.parts.isNotEmpty()) {
                        item(key = "collection") {
                            Column(
                                modifier = Modifier.padding(top = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = collection.name,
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
                                        items = collection.parts,
                                        key = { it.id },
                                    ) { part ->
                                        MediaPosterCard(
                                            item = part,
                                            onClick = {
                                                if (part.id != uiState.tmdbId) {
                                                    onSelectMedia("movie", part.id)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (uiState.mediaType == "tv" && uiState.seasons.isNotEmpty()) {
                        item(key = "seasons") {
                            Column(
                                modifier = Modifier.padding(top = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = strings.detailEpisodes,
                                    color = palette.text,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(
                                        items = uiState.seasons,
                                        key = { it.seasonNumber },
                                    ) { season ->
                                        val selected = season.seasonNumber == uiState.selectedSeasonNumber
                                        FilterChip(
                                            selected = selected,
                                            onClick = { viewModel.selectSeason(season.seasonNumber) },
                                            label = {
                                                Text(
                                                    text = if (season.seasonNumber == 0) {
                                                        strings.detailSpecials
                                                    } else {
                                                        strings.detailSeason(season.seasonNumber)
                                                    },
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = palette.accent,
                                                selectedLabelColor = Color.White,
                                                containerColor = palette.surface2,
                                                labelColor = palette.text2,
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        if (uiState.isLoadingSeason) {
                            item(key = "season_loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = palette.accent)
                                }
                            }
                        } else {
                            val episodes = uiState.selectedSeasonDetail?.episodes.orEmpty()
                            items(
                                items = episodes,
                                key = { "${it.seasonNumber}_${it.episodeNumber}_${it.id}" },
                            ) { ep ->
                                val mapped = viewModel.resolveMappedEpisode(
                                    ep.seasonNumber,
                                    ep.episodeNumber,
                                )
                                val anilistSeasonId = uiState.anilistSeasons
                                    .firstOrNull { it.seasonNum == mapped.season }?.id
                                    ?: uiState.anilistData?.id
                                val epKey = WatchKeyBuilder.progressKey(
                                    "tv",
                                    uiState.tmdbId,
                                    mapped.season,
                                    mapped.episode,
                                )
                                val epProg = uiState.progressByKey[epKey]
                                val epWatched = epKey in uiState.watchedKeys
                                EpisodeRowCard(
                                    episode = ep,
                                    mappedEpisode = mapped,
                                    progress = epProg,
                                    isWatched = epWatched,
                                    onPlayClick = {
                                        onPlayMedia(
                                            PlayerLaunchArgs(
                                                mediaType = "tv",
                                                tmdbId = uiState.tmdbId,
                                                title = title,
                                                seasonNumber = mapped.season,
                                                episodeNumber = mapped.episode,
                                                isAnime = uiState.isAnime,
                                                startPositionMs = if (!epWatched) epProg?.positionMs ?: 0L else 0L,
                                                anilistId = anilistSeasonId,
                                                posterPath = posterPath,
                                                backdropPath = backdropPath,
                                                episodeTitle = ep.name,
                                                malId = uiState.anilistData?.idMal,
                                            ),
                                        )
                                    },
                                    onExpandOverview = { expandedEpisode = ep },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCastSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCastSheet = false },
            containerColor = palette.surface,
        ) {
            CastBottomSheetContent(
                creators = uiState.tvDetail?.createdBy.orEmpty(),
                cast = uiState.credits.cast,
                crew = uiState.credits.crew,
            )
        }
    }

    val activeTrailerKey = uiState.trailerKey
    if (showTrailerDialog && activeTrailerKey != null) {
        val activeTitle = uiState.movieDetail?.displayTitle
            ?: uiState.tvDetail?.displayTitle
            ?: "Trailer"
        TrailerDialog(
            trailerKey = activeTrailerKey,
            title = activeTitle,
            preferredInvidiousBase = preferredInvidiousBase,
            adBlockRegistry = adBlockRegistry,
            onDismiss = { showTrailerDialog = false },
        )
    }

    expandedEpisode?.let { ep ->
        AlertDialog(
            onDismissRequest = { expandedEpisode = null },
            containerColor = palette.surface,
            title = {
                Text(
                    text = "E${ep.episodeNumber} · ${ep.name}",
                    color = palette.text,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = ep.overview,
                    color = palette.text2,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { expandedEpisode = null }) {
                    Text(strings.close, color = palette.accent2)
                }
            },
        )
    }
}

@Composable
private fun DetailHeroHeader(
    title: String,
    typeLabel: String,
    backdropUrl: String?,
    posterUrl: String?,
    rating: String?,
    year: String?,
    runtimeMinutes: Int?,
    seasonCount: Int?,
    languageCode: String?,
    ageCertification: String? = null,
    isAgeRestricted: Boolean = false,
    isSaved: Boolean = false,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit = {},
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(290.dp)
            .background(palette.surface),
    ) {
        if (backdropUrl != null) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = title,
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
                            0.0f to Color(0x66000000),
                            0.45f to palette.background.copy(alpha = 0.65f),
                            1.0f to palette.background,
                        ),
                    ),
                ),
        )

        IconButton(
            onClick = onBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(12.dp)
                .background(Color(0x88000000), CircleShape),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = strings.back,
                tint = Color.White,
            )
        }

        IconButton(
            onClick = onToggleBookmark,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(12.dp)
                .background(Color(0x88000000), CircleShape),
        ) {
            Icon(
                imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                contentDescription = if (isSaved) strings.detailRemoveWatchlist else strings.detailSaveWatchlist,
                tint = if (isSaved) palette.accent2 else Color.White,
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surface2)
                    .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (posterUrl != null) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = palette.text3,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = typeLabel,
                    color = palette.accent2,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = title,
                    color = palette.text,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (rating != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = Color(0xFFFFC107),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = rating,
                                color = palette.text,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    year?.let {
                        Text(text = it, color = palette.text2, style = MaterialTheme.typography.labelMedium)
                    }
                    if (runtimeMinutes != null && runtimeMinutes > 0) {
                        Text(
                            text = strings.detailRuntimeMin(runtimeMinutes),
                            color = palette.text2,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    } else if (seasonCount != null && seasonCount > 0) {
                        Text(
                            text = strings.detailSeasonCount(seasonCount),
                            color = palette.text2,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    languageCode?.takeIf { it.isNotBlank() }?.let { lang ->
                        Text(
                            text = lang.uppercase(Locale.US),
                            color = palette.text3,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    ageCertification?.takeIf { it.isNotBlank() }?.let { cert ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            if (isAgeRestricted) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = strings.detailAgeRestricted,
                                    tint = palette.accent2,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            Text(
                                text = if (isAgeRestricted) strings.detailRestrictedCert(cert) else cert,
                                color = if (isAgeRestricted) palette.accent2 else palette.text2,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isAgeRestricted) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRowCard(
    episode: TmdbEpisode,
    mappedEpisode: MappedEpisode,
    progress: WatchProgressItem? = null,
    isWatched: Boolean = false,
    onPlayClick: () -> Unit,
    onExpandOverview: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val stillUrl = TmdbImageUrl.url(episode.stillPath, "w300")
    val unreleased = isEpisodeUnreleased(episode.airDate)
    val daysLeft = daysUntilRelease(episode.airDate)
    val isRemapped = mappedEpisode.season != episode.seasonNumber ||
        mappedEpisode.episode != episode.episodeNumber

    Card(
        onClick = { if (!unreleased) onPlayClick() },
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .width(116.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.surface2),
                contentAlignment = Alignment.Center,
            ) {
                if (stillUrl != null) {
                    AsyncImage(
                        model = stillUrl,
                        contentDescription = episode.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = palette.text3,
                    )
                }
                if (progress != null && progress.progressPercent > 0) {
                    LinearProgressIndicator(
                        progress = { (progress.progressPercent / 100f).coerceIn(0f, 1f) },
                        color = palette.accent,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "E${episode.episodeNumber} · ${episode.name.ifBlank { "Episode ${episode.episodeNumber}" }}",
                        color = palette.text,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isWatched) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = strings.detailWatched,
                            tint = palette.accent2,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    episode.runtime?.takeIf { it > 0 }?.let { min ->
                        Text(
                            text = strings.detailRuntimeMin(min),
                            color = palette.text3,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    episode.airDate?.takeIf { it.isNotBlank() }?.let { date ->
                        Text(
                            text = date,
                            color = palette.text3,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (isRemapped) {
                        Text(
                            text = strings.detailMappedSource(mappedEpisode.season, mappedEpisode.episode),
                            color = palette.accent2,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                if (unreleased) {
                    val label = if (daysLeft != null && daysLeft > 0) {
                        strings.detailAiringInDays(daysLeft)
                    } else {
                        strings.detailNotAiredYet
                    }
                    Text(
                        text = label,
                        color = palette.accent2,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else if (episode.overview.isNotBlank()) {
                    Text(
                        text = episode.overview,
                        color = palette.text2,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(onClick = onExpandOverview),
                    )
                }
            }
        }
    }
}

@Composable
private fun CastBottomSheetContent(
    creators: List<TmdbCreator>,
    cast: List<TmdbCastMember>,
    crew: List<com.streambert.android.core.network.TmdbCrewMember>,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val writerJobs = remember { setOf("Screenplay", "Writer", "Story", "Novel") }
    val directors = remember(crew) {
        crew.distinctBy { it.id }.filter { "Director" in it.jobList }.take(6)
    }
    val writers = remember(crew) {
        crew.distinctBy { it.id }.filter { it.jobList.any { job -> job in writerJobs } }.take(6)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (creators.isNotEmpty()) {
            item {
                Text(
                    text = strings.detailCreators,
                    color = palette.text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(creators.distinctBy { it.id }, key = { "creator_${it.id}" }) { person ->
                PersonListItem(
                    name = person.name,
                    subtitle = "Creator",
                    profilePath = person.profilePath,
                )
            }
        }

        if (directors.isNotEmpty()) {
            item {
                Text(
                    text = strings.detailDirectors,
                    color = palette.text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(directors, key = { "dir_${it.id}" }) { person ->
                PersonListItem(
                    name = person.name,
                    subtitle = person.jobList.joinToString(", "),
                    profilePath = person.profilePath,
                )
            }
        }

        if (writers.isNotEmpty()) {
            item {
                Text(
                    text = strings.detailWriters,
                    color = palette.text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(writers, key = { "writer_${it.id}" }) { person ->
                PersonListItem(
                    name = person.name,
                    subtitle = person.jobList.joinToString(", "),
                    profilePath = person.profilePath,
                )
            }
        }

        if (cast.isNotEmpty()) {
            item {
                Text(
                    text = strings.detailCast,
                    color = palette.text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(cast.take(25), key = { "cast_${it.id}_${it.characterSummary}" }) { person ->
                PersonListItem(
                    name = person.name,
                    subtitle = person.characterSummary,
                    profilePath = person.profilePath,
                )
            }
        }
    }
}

@Composable
private fun PersonListItem(
    name: String,
    subtitle: String,
    profilePath: String?,
) {
    val palette = LocalStreambertPalette.current
    val photoUrl = TmdbImageUrl.url(profilePath, "w185")

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(palette.surface2),
            contentAlignment = Alignment.Center,
        ) {
            if (photoUrl != null) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = name.firstOrNull()?.uppercase() ?: "?",
                    color = palette.text2,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = palette.text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = palette.text3,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
