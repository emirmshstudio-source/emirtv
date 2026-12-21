package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

private data class PlaylistActionItem(
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val tag: String,
    val onClick: () -> Unit,
)

@Composable
internal fun IptvPlaylistActionsDialog(
    isTv: Boolean,
    playlist: PlaylistEntity,
    isActive: Boolean,
    onRefresh: (() -> Unit)?,
    onEdit: () -> Unit,
    onPluginSettings: (() -> Unit)?,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val closeFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }

    val refreshLabel = stringResource(R.string.settings_action_refresh)
    val editLabel = stringResource(R.string.settings_action_edit)
    val settingsLabel = stringResource(R.string.settings_action_settings)
    val deleteLabel = stringResource(R.string.settings_action_delete)

    val actions = buildList {
        if (isActive && onRefresh != null) {
            add(
                PlaylistActionItem(
                    label = refreshLabel,
                    icon = Icons.Default.Refresh,
                    color = Color(0xFF00E5FF),
                    tag = "iptv_action_refresh",
                    onClick = {
                        onDismiss()
                        onRefresh()
                    },
                )
            )
        }
        add(
            PlaylistActionItem(
                label = editLabel,
                icon = Icons.Default.Edit,
                color = Color.White,
                tag = "iptv_action_edit",
                onClick = {
                    onDismiss()
                    onEdit()
                },
            )
        )
        if (onPluginSettings != null) {
            add(
                PlaylistActionItem(
                    label = settingsLabel,
                    icon = Icons.Default.Settings,
                    color = Color.White,
                    tag = "iptv_action_settings",
                    onClick = {
                        onDismiss()
                        onPluginSettings()
                    },
                )
            )
        }
        add(
            PlaylistActionItem(
                label = deleteLabel,
                icon = Icons.Default.Delete,
                color = Color(0xFFFF6B6B),
                tag = "iptv_action_delete",
                onClick = {
                    onDismiss()
                    onDelete()
                },
            )
        )
    }

    PluginSectionWindow(
        isTv = isTv,
        title = playlist.name,
        closeFocus = closeFocus,
        initialFocus = firstActionFocus,
        onClose = onDismiss,
        tag = "iptv_playlist_actions_window",
        compact = true,
        compactMaxWidth = if (isTv) 400.dp else 340.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            actions.forEachIndexed { index, item ->
                val itemModifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (index == 0) {
                            Modifier
                                .focusRequester(firstActionFocus)
                                .focusProperties { up = closeFocus }
                        } else {
                            Modifier
                        }
                    )
                    .testTag(item.tag)
                PlaylistActionMenuRow(
                    isTv = isTv,
                    item = item,
                    modifier = itemModifier,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaylistActionMenuRow(
    isTv: Boolean,
    item: PlaylistActionItem,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val content: @Composable (Boolean) -> Unit = { focused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = if (focused && item.color == Color.White) Color.White else item.color,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = item.label,
                color = if (focused && item.color != Color(0xFFFF6B6B)) Color.White else item.color,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }

    if (isTv) {
        var focused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = item.onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF131D2B),
                focusedContainerColor = Color(0xFF1E3652),
            ),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
            modifier = modifier
                .onFocusChanged { focused = it.isFocused }
                .onDpadClick(item.onClick)
                .border(
                    BorderStroke(
                        if (focused) 2.dp else 1.dp,
                        if (focused) EmirFocusBorder else Color(0xFF223146),
                    ),
                    shape,
                ),
        ) {
            content(focused)
        }
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(Color(0xFF131D2B))
                .border(1.dp, Color(0xFF223146), shape)
                .clickable(onClick = item.onClick),
        ) {
            content(false)
        }
    }
}
