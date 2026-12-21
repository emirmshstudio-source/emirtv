package com.example.emirtv.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.plugin.PluginIdentity
import com.example.emirtv.plugin.RepositoryManager
import com.example.emirtv.plugin.model.PluginRepo
import com.example.emirtv.plugin.model.SitePlugin
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

@Composable
internal fun PluginUpdatesContent(
    isTv: Boolean,
    autoUpdates: Boolean,
    onToggleAutoUpdates: (Boolean) -> Unit,
    busy: Boolean,
    updates: List<SitePlugin>,
    installedPackages: List<SitePlugin>,
    savedRepos: List<PluginRepo>,
    message: String?,
    onCheck: () -> Unit,
    onUpdateAll: () -> Unit,
    onUpdateOne: (SitePlugin) -> Unit,
    firstButtonFocusRequester: FocusRequester,
) {
    LazyColumn(Modifier.fillMaxWidth()) {
        item(key = "auto_updates") {
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(8.dp)
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp)
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .onFocusChanged { focused = it.isFocused }
                    .then(if (isTv) Modifier.onDpadClick { onToggleAutoUpdates(!autoUpdates) } else Modifier)
                    .toggleable(value = autoUpdates, role = Role.Switch, onValueChange = onToggleAutoUpdates)
                    .then(if (isTv && focused) Modifier.border(2.dp, EmirFocusBorder, shape) else Modifier)
                    .padding(horizontal = 8.dp)
                    .testTag("plugin_updates_auto"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.settings_plugin_updates_auto),
                    color = Color(0xFFE0EAF4),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CompactToggleSwitch(checked = autoUpdates)
            }
            HorizontalDivider(color = Color(0xFF243447))
        }

        item(key = "controls") {
            // Odak büyütmesinde (1.05x) düğme çerçevesi sol/sağ kenardan kırpılmasın.
            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp)) {
                PluginUpdateControls(
                    isTv = isTv,
                    busy = busy,
                    updateCount = updates.size,
                    message = message,
                    onCheck = onCheck,
                    onUpdateAll = onUpdateAll,
                    firstButtonFocusRequester = if (isTv) firstButtonFocusRequester else null,
                )
            }
        }

        if (updates.isNotEmpty()) {
            item(key = "updates_header") {
                HorizontalDivider(color = Color(0xFF243447))
                Text(
                    stringResource(R.string.settings_plugin_updates_list_header, updates.size),
                    color = Color(0xFF889BB5),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                )
            }
            items(updates, key = { it.id }) { plugin ->
                val currentVersion = installedPackages.firstOrNull {
                    !it.isBuiltIn && PluginIdentity.matches(plugin, it)
                }?.version
                val versionText = when {
                    currentVersion == null -> "v${plugin.version}"
                    currentVersion == plugin.version -> stringResource(R.string.settings_plugin_version_updated_package, currentVersion)
                    else -> "v$currentVersion → v${plugin.version}"
                }
                val repoName = savedRepos.firstOrNull {
                    RepositoryManager.matchesRepository(it.url, plugin.repositoryUrl)
                }?.name
                val summary = listOfNotNull(versionText, repoName).joinToString("  ·  ")
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactSourceDetails(
                        title = plugin.name,
                        summary = summary,
                        modifier = Modifier.weight(1f),
                    )
                    TvActionBtn(
                        isTv = isTv,
                        text = stringResource(R.string.settings_action_update),
                        icon = Icons.Default.Refresh,
                        color = Color(0xFF55D9EC),
                        onClick = { onUpdateOne(plugin) },
                        leftMenuFocusRequester = null,
                        enabled = !busy,
                        modifier = Modifier.testTag("plugin_update_row_${plugin.id}"),
                    )
                }
                HorizontalDivider(color = Color(0xFF1E2B3A))
            }
        }
    }
}

@Composable
private fun CompactToggleSwitch(checked: Boolean) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF80D4E2) else Color(0xFF243447),
        label = "update_switch_track",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF132032) else Color(0xFFA9B9CA),
        label = "update_switch_thumb",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF80D4E2) else Color(0xFF5A6E85),
        label = "update_switch_border",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 19.dp else 3.dp,
        label = "update_switch_offset",
    )
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 18.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, borderColor, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(12.dp)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
internal fun PluginUpdateControls(
    isTv: Boolean,
    busy: Boolean,
    updateCount: Int,
    message: String?,
    onCheck: () -> Unit,
    onUpdateAll: () -> Unit,
    leftMenuFocusRequester: FocusRequester? = null,
    firstButtonFocusRequester: FocusRequester? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = if (isTv) 2 else 1
        ) {
            val buttonModifier = if (isTv) Modifier else Modifier.fillMaxWidth().heightIn(min = 48.dp)
            TvActionBtn(isTv, stringResource(R.string.settings_plugin_updates_check), Icons.Default.Refresh,
                onClick = onCheck, leftMenuFocusRequester = leftMenuFocusRequester,
                enabled = !busy, modifier = buttonModifier
                    .then(if (firstButtonFocusRequester != null) Modifier.focusRequester(firstButtonFocusRequester) else Modifier)
                    .testTag("plugin_updates_check"))
            TvActionBtn(isTv, stringResource(R.string.settings_plugin_updates_update_all, updateCount), Icons.Default.Refresh,
                onClick = onUpdateAll, leftMenuFocusRequester = null,
                enabled = !busy && updateCount > 0, modifier = buttonModifier.testTag("plugin_updates_all"))
        }
        if (busy || message != null) {
            Text(if (busy) stringResource(R.string.settings_plugin_updates_busy) else message.orEmpty(), color = Color(0xFFA0B3CC),
                fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("plugin_updates_status"))
        }
    }
}
