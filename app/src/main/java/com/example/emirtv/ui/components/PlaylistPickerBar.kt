package com.example.emirtv.ui.components

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Surface as MobileSurface
import com.example.emirtv.util.onDpadClick
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.data.DemoPlaylistConfig
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.model.MainSection
import kotlinx.coroutines.delay

/**
 * Kompakt Kaynak Seçici Kapsülü.
 * Canlı TV ve Film/Dizi bölümleri için bağlamsal çalışır; ilgili bölüme ait
 * kaynakları filtreleyerek ekran sıçramalarını ve kafa karışıklığını önler.
 */
data class ExtensionSource(
    val id: String,
    val name: String,
    val supportsLive: Boolean = false,
    val supportsMedia: Boolean = true,
)

internal fun isMediaSourceExcluded(
    playlist: PlaylistEntity,
    mediaExcludedPlaylistIds: Set<String>
): Boolean {
    if (playlist.id in mediaExcludedPlaylistIds) return true
    if (playlist.type.equals(PlaylistType.M3U.name, ignoreCase = true)) {
        val url = playlist.url?.trim()
        if (url != null && (url == DemoPlaylistConfig.URL || url in DemoPlaylistConfig.legacyUrls)) {
            return true
        }
    }
    return false
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlaylistPickerBar(
    isTv: Boolean,
    playlists: List<PlaylistEntity>,
    activePlaylist: PlaylistEntity?,
    onSelectPlaylist: (String) -> Unit,
    currentSection: MainSection = MainSection.LIVE_TV,
    extensions: List<ExtensionSource> = emptyList(),
    activeExtensionId: String? = null,
    onSelectExtension: ((String) -> Unit)? = null,
    mediaExcludedPlaylistIds: Set<String> = emptySet(),
    onOpenSources: (() -> Unit)? = null,
    onRefreshClick: (() -> Unit)? = null,
    capsuleFocusRequester: FocusRequester = remember { FocusRequester() },
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    rightFocusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    fillWidth: Boolean = false,
    showLabel: Boolean = true,
    showDropdownArrow: Boolean = false,
    onMenuExpandedChange: ((Boolean) -> Unit)? = null,
    customTrigger: (@Composable (isMenuExpanded: Boolean, toggleMenu: () -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var isMenuExpanded by remember { mutableStateOf(false) }
    var isCapsuleFocused by remember { mutableStateOf(false) }
    val sourcesFocusRequester = remember { FocusRequester() }
    val refreshFocusRequester = remember { FocusRequester() }
    val capsuleHeight = if (isTv) 36.dp else 34.dp
    val capsuleStartPadding = if (customTrigger != null || fillWidth) 0.dp else if (isTv) 10.dp else 0.dp
    val capsuleEndPadding = if (customTrigger != null || fillWidth || !isTv) 0.dp else 10.dp
    val capsuleBottomPadding = if (customTrigger != null || fillWidth) 0.dp else if (isTv) 4.dp else 0.dp
    val popupOffset = with(LocalDensity.current) {
        IntOffset(capsuleStartPadding.roundToPx(), (capsuleHeight + 4.dp).roundToPx())
    }

    fun setMenuExpanded(expanded: Boolean) {
        if (isMenuExpanded == expanded) return
        isMenuExpanded = expanded
        onMenuExpandedChange?.invoke(expanded)
    }

    DisposableEffect(Unit) {
        onDispose { onMenuExpandedChange?.invoke(false) }
    }

    // Menü açıkken ilk Back basışında yalnızca menüyü kapat
    BackHandler(enabled = enabled && isMenuExpanded) {
        setMenuExpanded(false)
        if (isTv) capsuleFocusRequester.requestFocus()
    }

    LaunchedEffect(enabled) {
        if (!enabled) {
            setMenuExpanded(false)
        }
    }
    val sourceFocusRecovery = if (isTv) rememberSourceFocusRecovery(enabled, capsuleFocusRequester) else null

    // 1. Bölüme göre ilgili eklentileri filtrele (Canlı TV'de film eklentilerini karıştırma)
    val relevantExtensions = remember(extensions, currentSection) {
        when (currentSection) {
            MainSection.LIVE_TV -> extensions.filter { it.supportsLive }
            MainSection.MEDIA -> extensions.filter { it.supportsMedia }
        }
    }

    val extensionRows = remember(playlists, relevantExtensions) {
        relevantExtensions
            .filterNot { extension -> playlists.any { it.type.equals(PlaylistType.PLUGIN.name, true) && it.url.equals(extension.id, true) } }
            .map { extension ->
                PlaylistEntity(
                    id = "installed_extension:${extension.id}",
                    name = extension.name,
                    type = PlaylistType.PLUGIN.name,
                    url = extension.id
                )
            }
    }
    val extensionRowIds = remember(extensionRows) { extensionRows.mapTo(mutableSetOf()) { it.id } }

    // 2. Bölüme göre kaynakları grupla
    val groupedPlaylists = remember(playlists, extensionRows, relevantExtensions, currentSection, mediaExcludedPlaylistIds) {
        when (currentSection) {
            MainSection.LIVE_TV -> {
                val iptv = playlists.filterNot { it.type.equals(PlaylistType.PLUGIN.name, true) }
                val livePlugins = playlists.filter { pl ->
                    pl.type.equals(PlaylistType.PLUGIN.name, true) &&
                        relevantExtensions.any { it.id.equals(pl.url, true) }
                }
                iptv + livePlugins + extensionRows
            }
            MainSection.MEDIA -> {
                val mediaPlugins = playlists.filter { pl ->
                    pl.type.equals(PlaylistType.PLUGIN.name, true) &&
                        relevantExtensions.any { it.id.equals(pl.url, true) }
                }
                val allMediaPlugins = mediaPlugins + extensionRows
                val iptvVod = playlists.filterNot {
                    it.type.equals(PlaylistType.PLUGIN.name, true) ||
                        isMediaSourceExcluded(it, mediaExcludedPlaylistIds)
                }
                allMediaPlugins + iptvVod
            }
        }
    }

    val itemFocusRequesters = remember(groupedPlaylists) {
        List(groupedPlaylists.size) { FocusRequester() }
    }

    Box(
        modifier = modifier.zIndex(20f)
    ) {
        if (customTrigger != null) {
            customTrigger(isMenuExpanded) {
                setMenuExpanded(!isMenuExpanded)
            }
        } else {
            // 1. KOMPAKT KAPSÜL BUTONU
            val capsuleBg = remember(isTv, isCapsuleFocused, isMenuExpanded) {
                when {
                    isMenuExpanded -> Color(0xFF16253B)
                    isTv && isCapsuleFocused -> Color(0xFF1E3F68)
                    else -> Color.White.copy(alpha = 0.08f)
                }
            }

            AdaptivePickerSurface(
                isTv = isTv,
                onClick = {
                    setMenuExpanded(!isMenuExpanded)
                    },
                enabled = enabled,
                containerColor = capsuleBg,
                focusedContainerColor = Color(0xFF1E3F68),
                shape = RoundedCornerShape(8.dp),
                focusedScale = 1f,
                modifier = Modifier
                    .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                    .padding(start = capsuleStartPadding, end = capsuleEndPadding, top = 0.dp, bottom = capsuleBottomPadding)
                    .height(capsuleHeight)
                    .trackTvQuickNavigationFocus(isLeftEdge = true)
                    .testTag("playlist_picker_capsule")
                    .focusRequester(capsuleFocusRequester)
                    .onPreviewKeyEvent { event ->
                        if (isTv && !isMenuExpanded && event.type == KeyEventType.KeyDown) {
                            when {
                                event.key == Key.DirectionDown && downFocusRequester != null ->
                                    runCatching { downFocusRequester.requestFocus() }.getOrDefault(false)
                                event.key == Key.DirectionRight && rightFocusRequester != null ->
                                    runCatching { rightFocusRequester.requestFocus() }.getOrDefault(false)
                                else -> false
                            }
                        } else {
                            false
                        }
                    }
                    .focusProperties {
                        canFocus = enabled
                        if (isTv) {
                            up = upFocusRequester ?: FocusRequester.Cancel
                        } else if (upFocusRequester != null) {
                            up = upFocusRequester
                        }
                    }
                    .onFocusChanged {
                        sourceFocusRecovery?.invoke(it)
                        isCapsuleFocused = enabled && it.isFocused
                    }
                    .then(
                        if (isTv && isCapsuleFocused) {
                            Modifier.border(2.dp, EmirFocusBorder, RoundedCornerShape(8.dp))
                        } else {
                            Modifier
                        }
                    )
            ) {
                Row(
                    modifier = Modifier
                        .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                        .height(capsuleHeight)
                        .padding(horizontal = if (!showLabel) 0.dp else if (isTv) 10.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (showLabel) Arrangement.spacedBy(8.dp) else Arrangement.Center
                ) {
                    if (currentSection == MainSection.LIVE_TV) {
                        Column(
                            modifier = Modifier.width(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf(16.dp, 11.dp, 6.dp).forEach { lineWidth ->
                                Box(
                                    modifier = Modifier
                                        .width(lineWidth)
                                        .height(2.dp)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(Color(0xFF00D7EF))
                                )
                            }
                        }
                    } else {
                        Icon(painter = painterResource(id = R.drawable.ic_video_library), contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF00D7EF))
                    }

                    if (showLabel) {
                        val activeName = when (currentSection) {
                            MainSection.LIVE_TV -> activePlaylist?.name ?: stringResource(R.string.quick_nav_select_live_list)
                            MainSection.MEDIA -> extensions.firstOrNull { it.id == activeExtensionId }?.name
                                ?: activePlaylist?.takeUnless { isMediaSourceExcluded(it, mediaExcludedPlaylistIds) }?.name
                                ?: stringResource(R.string.quick_nav_select_media_source)
                        }
                        Text(
                            text = activeName,
                            color = Color(0xFFF3F6FA),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (fillWidth) Modifier.weight(1f) else Modifier.widthIn(max = 220.dp)
                        )
                        if (showDropdownArrow) {
                            Icon(
                                imageVector = if (isMenuExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = if (isCapsuleFocused || isMenuExpanded) Color(0xFF00E5FF) else Color(0xFF8AA8C7),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Kaynak seçimi ve ilgili yönetim ekranına giden tek kısayol.
        if (enabled && isMenuExpanded) {
            Popup(
                alignment = Alignment.TopStart,
                offset = popupOffset,
                onDismissRequest = {
                    setMenuExpanded(false)
                    if (isTv) capsuleFocusRequester.requestFocus()
                },
                properties = PopupProperties(focusable = true, dismissOnBackPress = true,
                    dismissOnClickOutside = true, clippingEnabled = true)
            ) {
                // Popup penceresi yerleştiği ilk karede aktif listeye (veya ilk aksiyona) odaklan
                LaunchedEffect(Unit) {
                    if (isTv) {
                        withFrameNanos { }
                        val activeIndex = groupedPlaylists.indexOfFirst { item ->
                            when (currentSection) {
                                MainSection.MEDIA -> {
                                    if (activeExtensionId != null) {
                                        item.type.equals(PlaylistType.PLUGIN.name, true) && item.url.equals(activeExtensionId, true)
                                    } else {
                                        item.id == activePlaylist?.id
                                    }
                                }
                                MainSection.LIVE_TV -> {
                                    if (item.type.equals(PlaylistType.PLUGIN.name, true)) {
                                        item.url == activePlaylist?.url
                                    } else {
                                        item.id == activePlaylist?.id
                                    }
                                }
                            }
                        }.coerceAtLeast(0)
                        val targetRequester = if (groupedPlaylists.isEmpty()) {
                            sourcesFocusRequester.takeIf { onOpenSources != null }
                                ?: refreshFocusRequester.takeIf { onRefreshClick != null }
                        } else {
                            itemFocusRequesters.getOrNull(activeIndex)
                        }
                        if (targetRequester != null) {
                            repeat(3) {
                                if (runCatching { targetRequester.requestFocus(); true }.getOrDefault(false)) return@LaunchedEffect
                                withFrameNanos { }
                            }
                        }
                    }
                }
                Column(
                    Modifier.widthIn(min = 280.dp, max = 360.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Color(0xFF0B1019))
                        .border(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && (event.key == Key.Back || event.key == Key.Escape)) {
                                setMenuExpanded(false)
                                if (isTv) capsuleFocusRequester.requestFocus()
                                true
                            } else false
                        }.padding(6.dp).testTag("playlist_picker_popup")
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(painterResource(if (currentSection == MainSection.LIVE_TV) R.drawable.ic_live_tv
                            else R.drawable.ic_video_library), contentDescription = null,
                            modifier = Modifier.size(15.dp), tint = Color.White)
                        Text(if (currentSection == MainSection.LIVE_TV) stringResource(R.string.quick_nav_live_lists_header)
                            else stringResource(R.string.quick_nav_media_providers_header), color = Color(0xFFE5EEF8),
                            fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("playlist_picker_header"))
                    }
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(groupedPlaylists, key = { _, item -> item.id }) { index, item ->
                            val isActive = when (currentSection) {
                                MainSection.MEDIA -> if (activeExtensionId != null)
                                    item.type.equals(PlaylistType.PLUGIN.name, true) && item.url.equals(activeExtensionId, true)
                                    else activePlaylist?.id == item.id
                                MainSection.LIVE_TV -> if (item.type.equals(PlaylistType.PLUGIN.name, true))
                                    item.url == activePlaylist?.url else activePlaylist?.id == item.id
                            }
                            val footerDownFocus = sourcesFocusRequester.takeIf { onOpenSources != null }
                                ?: refreshFocusRequester.takeIf { onRefreshClick != null }
                            PickerItemRow(
                                isTv = isTv, playlist = item, isActive = isActive, currentSection = currentSection,
                                focusRequester = itemFocusRequesters[index],
                                downFocusRequester = if (index == groupedPlaylists.lastIndex) footerDownFocus else null,
                                onSelect = {
                                    if (!isActive) {
                                        if (item.id in extensionRowIds || item.type.equals(PlaylistType.PLUGIN.name, true))
                                            onSelectExtension?.invoke(item.url.orEmpty())
                                        else onSelectPlaylist(item.id)
                                    }
                                    setMenuExpanded(false)
                                    if (isTv) capsuleFocusRequester.requestFocus()
                                }
                            )
                        }
                    }
                    if (onOpenSources != null || onRefreshClick != null) {
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
                        Spacer(Modifier.height(6.dp))
                        val footerActionHeight = if (isTv) 42.dp else 48.dp
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (onOpenSources != null) {
                                PickerFooterAction(
                                    isTv = isTv,
                                    text = stringResource(R.string.quick_nav_settings),
                                    iconVector = Icons.Default.Settings,
                                    accentColor = Color(0xFF00D7EF),
                                    focusRequester = sourcesFocusRequester,
                                    upFocusRequester = itemFocusRequesters.lastOrNull(),
                                    rightFocusRequester = refreshFocusRequester.takeIf { onRefreshClick != null },
                                    modifier = Modifier.weight(1f).testTag("playlist_picker_sources"),
                                    onClick = {
                                        setMenuExpanded(false)
                                        if (isTv) capsuleFocusRequester.requestFocus()
                                        onOpenSources()
                                    }
                                )
                            }
                            if (onRefreshClick != null) {
                                PickerFooterAction(
                                    isTv = isTv,
                                    text = "",
                                    iconVector = Icons.Default.Refresh,
                                    contentDescription = stringResource(R.string.quick_nav_refresh),
                                    accentColor = Color(0xFF00D7EF),
                                    focusRequester = refreshFocusRequester,
                                    upFocusRequester = itemFocusRequesters.lastOrNull(),
                                    leftFocusRequester = sourcesFocusRequester.takeIf { onOpenSources != null },
                                    modifier = Modifier
                                        .then(
                                            if (onOpenSources != null) Modifier.width(footerActionHeight)
                                            else Modifier.fillMaxWidth()
                                        )
                                        .testTag("playlist_picker_refresh"),
                                    onClick = {
                                        setMenuExpanded(false)
                                        if (isTv) capsuleFocusRequester.requestFocus()
                                        onRefreshClick()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Açılır menüdeki tekil liste satırı.
 * Aktif kaynak işaretini korur; seçim yapıldığında menü kapanır.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PickerItemRow(
    isTv: Boolean,
    playlist: PlaylistEntity,
    isActive: Boolean,
    currentSection: MainSection,
    focusRequester: FocusRequester,
    downFocusRequester: FocusRequester?,
    onSelect: () -> Unit
) {
    var isRowFocused by remember { mutableStateOf(false) }

    AdaptivePickerSurface(
        isTv = isTv,
        onClick = onSelect,
        containerColor = Color(0xFF111722),
        focusedContainerColor = Color(0xFF1E3F68),
        shape = RoundedCornerShape(8.dp),
        focusedScale = 1f,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("playlist_picker_item_${playlist.id}")
            .focusRequester(focusRequester)
            .focusProperties {
                right = FocusRequester.Cancel
                if (downFocusRequester != null) down = downFocusRequester
            }
            .onFocusChanged { isRowFocused = it.isFocused }
            .border(
                width = if (isRowFocused) 2.dp else 0.dp,
                color = if (isRowFocused) EmirFocusBorder else Color.Transparent,
                shape = RoundedCornerShape(8.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = when {
                    isActive -> Icons.Default.Check
                    else -> Icons.Default.PlayArrow
                },
                contentDescription = null,
                tint = when {
                    isActive -> Color(0xFF00E5FF)
                    else -> Color(0xFF8E9BAE)
                },
                modifier = Modifier.size(16.dp)
            )

            Text(
                text = playlist.name,
                color = when {
                    isRowFocused || isActive -> Color.White
                    else -> Color(0xFFB0BEC5)
                },
                fontSize = 13.5.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            val badgeText = when {
                playlist.type.equals(PlaylistType.PLUGIN.name, true) -> {
                    if (currentSection == MainSection.LIVE_TV) {
                        stringResource(R.string.quick_nav_badge_live_plugin)
                    } else {
                        stringResource(R.string.quick_nav_badge_plugin)
                    }
                }
                playlist.type.equals(PlaylistType.XTREAM.name, true) -> "XTREAM"
                else -> "M3U"
            }
            val badgeColor = when {
                isActive -> Color(0xFF00E5FF)
                else -> Color(0xFF9AA8BA)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeColor.copy(alpha = 0.16f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PickerFooterAction(
    isTv: Boolean,
    text: String,
    accentColor: Color,
    focusRequester: FocusRequester,
    upFocusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
    leftFocusRequester: FocusRequester? = null,
    rightFocusRequester: FocusRequester? = null,
    iconVector: ImageVector? = null,
    contentDescription: String? = null,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }

    AdaptivePickerSurface(
        isTv = isTv,
        onClick = onClick,
        containerColor = Color(0xFF111722),
        focusedContainerColor = accentColor.copy(alpha = 0.24f),
        shape = RoundedCornerShape(8.dp),
        focusedScale = 1f,
        modifier = modifier
            .height(if (isTv) 42.dp else 48.dp)
            .focusRequester(focusRequester)
            .focusProperties {
                up = upFocusRequester ?: FocusRequester.Cancel
                down = FocusRequester.Cancel
                left = leftFocusRequester ?: FocusRequester.Cancel
                right = rightFocusRequester ?: FocusRequester.Cancel
            }
            .onFocusChanged { isFocused = it.isFocused }
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) EmirFocusBorder else accentColor.copy(alpha = 0.24f),
                shape = RoundedCornerShape(8.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (text.isEmpty()) 0.dp else 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (iconVector != null) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = contentDescription,
                    tint = if (isFocused) Color.White else accentColor,
                    modifier = Modifier.size(if (text.isEmpty()) 18.dp else 15.dp)
                )
                if (text.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(5.dp))
                }
            }
            if (text.isNotEmpty()) {
                Text(
                    text = text,
                    color = if (isFocused) Color.White else accentColor,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AdaptivePickerSurface(
    isTv: Boolean,
    onClick: () -> Unit,
    containerColor: Color,
    focusedContainerColor: Color,
    shape: Shape,
    focusedScale: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (isTv) {
        TvSurface(
            onClick = onClick,
            enabled = enabled,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = containerColor,
                focusedContainerColor = focusedContainerColor,
            ),
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale),
            modifier = modifier.onDpadClick { if (enabled) onClick() },
            content = { content() },
        )
    } else {
        MobileSurface(
            onClick = onClick,
            enabled = enabled,
            color = containerColor,
            shape = shape,
            modifier = modifier,
            content = content,
        )
    }
}
