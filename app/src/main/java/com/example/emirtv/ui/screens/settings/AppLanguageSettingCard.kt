package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.example.emirtv.i18n.AppLanguageManager
import com.example.emirtv.i18n.AppLanguageOption
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppLanguageSettingCard(
    isTv: Boolean,
    leftMenuFocusRequester: FocusRequester? = null,
    firstChoiceFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val selectedOption = remember { AppLanguageManager.currentSelection() }
    val effectiveOption = remember(context) { AppLanguageManager.effectiveOption(context) }
    val cardShape = RoundedCornerShape(14.dp)
    val accent = Color(0xFF00E5FF)

    val subtitleText = if (selectedOption == AppLanguageOption.SYSTEM) {
        stringResource(R.string.settings_language_system_desc, effectiveOption.nativeLabel)
    } else {
        stringResource(R.string.settings_language_manual_desc, selectedOption.nativeLabel)
    }

    Column(
        modifier = modifier
            .then(if (isTv) Modifier.widthIn(max = 620.dp) else Modifier)
            .fillMaxWidth()
            .clip(cardShape)
            .background(Color(0xFF131A26))
            .border(1.dp, Color(0xFF26354A), cardShape)
            .padding(if (isTv) 18.dp else 16.dp)
            .testTag("settings_language_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_globe),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_language_title),
                    color = Color.White,
                    fontSize = if (isTv) 15.5.sp else 14.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitleText,
                    color = Color(0xFF90A3BF),
                    fontSize = if (isTv) 12.5.sp else 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }

        val options = AppLanguageOption.entries
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            options.forEachIndexed { index, option ->
                val label = option.labelResId?.let { stringResource(it) } ?: option.nativeLabel
                val isSelected = selectedOption == option
                val tag = "settings_language_option_${option.languageTag.ifBlank { "system" }}"
                val pillModifier = Modifier
                    .then(
                        if (index == 0 && firstChoiceFocusRequester != null) {
                            Modifier.focusRequester(firstChoiceFocusRequester)
                        } else Modifier
                    )
                    .then(
                        if (index == 0 && leftMenuFocusRequester != null) {
                            Modifier.focusProperties { left = leftMenuFocusRequester }
                        } else Modifier
                    )
                    .semantics { selected = isSelected }
                    .testTag(tag)

                LanguageChoicePill(
                    isTv = isTv,
                    label = label,
                    isSelected = isSelected,
                    onClick = {
                        if (selectedOption != option) {
                            AppLanguageManager.markPendingSettingsReopen(SettingsSection.APPLICATION)
                            AppLanguageManager.applySelection(option)
                        }
                    },
                    modifier = pillModifier,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LanguageChoicePill(
    isTv: Boolean,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(10.dp)
    val accent = Color(0xFF00E5FF)

    if (isTv) {
        TvSurface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(pillShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isSelected) accent.copy(alpha = 0.16f) else Color(0xFF0E1520),
                focusedContainerColor = if (isSelected) accent.copy(alpha = 0.28f) else Color(0xFF1D2D44),
            ),
            border = ClickableSurfaceDefaults.border(
                border = androidx.tv.material3.Border(
                    border = BorderStroke(
                        width = if (isSelected) 1.4.dp else 1.dp,
                        color = if (isSelected) accent else Color(0xFF26354A),
                    ),
                    shape = pillShape,
                ),
                focusedBorder = androidx.tv.material3.Border(
                    border = BorderStroke(2.dp, EmirFocusBorder),
                    shape = pillShape,
                ),
            ),
            modifier = modifier.onDpadClick(onClick),
        ) {
            LanguageChoicePillContent(label = label, isSelected = isSelected, accent = accent)
        }
    } else {
        Row(
            modifier = modifier
                .clip(pillShape)
                .background(if (isSelected) accent.copy(alpha = 0.16f) else Color(0xFF0E1520))
                .border(
                    width = if (isSelected) 1.4.dp else 1.dp,
                    color = if (isSelected) accent else Color(0xFF26354A),
                    shape = pillShape,
                )
                .clickable(onClick = onClick),
        ) {
            LanguageChoicePillContent(label = label, isSelected = isSelected, accent = accent)
        }
    }
}

@Composable
private fun LanguageChoicePillContent(
    label: String,
    isSelected: Boolean,
    accent: Color,
) {
    Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = label,
            color = if (isSelected) Color.White else Color(0xFFB4C3D8),
            fontSize = 13.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
