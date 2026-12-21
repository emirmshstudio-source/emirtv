package com.example.emirtv.ui.screens.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.PluginIdentity
import com.example.emirtv.plugin.RepositoryManager
import com.example.emirtv.plugin.isPluginUpdateAvailable
import com.example.emirtv.plugin.model.PluginRepo
import com.example.emirtv.plugin.model.SitePlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun AvailablePluginsList(
    isTv: Boolean,
    remotePlugins: List<SitePlugin>,
    installedPackages: List<SitePlugin>,
    savedRepos: List<PluginRepo> = emptyList(),
    selectedTypeFilter: PluginTypeFilter = PluginTypeFilter.ALL,
    onSelectTypeFilter: (PluginTypeFilter) -> Unit = {},
    selectedRepoFilter: String? = null,
    onSelectRepoFilter: ((String?) -> Unit)? = null,
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    isScanning: Boolean,
    context: Context,
    coroutineScope: CoroutineScope,
    onPluginInstalled: (() -> Unit)?,
    onFeedback: ((String) -> Unit)?,
    leftMenuFocusRequester: FocusRequester?,
    updatesBusy: Boolean,
    onUpdate: (SitePlugin) -> Unit,
    searchFocusRequester: FocusRequester = remember { FocusRequester() },
    closeFocusRequester: FocusRequester? = null,
    onClose: (() -> Unit)? = null,
    isActive: (SitePlugin) -> Boolean = { false },
    canActivate: (SitePlugin) -> Boolean = { false },
    onActivate: ((SitePlugin) -> Unit)? = null,
    hasSettings: (SitePlugin) -> Boolean = { false },
    onSettings: ((SitePlugin) -> Unit)? = null,
    canUninstall: (SitePlugin) -> Boolean = { !it.isBuiltIn },
    onUninstall: ((SitePlugin) -> Unit)? = null,
    selectionMode: Boolean? = null,
    onSelectionModeChange: ((Boolean) -> Unit)? = null,
    installPlugin: suspend (SitePlugin) -> Result<Unit> = { RepositoryManager.installPlugin(context, it).map { } },
) {
    var localSearchQuery by rememberSaveable { mutableStateOf("") }
    var localRepoFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var localSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedKeys by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    var batchProgress by remember { mutableStateOf<BatchInstallProgress?>(null) }
    var batchJob by remember { mutableStateOf<Job?>(null) }
    val activeSelectionMode = if (onSelectionModeChange != null && selectionMode != null) selectionMode else localSelectionMode
    val updateSelectionMode: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            batchJob?.cancel()
            batchJob = null
            batchProgress = null
            selectedKeys = emptySet()
        }
        if (onSelectionModeChange != null) onSelectionModeChange(enabled) else localSelectionMode = enabled
    }
    LaunchedEffect(activeSelectionMode) {
        if (!activeSelectionMode) {
            batchJob?.cancel()
            batchJob = null
            batchProgress = null
            selectedKeys = emptySet()
        }
    }
    val activeSearchQuery = if (onSearchQueryChange != null) searchQuery.orEmpty() else localSearchQuery
    val updateSearchQuery: (String) -> Unit = onSearchQueryChange ?: { localSearchQuery = it }
    val activeRepoFilter = if (onSelectRepoFilter != null) selectedRepoFilter else localRepoFilter
    val updateRepoFilter: (String?) -> Unit = onSelectRepoFilter ?: { localRepoFilter = it }
    val repo = savedRepos.firstOrNull { RepositoryManager.matchesRepository(it.url, activeRepoFilter) }
    val repoFocus = remember { FocusRequester() }
    val selectToggleFocus = remember { FocusRequester() }
    val categoryFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }
    val bulkActionFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val filteredPlugins = remember(remotePlugins, selectedTypeFilter, activeSearchQuery, repo?.url) {
        val query = activeSearchQuery.trim()
        remotePlugins.filter { repo == null || RepositoryManager.matchesRepository(it.repositoryUrl, repo.url) }
            .filter { it.matchesFilter(selectedTypeFilter) }
            .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) ||
                it.description?.contains(query, ignoreCase = true) == true }
    }
    val pluginKey: (SitePlugin) -> String = { it.url ?: it.id }
    val isInstallable: (SitePlugin) -> Boolean = { plugin ->
        plugin.status != 0 &&
            !plugin.url.isNullOrBlank() &&
            installedPackages.none { PluginIdentity.matches(plugin, it) }
    }
    val allInstallablePlugins = remember(remotePlugins, installedPackages) {
        remotePlugins.filter(isInstallable)
    }
    val visibleSelectableKeys = remember(filteredPlugins, installedPackages) {
        filteredPlugins.filter(isInstallable).map(pluginKey)
    }
    val validSelectedPlugins = remember(selectedKeys, allInstallablePlugins) {
        allInstallablePlugins.filter { pluginKey(it) in selectedKeys }
    }
    val firstSelectableIndex = remember(filteredPlugins, installedPackages) {
        filteredPlugins.indexOfFirst(isInstallable)
    }
    val hasFocusableCardAction: (SitePlugin) -> Boolean = { plugin ->
        val installed = installedPackages.firstOrNull { PluginIdentity.matches(plugin, it) }
        if (installed == null) {
            plugin.status != 0
        } else {
            val isDisabled = plugin.status == 0
            val hasUpdate = isPluginUpdateAvailable(installed, plugin)
            val active = isActive(installed)
            val showActivate = !isDisabled && !active && canActivate(installed) && onActivate != null
            val showSettings = !isDisabled && hasSettings(installed) && onSettings != null
            val showUninstall = canUninstall(installed) && onUninstall != null
            (!isDisabled && hasUpdate) || showActivate || showSettings || showUninstall
        }
    }
    val firstFocusableIndexOverall = if (activeSelectionMode) {
        firstSelectableIndex
    } else {
        filteredPlugins.indexOfFirst(hasFocusableCardAction)
    }
    val firstVisibleFocusIndex by remember(filteredPlugins, installedPackages, activeSelectionMode) {
        derivedStateOf {
            if (filteredPlugins.isEmpty()) return@derivedStateOf -1
            val start = (listState.layoutInfo.visibleItemsInfo.firstOrNull { it.offset >= 0 }?.index
                ?: listState.firstVisibleItemIndex).coerceIn(0, filteredPlugins.lastIndex)
            val predicate = if (activeSelectionMode) isInstallable else hasFocusableCardAction
            (start until filteredPlugins.size).firstOrNull { predicate(filteredPlugins[it]) }
                ?: (0 until start).lastOrNull { predicate(filteredPlugins[it]) }
                ?: -1
        }
    }
    val hasResults = !isScanning && firstVisibleFocusIndex >= 0
    val batchBusy = batchProgress != null || updatesBusy

    var pendingRefocus by remember { mutableStateOf<CatalogRefocusTarget?>(null) }
    val pendingRefocusRequester = remember { FocusRequester() }
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(selectedTypeFilter, activeRepoFilter, activeSearchQuery, activeSelectionMode) {
        pendingRefocus = null
    }
    val pendingPlugin = pendingRefocus?.let { target -> filteredPlugins.firstOrNull { pluginKey(it) == target.key } }
    val pendingInstalled = pendingPlugin?.let { plugin -> installedPackages.firstOrNull { PluginIdentity.matches(plugin, it) } }
    val pendingTargetReady = pendingRefocus != null && pendingPlugin != null &&
        (pendingRefocus?.expectInstalled == null || (pendingInstalled != null) == pendingRefocus?.expectInstalled) &&
        (pendingRefocus?.expectActive == null || (pendingInstalled != null && isActive(pendingInstalled)) == pendingRefocus?.expectActive)
    LaunchedEffect(pendingRefocus, pendingTargetReady) {
        if (!isTv || pendingRefocus == null) return@LaunchedEffect
        if (pendingPlugin == null) {
            pendingRefocus = null
            return@LaunchedEffect
        }
        if (pendingTargetReady) {
            snapshotFlow { windowInfo.isWindowFocused }.first { it }
            withFrameNanos { }
            runCatching { pendingRefocusRequester.requestFocus() }
            pendingRefocus = null
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PluginListToolbar(
            isTv = isTv,
            searchQuery = activeSearchQuery,
            onSearchQueryChange = updateSearchQuery,
            savedRepos = savedRepos,
            repoPlugins = remotePlugins,
            selectedRepo = repo,
            onSelectRepo = { selected ->
                if (activeRepoFilter != selected?.url) {
                    updateRepoFilter(selected?.url)
                    listState.requestScrollToItem(0)
                }
            },
            searchFocusRequester = searchFocusRequester,
            repoFocusRequester = repoFocus,
            categoryFocusRequester = categoryFocus,
            closeFocusRequester = closeFocusRequester,
            leftMenuFocusRequester = leftMenuFocusRequester,
            onClose = onClose,
            showSelectionToggle = !isScanning && (allInstallablePlugins.isNotEmpty() || activeSelectionMode),
            selectionMode = activeSelectionMode,
            onToggleSelectionMode = {
                if (batchProgress == null) {
                    updateSelectionMode(!activeSelectionMode)
                }
            },
            selectionToggleFocusRequester = selectToggleFocus,
            selectionToggleTag = "plugin_catalog_select_toggle",
        )
        CatalogCategoryStrip(
            isTv = isTv, selected = selectedTypeFilter,
            onSelect = { type ->
                if (type != selectedTypeFilter) {
                    onSelectTypeFilter(type)
                    listState.requestScrollToItem(0)
                }
            },
            selectedFocus = categoryFocus, searchFocus = searchFocusRequester,
            resultsFocus = firstActionFocus.takeIf { hasResults }, leftMenuFocus = leftMenuFocusRequester,
        )
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).testTag("plugin_catalog_list"),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when {
                isScanning -> item { CatalogMessage(stringResource(R.string.settings_plugin_scanning)) }
                remotePlugins.isEmpty() -> item { CatalogMessage(stringResource(R.string.settings_plugin_catalog_empty)) }
                filteredPlugins.isEmpty() -> item {
                    CatalogMessage(
                        if (activeSearchQuery.isNotBlank()) {
                            stringResource(R.string.settings_plugin_search_empty, activeSearchQuery)
                        } else {
                            stringResource(R.string.settings_plugin_catalog_filter_empty)
                        }
                    )
                }
                else -> itemsIndexed(filteredPlugins, key = { _, plugin -> plugin.url ?: plugin.id }) { index, plugin ->
                    val installed = installedPackages.firstOrNull { PluginIdentity.matches(plugin, it) }
                    val repoName = savedRepos.firstOrNull { RepositoryManager.matchesRepository(it.url, plugin.repositoryUrl) }?.name
                    if (activeSelectionMode) {
                        val key = pluginKey(plugin)
                        val selectable = installed == null && plugin.status != 0 && !plugin.url.isNullOrBlank() && batchProgress == null
                        val checked = key in selectedKeys && installed == null
                        val badge = when {
                            installed != null -> stringResource(R.string.settings_plugin_status_installed)
                            plugin.status == 0 -> stringResource(R.string.settings_plugin_status_disabled)
                            else -> repoName
                        }
                        val badgeColor = when {
                            installed != null -> Color(0xFF00E676)
                            plugin.status == 0 -> Color(0xFFFFB4AB)
                            else -> Color(0xFF80B9D4)
                        }
                        val badges = plugin.getTypeBadges()
                        val summary = listOfNotNull(
                            badges.joinToString(" / ").ifEmpty { null },
                            plugin.description?.takeIf { it.isNotBlank() }
                                ?: if (plugin.version >= 0) "v${plugin.version}" else null,
                        ).joinToString(" · ")
                        val cardFocusMod = Modifier
                            .then(if (index == firstVisibleFocusIndex) Modifier.focusRequester(firstActionFocus) else Modifier)
                            .then(if (index == firstSelectableIndex) Modifier.focusProperties { up = categoryFocus } else Modifier)
                        PluginSelectableCard(
                            isTv = isTv,
                            title = plugin.name,
                            summary = summary,
                            checked = checked,
                            selectable = selectable,
                            statusBadge = badge,
                            statusBadgeColor = badgeColor,
                            onToggle = {
                                if (selectable) {
                                    selectedKeys = togglePluginSelection(selectedKeys, key)
                                }
                            },
                            leftMenuFocusRequester = leftMenuFocusRequester,
                            rightActionFocusRequester = bulkActionFocus,
                            modifier = cardFocusMod.testTag("plugin_select_${plugin.id}"),
                        )
                    } else {
                        val key = pluginKey(plugin)
                        val cardActionMod = Modifier
                            .then(if (index == firstVisibleFocusIndex) Modifier.focusRequester(firstActionFocus) else Modifier)
                            .then(if (isTv && pendingRefocus?.key == key) Modifier.focusRequester(pendingRefocusRequester) else Modifier)
                            .then(if (index == firstFocusableIndexOverall) Modifier.focusProperties { up = categoryFocus } else Modifier)
                        val cardSecondaryMod = if (index == firstFocusableIndexOverall) {
                            Modifier.focusProperties { up = categoryFocus }
                        } else {
                            Modifier
                        }
                        PluginCatalogCard(
                            isTv, plugin, installed, repoName, batchBusy,
                            onUpdate = { if (installed != null) onUpdate(plugin.copy(id = installed.id)) },
                            onInstall = {
                                coroutineScope.launch {
                                    if (plugin.url != null) {
                                        onFeedback?.invoke(AppStrings.get(context, R.string.settings_plugin_downloading_feedback, plugin.name))
                                        val result = installPlugin(plugin)
                                        if (result.isSuccess) {
                                            if (isTv) {
                                                pendingRefocus = CatalogRefocusTarget(key, expectInstalled = true)
                                            }
                                            onPluginInstalled?.invoke()
                                            onFeedback?.invoke(AppStrings.get(context, R.string.settings_plugin_installed_feedback, plugin.name))
                                        } else {
                                            onFeedback?.invoke(
                                                AppStrings.get(
                                                    context,
                                                    R.string.settings_plugin_install_failed_feedback,
                                                    plugin.name,
                                                    RepositoryManager.formatInstallError(result.exceptionOrNull()),
                                                )
                                            )
                                        }
                                    }
                                }
                            },
                            leftMenuFocusRequester = leftMenuFocusRequester,
                            actionModifier = cardActionMod,
                            isActive = installed != null && isActive(installed),
                            canActivate = installed != null && canActivate(installed),
                            onActivate = if (installed != null && onActivate != null) {
                                {
                                    if (isTv) {
                                        pendingRefocus = CatalogRefocusTarget(key, expectActive = true)
                                    }
                                    onActivate(installed)
                                }
                            } else null,
                            hasSettings = installed != null && hasSettings(installed),
                            onSettings = if (installed != null && onSettings != null) {
                                { onSettings(installed) }
                            } else null,
                            canUninstall = installed != null && canUninstall(installed),
                            onUninstall = if (installed != null && onUninstall != null) {
                                {
                                    if (isTv) {
                                        pendingRefocus = CatalogRefocusTarget(key, expectInstalled = false)
                                    }
                                    onUninstall(installed)
                                }
                            } else null,
                            secondaryActionModifier = cardSecondaryMod,
                        )
                    }
                }
            }
        }
        if (activeSelectionMode) {
            PluginBulkSelectionBar(
                isTv = isTv,
                selectedCount = validSelectedPlugins.size,
                allVisibleSelected = areAllVisibleSelected(selectedKeys, visibleSelectableKeys),
                hasVisibleSelectable = visibleSelectableKeys.isNotEmpty() && batchProgress == null,
                confirmLabel = stringResource(
                    if (isTv) R.string.settings_plugin_bulk_install_selected else R.string.settings_action_install_short
                ),
                confirmIcon = Icons.Default.Add,
                confirmColor = Color.White,
                confirmProminent = true,
                progress = batchProgress,
                onToggleSelectVisible = {
                    selectedKeys = toggleSelectAllVisible(selectedKeys, visibleSelectableKeys)
                },
                onConfirm = {
                    if (batchProgress != null || validSelectedPlugins.isEmpty()) return@PluginBulkSelectionBar
                    val targets = validSelectedPlugins
                    var installedSoFar = 0
                    batchJob = coroutineScope.launch {
                        try {
                            val result = runBatchPluginInstall(
                                plugins = targets,
                                installOne = installPlugin,
                                onProgress = { batchProgress = it },
                                onItemInstalled = {
                                    installedSoFar++
                                    onPluginInstalled?.invoke()
                                },
                            )
                            batchProgress = null
                            batchJob = null
                            updateSelectionMode(false)
                            onFeedback?.invoke(formatBatchInstallSummary(result))
                            if (isTv) runCatching { searchFocusRequester.requestFocus() }
                        } catch (cancelled: CancellationException) {
                            batchProgress = null
                            batchJob = null
                            onFeedback?.invoke(
                                formatBatchInstallSummary(
                                    BatchInstallResult(
                                        installedCount = installedSoFar,
                                        failedCount = 0,
                                        cancelled = true,
                                    )
                                )
                            )
                            throw cancelled
                        }
                    }
                },
                onCancelSelection = {
                    updateSelectionMode(false)
                    if (isTv) runCatching { searchFocusRequester.requestFocus() }
                },
                onStopProgress = {
                    batchJob?.cancel()
                },
                primaryActionFocusRequester = bulkActionFocus,
                upFocusRequester = firstActionFocus.takeIf { hasResults },
                leftMenuFocusRequester = leftMenuFocusRequester,
            )
        }
    }
}

private data class CatalogRefocusTarget(
    val key: String,
    val expectInstalled: Boolean? = null,
    val expectActive: Boolean? = null,
)

@Composable
private fun CatalogMessage(message: String) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, color = Color(0xFFB0BDCC), fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}
