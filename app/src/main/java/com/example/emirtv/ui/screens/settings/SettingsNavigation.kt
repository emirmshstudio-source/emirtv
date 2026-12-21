package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
internal fun SettingsNavigation(
    isTv: Boolean,
    selected: SettingsSection,
    requesters: List<FocusRequester>,
    contentFocusRequester: FocusRequester,
    closeFocusRequester: FocusRequester,
    clockText: String,
    onClose: () -> Unit,
    onFocused: (SettingsSection) -> Unit,
    onSelect: (SettingsSection) -> Unit,
    vertical: Boolean = false,
) {
    if (!isTv) {
        if (vertical) {
            PhoneSettingsSidebar(selected, clockText, onClose, onSelect)
        } else {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF0A0E16))
                    .border(1.dp, Color(0xFF1E2838))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsBackButton(isTv = false, onDismiss = onClose)
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState())
                        .testTag("settings_phone_navigation"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsSection.entries.forEach { section ->
                        PluginChoiceChip(false, stringResource(section.titleResId), selected == section, { onSelect(section) },
                            iconResId = section.iconResId, iconVector = section.iconVector,
                            modifier = Modifier.testTag("settings_nav_${section.name}"))
                    }
                }
                Text(
                    text = clockText,
                    color = Color(0xFFA0B3CC),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
        return
    }
    Column(
        Modifier.width(260.dp).fillMaxHeight()
            .background(Color(0xFF1E2838)).padding(end = 1.dp)
            .background(Color(0xFF0A0E16))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SettingsBackButton(
                isTv = true,
                onDismiss = onClose,
                focusRequester = closeFocusRequester,
                downFocusRequester = requesters.firstOrNull(),
            )
            Text(
                text = clockText,
                color = Color(0xFFA0B3CC),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        SettingsSection.entries.forEachIndexed { index, section ->
            var focused by remember { mutableStateOf(false) }
            val isSelected = selected == section
            TvSurface(
                onClick = { onSelect(section) },
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isSelected) Color(0xFF16253B) else Color.Transparent,
                    focusedContainerColor = Color(0xFF1E3F68)),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                modifier = Modifier.fillMaxWidth().focusRequester(requesters[index])
                    .focusProperties {
                        right = contentFocusRequester
                        if (index == 0) up = closeFocusRequester
                    }
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) onFocused(section)
                    }.onDpadClick { onSelect(section) }
                    .border(
                        BorderStroke(
                            if (focused) 2.dp else 0.dp,
                            if (focused) EmirFocusBorder else Color.Transparent,
                        ),
                        RoundedCornerShape(10.dp),
                    )
                    .testTag("settings_nav_${section.name}")
            ) {
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val tint = if (focused || isSelected) Color.White else Color(0xFFBAC7D5)
                    if (section.iconVector != null) {
                        Icon(section.iconVector, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    } else if (section.iconResId != null) {
                        Icon(painterResource(section.iconResId), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    }
                    Text(stringResource(section.titleResId), color = tint, fontSize = 14.sp,
                        fontWeight = if (focused || isSelected) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun PhoneSettingsSidebar(
    selected: SettingsSection,
    clockText: String,
    onClose: () -> Unit,
    onSelect: (SettingsSection) -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.width(144.dp).fillMaxHeight()
            .background(Color(0xFF1E2838)).padding(end = 1.dp)
            .background(Color(0xFF0A0E16))
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("settings_phone_navigation_vertical"),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SettingsBackButton(isTv = false, onDismiss = onClose, compact = true)
            Text(
                text = clockText,
                color = Color(0xFFA0B3CC),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(end = 2.dp)
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SettingsSection.entries.forEach { section ->
                val isSelected = selected == section
                val tint = if (isSelected) Color.White else Color(0xFFB4C3D5)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(section) })
                        .padding(vertical = 2.dp)
                        .background(if (isSelected) Color(0xFF1E3F68) else Color.Transparent, shape)
                        .padding(horizontal = 8.dp)
                        .testTag("settings_nav_${section.name}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (section.iconVector != null) {
                        Icon(section.iconVector, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                    } else if (section.iconResId != null) {
                        Icon(painterResource(section.iconResId), contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                    }
                    Text(stringResource(section.titleResId), color = tint, fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsBackButton(
    isTv: Boolean,
    onDismiss: () -> Unit,
    compact: Boolean = false,
    focusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
) {
    if (isTv) {
        var isCloseFocused by remember { mutableStateOf(false) }
        // Yan yön tuşları odağı kazara geri butonuna taşıyıp ayarları
        // kapattırmasın; geri butonuna yalnızca YUKARI ile girilir.
        Box(
            modifier = Modifier
                .focusProperties {
                    onEnter = {
                        if (requestedFocusDirection == FocusDirection.Right ||
                            requestedFocusDirection == FocusDirection.Left
                        ) cancelFocusChange()
                    }
                }
                .focusGroup()
        ) {
            TvSurface(
                onClick = onDismiss,
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isCloseFocused) Color(0xFF1E3F68) else Color.Transparent,
                    focusedContainerColor = Color(0xFF1E3F68)
                ),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                modifier = Modifier
                    .size(30.dp)
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .focusProperties {
                        if (downFocusRequester != null) down = downFocusRequester
                        onExit = {
                            if (requestedFocusDirection == FocusDirection.Right ||
                                requestedFocusDirection == FocusDirection.Left ||
                                requestedFocusDirection == FocusDirection.Up
                            ) cancelFocusChange()
                        }
                    }
                    .onFocusChanged { isCloseFocused = it.isFocused }
                    .onDpadClick(onDismiss)
                    .border(
                        BorderStroke(
                            if (isCloseFocused) 2.dp else 0.dp,
                            if (isCloseFocused) EmirFocusBorder else Color.Transparent
                        ),
                        RoundedCornerShape(8.dp)
                    )
                    .testTag("settings_close_button")
            ) {
                CloseButtonIcon(18.dp)
            }
        }
    } else {
        Box(
            modifier = Modifier
                .then(if (compact) Modifier.size(width = 38.dp, height = 32.dp) else Modifier.size(48.dp))
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onDismiss)
                .testTag("settings_close_button"),
            contentAlignment = Alignment.Center
        ) {
            CloseButtonIcon(if (compact) 18.dp else 20.dp)
        }
    }
}

@Composable
private fun CloseButtonIcon(iconSize: Dp) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(
            painter = painterResource(id = R.drawable.ic_arrow_back),
            contentDescription = stringResource(R.string.settings_action_back),
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}
