package com.example.emirtv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.ConcatenatingMediaSource2
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.model.CloudStreamPlayback
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkPlayList
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import org.json.JSONArray
import org.json.JSONObject
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.toJavaUuid

/** SDK-specific sources live outside the TV player UI and do not affect ordinary channels. */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalUuidApi::class)
object CloudStreamMediaSourceFactory {
    fun create(
        item: MediaItem,
        playback: CloudStreamPlayback,
        videoFactory: DataSource.Factory,
        auxiliaryFactory: (Map<String, String>, String) -> DataSource.Factory,
        errorPolicy: LoadErrorHandlingPolicy,
    ): MediaSource {
        val link = playback.link
        val factory = DefaultMediaSourceFactory(videoFactory, ExoPlayerConfig.createExtractorsFactory())
            .setLoadErrorHandlingPolicy(errorPolicy)
        if (link is DrmExtractorLink) {
            val uuid = link.uuid.toJavaUuid()
            val callback = if (uuid == C.CLEARKEY_UUID) {
                LocalMediaDrmCallback(clearKeyResponse(link))
            } else {
                require(uuid == C.WIDEVINE_UUID || uuid == C.PLAYREADY_UUID) {
                    AppStrings.get(R.string.plugin_err_unsupported_drm, uuid.toString())
                }
                HttpMediaDrmCallback(link.licenseUrl, videoFactory)
            }
            val manager = DefaultDrmSessionManager.Builder()
                .setPlayClearSamplesWithoutKeys(true).setMultiSession(uuid != C.CLEARKEY_UUID)
                .setKeyRequestParameters(link.keyRequestParameters)
                .setUuidAndExoMediaDrmProvider(uuid, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .build(callback)
            factory.setDrmSessionManagerProvider { manager }
        }
        val mime = when (link.type) {
            ExtractorLinkType.M3U8 -> MimeTypes.APPLICATION_M3U8
            ExtractorLinkType.DASH -> MimeTypes.APPLICATION_MPD
            else -> null
        }
        val video = if (link is ExtractorLinkPlayList) {
            require(link.playlist.isNotEmpty()) { AppStrings.get(R.string.plugin_err_empty_playlist_parts) }
            val concat = ConcatenatingMediaSource2.Builder().setMediaItem(item)
            link.playlist.forEach { part ->
                require(part.durationUs > 0) { AppStrings.get(R.string.plugin_err_missing_part_duration) }
                val partItem = item.buildUpon().setUri(part.url).setMimeType(mime)
                    .setSubtitleConfigurations(emptyList()).build()
                concat.add(ClippingMediaSource.Builder(factory.createMediaSource(partItem))
                    .setStartPositionUs(0).setEndPositionUs(part.durationUs).build(),
                    part.durationUs / 1000)
            }
            concat.build()
        } else {
            factory.createMediaSource(item.buildUpon().setMimeType(mime).build())
        }
        val others = mutableListOf<MediaSource>()
        if (link is ExtractorLinkPlayList) item.localConfiguration?.subtitleConfigurations.orEmpty().forEach { sub ->
            @Suppress("DEPRECATION")
            others += SingleSampleMediaSource.Factory(videoFactory)
                .setLoadErrorHandlingPolicy(errorPolicy).createMediaSource(sub, C.TIME_UNSET)
        }
        link.audioTracks.forEach { audio ->
            others += DefaultMediaSourceFactory(auxiliaryFactory(audio.headers.orEmpty(), audio.url), ExoPlayerConfig.createExtractorsFactory())
                .setLoadErrorHandlingPolicy(errorPolicy).createMediaSource(MediaItem.fromUri(audio.url))
        }
        return if (others.isEmpty()) video else MergingMediaSource(true, true, video, *others.toTypedArray())
    }

    internal fun clearKeyResponse(link: DrmExtractorLink): ByteArray {
        require(!link.key.isNullOrBlank() && !link.kid.isNullOrBlank()) { AppStrings.get(R.string.plugin_err_missing_clearkey) }
        val key = JSONObject().put("kty", link.kty).put("k", link.key).put("kid", link.kid)
        return JSONObject().put("keys", JSONArray().put(key)).put("type", "temporary")
            .toString().toByteArray(Charsets.UTF_8)
    }
}
