package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.data.DemoPlaylistConfig
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PassiveDemoPlaylistCard(
    isTv: Boolean,
    onSelect: () -> Unit,
    leftMenuFocusRequester: FocusRequester?,
    selectButtonFocusRequester: FocusRequester? = null,
) {
    val selectModifier = Modifier
        .testTag("iptv_demo_select_button")
        .then(if (selectButtonFocusRequester != null) Modifier.focusRequester(selectButtonFocusRequester) else Modifier)

    if (!isTv) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF131A26))
                .border(BorderStroke(1.dp, Color(0xFF223044)), RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
                .testTag("iptv_demo_passive_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CompactSourceDetails(
                    title = DemoPlaylistConfig.NAME,
                    summary = stringResource(R.string.settings_iptv_demo_summary_phone),
                    modifier = Modifier.weight(1f),
                    titleLabel = stringResource(R.string.settings_status_inactive),
                    titleLabelColor = Color(0xFF94A3B8),
                )
                TvActionBtn(
                    isTv = false,
                    text = stringResource(R.string.settings_action_select),
                    icon = Icons.Default.Check,
                    onClick = onSelect,
                    leftMenuFocusRequester = null,
                    modifier = selectModifier,
                )
            }
        }
        return
    }

    var isFocused by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("iptv_demo_passive_card")
    ) {
        TvSurface(
            onClick = onSelect,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF131A26),
                focusedContainerColor = Color(0xFF18283D),
            ),
            shape = ClickableSurfaceDefaults.shape(cardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.005f),
            modifier = selectModifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .onFocusChanged { isFocused = it.isFocused }
                .focusProperties {
                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                }
                .onDpadClick(onSelect)
                .border(
                    BorderStroke(
                        if (isFocused) 2.dp else 1.dp,
                        if (isFocused) EmirFocusBorder else Color(0xFF223044),
                    ),
                    cardShape,
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF64748B))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = DemoPlaylistConfig.NAME,
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF64748B).copy(alpha = 0.22f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_status_inactive),
                                color = Color(0xFFCBD5E1),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.settings_iptv_demo_summary_tv),
                        color = Color(0xFF8396AE),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isFocused) {
                    Text(
                        text = stringResource(R.string.settings_hint_ok_activate),
                        color = Color(0xFF38D9F0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
