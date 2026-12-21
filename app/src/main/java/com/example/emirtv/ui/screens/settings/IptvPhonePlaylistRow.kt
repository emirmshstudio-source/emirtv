package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.emirtv.R

@Composable
internal fun IptvPhonePlaylistRow(
    name: String,
    typeLabel: String,
    summary: String,
    statusPrefix: String? = null,
    statusPrefixColor: Color = Color(0xFFB0BDCC),
    isActive: Boolean,
    onSelect: () -> Unit,
    onRefresh: (() -> Unit)?,
    onEdit: () -> Unit,
    onPluginSettings: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CompactSourceDetails(name, summary, Modifier.weight(1f),
            titleLabel = if (isActive) stringResource(R.string.settings_status_active) else typeLabel,
            summaryPrefix = statusPrefix,
            summaryPrefixColor = statusPrefixColor)
        if (!isActive) {
            TvActionBtn(false, stringResource(R.string.settings_action_select), Icons.Default.Check, onClick = onSelect, leftMenuFocusRequester = null)
        } else if (onRefresh != null) {
            TvActionBtn(false, stringResource(R.string.settings_action_refresh), Icons.Default.Refresh, onClick = onRefresh, leftMenuFocusRequester = null)
        }
        SourceCardActionsMenu(name, Modifier.testTag("iptv_playlist_actions")) { close ->
            if (onPluginSettings != null) {
                SourceCardMenuAction(stringResource(R.string.settings_action_settings), Icons.Default.Settings) {
                    close()
                    onPluginSettings()
                }
            }
            SourceCardMenuAction(stringResource(R.string.settings_action_edit), Icons.Default.Edit) {
                close()
                onEdit()
            }
            SourceCardMenuAction(stringResource(R.string.settings_action_delete), Icons.Default.Delete, Color(0xFFFF7777)) {
                close()
                onDelete()
            }
        }
    }
}
