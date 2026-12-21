package com.example.emirtv.data.repository

import android.content.Context
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.example.emirtv.R
import com.example.emirtv.data.local.ChannelDao
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.data.local.ChannelEntity
import com.example.emirtv.data.local.EpgDao
import com.example.emirtv.data.local.PlaylistDao
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.data.local.toEntity
import com.example.emirtv.data.parser.M3UParser
import com.example.emirtv.data.remote.XtreamCodesClient
import com.example.emirtv.model.Channel
import com.example.emirtv.model.Episode
import com.example.emirtv.model.EpgProgram
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Playlist
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.model.Series
import com.example.emirtv.model.VodCategory
import com.example.emirtv.model.VodDetails
import com.example.emirtv.data.remote.XtreamSeriesInfo
import com.example.emirtv.plugin.PluginManager
import com.example.emirtv.plugin.CloudStreamChannelIdentity
import com.example.emirtv.plugin.CloudStreamPluginAdapter
import com.example.emirtv.plugin.VodStreamProvider
import com.example.emirtv.plugin.StreamProvider
import com.example.emirtv.plugin.LegacyPluginCompatibility
import com.example.emirtv.plugin.model.CloudMediaSearchFailure
import com.example.emirtv.plugin.model.IptvMediaSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import com.example.emirtv.parental.AdultCategory
import com.example.emirtv.parental.IptvAdultAccess
import kotlinx.coroutines.Dispatchers
import com.example.emirtv.data.local.AppDatabase

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChannelRepository(
    private val channelDao: ChannelDao? = null,
    private val epgDao: EpgDao? = null,
    private val playlistDao: PlaylistDao? = null,
    private val appContext: Context? = null,
    private val database: RoomDatabase? = null,
    private val channelFetchGuard: ChannelFetchGuard = ChannelFetchGuard.shared,
    val adultAccess: IptvAdultAccess = IptvAdultAccess(),
) {
    private val commitMutex = Mutex()
    private val adultCatalog = IptvAdultCatalog(playlistDao, adultAccess)
    private val xtreamM3uDiscovery = XtreamM3uDiscovery()

    // Oda (Room) veritabanı olmasa bile sıfır çökme garantisi için bellek-içi reaktif akış
    private val _fallbackChannels = MutableStateFlow<List<Channel>>(emptyList())
    private val _fallbackCategories = MutableStateFlow<List<String>>(emptyList())
    private val m3uDao = (database as? AppDatabase)?.m3uCatalogDao()
    private val m3uImporter = (database as? AppDatabase)?.let { db ->
        M3UCatalogImporter(db, appContext, commitMutex) {
            _fallbackChannels.value = emptyList()
            _fallbackCategories.value = emptyList()
        }
    }

    private suspend fun visibility(catalog: com.example.emirtv.data.local.M3UCatalogEntity) =
        M3UVisibility(adultAccess, requireNotNull(m3uDao).allCategories(catalog.generation).filter(AdultCategory::matches))

    fun m3uSource(): Flow<M3UChannelSource?> = m3uDao?.let { dao ->
        combine(dao.activeCatalog(), adultAccess.visibility) { catalog, _ -> catalog }
            .mapLatest { catalog -> catalog?.let {
                val visible = visibility(it)
                M3UChannelSource(dao, it, dao.categories(it.generation, visible.blocked)
                    .associate { row -> row.category to row.entryCount }, mediaSource(it, visible), visible)
            } }.flowOn(Dispatchers.IO)
    } ?: flowOf(null)

    private fun visibleLegacy(channels: Flow<List<Channel>>): Flow<List<Channel>> =
        (playlistDao?.getActivePlaylist() ?: flowOf(null)).flatMapLatest { active ->
            // Re-query after a source change; never relabel a previous source's cached rows as plugin data.
            combine(channels, adultAccess.visibility) { rows, allowed ->
                val classified = when {
                    active?.type.equals("PLUGIN", true) -> rows.map { it.copy(isIptvAdult = false) }
                    playlistDao == null -> rows // Explicit import methods retain source identity without Room.
                    else -> rows.map { it.copy(isIptvAdult = AdultCategory.matches(it.category)) }
                }
                classified.filter { allowed || !it.isIptvAdult }
            }
        }

    fun getAllChannels(): Flow<List<Channel>> = m3uSource().flatMapLatest { source ->
        if (source == null) visibleLegacy(legacyChannels()) else flow { emit(source.page(null, 0, 200)) }
    }

    fun getCategories(): Flow<List<String>> = m3uSource().flatMapLatest { source ->
        if (source != null) flowOf(source.categoryCounts.keys.toList())
        else if (playlistDao == null) visibleLegacy(legacyChannels()).map { rows -> rows.map { it.category }.distinct() }
        else
            (playlistDao?.getActivePlaylist() ?: flowOf(null)).flatMapLatest { active ->
                combine(legacyCategories(), adultAccess.visibility) { rows, allowed ->
                    rows.filter { allowed || active?.type.equals("PLUGIN", true) || !AdultCategory.matches(it) }
                }
            }
    }

    fun getFavoriteChannels(): Flow<List<Channel>> = m3uSource().flatMapLatest { source ->
        if (source == null) visibleLegacy(legacyFavorites()) else flow {
            val catalog = source.catalog
            val visible = visibility(catalog)
            emit(visible)
        }.flatMapLatest { visible -> requireNotNull(m3uDao).favorites(source.generation, visible.blocked)
            .map { rows -> visible.checkCurrent(); rows.map { it.toChannel() } } }
    }

    private fun ChannelEntity.toChannel() = Channel(
        id = id,
        name = name,
        category = category,
        logoUrl = logoUrl,
        streamUrl = streamUrl,
        userAgent = userAgent,
        referer = referer
    )

    private fun legacyChannels(): Flow<List<Channel>> {
        return if (channelDao != null) {
            try {
                channelDao.getAllChannels().map { entities ->
                    if (entities.isEmpty() && _fallbackChannels.value.isNotEmpty()) {
                        _fallbackChannels.value
                    } else {
                        entities.map { it.toChannel() }
                    }
                }
            } catch (_: Exception) {
                _fallbackChannels.asStateFlow()
            }
        } else {
            _fallbackChannels.asStateFlow()
        }
    }

    private fun legacyCategories(): Flow<List<String>> {
        return if (channelDao != null) {
            try {
                channelDao.getCategories().map { cats ->
                    if (cats.isEmpty() && _fallbackCategories.value.isNotEmpty()) {
                        _fallbackCategories.value
                    } else {
                        cats
                    }
                }
            } catch (_: Exception) {
                _fallbackCategories.asStateFlow()
            }
        } else {
            _fallbackCategories.asStateFlow()
        }
    }

    private fun legacyFavorites(): Flow<List<Channel>> {
        return if (channelDao != null) {
            try {
                channelDao.getFavoriteChannels().map { entities ->
                    entities.map { it.toChannel() }
                }
            } catch (_: Exception) {
                MutableStateFlow(emptyList())
            }
        } else {
            MutableStateFlow(emptyList())
        }
    }

    suspend fun toggleFavorite(channelId: String, isFavorite: Boolean) = commitMutex.withLock {
        m3uDao?.activeCatalog()?.firstOrNull()?.let {
            m3uDao.favorite(it.generation, channelId, isFavorite)
            return@withLock
        }
        if (channelDao != null) {
            try {
                channelDao.updateFavorite(channelId, isFavorite)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun getCachedChannelCount(): Int {
        m3uDao?.activeCatalog()?.firstOrNull()?.let { catalog ->
            return m3uDao.categories(catalog.generation, visibility(catalog).blocked).sumOf { it.entryCount }
        }
        return visibleLegacy(legacyChannels()).firstOrNull()?.size ?: 0
    }

    fun getCurrentProgram(channelId: String): Flow<EpgProgram?> {
        return if (epgDao != null) {
            val now = System.currentTimeMillis()
            epgDao.getCurrentProgram(channelId, now).map { entity ->
                entity?.let {
                    EpgProgram(it.id, it.channelId, it.title, it.description, it.startTime, it.endTime)
                }
            }
        } else {
            MutableStateFlow(null)
        }
    }

    fun getNextProgram(channelId: String): Flow<EpgProgram?> {
        return if (epgDao != null) {
            val now = System.currentTimeMillis()
            epgDao.getNextProgram(channelId, now).map { entity ->
                entity?.let {
                    EpgProgram(it.id, it.channelId, it.title, it.description, it.startTime, it.endTime)
                }
            }
        } else {
            MutableStateFlow(null)
        }
    }

    suspend fun refreshChannelsFromUrl(m3uUrl: String, onProgress: ((String, String?) -> Unit)? = null): Result<Int> {
        return channelResult {
            if (m3uImporter == null) commitChannels(fetchUrlChannels(m3uUrl)) else {
                val active = playlistDao?.getActivePlaylist()?.firstOrNull()
                check(active == null || active.type.equals("M3U", true)) { AppStrings.get(R.string.importer_active_not_m3u) }
                m3uImporter.load(m3uUrl, active, progress = onProgress)
            }
        }
    }

    /**
     * Xtream Codes sunucusundan kategorileri ve canlı yayın kanallarını çeker, Room'a yazar.
     */
    suspend fun refreshChannelsFromXtream(serverUrl: String, username: String, password: String): Result<Int> {
        return channelResult {
            val channels = channelFetchGuard.fetch("xtream:$serverUrl:$username") {
                val categoriesMap = XtreamCodesClient.getLiveCategories(serverUrl, username, password)
                XtreamCodesClient.getLiveStreams(serverUrl, username, password, categoriesMap)
            }
            if (channels.isEmpty()) {
                val diagnosed = com.example.emirtv.player.IptvConnectionDiagnostics
                    .diagnoseXtreamEmptyOrLoadFailure(serverUrl, username, password)
                if (!diagnosed.isNullOrBlank()) error(diagnosed)
            }
            commitChannels(channels.map { it.copy(isIptvAdult = AdultCategory.matches(it.category)) })
        }
    }

    /**
     * Eklenti (Plugin / CloudStream tarzı sağlayıcı) tarafından sağlanan kanalları Room'a yazar.
     */
    suspend fun refreshChannelsFromPlugin(channels: List<Channel>): Result<Int> {
        return channelResult { commitChannels(channels.map { it.copy(isIptvAdult = false) }) }
    }

    suspend fun loadPluginChannels(provider: StreamProvider): List<Channel> =
        channelFetchGuard.fetch("plugin:${provider.id}") { provider.getChannels() }

    fun isPluginFetchInFlight(providerId: String): Boolean {
        val resolvedId = PluginManager.peekProvider(providerId)?.id ?: providerId.trim()
        return channelFetchGuard.isInFlight("plugin:$resolvedId")
    }

    suspend fun loadCloudLiveChannels(
        adapter: com.example.emirtv.plugin.CloudStreamPluginAdapter,
        overrides: Map<String, com.example.emirtv.plugin.CloudLiveImportMode>,
    ): List<Channel> = channelFetchGuard.fetch("plugin:${adapter.id}") { adapter.getChannels(overrides) }

    private suspend fun fetchUrlChannels(url: String): List<Channel> = channelFetchGuard.fetch("m3u:$url") {
        PluginManager.prepareChannelsForPlaylist(url, M3UParser.parseFromUrlBounded(url, appContext, 200).getOrThrow())
            .map { it.copy(isIptvAdult = AdultCategory.matches(it.category)) }
    }

    private suspend fun fetchPlaylistChannels(
        playlist: PlaylistEntity,
        preloaded: List<Channel>?,
        progress: ((String, String?) -> Unit)?,
    ): List<Channel> = when (playlist.type.uppercase()) {
        PlaylistType.PLUGIN.name -> {
            val provider = PluginManager.getProvider(playlist.url.orEmpty())
                ?: error(AppStrings.get(R.string.importer_plugin_provider_not_found_kept))
            progress?.invoke(
                AppStrings.get(R.string.importer_connecting_provider, provider.name),
                AppStrings.get(R.string.importer_fetching_channels_categories),
            )
            preloaded ?: loadPluginChannels(provider)
        }
        PlaylistType.XTREAM.name -> {
            val server = requireNotNull(playlist.serverUrl) { AppStrings.get(R.string.importer_missing_server_url) }
            val user = requireNotNull(playlist.username) { AppStrings.get(R.string.importer_missing_username) }
            val pass = requireNotNull(playlist.password) { AppStrings.get(R.string.importer_missing_password) }
            progress?.invoke(
                AppStrings.get(R.string.importer_connecting_server, playlist.name),
                AppStrings.get(R.string.importer_fetching_categories_live),
            )
            channelFetchGuard.fetch("xtream:$server:$user") {
                val categories = XtreamCodesClient.getLiveCategories(server, user, pass)
                val streams = XtreamCodesClient.getLiveStreams(server, user, pass, categories)
                    .map { it.copy(isIptvAdult = AdultCategory.matches(it.category)) }
                if (streams.isEmpty()) {
                    val diagnosed = com.example.emirtv.player.IptvConnectionDiagnostics
                        .diagnoseXtreamEmptyOrLoadFailure(server, user, pass)
                    if (!diagnosed.isNullOrBlank()) error(diagnosed)
                }
                streams
            }
        }
        PlaylistType.M3U.name -> {
            progress?.invoke(
                AppStrings.get(R.string.importer_downloading_playlist, playlist.name),
                AppStrings.get(R.string.importer_parsing_m3u),
            )
            fetchUrlChannels(requireNotNull(playlist.url) { AppStrings.get(R.string.importer_missing_playlist_url) })
        }
        else -> error(AppStrings.get(R.string.importer_invalid_playlist_type))
    }

    private suspend fun commitChannels(
        channels: List<Channel>,
        playlist: PlaylistEntity? = null,
        insertPlaylist: Boolean = false,
        allowEmpty: Boolean = false,
        expectedActivePlaylistId: String? = null,
        expectedProviderVersion: Int? = null,
    ): Int = commitMutex.withLock {
        currentCoroutineContext().ensureActive()
        if (expectedActivePlaylistId != null) {
            check(playlistDao?.getActivePlaylist()?.firstOrNull()?.id == expectedActivePlaylistId) {
                AppStrings.get(R.string.importer_active_changed_previous_ignored)
            }
        }
        check(allowEmpty || channels.isNotEmpty()) { AppStrings.get(R.string.importer_empty_channel_list) }
        val favorites = channelDao?.getFavoriteChannelIds().orEmpty().toSet()
        val entities = channels.map { channel ->
            ChannelEntity(channel.id, channel.name, channel.category, channel.logoUrl, channel.streamUrl,
                userAgent = channel.userAgent, referer = channel.referer,
                isFavorite = channel.id in favorites || CloudStreamChannelIdentity.legacyId(channel.id) in favorites ||
                    LegacyPluginCompatibility.legacyFavoriteId(channel) in favorites)
        }
        suspend fun write() {
            if (expectedProviderVersion != null) {
                check(PluginManager.getProvidersVersion() == expectedProviderVersion) {
                    AppStrings.get(R.string.importer_plugin_settings_changed)
                }
            }
            channelDao?.replaceChannels(entities)
            val previous = playlist ?: if (channels.firstOrNull()?.let(LegacyPluginCompatibility::legacyFavoriteId) != null)
                playlistDao?.getActivePlaylist()?.firstOrNull() else null
            previous?.let { saved ->
                val migrated = LegacyPluginCompatibility.playlist(saved)
                if (migrated != saved) playlistDao?.updatePlaylist(migrated)
            }
            if (playlist != null) {
                if (insertPlaylist) playlistDao?.insertPlaylist(playlist.copy(isActive = false))
                playlistDao?.setActivePlaylist(playlist.id)
                playlistDao?.updateLastUpdated(playlist.id, System.currentTimeMillis())
            } else {
                val activeId = expectedActivePlaylistId ?: playlistDao?.getActivePlaylist()?.firstOrNull()?.id
                if (activeId != null) {
                    playlistDao?.updateLastUpdated(activeId, System.currentTimeMillis())
                }
            }
        }
        // Channels and the active source change together; failure/cancellation rolls both back.
        if (database != null) database.withTransaction { write() } else write()
        _fallbackChannels.value = channels
        _fallbackCategories.value = channels.map { it.category }.distinct()
        channels.size
    }

    private suspend fun <T> channelResult(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    // --- Çoklu Çalma Listesi (Playlist) Yönetimi ---

    /** Manual category settings must never replace a different active live source. */
    suspend fun applyCloudLiveImport(providerId: String, providerName: String, channels: List<Channel>): Boolean = commitMutex.withLock {
        val active = getActivePlaylist().firstOrNull()
        val isCurrentSource = active == null ||
            (active.type == PlaylistType.PLUGIN.name && active.url.equals(providerId, true))
        if (getPluginPlaylists(providerId).isEmpty()) {
            insertPlaylistRecord(Playlist("cloud_live_${providerId}", providerName, PlaylistType.PLUGIN,
                url = providerId)).getOrThrow()
        }
        if (!isCurrentSource) return@withLock false
        val favorites = channelDao?.getFavoriteChannelIds().orEmpty().toSet()
        val entities = channels.map { channel ->
            ChannelEntity(channel.id, channel.name, channel.category, channel.logoUrl, channel.streamUrl,
                userAgent = channel.userAgent, referer = channel.referer,
                isFavorite = channel.id in favorites || CloudStreamChannelIdentity.legacyId(channel.id) in favorites)
        }
        // Empty is valid when the user disables their last imported category. Room rolls
        // back the delete if insertion fails; do not report a failed write as successful.
        channelDao?.replaceChannels(entities)
        _fallbackChannels.value = channels
        _fallbackCategories.value = channels.map { it.category }.distinct()
        true
    }

    fun getAllPlaylists(): Flow<List<PlaylistEntity>> {
        return playlistDao?.getAllPlaylists() ?: MutableStateFlow(emptyList())
    }

    fun getM3uPlaylistIdsWithoutMedia(): Flow<Set<String>> {
        return m3uDao?.m3uPlaylistIdsWithoutMedia()?.map { it.toSet() } ?: MutableStateFlow(emptySet())
    }

    fun getActivePlaylist(): Flow<PlaylistEntity?> {
        return playlistDao?.getActivePlaylist() ?: MutableStateFlow(null)
    }

    suspend fun getPlaylistCount(): Int {
        return playlistDao?.getPlaylistCount() ?: 0
    }

    suspend fun addPlaylist(
        playlist: Playlist,
        preloadedPluginChannels: List<Channel>? = null,
        onProgress: ((title: String, detail: String?) -> Unit)? = null,
    ): Result<Unit> {
        return channelResult {
            val count = playlistDao?.getPlaylistCount() ?: 0
            val shouldBeActive = playlist.isActive || count == 0

            val prepared = if (playlist.type == PlaylistType.M3U) playlist.copy(url = playlist.url?.let {
                com.example.emirtv.util.normalizeIptvUrl(it, addScheme = false)
            }) else playlist
            val entity = prepared.copy(isActive = shouldBeActive).toEntity()
            if (shouldBeActive) {
                val discovered = xtreamM3uDiscovery.discover(entity, onProgress)
                currentCoroutineContext().ensureActive()
                if (discovered != null) {
                    onProgress?.invoke(
                        AppStrings.get(R.string.importer_saving_xtream),
                        AppStrings.get(R.string.importer_live_channels_ready, discovered.channels.size),
                    )
                    commitChannels(discovered.channels, discovered.playlist, insertPlaylist = true)
                } else if (entity.type.equals("M3U", true) && m3uImporter != null) {
                    m3uImporter.load(requireNotNull(entity.url), entity, true, onProgress)
                } else {
                    val channels = fetchPlaylistChannels(entity, preloadedPluginChannels, onProgress)
                    currentCoroutineContext().ensureActive()
                    onProgress?.invoke(
                        AppStrings.get(R.string.importer_saving_db),
                        AppStrings.get(R.string.importer_writing_channels, channels.size),
                    )
                    commitChannels(channels, entity, insertPlaylist = true)
                }
            } else {
                playlistDao?.insertPlaylist(entity)
            }
            Unit
        }
    }

    /**
     * Hızlı başlangıç demosu için: kanallar zaten arka planda yüklüyse
     * tekrar indirme yapmadan sadece liste kaydını oluşturur.
     */
    suspend fun insertPlaylistRecord(
        playlist: Playlist,
    ): Result<Unit> {
        return try {
            val count = playlistDao?.getPlaylistCount() ?: 0
            val shouldBeActive = playlist.isActive || count == 0

            val entity = playlist.copy(isActive = shouldBeActive).toEntity()
            playlistDao?.insertPlaylist(entity)
            if (shouldBeActive && playlistDao != null) {
                playlistDao.setActivePlaylist(entity.id)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    suspend fun getPlaylistById(id: String): PlaylistEntity? {
        return try {
            playlistDao?.getPlaylistById(id)
        } catch (_: Exception) {
            null
        }
    }

    /** Eklenti kimliğine bağlı çalma listesi kayıtları (kaldırma için). */
    suspend fun getPluginPlaylists(providerId: String): List<PlaylistEntity> {
        return try {
            val all = playlistDao?.getAllPlaylists()?.firstOrNull() ?: emptyList()
            all.filter {
                it.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true) &&
                    (it.url.equals(providerId.trim(), ignoreCase = true) ||
                        LegacyPluginCompatibility.samePlaylistProvider(it.url, providerId.trim()))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Eklentiye ve paketine bağlı tüm sağlayıcı kimliklerini döndürür. */
    internal fun pluginResumeScope(providerId: String): Pair<Set<String>, String?> =
        PluginManager.packageResumeScope(appContext, providerId)

    /** Eklenti dosyasını ve kaydını siler (uygulama bağlamı yoksa false). */
    suspend fun uninstallPluginFiles(providerId: String): Boolean {
        return try {
            val ctx = appContext ?: return true
            PluginManager.uninstallPlugin(ctx, providerId)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deletePlaylist(playlistId: String) = commitMutex.withLock {
        if (database != null) database.withTransaction {
            val catalog = m3uDao?.catalog(playlistId)
            playlistDao?.deletePlaylistById(playlistId)
            m3uDao?.deleteCatalog(playlistId)
            if (catalog != null) m3uDao?.deleteGeneration(catalog.generation)
        } else playlistDao?.deletePlaylistById(playlistId)
        Unit
    }

    suspend fun updatePlaylist(playlist: PlaylistEntity): Result<Unit> {
        return try {
            playlistDao?.updatePlaylist(playlist)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearChannels() = commitMutex.withLock {
        val active = m3uDao?.activeCatalog()?.firstOrNull()
        if (active != null && database != null) database.withTransaction {
            m3uDao?.deleteCatalog(active.playlistId)
            m3uDao?.deleteGeneration(active.generation)
        }
        _fallbackChannels.value = emptyList()
        _fallbackCategories.value = emptyList()
        if (channelDao != null) {
            try {
                channelDao.clearAllChannels()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun setActivePlaylist(
        playlistId: String,
        preloadedPluginChannels: List<Channel>? = null,
        onProgress: ((title: String, detail: String?) -> Unit)? = null,
    ): Result<Int> {
        return channelResult {
            val playlist = playlistDao?.getPlaylistById(playlistId) ?: error(AppStrings.get(R.string.importer_playlist_not_found))
            if (playlist.type.equals("M3U", true) && m3uImporter != null) {
                return@channelResult m3uImporter.load(requireNotNull(playlist.url), playlist, progress = onProgress)
            }
            val channels = fetchPlaylistChannels(playlist, preloadedPluginChannels, onProgress)
            currentCoroutineContext().ensureActive()
            onProgress?.invoke(
                AppStrings.get(R.string.importer_saving_db),
                AppStrings.get(R.string.importer_writing_channels, channels.size),
            )
            commitChannels(channels, playlist)
        }
    }

    /** Empty output is allowed only after the plugin explicitly confirms all sources are off. */
    suspend fun applyPluginSettings(providerId: String, emptyConfirmed: Boolean,
        expectedProviderVersion: Int? = null): Result<Int> = channelResult {
        val active = playlistDao?.getActivePlaylist()?.firstOrNull()
            ?: error(AppStrings.get(R.string.importer_active_plugin_list_not_found))
        check(active.type.equals(PlaylistType.PLUGIN.name, true) && active.url == providerId) {
            AppStrings.get(R.string.importer_plugin_not_active_list)
        }
        val provider = PluginManager.getProvider(providerId) ?: error(AppStrings.get(R.string.importer_plugin_not_found_id, providerId))
        // Confirmed all-off needs no network request. Other empty results remain failures.
        val channels = if (emptyConfirmed) emptyList() else loadPluginChannels(provider)
        commitChannels(channels, allowEmpty = emptyConfirmed, expectedActivePlaylistId = active.id,
            expectedProviderVersion = expectedProviderVersion)
    }

    suspend fun refreshActivePlaylist(fallbackM3uUrl: String, onProgress: ((String, String?) -> Unit)? = null): Result<Int> {
        adultCatalog.invalidate()
        val active = playlistDao?.getActivePlaylist()?.firstOrNull()
        return if (active != null) {
            if (active.type.equals(PlaylistType.XTREAM.name, ignoreCase = true) &&
                active.serverUrl != null && active.username != null && active.password != null
            ) {
                refreshChannelsFromXtream(active.serverUrl, active.username, active.password)
            } else if (active.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true)) {
                val providerId = active.url.orEmpty()
                val provider = PluginManager.getProvider(providerId)
                if (provider != null) {
                    channelResult { commitChannels(loadPluginChannels(provider)) }
                } else {
                    Result.failure(Exception(AppStrings.get(R.string.importer_plugin_provider_not_found_id, providerId)))
                }
            } else if (active.url != null) {
                refreshChannelsFromUrl(active.url, onProgress)
            } else {
                refreshChannelsFromUrl(fallbackM3uUrl, onProgress)
            }
        } else {
            refreshChannelsFromUrl(fallbackM3uUrl, onProgress)
        }
    }

    suspend fun allowsResume(target: com.example.emirtv.model.MediaResumeTarget) = adultCatalog.allows(target)
    suspend fun visibleHistory(entries: List<com.example.emirtv.model.MediaResumeEntry>) =
        entries.filter { adultCatalog.allows(it.target) }

    // --- VOD (FİLM & DİZİ) YÖNETİMİ ---

    private suspend fun mediaSource(catalog: com.example.emirtv.data.local.M3UCatalogEntity): M3UMediaSource =
        mediaSource(catalog, visibility(catalog))

    private suspend fun mediaSource(catalog: com.example.emirtv.data.local.M3UCatalogEntity, visible: M3UVisibility): M3UMediaSource {
        val dao = requireNotNull(m3uDao)
        return M3UMediaSource(dao, catalog,
            dao.movieCategories(catalog.generation, visible.blocked).associate { it.category to it.entryCount },
            dao.seriesCategories(catalog.generation, visible.blocked).associate { it.category to it.entryCount }, visible)
    }

    private suspend fun mediaSource(active: PlaylistEntity): M3UMediaSource? =
        if (active.type.equals("M3U", true)) m3uDao?.catalog(active.id)?.let { mediaSource(it) } else null

    suspend fun getM3UMovie(id: String, playlistId: String): Movie? =
        playlistDao?.getPlaylistById(playlistId)?.let { mediaSource(it)?.movie(id) }

    suspend fun getVodCategories(): List<VodCategory> {
        val active = playlistDao?.getActivePlaylist()?.firstOrNull() ?: return emptyList()
        mediaSource(active)?.let { return it.movieCounts.keys.map { name -> VodCategory(name, name) } }
        if (active.type.equals(PlaylistType.XTREAM.name, ignoreCase = true) &&
            active.serverUrl != null && active.username != null && active.password != null
        ) {
            return adultCatalog.categories(active, false).filter { adultAccess.unlocked || !AdultCategory.matches(it.name) }
        }
        if (active.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true)) {
            val providerId = active.url.orEmpty()
            val vodProvider = PluginManager.getProvider(providerId) as? VodStreamProvider
            return vodProvider?.getVodCategories() ?: emptyList()
        }
        return emptyList()
    }

    suspend fun getMovies(categoryId: String? = null, playlistId: String? = null): List<Movie> {
        val active = if (playlistId != null) playlistDao?.getPlaylistById(playlistId)
            else playlistDao?.getActivePlaylist()?.firstOrNull()
        active ?: return emptyList()
        mediaSource(active)?.let { return it.movies(categoryId, limit = 200) }
        if (active.type.equals(PlaylistType.XTREAM.name, ignoreCase = true) &&
            active.serverUrl != null && active.username != null && active.password != null
        ) {
            return XtreamCodesClient.getVodStreams(active.serverUrl, active.username, active.password, categoryId)
                .map { it.copy(isIptvAdult = adultCatalog.restricted(active, it.categoryId, false)) }
                .filter { adultAccess.unlocked || !it.isIptvAdult }
        }
        if (active.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true)) {
            val providerId = active.url.orEmpty()
            val vodProvider = PluginManager.getProvider(providerId) as? VodStreamProvider
            return vodProvider?.getMovies(categoryId) ?: emptyList()
        }
        return emptyList()
    }

    suspend fun getSeriesCategories(): List<VodCategory> {
        val active = playlistDao?.getActivePlaylist()?.firstOrNull() ?: return emptyList()
        mediaSource(active)?.let { return it.seriesCounts.keys.map { name -> VodCategory(name, name) } }
        if (active.type.equals(PlaylistType.XTREAM.name, ignoreCase = true) &&
            active.serverUrl != null && active.username != null && active.password != null
        ) {
            return adultCatalog.categories(active, true).filter { adultAccess.unlocked || !AdultCategory.matches(it.name) }
        }
        if (active.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true)) {
            val providerId = active.url.orEmpty()
            val vodProvider = PluginManager.getProvider(providerId) as? VodStreamProvider
            return vodProvider?.getSeriesCategories() ?: emptyList()
        }
        return emptyList()
    }

    suspend fun getSeries(categoryId: String? = null): List<Series> {
        val active = playlistDao?.getActivePlaylist()?.firstOrNull() ?: return emptyList()
        mediaSource(active)?.let { return it.series(categoryId, limit = 200) }
        if (active.type.equals(PlaylistType.XTREAM.name, ignoreCase = true) &&
            active.serverUrl != null && active.username != null && active.password != null
        ) {
            val rows = XtreamCodesClient.getSeries(active.serverUrl, active.username, active.password, categoryId)
            adultCatalog.registerSeries(active, rows)
            return rows.map { it.copy(isIptvAdult = adultCatalog.restricted(active, it.categoryId, true)) }
                .filter { adultAccess.unlocked || !it.isIptvAdult }
        }
        if (active.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true)) {
            val providerId = active.url.orEmpty()
            val vodProvider = PluginManager.getProvider(providerId) as? VodStreamProvider
            return vodProvider?.getSeries(categoryId) ?: emptyList()
        }
        return emptyList()
    }

    /** Xtream dizilerinde bölümler ve bilgi kartı tek istekte gelir; diğer kaynaklarda yalnızca bölümler döner. */
    suspend fun getSeriesEpisodesWithDetails(
        seriesId: Int,
        playlistId: String? = null,
        seriesKey: String? = null,
    ): XtreamSeriesInfo {
        val active = if (playlistId != null) playlistDao?.getPlaylistById(playlistId)
            else playlistDao?.getActivePlaylist()?.firstOrNull()
        if (active != null && active.type.equals(PlaylistType.XTREAM.name, ignoreCase = true) &&
            active.serverUrl != null && active.username != null && active.password != null
        ) {
            val restricted = adultCatalog.restrictedSeries(active, seriesId)
            if (restricted && !adultAccess.unlocked) return XtreamSeriesInfo(null, emptyList())
            val info = XtreamCodesClient.getSeriesInfoWithDetails(active.serverUrl, active.username, active.password, seriesId)
            return info.copy(episodes = info.episodes.map { it.copy(isIptvAdult = restricted) }
                .filter { adultAccess.unlocked || !it.isIptvAdult })
        }
        return XtreamSeriesInfo(null, getSeriesEpisodes(seriesId, playlistId = playlistId, seriesKey = seriesKey))
    }

    /** Film bilgi kartı; yalnızca Xtream sağlayıcıları ayrıntı sunar. */
    suspend fun getMovieDetails(movie: Movie): VodDetails? {
        val active = playlistDao?.getActivePlaylist()?.firstOrNull() ?: return null
        if (!active.type.equals(PlaylistType.XTREAM.name, ignoreCase = true) ||
            active.serverUrl == null || active.username == null || active.password == null || movie.streamId <= 0
        ) return null
        return XtreamCodesClient.getVodInfo(active.serverUrl, active.username, active.password, movie.streamId)
    }

    suspend fun getSeriesEpisodes(seriesId: Int, playlistId: String? = null, seriesKey: String? = null): List<Episode> {
        val active = if (playlistId != null) playlistDao?.getPlaylistById(playlistId)
            else playlistDao?.getActivePlaylist()?.firstOrNull()
        active ?: return emptyList()
        mediaSource(active)?.let { return it.episodes(seriesId, seriesKey) }
        if (active.type.equals(PlaylistType.XTREAM.name, ignoreCase = true) &&
            active.serverUrl != null && active.username != null && active.password != null
        ) {
            val restricted = adultCatalog.restrictedSeries(active, seriesId)
            if (restricted && !adultAccess.unlocked) return emptyList()
            return XtreamCodesClient.getSeriesInfo(active.serverUrl, active.username, active.password, seriesId)
                .map { it.copy(isIptvAdult = restricted) }.filter { adultAccess.unlocked || !it.isIptvAdult }
        }
        if (active.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true)) {
            val providerId = active.url.orEmpty()
            val vodProvider = PluginManager.getProvider(providerId) as? VodStreamProvider
            return vodProvider?.getSeriesEpisodes(seriesId) ?: emptyList()
        }
        return emptyList()
    }

    suspend fun searchActivePlaylistMedia(query: String): IptvMediaSearchResult? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext null
        val active = playlistDao?.getActivePlaylist()?.firstOrNull()
        val activeIsCloudPlugin = active != null &&
            active.type.equals(PlaylistType.PLUGIN.name, true) &&
            PluginManager.peekProvider(active.url.orEmpty()) is com.example.emirtv.plugin.CloudStreamCatalogProvider
        val m3u = if (active != null && !activeIsCloudPlugin) mediaSource(active)
            else m3uDao?.activeCatalog()?.firstOrNull()?.let { mediaSource(it) }
        if (m3u != null) {
            val movies = m3u.searchMovies(clean)
            val series = m3u.searchSeries(clean)
            val channels = m3u.searchChannels(clean)
            return@withContext IptvMediaSearchResult(
                sourceId = m3u.catalog.playlistId,
                sourceName = if (!activeIsCloudPlugin && active != null) active.name else AppStrings.get(R.string.importer_iptv_playlist_label),
                movies = movies,
                series = series,
                channels = channels,
            )
        }
        if (active == null || activeIsCloudPlugin) return@withContext null
        val isPlugin = active.type.equals(PlaylistType.PLUGIN.name, ignoreCase = true)
        val allowChannel: (Channel) -> Boolean = { ch ->
            ch.name.contains(clean, ignoreCase = true) &&
                (adultAccess.unlocked || isPlugin || !AdultCategory.matches(ch.category))
        }
        val pattern = sqlLikeSearchPattern(clean)
        val channels = if (channelDao != null) {
            channelDao.searchChannels(pattern, 200).map { it.toChannel() }.filter(allowChannel).take(50)
        } else {
            _fallbackChannels.value.filter(allowChannel).take(50)
        }
        var failed = false
        val (movies, series) = coroutineScope {
            val movieJob = async {
                runCatching { getMovies(null, active.id) }
                    .onFailure { failed = true }
                    .getOrDefault(emptyList())
                    .filter { it.name.contains(clean, ignoreCase = true) }
                    .take(50)
            }
            val seriesJob = async {
                runCatching { getSeries(null) }
                    .onFailure { failed = true }
                    .getOrDefault(emptyList())
                    .filter { it.name.contains(clean, ignoreCase = true) }
                    .take(50)
            }
            movieJob.await() to seriesJob.await()
        }
        IptvMediaSearchResult(
            sourceId = active.id,
            sourceName = active.name,
            movies = movies,
            series = series,
            channels = channels,
            failure = if (failed && movies.isEmpty() && series.isEmpty() && channels.isEmpty()) CloudMediaSearchFailure.FAILED else null,
        )
    }
}
