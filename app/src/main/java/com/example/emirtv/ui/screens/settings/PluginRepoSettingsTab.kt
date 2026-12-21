package com.example.emirtv.ui.screens.settings

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.plugin.model.PluginRepo
import com.example.emirtv.ui.components.TvInputField
import com.example.emirtv.util.onDpadClick

@Composable
internal fun ReposSettingsList(
    isTv: Boolean,
    savedRepos: List<PluginRepo>,
    onDeleteRepo: (PluginRepo) -> Unit,
    leftMenuFocusRequester: FocusRequester?,
    onOpenRepo: (PluginRepo) -> Unit = {},
    pluginCounts: Map<String, Int> = emptyMap(),
    failedRepos: Set<String> = emptySet(),
    isScanning: Boolean = false,
    checkIncomplete: Boolean = false,
    showRestoreDefaults: Boolean = false,
    onRestoreDefaults: (() -> Unit)? = null,
    firstRepoFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
) {
    LazyColumn(Modifier.fillMaxWidth()) {
        if (savedRepos.isEmpty()) {
            item { Text(stringResource(R.string.settings_plugin_repos_empty), color = Color(0xFFB0BDCC), fontSize = 13.sp, modifier = Modifier.padding(8.dp)) }
        }

        itemsIndexed(savedRepos, key = { _, it -> it.url }) { index, repo ->
            val count = pluginCounts[repo.url]
            val isFailed = repo.url in failedRepos
            val (statusLabel, statusColor) = when {
                isFailed -> stringResource(R.string.settings_plugin_repo_status_failed) to Color(0xFFFFB4AB)
                isScanning && (count == null || count == 0) -> stringResource(R.string.settings_plugin_repo_status_scanning) to Color(0xFF80B9D4)
                count != null && count == 0 && checkIncomplete && failedRepos.isEmpty() ->
                    stringResource(R.string.settings_plugin_repo_status_unchecked) to Color(0xFFFFD54F)
                count != null -> pluralStringResource(R.plurals.settings_plugin_count, count, count) to Color(0xFF80B9D4)
                else -> null to Color(0xFF80B9D4)
            }
            val firstRowModifier = if (index == 0) {
                Modifier
                    .then(if (firstRepoFocusRequester != null) Modifier.focusRequester(firstRepoFocusRequester) else Modifier)
                    .then(if (upFocusRequester != null) Modifier.focusProperties { up = upFocusRequester } else Modifier)
            } else {
                Modifier
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RepoOpenRow(
                    isTv = isTv,
                    repo = repo,
                    statusLabel = statusLabel,
                    statusColor = statusColor,
                    onClick = { onOpenRepo(repo) },
                    leftMenuFocusRequester = leftMenuFocusRequester,
                    modifier = Modifier.weight(1f).then(firstRowModifier).testTag("plugin_repo_open_${repo.url}"),
                )
                TvActionBtn(
                    isTv = isTv, text = stringResource(R.string.settings_action_delete), icon = Icons.Default.Delete, color = Color(0xFFFF7777),
                    onClick = { onDeleteRepo(repo) }, leftMenuFocusRequester = null,
                    modifier = Modifier.testTag("plugin_repo_delete_${repo.url}"),
                )
            }
            HorizontalDivider(color = Color(0xFF243447))
        }

        if (showRestoreDefaults && onRestoreDefaults != null) {
            item(key = "restore_default_repos") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, top = 10.dp, end = 4.dp, bottom = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    TvActionBtn(
                        isTv = isTv,
                        text = stringResource(R.string.settings_plugin_repos_restore_defaults),
                        icon = Icons.Default.Refresh,
                        color = Color(0xFF80B9D4),
                        onClick = onRestoreDefaults,
                        leftMenuFocusRequester = leftMenuFocusRequester,
                        modifier = Modifier.testTag("plugin_repo_restore_defaults"),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RepoOpenRow(
    isTv: Boolean,
    repo: PluginRepo,
    statusLabel: String?,
    statusColor: Color,
    onClick: () -> Unit,
    leftMenuFocusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color(0xFF1A314A),
            ),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = modifier
                .heightIn(min = 48.dp)
                .onFocusChanged { isFocused = it.isFocused }
                .focusProperties {
                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                }
                .onDpadClick(onClick)
                .border(
                    BorderStroke(
                        if (isFocused) 1.5.dp else 0.dp,
                        if (isFocused) EmirFocusBorder else Color.Transparent,
                    ),
                    shape,
                ),
        ) {
            RepoOpenRowContent(repo, statusLabel, statusColor, highlighted = isFocused)
        }
    } else {
        Row(
            modifier = modifier
                .heightIn(min = 48.dp)
                .clip(shape)
                .clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RepoOpenRowContent(repo, statusLabel, statusColor, highlighted = false)
        }
    }
}

@Composable
private fun RepoOpenRowContent(
    repo: PluginRepo,
    statusLabel: String?,
    statusColor: Color,
    highlighted: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_repository_layers),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = Color(0xFF80B9D4),
        )
        CompactSourceDetails(
            title = repo.name,
            summary = repo.url,
            modifier = Modifier.weight(1f),
            titleLabel = statusLabel,
            titleLabelColor = statusColor,
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = if (highlighted) Color.White else Color(0xFF7E92AB),
        )
    }
}

@Composable
internal fun ConfirmDeleteDialog(
    isTv: Boolean,
    title: String,
    message: String,
    confirmText: String,
    tagPrefix: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }
    PluginSectionWindow(
        isTv = isTv,
        title = null,
        closeFocus = cancelFocus,
        initialFocus = cancelFocus,
        onClose = onDismiss,
        tag = "${tagPrefix}_window",
        compact = true,
        compactMaxWidth = if (isTv) 440.dp else 360.dp,
    ) {
        Text(
            title,
            color = Color.White,
            fontSize = if (isTv) 18.sp else 16.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            message,
            color = Color(0xFFCBD5E1),
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TvActionBtn(
                isTv = isTv,
                text = stringResource(R.string.settings_action_cancel_dialog),
                icon = Icons.Default.Close,
                onClick = onDismiss,
                leftMenuFocusRequester = null,
                modifier = Modifier.focusRequester(cancelFocus).focusProperties {
                    right = confirmFocus
                }.testTag("${tagPrefix}_cancel"),
            )
            TvActionBtn(
                isTv = isTv,
                text = confirmText,
                icon = Icons.Default.Delete,
                color = Color(0xFFFF7777),
                onClick = onConfirm,
                leftMenuFocusRequester = null,
                modifier = Modifier.focusRequester(confirmFocus).focusProperties {
                    left = cancelFocus
                }.testTag("${tagPrefix}_confirm"),
            )
        }
    }
}

@Composable
internal fun DeleteRepositoryDialog(
    isTv: Boolean,
    repo: PluginRepo,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmDeleteDialog(
        isTv = isTv,
        title = stringResource(R.string.settings_plugin_repo_delete_title),
        message = stringResource(R.string.settings_plugin_repo_delete_message, repo.name),
        confirmText = stringResource(R.string.settings_action_delete),
        tagPrefix = "plugin_repo_delete",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun AddRepositoryControl(
    isTv: Boolean,
    opened: Boolean,
    value: String,
    onValueChange: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onSave: () -> Unit,
    buttonFocusRequester: FocusRequester? = null,
    onQrRepoSubmitted: (suspend (String) -> Result<String>)? = null,
) {
    val openFocus = buttonFocusRequester ?: remember { FocusRequester() }
    var restoreFocus by remember { mutableStateOf(false) }
    val addRepoTitle = stringResource(R.string.settings_plugin_repo_add_title)
    TvActionBtn(
        isTv = isTv,
        text = addRepoTitle,
        icon = Icons.Default.Add,
        onClick = {
            restoreFocus = true
            onOpen()
        },
        leftMenuFocusRequester = null,
        prominent = true,
        modifier = Modifier.focusRequester(openFocus).testTag("plugin_repo_add"),
    )
    LaunchedEffect(opened, restoreFocus) {
        if (!opened && restoreFocus) {
            if (isTv) openFocus.requestFocus()
            restoreFocus = false
        }
    }
    if (opened) {
        val showQr = isTv && onQrRepoSubmitted != null
        val inputFocus = remember { FocusRequester() }
        val closeFocus = remember { FocusRequester() }
        val saveFocus = remember { FocusRequester() }
        val qrRefreshFocus = remember { FocusRequester() }
        val addressLabel = stringResource(R.string.settings_plugin_repo_address_label)
        val saveButtonText = stringResource(
            if (busy) R.string.settings_plugin_repo_status_scanning else R.string.settings_plugin_repo_save_button
        )
        PluginSectionWindow(
            isTv = isTv,
            title = addRepoTitle,
            closeFocus = closeFocus,
            initialFocus = inputFocus,
            onClose = onClose,
            tag = "plugin_repo_add_window",
            compact = true,
            compactMaxWidth = when {
                showQr -> 680.dp
                isTv -> 480.dp
                else -> 380.dp
            },
        ) {
            if (showQr) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PluginRepoQrTransferPanel(
                        onRepoSubmitted = onQrRepoSubmitted!!,
                        onRepoAddedSuccess = onClose,
                        refreshFocusRequester = qrRefreshFocus,
                        upFocusRequester = closeFocus,
                        rightFocusRequester = inputFocus,
                        modifier = Modifier.width(226.dp),
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(220.dp)
                            .background(Color(0xFF243447))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_plugin_repo_add_manual_hint),
                            color = Color(0xFF94A3B8),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        TvInputField(
                            value = value, onValueChange = onValueChange, label = addressLabel,
                            placeholder = com.example.emirtv.BuildConfig.REPO_PLACEHOLDER, icon = "globe",
                            compact = true, tvNavigation = true, horizontalDpadNavigation = true,
                            modifier = Modifier.focusRequester(inputFocus).focusProperties {
                                up = closeFocus
                                down = saveFocus
                                left = qrRefreshFocus
                            }.testTag("plugin_repo_address"),
                        )
                        error?.let { Text(it, color = Color(0xFFFFB4AB), fontSize = 12.5.sp) }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TvActionBtn(
                                isTv = true,
                                text = saveButtonText,
                                icon = Icons.Default.Add,
                                onClick = onSave,
                                leftMenuFocusRequester = null,
                                enabled = !busy && value.isNotBlank(),
                                prominent = true,
                                focusableWhenDisabled = true,
                                modifier = Modifier.focusRequester(saveFocus).focusProperties {
                                    up = inputFocus
                                    left = qrRefreshFocus
                                }.testTag("plugin_repo_save"),
                            )
                        }
                    }
                }
            } else {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvInputField(
                        value = value, onValueChange = onValueChange, label = addressLabel,
                        placeholder = com.example.emirtv.BuildConfig.REPO_PLACEHOLDER, icon = "globe",
                        compact = true, tvNavigation = isTv,
                        modifier = Modifier.focusRequester(inputFocus).focusProperties {
                            up = closeFocus
                            down = saveFocus
                        }.testTag("plugin_repo_address"),
                    )
                    error?.let { Text(it, color = Color(0xFFFFB4AB), fontSize = 13.sp) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TvActionBtn(
                        isTv = isTv,
                        text = saveButtonText,
                        icon = Icons.Default.Add,
                        onClick = onSave,
                        leftMenuFocusRequester = null,
                        enabled = !busy && value.isNotBlank(),
                        prominent = true,
                        focusableWhenDisabled = true,
                        modifier = Modifier.focusRequester(saveFocus).focusProperties { up = inputFocus }
                            .testTag("plugin_repo_save"),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvActionBtn(
    isTv: Boolean,
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color = Color.White,
    onClick: () -> Unit,
    leftMenuFocusRequester: FocusRequester?,
    enabled: Boolean = true,
    prominent: Boolean = false,
    focusableWhenDisabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    val action = { if (enabled) onClick() }
    val contentColor = when {
        prominent && enabled -> Color.White
        prominent -> Color(0xFF91AEB8)
        enabled -> color
        else -> color.copy(alpha = 0.45f)
    }
    val horizontalPadding = if (prominent) 13.dp else 9.dp
    val verticalPadding = if (prominent) (if (isTv) 7.dp else 8.dp) else (if (isTv) 5.dp else 6.dp)
    val labelSize = if (prominent) 13.sp else 12.sp
    val iconSize = if (prominent) 15.dp else 13.dp
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        val containerColor = when {
            prominent && enabled -> Color(0xFF145C46)
            prominent -> Color(0xFF18262E)
            else -> Color.White.copy(alpha = 0.08f)
        }
        val focusedContainerColor = when {
            prominent && enabled -> Color(0xFF1F8766)
            prominent -> Color(0xFF233844)
            else -> color.copy(alpha = 0.25f)
        }
        val borderStroke = when {
            isFocused -> BorderStroke(if (prominent) 2.dp else 1.5.dp, EmirFocusBorder)
            prominent && enabled -> BorderStroke(1.dp, Color(0xFF2E9E78))
            prominent -> BorderStroke(1.dp, Color(0xFF2E4754))
            else -> BorderStroke(0.dp, Color.Transparent)
        }
        TvSurface(
            onClick = action,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = containerColor,
                focusedContainerColor = focusedContainerColor,
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            modifier = modifier
                .semantics { if (!enabled) disabled() }
                .onFocusChanged { isFocused = it.isFocused }
                .focusProperties {
                    // Pasif düğmelere kumanda ile girilmez; ancak işlem sırasında
                    // zaten odakta olan düğme pasife düşerse odağı kaybetmez.
                    canFocus = enabled || isFocused || focusableWhenDisabled
                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                }
                .onDpadClick(action)
                .border(borderStroke, RoundedCornerShape(8.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
                verticalAlignment = Alignment.CenterVertically,
                // Sabit genişlik verildiğinde içerik ortada dursun.
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(iconSize))
                Text(text, color = contentColor, fontSize = labelSize, fontWeight = FontWeight.Bold)
            }
        }
    } else {
        val containerColor = when {
            prominent && enabled -> Color(0xFF145C46)
            prominent -> Color(0xFF18262E)
            else -> Color.White.copy(alpha = 0.08f)
        }
        val borderColor = when {
            prominent && enabled -> Color(0xFF2E9E78)
            prominent -> Color(0xFF2E4754)
            else -> Color.Transparent
        }
        Box(
            modifier = modifier
                .heightIn(min = 48.dp).widthIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = enabled, onClick = action),
            contentAlignment = Alignment.Center
        ) {
            Row(
                Modifier.background(containerColor, RoundedCornerShape(8.dp))
                    .then(
                        if (prominent) Modifier.border(1.dp, borderColor, RoundedCornerShape(8.dp))
                        else Modifier
                    )
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(iconSize))
                Text(text, color = contentColor, fontSize = labelSize, fontWeight = FontWeight.Bold)
            }
        }
    }
}
