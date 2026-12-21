package com.example.emirtv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.BuildConfig
import com.example.emirtv.R
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick
import com.example.emirtv.utils.AppReleaseManifest
import com.example.emirtv.utils.AppUpdatePhase
import com.example.emirtv.utils.AppUpdateState
import com.example.emirtv.utils.AppUpdater
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun AppUpdateHost(isTv: Boolean) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) scope.launch { AppUpdater.resumeInstallation(context) }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        delay(5_000L)
        AppUpdater.initialize(context)
    }
    if (state.prompt && state.info != null) AppUpdateDialog(isTv, state,
        onDownload = { scope.launch { AppUpdater.download(context, state.info!!) } },
        onInstall = { scope.launch { AppUpdater.install(context) } },
        onCancel = { scope.launch { AppUpdater.cancelDownload(context, keepPrompt = true) } },
        onDismiss = { AppUpdater.dismissPrompt(context) })
}

@Composable
internal fun AppUpdateSettings(
    isTv: Boolean,
    firstItemModifier: Modifier = Modifier,
    leftMenuFocusRequester: FocusRequester? = null,
    extraContent: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    val scope = rememberCoroutineScope()
    AppUpdatePanel(
        isTv = isTv,
        state = state,
        onCheck = { scope.launch { AppUpdater.checkForUpdates(context, prompt = true, manual = true) } },
        onDownload = { state.info?.let { info -> scope.launch { AppUpdater.download(context, info) } } },
        onInstall = { scope.launch { AppUpdater.install(context) } },
        onCancel = { scope.launch { AppUpdater.cancelDownload(context, keepPrompt = false) } },
        firstItemModifier = firstItemModifier,
        leftMenuFocusRequester = leftMenuFocusRequester,
        extraContent = extraContent,
    )
}

@Composable
internal fun AppUpdatePanel(
    isTv: Boolean,
    state: AppUpdateState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancel: () -> Unit,
    firstItemModifier: Modifier = Modifier,
    leftMenuFocusRequester: FocusRequester? = null,
    extraContent: (@Composable () -> Unit)? = null,
) {
    val busy = state.phase in setOf(AppUpdatePhase.CHECKING, AppUpdatePhase.DOWNLOADING)
    val cardShape = RoundedCornerShape(14.dp)
    val hasUpdate = state.info != null
    val statusColor = when (state.phase) {
        AppUpdatePhase.AVAILABLE, AppUpdatePhase.READY -> Color(0xFF00E676)
        AppUpdatePhase.ERROR -> Color(0xFFFFB4AB)
        else -> Color(0xFF90A3BF)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .then(if (isTv) Modifier.widthIn(max = 620.dp) else Modifier)
                .fillMaxWidth()
                .clip(cardShape)
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF26354A), cardShape)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF00E5FF).copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${BuildConfig.APP_DISPLAY_NAME} ${BuildConfig.VERSION_NAME}",
                        color = Color.White,
                        fontSize = if (isTv) 16.sp else 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    val statusMessage = when (state.phase) {
                        AppUpdatePhase.CURRENT -> stringResource(R.string.updater_msg_up_to_date, BuildConfig.APP_DISPLAY_NAME)
                        AppUpdatePhase.CHECKING -> stringResource(R.string.updater_msg_checking)
                        else -> state.message.ifBlank { stringResource(R.string.update_ui_check_hint) }
                    }
                    Text(
                        text = statusMessage,
                        color = statusColor,
                        fontSize = if (isTv) 13.sp else 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }

            if (state.phase == AppUpdatePhase.DOWNLOADING) {
                DownloadProgress(state)
            }

            HorizontalDivider(color = Color(0xFF223044))

            val checkFocusRequester = remember { FocusRequester() }
            val primaryActionFocusRequester = remember { FocusRequester() }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppUpdateAction(
                    isTv = isTv,
                    text = stringResource(R.string.update_ui_check_action),
                    enabled = !busy && state.phase != AppUpdatePhase.READY,
                    action = onCheck,
                    modifier = firstItemModifier
                        .focusRequester(checkFocusRequester)
                        .focusProperties {
                            if (hasUpdate) down = primaryActionFocusRequester
                        }
                        .testTag("app_update_check"),
                    icon = Icons.Default.Refresh,
                )
                if (hasUpdate) {
                    val info = state.info!!
                    val sizeLabel = AppReleaseManifest.formatSizeMb(info.sizeBytes)
                    val versionTitle = if (sizeLabel.isNotBlank()) {
                        stringResource(R.string.update_ui_new_version_with_size, info.versionName, sizeLabel)
                    } else {
                        stringResource(R.string.update_ui_new_version, info.versionName)
                    }
                    Text(
                        text = versionTitle,
                        color = Color(0xFF00E676),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (info.releaseNotes.isNotBlank()) {
                        ReleaseNotesBox(
                            notes = info.releaseNotes,
                            maxHeightDp = null,
                            isTv = isTv,
                        )
                    }
                    val downloading = state.phase == AppUpdatePhase.DOWNLOADING
                    val ready = state.phase == AppUpdatePhase.READY
                    if (ready) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppUpdateAction(
                                isTv = isTv,
                                text = stringResource(R.string.update_ui_install),
                                enabled = true,
                                action = onInstall,
                                prominent = true,
                                modifier = Modifier
                                    .focusRequester(primaryActionFocusRequester)
                                    .focusProperties {
                                        up = checkFocusRequester
                                        if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                    }
                                    .testTag("app_update_install"),
                            )
                            AppUpdateAction(
                                isTv = isTv,
                                text = stringResource(R.string.update_ui_discard_package),
                                enabled = true,
                                action = onCancel,
                                prominent = false,
                                modifier = Modifier
                                    .focusProperties {
                                        up = checkFocusRequester
                                        left = primaryActionFocusRequester
                                    }
                                    .testTag("app_update_discard"),
                            )
                        }
                    } else {
                        AppUpdateAction(
                            isTv = isTv,
                            text = if (downloading) stringResource(R.string.update_ui_cancel_download) else stringResource(R.string.update_ui_download),
                            enabled = true,
                            action = if (downloading) onCancel else onDownload,
                            prominent = !downloading,
                            modifier = Modifier
                                .focusRequester(primaryActionFocusRequester)
                                .focusProperties {
                                    up = checkFocusRequester
                                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                }
                                .testTag(
                                    if (downloading) "app_update_cancel"
                                    else "app_update_download"
                                ),
                        )
                    }
                }
            }
        }
        extraContent?.invoke()
    }
}

@Composable
internal fun AppUpdateDialog(
    isTv: Boolean, state: AppUpdateState, onDownload: () -> Unit,
    onInstall: () -> Unit, onCancel: () -> Unit, onDismiss: () -> Unit
) {
    val downloading = state.phase == AppUpdatePhase.DOWNLOADING
    val confirmFocusRequester = remember { FocusRequester() }
    LaunchedEffect(isTv) {
        if (!isTv) return@LaunchedEffect
        delay(60)
        runCatching { confirmFocusRequester.requestFocus() }
    }
    val sizeLabel = state.info?.let { AppReleaseManifest.formatSizeMb(it.sizeBytes) }.orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF131A26),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (state.phase == AppUpdatePhase.AVAILABLE) {
                        stringResource(R.string.update_ui_dialog_title_available, BuildConfig.APP_DISPLAY_NAME, state.info?.versionName.orEmpty())
                    } else {
                        stringResource(R.string.update_ui_dialog_title, BuildConfig.APP_DISPLAY_NAME, state.info?.versionName.orEmpty())
                    },
                    fontWeight = FontWeight.Bold,
                )
                if (sizeLabel.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.update_ui_package_size, sizeLabel),
                        color = Color(0xFF90A3BF),
                        fontSize = 12.sp,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val showStatusMessage = state.message.isNotBlank() &&
                    (state.phase != AppUpdatePhase.AVAILABLE ||
                        state.progress != null ||
                        state.message.contains("iptal", ignoreCase = true) ||
                        state.message.contains("cancel", ignoreCase = true))
                if (showStatusMessage) {
                    Text(
                        text = state.message,
                        color = if (state.phase == AppUpdatePhase.ERROR) Color(0xFFFFB4AB) else Color(0xFFCBD5E1),
                    )
                }
                if (downloading) DownloadProgress(state)
                if (state.info?.releaseNotes?.isNotBlank() == true) {
                    ReleaseNotesBox(
                        notes = state.info.releaseNotes,
                        maxHeightDp = if (isTv) 240 else 160,
                        isTv = isTv,
                    )
                }
            }
        },
        confirmButton = {
            val ready = state.phase == AppUpdatePhase.READY
            AppUpdateAction(
                isTv = isTv,
                text = when {
                    ready -> stringResource(R.string.update_ui_install)
                    downloading -> stringResource(R.string.update_ui_cancel)
                    else -> stringResource(R.string.update_ui_download_update)
                },
                enabled = true,
                action = if (ready) onInstall else if (downloading) onCancel else onDownload,
                prominent = !downloading,
                modifier = Modifier
                    .focusRequester(confirmFocusRequester)
                    .testTag(
                        if (ready) "app_update_dialog_install"
                        else if (downloading) "app_update_dialog_cancel"
                        else "app_update_dialog_download"
                    ),
            )
        },
        dismissButton = {
            AppUpdateAction(
                isTv = isTv,
                text = if (downloading) stringResource(R.string.update_ui_hide) else stringResource(R.string.update_ui_later),
                enabled = true,
                action = onDismiss,
                modifier = Modifier.testTag("app_update_dialog_later"),
            )
        },
    )
}

@Composable
private fun ReleaseNotesBox(notes: String, maxHeightDp: Int?, isTv: Boolean) {
    val notesShape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (maxHeightDp != null) {
                    Modifier
                        .heightIn(max = maxHeightDp.dp)
                        .verticalScroll(rememberScrollState())
                } else {
                    Modifier
                }
            )
            .focusProperties { canFocus = false }
            .clip(notesShape)
            .background(Color(0xFF0C121C))
            .border(1.dp, Color(0xFF223044), notesShape)
            .padding(10.dp),
    ) {
        Text(
            text = notes.trim(),
            color = Color(0xFFCBD5E1),
            fontSize = if (isTv) 13.sp else 12.sp,
            lineHeight = if (isTv) 19.sp else 17.sp,
        )
    }
}

@Composable private fun DownloadProgress(state: AppUpdateState) {
    if (state.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth())
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AppUpdateAction(
    isTv: Boolean,
    text: String,
    enabled: Boolean,
    action: () -> Unit,
    modifier: Modifier,
    prominent: Boolean = false,
    icon: ImageVector? = null,
) {
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        val safeAction = { if (enabled) action() }
        val shape = RoundedCornerShape(9.dp)
        val containerColor = when {
            prominent && enabled -> Color(0xFF145C46)
            enabled -> Color(0xFF1A2434)
            else -> Color(0xFF16202E)
        }
        val focusedContainerColor = when {
            prominent && enabled -> Color(0xFF1F8766)
            enabled -> Color(0xFF1E3F68)
            else -> Color(0xFF1E2F45)
        }
        val borderColor = when {
            isFocused -> EmirFocusBorder
            prominent && enabled -> Color(0xFF2E9E78)
            enabled -> Color(0xFF2D405B)
            else -> Color(0xFF243347)
        }
        val contentColor = if (enabled) Color.White else Color(0xFF7B90A8)
        TvSurface(
            onClick = safeAction,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = containerColor,
                focusedContainerColor = focusedContainerColor,
            ),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
            modifier = modifier
                .semantics { if (!enabled) disabled() }
                .onFocusChanged { isFocused = it.isFocused }
                .onDpadClick(safeAction)
                .border(BorderStroke(if (isFocused) 2.dp else 1.dp, borderColor), shape),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isFocused) Color.White else if (enabled) Color(0xFF00E5FF) else contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = text,
                    color = contentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    } else {
        Button(
            onClick = action,
            enabled = enabled,
            colors = if (prominent) {
                ButtonDefaults.buttonColors(containerColor = Color(0xFF145C46), contentColor = Color.White)
            } else {
                ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3F68), contentColor = Color.White)
            },
            shape = RoundedCornerShape(9.dp),
            modifier = modifier,
        ) {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }
}
