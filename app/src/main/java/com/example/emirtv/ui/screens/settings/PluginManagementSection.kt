package com.example.emirtv.ui.screens.settings

import com.example.emirtv.ui.theme.EmirCardSurface
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Refresh
import com.example.emirtv.R
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.plugin.CloudPluginUpdates
import com.example.emirtv.plugin.availablePluginUpdates
import com.example.emirtv.plugin.PluginIdentity
import com.example.emirtv.plugin.PluginManager
import com.example.emirtv.plugin.RepositoryManager
import com.example.emirtv.plugin.model.PluginRepo
import com.example.emirtv.plugin.model.SitePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PluginSubTab(
    @get:StringRes val labelResId: Int,
    @get:StringRes val titleResId: Int,
    val iconResId: Int? = null,
    val iconVector: ImageVector? = null,
) {
    INSTALLED(
        labelResId = R.string.settings_plugin_tab_installed_label,
        titleResId = R.string.settings_plugin_tab_installed_title,
        iconResId = R.drawable.ic_repository_layers,
    ),
    AVAILABLE(
        labelResId = R.string.settings_plugin_tab_catalog_label,
        titleResId = R.string.settings_plugin_tab_catalog_title,
        iconResId = R.drawable.ic_catalog_grid,
    ),
    REPOS(
        labelResId = R.string.settings_plugin_tab_repos_label,
        titleResId = R.string.settings_plugin_tab_repos_title,
        iconResId = R.drawable.ic_extension,
    ),
    UPDATES(
        labelResId = R.string.settings_plugin_tab_updates_label,
        titleResId = R.string.settings_plugin_tab_updates_title,
        iconVector = Icons.Default.Refresh,
    );

    val label: String get() = AppStrings.get(labelResId)
    val title: String get() = AppStrings.get(titleResId)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PluginManagementSection(
    isTv: Boolean,
    playlists: List<PlaylistEntity>,
    activePlaylist: PlaylistEntity?,
    activeMediaExtensionId: String? = null,
    onSelectPlaylist: (String) -> Unit,
    onSelectExtension: ((String) -> Unit)? = null,
    onFeedback: ((String) -> Unit)? = null,
    onUninstallPlugin: ((providerId: String) -> Unit)? = null,
    onPluginInstalled: (() -> Unit)? = null,
    providersTick: Int = 0,
    onAddPlaylist: (
        name: String,
        type: PlaylistType,
        url: String?,
        serverUrl: String?,
        username: String?,
        password: String?,
    ) -> Unit,
    firstItemFocusRequester: FocusRequester? = null,
    leftMenuFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var openSection by rememberSaveable { mutableStateOf<PluginSubTab?>(null) }
    var closedSection by remember { mutableStateOf<PluginSubTab?>(null) }
    var installedTypeFilter by rememberSaveable { mutableStateOf(PluginTypeFilter.ALL) }
    var installedRepoFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var installedSearchQuery by rememberSaveable { mutableStateOf("") }
    var catalogTypeFilter by rememberSaveable { mutableStateOf(PluginTypeFilter.ALL) }
    var catalogRepoFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var catalogSearchQuery by rememberSaveable { mutableStateOf("") }
    var catalogSelectionMode by rememberSaveable { mutableStateOf(false) }
    var installedSelectionMode by rememberSaveable { mutableStateOf(false) }
    var returnToReposOnCatalogClose by rememberSaveable { mutableStateOf(false) }
    var restorePluginActionFocus by remember { mutableStateOf(false) }
    val sectionState = rememberSaveableStateHolder()
    val sectionFocus = remember(firstItemFocusRequester) {
        mapOf(
            PluginSubTab.INSTALLED to (firstItemFocusRequester ?: FocusRequester()),
            PluginSubTab.AVAILABLE to FocusRequester(),
            PluginSubTab.REPOS to FocusRequester(),
            PluginSubTab.UPDATES to FocusRequester(),
        )
    }
    val hostWindowInfo = LocalWindowInfo.current
    LaunchedEffect(closedSection, openSection, hostWindowInfo) {
        if (openSection == null && closedSection != null) {
            if (isTv) {
                snapshotFlow { hostWindowInfo.isWindowFocused }.first { it }
                closedSection?.let { runCatching { sectionFocus.getValue(it).requestFocus() } }
            }
            closedSection = null
        }
    }
    var pluginToUninstall by remember { mutableStateOf<String?>(null) }
    var pluginsToBulkUninstall by remember { mutableStateOf<List<String>>(emptyList()) }
    var repoToDelete by remember { mutableStateOf<PluginRepo?>(null) }
    var restoreReposFocus by remember { mutableStateOf(false) }
    var packageRevision by remember { mutableStateOf(0) }

    val registeredProviders = remember(providersTick, playlists, packageRevision) {
        PluginManager.getRegisteredProviders()
    }
    val installedPackages = remember(providersTick, packageRevision) {
        PluginManager.getInstalledPlugins(context)
    }
    val fileBasedPluginIds = remember(providersTick, packageRevision) {
        registeredProviders.filter { PluginManager.isFileBasedPlugin(context, it.id) }.map { it.id }.toSet()
    }

    var savedRepos by remember { mutableStateOf(RepositoryManager.getRepositories(context)) }
    var repoUrlInput by rememberSaveable { mutableStateOf("") }
    var addRepoOpen by rememberSaveable { mutableStateOf(false) }
    var addingRepo by remember { mutableStateOf(false) }
    var repoAddError by remember { mutableStateOf<String?>(null) }
    var remotePlugins by remember { mutableStateOf<List<SitePlugin>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var autoUpdates by remember { mutableStateOf(CloudPluginUpdates.isEnabled(context)) }
    var refreshTrigger by remember { mutableStateOf(0) }
    val updateBusy by CloudPluginUpdates.busy.collectAsState()
    var installing by remember { mutableStateOf(false) }
    var checkIncomplete by remember { mutableStateOf(false) }
    var failedRepoErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    val updates = remember(installedPackages, remotePlugins) { availablePluginUpdates(installedPackages, remotePlugins) }
    val actionsBusy = isScanning || updateBusy || installing
    val installUpdates: (List<SitePlugin>) -> Unit = { candidates ->
        if (!isScanning && !updateBusy && !installing && candidates.isNotEmpty()) {
            installing = true
            coroutineScope.launch {
                try {
                    val report = CloudPluginUpdates.installNow(context, candidates)
                    packageRevision++
                    onPluginInstalled?.invoke()
                    updateMessage = if (report.failures.isEmpty()) {
                        AppStrings.plural(context, R.plurals.settings_plugin_updated_count, report.updated, report.updated)
                    } else {
                        AppStrings.plural(
                            context,
                            R.plurals.settings_plugin_updated_with_failures,
                            report.updated,
                            report.updated,
                            report.failures.size,
                            report.failures.first(),
                        )
                    }
                    onFeedback?.invoke(updateMessage.orEmpty())
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    updateMessage = AppStrings.get(context, R.string.settings_plugin_update_failed, error.message.orEmpty())
                } finally { installing = false }
            }
        }
    }

    // Tüm kayıtlı depoların eklentilerini tek bir havuzda birleştirerek çeker
    LaunchedEffect(savedRepos, refreshTrigger) {
        isScanning = true
        try {
            val check = CloudPluginUpdates.checkNow(context)
            remotePlugins = check.plugins
            failedRepoErrors = check.failedRepos
            checkIncomplete = check.failures.isNotEmpty()
            updateMessage = if (check.failures.isEmpty()) {
                AppStrings.plural(context, R.plurals.settings_plugin_updates_found, check.updates.size, check.updates.size)
            } else {
                AppStrings.plural(
                    context,
                    R.plurals.settings_plugin_updates_found_with_failures,
                    check.updates.size,
                    check.updates.size,
                    check.failures.size,
                    check.failures.first(),
                )
            }
            packageRevision++
            onPluginInstalled?.invoke()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            remotePlugins = emptyList()
            failedRepoErrors = emptyMap()
            checkIncomplete = true
            updateMessage = AppStrings.get(context, R.string.settings_plugin_update_check_failed, error.message.orEmpty())
        } finally { isScanning = false }
    }

    suspend fun saveRepositoryUrl(rawUrl: String, closeDialogOnSuccess: Boolean): Result<String> {
        val cleanUrl = rawUrl.trim()
        if (cleanUrl.isEmpty()) {
            return Result.failure(IllegalArgumentException(AppStrings.get(context, R.string.settings_plugin_repo_url_empty)))
        }
        if (addingRepo) {
            return Result.failure(IllegalStateException(AppStrings.get(context, R.string.settings_plugin_repo_scanning_busy)))
        }
        repoAddError = null
        addingRepo = true
        return try {
            val fetched = RepositoryManager.fetchRepoDetails(cleanUrl).getOrThrow()
            withContext(Dispatchers.IO) { PluginManager.updateRemoteStatus(context, fetched.plugins) }
            val saved = RepositoryManager.addRepo(context, fetched.repo.name, fetched.repo.url, fetched.repo.description)
            savedRepos = RepositoryManager.getRepositories(context)
            repoUrlInput = ""
            if (closeDialogOnSuccess) {
                addRepoOpen = false
            }
            refreshTrigger++
            onPluginInstalled?.invoke()
            val summary = AppStrings.plural(
                context,
                R.plurals.settings_plugin_repo_saved_feedback,
                fetched.plugins.size,
                saved.name,
                fetched.plugins.size,
            )
            onFeedback?.invoke(summary)
            Result.success(summary)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val msg = AppStrings.get(context, R.string.settings_plugin_repo_open_failed, error.message.orEmpty())
            repoAddError = msg
            Result.failure(IllegalStateException(msg, error))
        } finally {
            addingRepo = false
        }
    }

    fun addRepository() {
        val cleanUrl = repoUrlInput.trim()
        if (addingRepo || cleanUrl.isEmpty()) return
        coroutineScope.launch {
            saveRepositoryUrl(cleanUrl, closeDialogOnSuccess = true)
        }
    }

    PluginSectionMenu(
        isTv = isTv,
        installedCount = registeredProviders.size,
        availableCount = remotePlugins.size,
        repoCount = savedRepos.size,
        updateCount = updates.size,
        requesters = sectionFocus,
        leftMenuFocusRequester = leftMenuFocusRequester,
        onOpen = {
            returnToReposOnCatalogClose = false
            openSection = it
        },
        modifier = modifier,
    )

    openSection?.let { section ->
        sectionState.SaveableStateProvider(section.name) {
            val contentFocus = remember { FocusRequester() }
            val closeFocus = remember { FocusRequester() }
            val closeSection: () -> Unit = {
                if (section == PluginSubTab.AVAILABLE && catalogSelectionMode) {
                    catalogSelectionMode = false
                    if (isTv) runCatching { contentFocus.requestFocus() }
                } else if (section == PluginSubTab.INSTALLED && installedSelectionMode) {
                    installedSelectionMode = false
                    if (isTv) runCatching { contentFocus.requestFocus() }
                } else if (section == PluginSubTab.AVAILABLE && returnToReposOnCatalogClose) {
                    returnToReposOnCatalogClose = false
                    catalogRepoFilter = null
                    catalogSearchQuery = ""
                    catalogTypeFilter = PluginTypeFilter.ALL
                    openSection = PluginSubTab.REPOS
                } else {
                    closedSection = section
                    openSection = null
                }
            }
            val sectionTitle = stringResource(section.titleResId)
            PluginSectionWindow(
                isTv = isTv,
                title = when (section) {
                    PluginSubTab.AVAILABLE, PluginSubTab.INSTALLED -> null
                    PluginSubTab.REPOS -> stringResource(R.string.settings_label_with_count, sectionTitle, savedRepos.size)
                    PluginSubTab.UPDATES -> sectionTitle
                },
                closeFocus = closeFocus,
                initialFocus = contentFocus,
                onClose = closeSection,
                tag = "plugin_section_window",
                compact = section == PluginSubTab.REPOS || section == PluginSubTab.UPDATES,
                compactMaxWidth = if (isTv) 560.dp else 520.dp,
                headerAction = {
                    if (section == PluginSubTab.REPOS) {
                        AddRepositoryControl(
                            isTv = isTv, opened = addRepoOpen, value = repoUrlInput,
                            onValueChange = { repoUrlInput = it; repoAddError = null },
                            busy = addingRepo, error = repoAddError,
                            onOpen = { repoAddError = null; addRepoOpen = true },
                            onClose = { addRepoOpen = false },
                            onSave = ::addRepository,
                            buttonFocusRequester = contentFocus.takeIf { savedRepos.isEmpty() },
                            onQrRepoSubmitted = { rawUrl ->
                                repoUrlInput = rawUrl
                                saveRepositoryUrl(rawUrl, closeDialogOnSuccess = false)
                            },
                        )
                    }
                },
            ) {
                val sectionWindowInfo = LocalWindowInfo.current
                LaunchedEffect(pluginToUninstall, pluginsToBulkUninstall, restorePluginActionFocus) {
                    if (isTv && pluginToUninstall == null && pluginsToBulkUninstall.isEmpty() && restorePluginActionFocus) {
                        snapshotFlow { sectionWindowInfo.isWindowFocused }.first { it }
                        contentFocus.requestFocus()
                        restorePluginActionFocus = false
                    }
                }
                when (section) {
                    PluginSubTab.INSTALLED -> {
                        InstalledPluginsList(
                            isTv = isTv,
                            registeredProviders = registeredProviders,
                            installedPackages = installedPackages,
                            remotePlugins = remotePlugins,
                            isScanning = isScanning || checkIncomplete,
                            selectedTypeFilter = installedTypeFilter,
                            activeMediaExtensionId = activeMediaExtensionId,
                            fileBasedPluginIds = fileBasedPluginIds,
                            onSelectExtension = onSelectExtension,
                            onUninstallRequest = { pluginToUninstall = it },
                            onBulkUninstallRequest = { ids ->
                                if (ids.isNotEmpty()) pluginsToBulkUninstall = ids
                            },
                            selectionMode = installedSelectionMode,
                            onSelectionModeChange = { installedSelectionMode = it },
                            onFeedback = onFeedback,
                            context = context,
                            leftMenuFocusRequester = null,
                            updatesBusy = actionsBusy,
                            onUpdate = { installUpdates(listOf(it)) },
                            savedRepos = savedRepos,
                            onSelectTypeFilter = { installedTypeFilter = it },
                            selectedRepoFilter = installedRepoFilter,
                            onSelectRepoFilter = { installedRepoFilter = it },
                            searchQuery = installedSearchQuery,
                            onSearchQueryChange = { installedSearchQuery = it },
                            searchFocusRequester = contentFocus,
                            closeFocusRequester = closeFocus,
                            onClose = closeSection,
                        )
                    }
                    PluginSubTab.AVAILABLE -> {
                        val providersForPackage: (SitePlugin) -> List<com.example.emirtv.plugin.StreamProvider> = { pkg ->
                            resolvePackageProviders(pkg, registeredProviders, installedPackages)
                        }
                        AvailablePluginsList(
                            isTv = isTv,
                            remotePlugins = remotePlugins,
                            installedPackages = installedPackages,
                            savedRepos = savedRepos,
                            selectedTypeFilter = catalogTypeFilter,
                            onSelectTypeFilter = { catalogTypeFilter = it },
                            selectedRepoFilter = catalogRepoFilter,
                            onSelectRepoFilter = { catalogRepoFilter = it },
                            searchQuery = catalogSearchQuery,
                            onSearchQueryChange = { catalogSearchQuery = it },
                            searchFocusRequester = contentFocus,
                            closeFocusRequester = closeFocus,
                            onClose = closeSection,
                            isActive = { pkg ->
                                providersForPackage(pkg).any { it.id.equals(activeMediaExtensionId, ignoreCase = true) }
                            },
                            canActivate = { pkg ->
                                onSelectExtension != null && providersForPackage(pkg).isNotEmpty()
                            },
                            onActivate = onSelectExtension?.let { select ->
                                { pkg ->
                                    providersForPackage(pkg).firstOrNull()?.let { provider ->
                                        select(provider.id)
                                        onFeedback?.invoke(AppStrings.get(context, R.string.settings_plugin_activated_feedback, provider.name))
                                    }
                                }
                            },
                            hasSettings = { pkg ->
                                val targetId = providersForPackage(pkg).firstOrNull()?.id ?: pkg.id
                                PluginManager.hasSettings(targetId)
                            },
                            onSettings = { pkg ->
                                val targetId = providersForPackage(pkg).firstOrNull()?.id ?: pkg.id
                                PluginManager.openSettings(context, targetId).onFailure {
                                    onFeedback?.invoke(AppStrings.get(context, R.string.settings_error_open_settings, it.message.orEmpty()))
                                }
                            },
                            canUninstall = { pkg -> !pkg.isBuiltIn && PluginManager.isFileBasedPlugin(context, pkg.id) },
                            onUninstall = { pkg -> pluginToUninstall = pkg.id },
                            isScanning = isScanning,
                            context = context,
                            coroutineScope = coroutineScope,
                            onPluginInstalled = {
                                packageRevision++
                                onPluginInstalled?.invoke()
                            },
                            onFeedback = onFeedback,
                            leftMenuFocusRequester = null,
                            updatesBusy = actionsBusy,
                            onUpdate = { installUpdates(listOf(it)) },
                            selectionMode = catalogSelectionMode,
                            onSelectionModeChange = { catalogSelectionMode = it },
                        )
                    }
                    PluginSubTab.REPOS -> {
                        val reposWindowInfo = LocalWindowInfo.current
                        LaunchedEffect(repoToDelete, restoreReposFocus) {
                            if (isTv && repoToDelete == null && restoreReposFocus) {
                                snapshotFlow { reposWindowInfo.isWindowFocused }.first { it }
                                runCatching { contentFocus.requestFocus() }
                                    .onFailure { runCatching { closeFocus.requestFocus() } }
                                restoreReposFocus = false
                            }
                        }
                        val repoPluginCounts = remember(savedRepos, remotePlugins, isScanning) {
                            if (isScanning && remotePlugins.isEmpty()) emptyMap()
                            else savedRepos.associate { repo ->
                                repo.url to remotePlugins.count {
                                    RepositoryManager.matchesRepository(repo.url, it.repositoryUrl)
                                }
                            }
                        }
                        val failedRepoUrls = remember(savedRepos, failedRepoErrors) {
                            savedRepos.filter { repo ->
                                failedRepoErrors.keys.any { RepositoryManager.matchesRepository(repo.url, it) }
                            }.map { it.url }.toSet()
                        }
                        val hasMissingDefaultRepos = remember(savedRepos) {
                            RepositoryManager.missingDefaultRepos(savedRepos).isNotEmpty()
                        }
                        ReposSettingsList(
                            isTv = isTv,
                            savedRepos = savedRepos,
                            onOpenRepo = { repo ->
                                catalogSearchQuery = ""
                                catalogTypeFilter = PluginTypeFilter.ALL
                                catalogRepoFilter = repo.url
                                returnToReposOnCatalogClose = true
                                openSection = PluginSubTab.AVAILABLE
                            },
                            onDeleteRepo = { repo ->
                                repoToDelete = repo
                            },
                            leftMenuFocusRequester = null,
                            pluginCounts = repoPluginCounts,
                            failedRepos = failedRepoUrls,
                            isScanning = isScanning,
                            checkIncomplete = checkIncomplete,
                            showRestoreDefaults = hasMissingDefaultRepos,
                            onRestoreDefaults = {
                                val restored = RepositoryManager.restoreDefaultRepos(context)
                                savedRepos = RepositoryManager.getRepositories(context)
                                if (restored > 0) {
                                    isScanning = true
                                    refreshTrigger++
                                    onFeedback?.invoke(AppStrings.get(context, R.string.settings_plugin_repos_restored_feedback))
                                }
                                if (isTv) restoreReposFocus = true
                            },
                            firstRepoFocusRequester = contentFocus.takeIf { savedRepos.isNotEmpty() },
                            upFocusRequester = closeFocus,
                        )
                    }
                    PluginSubTab.UPDATES -> {
                        PluginUpdatesContent(
                            isTv = isTv,
                            autoUpdates = autoUpdates,
                            onToggleAutoUpdates = { enabled ->
                                val previous = autoUpdates
                                autoUpdates = enabled
                                coroutineScope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) { CloudPluginUpdates.setEnabled(context, enabled) }
                                    }.onFailure {
                                        autoUpdates = previous
                                        onFeedback?.invoke(AppStrings.get(context, R.string.settings_plugin_auto_update_save_failed))
                                    }
                                }
                            },
                            busy = actionsBusy,
                            updates = updates,
                            installedPackages = installedPackages,
                            savedRepos = savedRepos,
                            message = updateMessage,
                            onCheck = { if (!actionsBusy) { isScanning = true; refreshTrigger++ } },
                            onUpdateAll = { installUpdates(updates) },
                            onUpdateOne = { candidate -> installUpdates(listOf(candidate)) },
                            firstButtonFocusRequester = contentFocus,
                        )
                    }
                }
            }
        }
    }

    repoToDelete?.let { repo ->
        DeleteRepositoryDialog(
            isTv = isTv,
            repo = repo,
            onConfirm = {
                if (RepositoryManager.removeRepo(context, repo.url)) {
                    savedRepos = RepositoryManager.getRepositories(context)
                    if (RepositoryManager.matchesRepository(catalogRepoFilter, repo.url)) {
                        catalogRepoFilter = null
                    }
                    if (RepositoryManager.matchesRepository(installedRepoFilter, repo.url)) {
                        installedRepoFilter = null
                    }
                    refreshTrigger++
                    onFeedback?.invoke(AppStrings.get(context, R.string.settings_plugin_repo_deleted_feedback, repo.name))
                }
                restoreReposFocus = true
                repoToDelete = null
            },
            onDismiss = { repoToDelete = null },
        )
    }

    pluginToUninstall?.let { targetId ->
        val displayName = registeredProviders.firstOrNull { it.id.equals(targetId, ignoreCase = true) }?.name
            ?: installedPackages.firstOrNull { it.id.equals(targetId, ignoreCase = true) }?.name
            ?: targetId
        ConfirmDeleteDialog(
            isTv = isTv,
            title = stringResource(R.string.settings_plugin_uninstall_dialog_title),
            message = stringResource(R.string.settings_plugin_uninstall_dialog_message, displayName),
            confirmText = stringResource(R.string.settings_action_remove),
            tagPrefix = "plugin_uninstall",
            onConfirm = {
                onUninstallPlugin?.invoke(targetId)
                packageRevision++
                restorePluginActionFocus = true
                pluginToUninstall = null
                onFeedback?.invoke(AppStrings.get(context, R.string.settings_plugin_uninstalled_feedback, displayName))
            },
            onDismiss = {
                restorePluginActionFocus = true
                pluginToUninstall = null
            },
        )
    }

    if (pluginsToBulkUninstall.isNotEmpty()) {
        val count = pluginsToBulkUninstall.size
        ConfirmDeleteDialog(
            isTv = isTv,
            title = stringResource(R.string.settings_plugin_bulk_uninstall_dialog_title),
            message = pluralStringResource(R.plurals.settings_plugin_bulk_uninstall_dialog_message, count, count),
            confirmText = stringResource(R.string.settings_label_with_count, stringResource(R.string.settings_action_remove), count),
            tagPrefix = "plugin_bulk_uninstall",
            onConfirm = {
                pluginsToBulkUninstall.forEach { targetId ->
                    onUninstallPlugin?.invoke(targetId)
                }
                packageRevision++
                installedSelectionMode = false
                restorePluginActionFocus = true
                pluginsToBulkUninstall = emptyList()
                onFeedback?.invoke(AppStrings.plural(context, R.plurals.settings_plugin_bulk_uninstalled_feedback, count, count))
            },
            onDismiss = {
                restorePluginActionFocus = true
                pluginsToBulkUninstall = emptyList()
            },
        )
    }
}

@Composable
internal fun InstalledPluginsList(
    isTv: Boolean,
    registeredProviders: List<com.example.emirtv.plugin.StreamProvider>,
    installedPackages: List<SitePlugin>,
    remotePlugins: List<SitePlugin>,
    isScanning: Boolean,
    selectedTypeFilter: PluginTypeFilter,
    activeMediaExtensionId: String?,
    fileBasedPluginIds: Set<String>,
    onSelectExtension: ((String) -> Unit)?,
    onUninstallRequest: (String) -> Unit,
    onFeedback: ((String) -> Unit)?,
    context: Context,
    leftMenuFocusRequester: FocusRequester?,
    updatesBusy: Boolean,
    onUpdate: (SitePlugin) -> Unit,
    savedRepos: List<PluginRepo> = emptyList(),
    onSelectTypeFilter: ((PluginTypeFilter) -> Unit)? = null,
    selectedRepoFilter: String? = null,
    onSelectRepoFilter: ((String?) -> Unit)? = null,
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    searchFocusRequester: FocusRequester = remember { FocusRequester() },
    closeFocusRequester: FocusRequester? = null,
    onClose: (() -> Unit)? = null,
    onBulkUninstallRequest: ((List<String>) -> Unit)? = null,
    selectionMode: Boolean? = null,
    onSelectionModeChange: ((Boolean) -> Unit)? = null,
) {
    var localSearchQuery by rememberSaveable { mutableStateOf("") }
    var localRepoFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var localTypeFilter by rememberSaveable(selectedTypeFilter) { mutableStateOf(selectedTypeFilter) }
    var localSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    val activeSelectionMode = if (onSelectionModeChange != null && selectionMode != null) selectionMode else localSelectionMode
    val updateSelectionMode: (Boolean) -> Unit = { enabled ->
        if (!enabled) selectedIds = emptySet()
        if (onSelectionModeChange != null) onSelectionModeChange(enabled) else localSelectionMode = enabled
    }
    LaunchedEffect(activeSelectionMode) {
        if (!activeSelectionMode) selectedIds = emptySet()
    }
    val activeSearchQuery = if (onSearchQueryChange != null) searchQuery.orEmpty() else localSearchQuery
    val updateSearchQuery: (String) -> Unit = onSearchQueryChange ?: { localSearchQuery = it }
    val activeRepoFilter = if (onSelectRepoFilter != null) selectedRepoFilter else localRepoFilter
    val updateRepoFilter: (String?) -> Unit = onSelectRepoFilter ?: { localRepoFilter = it }
    val activeTypeFilter = if (onSelectTypeFilter != null) selectedTypeFilter else localTypeFilter
    val updateTypeFilter: (PluginTypeFilter) -> Unit = onSelectTypeFilter ?: { localTypeFilter = it }
    val repo = savedRepos.firstOrNull { RepositoryManager.matchesRepository(it.url, activeRepoFilter) }
    val repoFocus = remember { FocusRequester() }
    val selectToggleFocus = remember { FocusRequester() }
    val categoryFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }
    val bulkActionFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    val providerPackages = remember(registeredProviders, installedPackages, remotePlugins) {
        registeredProviders.associate { provider ->
            val pkg = findMatchingPackage(provider.id, installedPackages)
            val resolvedPkg = if (pkg != null && !pkg.repositoryUrl.isNullOrBlank()) {
                pkg
            } else {
                val remoteMatch = remotePlugins.firstOrNull { remote ->
                    pkg?.let { PluginIdentity.matches(remote, it) } == true ||
                        remote.id.equals(provider.id, true) ||
                        remote.internalName.equals(provider.id, true)
                }
                pkg?.copy(repositoryUrl = remoteMatch?.repositoryUrl)
                    ?: remoteMatch?.copy(id = provider.id, isInstalled = true)
                    ?: SitePlugin(provider.id, provider.name, description = provider.description, isInstalled = true)
            }
            provider.id to resolvedPkg
        }
    }

    val filteredProviders = remember(registeredProviders, providerPackages, activeTypeFilter, activeSearchQuery, repo?.url) {
        val query = activeSearchQuery.trim()
        registeredProviders.filter { provider ->
            val pkg = providerPackages[provider.id]
            val matchesRepo = repo == null || RepositoryManager.matchesRepository(pkg?.repositoryUrl, repo.url)
            val matchesType = provider.matchesFilter(activeTypeFilter)
            val matchesQuery = query.isBlank() ||
                provider.name.contains(query, ignoreCase = true) ||
                provider.description?.contains(query, ignoreCase = true) == true
            matchesRepo && matchesType && matchesQuery
        }
    }

    val orphanedCount = remember(installedPackages, remotePlugins, isScanning) {
        if (isScanning || remotePlugins.isEmpty()) 0
        else {
            installedPackages.count { pkg ->
                !pkg.isBuiltIn && !pkg.repositoryUrl.isNullOrBlank() &&
                    remotePlugins.none { remote -> PluginIdentity.matches(remote, pkg) }
            }
        }
    }

    val isRemovable: (String) -> Boolean = { id ->
        fileBasedPluginIds.any { it.equals(id.trim(), ignoreCase = true) }
    }
    val allRemovableIds = remember(registeredProviders, fileBasedPluginIds) {
        registeredProviders.filter { isRemovable(it.id) }.map { it.id }
    }
    val visibleSelectableIds = remember(filteredProviders, fileBasedPluginIds) {
        filteredProviders.filter { isRemovable(it.id) }.map { it.id }
    }
    val validSelectedIds = remember(selectedIds, allRemovableIds) {
        allRemovableIds.filter { it in selectedIds }
    }
    val firstSelectableIndex = remember(filteredProviders, fileBasedPluginIds) {
        filteredProviders.indexOfFirst { isRemovable(it.id) }
    }

    val providerHasFocusableAction: (com.example.emirtv.plugin.StreamProvider) -> Boolean = { provider ->
        if (activeSelectionMode) {
            isRemovable(provider.id)
        } else {
            val matchingPackage = findMatchingPackage(provider.id, installedPackages)
            val update = matchingPackage?.let { availablePluginUpdates(listOf(it), remotePlugins).firstOrNull() }
            val isOrphaned = matchingPackage != null && !matchingPackage.isBuiltIn &&
                !matchingPackage.repositoryUrl.isNullOrBlank() && remotePlugins.isNotEmpty() &&
                !isScanning && remotePlugins.none { PluginIdentity.matches(it, matchingPackage) }
            val showUpdateBtn = matchingPackage != null && !matchingPackage.isBuiltIn && !isOrphaned
            val canUpdate = showUpdateBtn && update != null && !updatesBusy
            val isActive = provider.id.equals(activeMediaExtensionId, ignoreCase = true)
            val hasSettings = PluginManager.hasSettings(provider.id)
            val canUninstall = isRemovable(provider.id)
            canUpdate || !isActive || hasSettings || canUninstall
        }
    }
    val firstFocusableIndexOverall = if (activeSelectionMode) {
        firstSelectableIndex
    } else {
        filteredProviders.indexOfFirst(providerHasFocusableAction)
    }
    val firstVisibleFocusIndex by remember(
        filteredProviders,
        installedPackages,
        remotePlugins,
        isScanning,
        activeMediaExtensionId,
        fileBasedPluginIds,
        activeSelectionMode,
        updatesBusy,
    ) {
        derivedStateOf {
            if (filteredProviders.isEmpty()) return@derivedStateOf -1
            val start = (listState.layoutInfo.visibleItemsInfo.firstOrNull { it.offset >= 0 }?.index
                ?: listState.firstVisibleItemIndex).coerceIn(0, filteredProviders.lastIndex)
            (start until filteredProviders.size).firstOrNull { providerHasFocusableAction(filteredProviders[it]) }
                ?: (0 until start).lastOrNull { providerHasFocusableAction(filteredProviders[it]) }
                ?: -1
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PluginListToolbar(
            isTv = isTv,
            searchQuery = activeSearchQuery,
            onSearchQueryChange = updateSearchQuery,
            savedRepos = savedRepos,
            repoPlugins = remember(providerPackages) { providerPackages.values.toList() },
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
            toolbarTag = "plugin_installed_toolbar",
            searchTag = "plugin_installed_search",
            repoFilterTag = "plugin_installed_repo_filter",
            showSelectionToggle = onBulkUninstallRequest != null && (allRemovableIds.isNotEmpty() || activeSelectionMode),
            selectionMode = activeSelectionMode,
            onToggleSelectionMode = { updateSelectionMode(!activeSelectionMode) },
            selectionToggleFocusRequester = selectToggleFocus,
            selectionToggleTag = "plugin_installed_select_toggle",
        )
        CatalogCategoryStrip(
            isTv = isTv,
            selected = activeTypeFilter,
            onSelect = { type ->
                if (type != activeTypeFilter) {
                    updateTypeFilter(type)
                    listState.requestScrollToItem(0)
                }
            },
            selectedFocus = categoryFocus,
            searchFocus = searchFocusRequester,
            resultsFocus = firstActionFocus.takeIf { isTv && firstVisibleFocusIndex >= 0 },
            leftMenuFocus = leftMenuFocusRequester,
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("plugin_installed_list"),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 5.dp),
        ) {
            if (registeredProviders.isEmpty()) {
                item(key = "installed_empty") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_plugin_installed_empty),
                            color = Color(0xFF889BB5),
                            fontSize = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            } else if (filteredProviders.isEmpty()) {
                item(key = "installed_filtered_empty") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (activeSearchQuery.isNotBlank()) {
                                stringResource(R.string.settings_plugin_search_empty, activeSearchQuery)
                            } else {
                                stringResource(R.string.settings_plugin_installed_filter_empty)
                            },
                            color = Color(0xFF889BB5),
                            fontSize = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            } else {
                // Depodan kaldırılmış eklenti varsa üstte bilgilendirme kartı
                if (orphanedCount > 0) {
                    item(key = "orphaned_warning_banner") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF382306).copy(alpha = 0.6f))
                                .border(1.dp, Color(0xFFFFB300).copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = pluralStringResource(R.plurals.settings_plugin_orphaned_banner, orphanedCount, orphanedCount),
                                color = Color(0xFFFFD54F),
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                itemsIndexed(filteredProviders, key = { _, provider -> provider.id }) { index, provider ->
                    val isActive = provider.id.equals(activeMediaExtensionId, ignoreCase = true)
                    val canUninstall = isRemovable(provider.id)
                    val badges = provider.getTypeBadges()

                    val matchingPackage = findMatchingPackage(provider.id, installedPackages)
                    val update = matchingPackage?.let { availablePluginUpdates(listOf(it), remotePlugins).firstOrNull() }

                    val isOrphaned = remember(matchingPackage, remotePlugins, isScanning) {
                        if (isScanning || remotePlugins.isEmpty() || matchingPackage == null) false
                        else {
                            !matchingPackage.isBuiltIn &&
                                !matchingPackage.repositoryUrl.isNullOrBlank() &&
                                remotePlugins.none { remote -> PluginIdentity.matches(remote, matchingPackage) }
                        }
                    }

                    if (activeSelectionMode) {
                        val badge = when {
                            !canUninstall -> stringResource(R.string.settings_plugin_status_builtin)
                            isOrphaned -> stringResource(R.string.settings_plugin_status_not_in_repo)
                            isActive -> stringResource(R.string.settings_status_active)
                            else -> null
                        }
                        val badgeColor = when {
                            !canUninstall -> Color(0xFF7E92AB)
                            isOrphaned -> Color(0xFFFFB300)
                            isActive -> Color(0xFF00E676)
                            else -> Color(0xFF80B9D4)
                        }
                        val summary = listOfNotNull(
                            matchingPackage?.let { "v${it.version}" },
                            badges.joinToString(" / ").ifEmpty { null },
                            provider.description?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        val firstMod = Modifier
                            .then(if (index == firstVisibleFocusIndex) Modifier.focusRequester(firstActionFocus) else Modifier)
                            .then(if (index == firstSelectableIndex) Modifier.focusProperties { up = categoryFocus } else Modifier)
                        PluginSelectableCard(
                            isTv = isTv,
                            title = provider.name,
                            summary = summary,
                            checked = provider.id in selectedIds && canUninstall,
                            selectable = canUninstall,
                            statusBadge = badge,
                            statusBadgeColor = badgeColor,
                            onToggle = {
                                if (canUninstall) {
                                    selectedIds = togglePluginSelection(selectedIds, provider.id)
                                }
                            },
                            leftMenuFocusRequester = leftMenuFocusRequester,
                            rightActionFocusRequester = bulkActionFocus,
                            modifier = firstMod.testTag("plugin_select_${provider.id}"),
                        )
                        return@itemsIndexed
                    }

            val statusColor = when {
                isOrphaned -> Color(0xFFFFB300)
                isActive -> Color(0xFF00E676)
                else -> Color(0xFF64748B)
            }
            val hasSettings = PluginManager.hasSettings(provider.id)
            val activate: () -> Unit = {
                onSelectExtension?.invoke(provider.id)
                onFeedback?.invoke(AppStrings.get(context, R.string.settings_plugin_activated_feedback, provider.name))
            }
            val openSettings: () -> Unit = {
                PluginManager.openSettings(context, provider.id).onFailure {
                    onFeedback?.invoke(AppStrings.get(context, R.string.settings_error_open_settings, it.message.orEmpty()))
                }
            }
            val remove = { onUninstallRequest(provider.id) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isActive) EmirCardSurface else Color(0xFF131A26))
                    // Turkuaz çerçeve odakla karışmasın; kullanılan eklenti sol şeritle gösterilir.
                    .border(
                        1.dp,
                        if (isOrphaned) Color(0xFFFFB300).copy(alpha = 0.5f)
                        else Color(0xFF24344A),
                        RoundedCornerShape(12.dp)
                    )
                    .activeSourceStripe(isActive)
                    .padding(horizontal = if (isTv) 14.dp else 8.dp, vertical = if (isTv) 14.dp else 3.dp)
                    .testTag("installed_plugin_card_${provider.id}")
            ) {
                if (!isTv) {
                    val status = when {
                        isOrphaned -> stringResource(R.string.settings_plugin_status_not_in_repo)
                        isActive -> stringResource(R.string.settings_status_active)
                        else -> null
                    }
                    val subtitleBadges = if (status == null) badges.drop(1) else badges
                    val summary = listOfNotNull(
                        matchingPackage?.let { "v${it.version}" },
                        subtitleBadges.joinToString(" / ").ifEmpty { null },
                        provider.description?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    InstalledPluginPhoneRow(
                        name = provider.name, titleLabel = status ?: badges.firstOrNull(),
                        summary = summary, statusColor = statusColor, orphaned = isOrphaned,
                        updatesBusy = updatesBusy, updateTag = matchingPackage?.let { "plugin_update_${it.id}" },
                        onUpdate = update?.let { candidate -> { onUpdate(candidate) } },
                        onActivate = activate.takeUnless { isActive },
                        onSettings = openSettings.takeIf { hasSettings },
                        onRemove = remove.takeIf { canUninstall },
                    )
                    return@Box
                }

                SourceManagementCardLayout(isTv = isTv, information = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            // Ad ve rozetler sığmazsa alt satıra geçer; dar alanda rozet ezilmez.
                            androidx.compose.foundation.layout.FlowRow(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = provider.name,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    color = Color.White,
                                    fontSize = if (isTv) 15.5.sp else 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                if (isActive) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF00E676).copy(alpha = 0.15f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(stringResource(R.string.settings_status_active), color = Color(0xFF00E676), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                if (isOrphaned) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF4A3400).copy(alpha = 0.8f))
                                            .border(0.8.dp, Color(0xFFFFB300).copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(stringResource(R.string.settings_plugin_status_removed_from_repo), color = Color(0xFFFFD54F), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                if (badges.isNotEmpty()) {
                                    badges.forEach { badge ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xFF1E3F68).copy(alpha = 0.5f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(badge, color = Color(0xFF00E5FF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isOrphaned) {
                                    stringResource(R.string.settings_plugin_orphaned_item_desc)
                                } else {
                                    provider.description ?: stringResource(R.string.settings_plugin_default_provider_desc, provider.name)
                                },
                                color = if (isOrphaned) Color(0xFFFFE082) else Color(0xFF7E92AB),
                                maxLines = if (isTv) 1 else 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                fontSize = if (isTv) 12.sp else 11.sp
                            )
                        }
                    }

                }, actions = {
                    // TV’de işlem sütunlarının yerini koru.
                    val updateSlot = Modifier.widthIn(min = 84.dp)
                    val activateSlot = Modifier.widthIn(min = 80.dp)
                    val settingsSlot = Modifier.widthIn(min = 80.dp)
                    val removeSlot = Modifier.widthIn(min = 74.dp)
                    val firstBtnLeftFocus = leftMenuFocusRequester
                    val showUpdateBtn = matchingPackage != null && !matchingPackage.isBuiltIn && !isOrphaned && update != null
                    val firstIsUpdate = showUpdateBtn && !updatesBusy
                    val firstIsActivate = !firstIsUpdate && !isActive
                    val firstIsSettings = !firstIsUpdate && !firstIsActivate && hasSettings
                    val firstIsRemove = !firstIsUpdate && !firstIsActivate && !firstIsSettings && canUninstall
                    fun slotFocusModifier(isFirst: Boolean): Modifier = Modifier
                        .then(if (isFirst && index == firstVisibleFocusIndex) Modifier.focusRequester(firstActionFocus) else Modifier)
                        .then(if (index == firstFocusableIndexOverall) Modifier.focusProperties { up = categoryFocus } else Modifier)

                    if (showUpdateBtn) {
                        TvActionBtn(isTv, stringResource(R.string.settings_action_update), Icons.Default.Refresh,
                            onClick = { onUpdate(update!!) }, leftMenuFocusRequester = firstBtnLeftFocus,
                            enabled = !updatesBusy,
                            modifier = updateSlot.then(slotFocusModifier(firstIsUpdate))
                                .testTag("plugin_update_${matchingPackage!!.id}"))
                    } else if (isTv) {
                        Spacer(modifier = Modifier.width(84.dp))
                    }
                    if (!isActive) {
                        TvActionBtn(
                            isTv = isTv,
                            text = stringResource(R.string.settings_action_activate),
                            icon = Icons.Default.Check,
                            color = Color(0xFF00E5FF),
                            onClick = activate,
                            leftMenuFocusRequester = firstBtnLeftFocus,
                            modifier = activateSlot.then(slotFocusModifier(firstIsActivate))
                        )
                    } else if (isTv) {
                        Spacer(modifier = Modifier.width(80.dp))
                    }
                    val settingsLeftFocus = if (isActive) firstBtnLeftFocus else null
                    if (hasSettings) {
                        TvActionBtn(
                            isTv = isTv,
                            text = stringResource(R.string.settings_action_settings),
                            icon = Icons.Default.Settings,
                            color = Color.White,
                            onClick = openSettings,
                            leftMenuFocusRequester = settingsLeftFocus,
                            modifier = settingsSlot.then(slotFocusModifier(firstIsSettings))
                        )
                    } else if (isTv) {
                        Spacer(modifier = Modifier.width(80.dp))
                    }
                    val canUninstallLeftFocus = if (isActive && !hasSettings) firstBtnLeftFocus else null
                    if (canUninstall) {
                        TvActionBtn(
                            isTv = isTv,
                            text = stringResource(R.string.settings_action_remove),
                            icon = Icons.Default.Delete,
                            color = Color(0xFFFF5252),
                            onClick = remove,
                            leftMenuFocusRequester = canUninstallLeftFocus,
                            modifier = removeSlot.then(slotFocusModifier(firstIsRemove))
                        )
                    } else if (isTv) {
                        Spacer(modifier = Modifier.width(74.dp))
                    }
                })
            }
        }
        }
        }
        if (activeSelectionMode) {
            PluginBulkSelectionBar(
                isTv = isTv,
                selectedCount = validSelectedIds.size,
                allVisibleSelected = areAllVisibleSelected(selectedIds, visibleSelectableIds),
                hasVisibleSelectable = visibleSelectableIds.isNotEmpty(),
                confirmLabel = stringResource(
                    if (isTv) R.string.settings_plugin_bulk_remove_selected else R.string.settings_action_remove
                ),
                confirmIcon = Icons.Default.Delete,
                confirmColor = Color(0xFFFF6B6B),
                confirmProminent = false,
                onToggleSelectVisible = {
                    selectedIds = toggleSelectAllVisible(selectedIds, visibleSelectableIds)
                },
                onConfirm = {
                    if (validSelectedIds.isNotEmpty()) {
                        onBulkUninstallRequest?.invoke(validSelectedIds)
                    }
                },
                onCancelSelection = {
                    updateSelectionMode(false)
                    if (isTv) runCatching { searchFocusRequester.requestFocus() }
                },
                primaryActionFocusRequester = bulkActionFocus,
                upFocusRequester = firstActionFocus.takeIf { firstVisibleFocusIndex >= 0 },
                leftMenuFocusRequester = leftMenuFocusRequester,
            )
        }
    }
}

private fun findMatchingPackage(providerId: String, installedPackages: List<SitePlugin>): SitePlugin? =
    PluginManager.packageForProvider(providerId) ?: installedPackages.firstOrNull { pkg ->
        pkg.id.equals(providerId, ignoreCase = true) ||
            (pkg.internalName.isNotBlank() && pkg.internalName.equals(providerId, ignoreCase = true))
    }

internal fun resolvePackageProviders(
    pkg: SitePlugin,
    registeredProviders: List<com.example.emirtv.plugin.StreamProvider>,
    installedPackages: List<SitePlugin>,
    packageLookup: (String) -> SitePlugin? = { providerId -> findMatchingPackage(providerId, installedPackages) },
): List<com.example.emirtv.plugin.StreamProvider> = registeredProviders.filter { provider ->
    val matched = packageLookup(provider.id)
    (matched != null && PluginIdentity.matches(matched, pkg)) ||
        provider.id.equals(pkg.id, ignoreCase = true) ||
        (pkg.internalName.isNotBlank() && provider.id.equals(pkg.internalName, ignoreCase = true))
}
