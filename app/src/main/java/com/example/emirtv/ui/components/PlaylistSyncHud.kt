package com.example.emirtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.model.PlaylistSyncState
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.ui.theme.EmirTextPrimary
import com.example.emirtv.ui.theme.EmirTextSecondary

/**
 * Source progress with a compact, remote-friendly cancellation action.
 */
@Composable
fun PlaylistSyncHud(
    syncState: PlaylistSyncState,
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
) {
    if (onCancel != null) {
        Dialog(onDismissRequest = onCancel,
            properties = DialogProperties(dismissOnClickOutside = false)) {
            PlaylistSyncCard(syncState, Modifier, onCancel)
        }
    } else {
        PlaylistSyncCard(syncState, modifier, null)
    }
}

@Composable
@OptIn(ExperimentalTvMaterial3Api::class)
private fun PlaylistSyncCard(
    syncState: PlaylistSyncState,
    modifier: Modifier,
    onCancel: (() -> Unit)?,
) {
    val cardShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .testTag("playlist_load_card")
            .onPreviewKeyEvent { event ->
                if (onCancel != null && event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
                    if (event.type == KeyEventType.KeyUp) onCancel()
                    true
                } else false
            }
            .clip(cardShape)
            .background(Color(0xFF101722))
            .border(1.dp, Color(0xFF2B3C54), cardShape)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CircularProgressIndicator(
            color = Color(0xFF90CAF9),
            strokeWidth = 2.dp,
            modifier = Modifier.size(20.dp).testTag("playlist_load_indicator")
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = syncState.title,
                color = EmirTextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!syncState.detail.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = syncState.detail,
                    color = EmirTextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onCancel != null) {
            val cancelFocus = remember { FocusRequester() }
            val cancelShape = RoundedCornerShape(8.dp)
            Button(onClick = onCancel,
                shape = ButtonDefaults.shape(shape = cancelShape),
                colors = ButtonDefaults.colors(
                    containerColor = Color(0xFF1A2A3D),
                    contentColor = EmirTextPrimary,
                    focusedContainerColor = Color(0xFF225681),
                    focusedContentColor = EmirTextPrimary),
                border = ButtonDefaults.border(focusedBorder = Border(
                    border = BorderStroke(1.5.dp, EmirFocusBorder), shape = cancelShape)),
                scale = ButtonDefaults.scale(focusedScale = 1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.width(88.dp).height(36.dp)
                    .focusRequester(cancelFocus)
                    .focusProperties {
                        up = FocusRequester.Cancel; down = FocusRequester.Cancel
                        left = FocusRequester.Cancel; right = FocusRequester.Cancel
                    }.testTag("playlist_load_cancel")) {
                Text(stringResource(R.string.sync_hud_cancel), color = EmirTextPrimary,
                    fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        }
    }
}
