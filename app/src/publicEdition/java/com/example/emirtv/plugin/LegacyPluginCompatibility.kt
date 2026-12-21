package com.example.emirtv.plugin

import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.model.Channel
import com.example.emirtv.plugin.model.CloudMediaItem

/** No-op legacy plugin compatibility bridge for public builds. */
internal object LegacyPluginCompatibility {
    fun dedicatedLivePage(provider: CloudStreamPluginAdapter): String? = null

    fun isFormerCatalogId(provider: StreamProvider?, savedId: String): Boolean = false

    fun formerCatalogPrimaryId(savedId: String): String? = null

    fun extraResumeIds(provider: StreamProvider?, providerId: String): List<String> = emptyList()

    fun resumeItem(item: CloudMediaItem): CloudMediaItem = item

    fun legacyProvider(id: String, providers: Collection<StreamProvider>): StreamProvider? = null

    fun samePlaylistProvider(savedId: String?, providerId: String): Boolean = false

    fun legacyFavoriteId(channel: Channel): String? = null

    fun playlist(playlist: PlaylistEntity): PlaylistEntity = playlist
}
