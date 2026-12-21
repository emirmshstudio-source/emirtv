package com.example.emirtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.emirtv.plugin.PluginDataUpdates
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Check on foreground entry (with optional startup deferral), then periodically; cancel polling in the background. */
@Composable
internal fun ObservePluginDataUpdates(
    intervalMs: Long = PluginDataUpdates.INTERVAL_MS,
    initialDelayMs: Long = 0L,
    check: suspend () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestCheck by rememberUpdatedState(check)
    LaunchedEffect(lifecycle, intervalMs, initialDelayMs) {
        var pendingInitialDelay = initialDelayMs
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (pendingInitialDelay > 0L) {
                delay(pendingInitialDelay)
                pendingInitialDelay = 0L
            }
            while (currentCoroutineContext().isActive) {
                latestCheck()
                delay(intervalMs)
            }
        }
    }
}
