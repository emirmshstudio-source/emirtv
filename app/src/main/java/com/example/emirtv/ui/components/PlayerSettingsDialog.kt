package com.example.emirtv.ui.components

import android.content.res.Configuration
import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.annotation.StringRes
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.model.AudioTrackOption
import com.example.emirtv.model.PlaybackSpeedOption
import com.example.emirtv.model.StreamSource
import com.example.emirtv.model.SubtitleBackground
import com.example.emirtv.model.SubtitleColor
import com.example.emirtv.model.SubtitleSize
import com.example.emirtv.model.SubtitleStyleConfig
import com.example.emirtv.model.SubtitleTrackOption
import com.example.emirtv.model.VideoTrackOption
import com.example.emirtv.ui.theme.EmirCardSurfaceFocused
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.util.onDpadClick
import com.example.emirtv.util.requestInitialFocus

enum class PlayerSettingsTab(
    @get:StringRes val labelResId: Int,
    val icon: String = "",
    val iconResId: Int? = null,
    val iconVector: ImageVector? = null
) {
    QUALITY(R.string.player_tab_quality, iconVector = Icons.Default.Settings),
    AUDIO(R.string.player_tab_audio, iconResId = R.drawable.ic_volume_up),
    SUBTITLE(R.string.player_tab_subtitle, iconResId = R.drawable.ic_subtitles),
    SPEED(R.string.player_tab_speed, iconResId = R.drawable.ic_speed),
    SOURCES(R.string.player_tab_sources, iconResId = R.drawable.ic_globe);

    val label: String
        get() = AppStrings.get(labelResId)
}

/**
 * Çok sekmeli oynatıcı ayarları:
 * - Kalite (Çözünürlük)
 * - Ses Dili ve Ses Senkronizasyonu (Lipsync)
 * - Altyazı (Boyut, Renk, Arka Plan ve Senkronizasyon)
 * - Oynatma Hızı (0.5x - 2.0x)
 * - Sunucular / Kaynaklar (Mirrors)
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerSettingsDialog(
    qualityOptions: List<VideoTrackOption>,
    audioOptions: List<AudioTrackOption>,
    subtitleOptions: List<SubtitleTrackOption>,
    currentSpeed: Float,
    sources: List<StreamSource>,
    isTv: Boolean,
    onDismiss: () -> Unit,
    onSelectQuality: (VideoTrackOption) -> Unit,
    onSelectAudio: (AudioTrackOption) -> Unit,
    onSelectSubtitle: (SubtitleTrackOption) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectSource: (StreamSource) -> Unit,
    isVod: Boolean = true,
    currentResolutionLabel: String? = null,
    initialTab: PlayerSettingsTab = PlayerSettingsTab.QUALITY,
    subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    audioDelayMs: Long = 0L,
    onSelectSubtitleSize: ((SubtitleSize) -> Unit)? = null,
    onSelectSubtitleColor: ((SubtitleColor) -> Unit)? = null,
    onSelectSubtitleBackground: ((SubtitleBackground) -> Unit)? = null,
    onAdjustSubtitleDelay: ((Long) -> Unit)? = null,
    onResetSubtitleDelay: (() -> Unit)? = null,
    onAdjustAudioDelay: ((Long) -> Unit)? = null,
    onResetAudioDelay: (() -> Unit)? = null,
    sourceScanState: com.example.emirtv.ui.viewmodel.SourceScanState = com.example.emirtv.ui.viewmodel.SourceScanState(),
    onScanAllSources: (() -> Unit)? = null,
    onStopSourceScan: () -> Unit = {},
    onTestSources: (() -> Unit)? = null,
    onFindTurkishSources: (() -> Unit)? = null,
    onDeepScanLiveSources: (() -> Unit)? = null,
) {
    val availableTabs = remember(sources, audioOptions, subtitleOptions, isVod, onScanAllSources != null, onFindTurkishSources != null, onDeepScanLiveSources != null) {
        buildList {
            if (sources.isNotEmpty() || onScanAllSources != null || onFindTurkishSources != null || onDeepScanLiveSources != null) add(PlayerSettingsTab.SOURCES)
            add(PlayerSettingsTab.QUALITY)
            if (audioOptions.isNotEmpty()) add(PlayerSettingsTab.AUDIO)
            if (subtitleOptions.isNotEmpty()) add(PlayerSettingsTab.SUBTITLE)
            if (isVod) add(PlayerSettingsTab.SPEED)
        }
    }

    var selectedTab by remember(initialTab) {
        mutableStateOf(if (availableTabs.contains(initialTab)) initialTab else availableTabs.first())
    }

    val config = LocalConfiguration.current
    val phoneLandscape = !isTv && config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val phonePortrait = !isTv && !phoneLandscape
    val useSingleHeaderRow = isTv || phoneLandscape
    val backFocusRequester = remember { FocusRequester() }
    val tabFocusRequesters = remember(availableTabs) {
        availableTabs.associateWith { FocusRequester() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = if (isTv) 680.dp else if (phoneLandscape) 680.dp else 500.dp)
                .fillMaxWidth(if (phoneLandscape) 0.90f else 0.94f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF0F1623).copy(alpha = 0.98f),
            border = BorderStroke(1.5.dp, Color(0xFF26354A))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isTv) 18.dp else 12.dp,
                        vertical = if (isTv) 14.dp else if (phoneLandscape) 10.dp else 12.dp
                    )
            ) {
                if (useSingleHeaderRow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerDialogBackButton(
                            isTv = isTv,
                            focusRequester = backFocusRequester,
                            rightFocusRequester = availableTabs.firstOrNull()?.let { tabFocusRequesters[it] },
                            onDismiss = onDismiss
                        )
                        PlayerDialogTabsRow(
                            availableTabs = availableTabs,
                            selectedTab = selectedTab,
                            isTv = isTv,
                            compact = false,
                            backFocusRequester = backFocusRequester,
                            tabFocusRequesters = tabFocusRequesters,
                            onSelectTab = { selectedTab = it },
                            modifier = Modifier.weight(1f)
                        )
                        if (!currentResolutionLabel.isNullOrBlank()) {
                            ResolutionBadge(label = currentResolutionLabel, isTv = isTv)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        PlayerDialogBackButton(
                            isTv = false,
                            focusRequester = backFocusRequester,
                            rightFocusRequester = null,
                            onDismiss = onDismiss
                        )
                        if (!currentResolutionLabel.isNullOrBlank()) {
                            ResolutionBadge(label = currentResolutionLabel, isTv = false)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    PlayerDialogTabsRow(
                        availableTabs = availableTabs,
                        selectedTab = selectedTab,
                        isTv = false,
                        compact = true,
                        backFocusRequester = backFocusRequester,
                        tabFocusRequesters = tabFocusRequesters,
                        onSelectTab = { selectedTab = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(if (phoneLandscape) 8.dp else 10.dp))

                val selectedTabFocus = if (isTv) tabFocusRequesters[selectedTab] else null
                // Sekme İçeriği
                Box(modifier = Modifier.fillMaxWidth()) {
                when (selectedTab) {
                    PlayerSettingsTab.QUALITY -> {
                        if (qualityOptions.isEmpty()) {
                            SettingItemRow(
                                title = stringResource(R.string.player_quality_auto),
                                subtitle = stringResource(R.string.player_quality_waiting),
                                iconResId = R.drawable.ic_speed,
                                isSelected = true,
                                isTv = isTv,
                                compact = true,
                                isInitial = true,
                                upFocusRequester = selectedTabFocus,
                                onClick = onDismiss
                            )
                        } else {
                            SettingsList(
                                items = qualityOptions,
                                key = { it.id },
                                isSelected = { it.isSelected },
                                title = { it.label.substringBefore(' ') },
                                subtitle = { opt ->
                                    if (opt.id == VideoTrackOption.AUTO_ID) null
                                    else buildList {
                                        addAll(
                                            opt.label.substringAfter(' ', "")
                                                .split(' ')
                                                .filter { it.isNotBlank() }
                                                .map { it.removeSurrounding("(", ")").replace("fps", " fps") }
                                        )
                                        if (opt.bitrate > 0) {
                                            add(String.format("%.1f Mbps", opt.bitrate / 1_000_000f))
                                        }
                                    }.joinToString(" · ").takeIf { it.isNotBlank() }
                                },
                                emphasizeTitle = true,
                                compact = true,
                                iconResId = { opt -> if (opt.id == VideoTrackOption.AUTO_ID) R.drawable.ic_speed else R.drawable.ic_live_tv },
                                isTv = isTv,
                                upFocusRequester = selectedTabFocus,
                                maxHeight = if (isTv) 360.dp else if (phoneLandscape) 220.dp else 320.dp,
                                onSelect = { opt ->
                                    onSelectQuality(opt)
                                    onDismiss()
                                }
                            )
                        }
                    }

                    PlayerSettingsTab.AUDIO -> {
                        val audioSync: @Composable () -> Unit = {
                            SyncAdjustmentSection(
                                title = stringResource(R.string.player_audio_sync_title),
                                currentValueText = if (audioDelayMs == 0L) {
                                    stringResource(R.string.player_sync_zero)
                                } else {
                                    "${if (audioDelayMs > 0) "+" else ""}${audioDelayMs} ms"
                                },
                                isTv = isTv,
                                compact = phoneLandscape,
                                stepLabels = listOf("-100 ms", stringResource(R.string.player_sync_reset), "+100 ms"),
                                onStepClick = { index ->
                                    when (index) {
                                        0 -> onAdjustAudioDelay?.invoke(-100L)
                                        1 -> onResetAudioDelay?.invoke()
                                        2 -> onAdjustAudioDelay?.invoke(100L)
                                    }
                                }
                            )
                        }
                        if (phoneLandscape) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    SettingsList(
                                        items = audioOptions,
                                        key = { it.id },
                                        isSelected = { it.isSelected },
                                        title = { it.label },
                                        subtitle = { it.language?.uppercase() },
                                        iconResId = { R.drawable.ic_volume_up },
                                        isTv = false,
                                        compact = true,
                                        maxHeight = 200.dp,
                                        onSelect = { opt ->
                                            onSelectAudio(opt)
                                            onDismiss()
                                        }
                                    )
                                }
                                Box(modifier = Modifier.weight(1f)) { audioSync() }
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 8.dp)
                            ) {
                                SettingsList(
                                    items = audioOptions,
                                    key = { it.id },
                                    isSelected = { it.isSelected },
                                    title = { it.label },
                                    subtitle = { it.language?.uppercase() },
                                    iconResId = { R.drawable.ic_volume_up },
                                    isTv = isTv,
                                    compact = true,
                                    upFocusRequester = selectedTabFocus,
                                    maxHeight = if (isTv) 220.dp else 190.dp,
                                    onSelect = { opt ->
                                        onSelectAudio(opt)
                                        onDismiss()
                                    }
                                )
                                audioSync()
                            }
                        }
                    }

                    PlayerSettingsTab.SUBTITLE -> {
                        val trackSection: @Composable () -> Unit = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.player_subtitle_track_title),
                                    color = Color(0xFF90A3BF),
                                    fontSize = if (isTv) 12.sp else 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    val initialSubtitleIdx = subtitleOptions.indexOfFirst { it.isSelected }
                                        .let { if (it >= 0) it else 0 }
                                    subtitleOptions.forEachIndexed { idx, opt ->
                                        val cleanSubtitleCode = opt.language?.trim()?.uppercase()?.takeIf { code ->
                                            code.length in 2..3 && !code.equals(opt.label.trim(), ignoreCase = true)
                                        }
                                        SettingItemRow(
                                            title = opt.label,
                                            subtitle = cleanSubtitleCode,
                                            iconResId = if (opt.id == SubtitleTrackOption.OFF_ID) null else R.drawable.ic_subtitles,
                                            iconVector = if (opt.id == SubtitleTrackOption.OFF_ID) Icons.Default.Close else null,
                                            isSelected = opt.isSelected,
                                            isInitial = idx == initialSubtitleIdx,
                                            isTv = isTv,
                                            compact = true,
                                            upFocusRequester = if (idx == 0) selectedTabFocus else null,
                                            onClick = {
                                                onSelectSubtitle(opt)
                                                onDismiss()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        val sizeSection: @Composable () -> Unit = {
                            ChipSelectorSection(
                                title = stringResource(R.string.player_subtitle_size_title),
                                items = SubtitleSize.entries,
                                selectedItem = subtitleStyle.size,
                                label = { stringResource(it.labelResId) },
                                isTv = isTv,
                                compact = phoneLandscape || phonePortrait,
                                onSelect = { onSelectSubtitleSize?.invoke(it) }
                            )
                        }
                        val colorSection: @Composable () -> Unit = {
                            ChipSelectorSection(
                                title = stringResource(R.string.player_subtitle_color_title),
                                items = SubtitleColor.entries,
                                selectedItem = subtitleStyle.color,
                                label = { stringResource(it.labelResId) },
                                isTv = isTv,
                                compact = phoneLandscape || phonePortrait,
                                colorDot = { Color(it.colorHex) },
                                onSelect = { onSelectSubtitleColor?.invoke(it) }
                            )
                        }
                        val bgSection: @Composable () -> Unit = {
                            ChipSelectorSection(
                                title = stringResource(R.string.player_subtitle_bg_title),
                                items = SubtitleBackground.entries,
                                selectedItem = subtitleStyle.background,
                                label = { stringResource(it.labelResId) },
                                isTv = isTv,
                                compact = phoneLandscape || phonePortrait,
                                onSelect = { onSelectSubtitleBackground?.invoke(it) }
                            )
                        }
                        val subSyncSection: @Composable () -> Unit = {
                            SyncAdjustmentSection(
                                title = stringResource(R.string.player_subtitle_sync_title),
                                currentValueText = if (subtitleStyle.delayMs == 0L) "0 ms" else "${if (subtitleStyle.delayMs > 0) "+" else ""}${subtitleStyle.delayMs} ms",
                                isTv = isTv,
                                compact = phoneLandscape || phonePortrait,
                                stepLabels = listOf("-250 ms", stringResource(R.string.player_sync_reset), "+250 ms"),
                                onStepClick = { index ->
                                    when (index) {
                                        0 -> onAdjustSubtitleDelay?.invoke(-250L)
                                        1 -> onResetSubtitleDelay?.invoke()
                                        2 -> onAdjustSubtitleDelay?.invoke(250L)
                                    }
                                }
                            )
                        }

                        if (phoneLandscape) {
                            val maxBody = (config.screenHeightDp - 110).coerceAtLeast(160).dp
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = maxBody),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    item { trackSection() }
                                    item { sizeSection() }
                                    item { colorSection() }
                                }
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    item { bgSection() }
                                    item { subSyncSection() }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = if (isTv) 420.dp else 440.dp),
                                verticalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 8.dp)
                            ) {
                                item { trackSection() }
                                item { sizeSection() }
                                item { colorSection() }
                                item { bgSection() }
                                item { subSyncSection() }
                            }
                        }
                    }

                    PlayerSettingsTab.SPEED -> {
                        SettingsList(
                            items = PlaybackSpeedOption.ALL,
                            key = { it.speed.toString() },
                            isSelected = { Math.abs(it.speed - currentSpeed) < 0.05f },
                            title = { it.label },
                            subtitle = { null },
                            iconResId = { R.drawable.ic_speed },
                            isTv = isTv,
                            compact = true,
                            upFocusRequester = selectedTabFocus,
                            maxHeight = if (isTv) 360.dp else if (phoneLandscape) 220.dp else 320.dp,
                            onSelect = { opt ->
                                onSelectSpeed(opt.speed)
                                onDismiss()
                            }
                        )
                    }

                    PlayerSettingsTab.SOURCES -> {
                        PlayerSourceList(
                            sources = sources, isTv = isTv, scanState = sourceScanState,
                            onScan = onScanAllSources, onStopScan = onStopSourceScan,
                            onTest = onTestSources,
                            onFindTurkish = onFindTurkishSources,
                            onDeepScanLive = onDeepScanLiveSources,
                            upFocusRequester = selectedTabFocus,
                            onSelect = { src -> onSelectSource(src); onDismiss() },
                        )
                    }
                }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerDialogBackButton(
    isTv: Boolean,
    focusRequester: FocusRequester,
    rightFocusRequester: FocusRequester?,
    onDismiss: () -> Unit,
) {
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = onDismiss,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isFocused) Color(0xFF1E3F68) else Color.Transparent,
                focusedContainerColor = Color(0xFF1E3F68)
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            modifier = Modifier
                .size(30.dp)
                .focusRequester(focusRequester)
                .focusProperties {
                    if (rightFocusRequester != null) right = rightFocusRequester
                }
                .onFocusChanged { isFocused = it.isFocused }
                .onDpadClick(onDismiss)
                .border(
                    BorderStroke(
                        if (isFocused) 2.dp else 0.dp,
                        if (isFocused) EmirFocusBorder else Color.Transparent
                    ),
                    RoundedCornerShape(8.dp)
                )
                .testTag("player_dialog_back")
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.osd_back),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 30.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onDismiss)
                .testTag("player_dialog_back"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.osd_back),
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ResolutionBadge(label: String, isTv: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0xFF0D2A3A))
            .border(1.dp, Color(0xFF00E5FF).copy(alpha = 0.6f), RoundedCornerShape(7.dp))
            .padding(horizontal = if (isTv) 10.dp else 8.dp, vertical = if (isTv) 5.dp else 4.dp)
    ) {
        Text(
            text = label,
            color = EmirCyan,
            fontWeight = FontWeight.Bold,
            fontSize = if (isTv) 12.sp else 11.sp,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerDialogTabsRow(
    availableTabs: List<PlayerSettingsTab>,
    selectedTab: PlayerSettingsTab,
    isTv: Boolean,
    compact: Boolean,
    backFocusRequester: FocusRequester,
    tabFocusRequesters: Map<PlayerSettingsTab, FocusRequester>,
    onSelectTab: (PlayerSettingsTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabScrollState = rememberScrollState()
    Row(
        modifier = modifier.horizontalScroll(tabScrollState),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        availableTabs.forEachIndexed { index, tab ->
            val isTabSelected = tab == selectedTab
            val chipShape = RoundedCornerShape(8.dp)
            val iconSize = if (isTv) 14.dp else if (compact) 11.dp else 13.dp
            val hPad = if (isTv) 10.dp else if (compact) 6.dp else 9.dp
            val vPad = if (isTv) 6.dp else if (compact) 6.dp else 6.dp

            if (isTv) {
                var isFocused by remember { mutableStateOf(false) }
                val requester = tabFocusRequesters.getValue(tab)
                TvSurface(
                    onClick = { onSelectTab(tab) },
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (isTabSelected) Color(0xFF1E3F68) else Color(0xFF172130),
                        focusedContainerColor = Color(0xFF264F82)
                    ),
                    shape = ClickableSurfaceDefaults.shape(chipShape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                    modifier = Modifier
                        .focusRequester(requester)
                        .focusProperties {
                            if (index == 0) left = backFocusRequester
                        }
                        .onFocusChanged { isFocused = it.isFocused }
                        .onDpadClick { onSelectTab(tab) }
                        .border(
                            BorderStroke(
                                width = if (isFocused) 2.dp else if (isTabSelected) 1.5.dp else 1.dp,
                                color = if (isFocused) EmirFocusBorder
                                else if (isTabSelected) Color(0xFF00E5FF).copy(alpha = 0.7f)
                                else Color(0xFF2A3950)
                            ),
                            chipShape
                        )
                ) {
                    PlayerTabLabel(tab, isTabSelected, isFocused, iconSize, 13f, hPad, vPad)
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(if (isTabSelected) Color(0xFF1E3F68) else Color(0xFF172130))
                        .border(
                            BorderStroke(
                                width = if (isTabSelected) 1.5.dp else 1.dp,
                                color = if (isTabSelected) Color(0xFF00E5FF).copy(alpha = 0.75f) else Color(0xFF2A3950)
                            ),
                            chipShape
                        )
                        .clickable { onSelectTab(tab) }
                ) {
                    PlayerTabLabel(tab, isTabSelected, false, iconSize, if (compact) 10.5f else 12f, hPad, vPad)
                }
            }
        }
    }
}

@Composable
private fun PlayerTabLabel(
    tab: PlayerSettingsTab,
    isSelected: Boolean,
    isFocused: Boolean,
    iconSize: Dp,
    fontSp: Float,
    hPad: Dp,
    vPad: Dp,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (fontSp < 11f) 3.dp else 5.dp),
        modifier = Modifier.padding(horizontal = hPad, vertical = vPad)
    ) {
        val tint = if (isFocused || isSelected) Color(0xFF00E5FF) else Color(0xFFBAC7D5)
        if (tab.iconResId != null) {
            Icon(
                painter = painterResource(id = tab.iconResId),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        } else if (tab.iconVector != null) {
            Icon(
                imageVector = tab.iconVector,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
        Text(
            text = stringResource(tab.labelResId),
            color = Color.White,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontSize = fontSp.sp,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun <T> SettingsList(
    items: List<T>,
    key: (T) -> String,
    isSelected: (T) -> Boolean,
    title: (T) -> String,
    subtitle: (T) -> String?,
    isTv: Boolean,
    onSelect: (T) -> Unit,
    icon: ((T) -> String)? = null,
    iconResId: ((T) -> Int)? = null,
    iconVector: ((T) -> ImageVector)? = null,
    emphasizeTitle: Boolean = false,
    compact: Boolean = false,
    upFocusRequester: FocusRequester? = null,
    maxHeight: Dp = if (isTv) 380.dp else 340.dp
) {
    val initialFocusIndex = remember(items) {
        val idx = items.indexOfFirst { isSelected(it) }
        if (idx >= 0) idx else 0
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        itemsIndexed(items, key = { _, item -> key(item) }) { index, item ->
            val selected = isSelected(item)
            val itemTitle = title(item)
            val itemSub = subtitle(item)
            val isInitial = index == initialFocusIndex

            SettingItemRow(
                title = itemTitle,
                subtitle = itemSub,
                icon = icon?.invoke(item),
                iconResId = iconResId?.invoke(item),
                iconVector = iconVector?.invoke(item),
                isSelected = selected,
                isTv = isTv,
                emphasizeTitle = emphasizeTitle,
                compact = compact,
                isInitial = isInitial,
                upFocusRequester = if (index == 0) upFocusRequester else null,
                onClick = { onSelect(item) }
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SettingItemRow(
    title: String,
    subtitle: String?,
    isSelected: Boolean,
    isTv: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    iconResId: Int? = null,
    iconVector: ImageVector? = null,
    emphasizeTitle: Boolean = false,
    compact: Boolean = false,
    isInitial: Boolean = false,
    upFocusRequester: FocusRequester? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val rowBg = if (isSelected) Color(0xFF182C46) else Color(0xFF141D2D)
    val selectedBorder = Color(0xFF00E5FF).copy(alpha = 0.65f)
    val tvVPad = if (compact) 8.dp else 11.dp
    val phoneVPad = if (compact) 7.dp else 10.dp

    if (isTv) {
        val focusRequester = remember { FocusRequester() }

        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = rowBg,
                focusedContainerColor = Color(0xFF1E2F47)
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            modifier = modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .then(
                    if (upFocusRequester != null) Modifier.focusProperties { up = upFocusRequester }
                    else Modifier
                )
                .then(
                    if (isInitial) Modifier.requestInitialFocus(focusRequester)
                    else Modifier
                )
                .onFocusChanged { isFocused = it.isFocused }
                .onDpadClick { onClick() }
                .border(
                    BorderStroke(
                        width = if (isFocused) 2.dp else if (isSelected) 1.5.dp else 1.dp,
                        color = if (isFocused) EmirFocusBorder
                        else if (isSelected) selectedBorder
                        else Color(0xFF253449)
                    ),
                    RoundedCornerShape(10.dp)
                )
        ) {
            SettingItemContent(
                title = title,
                subtitle = subtitle,
                icon = icon,
                iconResId = iconResId,
                iconVector = iconVector,
                isSelected = isSelected,
                isTv = true,
                emphasizeTitle = emphasizeTitle,
                compact = compact,
                modifier = Modifier.padding(horizontal = if (compact) 14.dp else 16.dp, vertical = tvVPad)
            )
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (isFocused) Color(0xFF1E2F47) else rowBg)
                .border(
                    BorderStroke(
                        width = if (isFocused) 2.dp else if (isSelected) 1.5.dp else 1.dp,
                        color = if (isFocused) EmirFocusBorder
                        else if (isSelected) selectedBorder
                        else Color(0xFF253449)
                    ),
                    RoundedCornerShape(10.dp)
                )
                .onFocusChanged { isFocused = it.isFocused }
                .clickable { onClick() }
                .padding(horizontal = if (compact) 12.dp else 14.dp, vertical = phoneVPad)
        ) {
            SettingItemContent(
                title = title,
                subtitle = subtitle,
                icon = icon,
                iconResId = iconResId,
                iconVector = iconVector,
                isSelected = isSelected,
                isTv = false,
                emphasizeTitle = emphasizeTitle,
                compact = compact
            )
        }
    }
}

@Composable
private fun SettingItemContent(
    title: String,
    subtitle: String?,
    isSelected: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    icon: String? = null,
    iconResId: Int? = null,
    iconVector: ImageVector? = null,
    emphasizeTitle: Boolean = false,
    compact: Boolean = false
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false)
        ) {
            when {
                iconResId != null -> {
                    Icon(
                        painter = painterResource(id = iconResId),
                        contentDescription = null,
                        tint = if (isSelected) Color(0xFF00E5FF) else Color(0xFFBAC7D5),
                        modifier = Modifier.size(if (isTv) 17.dp else 14.dp)
                    )
                }
                iconVector != null -> {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = if (isSelected) Color(0xFF00E5FF) else Color(0xFFBAC7D5),
                        modifier = Modifier.size(if (isTv) 17.dp else 14.dp)
                    )
                }
                icon != null -> {
                    Text(
                        text = icon,
                        fontSize = if (isTv) 15.sp else 13.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(if (compact) 10.dp else 12.dp))
            Column {
                Text(
                    text = title,
                    color = Color.White,
                    fontWeight = if (isSelected || emphasizeTitle) FontWeight.Bold else FontWeight.Medium,
                    fontSize = when {
                        emphasizeTitle && isTv -> 16.5.sp
                        emphasizeTitle -> 14.5.sp
                        compact && isTv -> 14.sp
                        compact -> 13.sp
                        isTv -> 15.sp
                        else -> 13.5.sp
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = Color(0xFF90A3BF),
                        fontSize = if (isTv) 11.sp else 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(if (isTv) 22.dp else 18.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF00E5FF).copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color(0xFF00E5FF),
                    modifier = Modifier.size(if (isTv) 13.dp else 11.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SyncAdjustmentSection(
    title: String,
    currentValueText: String,
    isTv: Boolean,
    stepLabels: List<String>,
    onStepClick: (Int) -> Unit,
    compact: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131D2D))
            .border(1.dp, Color(0xFF253449), RoundedCornerShape(10.dp))
            .padding(if (compact) 10.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (isTv) 13.sp else if (compact) 11.sp else 12.sp
            )
            Text(
                text = currentValueText,
                color = EmirCyan,
                fontWeight = FontWeight.Bold,
                fontSize = if (isTv) 13.sp else if (compact) 11.sp else 11.5.sp
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            stepLabels.forEachIndexed { index, label ->
                if (isTv) {
                    var isFocused by remember { mutableStateOf(false) }
                    val requester = remember { FocusRequester() }

                    TvSurface(
                        onClick = { onStepClick(index) },
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color(0xFF192334),
                            focusedContainerColor = Color(0xFF1E2F47)
                        ),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(requester)
                            .onFocusChanged { isFocused = it.isFocused }
                            .onDpadClick { onStepClick(index) }
                            .border(
                                BorderStroke(
                                    width = if (isFocused) 2.dp else 1.dp,
                                    color = if (isFocused) EmirFocusBorder else Color(0xFF2A3950)
                                ),
                                RoundedCornerShape(8.dp)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF192334))
                            .border(1.dp, Color(0xFF2A3950), RoundedCornerShape(8.dp))
                            .clickable { onStepClick(index) }
                            .padding(vertical = if (compact) 7.dp else 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (compact) 11.sp else 12.sp
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun <T> ChipSelectorSection(
    title: String,
    items: List<T>,
    selectedItem: T,
    label: @Composable (T) -> String,
    isTv: Boolean,
    colorDot: ((T) -> Color)? = null,
    compact: Boolean = false,
    onSelect: (T) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Text(
            text = title,
            color = Color(0xFF90A3BF),
            fontWeight = FontWeight.SemiBold,
            fontSize = if (isTv) 12.5.sp else 11.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)
        ) {
            items.forEach { item ->
                val isSelected = item == selectedItem
                val text = label(item)
                val dotColor = colorDot?.invoke(item)

                if (isTv) {
                    var isFocused by remember { mutableStateOf(false) }
                    val requester = remember { FocusRequester() }

                    TvSurface(
                        onClick = { onSelect(item) },
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) Color(0xFF1E3F68) else Color(0xFF192334),
                            focusedContainerColor = Color(0xFF264F82)
                        ),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(requester)
                            .onFocusChanged { isFocused = it.isFocused }
                            .onDpadClick { onSelect(item) }
                            .border(
                                BorderStroke(
                                    width = if (isFocused) 2.dp else if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isFocused) EmirFocusBorder
                                    else if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.7f)
                                    else Color(0xFF2A3950)
                                ),
                                RoundedCornerShape(8.dp)
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (dotColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = text,
                                color = Color.White,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    val itemWeight = if (compact && items.size >= 4 && text.length >= 8) 1.35f else 1f
                    Box(
                        modifier = Modifier
                            .weight(itemWeight)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) Color(0xFF1E3F68) else Color(0xFF192334))
                            .border(
                                BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.75f) else Color(0xFF2A3950)
                                ),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelect(item) }
                            .padding(horizontal = if (compact) 3.dp else 4.dp, vertical = if (compact) 6.dp else 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (dotColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(if (compact) 7.dp else 8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Spacer(modifier = Modifier.width(if (compact) 3.dp else 4.dp))
                            }
                            Text(
                                text = text,
                                color = Color.White,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = if (compact) 9.5.sp else 11.sp,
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
