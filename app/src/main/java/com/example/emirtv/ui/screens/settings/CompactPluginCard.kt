package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R

@Composable
internal fun CompactSourceDetails(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    titleLabel: String? = null,
    titleLabelColor: Color = Color(0xFF80B9D4),
    summaryColor: Color = Color(0xFFB0BDCC),
    summaryPrefix: String? = null,
    summaryPrefixColor: Color = summaryColor,
) {
    val headline = remember(title, titleLabel, titleLabelColor) {
        buildAnnotatedString {
            append(title)
            if (!titleLabel.isNullOrBlank()) {
                withStyle(SpanStyle(color = titleLabelColor, fontSize = 10.sp, fontWeight = FontWeight.Medium)) {
                    append("  ·  ")
                    append(titleLabel)
                }
            }
        }
    }
    val subline = remember(summary, summaryPrefix, summaryColor, summaryPrefixColor) {
        buildAnnotatedString {
            if (!summaryPrefix.isNullOrBlank()) {
                val emphasize = summaryPrefixColor != summaryColor
                withStyle(
                    SpanStyle(
                        color = summaryPrefixColor,
                        fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
                    )
                ) {
                    append(summaryPrefix)
                }
                if (summary.isNotBlank()) {
                    withStyle(SpanStyle(color = summaryColor)) {
                        append(" · ")
                        append(summary)
                    }
                }
            } else {
                withStyle(SpanStyle(color = summaryColor)) {
                    append(summary)
                }
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(headline, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subline.isNotEmpty()) {
            Text(subline, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun InstalledPluginPhoneRow(
    name: String,
    titleLabel: String?,
    summary: String,
    statusColor: Color,
    orphaned: Boolean,
    updatesBusy: Boolean,
    updateTag: String?,
    onUpdate: (() -> Unit)?,
    onActivate: (() -> Unit)?,
    onSettings: (() -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(statusColor, CircleShape))
        CompactSourceDetails(name, summary, Modifier.weight(1f), titleLabel = titleLabel,
            summaryColor = if (orphaned) Color(0xFFFFE082) else Color(0xFFB0BDCC))

        if (onUpdate != null) {
            TvActionBtn(false, stringResource(R.string.settings_action_update), Icons.Default.Refresh, onClick = onUpdate,
                leftMenuFocusRequester = null, enabled = !updatesBusy,
                modifier = if (updateTag != null) Modifier.testTag(updateTag) else Modifier)
        } else if (onActivate != null) {
            TvActionBtn(false, stringResource(R.string.settings_action_activate), Icons.Default.Check, color = Color(0xFF55D9EC),
                onClick = onActivate, leftMenuFocusRequester = null)
        }

        val showActivateInMenu = onUpdate != null && onActivate != null
        if (showActivateInMenu || onSettings != null || onRemove != null) {
            SourceCardActionsMenu(name, Modifier.testTag("installed_plugin_actions")) { close ->
                if (showActivateInMenu && onActivate != null) {
                    SourceCardMenuAction(stringResource(R.string.settings_action_activate), Icons.Default.Check) {
                        close()
                        onActivate()
                    }
                }
                if (onSettings != null) {
                    SourceCardMenuAction(stringResource(R.string.settings_action_settings), Icons.Default.Settings) {
                        close()
                        onSettings()
                    }
                }
                if (onRemove != null) {
                    SourceCardMenuAction(stringResource(R.string.settings_action_remove), Icons.Default.Delete, Color(0xFFFF7777)) {
                        close()
                        onRemove()
                    }
                }
            }
        }
    }
}

@Composable
internal fun SourceCardActionsMenu(
    name: String,
    modifier: Modifier = Modifier,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }, modifier = modifier.size(48.dp)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.settings_source_actions_cd, name), tint = Color(0xFFB0BDCC))
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            containerColor = Color(0xFF172332),
        ) {
            content { menuOpen = false }
        }
    }
}

@Composable
internal fun SourceCardMenuAction(
    label: String,
    icon: ImageVector,
    color: Color = Color(0xFFE0EAF4),
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label, color = color) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = color) },
        onClick = onClick,
        modifier = modifier,
    )
}
