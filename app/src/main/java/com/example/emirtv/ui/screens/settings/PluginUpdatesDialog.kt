package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.emirtv.R

@Composable
internal fun PluginUpdatesDialog(
    isTv: Boolean,
    busy: Boolean,
    updateCount: Int,
    message: String?,
    onCheck: () -> Unit,
    onUpdateAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstButtonFocusRequester = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .background(Color(0xFF131A26), RoundedCornerShape(14.dp))
                .border(1.dp, Color(0xFF2B3A4F), RoundedCornerShape(14.dp))
                .padding(24.dp)
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape) {
                        if (event.type == KeyEventType.KeyUp) onDismiss()
                        true
                    } else false
                }
                .testTag("plugin_updates_dialog"),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(stringResource(R.string.settings_plugin_tab_updates_title), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            PluginUpdateControls(
                isTv = isTv, busy = busy, updateCount = updateCount, message = message,
                onCheck = onCheck, onUpdateAll = onUpdateAll,
                firstButtonFocusRequester = if (isTv) firstButtonFocusRequester else null
            )
        }
        LaunchedEffect(Unit) {
            if (isTv) firstButtonFocusRequester.requestFocus()
        }
    }
}
