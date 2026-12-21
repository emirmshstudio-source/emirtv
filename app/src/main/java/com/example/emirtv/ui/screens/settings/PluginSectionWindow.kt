package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick
import kotlinx.coroutines.flow.first

@Composable
internal fun PluginSectionMenu(
    isTv: Boolean,
    installedCount: Int,
    availableCount: Int,
    repoCount: Int,
    updateCount: Int,
    requesters: Map<PluginSubTab, FocusRequester>,
    leftMenuFocusRequester: FocusRequester?,
    onOpen: (PluginSubTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 8.dp),
    ) {
        PluginSubTab.entries.forEach { section ->
            val count = when (section) {
                PluginSubTab.INSTALLED -> installedCount
                PluginSubTab.AVAILABLE -> availableCount
                PluginSubTab.REPOS -> repoCount
                PluginSubTab.UPDATES -> updateCount
            }
            PluginMenuCard(
                isTv = isTv,
                section = section,
                count = count,
                onClick = { onOpen(section) },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(requesters.getValue(section))
                    .focusProperties { if (leftMenuFocusRequester != null) left = leftMenuFocusRequester }
                    .testTag("plugin_tab_${section.name}"),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PluginMenuCard(
    isTv: Boolean,
    section: PluginSubTab,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (isTv) 12.dp else 10.dp)
    val highlightUpdates = section == PluginSubTab.UPDATES && count > 0
    val cardContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 14.dp else 12.dp, vertical = if (isTv) 10.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (isTv) 34.dp else 30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF00E5FF).copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                if (section.iconVector != null) {
                    Icon(
                        imageVector = section.iconVector,
                        contentDescription = null,
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier.size(if (isTv) 18.dp else 16.dp),
                    )
                } else if (section.iconResId != null) {
                    Icon(
                        painter = painterResource(section.iconResId),
                        contentDescription = null,
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier.size(if (isTv) 18.dp else 16.dp),
                    )
                }
            }
            Text(
                text = stringResource(section.labelResId),
                color = Color.White,
                fontSize = if (isTv) 15.sp else 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = if (isTv) 28.dp else 26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (highlightUpdates) Color(0xFF00E5FF).copy(alpha = 0.18f) else Color(0xFF1C293C))
                    .border(
                        1.dp,
                        if (highlightUpdates) Color(0xFF00E5FF).copy(alpha = 0.5f) else Color(0xFF304460),
                        RoundedCornerShape(7.dp),
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = count.toString(),
                    color = if (highlightUpdates) Color(0xFF00E5FF) else Color(0xFFD2E0F0),
                    fontSize = if (isTv) 12.sp else 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (focused) Color.White else Color(0xFF90A3BF),
                modifier = Modifier.size(18.dp),
            )
        }
    }

    if (isTv) {
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF131A26),
                focusedContainerColor = Color(0xFF1E2F47),
            ),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
            modifier = modifier
                .heightIn(min = 56.dp)
                .onFocusChanged { focused = it.isFocused }
                .border(
                    BorderStroke(
                        if (focused) 2.dp else 1.dp,
                        if (focused) EmirFocusBorder else Color(0xFF26354A),
                    ),
                    shape,
                )
                .onDpadClick(onClick),
        ) { cardContent() }
    } else {
        Box(
            modifier = modifier
                .heightIn(min = 48.dp)
                .clip(shape)
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF26354A), shape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.CenterStart,
        ) { cardContent() }
    }
}

@Composable
internal fun PluginSectionWindow(
    isTv: Boolean,
    title: String?,
    closeFocus: FocusRequester,
    initialFocus: FocusRequester,
    onClose: () -> Unit,
    tag: String,
    compact: Boolean = false,
    compactMaxWidth: Dp = 560.dp,
    contentMaxWidth: Dp? = null,
    headerAction: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        val floating = isTv || compact
        val shape = RoundedCornerShape(if (floating) 12.dp else 0.dp)
        BoxWithConstraints(
            Modifier.fillMaxWidth(if (floating) .94f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            val panel = if (compact) Modifier.widthIn(max = compactMaxWidth).fillMaxWidth().heightIn(max = maxHeight * .96f)
                else Modifier.fillMaxWidth().fillMaxHeight(if (isTv) .92f else 1f)
            val minimumInset = if (isTv) 16.dp else 10.dp
            val panelWidth = if (compact) minOf(maxWidth, compactMaxWidth) else maxWidth
            val inset = if (contentMaxWidth == null) minimumInset
                else maxOf(minimumInset, (panelWidth - contentMaxWidth) / 2f)
            Column(
                panel.clip(shape).background(Color(0xFF0D1621))
                    .then(if (floating) Modifier.border(1.dp, Color(0xFF304458), shape) else Modifier)
                    .padding(horizontal = inset, vertical = if (compact) 10.dp else 6.dp)
                    .onPreviewKeyEvent { event ->
                        if (event.key != Key.Escape) false
                        else {
                            if (event.type == KeyEventType.KeyUp) onClose()
                            true
                        }
                    }.testTag(tag),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (title != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PluginSectionCloseButton(
                            isTv = isTv,
                            onClose = onClose,
                            modifier = if (isTv) Modifier.focusRequester(closeFocus) else Modifier,
                        )
                        Text(title, color = Color.White, fontSize = if (isTv) 19.sp else 16.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f))
                        headerAction()
                    }
                }
                content()
            }
        }
        val windowInfo = LocalWindowInfo.current
        LaunchedEffect(initialFocus, windowInfo) {
            if (isTv) {
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
                runCatching { initialFocus.requestFocus() }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PluginSectionCloseButton(
    isTv: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val taggedModifier = modifier.testTag("plugin_section_close")
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = onClose,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.08f),
                focusedContainerColor = Color(0xFF1E3F68),
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            modifier = taggedModifier
                .size(36.dp)
                .onFocusChanged { isFocused = it.isFocused }
                .onDpadClick(onClose)
                .border(
                    BorderStroke(
                        if (isFocused) 2.dp else 1.dp,
                        if (isFocused) EmirFocusBorder else Color(0xFF2B3A4F),
                    ),
                    RoundedCornerShape(8.dp),
                ),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.settings_action_back),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    } else {
        IconButton(onClick = onClose, modifier = taggedModifier.size(48.dp)) {
            Icon(
                painter = painterResource(id = R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.settings_action_back),
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
