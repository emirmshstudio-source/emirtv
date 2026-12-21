package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PluginChoiceChip(
    isTv: Boolean,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconResId: Int? = null,
    iconVector: ImageVector? = null,
    compact: Boolean = false,
    trailingIcon: ImageVector? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val background = if (isSelected) Color(0xFF1E3F68) else Color(0xFF101E2D)
    val foreground = if (isSelected || focused) Color.White else Color(0xFFB4C3D5)
    val outline = BorderStroke(if (focused && isTv) 2.dp else 1.dp,
        if (focused && isTv) EmirFocusBorder else Color(0xFF2B4057))
    val decorated = modifier
        .heightIn(min = if (isTv) 36.dp else 48.dp)
        .onFocusChanged { focused = it.isFocused }
        .semantics { selected = isSelected }
    val content: @Composable () -> Unit = {
        Row(
            Modifier.padding(horizontal = if (isTv) 12.dp else 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            if (iconVector != null) {
                Icon(iconVector, contentDescription = null, tint = foreground, modifier = Modifier.size(16.dp))
            } else if (iconResId != null) {
                Icon(painterResource(iconResId), contentDescription = null, tint = foreground, modifier = Modifier.size(16.dp))
            }
            Text(label, color = foreground, fontSize = if (isTv) 13.sp else 12.sp,
                fontWeight = if (isSelected || focused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (trailingIcon != null) Modifier.weight(1f, fill = false) else Modifier)
            if (trailingIcon != null) {
                Icon(trailingIcon, contentDescription = null, tint = foreground, modifier = Modifier.size(16.dp))
            }
        }
    }
    if (isTv) {
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(containerColor = background, focusedContainerColor = Color(0xFF264766)),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = decorated.border(outline, shape).onDpadClick(onClick)
        ) { content() }
    } else {
        Box(decorated.clip(shape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Box(Modifier
                .heightIn(min = if (compact) 34.dp else 48.dp)
                .background(background, shape).border(outline, shape), contentAlignment = Alignment.Center) {
                content()
            }
        }
    }
}
