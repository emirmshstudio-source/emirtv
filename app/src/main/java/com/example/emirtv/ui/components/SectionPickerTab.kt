package com.example.emirtv.ui.components

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.model.MainSection
import com.example.emirtv.util.onDpadClick

/**
 * Hem TV kumandası hem dokunmatik telefon/tablet için kaynak-duyarlı sekme bileşeni.
 * - İlk basışta ilgili bölüme (Canlı TV veya Film/Dizi) geçer.
 * - Zaten aktif olan sekmeye tekrar basıldığında yüklü kaynak/eklenti listesini açılır menü (popup) olarak sunar.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SectionPickerTab(
    isTv: Boolean,
    section: MainSection,
    currentSection: MainSection,
    onSectionChange: (MainSection) -> Unit,
    icon: String,
    iconResId: Int? = null,
    activeTitle: String,
    playlists: List<PlaylistEntity>,
    activePlaylist: PlaylistEntity?,
    onSelectPlaylist: (String) -> Unit,
    extensions: List<ExtensionSource> = emptyList(),
    activeExtensionId: String? = null,
    onSelectExtension: ((String) -> Unit)? = null,
    mediaExcludedPlaylistIds: Set<String> = emptySet(),
    onAddPlaylist: (() -> Unit)? = null,
    onRefreshClick: (() -> Unit)? = null,
    focusRequester: FocusRequester,
    downFocusRequester: FocusRequester? = null,
    leftFocusRequester: FocusRequester? = null,
    rightFocusRequester: FocusRequester? = null,
    isCompactSidebar: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val isSelected = (currentSection == section)
    val sourceFocusRecovery = if (isTv) rememberSourceFocusRecovery(enabled, focusRequester) else null

    PlaylistPickerBar(
        isTv = isTv,
        playlists = playlists,
        activePlaylist = activePlaylist,
        onSelectPlaylist = onSelectPlaylist,
        currentSection = section,
        extensions = extensions,
        activeExtensionId = activeExtensionId,
        onSelectExtension = onSelectExtension,
        mediaExcludedPlaylistIds = mediaExcludedPlaylistIds,
        onOpenSources = onAddPlaylist,
        onRefreshClick = onRefreshClick,
        capsuleFocusRequester = focusRequester,
        upFocusRequester = null,
        downFocusRequester = downFocusRequester,
        rightFocusRequester = rightFocusRequester,
        enabled = enabled,
        modifier = modifier,
        customTrigger = { isMenuExpanded, toggleMenu ->
            val handleTabClick = {
                if (!isSelected) {
                    onSectionChange(section)
                } else {
                    toggleMenu()
                }
            }

            val arrowIcon = if (isMenuExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown

            if (isTv) {
                var isTabFocused by remember { mutableStateOf(false) }

                TvSurface(
                    onClick = handleTabClick,
                    enabled = enabled,
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (isSelected) Color(0xFF132638) else Color.White.copy(alpha = 0.08f),
                        focusedContainerColor = if (isSelected) Color(0xFF1E3F68) else Color(0xFF1E293B)
                    ),
                    shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                    modifier = Modifier
                        .testTag("section_tab_${section.name}")
                        .trackTvQuickNavigationFocus()
                        .focusRequester(focusRequester)
                        .focusProperties {
                            canFocus = enabled
                            if (isSelected && downFocusRequester != null && !isMenuExpanded) {
                                down = downFocusRequester
                            }
                            if (leftFocusRequester != null && leftFocusRequester != FocusRequester.Default) {
                                left = leftFocusRequester
                            }
                            if (rightFocusRequester != null && rightFocusRequester != FocusRequester.Default) {
                                right = rightFocusRequester
                            }
                        }
                        .onFocusChanged {
                            sourceFocusRecovery?.invoke(it)
                            isTabFocused = enabled && it.isFocused
                        }
                        .onDpadClick { if (enabled) handleTabClick() }
                        .border(
                            BorderStroke(
                                width = if (isTabFocused) 2.dp else if (isSelected) 1.dp else 0.dp,
                                color = if (isTabFocused) EmirFocusBorder else if (isSelected) Color(0xFF2D556E) else Color.Transparent
                            ),
                            RoundedCornerShape(8.dp)
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(
                            horizontal = if (isCompactSidebar) 8.dp else 16.dp,
                            vertical = if (isCompactSidebar) 6.dp else 8.dp
                        )
                    ) {
                        if (iconResId != null) {
                            Icon(
                                painter = painterResource(id = iconResId),
                                contentDescription = null,
                                modifier = Modifier.size(if (isCompactSidebar) 17.dp else 20.dp),
                                tint = if (isTabFocused || isSelected) Color.White else Color(0xFFBAC7D5)
                            )
                        } else {
                            Text(
                                text = icon,
                                fontSize = if (isCompactSidebar) 13.sp else 14.sp
                            )
                        }
                        Text(
                            text = activeTitle,
                            color = if (isTabFocused || isSelected) Color.White else Color.LightGray,
                            fontWeight = if (isTabFocused || isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = if (isCompactSidebar) 12.sp else 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = if (isCompactSidebar) 110.dp else 170.dp)
                        )
                        Icon(
                            imageVector = arrowIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (isTabFocused || isSelected) Color.White else Color(0xFFBAC7D5)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .testTag("section_tab_${section.name}")
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) Color(0xFF132638) else Color.White.copy(alpha = 0.08f))
                        .border(
                            BorderStroke(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = if (isSelected) Color(0xFF2E5C75) else Color.Transparent
                            ),
                            RoundedCornerShape(8.dp)
                        )
                        .clickable(enabled = enabled) { handleTabClick() }
                        .padding(
                            horizontal = if (isCompactSidebar) 8.dp else 14.dp,
                            vertical = if (isCompactSidebar) 6.dp else 8.dp
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (iconResId != null) {
                            Icon(
                                painter = painterResource(id = iconResId),
                                contentDescription = null,
                                modifier = Modifier.size(if (isCompactSidebar) 16.dp else 19.dp),
                                tint = if (isSelected) Color.White else Color(0xFFBAC7D5)
                            )
                        } else {
                            Text(
                                text = icon,
                                fontSize = if (isCompactSidebar) 13.sp else 14.sp
                            )
                        }
                        Text(
                            text = activeTitle,
                            color = Color.White,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = if (isCompactSidebar) 12.sp else 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = if (isCompactSidebar) 110.dp else 150.dp)
                        )
                        Icon(
                            imageVector = arrowIcon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isSelected) Color.White else Color(0xFFBAC7D5)
                        )
                    }
                }
            }
        }
    )
}
