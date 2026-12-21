package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R

@Composable
internal fun PluginFilterControl(
    isTv: Boolean,
    type: PluginTypeFilter,
    onApply: (PluginTypeFilter) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val filtered = type != PluginTypeFilter.ALL
    PluginChoiceChip(
        isTv, stringResource(if (filtered) R.string.settings_plugin_filter_active else R.string.settings_plugin_filter), filtered,
        onClick = {
            keyboard?.hide()
            isOpen = true
        },
        modifier = Modifier.focusRequester(focusRequester).testTag("plugin_filters_open"),
        iconResId = R.drawable.ic_plugin_filter, compact = true,
    )
    LaunchedEffect(isOpen, restoreFocus) {
        if (!isOpen && restoreFocus) {
            if (isTv) focusRequester.requestFocus()
            restoreFocus = false
        }
    }
    if (isOpen) {
        var draftType by remember { mutableStateOf(type) }
        val firstFocus = remember { FocusRequester() }
        val closeFocus = remember { FocusRequester() }
        val close = { restoreFocus = true; isOpen = false }
        PluginSectionWindow(
            isTv, stringResource(R.string.settings_plugin_filter), closeFocus, firstFocus, close, "plugin_filters_window", compact = true,
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FilterLabel(stringResource(R.string.settings_plugin_filter_content_type))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PluginTypeFilter.entries.forEach { category ->
                        val first = if (category == PluginTypeFilter.ALL)
                            Modifier.focusRequester(firstFocus) else Modifier
                        PluginChoiceChip(isTv, stringResource(category.titleResId), draftType == category, { draftType = category },
                            first.testTag("plugin_type_${category.name}"), compact = true)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                PluginChoiceChip(isTv, stringResource(R.string.settings_action_reset), false, {
                    draftType = PluginTypeFilter.ALL
                }, Modifier.testTag("plugin_filters_reset"), compact = true)
                PluginChoiceChip(isTv, stringResource(R.string.settings_action_apply), true, {
                    onApply(draftType)
                    close()
                }, Modifier.testTag("plugin_filters_apply"), compact = true)
            }
        }
    }
}

@Composable
private fun FilterLabel(label: String) {
    Text(label, color = Color(0xFFBAC8D8), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}
