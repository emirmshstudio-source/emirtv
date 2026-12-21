package com.example.emirtv.ui.components

import android.app.UiModeManager
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import coil.size.Precision
import com.example.emirtv.MediaImageCachePolicy
import com.lagradost.cloudstream3.USER_AGENT

@Composable
internal fun rememberMediaImageRequest(
    url: String?,
    headers: Map<String, String>,
    width: Int,
    height: Int,
): ImageRequest {
    val context = LocalContext.current
    val isTv = remember(context) {
        val uiMode = context.getSystemService(UiModeManager::class.java)?.currentModeType
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            uiMode == Configuration.UI_MODE_TYPE_TELEVISION
    }
    return remember(context, isTv, url, headers, width, height) {
        ImageRequest.Builder(context)
            .data(url)
            .size(width, height)
            .precision(Precision.INEXACT)
            .allowRgb565(true)
            .apply {
                if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    addHeader("User-Agent", USER_AGENT)
                }
                headers.forEach { (name, value) -> addHeader(name, value) }
            }
            .crossfade(MediaImageCachePolicy.crossfadeDurationMs(isTv))
            .build()
    }
}
