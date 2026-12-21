package com.example.emirtv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.emirtv.R
import com.example.emirtv.plugin.CloudLiveImportMode
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.ui.viewmodel.CloudLiveImportStatus

@Composable
internal fun CloudLiveImportDialog(
    title: String,
    isTv: Boolean,
    mode: CloudLiveImportMode,
    status: CloudLiveImportStatus,
    onSave: (CloudLiveImportMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = remember { listOf(CloudLiveImportMode.ALL, CloudLiveImportMode.AUTO, CloudLiveImportMode.NONE) }
    val focus = remember { List(4) { FocusRequester() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.width(480.dp).background(Color(0xFF101C2C), RoundedCornerShape(16.dp)).padding(24.dp)
            .testTag("cloud_live_dialog")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.media_live_import_title), color = Color.White, fontSize = 22.sp)
                var closeFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (closeFocused) Color(0xFF1D4ED8) else Color(0xFF15253A))
                        .border(
                            width = if (closeFocused) 2.dp else 1.dp,
                            color = if (closeFocused) EmirFocusBorder else Color(0xFF26354A),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .focusRequester(focus[3])
                        .focusProperties {
                            up = focus[2]
                            down = focus[0]
                            left = FocusRequester.Cancel; right = FocusRequester.Cancel
                        }
                        .onFocusChanged { closeFocused = it.isFocused }
                        .clickable(onClick = onDismiss)
                        .testTag("cloud_live_close"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.media_close),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(title, color = Color(0xFF9FD8F2), fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.media_live_import_description, 20),
                color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.padding(vertical = 16.dp))
            choices.forEachIndexed { index, choice ->
                val label = when (choice) {
                    CloudLiveImportMode.ALL -> stringResource(R.string.media_live_import_mode_all)
                    CloudLiveImportMode.AUTO -> stringResource(R.string.media_live_import_mode_auto, 20)
                    CloudLiveImportMode.NONE -> stringResource(R.string.media_live_import_mode_none)
                }
                ActionSidebarButton(isTv = isTv, text = label,
                    backgroundColor = if (choice == mode) Color(0xFF18506A) else Color(0xFF15253A),
                    textColor = Color.White,
                    iconVector = if (choice == mode) Icons.Default.Check else null,
                    onClick = { if (!status.busy) onSave(choice) },
                    modifier = Modifier.padding(bottom = 10.dp).focusRequester(focus[index])
                        .focusProperties {
                            up = if (index == 0) focus[3] else focus[index - 1]; down = if (index == 2) focus[3] else focus[index + 1]
                            left = FocusRequester.Cancel; right = FocusRequester.Cancel
                        }.testTag("cloud_live_mode_${choice.name}"))
            }
            Text(if (status.busy) stringResource(R.string.media_live_import_busy)
                else status.message ?: stringResource(R.string.media_live_import_manual_hint),
                color = Color.LightGray, fontSize = 14.sp,
                modifier = Modifier.padding(bottom = 16.dp).testTag("cloud_live_import_status"))

        }
        LaunchedEffect(Unit) { focus[choices.indexOf(mode)].requestFocus() }
    }
}
