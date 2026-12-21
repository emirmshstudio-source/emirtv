package com.example.emirtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.platform.LocalWindowInfo

/** The disabled source control cannot retain focus across a loading dialog. */
@Composable
internal fun rememberSourceFocusRecovery(enabled: Boolean, requester: FocusRequester): (FocusState) -> Unit {
    var wasFocused by remember { mutableStateOf(false) }
    var recoveryPending by remember { mutableStateOf(false) }
    // Capture during composition, before applying canFocus=false emits focus loss.
    val focusedBeforeDisable = remember(enabled) { !enabled && wasFocused }
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(enabled, windowInfo.isWindowFocused) {
        if (!enabled) {
            recoveryPending = focusedBeforeDisable
        } else if (recoveryPending && windowInfo.isWindowFocused) {
            // The native dialog must release the window, and the node must be enabled.
            withFrameNanos { }
            if (requester.requestFocus()) recoveryPending = false
        }
    }
    // Disabling the node sends a focus-loss event; retain its pre-disable state.
    // Other controls must keep their focus if the source control was not focused.
    return { state -> if (enabled) wasFocused = state.isFocused }
}
