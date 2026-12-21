package com.example.emirtv

import android.app.ActivityManager
import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

internal object MediaImageCachePolicy {
    const val LOW_RAM_MEMORY_CACHE_BYTES = 16 * 1024 * 1024
    const val TV_MEMORY_CACHE_BYTES = 24 * 1024 * 1024
    const val DEFAULT_MEMORY_CACHE_BYTES = 32 * 1024 * 1024
    const val MEDIA_DISK_CACHE_BYTES = 80L * 1024L * 1024L
    const val MOBILE_CROSSFADE_MS = 120

    fun memoryCacheBytes(isLowRamDevice: Boolean, isTv: Boolean): Int = when {
        isLowRamDevice -> LOW_RAM_MEMORY_CACHE_BYTES
        isTv -> TV_MEMORY_CACHE_BYTES
        else -> DEFAULT_MEMORY_CACHE_BYTES
    }

    fun crossfadeDurationMs(isTv: Boolean): Int = if (isTv) 0 else MOBILE_CROSSFADE_MS
}

class EmirTvApplication : Application(), ImageLoaderFactory {
    companion object {
        @Volatile
        var appContext: Context? = null
            private set
    }

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
    }

    override fun newImageLoader(): ImageLoader {
        val activityManager = getSystemService(ActivityManager::class.java)
        val uiModeManager = getSystemService(UiModeManager::class.java)
        val isLowRam = activityManager?.isLowRamDevice == true
        val isTv = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val memoryLimitBytes = MediaImageCachePolicy.memoryCacheBytes(isLowRam, isTv)

        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(memoryLimitBytes)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("media_image_cache"))
                    .maxSizeBytes(MediaImageCachePolicy.MEDIA_DISK_CACHE_BYTES)
                    .build()
            }
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .crossfade(MediaImageCachePolicy.crossfadeDurationMs(isTv))
            .build()
    }
}
