package com.example.emirtv.ui.components

import androidx.compose.ui.graphics.SolidColor
import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.size
import com.example.emirtv.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.emirtv.ui.theme.EmirAmber
import com.example.emirtv.ui.theme.EmirCardSurface
import com.example.emirtv.ui.theme.EmirCardSurfaceFocused
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirSurfaceDark
import com.example.emirtv.util.onDpadClick

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VodPosterCard(
    title: String,
    posterUrl: String?,
    isTv: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rating: String? = null,
    year: String? = null,
    subtitle: String? = null,
    badgeText: String? = null,
    posterHeaders: Map<String, String> = emptyMap(),
    horizontalImage: Boolean = false,
    quality: String? = null,
    progress: Float? = null,
    progressText: String? = null,
    onLongClick: (() -> Unit)? = null,
    fitImage: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    // Cloudstream TV standart kart oranları (TV'de ferah 146dp / mobilde 120dp)
    val cardWidth = if (horizontalImage) {
        if (isTv) 236.dp else 192.dp
    } else {
        if (isTv) 146.dp else 122.dp
    }
    val imageRatio = if (horizontalImage) 16f / 9f else 2f / 3f
    val density = LocalDensity.current
    val imageWidth = with(density) { cardWidth.roundToPx() }
    val imageRequest = rememberMediaImageRequest(
        posterUrl, posterHeaders, imageWidth, (imageWidth / imageRatio).toInt(),
    )

    // Cloudstream TV tarzı odaklandığında belirgin yükselme/büyüme animasyonu
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.06f else 1.0f,
        animationSpec = tween(durationMillis = 180),
        label = "vodPosterScale"
    )

    // Poster odağı, uygulamanın ortak turkuaz çerçevesini kullanır.
    val borderBrush = remember(isFocused) {
        if (isFocused) {
            SolidColor(EmirFocusBorder)
        } else {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.08f)
                )
            )
        }
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .background(if (isFocused) Color(0xFF142236) else EmirSurfaceDark)
            .border(
                BorderStroke(if (isFocused) 2.5.dp else 1.dp, borderBrush),
                RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .onDpadClick(onClick = onClick, onLongClick = onLongClick)
            .focusable()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        // Afiş ve köşe rozetleri alanı
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(imageRatio)
                .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp))
                .background(EmirCardSurface),
            contentAlignment = Alignment.Center
        ) {
            if (!posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = title,
                    contentScale = if (fitImage) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (fitImage) Modifier.padding(14.dp) else Modifier)
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_video_library),
                        contentDescription = null,
                        modifier = Modifier.size(30.dp),
                        tint = Color(0xFF8E9BAE)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = title.take(12),
                        color = Color(0xFF8E9BAE),
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Cloudstream TV tarzı alt gölge geçişi (kart üstündeki alt rozetlerin okunabilirliği için)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )

            // Sağ Üstte IMDb / Puan Rozeti
            if (!rating.isNullOrBlank() && rating != "0" && rating != "0.0") {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = EmirAmber,
                            modifier = Modifier.size(10.dp)
                        )
                        Text(
                            text = rating.take(3),
                            color = EmirAmber,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Sağ Altta Kalite Rozeti (4K / HD / CAM)
            if (!quality.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF0C1826).copy(alpha = 0.9f))
                        .border(0.8.dp, Color(0xFF3B5675), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = quality.uppercase(),
                        color = Color(0xFFBFE5FF),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Sol Altta Yapım Yılı Rozeti
            if (!year.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = year,
                        color = Color(0xFFE0E6ED),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Sol Üstte Özel Rozet (örn. "3 Sezon", "Dublaj")
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF0277BD).copy(alpha = 0.90f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // İzleme İlerleme Çubuğu (Varsa)
        if (progress != null) {
            Box(Modifier.fillMaxWidth().height(3.5.dp).background(Color(0xFF263445))) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(3.5.dp)
                        .background(EmirCyan)
                )
            }
        }

        // Kart Alt Metinleri: Başlık ve Sağlayıcı / Alt Bilgi
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 8.dp)
        ) {
            Text(
                text = title,
                color = if (isFocused) Color(0xFF00E5FF) else Color.White,
                fontSize = if (isTv) 12.5.sp else 11.5.sp,
                fontWeight = if (isFocused) FontWeight.ExtraBold else FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!subtitle.isNullOrBlank() || !progressText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = if (isFocused) Color(0xFFA5E6FF) else Color(0xFF8899AB),
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    if (!progressText.isNullOrBlank()) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = progressText,
                            color = EmirCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
