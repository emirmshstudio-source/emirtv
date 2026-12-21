package com.example.emirtv.ui.screens

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.emirtv.model.Channel
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import android.view.KeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.model.InfoBarStyle
import com.example.emirtv.util.onDpadClick
import com.example.emirtv.ui.components.trackTvQuickNavigationFocus
import com.example.emirtv.ui.components.MobileBackButton
import android.util.Log
import com.example.emirtv.model.MainSection
import com.example.emirtv.model.VodCategory
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.ui.components.PlaylistPickerBar
import com.example.emirtv.ui.components.ExtensionSource
import com.example.emirtv.ui.components.SectionPickerTab
import com.example.emirtv.ui.components.isMediaSourceExcluded

@Composable
internal fun localizedBuiltInCategoryLabel(category: String): String = when (category) {
    "Tümü" -> stringResource(R.string.category_all)
    "Tüm Kanallar" -> stringResource(R.string.category_all_channels)
    "Favoriler" -> stringResource(R.string.category_favorites)
    "Genel" -> stringResource(R.string.category_general)
    "Filmler" -> stringResource(R.string.category_movies)
    "Diziler" -> stringResource(R.string.category_series)
    else -> category
}

/**
 * Üst bar aksiyon grubu (Yenile, Kaynaklar, Görünüm Stili)
 * - TV ve Yatay Telefonda: Butonlar sabit ve doğrudan erişilebilirdir.
 * - Dikey Telefonda: Sağdaki ok tuşuna basıldığında yana doğru kayarak açılır.
 */
@Composable
internal fun TopBarActionGroup(
    isTv: Boolean,
    isLandscape: Boolean,
    currentSection: MainSection,
    infoBarStyle: InfoBarStyle,
    hasChannels: Boolean,
    onRefreshClick: (() -> Unit)?,
    onPlaylistsClick: (() -> Unit)?,
    onToggleInfoBarStyle: (() -> Unit)?,
    refreshFocusRequester: FocusRequester,
    playlistFocusRequester: FocusRequester,
    osdStyleFocusRequester: FocusRequester,
    seriesTabFocusRequester: FocusRequester,
    channelFocusRequester: FocusRequester,
    sectionContentFocusRequester: FocusRequester,
    isCompactSidebar: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isPortraitPhone = !isTv && !isLandscape
    var isActionsExpanded by remember { mutableStateOf(false) }

    val downTarget = when (currentSection) {
        MainSection.LIVE_TV -> channelFocusRequester.takeIf { hasChannels }
        else -> sectionContentFocusRequester
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isCompactSidebar) 5.dp else 8.dp)
    ) {
        if (isPortraitPhone) {
            // Sadece dikey telefonda: Ok tuşuna basınca butonlar yana doğru kayarak açılır
            AnimatedVisibility(
                visible = isActionsExpanded,
                enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
                exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onRefreshClick != null) {
                        TopBarActionButton(
                            isTv = false,
                            text = "",
                            icon = Icons.Default.Refresh,
                            fontSize = 14.sp,
                            paddingHorizontal = 11.dp,
                            paddingVertical = 8.dp,
                            onClick = onRefreshClick,
                            modifier = Modifier.testTag("live_refresh")
                        )
                    }
                    if (onPlaylistsClick != null) {
                        TopBarActionButton(
                            isTv = false,
                            text = stringResource(R.string.home_action_settings),
                            icon = Icons.Default.Settings,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            paddingHorizontal = 12.dp,
                            paddingVertical = 8.dp,
                            onClick = onPlaylistsClick,
                            modifier = Modifier.testTag("live_playlists")
                        )
                    }
                    if (onToggleInfoBarStyle != null) {
                        TopBarActionButton(
                            isTv = false,
                            text = if (infoBarStyle == InfoBarStyle.MODERN) {
                                stringResource(R.string.home_osd_style_detailed)
                            } else {
                                stringResource(R.string.home_osd_style_compact)
                            },
                            iconResId = R.drawable.ic_aspect_ratio,
                            fontSize = 14.sp,
                            paddingHorizontal = 11.dp,
                            paddingVertical = 8.dp,
                            onClick = onToggleInfoBarStyle,
                            modifier = Modifier.testTag("live_osd_style")
                        )
                    }
                }
            }

            // Aç / Kapa Ok Butonu (Diğer butonlarla tam uyumlu zemin, yükseklik ve köşe)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = if (isActionsExpanded) 0.16f else 0.08f))
                    .clickable { isActionsExpanded = !isActionsExpanded }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        id = if (isActionsExpanded) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left
                    ),
                    contentDescription = if (isActionsExpanded) {
                        stringResource(R.string.home_action_collapse)
                    } else {
                        stringResource(R.string.home_action_expand)
                    },
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            // TV ve Yatay Telefonda: Butonlar doğrudan görünür ve sabittir
            if (onRefreshClick != null) {
                TopBarActionButton(
                    isTv = isTv,
                    text = "",
                            icon = Icons.Default.Refresh,
                    fontSize = if (isCompactSidebar) 13.sp else 14.sp,
                    paddingHorizontal = if (isCompactSidebar) 9.dp else 11.dp,
                    paddingVertical = if (isCompactSidebar) 6.dp else 8.dp,
                    onClick = onRefreshClick,
                    modifier = Modifier
                        .testTag("live_refresh")
                        .focusRequester(refreshFocusRequester)
                        .focusProperties {
                            left = seriesTabFocusRequester
                            if (onPlaylistsClick != null) right = playlistFocusRequester
                            else if (onToggleInfoBarStyle != null) right = osdStyleFocusRequester
                            if (downTarget != null) down = downTarget
                        }
                )
            }

            if (onPlaylistsClick != null) {
                TopBarActionButton(
                    isTv = isTv,
                    text = if (isCompactSidebar) "" else stringResource(R.string.home_action_settings),
                    icon = Icons.Default.Settings,
                    fontSize = if (isCompactSidebar) 13.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    paddingHorizontal = if (isCompactSidebar) 9.dp else 12.dp,
                    paddingVertical = if (isCompactSidebar) 6.dp else 8.dp,
                    onClick = onPlaylistsClick,
                    modifier = Modifier
                        .testTag("live_playlists")
                        .focusRequester(playlistFocusRequester)
                        .focusProperties {
                            if (onRefreshClick != null) left = refreshFocusRequester
                            else left = seriesTabFocusRequester
                            if (onToggleInfoBarStyle != null) right = osdStyleFocusRequester
                            if (downTarget != null) down = downTarget
                        }
                )
            }

            if (onToggleInfoBarStyle != null) {
                TopBarActionButton(
                    isTv = isTv,
                    text = if (infoBarStyle == InfoBarStyle.MODERN) {
                        stringResource(R.string.home_osd_style_detailed)
                    } else {
                        stringResource(R.string.home_osd_style_compact)
                    },
                    iconResId = R.drawable.ic_aspect_ratio,
                    fontSize = if (isCompactSidebar) 13.sp else 14.sp,
                    paddingHorizontal = if (isCompactSidebar) 9.dp else 11.dp,
                    paddingVertical = if (isCompactSidebar) 6.dp else 8.dp,
                    onClick = onToggleInfoBarStyle,
                    modifier = Modifier
                        .testTag("live_osd_style")
                        .focusRequester(osdStyleFocusRequester)
                        .focusProperties {
                            if (onPlaylistsClick != null) left = playlistFocusRequester
                            else if (onRefreshClick != null) left = refreshFocusRequester
                            else left = seriesTabFocusRequester
                            if (downTarget != null) down = downTarget
                        }
                )
            }
        }
    }
}

/**
 * Üst bar aksiyon butonları (Yenile, Kaynaklar, Stil) için ortak bileşen
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TopBarActionButton(
    isTv: Boolean,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconResId: Int? = null,
    backgroundColor: Color = Color.White.copy(alpha = 0.08f),
    textColor: Color = Color.White,
    fontSize: TextUnit = 13.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    focusedTextColor: Color = Color.White,
    paddingHorizontal: Dp = 12.dp,
    paddingVertical: Dp = 8.dp,
) {
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = {
                Log.d("TvFocus", "TopBarActionButton[$text] TvSurface onClick triggered")
                onClick()
            },
            colors = ClickableSurfaceDefaults.colors(
                containerColor = backgroundColor,
                focusedContainerColor = Color(0xFF1E3F68)
            ),
            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
            modifier = modifier
                .trackTvQuickNavigationFocus()
                .onFocusChanged { 
                    isFocused = it.isFocused 
                    Log.d("TvFocus", "TopBarActionButton[$text] focusChanged: isFocused=${it.isFocused}")
                }
                .onDpadClick { 
                    Log.d("TvFocus", "TopBarActionButton[$text] onDpadClick triggered")
                    onClick() 
                }
                .border(
                    BorderStroke(
                        if (isFocused) 2.dp else 0.dp,
                        if (isFocused) EmirFocusBorder else Color.Transparent
                    ),
                    RoundedCornerShape(8.dp)
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = paddingHorizontal, vertical = paddingVertical)
            ) {
                if (iconResId != null) {
                    Icon(
                        painter = painterResource(id = iconResId),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isFocused) focusedTextColor else textColor
                    )
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isFocused) focusedTextColor else textColor
                    )
                }
                if (text.isNotBlank()) {
                    Text(
                        text = text,
                        color = if (isFocused) focusedTextColor else textColor,
                        fontWeight = if (isFocused) FontWeight.ExtraBold else fontWeight,
                        fontSize = fontSize,
                    )
                }
            }
        }
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .background(backgroundColor)
                .clickable { onClick() }
                .padding(horizontal = paddingHorizontal, vertical = paddingVertical),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (iconResId != null) {
                    Icon(
                        painter = painterResource(id = iconResId),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = textColor
                    )
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = textColor
                    )
                }
                if (text.isNotBlank()) {
                    Text(
                        text = text,
                        color = textColor,
                        fontWeight = fontWeight,
                        fontSize = fontSize
                    )
                }
            }
        }
    }
}

/**
 * Yan panel ve boş durumlar için ortak yardımcı aksiyon butonu
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ActionSidebarButton(
    isTv: Boolean,
    text: String,
    backgroundColor: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconVector: ImageVector? = null,
    iconResId: Int? = null,
) {
    if (isTv) {
        var isBtnFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = backgroundColor,
                focusedContainerColor = Color(0xFF1E3F68)
            ),
            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
            modifier = modifier
                .fillMaxWidth()
                .trackTvQuickNavigationFocus()
                .onFocusChanged { isBtnFocused = it.isFocused }
                .onDpadClick { onClick() }
                .border(
                    BorderStroke(
                        if (isBtnFocused) 2.dp else 1.dp,
                        if (isBtnFocused) EmirFocusBorder else Color.White.copy(alpha = 0.12f)
                    ),
                    RoundedCornerShape(8.dp)
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp)
            ) {
                if (iconResId != null) {
                    Icon(
                        painter = painterResource(id = iconResId),
                        contentDescription = null,
                        tint = if (isBtnFocused) Color.White else textColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                } else if (iconVector != null) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = if (isBtnFocused) Color.White else textColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    color = if (isBtnFocused) Color.White else textColor,
                    fontWeight = if (isBtnFocused) FontWeight.ExtraBold else FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(backgroundColor)
                .clickable { onClick() }
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (iconResId != null) {
                    Icon(
                        painter = painterResource(id = iconResId),
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                } else if (iconVector != null) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    color = textColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

/**
 * VOD (Film / Dizi) Kategori Listesi
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun VodCategoryColumn(
    isTv: Boolean,
    categories: List<VodCategory>,
    selectedCategoryId: String?,
    onSelect: (String) -> Unit,
    initialFocusRequester: FocusRequester,
    testTagPrefix: String
) {
    if (isTv) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(categories.size, key = { categories[it].id }) { index ->
                val cat = categories[index]
                val isSelected = (cat.id == selectedCategoryId)
                var isCatFocused by remember { mutableStateOf(false) }
                TvSurface(
                    onClick = { onSelect(cat.id) },
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (isSelected) Color(0xFF16253B) else Color.Transparent,
                        focusedContainerColor = Color(0xFF1E3F68)
                    ),
                    shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .trackTvQuickNavigationFocus()
                        .testTag("${testTagPrefix}_$index")
                        .then(
                            if (cat.id == selectedCategoryId || (index == 0 && categories.none { it.id == selectedCategoryId })) {
                                Modifier.focusRequester(initialFocusRequester)
                            } else Modifier
                        )
                        .onFocusChanged {
                            isCatFocused = it.isFocused
                        }
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                            ) {
                                onSelect(cat.id)
                                false
                            } else {
                                false
                            }
                        }
                        .onDpadClick { onSelect(cat.id) }
                        .border(
                            BorderStroke(
                                if (isCatFocused) 2.dp else 0.dp,
                                if (isCatFocused) EmirFocusBorder else Color.Transparent
                            ),
                            RoundedCornerShape(8.dp)
                        )
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        // Sol Kenar Dikey Şeridi (Sadece seçili kategoride görünür)
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .width(3.5.dp)
                                    .height(20.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFF00E5FF))
                            )
                        }
                        Text(
                            text = localizedBuiltInCategoryLabel(cat.name),
                            color = if (isCatFocused || isSelected) Color.White else Color.LightGray.copy(alpha = 0.8f),
                            fontWeight = if (isCatFocused || isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp)
                        )
                    }
                }
            }
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(categories) { _, cat ->
                val isSelected = (cat.id == selectedCategoryId)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) Color(0xFF16253B) else Color.Transparent)
                        .clickable { onSelect(cat.id) }
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .align(Alignment.CenterStart)
                                .width(3.5.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF00E5FF))
                        )
                    }
                    Text(
                        text = localizedBuiltInCategoryLabel(cat.name),
                        color = Color.White,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp)
                    )
                }
            }
        }
    }
}

/**
 * Üst sekme ve aksiyon grubu.
 * [isCompactSidebar] true olduğunda sol çekmece menüsünün tavanına tam oturacak şekilde kompakt davranır.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun HomeScreenTopBar(
    isTv: Boolean,
    isLandscape: Boolean,
    currentSection: MainSection,
    onSectionChange: (MainSection) -> Unit,
    channelsToDisplay: List<Channel>,
    movieCategories: List<VodCategory>,
    movies: List<Movie>,
    seriesCategories: List<VodCategory>,
    seriesList: List<Series>,
    onRefreshClick: (() -> Unit)?,
    onPlaylistsClick: (() -> Unit)?,
    onToggleInfoBarStyle: (() -> Unit)?,
    infoBarStyle: InfoBarStyle,
    statusMessage: String?,
    selectedTabFocusRequester: FocusRequester,
    seriesTabFocusRequester: FocusRequester,
    channelFocusRequester: FocusRequester,
    sectionContentFocusRequester: FocusRequester,
    refreshFocusRequester: FocusRequester,
    playlistFocusRequester: FocusRequester,
    osdStyleFocusRequester: FocusRequester,
    isCompactSidebar: Boolean = false,
    playlists: List<PlaylistEntity> = emptyList(),
    activePlaylist: PlaylistEntity? = null,
    onSelectPlaylist: ((String) -> Unit)? = null,
    onDeletePlaylist: ((String) -> Unit)? = null,
    extensions: List<ExtensionSource> = emptyList(),
    activeExtensionId: String? = null,
    onSelectExtension: ((String) -> Unit)? = null,
    mediaExcludedPlaylistIds: Set<String> = emptySet(),
    demoPlaylistUrl: String? = null,
    playlistPickerEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = if (!isTv) 8.dp else if (isCompactSidebar) 10.dp else 20.dp,
                end = if (isCompactSidebar) 10.dp else 20.dp,
                top = if (isCompactSidebar) 7.dp else if (isTv) 10.dp else 8.dp,
                bottom = if (isCompactSidebar) 7.dp else if (isTv) 10.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (isCompactSidebar) Arrangement.SpaceBetween else Arrangement.spacedBy(10.dp)
    ) {
        if (!isTv) {
            MobileBackButton()
        }

        // Sekmeler (Canlı TV / Film & Dizi - Kaynak Duyarlı)
        Row(
            modifier = if (isCompactSidebar) Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())
                       else Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isCompactSidebar) 6.dp else 12.dp)
        ) {
            val liveDownTarget = channelFocusRequester.takeIf { channelsToDisplay.isNotEmpty() }
            val mediaDownTarget = sectionContentFocusRequester.takeIf {
                movieCategories.isNotEmpty() || movies.isNotEmpty() ||
                    seriesCategories.isNotEmpty() || seriesList.isNotEmpty() || onPlaylistsClick != null
            }
            val mediaRightTarget = if (onRefreshClick != null) refreshFocusRequester
                                  else if (onPlaylistsClick != null) playlistFocusRequester
                                  else if (onToggleInfoBarStyle != null) osdStyleFocusRequester
                                  else FocusRequester.Default

            val liveActiveTitle = activePlaylist?.name?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.home_live_tv)
            val mediaActiveTitle = extensions.firstOrNull { it.id == activeExtensionId }?.name
                ?: activePlaylist?.takeUnless { isMediaSourceExcluded(it, mediaExcludedPlaylistIds) }?.name?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.home_media_section)

            SectionPickerTab(
                isTv = isTv,
                section = MainSection.LIVE_TV,
                currentSection = currentSection,
                onSectionChange = onSectionChange,
                icon = "",
                iconResId = com.example.emirtv.R.drawable.ic_live_tv,
                activeTitle = liveActiveTitle,
                playlists = playlists,
                activePlaylist = activePlaylist,
                onSelectPlaylist = onSelectPlaylist ?: {},
                extensions = extensions,
                activeExtensionId = activeExtensionId,
                onSelectExtension = onSelectExtension,
                onAddPlaylist = onPlaylistsClick,
                onRefreshClick = onRefreshClick,
                focusRequester = selectedTabFocusRequester,
                downFocusRequester = liveDownTarget,
                rightFocusRequester = seriesTabFocusRequester,
                isCompactSidebar = isCompactSidebar,
                enabled = playlistPickerEnabled,
            )

            SectionPickerTab(
                isTv = isTv,
                section = MainSection.MEDIA,
                currentSection = currentSection,
                onSectionChange = onSectionChange,
                icon = "",
                iconResId = com.example.emirtv.R.drawable.ic_video_library,
                activeTitle = mediaActiveTitle,
                playlists = playlists,
                activePlaylist = activePlaylist,
                onSelectPlaylist = onSelectPlaylist ?: {},
                extensions = extensions,
                activeExtensionId = activeExtensionId,
                onSelectExtension = onSelectExtension,
                mediaExcludedPlaylistIds = mediaExcludedPlaylistIds,
                onAddPlaylist = onPlaylistsClick,
                onRefreshClick = onRefreshClick,
                focusRequester = seriesTabFocusRequester,
                downFocusRequester = mediaDownTarget,
                leftFocusRequester = selectedTabFocusRequester,
                rightFocusRequester = mediaRightTarget,
                isCompactSidebar = isCompactSidebar,
                enabled = playlistPickerEnabled,
            )
        }

        TopBarActionGroup(
            isTv = isTv,
            isLandscape = isLandscape,
            currentSection = currentSection,
            infoBarStyle = infoBarStyle,
            hasChannels = channelsToDisplay.isNotEmpty(),
            onRefreshClick = onRefreshClick,
            onPlaylistsClick = onPlaylistsClick,
            onToggleInfoBarStyle = onToggleInfoBarStyle,
            refreshFocusRequester = refreshFocusRequester,
            playlistFocusRequester = playlistFocusRequester,
            osdStyleFocusRequester = osdStyleFocusRequester,
            seriesTabFocusRequester = seriesTabFocusRequester,
            channelFocusRequester = channelFocusRequester,
            sectionContentFocusRequester = sectionContentFocusRequester,
            isCompactSidebar = isCompactSidebar
        )
    }
}

@Composable
internal fun TvPlaylistRefreshTopBar(
    playlists: List<PlaylistEntity>,
    activePlaylist: PlaylistEntity?,
    onSelectPlaylist: ((String) -> Unit)?,
    onDeletePlaylist: ((String) -> Unit)?,
    currentSection: MainSection = MainSection.LIVE_TV,
    extensions: List<ExtensionSource> = emptyList(),
    activeExtensionId: String? = null,
    onSelectExtension: ((String) -> Unit)? = null,
    onAddPlaylist: (() -> Unit)?,
    demoPlaylistUrl: String?,
    onRefreshClick: (() -> Unit)?,
    playlistFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester?,
    playlistPickerEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val hasPlaylistPicker = ((playlists.isNotEmpty() || extensions.isNotEmpty()) &&
        onSelectPlaylist != null) || onAddPlaylist != null || onRefreshClick != null

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasPlaylistPicker) {
            PlaylistPickerBar(
                isTv = true,
                playlists = playlists,
                activePlaylist = activePlaylist,
                onSelectPlaylist = onSelectPlaylist ?: {},
                currentSection = currentSection,
                extensions = extensions,
                activeExtensionId = activeExtensionId,
                onSelectExtension = onSelectExtension,
                onOpenSources = onAddPlaylist,
                onRefreshClick = onRefreshClick,
                capsuleFocusRequester = playlistFocusRequester,
                downFocusRequester = downFocusRequester,
                enabled = playlistPickerEnabled,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
