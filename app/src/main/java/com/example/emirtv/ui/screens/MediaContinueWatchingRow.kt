package com.example.emirtv.ui.screens

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.first
import com.example.emirtv.R
import com.example.emirtv.model.MediaResumeEntry
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.ui.components.VodPosterCard
import com.example.emirtv.ui.components.trackTvQuickNavigationFocus
import com.example.emirtv.util.TimeUtils
import com.example.emirtv.util.onDpadClick

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaContinueWatchingRow(
    entries: List<MediaResumeEntry>,
    isTv: Boolean,
    onClick: (MediaResumeEntry) -> Unit,
    onRestart: ((MediaResumeEntry) -> Unit)? = null,
    onOpenDetails: ((MediaResumeEntry) -> Unit)? = null,
    onRemove: ((MediaResumeEntry) -> Unit)? = null,
    onClearAll: (() -> Unit)? = null,
    firstFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester?,
    onFocusChanged: (MediaResumeEntry, Boolean) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    restoreTargetEntryKey: String? = null,
    restoredFocusRequester: FocusRequester? = null,
) {
    var entryOptionsDialog by remember { mutableStateOf<MediaResumeEntry?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    val clearButtonFocusRequester = remember { FocusRequester() }
    val lastEntryFocusRequester = remember { FocusRequester() }
    val dialogReturnFocusRequester = remember { FocusRequester() }
    var dialogOriginKey by remember { mutableStateOf<String?>(null) }
    var pendingDismissFocusRestore by remember { mutableStateOf<String?>(null) }
    var firstEntryAttached by remember { mutableStateOf(false) }
    var lastEntryAttached by remember { mutableStateOf(false) }

    val isWindowFocused = LocalWindowInfo.current.isWindowFocused

    LaunchedEffect(pendingDismissFocusRestore, isTv, isWindowFocused) {
        val targetOrigin = pendingDismissFocusRestore ?: return@LaunchedEffect
        if (!isTv) {
            pendingDismissFocusRestore = null
            dialogOriginKey = null
            return@LaunchedEffect
        }
        if (!isWindowFocused) return@LaunchedEffect
        if (targetOrigin != CLEAR_BUTTON_ORIGIN && entries.none { it.target.key == targetOrigin }) {
            pendingDismissFocusRestore = null
            dialogOriginKey = null
            return@LaunchedEffect
        }
        val targetRequester = if (targetOrigin == CLEAR_BUTTON_ORIGIN) {
            clearButtonFocusRequester
        } else {
            dialogReturnFocusRequester
        }
        if (requestFocusAfterDialogReturn(targetRequester)) {
            pendingDismissFocusRestore = null
            dialogOriginKey = null
        }
    }

    Column(Modifier.testTag("media_continue_watching")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (isTv) 12.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 4.dp)
        ) {
            Text(
                text = stringResource(R.string.media_continue_watching_title),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = if (isTv) 20.sp else 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onClearAll != null && entries.isNotEmpty()) {
                ClearHistoryHeaderButton(
                    isTv = isTv,
                    onClick = {
                        dialogOriginKey = CLEAR_BUTTON_ORIGIN
                        showClearAllConfirm = true
                    },
                    modifier = Modifier
                        .focusRequester(clearButtonFocusRequester)
                        .trackTvQuickNavigationFocus()
                        .focusProperties {
                            up = upFocusRequester
                            left = if (lastEntryAttached) lastEntryFocusRequester else navFocusRequester
                            down = when {
                                lastEntryAttached && entries.size > 1 -> lastEntryFocusRequester
                                firstEntryAttached -> firstFocusRequester
                                else -> downFocusRequester ?: FocusRequester.Default
                            }
                        }
                        .testTag("media_clear_history_button")
                )
            }
        }
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 18.dp else 10.dp),
            contentPadding = PaddingValues(
                start = if (isTv) 6.dp else 0.dp,
                end = 6.dp, top = 8.dp, bottom = 10.dp
            )
        ) {
            itemsIndexed(entries, key = { _, entry -> entry.target.key }) { index, entry ->
                val target = entry.target
                val isFirst = index == 0
                val isLast = index == entries.lastIndex
                val isRestoreTarget = restoreTargetEntryKey != null && target.key == restoreTargetEntryKey
                if (isFirst) {
                    DisposableEffect(target.key) {
                        firstEntryAttached = true
                        onDispose { firstEntryAttached = false }
                    }
                }
                if (isLast) {
                    DisposableEffect(target.key) {
                        lastEntryAttached = true
                        onDispose { lastEntryAttached = false }
                    }
                }
                VodPosterCard(
                    title = target.title,
                    posterUrl = target.posterUrl,
                    isTv = isTv,
                    onClick = {
                        dialogOriginKey = target.key
                        entryOptionsDialog = entry
                    },
                    onLongClick = null,
                    subtitle = target.sourceName,
                    badgeText = target.episodeLabel,
                    posterHeaders = target.posterHeaders,
                    progress = entry.progress,
                    progressText = if (entry.durationMs > 0L)
                        "${TimeUtils.formatDuration(entry.positionMs)} / ${TimeUtils.formatDuration(entry.durationMs)}"
                    else stringResource(R.string.media_continue_start_episode),
                    modifier = Modifier.trackTvQuickNavigationFocus()
                        .onFocusChanged { onFocusChanged(entry, it.isFocused) }
                        .then(if (isFirst) Modifier.focusRequester(firstFocusRequester) else Modifier)
                        .then(if (isLast && onClearAll != null) Modifier.focusRequester(lastEntryFocusRequester) else Modifier)
                        .then(if (dialogOriginKey == target.key) Modifier.focusRequester(dialogReturnFocusRequester) else Modifier)
                        .then(if (isRestoreTarget && restoredFocusRequester != null) Modifier.focusRequester(restoredFocusRequester) else Modifier)
                        .focusProperties {
                            if (isFirst) left = navFocusRequester
                            if (isLast && onClearAll != null) right = clearButtonFocusRequester
                            up = upFocusRequester
                            downFocusRequester?.let { down = it }
                        }.testTag("media_resume_${target.key.hashCode()}")
                )
            }
        }
    }

    // Tekil kart işlem penceresi (Devam Et / Bölümler-Ayrıntılar / Baştan / Kaldır)
    entryOptionsDialog?.let { entry ->
        EntryOptionsDialog(
            entry = entry,
            isTv = isTv,
            canRemove = onRemove != null,
            canRestart = onRestart != null && entry.positionMs > 0L,
            canOpenDetails = onOpenDetails != null,
            onDismiss = {
                entryOptionsDialog = null
                pendingDismissFocusRestore = dialogOriginKey
            },
            onPlay = {
                entryOptionsDialog = null
                pendingDismissFocusRestore = dialogOriginKey
                onClick(entry)
            },
            onRestart = {
                entryOptionsDialog = null
                pendingDismissFocusRestore = dialogOriginKey
                onRestart?.invoke(entry)
            },
            onOpenDetails = {
                entryOptionsDialog = null
                pendingDismissFocusRestore = dialogOriginKey
                onOpenDetails?.invoke(entry)
            },
            onRemove = {
                entryOptionsDialog = null
                dialogOriginKey = null
                pendingDismissFocusRestore = null
                onRemove?.invoke(entry)
            }
        )
    }

    // Tüm geçmişi temizleme onay penceresi
    if (showClearAllConfirm) {
        ClearContinueWatchingDialog(
            entryCount = entries.size,
            isTv = isTv,
            onDismiss = {
                showClearAllConfirm = false
                pendingDismissFocusRestore = dialogOriginKey
            },
            onConfirm = {
                showClearAllConfirm = false
                dialogOriginKey = null
                pendingDismissFocusRestore = null
                onClearAll?.invoke()
            }
        )
    }
}

private const val CLEAR_BUTTON_ORIGIN = "__clear_history_header__"

@Composable
private fun ClearHistoryHeaderButton(
    isTv: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (isTv) 10.dp else 9.dp)

    Row(
        modifier = modifier
            .heightIn(min = if (isTv) 34.dp else 30.dp)
            .clip(shape)
            .background(if (isFocused) Color(0xFF381515) else Color(0xFF1A2232))
            .border(
                BorderStroke(
                    width = if (isFocused) 2.dp else 1.dp,
                    color = if (isFocused) EmirFocusBorder else Color(0xFF354761)
                ),
                shape
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onDpadClick(onClick = onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = if (isTv) 12.dp else 7.dp, vertical = if (isTv) 6.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 5.dp else 3.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Delete,
            contentDescription = null,
            tint = if (isFocused) Color.White else Color(0xFFEF5350),
            modifier = Modifier.size(if (isTv) 16.dp else 12.dp)
        )
        Text(
            text = stringResource(R.string.media_clear),
            color = if (isFocused) Color.White else Color(0xFFE2E8F0),
            fontSize = if (isTv) 13.sp else 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryOptionsDialog(
    entry: MediaResumeEntry,
    isTv: Boolean,
    canRemove: Boolean,
    canRestart: Boolean,
    canOpenDetails: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onOpenDetails: () -> Unit,
    onRemove: () -> Unit,
) {
    val backFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val detailsFocus = remember { FocusRequester() }
    val restartFocus = remember { FocusRequester() }
    val removeFocus = remember { FocusRequester() }

    val secondaryRequesters = remember(canOpenDetails, canRestart, canRemove) {
        buildList {
            if (canOpenDetails) add(detailsFocus)
            if (canRestart) add(restartFocus)
            if (canRemove) add(removeFocus)
        }
    }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogWindowInfo = LocalWindowInfo.current
        LaunchedEffect(entry.target.key, isTv, dialogWindowInfo) {
            if (!isTv) return@LaunchedEffect
            snapshotFlow { dialogWindowInfo.isWindowFocused }.first { it }
            requestFocusAfterDialogReturn(playFocus)
        }

        Box(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = if (isTv) 460.dp else 400.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(BorderStroke(1.2.dp, Color(0xFF2B3D54)), RoundedCornerShape(16.dp))
                .padding(if (isTv) 22.dp else 18.dp)
                .testTag("media_resume_options_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val backSize = if (isTv) 38 else 36
                    DialogActionButton(
                        text = null,
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        iconContentDescription = stringResource(R.string.media_back),
                        iconSizeDp = 18,
                        containerColor = Color(0xFF1C2636),
                        focusedContainerColor = Color(0xFF24344B),
                        borderColor = Color(0xFF334761),
                        contentColor = Color(0xFFE2E8F0),
                        heightDp = backSize,
                        onClick = onDismiss,
                        modifier = Modifier
                            .width(backSize.dp)
                            .focusRequester(backFocus)
                            .focusProperties {
                                down = playFocus
                                up = backFocus
                                left = backFocus
                                right = backFocus
                            }
                            .testTag("media_resume_option_back")
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = entry.target.title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isTv) 18.sp else 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val progressInfo = if (entry.durationMs > 0L) {
                            stringResource(
                                R.string.media_continue_progress_at,
                                TimeUtils.formatDuration(entry.positionMs),
                                TimeUtils.formatDuration(entry.durationMs),
                            )
                        } else {
                            stringResource(R.string.media_continue_ready_episode)
                        }
                        val subtitleText = entry.target.episodeLabel?.let { "$it • $progressInfo" } ?: progressInfo
                        Text(
                            text = subtitleText,
                            color = Color(0xFFA0B3CC),
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (entry.durationMs > 0L) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF223044))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(entry.progress.coerceIn(0.02f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF00E5FF))
                        )
                    }
                }

                val primaryHeight = if (isTv) 44 else 42
                val primaryLabel = when {
                    entry.positionMs > 0L -> stringResource(R.string.media_continue_resume)
                    entry.target.episodeLabel != null -> stringResource(R.string.media_continue_start_episode_button)
                    else -> stringResource(R.string.media_play)
                }
                DialogActionButton(
                    text = primaryLabel,
                    icon = Icons.Default.PlayArrow,
                    containerColor = Color(0xFF0277BD),
                    focusedContainerColor = Color(0xFF0288D1),
                    borderColor = Color(0xFF29B6F6).copy(alpha = 0.45f),
                    heightDp = primaryHeight,
                    onClick = onPlay,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(playFocus)
                        .focusProperties {
                            up = backFocus
                            down = secondaryRequesters.firstOrNull() ?: playFocus
                            left = playFocus
                            right = playFocus
                        }
                        .testTag("media_resume_option_play")
                )

                if (secondaryRequesters.isNotEmpty()) {
                    val secondaryHeight = if (isTv) 40 else 38
                    val isSeries = entry.target.kind == CloudMediaKind.SERIES
                    fun secondaryFocusModifier(requester: FocusRequester): Modifier {
                        val idx = secondaryRequesters.indexOf(requester)
                        val leftTarget = secondaryRequesters.getOrNull(idx - 1) ?: requester
                        val rightTarget = secondaryRequesters.getOrNull(idx + 1) ?: requester
                        return Modifier
                            .focusRequester(requester)
                            .focusProperties {
                                up = playFocus
                                down = requester
                                left = leftTarget
                                right = rightTarget
                            }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (canOpenDetails) {
                            DialogActionButton(
                                text = if (isSeries) {
                                    stringResource(R.string.media_episodes)
                                } else {
                                    stringResource(R.string.media_details)
                                },
                                icon = if (isSeries) Icons.AutoMirrored.Filled.List else Icons.Default.Info,
                                iconSizeDp = 15,
                                containerColor = Color(0xFF1C2636),
                                focusedContainerColor = Color(0xFF24344B),
                                borderColor = Color(0xFF334761),
                                contentColor = Color(0xFFE2E8F0),
                                heightDp = secondaryHeight,
                                fontSizeSp = 12.5f,
                                onClick = onOpenDetails,
                                modifier = Modifier
                                    .weight(1f)
                                    .then(secondaryFocusModifier(detailsFocus))
                                    .testTag("media_resume_option_details")
                            )
                        }
                        if (canRestart) {
                            DialogActionButton(
                                text = stringResource(R.string.media_restart),
                                icon = Icons.Default.Refresh,
                                iconSizeDp = 15,
                                containerColor = Color(0xFF1C2636),
                                focusedContainerColor = Color(0xFF24344B),
                                borderColor = Color(0xFF334761),
                                contentColor = Color(0xFFE2E8F0),
                                heightDp = secondaryHeight,
                                fontSizeSp = 12.5f,
                                onClick = onRestart,
                                modifier = Modifier
                                    .weight(1f)
                                    .then(secondaryFocusModifier(restartFocus))
                                    .testTag("media_resume_option_restart")
                            )
                        }
                        if (canRemove) {
                            DialogActionButton(
                                text = stringResource(R.string.media_remove),
                                icon = Icons.Default.Delete,
                                iconContentDescription = stringResource(R.string.media_continue_remove_cd),
                                iconSizeDp = 15,
                                containerColor = Color(0xFF3A1920),
                                focusedContainerColor = Color(0xFFD32F2F),
                                borderColor = Color(0xFFEF5350).copy(alpha = 0.45f),
                                contentColor = Color(0xFFFFB4B4),
                                focusedContentColor = Color.White,
                                heightDp = secondaryHeight,
                                fontSizeSp = 12.5f,
                                onClick = onRemove,
                                modifier = Modifier
                                    .weight(1f)
                                    .then(secondaryFocusModifier(removeFocus))
                                    .testTag("media_resume_option_remove")
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClearContinueWatchingDialog(
    entryCount: Int,
    isTv: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // TV'de güvenli varsayılan olarak odak, pencere odağı aldıktan sonra daima "Vazgeç" üzerinde başlar.
        val dialogWindowInfo = LocalWindowInfo.current
        LaunchedEffect(isTv, dialogWindowInfo) {
            if (!isTv) return@LaunchedEffect
            snapshotFlow { dialogWindowInfo.isWindowFocused }.first { it }
            requestFocusAfterDialogReturn(cancelFocus)
        }

        Box(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = if (isTv) 440.dp else 380.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(BorderStroke(1.2.dp, Color(0xFF2B3D54)), RoundedCornerShape(16.dp))
                .padding(if (isTv) 22.dp else 18.dp)
                .testTag("media_clear_history_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF2D161A))
                            .border(BorderStroke(1.dp, Color(0xFF5C2830)), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = Color(0xFFFF6B6B),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.media_continue_clear_title),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isTv) 18.sp else 17.sp
                        )
                        Text(
                            text = pluralStringResource(
                                R.plurals.media_continue_clear_count_subtitle,
                                entryCount,
                                entryCount,
                            ),
                            color = Color(0xFF8FA3B9),
                            fontSize = 12.sp
                        )
                    }
                }

                Text(
                    text = pluralStringResource(
                        R.plurals.media_continue_clear_confirm_message,
                        entryCount,
                        entryCount,
                    ),
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DialogActionButton(
                        text = stringResource(R.string.media_cancel),
                        containerColor = Color(0xFF1C2636),
                        focusedContainerColor = Color(0xFF24344B),
                        borderColor = Color(0xFF334761),
                        contentColor = Color(0xFFE2E8F0),
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(cancelFocus)
                            .focusProperties {
                                right = confirmFocus
                                left = cancelFocus
                                up = cancelFocus
                                down = cancelFocus
                            }
                            .testTag("media_clear_history_cancel")
                    )
                    DialogActionButton(
                        text = stringResource(R.string.media_delete_all),
                        icon = Icons.Default.Delete,
                        containerColor = Color(0xFF9E2025),
                        focusedContainerColor = Color(0xFFD32F2F),
                        borderColor = Color(0xFFEF5350).copy(alpha = 0.45f),
                        onClick = onConfirm,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(confirmFocus)
                            .focusProperties {
                                left = cancelFocus
                                right = confirmFocus
                                up = confirmFocus
                                down = confirmFocus
                            }
                            .testTag("media_clear_history_confirm")
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogActionButton(
    text: String?,
    containerColor: Color,
    focusedContainerColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconContentDescription: String? = null,
    iconSizeDp: Int = 16,
    contentColor: Color = Color.White,
    focusedContentColor: Color = Color.White,
    heightDp: Int = 42,
    fontSizeSp: Float = 13.5f,
) {
    var isFocused by remember { mutableStateOf(false) }
    // Uzun basmayla açılan diyaloglarda tuşu bırakırken gelen sahipsiz KeyUp'ı yoksay.
    var sawFreshCenterKeyDown by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)

    Row(
        modifier = modifier
            .height(heightDp.dp)
            .clip(shape)
            .background(if (isFocused) focusedContainerColor else containerColor)
            .border(
                BorderStroke(
                    width = if (isFocused) 2.dp else 1.dp,
                    color = if (isFocused) EmirFocusBorder else borderColor
                ),
                shape
            )
            .onPreviewKeyEvent { event ->
                val isCenterOrEnter = event.key == Key.DirectionCenter || event.key == Key.Enter
                if (!isCenterOrEnter) return@onPreviewKeyEvent false
                when (event.type) {
                    KeyEventType.KeyDown -> {
                        if (event.nativeKeyEvent.repeatCount == 0) {
                            sawFreshCenterKeyDown = true
                        }
                        false
                    }
                    KeyEventType.KeyUp -> {
                        val shouldConsumeAsOrphan = !sawFreshCenterKeyDown
                        sawFreshCenterKeyDown = false
                        shouldConsumeAsOrphan
                    }
                    else -> false
                }
            }
            .onDpadClick(onClick = onClick)
            .onFocusChanged { isFocused = it.hasFocus }
            .focusable()
            .clickable(onClick = onClick)
            .padding(horizontal = if (text != null) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = iconContentDescription,
                tint = if (isFocused) focusedContentColor else contentColor,
                modifier = Modifier.size(iconSizeDp.dp)
            )
            if (text != null) {
                Spacer(modifier = Modifier.width(6.dp))
            }
        }
        if (text != null) {
            Text(
                text = text,
                color = if (isFocused) focusedContentColor else contentColor,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false
            )
        }
    }
}
