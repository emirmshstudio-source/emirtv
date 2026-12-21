package com.example.emirtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.plugin.PluginManager
import com.example.emirtv.plugin.CloudStreamCatalogProvider
import com.example.emirtv.plugin.RepositoryManager
import com.example.emirtv.plugin.PluginIdentity
import com.example.emirtv.plugin.CloudPluginUpdates
import com.example.emirtv.plugin.isPluginUpdateAvailable
import com.example.emirtv.plugin.model.PluginRepo
import com.example.emirtv.plugin.model.SitePlugin
import kotlinx.coroutines.launch
import android.util.Log
import com.example.emirtv.util.onDpadClick

@Composable
internal fun PluginExtensionTabContent(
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
    firstItemFocusRequester: FocusRequester? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedRepos by remember { mutableStateOf(RepositoryManager.getRepositories(context)) }
    var selectedRepoUrl by remember {
        mutableStateOf(savedRepos.firstOrNull()?.url.orEmpty())
    }
    var repoUrlInput by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var remotePlugins by remember { mutableStateOf<List<SitePlugin>>(emptyList()) }
    var autoUpdates by remember { mutableStateOf(CloudPluginUpdates.isEnabled(context)) }

    // Kullanıcının kurduğu ve kayıtlı medya sağlayıcıları.
    // providersTick/playlists değişince yeniden okunur: silinen kart ekrandan gider.
    val registeredProviders = remember(providersTick, playlists) {
        PluginManager.getRegisteredProviders()
    }
    val installedPackages = remember(providersTick) { PluginManager.getInstalledPlugins(context) }
    val packagesWithoutProviders = installedPackages.filter {
        !it.isBuiltIn && PluginManager.getProvider(it.id) == null
    }
    // Multi-provider and repository-scoped packages resolve through their owning package.
    val fileBasedPluginIds = remember(providersTick) {
        registeredProviders.filter { PluginManager.isFileBasedPlugin(context, it.id) }.map { it.id }.toSet()
    }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(selectedRepoUrl) {
        if (selectedRepoUrl.isBlank()) {
            remotePlugins = emptyList()
            isScanning = false
            statusText = null
            statusIsError = false
        }
        if (selectedRepoUrl.isNotBlank()) {
            isScanning = true
            statusIsError = false
            RepositoryManager.fetchPluginsFromRepo(selectedRepoUrl)
                .onSuccess {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        PluginManager.updateRemoteStatus(context, it)
                    }
                    remotePlugins = it
                    onPluginInstalled?.invoke()
                    isScanning = false
                }
                .onFailure {
                    statusIsError = true
                    val repoName = savedRepos.firstOrNull { it.url.equals(selectedRepoUrl, ignoreCase = true) }?.name
                        ?: AppStrings.get(context, R.string.ext_repo_default_name)
                    statusText = AppStrings.get(
                        context,
                        R.string.ext_repo_load_failed,
                        repoName,
                        it.message ?: AppStrings.get(context, R.string.ext_connection_error),
                    )
                    isScanning = false
                }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 350.dp),
        contentPadding = PaddingValues(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(registeredProviders, key = { _, provider -> provider.id }) { index, provider ->
            val existingPlaylist = playlists.firstOrNull { it.type == "PLUGIN" && (it.url == provider.id || it.url.equals(provider.name, ignoreCase = true)) }
            val isLiveActive = existingPlaylist != null && activePlaylist?.id == existingPlaylist.id
            val supportsLive = (provider as? CloudStreamCatalogProvider)?.supportsLiveCatalog ?: true
            val supportsMedia = when (provider) {
                is CloudStreamCatalogProvider -> provider.supportsMediaCatalog
                is com.example.emirtv.plugin.VodStreamProvider -> true
                else -> false
            }
            val isMediaActive = provider.id.equals(activeMediaExtensionId, ignoreCase = true)

            // Dosyası olan her eklenti kaldırılabilir (listeye eklenmemiş olsa bile).
            val canUninstall = onUninstallPlugin != null &&
                fileBasedPluginIds.contains(provider.id.lowercase().trim())

            val actionButtonText = when {
                !supportsLive -> if (isMediaActive) stringResource(R.string.ext_status_active) else stringResource(R.string.ext_action_movies_series)
                isLiveActive -> stringResource(R.string.ext_status_active)
                existingPlaylist != null -> stringResource(R.string.ext_action_activate)
                else -> stringResource(R.string.ext_action_add)
            }
            val actionEnabled = when {
                !supportsLive -> !isMediaActive
                else -> !isLiveActive
            }

            val pluginDescription = provider.description ?: when {
                supportsLive && supportsMedia -> stringResource(R.string.ext_desc_live_and_vod, provider.name)
                !supportsLive -> stringResource(R.string.ext_desc_vod_only, provider.name)
                else -> stringResource(R.string.ext_desc_live_only, provider.name)
            }

            PluginItemCard(
                title = provider.name,
                description = pluginDescription,
                badge = if (supportsLive && supportsMedia) {
                    stringResource(R.string.ext_badge_live_vod)
                } else if (supportsLive) {
                    stringResource(R.string.ext_badge_live)
                } else {
                    stringResource(R.string.ext_badge_vod)
                },
                actionButtonText = actionButtonText,
                actionEnabled = actionEnabled,
                actionModifier = if (index == 0 && firstItemFocusRequester != null) Modifier.focusRequester(firstItemFocusRequester) else Modifier,
                onSettings = if (PluginManager.hasSettings(provider.id)) {{
                    PluginManager.openSettings(context, provider.id).onFailure {
                        onFeedback?.invoke(AppStrings.get(context, R.string.ext_settings_open_failed, it.message.orEmpty()))
                    }
                }} else null,
                onUninstall = if (canUninstall) {
                    { onUninstallPlugin?.invoke(provider.id) }
                } else {
                    null
                },
                onAction = {
                    if (!supportsLive) {
                        onSelectExtension?.invoke(provider.id)
                    } else if (existingPlaylist != null) {
                        onSelectPlaylist(existingPlaylist.id)
                    } else {
                        onAddPlaylist(
                            provider.name,
                            PlaylistType.PLUGIN,
                            provider.id,
                            null,
                            null,
                            null
                        )
                    }
                }
            )
        }

        items(packagesWithoutProviders, key = { "package_${it.id}" }) { plugin ->
            PluginItemCard(
                title = plugin.name,
                description = if (plugin.status == 0) {
                    stringResource(R.string.ext_desc_disabled_by_repo)
                } else {
                    stringResource(R.string.ext_desc_stream_resolver)
                },
                badge = if (plugin.status == 0) {
                    stringResource(R.string.ext_badge_disabled)
                } else {
                    stringResource(R.string.ext_badge_resolver)
                },
                actionButtonText = stringResource(R.string.ext_status_installed),
                actionEnabled = false,
                onSettings = if (PluginManager.hasSettings(plugin.id)) {{
                    PluginManager.openSettings(context, plugin.id).onFailure {
                        onFeedback?.invoke(AppStrings.get(context, R.string.ext_settings_open_failed, it.message.orEmpty()))
                    }
                }} else null,
                onUninstall = onUninstallPlugin?.let { callback -> { callback(plugin.id) } },
                onAction = {},
            )
        }

        // 2. Harici Repo Ekleme Bölümü
        item {
            CloudPluginAutoUpdateSetting(autoUpdates,
                modifier = if (registeredProviders.isEmpty() && firstItemFocusRequester != null)
                    Modifier.focusRequester(firstItemFocusRequester) else Modifier) { enabled ->
                coroutineScope.launch {
                    try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            CloudPluginUpdates.setEnabled(context, enabled)
                        }
                        autoUpdates = enabled
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        onFeedback?.invoke(AppStrings.get(context, R.string.ext_auto_update_save_failed))
                    }
                }
            }
        }
        // 2. Kayıtlı Eklenti Depoları Bölümü
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.ext_repos_section_title),
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF00E5FF).copy(alpha = 0.18f))
                        .border(0.8.dp, Color(0xFF00E5FF).copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.ext_repo_count, savedRepos.size, savedRepos.size),
                        color = Color(0xFF00E5FF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        items(savedRepos, key = { "repo_${it.url}" }) { repo ->
            val isSelected = repo.url.equals(selectedRepoUrl, ignoreCase = true)
            RepoItemCard(
                name = repo.name,
                url = repo.url,
                description = repo.description,
                isSelected = isSelected,
                onSelect = {
                    if (!isSelected) {
                        selectedRepoUrl = repo.url
                        statusIsError = false
                        statusText = AppStrings.get(context, R.string.ext_repo_loading_plugins, repo.name)
                        onFeedback?.invoke(AppStrings.get(context, R.string.ext_repo_selected_feedback, repo.name))
                    }
                },
                onDelete = {
                    val removed = RepositoryManager.removeRepo(context, repo.url)
                    if (removed) {
                        savedRepos = RepositoryManager.getRepositories(context)
                        if (selectedRepoUrl.equals(repo.url, ignoreCase = true)) {
                            selectedRepoUrl = savedRepos.firstOrNull()?.url.orEmpty()
                        }
                        onFeedback?.invoke(AppStrings.get(context, R.string.ext_repo_deleted_feedback, repo.name))
                    }
                }
            )
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF131A26))
                    .border(1.dp, Color(0xFF24344A), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.ext_add_repo_title),
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                TvInputField(
                    value = repoUrlInput,
                    onValueChange = { repoUrlInput = it },
                    label = stringResource(R.string.ext_repo_url_label),
                    placeholder = com.example.emirtv.BuildConfig.REPO_PLACEHOLDER,
                    icon = "globe",
                    modifier = Modifier.testTag("plugin_repo_url")
                )
                Spacer(modifier = Modifier.height(10.dp))

                TvSecondaryButton(
                    text = if (isScanning) {
                        stringResource(R.string.ext_scanning_repo)
                    } else {
                        stringResource(R.string.ext_save_and_open_repo)
                    },
                    enabled = !isScanning,
                    onClick = {
                        if (isScanning) return@TvSecondaryButton
                        val cleanUrl = repoUrlInput.trim()
                        if (cleanUrl.isBlank()) {
                            statusIsError = true
                            statusText = AppStrings.get(context, R.string.ext_enter_repo_url_period)
                            onFeedback?.invoke(AppStrings.get(context, R.string.ext_enter_repo_url))
                        } else {
                            isScanning = true
                            statusIsError = false
                            statusText = AppStrings.get(context, R.string.ext_repo_scanning_saving)
                            onFeedback?.invoke(AppStrings.get(context, R.string.ext_repo_fetching))
                            coroutineScope.launch {
                                try {
                                    val result = RepositoryManager.fetchRepoDetails(cleanUrl)
                                    result.onSuccess { fetched ->
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            PluginManager.updateRemoteStatus(context, fetched.plugins)
                                        }
                                        val saved = RepositoryManager.addRepo(
                                            context,
                                            fetched.repo.name,
                                            fetched.repo.url,
                                            fetched.repo.description
                                        )
                                        savedRepos = RepositoryManager.getRepositories(context)
                                        selectedRepoUrl = saved.url
                                        remotePlugins = fetched.plugins
                                        repoUrlInput = ""
                                        onPluginInstalled?.invoke()

                                        if (fetched.plugins.isNotEmpty()) {
                                            statusIsError = false
                                            statusText = AppStrings.get(context, R.string.ext_repo_saved_with_count, saved.name, fetched.plugins.size)
                                            onFeedback?.invoke(AppStrings.get(context, R.string.ext_repo_saved_feedback, saved.name))
                                        } else {
                                            statusIsError = true
                                            statusText = AppStrings.get(context, R.string.ext_repo_saved_empty, saved.name)
                                            onFeedback?.invoke(AppStrings.get(context, R.string.ext_list_empty))
                                        }
                                    }.onFailure { err ->
                                        statusIsError = true
                                        statusText = AppStrings.get(
                                            context,
                                            R.string.ext_error_prefix,
                                            err.message ?: AppStrings.get(context, R.string.ext_repo_open_failed),
                                        )
                                        onFeedback?.invoke(
                                            AppStrings.get(
                                                context,
                                                R.string.ext_repo_open_failed_detail,
                                                err.message ?: AppStrings.get(context, R.string.ext_connection_error),
                                            )
                                        )
                                    }
                                } catch (e: Exception) {
                                    statusIsError = true
                                    statusText = AppStrings.get(context, R.string.ext_error_prefix, e.message.orEmpty())
                                    onFeedback?.invoke(AppStrings.get(context, R.string.ext_error_prefix, e.message.orEmpty()))
                                } finally {
                                    isScanning = false
                                }
                            }
                        }
                    }
                )

                if (!statusText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statusText!!,
                        color = if (statusIsError) Color(0xFFFF6B6B) else Color(0xFF00E5FF),
                        fontSize = 11.sp
                    )
                }
            }
        }

        // 3. Uzak Repodan Çekilen Eklentiler
        if (remotePlugins.isNotEmpty()) {
            item {
                val activeRepoName = savedRepos.firstOrNull { it.url.equals(selectedRepoUrl, ignoreCase = true) }?.name
                Text(
                    text = if (activeRepoName != null) {
                        stringResource(R.string.ext_remote_plugins_header, activeRepoName)
                    } else {
                        stringResource(R.string.ext_remote_plugins_header_default)
                    },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            items(remotePlugins) { plugin ->
                val installed = installedPackages.firstOrNull { PluginIdentity.matches(plugin, it) }
                val isAlreadyLoaded = installed != null
                val hasUpdate = installed != null && isPluginUpdateAvailable(installed, plugin)

                PluginItemCard(
                    title = plugin.name,
                    description = plugin.description ?: stringResource(R.string.ext_version_label, plugin.version),
                    badge = when {
                        plugin.status == 0 -> stringResource(R.string.ext_badge_disabled)
                        hasUpdate -> stringResource(R.string.ext_action_update)
                        isAlreadyLoaded -> stringResource(R.string.ext_status_installed)
                        else -> stringResource(R.string.ext_action_download)
                    },
                    actionButtonText = when {
                        hasUpdate -> stringResource(R.string.ext_action_update)
                        isAlreadyLoaded -> stringResource(R.string.ext_status_installed)
                        else -> stringResource(R.string.ext_action_download)
                    },
                    actionEnabled = plugin.status != 0 && (!isAlreadyLoaded || hasUpdate),
                    onAction = {
                        coroutineScope.launch {
                            val needsDownload = !isAlreadyLoaded || hasUpdate
                            if (needsDownload && plugin.url != null) {
                                onFeedback?.invoke(AppStrings.get(context, R.string.ext_plugin_downloading, plugin.name))
                            }
                            val downloadResult = if (needsDownload && plugin.url != null) {
                                RepositoryManager.installPlugin(context, plugin.copy(id = installed?.id ?: plugin.id))
                            } else {
                                Result.failure(IllegalStateException(AppStrings.get(context, R.string.ext_download_url_missing)))
                            }
                            if (downloadResult.isFailure) {
                                statusIsError = true
                                statusText = AppStrings.get(
                                    context,
                                    R.string.ext_plugin_install_failed,
                                    plugin.name,
                                    RepositoryManager.formatInstallError(downloadResult.exceptionOrNull()),
                                )
                                onFeedback?.invoke("$statusText")
                                return@launch
                            }
                            onPluginInstalled?.invoke()
                            statusIsError = false
                            statusText = AppStrings.get(context, R.string.ext_plugin_installed_detail, plugin.name)
                            onFeedback?.invoke(AppStrings.get(context, R.string.ext_plugin_installed_feedback, plugin.name))
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun CloudPluginAutoUpdateSetting(enabled: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val stateLabel = if (enabled) stringResource(R.string.ext_state_on) else stringResource(R.string.ext_state_off)
    TvActionButton(stringResource(R.string.ext_auto_update_status, stateLabel), true,
        onClick = { onChange(!enabled) }, modifier = modifier.testTag("plugin_auto_updates"))
}

@Composable
internal fun PluginItemCard(
    title: String,
    description: String,
    badge: String,
    actionButtonText: String,
    actionEnabled: Boolean,
    modifier: Modifier = Modifier,
    actionModifier: Modifier = Modifier,
    onUninstall: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onAction: () -> Unit
) {
    var isCardFocused by remember { mutableStateOf(false) }
    var isDeleteFocused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF131A26))
            .border(
                width = 1.dp,
                color = Color(0xFF24344A),
                shape = RoundedCornerShape(12.dp)
            )
            .focusGroup()
            .padding(horizontal = 12.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Sol İkon Rozeti
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0E1522))
                .border(1.dp, Color(0xFF1F2D40), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            FieldLineIcon(
                icon = if (badge == "Dahili" || badge == stringResource(R.string.ext_badge_built_in)) "tv" else "plugin",
                tint = if (
                    actionButtonText.contains("Aktif", ignoreCase = true) ||
                    actionButtonText.contains("Active", ignoreCase = true) ||
                    actionButtonText.contains("Activate", ignoreCase = true)
                ) Color(0xFF00E5FF) else Color(0xFF7A8DAB)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF00E5FF).copy(alpha = 0.18f))
                        .border(0.8.dp, Color(0xFF00E5FF).copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = badge,
                        color = Color(0xFF00E5FF),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.2.sp,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                color = Color(0xFF8E9EB5),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        if (onSettings != null) {
            TvActionButton(stringResource(R.string.ext_action_settings), true, onSettings, modifier = Modifier.testTag("plugin_settings"))
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (onUninstall != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isDeleteFocused) Color(0xFFFF5252).copy(alpha = 0.25f) else Color.Transparent)
                    .onFocusChanged { 
                        isDeleteFocused = it.isFocused 
                    }
                    .focusable()
                    .onDpadClick {
                        onUninstall()
                    }
                    .clickable { 
                        onUninstall() 
                    }
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.ext_uninstall_cd),
                    tint = if (isDeleteFocused) Color(0xFFFF5252) else Color(0xFF8E9BAE).copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        TvActionButton(
            text = actionButtonText,
            enabled = actionEnabled,
            onClick = onAction,
            modifier = actionModifier,
            isFocusableOnTv = true
        )
    }
}

@Composable
internal fun RepoItemCard(
    name: String,
    url: String,
    description: String?,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var isDeleteFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) Color(0xFF16253B) else Color(0xFF131A26))
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.8f) else Color(0xFF24344A),
                shape = RoundedCornerShape(12.dp)
            )
            .focusGroup()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0E1522))
                .border(
                    1.dp,
                    if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.5f) else Color(0xFF1F2D40),
                    RoundedCornerShape(8.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            FieldLineIcon(
                icon = "globe",
                tint = if (isSelected) Color(0xFF00E5FF) else Color(0xFF7A8DAB)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = name,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.2f)
                            else Color(0xFF7B1FA2).copy(alpha = 0.25f)
                        )
                        .border(
                            0.8.dp,
                            if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.6f)
                            else Color(0xFFAB47BC).copy(alpha = 0.5f),
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isSelected) stringResource(R.string.ext_repo_selected_badge) else stringResource(R.string.ext_repo_badge),
                        color = if (isSelected) Color(0xFF00E5FF) else Color(0xFFCE93D8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description ?: url,
                color = Color(0xFF8E9EB5),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        if (onDelete != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isDeleteFocused) Color(0xFFFF5252).copy(alpha = 0.25f) else Color.Transparent)
                    .onFocusChanged { isDeleteFocused = it.isFocused }
                    .focusable()
                    .onDpadClick { onDelete() }
                    .clickable { onDelete() }
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.ext_delete_repo_cd),
                    tint = if (isDeleteFocused) Color(0xFFFF5252) else Color(0xFF8E9BAE).copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        TvActionButton(
            text = if (isSelected) stringResource(R.string.ext_repo_selected_badge) else stringResource(R.string.ext_repo_open_action),
            enabled = !isSelected,
            onClick = onSelect,
            isFocusableOnTv = true
        )
    }
}
