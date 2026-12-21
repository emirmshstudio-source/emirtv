package com.example.emirtv.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.request.Disposable
import com.example.emirtv.model.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

@Composable
internal fun ChannelLogoPreloader(
    channels: List<Channel>,
    listState: LazyListState,
) {
    val context = LocalContext.current
    val decodeSizePx = with(LocalDensity.current) { 40.dp.roundToPx() }
    val imageLoader = ChannelLogoImageLoader.get(context)

    LaunchedEffect(channels, listState, imageLoader, decodeSizePx) {
        val activePreloads = HashMap<Int, Disposable>()
        try {
            snapshotFlow {
                val visible = listState.layoutInfo.visibleItemsInfo
                if (visible.isEmpty()) {
                    null
                } else {
                    LogoPreloadWindow(
                        lastVisibleIndex = visible.maxOf { it.index },
                        preloadCount = visible.size.coerceIn(4, 8),
                    )
                }
            }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { window ->
                    val firstPreloadIndex = window.lastVisibleIndex + 1
                    val lastPreloadIndex =
                        (window.lastVisibleIndex + window.preloadCount).coerceAtMost(channels.lastIndex)
                    val wantedIndexes = if (firstPreloadIndex <= lastPreloadIndex) {
                        firstPreloadIndex..lastPreloadIndex
                    } else {
                        IntRange.EMPTY
                    }

                    val staleIndexes = activePreloads.keys.filter { it !in wantedIndexes }
                    staleIndexes.forEach { index -> activePreloads.remove(index)?.dispose() }

                    wantedIndexes.forEach { index ->
                        if (index !in activePreloads) {
                            val logoUrl = channels[index].logoUrl?.takeIf { it.isNotBlank() }
                            if (logoUrl != null) {
                                activePreloads[index] = imageLoader.enqueue(
                                    channelLogoRequest(context, logoUrl, decodeSizePx)
                                )
                            }
                        }
                    }
                }
        } finally {
            activePreloads.values.forEach(Disposable::dispose)
            activePreloads.clear()
        }
    }
}

private data class LogoPreloadWindow(
    val lastVisibleIndex: Int,
    val preloadCount: Int,
)
