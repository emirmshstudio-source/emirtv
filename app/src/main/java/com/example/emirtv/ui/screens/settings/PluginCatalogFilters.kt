package com.example.emirtv.ui.screens.settings

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.plugin.RepositoryManager
import com.example.emirtv.plugin.model.PluginRepo
import com.example.emirtv.plugin.model.SitePlugin
import com.example.emirtv.ui.components.TvInputField
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick
import kotlinx.coroutines.flow.first

private val catalogCategories = listOf(
    PluginTypeFilter.ALL,
    PluginTypeFilter.MOVIES,
    PluginTypeFilter.SERIES,
    PluginTypeFilter.LIVE,
    PluginTypeFilter.ANIME,
    PluginTypeFilter.ASIAN_DRAMA,
    PluginTypeFilter.CARTOON,
    PluginTypeFilter.DOCUMENTARY,
    PluginTypeFilter.ADULT,
)

@Composable
internal fun PluginListToolbar(
    isTv: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    savedRepos: List<PluginRepo>,
    repoPlugins: List<SitePlugin>,
    selectedRepo: PluginRepo?,
    onSelectRepo: (PluginRepo?) -> Unit,
    searchFocusRequester: FocusRequester,
    repoFocusRequester: FocusRequester,
    categoryFocusRequester: FocusRequester,
    closeFocusRequester: FocusRequester?,
    leftMenuFocusRequester: FocusRequester?,
    onClose: (() -> Unit)?,
    toolbarTag: String = "plugin_catalog_toolbar",
    searchTag: String = "plugin_catalog_search",
    repoFilterTag: String = "plugin_catalog_repo_filter",
    showSelectionToggle: Boolean = false,
    selectionMode: Boolean = false,
    onToggleSelectionMode: (() -> Unit)? = null,
    selectionToggleFocusRequester: FocusRequester = remember { FocusRequester() },
    selectionToggleTag: String = "plugin_select_mode_toggle",
) {
    val configuration = LocalConfiguration.current
    val narrowPortraitWithSelect = !isTv && showSelectionToggle && configuration.screenWidthDp < 440
    val searchMaxWidth = when {
        isTv -> 300.dp
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE -> 280.dp
        else -> 210.dp
    }
    Row(
        Modifier.fillMaxWidth().testTag(toolbarTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (onClose != null) {
            PluginSectionCloseButton(
                isTv = isTv,
                onClose = onClose,
                modifier = if (isTv && closeFocusRequester != null) {
                    Modifier.focusRequester(closeFocusRequester).focusProperties {
                        right = searchFocusRequester
                        down = categoryFocusRequester
                    }
                } else {
                    Modifier
                },
            )
        }
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.weight(1f, fill = false).widthIn(max = searchMaxWidth)) {
                TvInputField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    label = "",
                    placeholder = stringResource(R.string.settings_search_placeholder),
                    icon = "search",
                    tvNavigation = isTv,
                    horizontalDpadNavigation = true,
                    compact = true,
                    modifier = Modifier.focusRequester(searchFocusRequester)
                        .focusProperties {
                            if (isTv && closeFocusRequester != null) {
                                left = closeFocusRequester
                                up = closeFocusRequester
                            } else if (leftMenuFocusRequester != null) {
                                left = leftMenuFocusRequester
                            }
                            if (savedRepos.isNotEmpty()) {
                                right = repoFocusRequester
                            } else if (showSelectionToggle && onToggleSelectionMode != null) {
                                right = selectionToggleFocusRequester
                            }
                            down = categoryFocusRequester
                        }.testTag(searchTag),
                )
            }
            if (savedRepos.isNotEmpty()) {
                CatalogRepositoryFilter(
                    isTv = isTv,
                    repositories = savedRepos,
                    plugins = repoPlugins,
                    selected = selectedRepo,
                    onSelect = onSelectRepo,
                    focusRequester = repoFocusRequester,
                    filterTag = repoFilterTag,
                    maxWidthDp = if (narrowPortraitWithSelect) 114 else if (isTv) 180 else 132,
                    modifier = Modifier.focusProperties {
                        left = searchFocusRequester
                        if (showSelectionToggle && onToggleSelectionMode != null) {
                            right = selectionToggleFocusRequester
                        }
                        if (isTv && closeFocusRequester != null) {
                            up = closeFocusRequester
                        }
                        down = categoryFocusRequester
                    },
                )
            }
            if (showSelectionToggle && onToggleSelectionMode != null) {
                PluginChoiceChip(
                    isTv = isTv,
                    label = stringResource(if (selectionMode) R.string.settings_action_cancel else R.string.settings_action_select),
                    isSelected = selectionMode,
                    onClick = onToggleSelectionMode,
                    iconVector = if (selectionMode) Icons.Default.Close else Icons.Default.Check,
                    compact = true,
                    modifier = Modifier
                        .focusRequester(selectionToggleFocusRequester)
                        .focusProperties {
                            left = if (savedRepos.isNotEmpty()) repoFocusRequester else searchFocusRequester
                            if (isTv && closeFocusRequester != null) {
                                up = closeFocusRequester
                            }
                            down = categoryFocusRequester
                        }
                        .testTag(selectionToggleTag),
                )
            }
        }
    }
}

@Composable
internal fun CatalogCategoryStrip(
    isTv: Boolean,
    selected: PluginTypeFilter,
    onSelect: (PluginTypeFilter) -> Unit,
    selectedFocus: FocusRequester,
    searchFocus: FocusRequester,
    resultsFocus: FocusRequester?,
    leftMenuFocus: FocusRequester?,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup()
            .testTag("plugin_catalog_categories"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        catalogCategories.forEach { category ->
            val label = stringResource(
                when (category) {
                    PluginTypeFilter.MOVIES -> R.string.settings_plugin_filter_movies_short
                    PluginTypeFilter.SERIES -> R.string.settings_plugin_filter_series_short
                    else -> category.titleResId
                }
            )
            PluginChoiceChip(
                isTv = isTv,
                label = label,
                isSelected = selected == category,
                onClick = { onSelect(category) },
                compact = true,
                modifier = (if (selected == category) Modifier.focusRequester(selectedFocus) else Modifier)
                    .focusProperties {
                        up = searchFocus
                        if (resultsFocus != null) down = resultsFocus
                        if (category == PluginTypeFilter.ALL && leftMenuFocus != null) left = leftMenuFocus
                    }.testTag("plugin_type_${category.name}"),
            )
        }
    }
}

@Composable
internal fun CatalogRepositoryFilter(
    isTv: Boolean,
    repositories: List<PluginRepo>,
    plugins: List<SitePlugin>,
    selected: PluginRepo?,
    onSelect: (PluginRepo?) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    filterTag: String = "plugin_catalog_repo_filter",
    maxWidthDp: Int = if (isTv) 180 else 132,
) {
    var expanded by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val parentWindow = LocalWindowInfo.current
    val optionFocus = remember { FocusRequester() }
    val closeMenu = {
        expanded = false
        restoreFocus = isTv
    }
    LaunchedEffect(expanded, restoreFocus) {
        if (!expanded && restoreFocus) {
            snapshotFlow { parentWindow.isWindowFocused }.first { it }
            focusRequester.requestFocus()
            restoreFocus = false
        }
    }

    val allLabel = stringResource(R.string.settings_filter_all)
    Box {
        PluginChoiceChip(
            isTv = isTv,
            label = stringResource(R.string.settings_plugin_repo_filter_label, selected?.name ?: allLabel),
            isSelected = selected != null,
            onClick = {
                keyboard?.hide()
                expanded = true
            },
            compact = true,
            trailingIcon = Icons.Default.ArrowDropDown,
            modifier = modifier.widthIn(max = maxWidthDp.dp)
                .focusRequester(focusRequester).testTag(filterTag),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = closeMenu,
            containerColor = Color(0xFF172332),
            modifier = Modifier.widthIn(max = 220.dp).testTag("plugin_catalog_repo_menu"),
        ) {
            val countsByUrl = remember(plugins) { plugins.groupingBy { it.repositoryUrl }.eachCount() }
            CatalogRepoOption(allLabel, plugins.size, selected == null, isTv, optionFocus, "plugin_repo_all") {
                onSelect(null)
                closeMenu()
            }
            repositories.forEachIndexed { index, repository ->
                val count = countsByUrl.entries.sumOf { (url, count) ->
                    if (RepositoryManager.matchesRepository(repository.url, url)) count else 0
                }
                CatalogRepoOption(
                    repository.name, count, selected?.url == repository.url, isTv, optionFocus, "plugin_repo_$index",
                ) {
                    onSelect(repository)
                    closeMenu()
                }
            }
            val popupWindow = LocalWindowInfo.current
            LaunchedEffect(expanded) {
                if (isTv && expanded) {
                    snapshotFlow { popupWindow.isWindowFocused }.first { it }
                    optionFocus.requestFocus()
                }
            }
        }
    }
}

@Composable
private fun CatalogRepoOption(
    label: String,
    count: Int,
    selected: Boolean,
    isTv: Boolean,
    selectedFocus: FocusRequester,
    tag: String,
    onSelect: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    DropdownMenuItem(
        text = {
            val color = if (selected) Color(0xFF80D4E2) else Color(0xFFE0EAF4)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(label, color = color, fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text("($count)", color = color, fontSize = 13.sp, maxLines = 1)
            }
        },
        trailingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF80D4E2)) }
        } else null,
        onClick = onSelect,
        modifier = (if (selected) Modifier.focusRequester(selectedFocus) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .then(if (isTv) Modifier.onDpadClick(onSelect) else Modifier)
            .then(if (isTv && focused) Modifier.background(Color(0xFF264766), shape)
                .border(2.dp, EmirFocusBorder, shape) else Modifier)
            .semantics { this.selected = selected }
            .testTag(tag),
    )
}
