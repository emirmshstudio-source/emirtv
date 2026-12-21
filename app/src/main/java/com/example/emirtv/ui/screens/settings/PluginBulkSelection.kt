package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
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
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.model.SitePlugin
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class BatchInstallProgress(
    val currentIndex: Int,
    val total: Int,
    val currentName: String,
)

internal data class BatchInstallResult(
    val installedCount: Int,
    val failedCount: Int,
    val cancelled: Boolean = false,
)

internal fun togglePluginSelection(current: Set<String>, key: String): Set<String> =
    if (key in current) current - key else current + key

internal fun areAllVisibleSelected(current: Set<String>, visibleKeys: List<String>): Boolean =
    visibleKeys.isNotEmpty() && visibleKeys.all { it in current }

internal fun toggleSelectAllVisible(current: Set<String>, visibleKeys: List<String>): Set<String> {
    if (visibleKeys.isEmpty()) return current
    return if (areAllVisibleSelected(current, visibleKeys)) {
        current - visibleKeys.toSet()
    } else {
        current + visibleKeys
    }
}

internal fun formatBatchInstallSummary(result: BatchInstallResult): String = when {
    result.cancelled && result.installedCount > 0 ->
        AppStrings.plural(R.plurals.settings_plugin_batch_stopped_partial, result.installedCount, result.installedCount)
    result.cancelled ->
        AppStrings.get(R.string.settings_plugin_batch_stopped)
    result.installedCount > 0 && result.failedCount > 0 ->
        AppStrings.plural(
            R.plurals.settings_plugin_batch_partial,
            result.installedCount,
            result.installedCount,
            result.failedCount,
        )
    result.installedCount > 0 ->
        AppStrings.plural(R.plurals.settings_plugin_batch_installed, result.installedCount, result.installedCount)
    result.failedCount > 0 ->
        AppStrings.plural(R.plurals.settings_plugin_batch_failed, result.failedCount, result.failedCount)
    else ->
        AppStrings.get(R.string.settings_plugin_batch_none_selected)
}

internal suspend fun runBatchPluginInstall(
    plugins: List<SitePlugin>,
    installOne: suspend (SitePlugin) -> Result<Unit>,
    onProgress: (BatchInstallProgress) -> Unit,
    onItemInstalled: (SitePlugin) -> Unit,
): BatchInstallResult {
    var installed = 0
    var failed = 0
    val total = plugins.size
    for ((index, plugin) in plugins.withIndex()) {
        currentCoroutineContext().ensureActive()
        onProgress(BatchInstallProgress(currentIndex = index + 1, total = total, currentName = plugin.name))
        val result = try {
            installOne(plugin)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
        currentCoroutineContext().ensureActive()
        if (result.isSuccess) {
            installed++
            onItemInstalled(plugin)
        } else {
            failed++
        }
    }
    return BatchInstallResult(installedCount = installed, failedCount = failed, cancelled = false)
}

@Composable
internal fun PluginSelectionCheckbox(
    checked: Boolean,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(6.dp)
    val bg = when {
        checked -> Color(0xFF00B8D4)
        enabled -> Color(0xFF0E1B2A)
        else -> Color(0xFF101822)
    }
    val borderColor = when {
        checked -> Color(0xFF55E6FF)
        enabled -> Color(0xFF47627E)
        else -> Color(0xFF263445)
    }
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(shape)
            .background(bg)
            .border(1.5.dp, borderColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = Color(0xFF061520),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PluginSelectableCard(
    isTv: Boolean,
    title: String,
    summary: String,
    checked: Boolean,
    selectable: Boolean,
    statusBadge: String? = null,
    statusBadgeColor: Color = Color(0xFF80B9D4),
    onToggle: () -> Unit,
    leftMenuFocusRequester: FocusRequester?,
    rightActionFocusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val baseContainer = when {
        checked -> Color(0xFF16324A)
        selectable -> Color(0xFF131A26)
        else -> Color(0xFF0F1621)
    }
    val baseBorder = when {
        checked -> Color(0xFF33B5CC)
        selectable -> Color(0xFF24344A)
        else -> Color(0xFF1C2838)
    }
    val rowContent: @Composable (Boolean) -> Unit = { focused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 12.dp else 10.dp, vertical = if (isTv) 10.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PluginSelectionCheckbox(checked = checked, enabled = selectable)
            CompactSourceDetails(
                title = title,
                summary = summary,
                titleLabel = statusBadge,
                titleLabelColor = statusBadgeColor,
                modifier = Modifier.weight(1f),
                summaryColor = if (selectable || focused) Color(0xFFB0BDCC) else Color(0xFF6B7E94),
            )
        }
    }

    if (isTv && selectable) {
        var focused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = onToggle,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = baseContainer,
                focusedContainerColor = Color(0xFF1D3B56),
            ),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .semantics { selected = checked }
                .onFocusChanged { focused = it.isFocused }
                .focusProperties {
                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                    if (rightActionFocusRequester != null) right = rightActionFocusRequester
                }
                .onDpadClick(onToggle)
                .border(
                    BorderStroke(
                        if (focused) 2.dp else 1.dp,
                        if (focused) EmirFocusBorder else baseBorder,
                    ),
                    shape,
                ),
        ) {
            rowContent(focused)
        }
    } else if (!isTv && selectable) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(shape)
                .background(baseContainer)
                .border(1.dp, baseBorder, shape)
                .semantics { selected = checked }
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.CenterStart,
        ) {
            rowContent(false)
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = if (isTv) 48.dp else 44.dp)
                .clip(shape)
                .background(baseContainer)
                .border(1.dp, baseBorder, shape),
            contentAlignment = Alignment.CenterStart,
        ) {
            rowContent(false)
        }
    }
}

@Composable
internal fun PluginBulkSelectionBar(
    isTv: Boolean,
    selectedCount: Int,
    allVisibleSelected: Boolean,
    hasVisibleSelectable: Boolean,
    confirmLabel: String,
    confirmIcon: ImageVector,
    confirmColor: Color,
    confirmProminent: Boolean,
    progress: BatchInstallProgress? = null,
    onToggleSelectVisible: () -> Unit,
    onConfirm: () -> Unit,
    onCancelSelection: () -> Unit,
    onStopProgress: (() -> Unit)? = null,
    primaryActionFocusRequester: FocusRequester = remember { FocusRequester() },
    upFocusRequester: FocusRequester? = null,
    leftMenuFocusRequester: FocusRequester? = null,
) {
    val compactPortrait = !isTv && LocalConfiguration.current.screenWidthDp < 520
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF132436))
            .border(1.dp, Color(0xFF2B4664), shape)
            .padding(horizontal = if (isTv) 12.dp else 8.dp, vertical = if (isTv) 8.dp else 6.dp)
            .testTag("plugin_bulk_bar"),
    ) {
        if (progress != null) {
            LaunchedEffect(isTv) {
                if (isTv) runCatching { primaryActionFocusRequester.requestFocus() }
            }
            val fraction = if (progress.total > 0) {
                (progress.currentIndex.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
            } else 0f
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(
                            R.string.settings_plugin_bulk_installing_progress,
                            progress.currentIndex,
                            progress.total,
                            progress.currentName,
                        ),
                        color = Color.White,
                        fontSize = if (isTv) 13.sp else 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("plugin_bulk_progress_text"),
                    )
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = Color(0xFF00E5FF),
                        trackColor = Color(0xFF1F364E),
                    )
                }
                if (onStopProgress != null) {
                    TvActionBtn(
                        isTv = isTv,
                        text = stringResource(R.string.settings_action_stop),
                        icon = Icons.Default.Close,
                        color = Color(0xFFFF7777),
                        onClick = onStopProgress,
                        leftMenuFocusRequester = leftMenuFocusRequester,
                        modifier = Modifier
                            .focusRequester(primaryActionFocusRequester)
                            .testTag("plugin_bulk_stop"),
                    )
                }
            }
            return@Box
        }

        val selectVisibleLabel = stringResource(
            when {
                allVisibleSelected && compactPortrait -> R.string.settings_action_clear
                allVisibleSelected -> R.string.settings_plugin_bulk_clear_selection
                compactPortrait -> R.string.settings_plugin_bulk_select_all
                else -> R.string.settings_plugin_bulk_select_visible
            }
        )
        val statusText = if (selectedCount > 0) {
            stringResource(R.string.settings_plugin_bulk_selected_count, selectedCount)
        } else {
            stringResource(R.string.settings_plugin_bulk_select_prompt)
        }
        val confirmTextWithCount = stringResource(R.string.settings_label_with_count, confirmLabel, selectedCount)
        val cancelLabel = stringResource(R.string.settings_action_cancel)
        val confirmEnabled = selectedCount > 0
        val confirmFocusModifier = if (confirmEnabled) {
            Modifier.focusRequester(primaryActionFocusRequester)
        } else {
            Modifier
        }
        val selectAllFocusModifier = if (!confirmEnabled) {
            Modifier.focusRequester(primaryActionFocusRequester)
        } else {
            Modifier
        }
        val upModifier = if (isTv && upFocusRequester != null) {
            Modifier.focusProperties { up = upFocusRequester }
        } else {
            Modifier
        }

        if (compactPortrait) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = statusText,
                        color = if (selectedCount > 0) Color(0xFF55D9EC) else Color(0xFFB0BDCC),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 4.dp).testTag("plugin_bulk_count"),
                    )
                    TvActionBtn(
                        isTv = false,
                        text = selectVisibleLabel,
                        icon = Icons.Default.Check,
                        color = Color(0xFF80B9D4),
                        onClick = onToggleSelectVisible,
                        leftMenuFocusRequester = null,
                        enabled = hasVisibleSelectable,
                        modifier = Modifier.testTag("plugin_bulk_select_visible"),
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TvActionBtn(
                        isTv = false,
                        text = cancelLabel,
                        icon = Icons.Default.Close,
                        color = Color(0xFFB0BDCC),
                        onClick = onCancelSelection,
                        leftMenuFocusRequester = null,
                        modifier = Modifier.testTag("plugin_bulk_cancel"),
                    )
                    TvActionBtn(
                        isTv = false,
                        text = confirmTextWithCount,
                        icon = confirmIcon,
                        color = confirmColor,
                        onClick = onConfirm,
                        leftMenuFocusRequester = null,
                        enabled = confirmEnabled,
                        prominent = confirmProminent,
                        modifier = Modifier.testTag("plugin_bulk_confirm"),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = statusText,
                    color = if (selectedCount > 0) Color(0xFF55D9EC) else Color(0xFFB0BDCC),
                    fontSize = if (isTv) 13.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("plugin_bulk_count"),
                )
                TvActionBtn(
                    isTv = isTv,
                    text = selectVisibleLabel,
                    icon = Icons.Default.Check,
                    color = Color(0xFF80B9D4),
                    onClick = onToggleSelectVisible,
                    leftMenuFocusRequester = leftMenuFocusRequester,
                    enabled = hasVisibleSelectable,
                    modifier = selectAllFocusModifier
                        .then(upModifier)
                        .testTag("plugin_bulk_select_visible"),
                )
                TvActionBtn(
                    isTv = isTv,
                    text = confirmTextWithCount,
                    icon = confirmIcon,
                    color = confirmColor,
                    onClick = onConfirm,
                    leftMenuFocusRequester = null,
                    enabled = confirmEnabled,
                    prominent = confirmProminent,
                    modifier = confirmFocusModifier
                        .then(upModifier)
                        .testTag("plugin_bulk_confirm"),
                )
                TvActionBtn(
                    isTv = isTv,
                    text = cancelLabel,
                    icon = Icons.Default.Close,
                    color = Color(0xFFB0BDCC),
                    onClick = onCancelSelection,
                    leftMenuFocusRequester = null,
                    modifier = upModifier.testTag("plugin_bulk_cancel"),
                )
            }
        }
    }
}
