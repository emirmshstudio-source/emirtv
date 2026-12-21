package com.example.emirtv.ui.components

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import coil.compose.AsyncImage
import com.example.emirtv.R
import com.example.emirtv.model.Channel

import com.example.emirtv.ui.theme.EmirCardSurface
import com.example.emirtv.ui.theme.EmirCardSurfaceFocused
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirFocusBlue
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.ui.theme.EmirFocusGlow
import com.example.emirtv.ui.theme.EmirSurfaceDark
import com.example.emirtv.ui.theme.EmirTextSecondary
import com.example.emirtv.util.onDpadClick

/**
 * Odak animasyonlu ve zengin detaylı TV / Mobil kanal kartı.
 * - Sol: Kanal Numarası & Logo
 * - Orta: Kanal Adı & Kategori / Yayın formatı
 * - Sağ: Oynatılıyor Rozeti (Canlı Yayın indikatörü)
 * - Odak: Parlak kenarlık, dış parıltı (glow) ve büyüme animasyonu.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AdaptiveChannelCard(
    channel: Channel,
    channelNumber: Int,
    isTv: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false
) {
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }

        // Kumanda odağı, uygulamanın ortak turkuaz çerçevesini kullanır.
        val borderBrush = remember(isFocused) {
            if (isFocused) {
                SolidColor(EmirFocusBorder)
            } else {
                Brush.horizontalGradient(
                    listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.08f))
                )
            }
        }

        val containerBg = remember(isFocused, isPlaying) {
            when {
                isFocused && isPlaying -> EmirCardSurfaceFocused
                isFocused -> EmirCardSurfaceFocused.copy(alpha = 0.95f)
                isPlaying -> EmirCardSurface.copy(alpha = 0.92f)
                else -> EmirSurfaceDark.copy(alpha = 0.28f)
            }
        }

        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = containerBg,
                focusedContainerColor = containerBg
            ),
            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            modifier = modifier
                .fillMaxWidth()
                .onFocusChanged { isFocused = it.isFocused }
                .onDpadClick { onClick() }
                .border(
                    BorderStroke(if (isFocused) 2.dp else 1.dp, borderBrush),
                    RoundedCornerShape(8.dp)
                )
        ) {
            ChannelCardContent(
                channel = channel,
                channelNumber = channelNumber,
                isPlaying = isPlaying,
                isTv = true,
                isFocused = isFocused
            )
        }
    } else {
        // Mobil Cihazlar İçin Dokunmatik Kart
        val borderModifier = Modifier.border(
            BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
            RoundedCornerShape(8.dp)
        )

        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (isPlaying) EmirCardSurface else EmirSurfaceDark.copy(alpha = 0.28f))
                .then(borderModifier)
                .clickable { onClick() }
        ) {
            ChannelCardContent(
                channel = channel,
                channelNumber = channelNumber,
                isPlaying = isPlaying,
                isTv = false,
                isFocused = false
            )
        }
    }
}

@Composable
private fun ChannelCardContent(
    channel: Channel,
    channelNumber: Int,
    isPlaying: Boolean,
    isTv: Boolean,
    isFocused: Boolean
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        // Sol Kenar Dikey Aktif Şeridi (Sadece o an oynatılan kanalda görünür)
        if (isPlaying) {
            Box(
                modifier = Modifier
                    .padding(start = 3.dp)
                    .width(3.5.dp)
                    .height(if (isTv) 26.dp else 22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(EmirCyan)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 12.dp else 10.dp, vertical = if (isTv) 6.dp else 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
        // 1. Kanal Numarası Rozeti
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = if (isTv) 32.dp else 28.dp)
                .height(if (isTv) 32.dp else 28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    if (isPlaying) EmirCyan.copy(alpha = 0.25f)
                    else if (isFocused) Color.White.copy(alpha = 0.20f)
                    else Color.White.copy(alpha = 0.08f)
                )
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (channelNumber > 0) "$channelNumber" else "•",
                color = if (isPlaying) EmirCyan else Color.White,
                fontWeight = if (isFocused) FontWeight.ExtraBold else FontWeight.Bold,
                fontSize = if (channelNumber > 9999) 10.sp else if (channelNumber > 999) 11.sp else if (isTv) 13.sp else 12.sp,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.width(if (isTv) 10.dp else 8.dp))

        // 2. Kanal Logosu veya Şık Harf İkonu
        Box(
            modifier = Modifier
                .size(if (isTv) 40.dp else 34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .padding(3.dp),
            contentAlignment = Alignment.Center
        ) {
            val fallbackText = channel.name.firstOrNull()?.uppercase() ?: "TV"
            if (!channel.logoUrl.isNullOrBlank()) {
                val context = LocalContext.current
                val decodeSizePx = with(LocalDensity.current) { (if (isTv) 40.dp else 34.dp).roundToPx() }
                val logoRequest = remember(channel.logoUrl, decodeSizePx) {
                    channelLogoRequest(context, channel.logoUrl, decodeSizePx)
                }
                var logoLoaded by remember(channel.logoUrl) { mutableStateOf(false) }

                if (!logoLoaded) {
                    Text(
                        text = fallbackText,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (isTv) 16.sp else 13.sp,
                    )
                }
                AsyncImage(
                    model = logoRequest,
                    imageLoader = ChannelLogoImageLoader.get(context),
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    onLoading = { logoLoaded = false },
                    onSuccess = { logoLoaded = true },
                    onError = { logoLoaded = false },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = fallbackText,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (isTv) 16.sp else 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.width(if (isTv) 12.dp else 8.dp))

        // 3. Kanal Adı ve Varsa İkinci Satır (4K Rozeti & Canlı Yayında Rozeti)
        val is4K = channel.name.contains("4K", ignoreCase = true) || channel.name.contains("UHD", ignoreCase = true)
        val hasSecondRow = isPlaying || is4K

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = channel.name,
                color = Color.White,
                fontWeight = if (isFocused) FontWeight.ExtraBold else if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = if (isTv) 14.5.sp else 13.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (hasSecondRow) {
                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (is4K) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFFFFA000).copy(alpha = 0.25f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "4K",
                                color = Color(0xFFFFC107),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    if (isPlaying) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(EmirCyan.copy(alpha = 0.2f))
                                .padding(horizontal = 5.dp, vertical = 1.5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(EmirCyan)
                                )
                                Text(
                                    text = stringResource(R.string.osd_live_badge),
                                    color = EmirCyan,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 9.5.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

