package com.example.emirtv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.ui.components.TvInputField

@Composable
internal fun MediaSearchToolbar(
    isTv: Boolean,
    query: String,
    loading: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    inputFocus: FocusRequester,
    submitFocus: FocusRequester,
    downFocus: FocusRequester?,
    submitDownFocus: FocusRequester? = downFocus,
    topFocus: FocusRequester,
    navFocus: FocusRequester,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compactPhone = !isTv && maxWidth < 420.dp
        val rowHeight = if (isTv) 46.dp else 42.dp
        val placeholder = if (compactPhone) {
            stringResource(R.string.search_placeholder_compact)
        } else {
            stringResource(R.string.search_placeholder)
        }
        val clearFocus = remember { FocusRequester() }
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    TvInputField(
                        value = query,
                        onValueChange = onQueryChange,
                        label = "",
                        placeholder = placeholder,
                        icon = "search",
                        emphasized = true,
                        compact = true,
                        compactHeight = rowHeight,
                        tvNavigation = isTv,
                        horizontalDpadNavigation = true,
                        isLoading = loading,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                        modifier = Modifier
                            .focusRequester(inputFocus)
                            .focusProperties {
                                up = topFocus
                                left = navFocus
                                right = submitFocus
                                if (downFocus != null) down = downFocus
                            }.testTag("media_search_input"),
                    )
                }
                MediaSearchAction(
                    isTv = isTv,
                    label = stringResource(R.string.search_action_submit),
                    onClick = onSubmit,
                    primary = true,
                    iconOnly = compactPhone,
                    lineIcon = if (compactPhone) "search" else null,
                    icon = if (compactPhone) Icons.Default.Search else null,
                    minHeight = rowHeight,
                    modifier = (if (compactPhone) Modifier.size(rowHeight) else Modifier.height(rowHeight))
                        .focusRequester(submitFocus)
                        .focusProperties {
                            up = topFocus
                            left = inputFocus
                            right = if (query.isNotEmpty()) clearFocus else FocusRequester.Cancel
                            if (submitDownFocus != null) down = submitDownFocus
                        }.testTag("media_search_submit"),
                )
                if (query.isNotEmpty()) {
                    MediaSearchAction(
                        isTv = isTv,
                        label = stringResource(R.string.search_action_clear),
                        onClick = {
                            onQueryChange("")
                            if (isTv) runCatching { inputFocus.requestFocus() }
                        },
                        primary = false,
                        iconOnly = true,
                        icon = Icons.Default.Close,
                        minHeight = rowHeight,
                        modifier = Modifier
                            .size(rowHeight)
                            .focusRequester(clearFocus)
                            .focusProperties {
                                up = topFocus
                                left = submitFocus
                                right = FocusRequester.Cancel
                                if (submitDownFocus != null) down = submitDownFocus
                            }.testTag("media_search_clear_text"),
                    )
                }
            }
            if (query.trim().length == 1) {
                Text(
                    stringResource(R.string.search_min_chars_hint),
                    color = Color(0xFF94A9C1),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp).testTag("media_search_hint"),
                )
            }
        }
    }
}
