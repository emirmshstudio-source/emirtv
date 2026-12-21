package com.example.emirtv.ui.components

import android.content.res.Configuration
import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Button as TvButton
import androidx.tv.material3.ButtonDefaults as TvButtonDefaults
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.StreamSource
import com.example.emirtv.model.SourceTestResult
import com.example.emirtv.model.SourceTestStatus
import com.example.emirtv.plugin.SourceSearchLanguage
import com.example.emirtv.plugin.normalizeLanguageDisplayCode
import com.example.emirtv.plugin.orderTargetLanguageFirst
import com.example.emirtv.ui.viewmodel.SourceScanState
import com.example.emirtv.util.requestInitialFocus

@Composable
internal fun PlayerSourceList(
    sources: List<StreamSource>,
    isTv: Boolean,
    scanState: SourceScanState,
    onScan: (() -> Unit)?,
    onStopScan: () -> Unit,
    onSelect: (StreamSource) -> Unit,
    onTest: (() -> Unit)? = null,
    onFindTurkish: (() -> Unit)? = null,
    onDeepScanLive: (() -> Unit)? = null,
    upFocusRequester: FocusRequester? = null,
) {
    val initialId = remember { sources.firstOrNull { it.isSelected }?.id ?: sources.firstOrNull()?.id }
    val config = LocalConfiguration.current
    val phonePortrait = !isTv && config.orientation != Configuration.ORIENTATION_LANDSCAPE
    val maxHeight = (config.screenHeightDp - if (isTv) 180 else if (phonePortrait) 190 else 130).coerceAtLeast(100).dp
    val hasActionHeader = onScan != null || onTest != null || onFindTurkish != null || onDeepScanLive != null
    val listState = rememberLazyListState()
    val firstSourceFocusRequester = remember { FocusRequester() }
    var headerHasFocus by remember { mutableStateOf(false) }
    var wasBusy by remember { mutableStateOf(scanState.isBusy) }
    var pendingFocusFirstSource by remember { mutableStateOf(false) }

    LaunchedEffect(isTv, scanState.isBusy) {
        if (isTv && wasBusy && !scanState.isBusy && headerHasFocus) {
            pendingFocusFirstSource = true
        }
        wasBusy = scanState.isBusy
    }

    LaunchedEffect(isTv, pendingFocusFirstSource, sources.size) {
        if (isTv && pendingFocusFirstSource) {
            pendingFocusFirstSource = false
            if (sources.isNotEmpty() && headerHasFocus) {
                listState.scrollToItem(0)
                withFrameNanos { }
                runCatching { firstSourceFocusRequester.requestFocus() }
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 6.dp else 5.dp),
    ) {
        if (hasActionHeader) item(key = "scan") {
            val statusPrompt = when {
                scanState.isTesting -> stringResource(R.string.player_source_status_testing)
                scanState.isScanning -> stringResource(R.string.player_source_status_scanning)
                scanState.isFindingTurkish -> stringResource(R.string.player_source_status_finding_tr)
                scanState.isDeepScanningLive -> stringResource(R.string.player_source_status_deep_scan_live)
                scanState.playbackStopped -> stringResource(R.string.player_source_status_select_to_continue)
                onTest != null -> stringResource(R.string.player_source_hint_scan_test_pauses)
                onScan != null -> stringResource(R.string.player_source_hint_scan_pauses)
                onDeepScanLive != null -> stringResource(R.string.player_source_hint_deep_scan_live)
                else -> stringResource(R.string.player_source_hint_find_tr)
            }
            Column(
                modifier = Modifier.onFocusChanged { headerHasFocus = it.hasFocus },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (phonePortrait) {
                    Text(
                        text = statusPrompt,
                        color = Color(0xFF90A3BF), fontSize = 11.5.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (onScan != null || onTest != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (onScan != null) Box(Modifier.weight(1f)) {
                                SourceActionButton(isTv = false, active = scanState.isScanning,
                                    initialFocus = initialId == null, tag = "scan_all_sources", label = stringResource(R.string.player_source_action_scan_all),
                                    enabled = !scanState.isTesting && !scanState.isFindingTurkish && !scanState.isDeepScanningLive, fillWidth = true,
                                    onClick = if (scanState.isScanning) onStopScan else onScan)
                            }
                            if (onTest != null) Box(Modifier.weight(1f)) {
                                SourceActionButton(isTv = false, active = scanState.isTesting,
                                    initialFocus = initialId == null && onScan == null, tag = "test_sources", label = stringResource(R.string.player_source_action_test),
                                    enabled = !scanState.isScanning && !scanState.isFindingTurkish && !scanState.isDeepScanningLive && sources.isNotEmpty(), fillWidth = true,
                                    onClick = if (scanState.isTesting) onStopScan else onTest)
                            }
                        }
                    }
                    if (onFindTurkish != null) {
                        SourceActionButton(isTv = false, active = scanState.isFindingTurkish,
                            initialFocus = initialId == null && onScan == null && onTest == null,
                            tag = "find_turkish_sources", label = stringResource(R.string.player_source_action_find_tr_full),
                            enabled = !scanState.isScanning && !scanState.isTesting && !scanState.isDeepScanningLive, fillWidth = true,
                            onClick = if (scanState.isFindingTurkish) onStopScan else onFindTurkish)
                    }
                    if (onDeepScanLive != null) {
                        SourceActionButton(isTv = false, active = scanState.isDeepScanningLive,
                            initialFocus = initialId == null && onScan == null && onTest == null && onFindTurkish == null,
                            tag = "deep_scan_live_sources", label = stringResource(R.string.player_source_action_deep_scan_full),
                            enabled = !scanState.isScanning && !scanState.isTesting && !scanState.isFindingTurkish, fillWidth = true,
                            onClick = if (scanState.isDeepScanningLive) onStopScan else onDeepScanLive)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = statusPrompt,
                            color = Color(0xFF90A3BF), fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (onScan != null) SourceActionButton(isTv = isTv, active = scanState.isScanning,
                            initialFocus = initialId == null, tag = "scan_all_sources", label = stringResource(R.string.player_source_action_scan_all),
                            enabled = !scanState.isTesting && !scanState.isFindingTurkish && !scanState.isDeepScanningLive, upFocusRequester = upFocusRequester,
                            onClick = if (scanState.isScanning) onStopScan else onScan)
                        if (onFindTurkish != null) SourceActionButton(isTv = isTv, active = scanState.isFindingTurkish,
                            initialFocus = initialId == null && onScan == null, tag = "find_turkish_sources", label = stringResource(R.string.player_source_action_find_tr),
                            enabled = !scanState.isScanning && !scanState.isTesting && !scanState.isDeepScanningLive, upFocusRequester = upFocusRequester,
                            onClick = if (scanState.isFindingTurkish) onStopScan else onFindTurkish)
                        if (onDeepScanLive != null) SourceActionButton(isTv = isTv, active = scanState.isDeepScanningLive,
                            initialFocus = initialId == null && onScan == null && onFindTurkish == null, tag = "deep_scan_live_sources", label = stringResource(R.string.player_source_action_deep_scan),
                            enabled = !scanState.isScanning && !scanState.isTesting && !scanState.isFindingTurkish, upFocusRequester = upFocusRequester,
                            onClick = if (scanState.isDeepScanningLive) onStopScan else onDeepScanLive)
                        if (onTest != null) SourceActionButton(isTv = isTv, active = scanState.isTesting,
                            initialFocus = initialId == null && onScan == null && onFindTurkish == null && onDeepScanLive == null, tag = "test_sources", label = stringResource(R.string.player_source_action_test),
                            enabled = !scanState.isScanning && !scanState.isFindingTurkish && !scanState.isDeepScanningLive && sources.isNotEmpty(), upFocusRequester = upFocusRequester,
                            onClick = if (scanState.isTesting) onStopScan else onTest)
                    }
                }
                if (scanState.isBusy || scanState.message != null) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Keep the status text aligned when the animation finishes.
                        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                            if (scanState.isBusy) CircularProgressIndicator(
                                modifier = Modifier.size(14.dp).testTag("source_work_progress"),
                                color = EmirFocusBorder, trackColor = Color.White.copy(alpha = 0.14f),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(scanState.message ?: when {
                            scanState.isTesting -> stringResource(R.string.player_source_status_testing)
                            scanState.isFindingTurkish -> stringResource(R.string.player_source_status_finding_tr_short)
                            scanState.isDeepScanningLive -> stringResource(R.string.player_source_status_deep_scan_live)
                            else -> stringResource(R.string.player_source_status_scanning_ellipsis)
                        },
                            color = Color(0xFFBAC7D5), fontSize = 12.sp,
                            modifier = Modifier.testTag("source_scan_status"))
                    }
                }
            }
        }
        val dubbedCount = sources.count(::isDubbedSourceRow)
        val showSectionLabels = dubbedCount > 0 && dubbedCount < sources.size
        items(sources.size, key = { idx -> sources[idx].id }) { idx ->
            val source = sources[idx]
            val result = scanState.testResults[source.id]
            val warning = result?.status == SourceTestStatus.FAILED ||
                result?.status == SourceTestStatus.TIMED_OUT ||
                source.matchWarning != null
            val subtitle = buildSourceRowSubtitle(
                source = source,
                result = result,
                isTestingThis = scanState.testingSourceId == source.id,
            )
            val sectionHeader = when {
                !showSectionLabels -> null
                idx == 0 && isDubbedSourceRow(source) ->
                    stringResource(R.string.player_source_section_tr_dub, dubbedCount) to Color(0xFF38BDF8)
                idx > 0 && isDubbedSourceRow(sources[idx - 1]) && !isDubbedSourceRow(source) ->
                    stringResource(R.string.player_source_section_tr_sub_and_other, sources.size - dubbedCount) to Color(0xFF90A3BF)
                else -> null
            }
            Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 4.dp else 3.dp)) {
                if (sectionHeader != null) {
                    Text(
                        text = sectionHeader.first,
                        color = sectionHeader.second,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(start = 4.dp, top = if (idx == 0) 2.dp else 6.dp)
                            .testTag(if (idx == 0) "source_section_dub" else "source_section_other"),
                    )
                }
                SettingItemRow(
                    title = source.name,
                    subtitle = subtitle,
                    isSelected = source.isSelected, isTv = isTv,
                    isInitial = source.id == initialId,
                    compact = true,
                    modifier = if (idx == 0) Modifier.focusRequester(firstSourceFocusRequester) else Modifier,
                    upFocusRequester = if (idx == 0 && !hasActionHeader) upFocusRequester else null,
                    iconResId = if (warning) null else R.drawable.ic_globe,
                    iconVector = if (warning) Icons.Default.Warning else null,
                    onClick = { onSelect(source) },
                )
            }
        }
    }
}

private fun isDubbedSourceRow(source: StreamSource): Boolean =
    source.languageSummary?.contains("Dub", ignoreCase = true) == true ||
        source.name.startsWith("TR Dublaj ·", ignoreCase = true) ||
        source.name.startsWith("TR Dub ·", ignoreCase = true)

internal fun buildSourceRowSubtitle(
    source: StreamSource,
    result: SourceTestResult?,
    isTestingThis: Boolean,
): String? {
    if (isTestingThis) return AppStrings.get(R.string.player_source_testing)
    val targetLang = SourceSearchLanguage.fromCode(source.targetLanguage)
    val subCodes = orderTargetLanguageFirst(
        source.subtitles.mapNotNull { sub ->
            normalizeLanguageDisplayCode(sub.language) ?: normalizeLanguageDisplayCode(sub.label)
        },
        targetLanguage = targetLang,
    )
    val hasTargetSub = subCodes.any { it.equals(targetLang.shortLabel, ignoreCase = true) } ||
        source.subtitles.any { sub ->
            targetLang.matchesTag(sub.language) || targetLang.matchesTag(sub.label)
        }
    val subText = when {
        subCodes.isNotEmpty() && hasTargetSub -> AppStrings.get(R.string.player_source_sub_ready, subCodes.joinToString(", "))
        hasTargetSub -> AppStrings.get(R.string.player_source_sub_ready, targetLang.shortLabel)
        subCodes.isNotEmpty() -> AppStrings.get(R.string.player_source_sub_available, subCodes.joinToString(", "))
        else -> null
    }
    val langSummary = source.languageSummary?.takeIf { it.isNotBlank() }
        ?: source.audioLanguages.takeIf { it.isNotEmpty() }?.let { AppStrings.get(R.string.player_source_audio_langs, it.joinToString(", ")) }

    return when (result?.status) {
        SourceTestStatus.WORKING -> buildList {
            add(AppStrings.get(R.string.player_source_working))
            langSummary?.let(::add)
            val height = result.height.takeIf { it > 0 } ?: source.quality.takeIf { it > 0 }
            if (height != null) add("${height}p")
            result.startupMs?.let { add(AppStrings.get(R.string.player_source_startup_sec, it / 1000.0)) }
        }.joinToString(" · ")
        SourceTestStatus.FAILED -> AppStrings.get(R.string.player_source_failed)
        SourceTestStatus.TIMED_OUT -> AppStrings.get(R.string.player_source_timed_out)
        SourceTestStatus.UNSUPPORTED -> AppStrings.get(R.string.player_source_unsupported)
        null -> buildList {
            source.matchWarning?.takeIf { it.isNotBlank() }?.let { add(AppStrings.get(R.string.player_source_warning, it)) }
            langSummary?.let(::add)
            if (source.quality > 0) add("${source.quality}p")
            if (subText != null) add(subText)
        }.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceActionButton(isTv: Boolean, active: Boolean, initialFocus: Boolean, tag: String,
    label: String, enabled: Boolean, fillWidth: Boolean = false, upFocusRequester: FocusRequester? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val background = Color.White.copy(alpha = 0.025f)
    val outline = BorderStroke(1.dp, Color(0xFF4A5260))
    val foreground = Color(0xFFD8DEE7)
    val modifier = Modifier.testTag(tag).height(30.dp).then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
    val padding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
    val content: @Composable RowScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(
                when {
                    active -> Icons.Default.Close
                    tag == "test_sources" -> Icons.Default.PlayArrow
                    tag == "find_turkish_sources" || tag == "deep_scan_live_sources" -> Icons.Default.Search
                    else -> Icons.Default.Refresh
                },
                contentDescription = null, tint = foreground, modifier = Modifier.size(13.dp)
            )
            Text(if (active) stringResource(R.string.player_source_action_stop) else label, color = foreground,
                fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
        }
    }
    // Leave room for Android's expanded touch target around the smaller visible button.
    Box(
        Modifier.heightIn(min = if (isTv) 48.dp else 36.dp).then(if (fillWidth) Modifier.fillMaxWidth() else Modifier),
        contentAlignment = if (fillWidth) Alignment.Center else Alignment.CenterEnd
    ) {
        if (isTv) {
            val focus = remember { FocusRequester() }
            TvButton(onClick = onClick, enabled = enabled,
                modifier = modifier.focusRequester(focus)
                    .then(if (upFocusRequester != null) Modifier.focusProperties { up = upFocusRequester } else Modifier)
                    .then(if (initialFocus) Modifier.requestInitialFocus(focus) else Modifier),
                shape = TvButtonDefaults.shape(shape = shape),
                colors = TvButtonDefaults.colors(containerColor = background, contentColor = foreground,
                    focusedContainerColor = Color(0xFF2B303A), focusedContentColor = foreground),
                border = TvButtonDefaults.border(border = Border(outline, shape = shape),
                    focusedBorder = Border(BorderStroke(2.dp, EmirFocusBorder), shape = shape)),
                scale = TvButtonDefaults.scale(focusedScale = 1f), contentPadding = padding, content = content)
        } else {
            OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier, shape = shape,
                contentPadding = padding, border = outline,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = background, contentColor = foreground),
                content = content)
        }
    }
}
