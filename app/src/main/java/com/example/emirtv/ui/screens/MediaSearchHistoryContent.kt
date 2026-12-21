package com.example.emirtv.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.ui.components.FieldLineIcon
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MediaSearchHistoryContent(
    isTv: Boolean,
    entries: List<String>,
    isFiltering: Boolean,
    onSearch: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    firstFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    clearFocusRequester: FocusRequester = remember { FocusRequester() },
    clearUpFocusRequester: FocusRequester = upFocusRequester,
    modifier: Modifier = Modifier,
) {
    val queryRequesters = remember(entries) { List(entries.size) { FocusRequester() } }
    val removeRequesters = remember(entries) { List(entries.size) { FocusRequester() } }

    Column(modifier.fillMaxWidth()) {
        if (entries.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (isFiltering) {
                        stringResource(R.string.search_history_suggestions)
                    } else {
                        stringResource(R.string.search_history_recent)
                    },
                    color = Color(0xFFF1F5FA),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (isTv) 15.sp else 13.5.sp,
                )
                if (!isFiltering) {
                    MediaSearchAction(
                        isTv = isTv,
                        label = stringResource(R.string.media_clear),
                        onClick = onClear,
                        quiet = true,
                        compact = true,
                        modifier = Modifier
                            .focusRequester(clearFocusRequester)
                            .focusProperties {
                                up = clearUpFocusRequester
                                down = firstFocusRequester
                                left = navFocusRequester
                            }.testTag("media_search_clear_history"),
                    )
                }
            }
            Spacer(Modifier.height(if (isTv) 12.dp else 8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
            ) {
                entries.forEachIndexed { index, entry ->
                    val queryFocus = if (index == 0) firstFocusRequester else queryRequesters[index]
                    val removeFocus = removeRequesters[index]
                    val prevQueryFocus = when {
                        index == 0 -> upFocusRequester
                        index == 1 -> firstFocusRequester
                        else -> queryRequesters[index - 1]
                    }
                    RecentSearchListRow(
                        isTv = isTv,
                        entry = entry,
                        queryModifier = Modifier
                            .focusRequester(queryFocus)
                            .focusProperties {
                                left = navFocusRequester
                                right = removeFocus
                                up = prevQueryFocus
                                if (index < entries.lastIndex) down = queryRequesters[index + 1]
                            }.testTag("media_search_history_$index"),
                        removeModifier = Modifier
                            .focusRequester(removeFocus)
                            .focusProperties {
                                left = queryFocus
                                up = if (index == 0) {
                                    if (!isFiltering) clearFocusRequester else upFocusRequester
                                } else {
                                    removeRequesters[index - 1]
                                }
                                if (index < entries.lastIndex) down = removeRequesters[index + 1]
                            }.testTag("media_search_remove_history_$index"),
                        onSearch = { onSearch(entry) },
                        onRemove = { onRemove(entry) },
                    )
                }
            }
        } else if (isFiltering) {
            Text(
                text = stringResource(R.string.search_press_search_hint),
                color = Color(0xFF94A9C1),
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp).testTag("media_search_empty_title"),
            )
        } else {
            SearchEmptyState(
                title = stringResource(R.string.search_empty_initial_title),
                description = stringResource(R.string.search_empty_initial_description),
                isTv = isTv,
                showTvHints = isTv,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
private fun RecentSearchListRow(
    isTv: Boolean,
    entry: String,
    queryModifier: Modifier,
    removeModifier: Modifier,
    onSearch: () -> Unit,
    onRemove: () -> Unit,
) {
    val rowHeight = if (isTv) 44.dp else 40.dp
    val shape = RoundedCornerShape(10.dp)
    val removeEntryContentDescription = stringResource(R.string.search_remove_history_cd, entry)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HistoryRowSegment(
            isTv = isTv,
            shape = shape,
            minHeight = rowHeight,
            horizontalPadding = if (isTv) 14.dp else 12.dp,
            fillWidth = true,
            onClick = onSearch,
            modifier = Modifier.weight(1f).then(queryModifier),
        ) { focused ->
            FieldLineIcon(
                icon = "history",
                tint = if (focused) Color(0xFF9EEBF5) else Color(0xFF7B90A7),
                modifier = Modifier.size(if (isTv) 16.dp else 14.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = entry,
                color = if (focused) Color.White else Color(0xFFDCE7F2),
                fontSize = if (isTv) 14.sp else 13.sp,
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        HistoryRowSegment(
            isTv = isTv,
            shape = shape,
            minHeight = rowHeight,
            horizontalPadding = 0.dp,
            fillWidth = false,
            onClick = onRemove,
            modifier = Modifier.size(rowHeight).then(removeModifier)
                .semantics { contentDescription = removeEntryContentDescription },
        ) { focused ->
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                tint = if (focused) Color.White else Color(0xFF7B90A7),
                modifier = Modifier.size(if (isTv) 16.dp else 15.dp),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HistoryRowSegment(
    isTv: Boolean,
    shape: RoundedCornerShape,
    minHeight: androidx.compose.ui.unit.Dp,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    fillWidth: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val fill = if (focused) Color(0xFF153447) else Color(0xFF0E1723)
    val border = if (focused) BorderStroke(2.dp, EmirFocusBorder) else BorderStroke(1.dp, Color(0xFF1C2B3D))
    val base = modifier
        .defaultMinSize(minHeight = minHeight)
        .onFocusChanged { focused = it.isFocused }
        .border(border, shape)
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = minHeight)
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.size(minHeight))
                .padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (fillWidth) Arrangement.Start else Arrangement.Center,
        ) {
            content(focused)
        }
    }
    if (isTv) {
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(containerColor = fill, focusedContainerColor = fill),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = base.onDpadClick(onClick),
        ) { rowContent() }
    } else {
        Row(
            modifier = base.clip(shape).background(fill).clickable(role = Role.Button, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (fillWidth) Arrangement.Start else Arrangement.Center,
        ) { rowContent() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchEmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    isTv: Boolean = true,
    showTvHints: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier = modifier.verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 32.dp else 16.dp, vertical = if (isTv) 24.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FieldLineIcon("movie", Color(0xFF6E86A0), Modifier.size(if (isTv) 34.dp else 28.dp))
            Text(
                title,
                color = Color(0xFFEAF2FA),
                fontSize = if (isTv) 18.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = if (isTv) 14.dp else 10.dp).testTag("media_search_empty_title"),
            )
            Text(
                description,
                color = Color(0xFF8CA2B9),
                fontSize = if (isTv) 13.sp else 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (showTvHints && isTv && action == null) {
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("media_search_tv_hints"),
                ) {
                    listOf(
                        stringResource(R.string.search_tv_hint_type),
                        stringResource(R.string.search_tv_hint_search),
                        stringResource(R.string.search_tv_hint_menu),
                    ).forEach { hint ->
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF0E1723), RoundedCornerShape(50.dp))
                                .border(1.dp, Color(0xFF1F3044), RoundedCornerShape(50.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = hint,
                                color = Color(0xFF9DB2C8),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            if (action != null) {
                Spacer(Modifier.height(14.dp))
                action()
            }
        }
    }
}
