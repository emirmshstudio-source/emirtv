package com.example.emirtv.ui.screens

import android.text.Html
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.R
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import coil.compose.AsyncImage
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.ui.components.rememberMediaImageRequest
import com.example.emirtv.ui.components.trackTvQuickNavigationFocus
import com.example.emirtv.util.onDpadClick

/** Cloudstream TV preview thresholds, applied to its formatted 0.1–10 score. */
internal fun mediaPreviewRatingColor(rating: String?): Color? {
    val score = rating?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.1..10.0 } ?: return null
    return when {
        score < 5.0 -> Color(0xFFEB2F2F)
        score < 8.0 -> Color(0xFFEDA009)
        else -> Color(0xFF3BB33B)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun MediaFeaturedCarousel(
    cards: List<MediaCard>,
    isTv: Boolean,
    moreAvailable: Boolean,
    onLoadMore: () -> Unit,
    contentFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    firstRowFocusRequester: FocusRequester,
    onPreviewFocused: (Boolean) -> Unit,
    onActionOffsetInPreview: (Float) -> Unit,
    initialIndex: Int = 0,
    onIndexChanged: (String, Int) -> Unit = { _, _ -> },
    onActionClick: ((MediaCard, Int) -> Unit)? = null,
    restoreFocusRequester: FocusRequester? = null,
) {
    if (cards.isEmpty()) return
    val firstKey = cards.first().key
    var index by rememberSaveable(firstKey) { mutableIntStateOf(initialIndex.coerceIn(0, cards.lastIndex)) }
    var requestedPreviewCount by rememberSaveable(firstKey) { mutableIntStateOf(-1) }
    var direction by remember { mutableIntStateOf(1) }
    val previewCoordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentIndex = index.coerceIn(0, cards.lastIndex)
    val card = cards[currentIndex]
    val handleActionClick = {
        if (onActionClick != null) onActionClick(card, currentIndex) else card.onClick()
    }
    val logo = rememberMediaImageRequest(card.logoUrl, card.posterHeaders, 600, 180)
    val plot = remember(card.plot) {
        card.plot?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_COMPACT).toString().trim() }.orEmpty()
    }
    fun previous(): Boolean {
        if (index <= 0) return false
        direction = -1
        index--
        onIndexChanged(firstKey, index)
        return true
    }
    fun requestNextPreview() {
        if (moreAvailable && requestedPreviewCount != cards.size) {
            requestedPreviewCount = cards.size
            onLoadMore()
        }
    }
    fun next() {
        if (currentIndex < cards.lastIndex) {
            direction = 1
            index = currentIndex + 1
            onIndexChanged(firstKey, index)
            if (index == cards.lastIndex) requestNextPreview()
        } else requestNextPreview()
    }

    // Cloudstream TV sinematik banner yüksekliği (TV'de 320dp, mobilde 230dp)
    val bannerHeight = if (isTv) 320.dp else 230.dp

    Box(
        Modifier
            .fillMaxWidth()
            .height(bannerHeight)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0A101A))
            .testTag("media_featured")
            .onGloballyPositioned { previewCoordinates.value = it }
    ) {
        // Cloudstream's HomeScrollTransformer offsets the backdrop by half its width.
        // Animate only the image; TV metadata and the focused action remain stable.
        AnimatedContent(
            targetState = card,
            modifier = Modifier.fillMaxSize(),
            contentKey = { it.key },
            label = "mediaPreviewBackdrop",
            transitionSpec = {
                slideInHorizontally(tween(320)) { direction * it / 2 } togetherWith
                    slideOutHorizontally(tween(320)) { -direction * it / 2 }
            }
        ) { backdropCard ->
            val backdrop = rememberMediaImageRequest(
                backdropCard.backgroundPosterUrl ?: backdropCard.posterUrl,
                backdropCard.posterHeaders, 1280, 720,
            )
            AsyncImage(
                model = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("media_featured_backdrop_${backdropCard.key.hashCode()}")
            )
        }

        // Sinematik degrade katmanları (Sol karartma metinlerin net okunması için, alt karartma satır geçişi için)
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF070B12).copy(alpha = 0.95f),
                            Color(0xFF070B12).copy(alpha = 0.82f),
                            Color(0xFF070B12).copy(alpha = 0.40f),
                            Color.Transparent,
                        ),
                        startX = 0f,
                        endX = 1400f
                    )
                )
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF070B12).copy(alpha = 0.50f),
                            Color(0xFF070B12).copy(alpha = 0.95f),
                        )
                    )
                )
        )

        // Sol İçerik Bilgileri ve Eylemler
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isTv) 0.70f else 0.88f)
                .fillMaxHeight()
                .align(Alignment.CenterStart)
                .padding(
                    horizontal = if (isTv) 28.dp else 16.dp,
                    vertical = if (isTv) 20.dp else 12.dp
                ),
            verticalArrangement = Arrangement.Center
        ) {
            // Sağlayıcı ve "ÖNE ÇIKAN" etiketi
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF00B0FF).copy(alpha = 0.18f))
                        .border(1.dp, Color(0xFF00B0FF).copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.media_featured_badge),
                        color = Color(0xFF70D7FF),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                }

                Text(
                    text = card.source,
                    color = Color(0xFFB5C9DF),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(8.dp))

            // Logo varsa Logo görseli, yoksa şık Başlık
            if (card.logoUrl != null) {
                AsyncImage(
                    model = logo,
                    contentDescription = card.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .widthIn(max = if (isTv) 320.dp else 220.dp)
                        .height(if (isTv) 58.dp else 44.dp)
                )
            } else {
                Text(
                    text = card.title,
                    color = Color.White,
                    fontSize = if (isTv) 31.sp else 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = if (isTv) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("media_featured_title")
                )
            }

            val metadata = listOfNotNull(
                card.year,
                card.quality,
                card.durationMinutes?.takeIf { it > 0 }?.let { stringResource(R.string.media_duration_minutes, it) },
                when (card.kind) {
                    CloudMediaKind.SERIES -> stringResource(R.string.media_kind_series)
                    CloudMediaKind.LIVE -> stringResource(R.string.home_live_tv)
                    CloudMediaKind.MOVIE -> stringResource(R.string.media_kind_movie)
                },
            ).joinToString("  •  ")

            Spacer(Modifier.height(8.dp))

            // Rozetler Satırı: IMDb Puanı + Yıl/Süre/Tür
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                mediaPreviewRatingColor(card.rating)?.let { color ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .testTag("media_featured_rating")
                            .clip(RoundedCornerShape(5.dp))
                            .background(color)
                            .padding(horizontal = 7.dp, vertical = 2.5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = card.rating ?: "",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = metadata,
                    color = Color(0xFFD3E0EF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("media_featured_metadata")
                )
            }

            // Tür Etiketleri (Tags)
            if (card.tags.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = card.tags.take(4).joinToString(" • "),
                    color = Color(0xFF86A5C3),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Özet (Plot)
            if (plot.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = plot,
                    color = Color(0xFFBACADB),
                    fontSize = if (isTv) 12.5.sp else 11.5.sp,
                    lineHeight = if (isTv) 17.sp else 15.sp,
                    maxLines = if (isTv) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).testTag("media_featured_plot")
                )
            }

            // Oyuncular
            val cast = card.actors.take(3).joinToString(", ")
            if (cast.isNotBlank() && isTv) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = stringResource(R.string.media_cast_label, cast),
                    color = Color(0xFF7E97B1),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("media_featured_cast")
                )
            }

            Spacer(Modifier.height(14.dp))

            // Aksiyon Butonu ("Oynat" / "Ayrıntılar")
            val actionModifier = Modifier
                .trackTvQuickNavigationFocus()
                .focusRequester(contentFocusRequester)
                .then(if (restoreFocusRequester != null) Modifier.focusRequester(restoreFocusRequester) else Modifier)
                .onFocusChanged { onPreviewFocused(it.isFocused) }
                .onGloballyPositioned { actionCoordinates ->
                    previewCoordinates.value?.takeIf { it.isAttached }?.let { preview ->
                        onActionOffsetInPreview(preview.localPositionOf(actionCoordinates, Offset.Zero).y)
                    }
                }
                .focusProperties {
                    up = topBarFocusRequester
                    down = firstRowFocusRequester
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                        Key.DirectionRight -> {
                            next()
                            true
                        }
                        Key.DirectionLeft -> {
                            if (previous()) true else runCatching { navFocusRequester.requestFocus() }.getOrDefault(false)
                        }
                        else -> false
                    }
                }
                .testTag("media_featured_action")

            val isPlayAction = card.source == "IPTV" && card.kind == CloudMediaKind.MOVIE
            val actionLabel = if (isPlayAction) {
                stringResource(R.string.media_play)
            } else {
                stringResource(R.string.media_details)
            }
            val actionIconRes = if (isPlayAction) R.drawable.ic_play_arrow else R.drawable.ic_info

            if (isTv) {
                TvSurface(
                    onClick = handleActionClick,
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.White,
                        focusedContainerColor = Color(0xFF00E5FF)
                    ),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                    modifier = actionModifier.onDpadClick(handleActionClick)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = actionIconRes),
                            contentDescription = null,
                            tint = Color(0xFF060B12),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = actionLabel,
                            color = Color(0xFF060B12),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.5.sp
                        )
                    }
                }
            } else {
                Box(
                    modifier = actionModifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .clickable(onClick = handleActionClick)
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(id = actionIconRes),
                            contentDescription = null,
                            tint = Color(0xFF060B12),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = actionLabel,
                            color = Color(0xFF060B12),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // Sağ Altta Sayfa Navigasyon Göstergesi (‹ 1 / 5 ›)
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_chevron_left),
                contentDescription = stringResource(R.string.media_previous),
                tint = Color.White,
                modifier = Modifier
                    .focusProperties { canFocus = !isTv }
                    .clickable { previous() }
                    .padding(horizontal = 6.dp)
                    .size(16.dp)
                    .testTag("media_featured_previous")
            )
            Text(
                text = "${currentIndex + 1} / ${cards.size}",
                color = Color(0xFFE0EBF7),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("media_featured_position")
            )
            Icon(
                painter = painterResource(id = R.drawable.ic_chevron_right),
                contentDescription = stringResource(R.string.media_next),
                tint = Color.White,
                modifier = Modifier
                    .focusProperties { canFocus = !isTv }
                    .clickable { next() }
                    .padding(horizontal = 6.dp)
                    .size(16.dp)
                    .testTag("media_featured_next")
            )
        }
    }
}
