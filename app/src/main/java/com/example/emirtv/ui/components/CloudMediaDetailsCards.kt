package com.example.emirtv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.emirtv.R
import com.example.emirtv.plugin.model.CloudMediaActor
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaEpisode
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.ui.screens.mediaPreviewRatingColor
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

/**
 * Full-bleed dark backdrop with seamless gradients across the whole viewport
 * so sparse movie pages never show a sharp horizontal cutoff line.
 */
@Composable
internal fun CloudDetailsBackdrop(
    backdropRequest: ImageRequest,
    isTv: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B12))
    ) {
        AsyncImage(
            model = backdropRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = if (isTv) 0.56f else 0.44f,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF070B12).copy(alpha = 0.24f),
                            Color(0xFF070B12).copy(alpha = 0.68f),
                            Color(0xFF070B12).copy(alpha = 0.94f),
                            Color(0xFF070B12),
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFF070B12).copy(alpha = 0.90f),
                            Color(0xFF070B12).copy(alpha = 0.58f),
                            Color(0xFF070B12).copy(alpha = 0.22f),
                        )
                    )
                )
        )
    }
}

/**
 * Dedicated top-left Back button kept outside scrollable content so titles never overlap it.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CloudDetailsBackButton(
    isTv: Boolean,
    focusRequester: FocusRequester,
    downFocusRequester: FocusRequester?,
    onMoveDown: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val backLabel = stringResource(R.string.details_back)
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = onDismiss,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF131A26).copy(alpha = 0.92f),
                focusedContainerColor = Color(0xFF1E3F68),
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            modifier = Modifier
                .height(38.dp)
                .focusRequester(focusRequester)
                .focusProperties {
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                    up = FocusRequester.Cancel
                    if (downFocusRequester != null) down = downFocusRequester
                }
                .onPreviewKeyEvent { event ->
                    if (onMoveDown != null &&
                        event.type == KeyEventType.KeyDown &&
                        event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                    ) {
                        onMoveDown()
                        true
                    } else {
                        false
                    }
                }
                .onFocusChanged { isFocused = it.isFocused }
                .border(
                    BorderStroke(
                        width = if (isFocused) 2.dp else 1.dp,
                        color = if (isFocused) EmirFocusBorder else Color(0xFF2B3E57),
                    ),
                    RoundedCornerShape(20.dp),
                )
                .semantics { contentDescription = backLabel }
                .onDpadClick(onDismiss)
                .testTag("cloud_media_close"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_back),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = backLabel,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color(0xFF101824).copy(alpha = 0.88f))
                .border(1.dp, Color(0xFF2D425B), CircleShape)
                .semantics { contentDescription = backLabel }
                .clickable(onClick = onDismiss)
                .testTag("cloud_media_close"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_arrow_back),
                contentDescription = backLabel,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun CloudDetailsPoster(
    posterRequest: ImageRequest,
    title: String,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    var imageFailed by remember(posterRequest.data) { mutableStateOf(false) }
    val hasUrl = (posterRequest.data as? String)?.isNotBlank() == true
    val showImage = hasUrl && !imageFailed
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF141E2D))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (showImage) {
            AsyncImage(
                model = posterRequest,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1D2C40)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color(0xFF7FA3C7),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
internal fun CloudDetailsTitleAndMeta(
    details: CloudMediaDetails,
    seasonCount: Int,
    isSeries: Boolean,
    titleFontSize: Int,
    titleMaxLines: Int,
    showTags: Boolean = true,
) {
    Text(
        text = details.item.providerName.uppercase(),
        color = EmirCyan,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = details.item.title,
        color = Color.White,
        fontSize = titleFontSize.sp,
        lineHeight = (titleFontSize + 6).sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = titleMaxLines,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(6.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val ratingColor = mediaPreviewRatingColor(details.rating)
        if (ratingColor != null && !details.rating.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(ratingColor)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = details.rating,
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        val genresText = details.tags.take(3).joinToString(", ").takeIf { it.isNotBlank() }
        val durationText = details.durationMinutes?.takeIf { it > 0 }?.let {
            stringResource(R.string.details_duration_minutes, it)
        }
        val kindSummary = when {
            isSeries -> if (details.episodes.isNotEmpty()) {
                val seasonsText = pluralStringResource(R.plurals.details_season_count, seasonCount, seasonCount)
                val episodesText = pluralStringResource(R.plurals.details_episode_count, details.episodes.size, details.episodes.size)
                "$seasonsText • $episodesText"
            } else {
                stringResource(R.string.details_kind_series)
            }
            details.item.kind == CloudMediaKind.LIVE -> stringResource(R.string.details_kind_live_tv)
            genresText == null -> stringResource(R.string.details_kind_movie)
            else -> null
        }
        val metaInfo = listOfNotNull(
            details.year?.toString(),
            durationText,
            kindSummary,
            if (showTags) genresText else null,
            details.item.quality,
        ).joinToString(" • ")

        Text(
            text = metaInfo,
            color = Color(0xFFC7D5E5),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CloudPlayActionButton(
    label: String,
    isTv: Boolean,
    focusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester? = null,
    onMoveDown: (() -> Unit)? = null,
    fillWidth: Boolean = false,
    compact: Boolean = false,
    testTag: String = "cloud_media_play",
    onClick: () -> Unit,
) {
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.White,
                focusedContainerColor = Color(0xFF00E5FF),
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            modifier = Modifier
                .focusRequester(focusRequester)
                .focusProperties {
                    up = upFocusRequester
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                    down = downFocusRequester ?: FocusRequester.Cancel
                }
                .then(
                    if (onMoveDown != null) {
                        Modifier.onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                            ) {
                                onMoveDown()
                                true
                            } else false
                        }
                    } else Modifier
                )
                .onFocusChanged { isFocused = it.isFocused }
                .border(
                    BorderStroke(
                        width = if (isFocused) 2.5.dp else 0.dp,
                        color = if (isFocused) Color(0xFFA6F7FF) else Color.Transparent,
                    ),
                    RoundedCornerShape(10.dp),
                )
                .onDpadClick(onClick)
                .testTag(testTag),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 26.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color(0xFF070B12),
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = label,
                    color = Color(0xFF070B12),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    } else {
        val heightModifier = if (compact) Modifier.heightIn(min = 42.dp) else Modifier.heightIn(min = 48.dp)
        Row(
            modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .then(heightModifier)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .clickable(onClick = onClick)
                .padding(horizontal = 24.dp, vertical = if (compact) 10.dp else 12.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = Color(0xFF070B12),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                color = Color(0xFF070B12),
                fontSize = if (compact) 14.sp else 15.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
internal fun CloudGenreChip(tag: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF162235))
            .border(1.dp, Color(0xFF283B54), RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = tag,
            color = Color(0xFFD3E2F4),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CloudSeasonTab(
    seasonNum: Int,
    isSelected: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }

    if (isTv) {
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isSelected) Color(0xFF0077B6) else Color(0xFF141F2E),
                focusedContainerColor = Color(0xFF00B0FF),
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            modifier = modifier
                .onFocusChanged { isFocused = it.isFocused }
                .border(
                    BorderStroke(
                        width = if (isFocused || isSelected) 1.5.dp else 1.dp,
                        color = if (isFocused) EmirFocusBorder else if (isSelected) Color(0xFF00E5FF) else Color(0xFF26354A),
                    ),
                    RoundedCornerShape(8.dp),
                )
                .onDpadClick(onClick),
        ) {
            Text(
                text = stringResource(R.string.details_season_numbered, seasonNum),
                color = if (isFocused) Color.Black else Color.White,
                fontSize = 13.sp,
                fontWeight = if (isSelected || isFocused) FontWeight.ExtraBold else FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isSelected) Color(0xFF0077B6) else Color(0xFF141F2E))
                .border(
                    1.dp,
                    if (isSelected) Color(0xFF00E5FF) else Color(0xFF26354A),
                    RoundedCornerShape(8.dp),
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.details_season_numbered, seasonNum),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CloudEpisodeRowCard(
    episode: CloudMediaEpisode,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val episodeImageRequest = rememberMediaImageRequest(
        url = episode.posterUrl,
        headers = emptyMap(),
        width = 240,
        height = 135,
    )

    if (isTv) {
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isPlaying) Color(0xFF13263A) else Color(0xFF0F1724),
                focusedContainerColor = Color(0xFF1E3550),
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            modifier = modifier
                .fillMaxWidth()
                .onFocusChanged { isFocused = it.isFocused }
                .border(
                    BorderStroke(
                        width = if (isFocused) 2.dp else 1.dp,
                        color = when {
                            isFocused -> EmirFocusBorder
                            isPlaying -> Color(0xFF00E5FF).copy(alpha = 0.45f)
                            else -> Color.White.copy(alpha = 0.08f)
                        },
                    ),
                    RoundedCornerShape(10.dp),
                )
                .onDpadClick(onClick),
        ) {
            EpisodeRowInner(
                episode = episode,
                episodeImageRequest = episodeImageRequest,
                isTv = true,
                isFocused = isFocused,
                isPlaying = isPlaying,
            )
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (isPlaying) Color(0xFF13263A) else Color(0xFF0F1724))
                .border(
                    1.dp,
                    if (isPlaying) Color(0xFF00E5FF).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f),
                    RoundedCornerShape(10.dp),
                )
                .clickable(onClick = onClick),
        ) {
            EpisodeRowInner(
                episode = episode,
                episodeImageRequest = episodeImageRequest,
                isTv = false,
                isFocused = false,
                isPlaying = isPlaying,
            )
        }
    }
}

@Composable
private fun EpisodeRowInner(
    episode: CloudMediaEpisode,
    episodeImageRequest: ImageRequest,
    isTv: Boolean,
    isFocused: Boolean,
    isPlaying: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (isTv) 14.dp else 12.dp,
                vertical = if (isTv) 10.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!episode.posterUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .width(if (isTv) 92.dp else 80.dp)
                    .height(if (isTv) 52.dp else 46.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF162235))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = episodeImageRequest,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .size(if (isTv) 24.dp else 22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.60f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.details_play),
                        tint = if (isFocused) Color(0xFF00E5FF) else Color.White,
                        modifier = Modifier.size(if (isTv) 16.dp else 14.dp),
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .size(if (isTv) 34.dp else 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isFocused) Color(0xFF00E5FF) else Color(0xFF1B283A)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.details_play),
                    tint = if (isFocused) Color.Black else Color.White,
                    modifier = Modifier.size(if (isTv) 20.dp else 18.dp),
                )
            }
        }

        Spacer(Modifier.width(if (isTv) 14.dp else 12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.details_episode_numbered, episode.number),
                    color = if (isFocused || isPlaying) Color(0xFF70D7FF) else Color(0xFF869FB8),
                    fontSize = if (isTv) 11.5.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (isPlaying) {
                    Text(
                        text = stringResource(R.string.details_now_playing_badge),
                        color = Color(0xFF05131E),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF00E5FF))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                text = episode.title,
                color = Color.White,
                fontSize = if (isTv) 14.sp else 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!episode.description.isNullOrBlank()) {
                Text(
                    text = episode.description,
                    color = Color(0xFF8E9EB5),
                    fontSize = if (isTv) 11.5.sp else 11.sp,
                    lineHeight = if (isTv) 15.sp else 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
internal fun actorInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return "?"
    if (parts.size == 1) return parts[0].take(2).uppercase()
    return "${parts.first().first()}${parts.last().first()}".uppercase()
}

@Composable
internal fun CloudActorCard(
    actor: CloudMediaActor,
    modifier: Modifier = Modifier,
    isTv: Boolean = false,
    imageHeaders: Map<String, String> = emptyMap(),
) {
    var imageFailed by remember(actor.imageUrl) { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }
    val showImage = !actor.imageUrl.isNullOrBlank() && !imageFailed
    val imageRequest = rememberMediaImageRequest(
        url = actor.imageUrl,
        headers = imageHeaders,
        width = 140,
        height = 140,
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(86.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (isTv) {
                    Modifier
                        .semantics(mergeDescendants = true) {}
                        .background(if (isFocused) Color(0x2200E5FF) else Color.Transparent)
                        .border(
                            width = if (isFocused) 1.5.dp else 0.dp,
                            color = if (isFocused) EmirFocusBorder else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .onFocusChanged { isFocused = it.isFocused }
                        .focusable()
                } else Modifier
            )
            .padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Color(0xFF192536))
                .border(
                    width = if (isFocused) 2.dp else 1.dp,
                    color = if (isFocused) EmirFocusBorder else Color(0xFF2B3F5C),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (showImage) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = actor.name,
                    contentScale = ContentScale.Crop,
                    onError = { imageFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = actorInitials(actor.name),
                    color = Color(0xFF9AB4CE),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = actor.name,
            color = Color(0xFFE1EBF5),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp,
        )

        if (!actor.role.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = actor.role,
                color = Color(0xFF7E97B1),
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CloudCastTextLine(
    castMembers: List<CloudMediaActor>,
    isTv: Boolean,
    modifier: Modifier = Modifier,
) {
    val names = remember(castMembers) {
        castMembers.map { it.name.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
    }
    if (names.isEmpty()) return
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.details_section_cast),
            color = Color(0xFF7E97B1),
            fontSize = if (isTv) 11.5.sp else 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = names,
            color = Color(0xFFB8C9DC),
            fontSize = if (isTv) 13.5.sp else 12.5.sp,
            lineHeight = if (isTv) 19.sp else 18.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CloudRecommendationCard(
    item: CloudMediaItem,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    var imageFailed by remember(item.posterUrl) { mutableStateOf(false) }
    val showImage = !item.posterUrl.isNullOrBlank() && !imageFailed
    val posterWidth = if (isTv) 115.dp else 95.dp
    val posterHeight = if (isTv) 170.dp else 140.dp

    val posterRequest = rememberMediaImageRequest(
        url = item.posterUrl,
        headers = item.posterHeaders,
        width = 300,
        height = 450,
    )

    val cardContent = @Composable {
        Column {
            Box(
                modifier = Modifier
                    .width(posterWidth)
                    .height(posterHeight)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF131D2A))
                    .border(
                        width = if (isFocused) 2.dp else 1.dp,
                        color = if (isFocused) EmirFocusBorder else Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(8.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (showImage) {
                    AsyncImage(
                        model = posterRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        onError = { imageFailed = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1D2C40)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color(0xFF7FA3C7),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                if (!item.quality.isNullOrBlank()) {
                    Text(
                        text = item.quality,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.Black.copy(alpha = 0.70f))
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }

            Spacer(Modifier.height(5.dp))

            Text(
                text = item.title,
                color = if (isFocused) Color(0xFF00E5FF) else Color.White,
                fontSize = if (isTv) 12.sp else 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.year != null) {
                Text(
                    text = item.year.toString(),
                    color = Color(0xFF7E97B1),
                    fontSize = if (isTv) 11.sp else 10.5.sp,
                )
            }
        }
    }

    if (isTv) {
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            modifier = modifier
                .width(posterWidth)
                .onFocusChanged { isFocused = it.isFocused }
                .onDpadClick(onClick),
        ) {
            cardContent()
        }
    } else {
        Box(
            modifier = Modifier
                .width(posterWidth)
                .clickable(onClick = onClick),
        ) {
            cardContent()
        }
    }
}
