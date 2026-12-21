package com.example.emirtv.plugin.model

import com.lagradost.cloudstream3.utils.ExtractorLink
import okhttp3.Interceptor

/** In-memory SDK payload: retain DRM, playlist parts and audio instead of flattening to a URL. */
data class CloudStreamPlayback(val link: ExtractorLink, val interceptor: Interceptor? = null)
