package com.example.emirtv.ui.components

import com.example.emirtv.ui.theme.EmirFocusBorder
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.util.TimeUtils

const val TV_SEEK_BAR_TAG = "vod_seek_bar"
private const val TV_SEEK_STEP_MS = 10_000L

/**
 * Kumanda için zaman çubuğu.
 * Sol/Sağ 10 sn sarar; Yukarı/Aşağı tüketilmez, böylece odak düğmelere geçer.
 * Material Slider bazı sürümlerde Yukarı/Aşağı tuşlarını da değer değişimi olarak
 * işlediği için TV'de kullanılmaz.
 */
@Composable
fun TvSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekBy: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
    onCenterClick: (() -> Unit)? = null,
    showTimeBubble: Boolean = true,
) {
    var isFocused by remember { mutableStateOf(false) }
    val enabled = durationMs > 0L
    val fraction = if (enabled) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val seekBarCd = stringResource(R.string.osd_seek_bar_cd)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .testTag(TV_SEEK_BAR_TAG)
            .semantics {
                contentDescription = seekBarCd
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            }
            .onPreviewKeyEvent { event ->
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (event.type == KeyEventType.KeyDown) onSeekBy(-TV_SEEK_STEP_MS)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (event.type == KeyEventType.KeyDown) onSeekBy(TV_SEEK_STEP_MS)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        val centerAction = onCenterClick ?: return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            centerAction()
                        }
                        true
                    }
                    else -> false
                }
            }
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .focusable(enabled),
        contentAlignment = Alignment.CenterStart,
    ) {
        val width = maxWidth
        val trackHeight = if (isFocused) 8.dp else 4.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.25f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .background(Brush.horizontalGradient(listOf(Color(0xFF2979FF), Color(0xFF00E5FF))))
            )
        }

        val thumbSize = if (isFocused) 20.dp else 12.dp
        Box(
            modifier = Modifier
                .offset(x = (width * fraction - thumbSize / 2).coerceIn(0.dp, (width - thumbSize).coerceAtLeast(0.dp)))
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White)
                .then(if (isFocused) Modifier.border(3.dp, EmirFocusBorder, CircleShape) else Modifier)
        )

        if (showTimeBubble && isFocused && enabled) {
            val bubbleWidth = 84.dp
            Text(
                text = TimeUtils.formatDuration(positionMs.coerceIn(0L, durationMs)),
                color = Color(0xFF0D1520),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .offset(
                        x = (width * fraction - bubbleWidth / 2).coerceIn(0.dp, (width - bubbleWidth).coerceAtLeast(0.dp)),
                        y = (-26).dp,
                    )
                    .width(bubbleWidth)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF00E5FF))
                    .padding(vertical = 3.dp)
            )
        }
    }
}
