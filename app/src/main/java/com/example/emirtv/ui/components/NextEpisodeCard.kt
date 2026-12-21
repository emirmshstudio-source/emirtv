package com.example.emirtv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.R
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.model.Episode
import com.example.emirtv.ui.theme.EmirCardSurfaceFocused
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirFocusBlue
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.ui.theme.EmirSurfaceDark
import com.example.emirtv.util.requestInitialFocus
import com.example.emirtv.util.onDpadClick
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * Yüzen "Sonraki Bölüm" Kartı.
 * Bölümün bitimine 45 saniye kala sağ alt köşede belirir.
 * Doğrudan kumanda ve dokunma desteğine sahiptir.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NextEpisodeCard(
    episode: Episode,
    isVisible: Boolean,
    isTv: Boolean,
    onPlayNext: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    remainingSeconds: Int? = null,
    autoRequestFocus: Boolean = true,
    onFocusInCardChanged: ((Boolean) -> Unit)? = null,
) {
    val playFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isVisible) {
        if (!isVisible) onFocusInCardChanged?.invoke(false)
    }

    DisposableEffect(Unit) {
        onDispose { onFocusInCardChanged?.invoke(false) }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
        modifier = modifier
    ) {
        val cardShape = RoundedCornerShape(14.dp)

        Box(
            modifier = Modifier
                .widthIn(min = 260.dp, max = 340.dp)
                .shadow(16.dp, cardShape)
                .clip(cardShape)
                .background(EmirSurfaceDark.copy(alpha = 0.95f))
                .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)), cardShape)
                .then(
                    if (isTv) Modifier
                        .onFocusChanged { onFocusInCardChanged?.invoke(it.hasFocus) }
                        .focusGroup()
                    else Modifier
                )
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Üst Kısım: Rozet + Başlık + Kapat [X] Butonu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFFFF9800), Color(0xFFFF6D00))
                                    )
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.osd_next_episode_badge),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isTv) 11.sp else 9.5.sp
                            )
                        }

                        Text(
                            text = "S${episode.seasonNum}E${episode.episodeNum}",
                            color = EmirCyan,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (isTv) 13.sp else 11.sp
                        )
                    }

                    // Kapat [✕] Butonu
                    if (isTv) {
                        var isCloseFocused by remember { mutableStateOf(false) }
                        TvSurface(
                            onClick = onDismiss,
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.White.copy(alpha = 0.12f),
                                focusedContainerColor = Color.White.copy(alpha = 0.35f)
                            ),
                            shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
                            modifier = Modifier
                                .testTag("next_episode_close_button")
                                .size(26.dp)
                                .onFocusChanged { isCloseFocused = it.isFocused }
                                .onDpadClick { onDismiss() }
                                .border(
                                    BorderStroke(
                                        width = if (isCloseFocused) 2.dp else 1.dp,
                                        color = if (isCloseFocused) EmirFocusBorder else Color.Transparent
                                    ),
                                    CircleShape
                                )
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.osd_close),
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .testTag("next_episode_close_button")
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.osd_close),
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                // Bölüm Başlığı
                Text(
                    text = episode.title.ifBlank { stringResource(R.string.details_episode_numbered, episode.episodeNum) },
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (isTv) 14.sp else 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Eylem Butonu: [Şimdi Oynat ▶|]
                if (isTv) {
                    var isPlayFocused by remember { mutableStateOf(false) }
                    LaunchedEffect(autoRequestFocus) {
                        if (autoRequestFocus) {
                            delay(80.milliseconds)
                            runCatching { playFocusRequester.requestFocus() }
                        }
                    }
                    TvSurface(
                        onClick = onPlayNext,
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = EmirFocusBlue,
                            focusedContainerColor = Color(0xFF00B0FF)
                        ),
                        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                        modifier = Modifier
                            .testTag("next_episode_play_button")
                            .fillMaxWidth()
                            .focusRequester(playFocusRequester)
                            .onFocusChanged { isPlayFocused = it.isFocused }
                            .onDpadClick { onPlayNext() }
                            .border(
                                BorderStroke(
                                    width = if (isPlayFocused) 2.dp else 1.dp,
                                    color = if (isPlayFocused) EmirFocusBorder else Color.Transparent
                                ),
                                RoundedCornerShape(8.dp)
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val buttonLabel = if (remainingSeconds != null && remainingSeconds > 0) {
                                stringResource(R.string.osd_play_now_countdown, remainingSeconds)
                            } else {
                                stringResource(R.string.osd_play_now)
                            }
                            Text(
                                text = buttonLabel,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                painter = painterResource(id = R.drawable.ic_skip_next),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF0072FF), Color(0xFF00C6FF))
                                )
                            )
                            .clickable { onPlayNext() },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val buttonLabel = if (remainingSeconds != null && remainingSeconds > 0) {
                            stringResource(R.string.osd_play_now_countdown, remainingSeconds)
                        } else {
                            stringResource(R.string.osd_play_now)
                        }
                        Text(
                            text = buttonLabel,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            painter = painterResource(id = R.drawable.ic_skip_next),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
