package com.example.emirtv.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.util.TimeUtils

@Composable
fun VodProgressBar(
    currentPositionMs: Long,
    durationMs: Long,
    isTv: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onSeekBy: ((Long) -> Unit)? = null,
    seekBarModifier: Modifier = Modifier,
    onSeekFocused: (() -> Unit)? = null,
    onTogglePlayPause: (() -> Unit)? = null,
    showTvTimeBubble: Boolean = false,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }

    val actualProgress = if (durationMs > 0L) {
        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    LaunchedEffect(actualProgress) {
        if (!isDragging) {
            dragProgress = actualProgress
        }
    }

    val displayProgress = if (durationMs <= 0L) 0f else if (isDragging) dragProgress else actualProgress

    val displayMs = if (durationMs <= 0L) 0L else if (isDragging) {
        (dragProgress * durationMs).toLong().coerceIn(0L, durationMs)
    } else {
        currentPositionMs.coerceIn(0L, durationMs)
    }

    val currentTimeStr = TimeUtils.formatDuration(displayMs)
    val totalTimeStr = TimeUtils.formatDuration(durationMs)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = currentTimeStr,
            color = Color(0xFF00E5FF),
            fontWeight = FontWeight.Bold,
            fontSize = if (isTv) 14.sp else 12.sp
        )

        Spacer(modifier = Modifier.width(12.dp))

        if (isTv) {
            TvSeekBar(
                positionMs = currentPositionMs,
                durationMs = durationMs,
                onSeekBy = { delta ->
                    onSeekBy?.invoke(delta)
                        ?: onSeekTo((currentPositionMs + delta).coerceIn(0L, durationMs))
                },
                onFocused = onSeekFocused,
                onCenterClick = onTogglePlayPause,
                showTimeBubble = showTvTimeBubble,
                modifier = Modifier.weight(1f).then(seekBarModifier),
            )
        } else Slider(
            value = displayProgress,
            onValueChange = { newValue ->
                isDragging = true
                dragProgress = newValue
            },
            onValueChangeFinished = {
                if (isDragging && durationMs > 0L) {
                    val targetMs = (dragProgress * durationMs).toLong().coerceIn(0L, durationMs)
                    onSeekTo(targetMs)
                    isDragging = false
                }
            },
            enabled = durationMs > 0L,
            modifier = Modifier
                .weight(1f)
                .systemGestureExclusion(),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color(0xFF00E5FF),
                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
            )
        )

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = totalTimeStr,
            color = Color.LightGray,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (isTv) 14.sp else 12.sp
        )
    }
}
