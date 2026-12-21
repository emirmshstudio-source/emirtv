package com.example.emirtv.ui.screens

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester

/**
 * Restores catalog focus onto the card that opened playback/details and keeps fallback
 * safe if the card was removed by a remote catalog update.
 */
@Composable
internal fun RestoreCatalogCardFocusEffect(
    restoreFocusPending: Boolean,
    targetKey: String?,
    shouldRestoreHere: Boolean,
    isDataLoading: Boolean,
    isModalDialogOpen: Boolean,
    focusRequester: FocusRequester,
    fallbackFocusRequester: FocusRequester? = null,
    scrollBeforeFocus: suspend () -> Unit = {},
    onConsumed: () -> Unit,
) {
    LaunchedEffect(restoreFocusPending, targetKey, shouldRestoreHere, isDataLoading, isModalDialogOpen) {
        if (!restoreFocusPending || isModalDialogOpen) return@LaunchedEffect
        if (shouldRestoreHere) {
            scrollBeforeFocus()
            repeat(12) {
                withFrameNanos { }
                val focused = runCatching { focusRequester.requestFocus() }.getOrDefault(false)
                if (focused) {
                    onConsumed()
                    return@LaunchedEffect
                }
            }
        }
        if (isDataLoading) return@LaunchedEffect
        withFrameNanos { }
        fallbackFocusRequester?.let { runCatching { it.requestFocus() } }
        onConsumed()
    }
}

internal suspend fun requestFocusAfterDialogReturn(
    focusRequester: FocusRequester,
    maxFrames: Int = 15,
): Boolean {
    repeat(maxFrames) {
        withFrameNanos { }
        if (runCatching { focusRequester.requestFocus() }.getOrDefault(false)) {
            return true
        }
    }
    return false
}

internal suspend fun ensureLazyListItemVisible(
    state: LazyListState,
    index: Int,
    anchorOffset: Int = 0,
) {
    if (index < 0) return
    val layout = state.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
    val fullyVisible = item != null &&
        item.offset >= 0 &&
        (item.offset + item.size <= layout.viewportEndOffset || item.offset == 0)
    if (!fullyVisible) state.scrollToItem((index - anchorOffset).coerceAtLeast(0))
}

internal suspend fun ensureLazyGridItemVisible(state: LazyGridState, index: Int) {
    if (index < 0) return
    val layout = state.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
    val fullyVisible = item != null &&
        item.offset.y >= 0 &&
        (item.offset.y + item.size.height <= layout.viewportEndOffset || item.offset.y == 0)
    if (!fullyVisible) state.scrollToItem(index)
}
