package com.example.emirtv.ui.screens.settings

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.data.remote.XtreamCodesClient
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.model.XtreamAccountInfo
import com.example.emirtv.player.IptvAccountDiagnosis
import com.example.emirtv.player.IptvConnectionDiagnostics
import com.example.emirtv.player.IptvStatusSeverity
import com.example.emirtv.plugin.PluginManager
import com.example.emirtv.ui.theme.EmirCardSurface
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

enum class IptvSubTab(
    @get:StringRes val titleResId: Int,
    val icon: String = "",
    val iconVector: ImageVector? = null
) {
    PLAYLISTS(R.string.settings_iptv_tab_playlists, iconVector = Icons.Default.Menu),
    ADD(R.string.settings_iptv_tab_add, iconVector = Icons.Default.Add);

    val title: String get() = AppStrings.get(titleResId)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun IptvManagementSection(
    isTv: Boolean,
    playlists: List<PlaylistEntity>,
    activePlaylist: PlaylistEntity?,
    activeChannelCount: Int,
    adultState: com.example.emirtv.parental.AdultAccessState = com.example.emirtv.parental.AdultAccessState(),
    onAdultToggle: () -> Unit = {},
    onAdultPinChange: () -> Unit = {},
    onAdultPinDismiss: () -> Unit = {},
    onAdultPinSubmit: (String, String) -> Unit = { _, _ -> },
    onSelectPlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onUpdatePlaylist: ((PlaylistEntity) -> Unit)? = null,
    onRefreshPlaylist: (() -> Unit)?,
    onAddPlaylist: (
        name: String,
        type: PlaylistType,
        url: String?,
        serverUrl: String?,
        username: String?,
        password: String?,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onAddDefaultPlaylist: (() -> Unit)? = null,
    demoPlaylistUrl: String? = null,
    onFeedback: ((String) -> Unit)? = null,
    onOpenAddWizard: (() -> Unit)? = null,
    firstItemFocusRequester: FocusRequester? = null,
    leftMenuFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    providersTick: Int = 0,
    initialSubTab: IptvSubTab = IptvSubTab.PLAYLISTS,
    initialAddSourceType: IptvSourceType? = null,
) {
    var currentSubTab by remember(initialSubTab) { mutableStateOf(initialSubTab) }
    var playlistForActions by remember { mutableStateOf<PlaylistEntity?>(null) }
    var playlistToDelete by remember { mutableStateOf<PlaylistEntity?>(null) }
    var playlistToEdit by remember { mutableStateOf<PlaylistEntity?>(null) }
    val showPassiveDemo = onAddDefaultPlaylist != null &&
        !demoPlaylistUrl.isNullOrBlank() &&
        playlists.none { it.url == demoPlaylistUrl }
    val passiveDemoSelectFocusRequester = remember { FocusRequester() }

    val context = LocalContext.current
    val pluginSettingsIds = remember(playlists, providersTick) {
        playlists.asSequence()
            .filter { it.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true) }
            .mapNotNull { it.url?.takeIf(PluginManager::hasSettings) }
            .toSet()
    }
    val pluginVersions = remember(playlists, providersTick) {
        val installed = runCatching { PluginManager.getInstalledPlugins(context) }.getOrDefault(emptyList())
        playlists.asSequence()
            .filter { it.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true) }
            .mapNotNull { pl ->
                val providerId = pl.url ?: return@mapNotNull null
                val pkg = PluginManager.packageForProvider(providerId) ?: installed.firstOrNull {
                    it.id.equals(providerId, ignoreCase = true) ||
                        (it.internalName.isNotBlank() && it.internalName.equals(providerId, ignoreCase = true))
                }
                pkg?.version?.takeIf { it > 0 }?.let { providerId to it }
            }
            .toMap()
    }

    val phoneLandscape = !isTv &&
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = if (phoneLandscape) 8.dp else 16.dp
            ),
        verticalArrangement = Arrangement.spacedBy(if (phoneLandscape) 8.dp else 12.dp)
    ) {
        // TV ve telefon yatayda sekmeler solda, yetişkin ayarları sağda ayrık durur;
        // dar telefon dikeyde ise hepsi tek satırda yatay kaydırılabilir olur ki sekmeler ezilmesin.
        val scrollableHeaderRow = !isTv &&
            LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
        val subTabScrollState = rememberScrollState()
        val renderSubTabs: @Composable () -> Unit = {
            IptvSubTab.entries.forEachIndexed { index, tab ->
                val isSelected = tab == currentSubTab
                val playlistsTabCount = playlists.size + if (showPassiveDemo) 1 else 0
                val tabTitle = stringResource(tab.titleResId)
                val label = when (tab) {
                    IptvSubTab.PLAYLISTS -> stringResource(R.string.settings_label_with_count, tabTitle, playlistsTabCount)
                    IptvSubTab.ADD -> tabTitle
                }

                if (isTv) {
                    var isFocused by remember { mutableStateOf(false) }
                    TvSurface(
                        onClick = { currentSubTab = tab },
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) Color(0xFF1E3F68) else Color(0xFF131A26),
                            focusedContainerColor = Color(0xFF264F82)
                        ),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                        modifier = Modifier
                            .then(
                                if (index == 0 && firstItemFocusRequester != null) {
                                    Modifier.focusRequester(firstItemFocusRequester)
                                } else Modifier
                            )
                            .onFocusChanged { isFocused = it.isFocused }
                            .focusProperties {
                                if (leftMenuFocusRequester != null && index == 0) left = leftMenuFocusRequester
                                if (tab == IptvSubTab.PLAYLISTS && isSelected && playlists.isEmpty() && showPassiveDemo) {
                                    down = passiveDemoSelectFocusRequester
                                }
                            }
                            .onDpadClick { currentSubTab = tab }
                            // Mavi çerçeve yalnızca o anki kumanda odağını gösterir.
                            .border(
                                BorderStroke(
                                    if (isFocused) 2.dp else 0.dp,
                                    if (isFocused) EmirFocusBorder else Color.Transparent,
                                ),
                                RoundedCornerShape(8.dp)
                            )
                            .testTag("iptv_tab_${tab.name}")
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected || isFocused) Color.White else Color(0xFFA0B3CC),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) Color(0xFF1E3F68) else Color(0xFF131A26))
                            .clickable { currentSubTab = tab }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("iptv_tab_${tab.name}")
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) Color.White else Color(0xFFA0B3CC),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
        val renderAdultControls: @Composable () -> Unit = {
            IptvAdultSettings(isTv, adultState, onAdultToggle, onAdultPinChange, onAdultPinDismiss, onAdultPinSubmit)
        }
        if (scrollableHeaderRow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(subTabScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                renderSubTabs()
                renderAdultControls()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(subTabScrollState),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    renderSubTabs()
                }
                Spacer(modifier = Modifier.width(12.dp))
                renderAdultControls()
            }
        }

        // Seçili Sekmenin İçeriği
        when (currentSubTab) {
            IptvSubTab.PLAYLISTS -> {
                if (playlists.isEmpty() && !showPassiveDemo) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF24344A), RoundedCornerShape(14.dp))
                            .padding(vertical = 32.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_iptv_empty_title),
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.settings_iptv_empty_subtitle),
                                color = Color(0xFF889BB5),
                                fontSize = 13.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (isTv) {
                                var isBtnFocused by remember { mutableStateOf(false) }
                                TvSurface(
                                    onClick = { currentSubTab = IptvSubTab.ADD },
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = Color(0xFF00E5FF).copy(alpha = 0.15f),
                                        focusedContainerColor = Color(0xFF00E5FF).copy(alpha = 0.35f)
                                    ),
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                                    modifier = Modifier
                                        .onFocusChanged { isBtnFocused = it.isFocused }
                                        .border(
                                            BorderStroke(
                                                if (isBtnFocused) 2.dp else 1.dp,
                                                if (isBtnFocused) EmirFocusBorder else Color(0xFF00E5FF).copy(alpha = 0.6f)
                                            ),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .onDpadClick { currentSubTab = IptvSubTab.ADD }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(16.dp))
                                        Text(stringResource(R.string.settings_iptv_tab_add), color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF00E5FF).copy(alpha = 0.15f))
                                        .border(1.dp, Color(0xFF00E5FF).copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                        .clickable { currentSubTab = IptvSubTab.ADD }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(16.dp))
                                        Text(stringResource(R.string.settings_iptv_tab_add), color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(if (isTv) 6.dp else 5.dp)
                    ) {
                        items(playlists, key = { it.id }) { playlist ->
                            val isActive = playlist.id == activePlaylist?.id
                            val settingsId = playlist.url?.takeIf {
                                playlist.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true) && it in pluginSettingsIds
                            }
                            val openPluginSettings: (() -> Unit)? = settingsId?.let { providerId ->
                                {
                                    PluginManager.openSettings(context, providerId).onFailure {
                                        onFeedback?.invoke(AppStrings.get(context, R.string.settings_error_open_settings, it.message.orEmpty()))
                                    }
                                }
                            }
                            val pluginVersion = playlist.url?.takeIf {
                                playlist.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true)
                            }?.let(pluginVersions::get)
                            PlaylistCard(
                                isTv = isTv,
                                playlist = playlist,
                                isActive = isActive,
                                channelCount = if (isActive) activeChannelCount else null,
                                pluginVersion = pluginVersion,
                                onSelect = { onSelectPlaylist(playlist.id) },
                                onOpenActions = { playlistForActions = playlist },
                                onEdit = { playlistToEdit = playlist },
                                onPluginSettings = openPluginSettings,
                                onDelete = { playlistToDelete = playlist },
                                onRefresh = if (isActive) onRefreshPlaylist else null,
                                leftMenuFocusRequester = leftMenuFocusRequester
                            )
                        }
                        if (showPassiveDemo) {
                            item(key = "passive_demo_playlist") {
                                PassiveDemoPlaylistCard(
                                    isTv = isTv,
                                    onSelect = onAddDefaultPlaylist!!,
                                    leftMenuFocusRequester = leftMenuFocusRequester,
                                    selectButtonFocusRequester = if (playlists.isEmpty()) passiveDemoSelectFocusRequester else null,
                                )
                            }
                        }
                    }
                }
            }

            IptvSubTab.ADD -> {
                IptvAddListTab(
                    isTv = isTv,
                    onAddPlaylist = onAddPlaylist,
                    onFeedback = onFeedback,
                    onSuccess = { currentSubTab = IptvSubTab.PLAYLISTS },
                    leftMenuFocusRequester = leftMenuFocusRequester,
                    initialSourceType = initialAddSourceType,
                )
            }
        }
    }

    // TV Satır Seçenekleri Menüsü (⋯ veya aktif satırda OK)
    playlistForActions?.let { target ->
        val isActive = target.id == activePlaylist?.id
        val settingsId = target.url?.takeIf {
            target.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true) && it in pluginSettingsIds
        }
        val openPluginSettings: (() -> Unit)? = settingsId?.let { providerId ->
            {
                PluginManager.openSettings(context, providerId).onFailure {
                    onFeedback?.invoke(AppStrings.get(context, R.string.settings_error_open_settings, it.message.orEmpty()))
                }
            }
        }
        IptvPlaylistActionsDialog(
            isTv = isTv,
            playlist = target,
            isActive = isActive,
            onRefresh = if (isActive) onRefreshPlaylist else null,
            onEdit = { playlistToEdit = target },
            onPluginSettings = openPluginSettings,
            onDelete = { playlistToDelete = target },
            onDismiss = { playlistForActions = null },
        )
    }

    // Düzenleme Penceresi
    if (playlistToEdit != null) {
        IptvEditPlaylistDialog(
            isTv = isTv,
            playlist = playlistToEdit!!,
            onDismiss = { playlistToEdit = null },
            onConfirm = { updated ->
                onUpdatePlaylist?.invoke(updated)
                playlistToEdit = null
                onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_playlist_updated_feedback, updated.name))
            }
        )
    }

    // Silme Onay Penceresi
    playlistToDelete?.let { target ->
        ConfirmDeleteDialog(
            isTv = isTv,
            title = stringResource(R.string.settings_iptv_delete_dialog_title),
            message = stringResource(R.string.settings_iptv_delete_dialog_message, target.name),
            confirmText = stringResource(R.string.settings_action_delete),
            tagPrefix = "iptv_playlist_delete",
            onConfirm = {
                onDeletePlaylist(target.id)
                playlistToDelete = null
                onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_playlist_deleted_feedback, target.name))
            },
            onDismiss = { playlistToDelete = null },
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaylistCard(
    isTv: Boolean,
    playlist: PlaylistEntity,
    isActive: Boolean,
    channelCount: Int?,
    pluginVersion: Int?,
    onSelect: () -> Unit,
    onOpenActions: () -> Unit,
    onEdit: () -> Unit,
    onPluginSettings: (() -> Unit)?,
    onDelete: () -> Unit,
    onRefresh: (() -> Unit)?,
    leftMenuFocusRequester: FocusRequester?,
) {
    val isPlugin = playlist.type.equals("PLUGIN", ignoreCase = true)
    val isXtream = playlist.type.equals("XTREAM", ignoreCase = true)

    // Xtream / Xtream-M3U Hesap Detayları (Bitiş Tarihi & Bağlantı Limiti)
    var accountInfo by remember(playlist.serverUrl, playlist.username, playlist.password, playlist.url) { mutableStateOf<XtreamAccountInfo?>(null) }
    var accountDiagnosis by remember(playlist.serverUrl, playlist.username, playlist.password, playlist.url) { mutableStateOf<IptvAccountDiagnosis?>(null) }
    LaunchedEffect(playlist.serverUrl, playlist.username, playlist.password, playlist.url) {
        val creds = IptvConnectionDiagnostics.extractXtreamCredentials(playlist) ?: return@LaunchedEffect
        XtreamCodesClient.authenticate(creds.serverUrl, creds.username, creds.password, callTimeoutMs = 5_000L)
            .onSuccess { accountInfo = it; accountDiagnosis = IptvConnectionDiagnostics.diagnoseAccount(it) }
            .onFailure { accountInfo = null; accountDiagnosis = IptvConnectionDiagnostics.diagnoseAuthFailure(it) }
    }

    val sourcePreview = when {
        isPlugin -> null
        !playlist.serverUrl.isNullOrBlank() -> {
            val server = playlist.serverUrl
            runCatching { java.net.URI(server).host }.getOrNull() ?: server.take(35)
        }
        !playlist.url.isNullOrBlank() -> {
            val url = playlist.url
            runCatching { java.net.URI(url).host }.getOrNull() ?: url.take(35)
        }
        else -> null
    }
    val typeLabel = when {
        isPlugin -> stringResource(R.string.settings_source_type_plugin)
        isXtream -> "Xtream"
        else -> playlist.type.uppercase()
    }
    val expiryText = remember(accountInfo?.expDate) { IptvConnectionDiagnostics.formatExpiryText(accountInfo?.expDate) }
    val channelCountText = if (channelCount != null && channelCount > 0) {
        pluralStringResource(R.plurals.settings_channel_count, channelCount, channelCount)
    } else {
        null
    }
    val statusBadge = accountDiagnosis?.badgeText
    val statusTint = when (accountDiagnosis?.severity) {
        IptvStatusSeverity.WARNING -> Color(0xFFFFB74D)
        IptvStatusSeverity.ERROR -> Color(0xFFFF8A80)
        else -> Color(0xFFB0BDCC)
    }
    val compactSubtitle = when {
        isPlugin -> listOfNotNull(typeLabel, pluginVersion?.let { "v$it" }).joinToString(" · ")
        isXtream -> listOfNotNull(
            "Xtream",
            statusBadge.takeIf { accountDiagnosis?.severity == IptvStatusSeverity.OK },
            channelCountText,
            expiryText,
            if (channelCount == null && expiryText == null && statusBadge == null) sourcePreview else null,
        ).joinToString(" · ")
        else -> listOfNotNull(
            typeLabel,
            statusBadge.takeIf { accountDiagnosis?.severity == IptvStatusSeverity.OK },
            channelCountText,
            sourcePreview,
        ).joinToString(" · ")
    }

    if (!isTv) {
        val phoneSummary = when {
            isPlugin -> listOfNotNull(pluginVersion?.let { "v$it" }, typeLabel.takeIf { isActive })
                .joinToString(" · ").ifBlank { typeLabel }
            isXtream -> listOfNotNull(
                channelCountText,
                expiryText,
                typeLabel.takeIf { isActive && statusBadge == null },
                sourcePreview.takeIf { expiryText == null && statusBadge == null },
            ).joinToString(" · ")
            else -> listOfNotNull(
                channelCountText,
                typeLabel.takeIf { isActive && statusBadge == null },
                sourcePreview,
            ).joinToString(" · ")
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isActive) EmirCardSurface else Color(0xFF131A26))
                .border(BorderStroke(1.dp, Color(0xFF223044)), RoundedCornerShape(12.dp))
                .activeSourceStripe(isActive, Color(0xFF00E676))
                .padding(horizontal = 8.dp, vertical = 3.dp)
                .testTag("iptv_playlist_card_${playlist.id}")
        ) {
            IptvPhonePlaylistRow(
                name = playlist.name,
                typeLabel = typeLabel,
                summary = phoneSummary,
                statusPrefix = statusBadge,
                statusPrefixColor = statusTint,
                isActive = isActive,
                onSelect = onSelect,
                onRefresh = onRefresh,
                onEdit = onEdit,
                onPluginSettings = onPluginSettings,
                onDelete = onDelete,
            )
        }
        return
    }

    val cardFocusRequester = remember { FocusRequester() }
    val optionsFocusRequester = remember { FocusRequester() }
    var isCardFocused by remember { mutableStateOf(false) }
    var isOptionsFocused by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(11.dp)
    val rowPrimaryAction = if (isActive) onOpenActions else onSelect

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvSurface(
            onClick = rowPrimaryAction,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isActive) Color(0xFF10222A) else Color(0xFF131A26),
                focusedContainerColor = Color(0xFF182A40),
            ),
            shape = ClickableSurfaceDefaults.shape(cardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.005f),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 54.dp)
                .focusRequester(cardFocusRequester)
                .focusProperties {
                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                    right = optionsFocusRequester
                }
                .onFocusChanged { isCardFocused = it.isFocused }
                .onDpadClick(rowPrimaryAction)
                .border(
                    BorderStroke(
                        if (isCardFocused) 2.dp else 1.dp,
                        when {
                            isCardFocused -> EmirFocusBorder
                            isActive -> Color(0xFF1F3B36)
                            else -> Color(0xFF223044)
                        },
                    ),
                    cardShape,
                )
                .testTag("iptv_playlist_card_${playlist.id}"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .activeSourceStripe(isActive, Color(0xFF00E676))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isActive) Color(0xFF00E676) else Color(0xFF64748B))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = playlist.name,
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isActive) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF00E676).copy(alpha = 0.16f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(stringResource(R.string.settings_status_active), color = Color(0xFF00E676), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                        if (!statusBadge.isNullOrBlank() && accountDiagnosis?.severity != IptvStatusSeverity.OK) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(statusTint.copy(alpha = 0.16f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(statusBadge, color = statusTint, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = compactSubtitle,
                        color = if (isCardFocused) Color(0xFFB5C7DC) else Color(0xFF8396AE),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isCardFocused) {
                    Text(
                        text = stringResource(if (isActive) R.string.settings_hint_ok_options else R.string.settings_hint_ok_activate),
                        color = Color(0xFF38D9F0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        // Tüm satırlarda tek dikey sütunda hizalanmış seçenekler (⋯) düğmesi
        TvSurface(
            onClick = onOpenActions,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF131A26),
                focusedContainerColor = Color(0xFF1E3F68),
            ),
            shape = ClickableSurfaceDefaults.shape(cardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            modifier = Modifier
                .width(46.dp)
                .fillMaxHeight()
                .heightIn(min = 54.dp)
                .focusRequester(optionsFocusRequester)
                .focusProperties {
                    left = cardFocusRequester
                    right = FocusRequester.Cancel
                }
                .onFocusChanged { isOptionsFocused = it.isFocused }
                .onDpadClick(onOpenActions)
                .border(
                    BorderStroke(
                        if (isOptionsFocused) 2.dp else 1.dp,
                        if (isOptionsFocused) EmirFocusBorder else Color(0xFF223044),
                    ),
                    cardShape,
                )
                .testTag("iptv_playlist_options_${playlist.id}"),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val dotColor = if (isOptionsFocused) Color.White else Color(0xFF9EB0C8)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .size(3.5.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }
            }
        }
    }
}
