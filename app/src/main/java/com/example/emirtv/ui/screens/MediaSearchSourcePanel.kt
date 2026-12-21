package com.example.emirtv.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.first
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.ui.components.FieldLineIcon
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

/** Lightweight 2-option scope chooser triggered on submit when multiple sources exist. */
@Composable
internal fun MediaSearchScopeDialog(
    isTv: Boolean,
    currentSourceName: String,
    allSourcesSubtitle: String,
    onSelectCurrent: () -> Unit,
    onSelectAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        MediaSearchScopeDialogContent(
            isTv = isTv,
            currentSourceName = currentSourceName,
            allSourcesSubtitle = allSourcesSubtitle,
            onSelectCurrent = onSelectCurrent,
            onSelectAll = onSelectAll,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun MediaSearchScopeDialogContent(
    isTv: Boolean,
    currentSourceName: String,
    allSourcesSubtitle: String,
    onSelectCurrent: () -> Unit,
    onSelectAll: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentFocus = remember { FocusRequester() }
    val allFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    val scrimInteraction = remember { MutableInteractionSource() }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val compactVertical = !isTv && maxHeight < 460.dp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x9904070C))
                .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = if (isTv) 36.dp else 16.dp,
                    vertical = if (isTv) 82.dp else if (compactVertical) 10.dp else 24.dp,
                ),
            contentAlignment = if (isTv) Alignment.TopEnd else Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .testTag("media_search_scope_popup")
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .background(Color(0xFF0D1622), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFF2D425B), RoundedCornerShape(14.dp))
                    .pointerInput(Unit) { detectTapGestures {} }
                    .verticalScroll(rememberScrollState())
                    .padding(if (compactVertical) 12.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(if (compactVertical) 6.dp else 8.dp),
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MediaSearchAction(
                    isTv = isTv,
                    label = stringResource(R.string.media_back),
                    onClick = onDismiss,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    iconOnly = true,
                    modifier = Modifier
                        .focusRequester(closeFocus)
                        .focusProperties {
                            up = closeFocus
                            left = closeFocus
                            right = closeFocus
                            down = currentFocus
                        }
                        .testTag("media_search_scope_close"),
                )
                Text(
                    stringResource(R.string.search_scope_title),
                    color = Color(0xFFD5E1EE),
                    fontSize = if (isTv) 14.sp else 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            ScopeOptionCard(
                isTv = isTv,
                icon = "live_tv",
                title = currentSourceName,
                subtitle = if (isTv) {
                    stringResource(R.string.search_scope_current_subtitle_tv)
                } else {
                    stringResource(R.string.search_scope_current_subtitle_mobile)
                },
                accented = true,
                onClick = onSelectCurrent,
                modifier = Modifier
                    .focusRequester(currentFocus)
                    .focusProperties {
                        up = closeFocus
                        down = allFocus
                        left = currentFocus
                        right = currentFocus
                    }.testTag("media_search_scope_current"),
            )
            ScopeOptionCard(
                isTv = isTv,
                icon = "globe",
                title = stringResource(R.string.search_scope_all_title),
                subtitle = allSourcesSubtitle,
                accented = false,
                onClick = onSelectAll,
                modifier = Modifier
                    .focusRequester(allFocus)
                    .focusProperties {
                        up = currentFocus
                        down = allFocus
                        left = allFocus
                        right = allFocus
                    }.testTag("media_search_scope_all"),
            )
            }
        }
        val dialogWindowInfo = LocalWindowInfo.current
        LaunchedEffect(dialogWindowInfo) {
            runCatching { currentFocus.requestFocus() }
            snapshotFlow { dialogWindowInfo.isWindowFocused }.first { it }
            withFrameNanos { }
            runCatching { currentFocus.requestFocus() }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ScopeOptionCard(
    isTv: Boolean,
    icon: String,
    title: String,
    subtitle: String,
    accented: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(11.dp)
    val fill = when {
        focused && accented -> Color(0xFF184557)
        focused -> Color(0xFF152538)
        accented -> Color(0xFF133644)
        else -> Color(0xFF121E2C)
    }
    val border = if (focused) EmirFocusBorder else if (accented) Color(0xFF2E748B) else Color(0xFF243448)
    val iconTint = if (focused || accented) Color(0xFFC7F6FC) else Color(0xFF9CB0C8)
    val rowModifier = modifier
        .fillMaxWidth()
        .onFocusChanged { focused = it.isFocused }
        .border(BorderStroke(if (focused) 2.dp else 1.dp, border), shape)
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FieldLineIcon(icon, iconTint, Modifier.size(16.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = if (focused || accented) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    color = if (focused || accented) Color(0xFF87E8F3) else Color(0xFF8396AD),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (isTv) {
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(containerColor = fill, focusedContainerColor = fill),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = rowModifier.onDpadClick(onClick),
        ) { content() }
    } else {
        Row(
            modifier = rowModifier.clip(shape).background(fill).clickable(role = Role.Button, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}
