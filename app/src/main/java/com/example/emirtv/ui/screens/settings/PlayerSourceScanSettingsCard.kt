package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun BackgroundSourceScanSettingCard(
    isTv: Boolean,
    phoneLandscape: Boolean,
    enabled: Boolean,
    focusRequester: FocusRequester,
    upFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(12.dp)
    val activeAccent = Color(0xFF00E676)
    val inactiveAccent = Color(0xFF8FA2BC)
    val selectedBorderColor = activeAccent.copy(alpha = 0.45f)
    val selectedBgColor = Color(0xFF12212D)

    @Composable
    fun CardInner() {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (phoneLandscape) 12.dp else 14.dp,
                    vertical = if (phoneLandscape) 10.dp else 12.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_player_bg_scan_title),
                    color = Color.White,
                    fontSize = if (isTv) 14.5.sp else 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.settings_player_bg_scan_desc),
                    color = Color(0xFF90A3BF),
                    fontSize = if (isTv) 12.sp else 11.5.sp,
                    lineHeight = 16.sp,
                    maxLines = if (phoneLandscape) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background((if (enabled) activeAccent else inactiveAccent).copy(alpha = 0.16f))
                    .border(
                        1.dp,
                        (if (enabled) activeAccent else inactiveAccent).copy(alpha = 0.45f),
                        RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(if (enabled) R.string.settings_state_on else R.string.settings_state_off),
                    color = if (enabled) activeAccent else Color(0xFFCBD6E6),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (phoneLandscape) 6.dp else 8.dp),
    ) {
        if (isTv) {
            var isFocused by remember { mutableStateOf(false) }
            val borderColor = when {
                isFocused -> EmirFocusBorder
                enabled -> selectedBorderColor
                else -> Color(0xFF26354A)
            }
            TvSurface(
                onClick = onToggle,
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (enabled) selectedBgColor else Color(0xFF131A26),
                    focusedContainerColor = Color(0xFF1C2D44),
                ),
                shape = ClickableSurfaceDefaults.shape(cardShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .focusProperties {
                        if (upFocusRequester != null) up = upFocusRequester
                        if (leftFocusRequester != null) left = leftFocusRequester
                    }
                    .onFocusChanged { isFocused = it.isFocused }
                    .onDpadClick(onToggle)
                    .border(BorderStroke(if (isFocused) 2.dp else 1.dp, borderColor), cardShape)
                    .semantics { selected = enabled }
                    .testTag("settings_background_source_scan"),
            ) {
                CardInner()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(if (enabled) selectedBgColor else Color(0xFF131A26))
                    .border(
                        if (enabled) 1.2.dp else 1.dp,
                        if (enabled) selectedBorderColor else Color(0xFF26354A),
                        cardShape,
                    )
                    .clickable(onClick = onToggle)
                    .semantics { selected = enabled }
                    .testTag("settings_background_source_scan"),
            ) {
                CardInner()
            }
        }

        // İzleme akıcılığını korumak için kalite denetiminin neden arka planda yapılmadığını açıklar.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0E1624))
                .border(1.dp, Color(0xFF1E2D42), RoundedCornerShape(10.dp))
                .padding(
                    horizontal = if (phoneLandscape) 10.dp else 12.dp,
                    vertical = if (phoneLandscape) 7.dp else 9.dp,
                )
                .testTag("settings_background_source_scan_note"),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = Color(0xFF00D7EF),
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(15.dp),
            )
            Text(
                text = stringResource(R.string.settings_player_bg_scan_note),
                color = Color(0xFF9EB0C8),
                fontSize = if (isTv) 11.5.sp else 11.sp,
                lineHeight = if (isTv) 16.sp else 15.sp,
            )
        }
    }
}
