package com.example.emirtv.ui.components

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.ImageRequest

private const val LOGO_MEMORY_CACHE_BYTES = 4 * 1024 * 1024
private const val LOGO_DISK_CACHE_BYTES = 32L * 1024L * 1024L

internal object ChannelLogoImageLoader {
    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }
    }

    private fun build(context: Context): ImageLoader = ImageLoader.Builder(context)
        .memoryCache {
            MemoryCache.Builder(context)
                .maxSizeBytes(LOGO_MEMORY_CACHE_BYTES)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("channel_logo_cache"))
                .maxSizeBytes(LOGO_DISK_CACHE_BYTES)
                .build()
        }
        .crossfade(false)
        .build()
}

internal fun channelLogoRequest(
    context: Context,
    logoUrl: String,
    decodeSizePx: Int,
): ImageRequest = ImageRequest.Builder(context)
    .data(logoUrl)
    .size(decodeSizePx, decodeSizePx)
    .crossfade(false)
    .build()
