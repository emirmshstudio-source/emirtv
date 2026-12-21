package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.plugin.isPluginUpdateAvailable
import com.example.emirtv.plugin.model.SitePlugin
import com.example.emirtv.ui.theme.EmirCardSurface

@Composable
internal fun PluginCatalogCard(
    isTv: Boolean,
    plugin: SitePlugin,
    installed: SitePlugin?,
    repoName: String?,
    updatesBusy: Boolean,
    onUpdate: () -> Unit,
    onInstall: () -> Unit,
    leftMenuFocusRequester: FocusRequester?,
    actionModifier: Modifier = Modifier,
    isActive: Boolean = false,
    canActivate: Boolean = false,
    onActivate: (() -> Unit)? = null,
    hasSettings: Boolean = false,
    onSettings: (() -> Unit)? = null,
    canUninstall: Boolean = installed != null && !installed.isBuiltIn,
    onUninstall: (() -> Unit)? = null,
    secondaryActionModifier: Modifier = Modifier,
) {
    val hasUpdate = installed != null && isPluginUpdateAvailable(installed, plugin)
    val isDisabled = plugin.status == 0
    val showActivate = installed != null && !isDisabled && !isActive && canActivate && onActivate != null
    val showSettings = installed != null && !isDisabled && hasSettings && onSettings != null
    val showUninstall = installed != null && canUninstall && onUninstall != null
    val compactPhoneActions = !isTv && LocalConfiguration.current.screenWidthDp < 600
    val badges = plugin.getTypeBadges()
    val isLivePlugin = plugin.matchesFilter(PluginTypeFilter.LIVE)
    val icon: @Composable () -> Unit = {
        Box(
            Modifier.size(if (isTv) 36.dp else 32.dp).clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF142B3D)).border(1.dp, Color(0xFF29465F), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(if (isLivePlugin) R.drawable.ic_live_tv else R.drawable.ic_video_library),
                contentDescription = null, tint = Color(0xFF55D9EC), modifier = Modifier.size(if (isTv) 23.dp else 21.dp))
        }
    }
    val installedVersion = if (installed != null) {
        when {
            !hasUpdate || plugin.version < 0 -> "v${installed.version}"
            plugin.version == installed.version -> stringResource(R.string.settings_plugin_version_updated_package, installed.version)
            else -> "v${installed.version} → v${plugin.version}"
        }
    } else null
    val description = plugin.description?.takeIf { it.isNotBlank() }
    val summaryBadges = if (isActive) badges else badges.drop(1)
    val summary = listOfNotNull(installedVersion, repoName, summaryBadges.joinToString(" / ").ifEmpty { null },
        description ?: if (installed == null && plugin.version >= 0) "v${plugin.version}" else null)
        .joinToString(" · ")
    val action: @Composable () -> Unit = {
        if (installed == null) {
            TvActionBtn(
                isTv = isTv,
                text = stringResource(if (isDisabled) R.string.settings_plugin_status_disabled else R.string.settings_action_install),
                icon = Icons.Default.Add,
                color = Color(0xFFE0EAF4),
                onClick = onInstall,
                leftMenuFocusRequester = leftMenuFocusRequester,
                enabled = !isDisabled && !updatesBusy,
                modifier = actionModifier.testTag("plugin_install_${plugin.id}"),
            )
        } else if (compactPhoneActions) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val primaryIsUpdate = isDisabled || hasUpdate
                val primaryIsActivate = !primaryIsUpdate && showActivate
                val primaryIsSettings = !primaryIsUpdate && !primaryIsActivate && showSettings
                val showFallbackInstalled = !primaryIsUpdate && !primaryIsActivate && !primaryIsSettings &&
                    !showUninstall && !isActive

                when {
                    primaryIsUpdate -> {
                        TvActionBtn(
                            isTv = false,
                            text = stringResource(if (isDisabled) R.string.settings_plugin_status_disabled else R.string.settings_action_update),
                            icon = if (hasUpdate) Icons.Default.Refresh else Icons.Default.Check,
                            color = Color(0xFFE0EAF4),
                            onClick = onUpdate,
                            leftMenuFocusRequester = null,
                            enabled = !isDisabled && !updatesBusy && hasUpdate,
                            modifier = actionModifier.testTag("plugin_update_${installed.id}"),
                        )
                    }
                    primaryIsActivate -> {
                        TvActionBtn(
                            isTv = false,
                            text = stringResource(R.string.settings_action_activate),
                            icon = Icons.Default.Check,
                            color = Color(0xFF55D9EC),
                            onClick = onActivate!!,
                            leftMenuFocusRequester = null,
                            enabled = !updatesBusy,
                            modifier = actionModifier.testTag("plugin_activate_${installed.id}"),
                        )
                    }
                    primaryIsSettings -> {
                        TvActionBtn(
                            isTv = false,
                            text = stringResource(R.string.settings_action_settings),
                            icon = Icons.Default.Settings,
                            color = Color(0xFFE0EAF4),
                            onClick = onSettings!!,
                            leftMenuFocusRequester = null,
                            enabled = !updatesBusy,
                            modifier = actionModifier.testTag("plugin_settings_${installed.id}"),
                        )
                    }
                    showFallbackInstalled -> {
                        TvActionBtn(
                            isTv = false,
                            text = stringResource(R.string.settings_plugin_status_installed),
                            icon = Icons.Default.Check,
                            color = Color(0xFFE0EAF4),
                            onClick = onUpdate,
                            leftMenuFocusRequester = null,
                            enabled = false,
                            modifier = actionModifier.testTag("plugin_update_${installed.id}"),
                        )
                    }
                }

                val showActivateInMenu = showActivate && !primaryIsActivate
                val showSettingsInMenu = showSettings && !primaryIsSettings
                if (showActivateInMenu || showSettingsInMenu || showUninstall) {
                    SourceCardActionsMenu(
                        name = plugin.name,
                        modifier = Modifier.testTag("plugin_catalog_actions_${installed.id}"),
                    ) { close ->
                        if (showActivateInMenu) {
                            SourceCardMenuAction(
                                label = stringResource(R.string.settings_action_activate),
                                icon = Icons.Default.Check,
                                color = Color(0xFF55D9EC),
                                modifier = Modifier.testTag("plugin_activate_${installed.id}"),
                            ) {
                                close()
                                onActivate?.invoke()
                            }
                        }
                        if (showSettingsInMenu) {
                            SourceCardMenuAction(
                                label = stringResource(R.string.settings_action_settings),
                                icon = Icons.Default.Settings,
                                modifier = Modifier.testTag("plugin_settings_${installed.id}"),
                            ) {
                                close()
                                onSettings?.invoke()
                            }
                        }
                        if (showUninstall) {
                            SourceCardMenuAction(
                                label = stringResource(R.string.settings_action_delete),
                                icon = Icons.Default.Delete,
                                color = Color(0xFFFF7777),
                                modifier = Modifier.testTag("plugin_uninstall_${installed.id}"),
                            ) {
                                close()
                                onUninstall?.invoke()
                            }
                        }
                    }
                }
            }
        } else {
            val showUpdateOrFallback = isDisabled || hasUpdate || (!showActivate && !showSettings && !showUninstall)
            var firstActionPlaced = false
            fun nextLeftFocus(): FocusRequester? = if (!firstActionPlaced) leftMenuFocusRequester else null
            fun nextModifier(): Modifier = if (!firstActionPlaced) {
                firstActionPlaced = true
                actionModifier
            } else {
                secondaryActionModifier
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showUpdateOrFallback) {
                    val leftFocus = nextLeftFocus()
                    val btnModifier = nextModifier()
                    val label = stringResource(
                        when {
                            isDisabled -> R.string.settings_plugin_status_disabled
                            hasUpdate -> R.string.settings_action_update
                            else -> R.string.settings_plugin_status_installed
                        }
                    )
                    TvActionBtn(
                        isTv = isTv,
                        text = label,
                        icon = if (hasUpdate) Icons.Default.Refresh else Icons.Default.Check,
                        color = Color(0xFFE0EAF4),
                        onClick = onUpdate,
                        leftMenuFocusRequester = leftFocus,
                        enabled = !isDisabled && !updatesBusy && hasUpdate,
                        modifier = btnModifier.testTag("plugin_update_${installed.id}"),
                    )
                }
                if (showActivate) {
                    val leftFocus = nextLeftFocus()
                    val btnModifier = nextModifier()
                    TvActionBtn(
                        isTv = isTv,
                        text = stringResource(R.string.settings_action_activate),
                        icon = Icons.Default.Check,
                        color = if (isTv) Color(0xFF00E5FF) else Color(0xFF55D9EC),
                        onClick = onActivate!!,
                        leftMenuFocusRequester = leftFocus,
                        enabled = !updatesBusy,
                        modifier = btnModifier.testTag("plugin_activate_${installed.id}"),
                    )
                }
                if (showSettings) {
                    val leftFocus = nextLeftFocus()
                    val btnModifier = nextModifier()
                    TvActionBtn(
                        isTv = isTv,
                        text = stringResource(R.string.settings_action_settings),
                        icon = Icons.Default.Settings,
                        color = Color.White,
                        onClick = onSettings!!,
                        leftMenuFocusRequester = leftFocus,
                        enabled = !updatesBusy,
                        modifier = btnModifier.testTag("plugin_settings_${installed.id}"),
                    )
                }
                if (showUninstall) {
                    val leftFocus = nextLeftFocus()
                    val btnModifier = nextModifier()
                    TvActionBtn(
                        isTv = isTv,
                        text = stringResource(R.string.settings_action_delete),
                        icon = Icons.Default.Delete,
                        color = Color(0xFFFF7777),
                        onClick = onUninstall!!,
                        leftMenuFocusRequester = leftFocus,
                        enabled = !updatesBusy,
                        modifier = btnModifier.testTag("plugin_uninstall_${installed.id}"),
                    )
                }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) EmirCardSurface else Color(0xFF0E1B2A))
            .border(1.dp, Color(0xFF294057), RoundedCornerShape(12.dp))
            .activeSourceStripe(isActive)
            .padding(horizontal = 8.dp, vertical = if (isTv) 4.dp else 3.dp)
            .testTag("plugin_catalog_card_${plugin.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        icon()
        if (isTv) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CatalogTitle(plugin.name)
                    if (isActive) CatalogActiveBadge()
                    CatalogBadges(repoName, badges)
                }
                Text(plugin.description ?: stringResource(R.string.settings_plugin_version_label, plugin.version), color = Color(0xFFB0BDCC),
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (installed != null) {
                    val installedStatusText = when {
                        !hasUpdate -> stringResource(R.string.settings_plugin_installed_version, installed.version)
                        plugin.version == installed.version -> stringResource(R.string.settings_plugin_installed_new_package, installed.version)
                        else -> stringResource(R.string.settings_plugin_installed_new_version, installed.version, plugin.version)
                    }
                    Text(installedStatusText, color = Color(0xFF55D9EC), fontSize = 11.sp)
                }
            }
        } else {
            CompactSourceDetails(
                title = plugin.name,
                summary = summary,
                modifier = Modifier.weight(1f),
                titleLabel = if (isActive) stringResource(R.string.settings_status_active) else badges.firstOrNull(),
                titleLabelColor = if (isActive) Color(0xFF00E676) else Color(0xFF80B9D4),
            )
        }
        action()
    }
}

@Composable
private fun CatalogTitle(title: String) {
    Text(title, color = Color.White, fontWeight = FontWeight.Bold,
        fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun CatalogActiveBadge() {
    Text(stringResource(R.string.settings_status_active), color = Color(0xFF00E676), fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF00E676).copy(alpha = 0.15f))
            .padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun CatalogBadges(repoName: String?, badges: List<String>) {
    if (repoName != null) CatalogBadge(repoName, repository = true)
    badges.forEach { CatalogBadge(it) }
}

@Composable
private fun CatalogBadge(text: String, repository: Boolean = false) {
    Text(text, color = if (repository) Color(0xFFD6A6E7) else Color(0xFF55D9EC),
        fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(4.dp))
            .background(if (repository) Color(0xFF30223C) else Color(0xFF143248))
            .padding(horizontal = 6.dp, vertical = 2.dp))
}
