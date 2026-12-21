package com.example.emirtv.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaType
import com.example.emirtv.ui.components.FieldLineIcon
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

internal enum class MediaSearchFilter(@get:StringRes val labelResId: Int, val type: CloudMediaType?) {
    ALL(R.string.search_filter_all, null),
    MOVIES(R.string.search_filter_movies, CloudMediaType.MOVIE),
    SERIES(R.string.search_filter_series, CloudMediaType.SERIES),
    ANIME(R.string.search_filter_anime, CloudMediaType.ANIME),
    CARTOON(R.string.search_filter_cartoon, CloudMediaType.CARTOON),
    ASIAN_DRAMA(R.string.search_filter_asian_drama, CloudMediaType.ASIAN_DRAMA),
    DOCUMENTARY(R.string.search_filter_documentary, CloudMediaType.DOCUMENTARY),
    LIVE(R.string.search_filter_live, CloudMediaType.LIVE),
    TORRENT(R.string.search_filter_torrent, CloudMediaType.TORRENT),
    OTHER(R.string.search_filter_other, CloudMediaType.OTHER);

    fun matches(item: CloudMediaItem): Boolean = type == null || item.contentType == type
}

/** Shared dark-slate + cyan-border focus treatment for search actions and filter capsules. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun MediaSearchAction(
    isTv: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    lineIcon: String? = null,
    selected: Boolean = false,
    primary: Boolean = false,
    iconOnly: Boolean = false,
    alignStart: Boolean = false,
    compact: Boolean = false,
    quiet: Boolean = false,
    trailingIcon: ImageVector? = null,
    enabled: Boolean = true,
    minHeight: Dp? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val resolvedMinHeight = minHeight ?: if (compact && !iconOnly) 34.dp else 42.dp
    val resolvedMinWidth = if (compact && !iconOnly) 36.dp else if (!iconOnly && lineIcon == null && icon == null) 68.dp else 42.dp
    val shape = RoundedCornerShape(if (compact) 50.dp else 11.dp)
    val container = when {
        !enabled -> Color(0xFF151D29)
        focused && (primary || selected) -> Color(0xFF194557)
        focused -> Color(0xFF152538)
        primary || selected -> Color(0xFF133644)
        quiet -> Color(0xFF101925)
        else -> Color(0xFF121E2C)
    }
    val content = when {
        !enabled -> Color(0xFF65748A)
        focused -> Color.White
        primary -> Color(0xFFC7F6FC)
        selected -> Color(0xFF87E8F3)
        quiet -> Color(0xFFACBACB)
        else -> Color(0xFFD5E1EE)
    }
    val borderColor = when {
        !enabled -> Color(0xFF1D2838)
        focused -> EmirFocusBorder
        primary || selected -> Color(0xFF2E748B)
        else -> Color(0xFF243448)
    }
    val decorated = modifier
        .defaultMinSize(
            minWidth = resolvedMinWidth,
            minHeight = resolvedMinHeight,
        )
        .onFocusChanged { focused = it.isFocused }
        .semantics {
            this.selected = selected
            if (iconOnly) contentDescription = label
        }
        .border(BorderStroke(if (focused) 2.dp else 1.dp, borderColor), shape)
    val horizontalPad = when {
        iconOnly -> 10.dp
        compact -> 12.dp
        lineIcon == null && icon == null -> 20.dp
        else -> 14.dp
    }
    val body: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .defaultMinSize(minWidth = resolvedMinWidth, minHeight = resolvedMinHeight)
                .then(if (alignStart) Modifier.fillMaxWidth() else Modifier)
                .padding(
                    horizontal = horizontalPad,
                    vertical = if (compact) 6.dp else 8.dp,
                ),
            horizontalArrangement = if (alignStart) Arrangement.Start else Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lineIcon != null) {
                FieldLineIcon(lineIcon, content, Modifier.size(if (compact) 14.dp else 16.dp))
                if (!iconOnly) Spacer(Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(if (compact) 15.dp else 18.dp))
                if (!iconOnly) Spacer(Modifier.width(8.dp))
            }
            if (!iconOnly) Text(
                label,
                color = content,
                fontSize = if (isTv && !compact) 14.sp else 12.5.sp,
                fontWeight = if (primary || selected || focused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (alignStart) Modifier.weight(1f) else Modifier,
            )
            if (trailingIcon != null) {
                Spacer(Modifier.width(6.dp))
                Icon(trailingIcon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
            }
        }
    }
    if (isTv) {
        TvSurface(
            onClick = onClick,
            enabled = enabled,
            colors = ClickableSurfaceDefaults.colors(containerColor = container, focusedContainerColor = container),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = if (enabled) decorated.onDpadClick(onClick) else decorated,
        ) { body() }
    } else {
        Row(
            modifier = decorated.clip(shape).background(container).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (alignStart) Arrangement.Start else Arrangement.Center,
        ) { body() }
    }
}
