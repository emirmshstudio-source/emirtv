package com.example.emirtv.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.emirtv.R
import com.example.emirtv.data.local.AppDatabase
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.data.local.M3UCatalogEntity
import com.example.emirtv.data.local.M3UEntryEntity
import com.example.emirtv.data.local.M3USeriesEntity
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.data.parser.M3UParser
import com.example.emirtv.data.remote.M3UPlaylistClient
import com.example.emirtv.model.Channel
import com.example.emirtv.plugin.PluginManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

internal class M3UCatalogImporter(
    private val database: AppDatabase,
    private val context: Context?,
    private val commitMutex: Mutex,
    private val onPublished: () -> Unit,
) {
    companion object {
        // Includes staging cleanup: a cancelled/old process cannot erase another live import.
        private val importMutex = Mutex()
        const val BATCH_SIZE = 200
    }

    suspend fun load(
        url: String,
        playlist: PlaylistEntity? = null,
        insertPlaylist: Boolean = false,
        progress: ((String, String?) -> Unit)? = null,
    ): Int = withContext(Dispatchers.IO) {
        importMutex.withLock {
            val dao = database.m3uCatalogDao()
            val playlists = database.playlistDao()
            val expectedActive = playlists.getActivePlaylist().firstOrNull()?.id
            val targetId = playlist?.id ?: "__m3u_cache__"
            val generation = UUID.randomUUID().toString()
            var published = false
            try {
                dao.deleteUnpublished()
                var count = 0
                var parsedCount = 0
                var lastProgressAt = System.nanoTime()
                val batch = ArrayList<Channel>(BATCH_SIZE)
                suspend fun flush() {
                    if (batch.isEmpty()) return
                    currentCoroutineContext().ensureActive()
                    val prepared = PluginManager.prepareChannelsForPlaylist(url, batch)
                    check(prepared.size == batch.size) { AppStrings.get(R.string.importer_provider_changed_count) }
                    val entries = prepared.map { M3UEntryEntity.from(it, generation, count++) }
                    dao.insertEntries(entries)
                    dao.insertSeries(entries.filter { it.contentKind == "SERIES" }.distinctBy { it.seriesKey }.map {
                        M3USeriesEntity(generation, requireNotNull(it.seriesKey), it.position + 1,
                            requireNotNull(it.seriesTitle), it.category, it.logoUrl)
                    })
                    batch.clear()
                }
                progress?.invoke(AppStrings.get(R.string.importer_loading_m3u), AppStrings.get(R.string.importer_connecting))
                M3UPlaylistClient.readPlaylist(url, context) { reader ->
                    M3UParser.parse(reader) { channel ->
                        batch.add(channel)
                        parsedCount++
                        val now = System.nanoTime()
                        if (now - lastProgressAt >= 1_000_000_000L) {
                            progress?.invoke(
                                AppStrings.get(R.string.importer_loading_m3u),
                                AppStrings.get(R.string.importer_records_processed, parsedCount),
                            )
                            lastProgressAt = now
                        }
                        if (batch.size == BATCH_SIZE) flush()
                    }
                    flush()
                }.getOrThrow()
                check(count > 0) { AppStrings.get(R.string.importer_empty_channel_list) }
                dao.updateSeasonCounts(generation)
                currentCoroutineContext().ensureActive()
                progress?.invoke(
                    AppStrings.get(R.string.importer_activating_list),
                    AppStrings.get(R.string.importer_records_ready, count),
                )
                commitMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    database.withTransaction {
                        check(playlists.getActivePlaylist().firstOrNull()?.id == expectedActive) {
                            AppStrings.get(R.string.importer_active_list_changed)
                        }
                        if (playlist != null && !insertPlaylist) {
                            val current = playlists.getPlaylistById(playlist.id)
                            check(current != null) { AppStrings.get(R.string.importer_playlist_removed) }
                            check(current.url == playlist.url && current.type == playlist.type) {
                                AppStrings.get(R.string.importer_source_url_changed)
                            }
                        }
                        val old = dao.catalog(targetId)
                        val favorites = old ?: expectedActive?.let { dao.catalog(it) }
                        if (favorites != null) dao.copyFavorites(favorites.generation, generation)
                        else dao.copyLegacyFavorites(generation)
                        dao.publish(M3UCatalogEntity(targetId, generation, count))
                        if (playlist != null) {
                            if (insertPlaylist) playlists.insertPlaylist(playlist.copy(isActive = false))
                            playlists.setActivePlaylist(playlist.id)
                            playlists.updateLastUpdated(playlist.id, System.currentTimeMillis())
                        } else if (expectedActive != null) {
                            playlists.updateLastUpdated(expectedActive, System.currentTimeMillis())
                        }
                        if (old != null) dao.deleteGeneration(old.generation)
                    }
                    published = true
                    onPublished()
                }
                count
            } finally {
                if (!published) withContext(NonCancellable) { dao.deleteGeneration(generation) }
            }
        }
    }
}
