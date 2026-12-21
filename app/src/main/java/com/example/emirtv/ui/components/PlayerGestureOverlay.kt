package com.example.emirtv.ui.components

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.ui.res.painterResource
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.ui.theme.EmirCyan
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Mobil Dokunmatik Kontroller & Ekran Kilidi Katmanı:
 * - Sol dikey kaydırma: Ekran Parlaklığı (0% - 100%)
 * - Sağ dikey kaydırma: Medya Sesi (0% - 100%)
 * - Çift dokunuş: İleri (+10s) / Geri (-10s) Sarma
 * - Tek dokunuş: OSD Bilgi Çubuğunu açma / kapama
 * - Ekran Dokunma Kilidi: Kilitliyken tüm kontrolleri gizler, kazara dokunmaları engeller, sadece kilit açma butonunu sunar.
 */
@Composable
fun PlayerGestureOverlay(
    isTv: Boolean,
    onSingleTap: () -> Unit,
    onDoubleTapSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onNextChannel: (() -> Unit)? = null,
    onPreviousChannel: (() -> Unit)? = null,
    isVod: Boolean = false,
    isSeekingActive: Boolean = false
) {
    if (isTv) return

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var gestureHudVisible by remember { mutableStateOf(false) }
    var gestureHudIconResId by remember { mutableStateOf<Int?>(R.drawable.ic_brightness) }
    var gestureHudText by remember { mutableStateOf("") }
    var gestureHudProgress by remember { mutableFloatStateOf(0.5f) }
    var hideHudJob by remember { mutableStateOf<Job?>(null) }

    fun getInitialBrightness(): Float {
        val win = activity?.window ?: return 0.5f
        val lp = win.attributes
        return if (lp.screenBrightness >= 0f) {
            lp.screenBrightness
        } else {
            try {
                android.provider.Settings.System.getInt(
                    context.contentResolver,
                    android.provider.Settings.System.SCREEN_BRIGHTNESS,
                    128
                ) / 255f
            } catch (_: Exception) {
                0.5f
            }
        }
    }

    fun applyBrightness(newVal: Float) {
        val clamped = newVal.coerceIn(0.02f, 1.0f)
        activity?.window?.let { win ->
            val lp = win.attributes
            lp.screenBrightness = clamped
            win.attributes = lp
        }
        val pct = (clamped * 100).roundToInt()
        gestureHudIconResId = R.drawable.ic_brightness
        gestureHudText = AppStrings.get(context, R.string.player_gesture_brightness, pct)
        gestureHudProgress = clamped
        gestureHudVisible = true

        hideHudJob?.cancel()
        hideHudJob = coroutineScope.launch {
            delay(1200)
            gestureHudVisible = false
        }
    }

    fun applyVolume(fraction: Float, startVol: Int) {
        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val deltaSteps = (fraction * maxVol).roundToInt()
        val target = (startVol + deltaSteps).coerceIn(0, maxVol)
        audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)

        val pct = ((target.toFloat() / maxVol.coerceAtLeast(1)) * 100).roundToInt()
        gestureHudIconResId = R.drawable.ic_volume_up
        gestureHudText = if (target == 0) {
            AppStrings.get(context, R.string.player_gesture_muted)
        } else {
            AppStrings.get(context, R.string.player_gesture_volume, pct)
        }
        gestureHudProgress = target.toFloat() / maxVol.coerceAtLeast(1)
        gestureHudVisible = true

        hideHudJob?.cancel()
        hideHudJob = coroutineScope.launch {
            delay(1200)
            gestureHudVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(isVod, isSeekingActive) {
                        var lastTapTime = 0L
                        var lastTapPosition = androidx.compose.ui.geometry.Offset.Zero
                        var singleTapJob: Job? = null

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            val downPos = down.position
                            val isLeft = downPos.x < (size.width / 2f)

                            var isDragging = false
                            var totalDragY = 0f
                            var totalDragX = 0f
                            val startBrightness = getInitialBrightness()
                            val startVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    break
                                }

                                val dy = change.position.y - downPos.y
                                val dx = change.position.x - downPos.x
                                totalDragY = -dy // Yukarı kaydırma pozitif
                                totalDragX = dx

                                val dist = (change.position - downPos).getDistance()
                                if (!isDragging && dist > viewConfiguration.touchSlop) {
                                    isDragging = true
                                }

                                if (isDragging) {
                                    change.consume()
                                    if (abs(totalDragY) > abs(totalDragX)) {
                                        val dragFraction = totalDragY / (size.height * 0.70f)
                                        if (isLeft) {
                                            applyBrightness(startBrightness + dragFraction)
                                        } else {
                                            applyVolume(dragFraction, startVolume)
                                        }
                                    }
                                }
                            }

                            if (!isDragging) {
                                val elapsed = System.currentTimeMillis() - downTime
                                if (elapsed < 350L) {
                                    val currentTime = System.currentTimeMillis()
                                    val isRightSide = downPos.x > (size.width / 2f)

                                    if (isSeekingActive) {
                                        singleTapJob?.cancel()
                                        val delta = if (isRightSide) +10_000L else -10_000L
                                        onDoubleTapSeek(delta)
                                        lastTapTime = currentTime
                                        lastTapPosition = downPos
                                    } else {
                                        val timeSinceLastTap = currentTime - lastTapTime
                                        val distSinceLastTap = (downPos - lastTapPosition).getDistance()
                                        val isDoubleTap = timeSinceLastTap < 350L && distSinceLastTap < 200f

                                        if (isDoubleTap) {
                                            singleTapJob?.cancel()
                                            val delta = if (isRightSide) +10_000L else -10_000L
                                            onDoubleTapSeek(delta)
                                            lastTapTime = currentTime
                                            lastTapPosition = downPos
                                        } else {
                                            lastTapTime = currentTime
                                            lastTapPosition = downPos
                                            singleTapJob?.cancel()
                                            singleTapJob = coroutineScope.launch {
                                                delay(280)
                                                if (!isSeekingActive) {
                                                    onSingleTap()
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Sürükleme bitti
                                if (!isVod && abs(totalDragX) > abs(totalDragY) && abs(totalDragX) > 90f) {
                                    if (totalDragX > 90f) onPreviousChannel?.invoke()
                                    else onNextChannel?.invoke()
                                }
                            }
                        }
                    }
    ) {
        // Parlaklık / Ses Değişim HUD Bildirimi (Merkezde şık cam kapsül)
        AnimatedVisibility(
            visible = gestureHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0F172A).copy(alpha = 0.90f))
                    .border(1.5.dp, Color(0xFF38BDF8).copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (gestureHudIconResId != null) {
                            Icon(
                                painter = painterResource(id = gestureHudIconResId!!),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = Color.White
                            )
                        }
                        Text(
                            text = gestureHudText,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    LinearProgressIndicator(
                        progress = { gestureHudProgress },
                        modifier = Modifier
                            .width(130.dp)
                            .height(6.dp)
                            .clip(CircleShape),
                        color = EmirCyan,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
