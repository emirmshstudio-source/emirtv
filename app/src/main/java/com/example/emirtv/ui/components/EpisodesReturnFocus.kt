package com.example.emirtv.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.flow.first

/** Restore the remote target after the episode dialog releases its separate window. */
@Composable
internal fun rememberEpisodesReturnFocus(dialogVisible: Boolean, enabled: Boolean): FocusRequester {
    val requester = remember { FocusRequester() }
    val windowInfo = LocalWindowInfo.current
    var restore by remember { mutableStateOf(false) }
    LaunchedEffect(dialogVisible, enabled) {
        if (dialogVisible) restore = true
        else if (restore && enabled) {
            snapshotFlow { windowInfo.isWindowFocused }.first { it }
            requester.requestFocus()
            restore = false
        }
    }
    return requester
}
