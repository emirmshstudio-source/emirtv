package com.example.emirtv.ui.components

import com.example.emirtv.ui.theme.EmirFocusBorder
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.util.onDpadClick
import com.example.emirtv.util.requestInitialFocus

@Composable
internal fun DetailedLiveControls(
    isTv: Boolean,
    aspectRatioMode: AspectRatioMode,
    sourceCount: Int,
    hasSourceOptions: Boolean = sourceCount > 0,
    qualityLabel: String,
    firstFocusRequester: FocusRequester,
    requestInitialFocus: Boolean,
    onOpenMenu: () -> Unit,
    onChannelsRequested: () -> Unit,
    onInteraction: (() -> Unit)?,
    onToggleAspectRatio: (() -> Unit)?,
    onOpenSources: (() -> Unit)?,
    onOpenQuality: (() -> Unit)?,
    onOpenMedia: (() -> Unit)? = null,
    phonePortrait: Boolean = false,
    placedBelowChannels: Boolean = false,
) {
    val showSources = (sourceCount > 0 || hasSourceOptions) && onOpenSources != null
    val showQuality = onOpenQuality != null
    val showAspect = onToggleAspectRatio != null
    val showMedia = onOpenMedia != null
    val lastControlTag = when {
        showMedia -> "media"
        showAspect -> "aspect"
        showQuality -> "quality"
        showSources -> "sources"
        else -> "menu"
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (placedBelowChannels && !phonePortrait) Alignment.Center else Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .testTag("detailed_live_controls")
                .horizontalScroll(rememberScrollState())
                .focusGroup()
                .onPreviewKeyEvent { event ->
                    when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (event.type == KeyEventType.KeyDown) {
                                onInteraction?.invoke()
                                if (placedBelowChannels) onChannelsRequested()
                            }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (event.type == KeyEventType.KeyDown) {
                                onInteraction?.invoke()
                                if (!placedBelowChannels) onChannelsRequested()
                            }
                            true
                        }
                        else -> false
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DetailedLiveControlButton(
                text = stringResource(R.string.osd_menu),
                tag = "menu",
                isTv = isTv,
                phonePortrait = phonePortrait,
                onClick = onOpenMenu,
                onInteraction = onInteraction,
                modifier = Modifier
                    .focusRequester(firstFocusRequester)
                    .focusProperties {
                        left = FocusRequester.Cancel
                        if (lastControlTag == "menu") right = FocusRequester.Cancel
                    }
                    .then(if (requestInitialFocus) Modifier.requestInitialFocus(firstFocusRequester) else Modifier),
                iconVector = Icons.Default.Menu,
            )
            if (showSources) {
                DetailedLiveControlButton(
                    text = if (sourceCount > 0) {
                        stringResource(R.string.osd_sources_count, sourceCount)
                    } else {
                        stringResource(R.string.osd_sources)
                    },
                    tag = "sources",
                    isTv = isTv,
                    phonePortrait = phonePortrait,
                    onClick = onOpenSources!!,
                    onInteraction = onInteraction,
                    modifier = if (lastControlTag == "sources") {
                        Modifier.focusProperties { right = FocusRequester.Cancel }
                    } else Modifier,
                    iconResId = R.drawable.ic_globe,
                )
            }
            if (showQuality) {
                DetailedLiveControlButton(
                    text = qualityLabel,
                    tag = "quality",
                    isTv = isTv,
                    phonePortrait = phonePortrait,
                    onClick = onOpenQuality!!,
                    onInteraction = onInteraction,
                    modifier = if (lastControlTag == "quality") {
                        Modifier.focusProperties { right = FocusRequester.Cancel }
                    } else Modifier,
                    iconVector = Icons.Default.Settings,
                )
            }
            if (showAspect) {
                DetailedLiveControlButton(
                    text = aspectRatioMode.shortName,
                    tag = "aspect",
                    isTv = isTv,
                    phonePortrait = phonePortrait,
                    onClick = onToggleAspectRatio!!,
                    onInteraction = onInteraction,
                    modifier = if (lastControlTag == "aspect") {
                        Modifier.focusProperties { right = FocusRequester.Cancel }
                    } else Modifier,
                    iconResId = R.drawable.ic_aspect_ratio,
                )
            }
            if (showMedia) {
                DetailedLiveControlButton(
                    text = stringResource(R.string.osd_media),
                    tag = "media",
                    isTv = isTv,
                    phonePortrait = phonePortrait,
                    onClick = onOpenMedia!!,
                    onInteraction = onInteraction,
                    modifier = Modifier.focusProperties { right = FocusRequester.Cancel },
                    iconResId = R.drawable.ic_video_library,
                )
            }
        }
    }
}

@Composable
private fun DetailedLiveControlButton(
    text: String,
    tag: String,
    isTv: Boolean,
    phonePortrait: Boolean,
    onClick: () -> Unit,
    onInteraction: (() -> Unit)?,
    modifier: Modifier = Modifier,
    iconResId: Int? = null,
    iconVector: ImageVector? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val activate = { onInteraction?.invoke(); onClick() }
    val height = when {
        isTv -> 40.dp
        phonePortrait -> 42.dp
        else -> 36.dp
    }
    val horizontalPadding = when {
        isTv -> 11.dp
        phonePortrait -> 11.dp
        else -> 9.dp
    }
    val fontSize = when {
        isTv -> 12.5.sp
        phonePortrait -> 12.sp
        else -> 11.5.sp
    }
    Row(
        modifier = modifier
            .testTag("detailed_control_$tag")
            .height(height)
            .clip(shape)
            .background(if (focused) Color(0xFF1E3F68) else Color(0xFF141C28))
            .border(
                BorderStroke(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) EmirFocusBorder else Color.White.copy(alpha = 0.12f),
                ),
                shape,
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onInteraction?.invoke()
            }
            .onDpadClick(activate)
            .clickable(onClick = activate)
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconResId != null) Icon(painterResource(iconResId), null, Modifier.size(15.dp), tint = Color.White)
        else if (iconVector != null) Icon(iconVector, null, Modifier.size(15.dp), tint = Color.White)
        Text(text, color = Color.White, fontSize = fontSize,
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}
