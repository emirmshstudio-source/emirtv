package com.example.emirtv.ui.screens.settings

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.model.InfoBarStyle
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

private data class OsdStyleOptionUi(
    val style: InfoBarStyle,
    @get:StringRes val titleResId: Int,
    @get:StringRes val descriptionResId: Int,
    val tag: String,
)

private val osdStyleOptions = listOf(
    OsdStyleOptionUi(
        style = InfoBarStyle.COMPACT,
        titleResId = R.string.settings_player_infobar_compact_title,
        descriptionResId = R.string.settings_player_infobar_compact_desc,
        tag = "settings_infobar_style_compact",
    ),
    OsdStyleOptionUi(
        style = InfoBarStyle.MODERN,
        titleResId = R.string.settings_player_infobar_detailed_title,
        descriptionResId = R.string.settings_player_infobar_detailed_desc,
        tag = "settings_infobar_style_modern",
    ),
)

@Composable
fun PlayerSettingsSection(
    isTv: Boolean,
    infoBarStyle: InfoBarStyle,
    onToggleInfoBarStyle: () -> Unit,
    backgroundSourceScanEnabled: Boolean = false,
    onToggleBackgroundSourceScan: () -> Unit = {},
    firstItemFocusRequester: FocusRequester? = null,
    leftMenuFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val compactFocusRequester = firstItemFocusRequester ?: remember { FocusRequester() }
    val modernFocusRequester = remember { FocusRequester() }
    val backgroundScanFocusRequester = remember { FocusRequester() }
    val phoneLandscape = !isTv &&
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val useTwoColumns = isTv || phoneLandscape
    val previewHeight = when {
        isTv -> 104.dp
        phoneLandscape -> 84.dp
        else -> 92.dp
    }

    val selectStyle: (InfoBarStyle) -> Unit = { targetStyle ->
        if (targetStyle != infoBarStyle) {
            onToggleInfoBarStyle()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = if (phoneLandscape) 8.dp else 12.dp,
                bottom = if (phoneLandscape) 8.dp else 12.dp
            ),
        verticalArrangement = Arrangement.spacedBy(if (phoneLandscape) 8.dp else 12.dp)
    ) {
        OsdHeaderRow(isTv = isTv, phoneLandscape = phoneLandscape)

        if (useTwoColumns) {
            Row(
                modifier = Modifier
                    .widthIn(max = if (isTv) 580.dp else 540.dp)
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 10.dp),
                verticalAlignment = Alignment.Top
            ) {
                osdStyleOptions.forEachIndexed { index, option ->
                    val isLeft = index == 0
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        OsdStyleOptionCard(
                            option = option,
                            isTv = isTv,
                            phoneLandscape = phoneLandscape,
                            isSelected = infoBarStyle == option.style,
                            previewHeight = previewHeight,
                            minDescriptionLines = 2,
                            focusRequester = if (isLeft) compactFocusRequester else modernFocusRequester,
                            leftFocusRequester = if (isLeft) leftMenuFocusRequester else compactFocusRequester,
                            rightFocusRequester = if (isLeft) modernFocusRequester else null,
                            downFocusRequester = backgroundScanFocusRequester,
                            onSelect = { selectStyle(option.style) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        } else {
            osdStyleOptions.forEachIndexed { index, option ->
                OsdStyleOptionCard(
                    option = option,
                    isTv = false,
                    phoneLandscape = false,
                    isSelected = infoBarStyle == option.style,
                    previewHeight = previewHeight,
                    minDescriptionLines = 1,
                    focusRequester = if (index == 0) compactFocusRequester else modernFocusRequester,
                    leftFocusRequester = null,
                    rightFocusRequester = null,
                    downFocusRequester = null,
                    onSelect = { selectStyle(option.style) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(modifier = Modifier.height(if (phoneLandscape) 2.dp else 4.dp))

        BackgroundSourceScanSettingCard(
            isTv = isTv,
            phoneLandscape = phoneLandscape,
            enabled = backgroundSourceScanEnabled,
            focusRequester = backgroundScanFocusRequester,
            upFocusRequester = compactFocusRequester,
            leftFocusRequester = leftMenuFocusRequester,
            onToggle = onToggleBackgroundSourceScan,
            modifier = Modifier
                .then(if (useTwoColumns) Modifier.widthIn(max = if (isTv) 580.dp else 540.dp) else Modifier)
                .fillMaxWidth()
        )
    }
}

@Composable
private fun OsdHeaderRow(
    isTv: Boolean,
    phoneLandscape: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (phoneLandscape) 32.dp else 36.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF00E5FF).copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_aspect_ratio),
                contentDescription = null,
                tint = Color(0xFF00E5FF),
                modifier = Modifier.size(if (phoneLandscape) 17.dp else 20.dp)
            )
        }
        Spacer(modifier = Modifier.width(if (phoneLandscape) 10.dp else 12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_player_infobar_title),
                color = Color.White,
                fontSize = when {
                    isTv -> 15.5.sp
                    phoneLandscape -> 13.5.sp
                    else -> 14.5.sp
                },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!phoneLandscape) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = stringResource(R.string.settings_player_infobar_subtitle),
                    color = Color(0xFF90A3BF),
                    fontSize = if (isTv) 12.5.sp else 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OsdStyleOptionCard(
    option: OsdStyleOptionUi,
    isTv: Boolean,
    phoneLandscape: Boolean,
    isSelected: Boolean,
    previewHeight: Dp,
    minDescriptionLines: Int,
    focusRequester: FocusRequester,
    leftFocusRequester: FocusRequester?,
    rightFocusRequester: FocusRequester?,
    downFocusRequester: FocusRequester? = null,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(12.dp)
    val contentPadding = if (phoneLandscape) 8.dp else 10.dp
    // Seçili durum yeşil tonla gösterilir; parlak turkuaz çerçeve yalnızca TV odağına ayrılır.
    val selectedBorderColor = Color(0xFF00E676).copy(alpha = 0.45f)
    val selectedBgColor = Color(0xFF12212D)

    if (isTv) {
        var isCardFocused by remember { mutableStateOf(false) }
        val borderColor = when {
            isCardFocused -> EmirFocusBorder
            isSelected -> selectedBorderColor
            else -> Color(0xFF26354A)
        }
        val borderWidth = if (isCardFocused) 2.dp else 1.dp

        TvSurface(
            onClick = onSelect,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isSelected) selectedBgColor else Color(0xFF131A26),
                focusedContainerColor = Color(0xFF1C2D44)
            ),
            shape = ClickableSurfaceDefaults.shape(cardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
            modifier = modifier
                .focusRequester(focusRequester)
                .focusProperties {
                    if (leftFocusRequester != null) left = leftFocusRequester
                    if (rightFocusRequester != null) right = rightFocusRequester
                    if (downFocusRequester != null) down = downFocusRequester
                }
                .onFocusChanged { isCardFocused = it.isFocused }
                .onDpadClick(onSelect)
                .border(BorderStroke(borderWidth, borderColor), cardShape)
                .semantics { selected = isSelected }
                .testTag(option.tag)
        ) {
            OsdStyleCardContent(
                option = option,
                isTv = true,
                phoneLandscape = false,
                isSelected = isSelected,
                previewHeight = previewHeight,
                minDescriptionLines = minDescriptionLines,
                modifier = Modifier.padding(contentPadding)
            )
        }
    } else {
        val bgColor = if (isSelected) selectedBgColor else Color(0xFF131A26)
        val borderColor = if (isSelected) selectedBorderColor else Color(0xFF26354A)
        val borderWidth = if (isSelected) 1.2.dp else 1.dp

        Box(
            modifier = modifier
                .clip(cardShape)
                .background(bgColor)
                .border(borderWidth, borderColor, cardShape)
                .clickable(onClick = onSelect)
                .semantics { selected = isSelected }
                .testTag(option.tag)
                .padding(contentPadding)
        ) {
            OsdStyleCardContent(
                option = option,
                isTv = false,
                phoneLandscape = phoneLandscape,
                isSelected = isSelected,
                previewHeight = previewHeight,
                minDescriptionLines = minDescriptionLines,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OsdStyleCardContent(
    option: OsdStyleOptionUi,
    isTv: Boolean,
    phoneLandscape: Boolean,
    isSelected: Boolean,
    previewHeight: Dp,
    minDescriptionLines: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (phoneLandscape) 6.dp else 8.dp)
    ) {
        OsdStyleMiniPreview(
            style = option.style,
            isSelected = isSelected,
            height = previewHeight
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isTv) 24.dp else 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(option.titleResId),
                color = Color.White,
                fontSize = if (isTv) 14.5.sp else 13.5.sp,
                fontWeight = FontWeight.Bold
            )

            if (isSelected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF00E676).copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color(0xFF00E676),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_state_selected),
                        color = Color(0xFF00E676),
                        fontSize = if (isTv) 11.sp else 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Text(
            text = stringResource(option.descriptionResId),
            color = Color(0xFF90A3BF),
            fontSize = when {
                isTv -> 11.5.sp
                phoneLandscape -> 10.5.sp
                else -> 11.5.sp
            },
            lineHeight = when {
                isTv -> 15.5.sp
                phoneLandscape -> 13.5.sp
                else -> 15.sp
            },
            minLines = minDescriptionLines,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Gerçek CompactInfoBar (Sade) ve DetailedQuickMenu (Detaylı) düzenlerini
 * küçültülmüş oynatıcı sahnesi içinde gösteren önizleme şeması.
 */
@Composable
private fun OsdStyleMiniPreview(
    style: InfoBarStyle,
    isSelected: Boolean,
    height: Dp,
) {
    val previewShape = RoundedCornerShape(8.dp)
    val accent = if (isSelected) Color(0xFF00E676) else Color(0xFF56789C)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(previewShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A111C), Color(0xFF112036), Color(0xFF080D15))
                )
            )
            .border(
                1.dp,
                if (isSelected) Color(0xFF00E676).copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f),
                previewShape
            )
    ) {
        // Arka plandaki hafif yayın/oynatıcı simgesi
        Box(
            modifier = Modifier
                .align(if (style == InfoBarStyle.COMPACT) Alignment.Center else Alignment.TopCenter)
                .padding(
                    top = if (style == InfoBarStyle.COMPACT) 0.dp else 8.dp,
                    bottom = if (style == InfoBarStyle.COMPACT) 20.dp else 0.dp
                )
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.25f),
                modifier = Modifier.size(13.dp)
            )
        }

        if (style == InfoBarStyle.COMPACT) {
            // Sade: Alt kenarda ince tek şerit; ekranın büyük kısmı açık kalır.
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xE8101826))
                    .border(0.5.dp, Color.White.copy(alpha = 0.1f))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 20.dp, height = 16.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent.copy(alpha = 0.2f))
                            .border(0.5.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(stringResource(R.string.settings_player_preview_logo), color = accent, fontSize = 6.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.settings_player_preview_channel),
                            color = Color.White,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 9.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            stringResource(R.string.settings_player_preview_program),
                            color = Color(0xFF90A3BF),
                            fontSize = 7.sp,
                            lineHeight = 8.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text("1080p", color = Color.White.copy(alpha = 0.8f), fontSize = 6.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            // Detaylı: Alt perde üzerinde program bilgisi, ilerleme çizgisi ve kanal kartları şeridi.
            val sampleChannels = listOf(
                stringResource(R.string.settings_player_preview_sample_1),
                stringResource(R.string.settings_player_preview_sample_2),
                stringResource(R.string.settings_player_preview_sample_3),
                stringResource(R.string.settings_player_preview_sample_4),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xEE080C14), Color(0xFC06080E))
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 22.dp, height = 15.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF1A2538))
                            .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(3.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(stringResource(R.string.settings_player_preview_logo_detailed), color = Color.White.copy(alpha = 0.9f), fontSize = 6.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.settings_player_preview_detailed_title),
                            color = Color.White,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.62f)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF141C28))
                            .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(3.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text("EPG", color = Color.White.copy(alpha = 0.78f), fontSize = 6.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(Color.White.copy(alpha = 0.08f))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    sampleChannels.forEachIndexed { idx, channelName ->
                        val activeCard = idx == 0
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    if (activeCard) accent.copy(alpha = 0.18f) else Color(0xFF101622)
                                )
                                .border(
                                    if (activeCard) 0.9.dp else 0.5.dp,
                                    if (activeCard) accent else Color.White.copy(alpha = 0.1f),
                                    RoundedCornerShape(3.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = channelName,
                                color = if (activeCard) Color.White else Color(0xFF8EA1BC),
                                fontSize = 6.5.sp,
                                fontWeight = if (activeCard) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
