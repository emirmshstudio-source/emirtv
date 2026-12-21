package com.example.emirtv.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.net.toUri
import com.example.emirtv.R
import com.example.emirtv.data.DemoPlaylistConfig
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.data.local.UserPreferences
import com.example.emirtv.data.repository.ChannelRepository
import com.example.emirtv.data.repository.MediaResumeStore
import com.example.emirtv.data.repository.InMemoryMediaResumeStore
import com.example.emirtv.model.MediaResumeEntry
import com.example.emirtv.model.MediaResumeTarget
import com.example.emirtv.player.MediaResumeResolver
import com.example.emirtv.player.cloudResumeTarget
import com.example.emirtv.player.nextCloudResumeTarget
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.ChannelCategoryIndex
import com.example.emirtv.model.ChannelGuideIndex
import com.example.emirtv.model.InfoBarStyle
import com.example.emirtv.model.StreamDetails
import com.example.emirtv.model.VideoTrackOption
import com.example.emirtv.model.AudioTrackOption
import com.example.emirtv.model.SubtitleTrackOption
import com.example.emirtv.model.SubtitleStyleConfig
import com.example.emirtv.model.SubtitleSize
import com.example.emirtv.model.SubtitleColor
import com.example.emirtv.model.SubtitleBackground
import com.example.emirtv.model.PlaybackSpeedOption
import com.example.emirtv.model.StreamSource
import com.example.emirtv.ui.components.PlayerSettingsTab
import com.example.emirtv.model.markActualQualitySelection
import com.example.emirtv.model.Channel
import com.example.emirtv.model.Episode
import com.example.emirtv.model.EpgProgram
import com.example.emirtv.model.MainSection
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import com.example.emirtv.model.VodCategory
import com.example.emirtv.model.PlaylistSyncState
import com.example.emirtv.model.EMPTY_CHANNEL_GUIDE_INDEX
import com.example.emirtv.model.buildChannelGuideIndex
import com.example.emirtv.player.PlaybackSelectionGate
import com.example.emirtv.plugin.PlaybackChannelResolver
import com.example.emirtv.plugin.CloudMediaCatalog
import com.example.emirtv.plugin.CloudStreamCatalogProvider
import com.example.emirtv.plugin.CloudStreamPluginAdapter
import com.example.emirtv.plugin.PluginManager
import com.example.emirtv.plugin.PluginSettingsBridge
import com.example.emirtv.plugin.PluginDataPoller
import com.example.emirtv.plugin.CloudLiveImportSettings
import com.example.emirtv.plugin.CloudLiveImportMode
import com.example.emirtv.plugin.LegacyPluginCompatibility
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaEpisode
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.plugin.model.CloudMediaRow
import com.example.emirtv.util.TimeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.emirtv.utils.AppUpdater
import com.example.emirtv.utils.UpdateInfo
import kotlin.time.Duration.Companion.milliseconds

class MainViewModel(
    private val repository: ChannelRepository,
    private val preferences: UserPreferences? = null,
    private val playbackChannelResolver: PlaybackChannelResolver = PlaybackChannelResolver(),
    mediaResumeStore: MediaResumeStore = InMemoryMediaResumeStore(),
    private val mediaResumeResolver: MediaResumeResolver = MediaResumeResolver(repository),
    private val sourceTester: com.example.emirtv.player.StreamSourceTester? = null,
    private val sourceScannerProvider: (Channel?) -> com.example.emirtv.plugin.StreamSourceScanner? = {
        com.example.emirtv.plugin.sourceScannerFor(it)
    },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val startupRefreshDelayMs: Long = STARTUP_BACKGROUND_REFRESH_DELAY_MS,
) : ViewModel() {

    companion object {
        const val DEFAULT_PLAYLIST_URL = DemoPlaylistConfig.URL
        const val FALLBACK_PLAYLIST_URL = DemoPlaylistConfig.URL
        const val STARTUP_BACKGROUND_REFRESH_DELAY_MS = 3_500L
        const val AUTO_REFRESH_COOLDOWN_M3U_XTREAM_MS = 30 * 60_000L
        const val AUTO_REFRESH_COOLDOWN_PLUGIN_MS = 30 * 60_000L
    }

    private val lastSuccessfulRefreshMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun recordPlaylistRefreshSuccess(playlistId: String?) {
        if (!playlistId.isNullOrBlank()) {
            lastSuccessfulRefreshMs[playlistId] = clockMs()
        }
    }

    private fun autoRefreshCooldownMs(playlistType: String?): Long =
        if (playlistType.equals(com.example.emirtv.model.PlaylistType.PLUGIN.name, ignoreCase = true)) {
            AUTO_REFRESH_COOLDOWN_PLUGIN_MS
        } else {
            AUTO_REFRESH_COOLDOWN_M3U_XTREAM_MS
        }

    private fun shouldSkipSilentRefresh(
        active: com.example.emirtv.data.local.PlaylistEntity?,
        cachedCount: Int,
    ): Boolean {
        if (active == null || cachedCount <= 0) return false
        val lastSuccess = maxOf(lastSuccessfulRefreshMs[active.id] ?: 0L, active.lastUpdated)
        if (lastSuccess <= 0L) return false
        val elapsed = clockMs() - lastSuccess
        return elapsed in 0L until autoRefreshCooldownMs(active.type)
    }

    // Aktif bölüm: Canlı TV / Film & Dizi
    private val _currentSection = MutableStateFlow(MainSection.LIVE_TV)
    val currentSection: StateFlow<MainSection> = _currentSection.asStateFlow()

    private val _activeMediaExtensionId = MutableStateFlow<String?>(preferences?.lastMediaExtensionId)
    val activeMediaExtensionId: StateFlow<String?> = _activeMediaExtensionId.asStateFlow()
    private val _selectedCloudProviderId = MutableStateFlow<String?>(preferences?.lastMediaExtensionId)

    val adultAccess = repository.adultAccess
    val adultAccessState = adultAccess.state
    val m3uSource = repository.m3uSource().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val channelGuideIndex: StateFlow<ChannelGuideIndex> = repository.getAllChannels()
        .map(::buildChannelGuideIndex)
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = EMPTY_CHANNEL_GUIDE_INDEX,
        )

    val allChannels: StateFlow<List<Channel>> = channelGuideIndex
        .map { index: ChannelGuideIndex -> index.sourceChannels }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val categories: StateFlow<List<String>> = repository.getCategories()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    // --- VOD (FİLMLER) DURUMU ---
    private val _movieCategories = MutableStateFlow<List<VodCategory>>(emptyList())
    val movieCategories: StateFlow<List<VodCategory>> = _movieCategories.asStateFlow()

    private val _movies = MutableStateFlow<List<Movie>>(emptyList())
    val movies: StateFlow<List<Movie>> = _movies.asStateFlow()

    private val _selectedMovieCategory = MutableStateFlow<String?>(null)
    val selectedMovieCategory: StateFlow<String?> = _selectedMovieCategory.asStateFlow()

    // --- DİZİLER DURUMU ---
    private val _seriesCategories = MutableStateFlow<List<VodCategory>>(emptyList())
    val seriesCategories: StateFlow<List<VodCategory>> = _seriesCategories.asStateFlow()

    private val _seriesList = MutableStateFlow<List<Series>>(emptyList())
    val seriesList: StateFlow<List<Series>> = _seriesList.asStateFlow()

    private val _selectedSeriesCategory = MutableStateFlow<String?>(null)
    val selectedSeriesCategory: StateFlow<String?> = _selectedSeriesCategory.asStateFlow()

    private val mediaHomeController = MediaHomeController(viewModelScope)
    val cloudMediaRows = mediaHomeController.rows
    val cloudMediaPreviews = mediaHomeController.previews
    val cloudMediaHomeError = mediaHomeController.error
    val cloudMediaLoadingRows = mediaHomeController.loadingRows
    val cloudMediaRowErrors = mediaHomeController.rowErrors
    val cloudMediaMorePreviews = mediaHomeController.morePreviews

    private val cloudLiveImportController = CloudLiveImportController(viewModelScope, repository)
    val cloudLiveImportModes = CloudLiveImportSettings.modes
    val cloudLiveImportStatus = cloudLiveImportController.status

    fun saveCloudLiveImport(row: CloudMediaRow, mode: CloudLiveImportMode) = cloudLiveImportController.save(row, mode)

    private val mediaResumeController = MediaResumeController(viewModelScope, mediaResumeStore,
        onWriteFailure = { sendFeedback(AppStrings.get(R.string.vm_resume_save_failed)) })
    private val _continueWatching = MutableStateFlow<List<MediaResumeEntry>>(emptyList())
    val continueWatching = _continueWatching.asStateFlow()

    fun requestAdultToggle() {
        if (adultAccess.unlocked) lockAdultContent() else adultAccess.requestToggle()
    }
    fun requestAdultPinChange() = adultAccess.requestChange()
    fun submitAdultPin(pin: String, confirmation: String) {
        viewModelScope.launch { adultAccess.submit(pin, confirmation) }
    }
    fun lockAdultContent() {
        val wasUnlocked = adultAccess.unlocked
        adultAccess.lock()
        if (!wasUnlocked) return
        if (_currentChannel.value?.isIptvAdult == true) stopVodPlayback()
        if (lastLiveChannel?.isIptvAdult == true) lastLiveChannel = null
        if (mediaSearchState.value.iptvResult != null) mediaSearchController.dismissResults()
        if (_selectedSeriesForDialog.value?.isIptvAdult == true) closeSeriesDialog()
        if (_selectedMovieForDialog.value?.isIptvAdult == true) closeMovieDetails()
        _movies.value = _movies.value.filterNot { it.isIptvAdult }
        _seriesList.value = _seriesList.value.filterNot { it.isIptvAdult }
        if (!activePlaylist.value?.type.equals("PLUGIN", true) && selectedCloudProviderId() == null) {
            _movieCategories.value = _movieCategories.value.filterNot { com.example.emirtv.parental.AdultCategory.matches(it.name) }
            _seriesCategories.value = _seriesCategories.value.filterNot { com.example.emirtv.parental.AdultCategory.matches(it.name) }
        }
        _continueWatching.value = _continueWatching.value.filter { it.target.cloudItem != null }
    }
    fun canResumeCurrentPlayback(rendered: Channel?): Boolean {
        val current = _currentChannel.value ?: return false
        return !sourceScanState.value.playbackStopped && rendered?.id == current.id && (!rendered.isIptvAdult || adultAccess.unlocked)
    }


    private val _selectedCloudMediaDetails = MutableStateFlow<CloudMediaDetails?>(null)
    val selectedCloudMediaDetails: StateFlow<CloudMediaDetails?> = _selectedCloudMediaDetails.asStateFlow()

    private val _mediaNavigationState = MutableStateFlow(MediaCatalogNavigationState())
    val mediaNavigationState: StateFlow<MediaCatalogNavigationState> = _mediaNavigationState.asStateFlow()

    private val _cloudDetailsInitialFocus = MutableStateFlow<CloudDetailsFocusTarget?>(null)
    val cloudDetailsInitialFocus: StateFlow<CloudDetailsFocusTarget?> = _cloudDetailsInitialFocus.asStateFlow()

    private val cloudDetailsBackStack = mutableListOf<CloudMediaDetails>()
    private var vodReturnTarget: VodPlaybackReturnTarget? = null
    private var lastLiveChannel: Channel? = null

    private val _cloudMediaLoading = MutableStateFlow(false)
    val cloudMediaLoading: StateFlow<Boolean> = combine(
        mediaHomeController.loading, _cloudMediaLoading
    ) { homeLoading, detailsLoading -> homeLoading || detailsLoading }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _mediaOpeningFeedback = MutableStateFlow<MediaOpeningFeedback?>(null)
    val mediaOpeningFeedback: StateFlow<MediaOpeningFeedback?> = _mediaOpeningFeedback.asStateFlow()
    private var cloudDetailsLoadJob: Job? = null
    private var mediaOpeningFeedbackDismissJob: Job? = null
    internal var cloudMediaDetailsLoader: suspend (CloudMediaItem) -> CloudMediaDetails? = CloudMediaCatalog::loadDetails

    private val mediaSearchController = MediaSearchController(
        coroutineScope = viewModelScope,
        selectedProviderId = ::selectedCloudProviderId,
        searchIptvSource = repository::searchActivePlaylistMedia,
        hasActiveIptvSource = ::hasActiveIptvSearchable,
    )
    val mediaSearchState: StateFlow<MediaSearchUiState> = mediaSearchController.state

    private val _currentSeriesEpisodes = MutableStateFlow<List<Episode>>(emptyList())
    val currentSeriesEpisodes: StateFlow<List<Episode>> = _currentSeriesEpisodes.asStateFlow()

    private val _selectedSeriesForDialog = MutableStateFlow<Series?>(null)
    val selectedSeriesForDialog: StateFlow<Series?> = _selectedSeriesForDialog.asStateFlow()
    private val _selectedSeriesDetails = MutableStateFlow<com.example.emirtv.model.VodDetails?>(null)
    val selectedSeriesDetails: StateFlow<com.example.emirtv.model.VodDetails?> = _selectedSeriesDetails.asStateFlow()
    private val _isSeriesDetailsLoading = MutableStateFlow(false)
    val isSeriesDetailsLoading: StateFlow<Boolean> = _isSeriesDetailsLoading.asStateFlow()
    private var seriesDetailsJob: Job? = null

    // IPTV film bilgi kartı: ayrıntılar yalnızca kart açıldığında istenir.
    private val _selectedMovieForDialog = MutableStateFlow<Movie?>(null)
    val selectedMovieForDialog: StateFlow<Movie?> = _selectedMovieForDialog.asStateFlow()
    private val _selectedMovieDetails = MutableStateFlow<com.example.emirtv.model.VodDetails?>(null)
    val selectedMovieDetails: StateFlow<com.example.emirtv.model.VodDetails?> = _selectedMovieDetails.asStateFlow()
    private val _isMovieDetailsLoading = MutableStateFlow(false)
    val isMovieDetailsLoading: StateFlow<Boolean> = _isMovieDetailsLoading.asStateFlow()
    private var movieDetailsJob: Job? = null

    // Oynatılan Dizi ve Bölüm Bilgileri (Bölümler Butonu & Sonraki Bölüm Kartı İçin)
    private val _currentPlayingSeries = MutableStateFlow<Series?>(null)
    val currentPlayingSeries: StateFlow<Series?> = _currentPlayingSeries.asStateFlow()

    private val _currentPlayingEpisode = MutableStateFlow<Episode?>(null)
    val currentPlayingEpisode: StateFlow<Episode?> = _currentPlayingEpisode.asStateFlow()

    private val _currentPlayingSeriesEpisodes = MutableStateFlow<List<Episode>>(emptyList())
    val currentPlayingSeriesEpisodes: StateFlow<List<Episode>> = _currentPlayingSeriesEpisodes.asStateFlow()

    private val _isNextEpisodePromptDismissed = MutableStateFlow(false)
    val isNextEpisodePromptDismissed: StateFlow<Boolean> = _isNextEpisodePromptDismissed.asStateFlow()

    private val _currentNextResumeTarget = MutableStateFlow<MediaResumeTarget?>(null)
    val currentNextResumeTarget: StateFlow<MediaResumeTarget?> = _currentNextResumeTarget.asStateFlow()

    val nextEpisode: StateFlow<Episode?> = combine(
        _currentPlayingEpisode,
        _currentPlayingSeriesEpisodes,
        _currentNextResumeTarget
    ) { currentEp, episodes, nextCloud ->
        if (currentEp != null && episodes.isNotEmpty()) {
            val idx = episodes.indexOfFirst { it.id == currentEp.id }
                .takeIf { it >= 0 }
                ?: episodes.indexOfFirst { it.seasonNum == currentEp.seasonNum && it.episodeNum == currentEp.episodeNum }
            if (idx in 0 until episodes.size - 1) episodes[idx + 1] else null
        } else if (nextCloud != null && nextCloud.episodeNumber != null) {
            Episode(
                id = nextCloud.key,
                seriesId = (nextCloud.cloudItem?.id ?: "").hashCode(),
                seasonNum = nextCloud.season ?: 1,
                episodeNum = nextCloud.episodeNumber ?: 1,
                title = nextCloud.episodeTitle?.takeIf { it.isNotBlank() }
                    ?: AppStrings.get(R.string.plugin_err_default_episode, nextCloud.episodeNumber ?: 1),
                streamId = (nextCloud.season ?: 1) * 1000 + (nextCloud.episodeNumber ?: 1),
                streamUrl = ""
            )
        } else null
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val playlists = repository.getAllPlaylists()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val mediaExcludedPlaylistIds = repository.getM3uPlaylistIdsWithoutMedia()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val activePlaylist = repository.getActivePlaylist()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    private val _isPlaylistWizardVisible = MutableStateFlow(value = false)
    val isPlaylistWizardVisible: StateFlow<Boolean> = _isPlaylistWizardVisible.asStateFlow()

    private val _playlistWizardInitialTab = MutableStateFlow(0)
    val playlistWizardInitialTab: StateFlow<Int> = _playlistWizardInitialTab.asStateFlow()

    private val _isWelcomeOnboardingVisible = MutableStateFlow(value = false)
    val isWelcomeOnboardingVisible: StateFlow<Boolean> = _isWelcomeOnboardingVisible.asStateFlow()

    // Eklenti kümesi değişim sayacı (eklenti sekmesi listesini tazelemek için).
    private val _pluginTick = MutableStateFlow(0)
    val pluginTick: StateFlow<Int> = _pluginTick.asStateFlow()

    private fun bumpPluginTick() {
        _pluginTick.value = com.example.emirtv.plugin.PluginManager.getProvidersVersion()
    }

    fun onPluginInstalled() {
        bumpPluginTick()
        if (_currentSection.value == MainSection.MEDIA) loadCloudMedia()
    }

    private val pluginDataPoller = PluginDataPoller(PluginManager::dataUpdateSources, apply = { source ->
        val active = repository.getActivePlaylist().firstOrNull()
        val isActiveTarget = active?.type.equals("PLUGIN", true) && active?.url in source.providerIds
        if (isActiveTarget && (playlistLoadController.isRunning || repository.isPluginFetchInFlight(requireNotNull(active?.url)))) {
            // Aynı kaynak için zaten devam eden bir yenileme varsa çakışmadan bir sonraki kontrole bırak
            false
        } else {
            val revision = PluginManager.invalidateDataSource(source)
            if (revision == null) false else {
                playbackChannelResolver.invalidateProviders(source.providerIds)
                bumpPluginTick()
                if (selectedCloudProviderId() in source.providerIds) loadCloudMedia(forceRefresh = true)
                if (isActiveTarget) {
                    repository.applyPluginSettings(requireNotNull(active?.url), false, revision).getOrThrow()
                    recordPlaylistRefreshSuccess(active?.id)
                }
                true
            }
        }
    }, onFailure = { id, error ->
        Log.w("PluginDataUpdates", "$id: ${error.javaClass.simpleName}; previous channels retained")
    })

    suspend fun checkPluginDataUpdates() { pluginDataPoller.check() }

    fun selectInstalledExtension(providerId: String) {
        val preview = PluginManager.peekProvider(providerId)
        if (preview == null) {
            _statusMessage.value = AppStrings.get(R.string.plugin_err_not_found_id, providerId)
            return
        }
        playlistLoadController.launch {
            _isLoading.value = true
            _playlistSyncState.value = PlaylistSyncState(
                AppStrings.get(R.string.vm_extension_preparing, preview.name),
                AppStrings.get(R.string.vm_checking_contents),
            )
            val provider = withContext(Dispatchers.IO) { PluginManager.getProvider(providerId) }
                ?: error(AppStrings.get(R.string.plugin_err_load_failed, preview.name))
            run {
                if (provider is com.example.emirtv.plugin.VodStreamProvider) {
                    val isCurrentMedia = _currentSection.value == MainSection.MEDIA
                    val existing = repository.getPluginPlaylists(provider.id).firstOrNull()
                    val channels = repository.loadPluginChannels(provider)
                    if (isCurrentMedia) {
                        if (existing != null) {
                            repository.setActivePlaylist(existing.id, channels).getOrThrow()
                        } else {
                            repository.addPlaylist(com.example.emirtv.model.Playlist(
                                "pl_${System.currentTimeMillis()}", provider.name,
                                com.example.emirtv.model.PlaylistType.PLUGIN, url = provider.id,
                                isActive = true), channels).getOrThrow()
                        }
                        playlistLoadController.markCommitted()
                        _activeMediaExtensionId.value = provider.id
                        _selectedCloudProviderId.value = null
                        preferences?.lastMediaExtensionId = provider.id
                        mediaSearchController.onSelectedProviderChanged()
                        mediaHomeController.clear()
                        clearVodNavigationAnchors()
                        loadMovieCategories()
                        loadSeriesCategories()
                    } else {
                        if (existing != null) selectPlaylist(existing.id, channels)
                        else addPlaylist(provider.name, com.example.emirtv.model.PlaylistType.PLUGIN,
                            provider.id, preloadedPluginChannels = channels)
                    }
                    return@launch
                }

                val adapter = provider as? CloudStreamPluginAdapter
                if (adapter == null) {
                    val channels = repository.loadPluginChannels(provider)
                    val existing = repository.getPluginPlaylists(provider.id).firstOrNull()
                    if (existing != null) selectPlaylist(existing.id, channels)
                    else addPlaylist(provider.name, com.example.emirtv.model.PlaylistType.PLUGIN,
                        provider.id, preloadedPluginChannels = channels)
                    return@launch
                }
                val isCurrentMedia = _currentSection.value == MainSection.MEDIA
                // Browsing the catalog needs page 1, not a scan of every live-import page.
                val channels = if (isCurrentMedia) emptyList() else repository.loadPluginChannels(adapter)
                val hasMedia = adapter.supportsMediaCatalog
                _playlistSyncState.value = null
                if (isCurrentMedia) {
                    if (hasMedia) {
                        _activeMediaExtensionId.value = adapter.id
                        _selectedCloudProviderId.value = adapter.id
                        preferences?.lastMediaExtensionId = adapter.id
                        mediaSearchController.onSelectedProviderChanged()
                        clearVodNavigationAnchors()
                        loadCloudMedia()
                    } else {
                        _statusMessage.value = AppStrings.get(R.string.vm_extension_no_media, adapter.name)
                        _userFeedbackEvent.tryEmit(_statusMessage.value.orEmpty())
                    }
                } else if (channels.isNotEmpty()) {
                    val existing = repository.getPluginPlaylists(adapter.id).firstOrNull()
                    if (existing != null) selectPlaylist(existing.id, channels)
                    else addPlaylist(adapter.name, com.example.emirtv.model.PlaylistType.PLUGIN,
                        adapter.id, preloadedPluginChannels = channels)
                } else if (hasMedia) {
                    _activeMediaExtensionId.value = adapter.id
                    _selectedCloudProviderId.value = adapter.id
                    preferences?.lastMediaExtensionId = adapter.id
                    mediaSearchController.onSelectedProviderChanged()
                    clearVodNavigationAnchors()
                    setSection(MainSection.MEDIA)
                    loadCloudMedia()
                } else {
                    _statusMessage.value = AppStrings.get(R.string.vm_extension_content_load_failed, adapter.name)
                    _userFeedbackEvent.tryEmit(_statusMessage.value.orEmpty())
                }
            }
        }
    }

    fun selectSourcePlaylist(playlistId: String) {
        val playlist = playlists.value.firstOrNull { it.id == playlistId }
        val provider = playlist?.url?.let(PluginManager::getProvider)
        if (playlist?.type.equals(com.example.emirtv.model.PlaylistType.PLUGIN.name, true) &&
            provider != null) {
            selectInstalledExtension(provider.id)
        } else if (_currentSection.value == MainSection.MEDIA) {
            selectMediaPlaylist(playlistId)
        } else {
            selectPlaylist(playlistId)
        }
    }

    fun selectMediaPlaylist(playlistId: String) {
        playlistLoadController.launch {
            _isLoading.value = true
            _playlistSyncState.value = PlaylistSyncState(
                AppStrings.get(R.string.vm_selecting_media_archive),
                AppStrings.get(R.string.vm_checking_channel_list),
            )
            _statusMessage.value = AppStrings.get(R.string.vm_selecting_media_archive)
            // A media extension does not replace the active IPTV playlist. Returning
            // to its archive only changes the displayed source; it must not import
            // the entire M3U again before the saved movies and series can be shown.
            if (repository.getActivePlaylist().firstOrNull()?.id != playlistId) {
                repository.setActivePlaylist(playlistId).getOrThrow()
            }
            playlistLoadController.markCommitted()
            _selectedCloudProviderId.value = null
            _activeMediaExtensionId.value = null
            preferences?.lastMediaExtensionId = null
            mediaHomeController.clear()
            mediaSearchController.onSelectedProviderChanged()
            clearVodNavigationAnchors()
            movieCategoriesJob?.cancel()
            seriesCategoriesJob?.cancel()
            movieLoadJob?.cancel()
            seriesLoadJob?.cancel()
            _movieCategories.value = emptyList()
            _movies.value = emptyList()
            _selectedMovieCategory.value = null
            _seriesCategories.value = emptyList()
            _seriesList.value = emptyList()
            _selectedSeriesCategory.value = null
            loadMovieCategories()
            loadSeriesCategories()
        }
    }

    private val _currentChannel = MutableStateFlow<Channel?>(null)
    val currentChannel: StateFlow<Channel?> = _currentChannel.asStateFlow()
    val totalChannelCount = combine(m3uSource, allChannels) { source, channels ->
        source?.count ?: channels.size
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val currentChannelNumber = combine(m3uSource, currentChannel, channelGuideIndex) { source, channel, index ->
        if (channel == null) 0
        else if (source != null) withContext(Dispatchers.IO) { source.position(channel.id, channel.category, channel.resolverUrl ?: channel.streamUrl) + 1 }
        else index.channelsFor(channel.category).firstPositionByChannelId[channel.id]?.plus(1) ?: 0
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    private val m3uZapEvents = kotlinx.coroutines.channels.Channel<Pair<String, Boolean>>(32)

    private val playbackSelectionGate = PlaybackSelectionGate()
    private var playbackResolutionJob: Job? = null
    private var sourceSelectionJob: Job? = null
    private var resumeLoadJob: Job? = null
    private var autoRecoveryScanJob: Job? = null
    private var autoRecoveryGeneration = 0L
    private var autoRecoveryScannedChannelId: String? = null
    private var crossPluginRecoveryChannelId: String? = null
    private var liveFallbackRecoveryChannelId: String? = null
    private var autoRecoveryAwaitingSource = false
    private var backgroundSourceScanJob: Job? = null
    private var backgroundSourceScanGeneration = 0L
    private var backgroundSourceScanChannelId: String? = null
    private var iptvSourcesLoadJob: Job? = null
    private var pendingVodStart = false
    private var playbackCatalogOpen = false

    private fun cancelAutoRecoveryScan(resetHistory: Boolean = false) {
        autoRecoveryGeneration++
        autoRecoveryScanJob?.cancel()
        autoRecoveryScanJob = null
        autoRecoveryAwaitingSource = false
        if (resetHistory) {
            autoRecoveryScannedChannelId = null
            crossPluginRecoveryChannelId = null
            liveFallbackRecoveryChannelId = null
        }
    }

    private fun cancelBackgroundSourceScan(resetHistory: Boolean = false) {
        backgroundSourceScanGeneration++
        backgroundSourceScanJob?.cancel()
        backgroundSourceScanJob = null
        if (resetHistory) {
            backgroundSourceScanChannelId = null
        }
    }

    /** Opening the catalogue abandons unfinished playback, but keeps a started film paused. */
    fun onPlaybackCatalogOpened() {
        sourceScanController.dismiss()
        cancelAutoRecoveryScan()
        cancelBackgroundSourceScan()
        playbackCatalogOpen = true
        if (pendingVodStart && isCurrentVod) stopVodPlayback()
        else if (resumeLoadJob?.isActive == true) cancelPlaybackPreparation()
    }

    fun onPlaybackCatalogClosed() { playbackCatalogOpen = false }

    private fun cancelPlaybackPreparation(
        preserveSourceTests: Boolean = false,
        keepSourceDialogOpen: Boolean = false,
        cancelAutoRecovery: Boolean = !preserveSourceTests,
    ) {
        if (preserveSourceTests) sourceScanController.dismiss(keepMessage = keepSourceDialogOpen) else sourceScanController.reset()
        if (cancelAutoRecovery) cancelAutoRecoveryScan(resetHistory = !preserveSourceTests)
        if (!preserveSourceTests) {
            cancelBackgroundSourceScan(resetHistory = true)
            iptvSourcesLoadJob?.cancel()
            iptvSourcesLoadJob = null
        }
        playbackSelectionGate.beginSelection()
        playbackResolutionJob?.cancel()
        playbackResolutionJob = null
        sourceSelectionJob?.cancel()
        sourceSelectionJob = null
        resumeLoadJob?.cancel()
        resumeLoadJob = null
        pendingVodStart = false
        if (!preserveSourceTests) {
            _statusMessage.value = null
        }
        _isResolvingStream.value = false
    }

    fun updateMediaNavigationState(transform: (MediaCatalogNavigationState) -> MediaCatalogNavigationState) {
        _mediaNavigationState.update(transform)
    }

    fun consumeMediaRestoreFocus() {
        _mediaNavigationState.update { state ->
            if (state.restoreFocusPending) state.copy(restoreFocusPending = false) else state
        }
    }

    fun canReturnToLiveTv(): Boolean = isCurrentVod || allChannels.value.isNotEmpty() || m3uSource.value != null

    fun cancelLiveStreamResolution(): Boolean {
        if (isCurrentVod || !_isResolvingStream.value) return false
        cancelPlaybackPreparation()
        return true
    }

    private fun clearVodNavigationAnchors() {
        _mediaNavigationState.value = MediaCatalogNavigationState()
        cloudDetailsBackStack.clear()
        vodReturnTarget = null
        _cloudDetailsInitialFocus.value = null
    }

    private fun stopVodPlayback() {
        vodReturnTarget = null
        releaseVodPlayback()
    }

    private fun releaseVodPlayback() {
        cancelPlaybackPreparation()
        mediaResumeController.begin(0L, null)
        _currentChannel.value = null
        _currentNextResumeTarget.value = null
        _streamDetails.value = null
        _currentPositionMs.value = 0L
        _durationMs.value = 0L
        _isPlaying.value = false
        _statusMessage.value = null
    }
    // Arka plan liste yenileme tek-uçuş (single-flight) takibi: erken basma yarışını engeller.
    private var playlistRefreshJob: Job? = null

    // OSD Kanal Bilgi Barı Görünürlüğü
    private val _isOsdVisible = MutableStateFlow(false)
    val isOsdVisible: StateFlow<Boolean> = _isOsdVisible.asStateFlow()

    // En-Boy Oranı Durumu (Aspect Ratio Mode) - Genel Kalıcı Oynatıcı Ayarı
    private val _aspectRatioMode = MutableStateFlow(preferences?.aspectRatioMode ?: AspectRatioMode.FIT)
    val aspectRatioMode: StateFlow<AspectRatioMode> = _aspectRatioMode.asStateFlow()

    // Canlı Akış Detayları (Çözünürlük, FPS, Codec, Bitrate)
    private val _streamDetails = MutableStateFlow<StreamDetails?>(null)
    val streamDetails: StateFlow<StreamDetails?> = _streamDetails.asStateFlow()

    fun toggleAspectRatio() {
        val nextMode = _aspectRatioMode.value.next()
        _aspectRatioMode.value = nextMode
        preferences?.aspectRatioMode = nextMode
    }

    fun setAspectRatioMode(mode: AspectRatioMode) {
        _aspectRatioMode.value = mode
        preferences?.aspectRatioMode = mode
    }

    // Kanal Bilgi Çubuğu Görünüm Stili (Sade / Detaylı)
    private val _infoBarStyle = MutableStateFlow(preferences?.infoBarStyle ?: InfoBarStyle.COMPACT)
    val infoBarStyle: StateFlow<InfoBarStyle> = _infoBarStyle.asStateFlow()

    fun toggleInfoBarStyle() {
        val nextStyle = if (_infoBarStyle.value == InfoBarStyle.COMPACT) {
            InfoBarStyle.MODERN
        } else {
            InfoBarStyle.COMPACT
        }
        _infoBarStyle.value = nextStyle
        preferences?.infoBarStyle = nextStyle
    }

    // İsteğe bağlı: yayın açıldıktan sonra arka planda diğer eklenti kaynaklarını sessizce tara (varsayılan kapalı)
    private val _backgroundSourceScanEnabled = MutableStateFlow(preferences?.backgroundSourceScanEnabled ?: false)
    val backgroundSourceScanEnabled: StateFlow<Boolean> = _backgroundSourceScanEnabled.asStateFlow()

    fun toggleBackgroundSourceScan() {
        val next = !_backgroundSourceScanEnabled.value
        _backgroundSourceScanEnabled.value = next
        preferences?.backgroundSourceScanEnabled = next
        if (!next) {
            cancelBackgroundSourceScan()
        }
    }

    // Telefonda varsayılan olarak yatay açılır; kullanıcı isterse ayarlardan dikey kullanımı açabilir
    private val _phonePortraitAllowed = MutableStateFlow(preferences?.phonePortraitAllowed ?: false)
    val phonePortraitAllowed: StateFlow<Boolean> = _phonePortraitAllowed.asStateFlow()

    fun setPhonePortraitAllowed(allowed: Boolean) {
        if (_phonePortraitAllowed.value == allowed) return
        _phonePortraitAllowed.value = allowed
        preferences?.phonePortraitAllowed = allowed
    }

    // Video Kalitesi / Çözünürlük ("p" değeri)
    private val _availableQualityOptions = MutableStateFlow<List<VideoTrackOption>>(listOf(VideoTrackOption.createAuto(true)))
    val availableQualityOptions: StateFlow<List<VideoTrackOption>> = _availableQualityOptions.asStateFlow()

    private val _selectedQualityOption = MutableStateFlow<VideoTrackOption>(VideoTrackOption.createAuto(true))
    val selectedQualityOption: StateFlow<VideoTrackOption> = _selectedQualityOption.asStateFlow()

    private val _isQualityDialogVisible = MutableStateFlow(false)
    val isQualityDialogVisible: StateFlow<Boolean> = _isQualityDialogVisible.asStateFlow()

    private val _playerSettingsInitialTab = MutableStateFlow(PlayerSettingsTab.QUALITY)
    val playerSettingsInitialTab: StateFlow<PlayerSettingsTab> = _playerSettingsInitialTab.asStateFlow()

    private val _qualitySelectionEvent = MutableSharedFlow<VideoTrackOption>(extraBufferCapacity = 1)
    val qualitySelectionEvent: SharedFlow<VideoTrackOption> = _qualitySelectionEvent.asSharedFlow()

    private val sourceScanController = SourceScanController(viewModelScope,
        currentChannel = { _currentChannel.value },
        scannerFor = sourceScannerProvider,
        publishSources = { target, sources ->
            val current = _currentChannel.value
            if (current?.id == target.id && current.playbackSessionId == target.playbackSessionId) {
                _currentChannel.value = current.copy(sources = sources)
            }
        }, tester = sourceTester, onBestSource = { target, best ->
            val current = _currentChannel.value
            if (_isQualityDialogVisible.value && !playbackCatalogOpen && current?.id == target.id &&
                current.playbackSessionId == target.playbackSessionId) {
                selectStreamSource(best, keepDialogOpen = true)
            }
        })
    internal var turkishSourceFinder = com.example.emirtv.plugin.TurkishSourceFinder()
    internal var liveChannelFallbackFinder = com.example.emirtv.plugin.LiveChannelFallbackFinder()
    val sourceScanState = sourceScanController.state
    fun canScanCurrentSources() = sourceScannerProvider(_currentChannel.value) != null
    fun scanAllSources() {
        if (_isQualityDialogVisible.value) {
            cancelBackgroundSourceScan()
            sourceScanController.start()
        }
    }
    fun canFindTurkishSources(channel: Channel? = _currentChannel.value): Boolean {
        if (channel == null) return false
        return turkishSourceFinder.hasEligibleProviders(channel)
    }
    fun findTurkishSources() {
        if (_isQualityDialogVisible.value) {
            cancelBackgroundSourceScan()
            sourceScanController.startTurkishSearch { channel, onSource, onProgress ->
                val existingUrls = channel.sources.mapTo(hashSetOf()) { it.url.trim() }
                if (channel.streamUrl.isNotBlank()) existingUrls.add(channel.streamUrl.trim())
                turkishSourceFinder.find(
                    channel = channel,
                    onSource = onSource,
                    onProgress = onProgress,
                    includeNonTurkishFallback = true,
                    skipTrailers = true,
                    existingUrls = existingUrls,
                    preferDubbedSearch = true,
                )
            }
        }
    }
    private suspend fun loadIndexedIptvSiblingCandidates(channel: Channel): List<Channel> {
        val source = m3uSource.value ?: return emptyList()
        val normalized = com.example.emirtv.plugin.normalizeLiveChannelName(channel.name)
        val patterns = com.example.emirtv.plugin.liveSiblingSqlLikePatterns(normalized)
        if (patterns.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { source.searchLiveChannels(patterns, limit = 200) }.getOrDefault(emptyList())
        }
    }

    /**
     * Canlı IPTV kanalında Kaynak/Ayarlar penceresi açıldığında oynatmayı durdurmadan
     * mevcut IPTV akışını ve tüm listedeki aynı kanalın diğer sürümlerini anında listeler.
     */
    private fun populateIptvSourcesOnDemand() {
        val current = _currentChannel.value ?: return
        if (com.example.emirtv.plugin.sourceScannerFor(current) != null) return
        if (!com.example.emirtv.plugin.isLiveChannelCandidate(current)) {
            val isIptvVod = current.category == "Filmler" || current.category == "Diziler"
            if (isIptvVod && current.sources.isEmpty() && current.streamUrl.isNotBlank()) {
                val playlistLabel = activePlaylist.value?.name?.takeIf { it.isNotBlank() } ?: "IPTV"
                val originalIptvSource = StreamSource(
                    id = "iptv_vod_${current.id}",
                    name = AppStrings.get(R.string.vm_current_iptv_stream, playlistLabel),
                    url = current.streamUrl,
                    headers = current.headers,
                    isSelected = true,
                    subtitles = current.subtitles,
                    languageSummary = AppStrings.get(R.string.vm_current_iptv_source),
                )
                _currentChannel.value = current.copy(sources = listOf(originalIptvSource))
            }
            return
        }

        // İlk karede boş ekran görünmemesi için mevcut IPTV akışını anında listeye ekle.
        val immediate = com.example.emirtv.plugin.buildIptvPlaylistSources(current, emptyList())
        if (immediate.isNotEmpty() && immediate != current.sources) {
            _currentChannel.value = current.copy(sources = immediate)
        }

        val targetId = current.id
        val inMemoryCandidates = channelGuideIndex.value.sourceChannels
        val hasIndexedCatalog = m3uSource.value != null
        iptvSourcesLoadJob?.cancel()
        iptvSourcesLoadJob = viewModelScope.launch {
            val siblings = withContext(Dispatchers.IO) {
                val extra = if (hasIndexedCatalog) loadIndexedIptvSiblingCandidates(current) else emptyList()
                val combined = when {
                    extra.isEmpty() -> inMemoryCandidates
                    inMemoryCandidates.isEmpty() -> extra
                    else -> inMemoryCandidates + extra
                }
                com.example.emirtv.plugin.findActivePlaylistSiblings(current, combined, limit = 12)
            }
            val latest = _currentChannel.value ?: return@launch
            if (latest.id != targetId) return@launch
            val merged = com.example.emirtv.plugin.buildIptvPlaylistSources(latest, siblings)
            if (merged != latest.sources) {
                _currentChannel.value = latest.copy(sources = merged)
            }
        }
    }

    fun canDeepScanLiveSources(channel: Channel? = _currentChannel.value): Boolean {
        if (channel == null) return false
        return liveChannelFallbackFinder.hasCandidates(
            current = channel,
            activePlaylistChannels = channelGuideIndex.value.sourceChannels,
            hasIndexedIptvCatalog = (m3uSource.value?.count ?: 0) > 1,
        )
    }
    fun deepScanLiveSources() {
        if (_isQualityDialogVisible.value) {
            cancelBackgroundSourceScan()
            val activeList = channelGuideIndex.value.sourceChannels
            sourceScanController.startLiveDeepScan { channel, onSource, onProgress ->
                liveChannelFallbackFinder.find(
                    current = channel,
                    activePlaylistChannels = activeList,
                    onSource = onSource,
                    scanAllProviders = true,
                    onProgress = onProgress,
                    extraSiblingCandidatesSupplier = ::loadIndexedIptvSiblingCandidates,
                )
            }
        }
    }
    fun canTestCurrentSources() = sourceTester != null && _currentChannel.value?.sources?.isNotEmpty() == true
    fun testCurrentSources() {
        if (_isQualityDialogVisible.value) {
            cancelBackgroundSourceScan()
            sourceScanController.testSources()
        }
    }
    fun stopSourceScan() = sourceScanController.stop()
    fun onSourceScanPlaybackStopped() = sourceScanController.playbackStopped(_currentChannel.value)
    fun onSourceScanBackgrounded() { if (sourceScanState.value.isBusy) sourceScanController.stop() }

    fun openQualityDialog(initialTab: PlayerSettingsTab = PlayerSettingsTab.QUALITY) {
        populateIptvSourcesOnDemand()
        sourceScanController.refreshResults()
        _playerSettingsInitialTab.value = initialTab
        _isQualityDialogVisible.value = true
    }

    fun openSourcesDialog() {
        openQualityDialog(PlayerSettingsTab.SOURCES)
    }

    fun hasSourceSwitchOptions(channel: Channel? = _currentChannel.value): Boolean {
        if (channel == null) return false
        return channel.sources.size > 1 ||
            com.example.emirtv.plugin.sourceScannerFor(channel) != null ||
            canFindTurkishSources(channel) ||
            canDeepScanLiveSources(channel)
    }

    fun retryCurrentChannel(): Boolean {
        val current = _currentChannel.value ?: return false
        if (_isResolvingStream.value) return false
        playbackChannelResolver.invalidate(current)
        val retryStreamUrl = current.resolverUrl?.takeIf { it.isNotBlank() }
            ?: current.streamUrl.takeIf { it.isNotBlank() }
            ?: current.sources.firstOrNull { it.url.isNotBlank() }?.url
            ?: return false
        val preservedPosition = if (isCurrentVod) {
            _currentPositionMs.value.takeIf { it > 0L } ?: current.startPositionMs
        } else 0L
        val resetChannel = current.copy(
            streamUrl = retryStreamUrl,
            resolverRetryCount = 0,
            playbackSessionId = playbackSelectionGate.beginSelection(),
            startPositionMs = preservedPosition,
        )
        playChannel(
            channel = resetChannel,
            showOsd = false,
            startPositionMs = preservedPosition,
        )
        return true
    }

    fun openAudioDialog() {
        openQualityDialog(PlayerSettingsTab.AUDIO)
    }

    fun openSubtitleDialog() {
        openQualityDialog(PlayerSettingsTab.SUBTITLE)
    }

    fun closeQualityDialog() {
        sourceScanController.dismiss()
        _isQualityDialogVisible.value = false
    }

    fun selectQualityOption(option: VideoTrackOption) {
        _selectedQualityOption.value = option.copy(isSelected = false)
        _qualitySelectionEvent.tryEmit(option)
        val details = _streamDetails.value
        _availableQualityOptions.value = markActualQualitySelection(
            options = _availableQualityOptions.value,
            isAutoMode = option.id == VideoTrackOption.AUTO_ID,
            actualWidth = details?.width ?: 0,
            actualHeight = details?.height ?: 0
        )
        closeQualityDialog()
        triggerOsd(4500L)
    }

    fun updateAvailableQualityOptions(options: List<VideoTrackOption>) {
        val normalizedOptions = if (options.none { it.id == VideoTrackOption.AUTO_ID }) {
            listOf(VideoTrackOption.createAuto(false)) + options
        } else options
        val details = _streamDetails.value
        _availableQualityOptions.value = markActualQualitySelection(
            options = normalizedOptions,
            isAutoMode = _selectedQualityOption.value.id == VideoTrackOption.AUTO_ID,
            actualWidth = details?.width ?: 0,
            actualHeight = details?.height ?: 0
        )
    }

    // Ses Parçası / Dili
    private val _availableAudioTracks = MutableStateFlow<List<AudioTrackOption>>(listOf(AudioTrackOption.auto(true)))
    val availableAudioTracks: StateFlow<List<AudioTrackOption>> = _availableAudioTracks.asStateFlow()

    private val _selectedAudioTrack = MutableStateFlow<AudioTrackOption>(AudioTrackOption.auto(true))
    val selectedAudioTrack: StateFlow<AudioTrackOption> = _selectedAudioTrack.asStateFlow()

    private val _audioSelectionEvent = MutableSharedFlow<AudioTrackOption>(extraBufferCapacity = 1)
    val audioSelectionEvent: SharedFlow<AudioTrackOption> = _audioSelectionEvent.asSharedFlow()

    fun selectAudioTrack(option: AudioTrackOption) {
        _selectedAudioTrack.value = option
        _audioSelectionEvent.tryEmit(option)
        _availableAudioTracks.value = _availableAudioTracks.value.map {
            it.copy(isSelected = it.id == option.id)
        }
        closeQualityDialog()
        triggerOsd(4500L)
    }

    fun updateAvailableAudioTracks(options: List<AudioTrackOption>) {
        if (options.isEmpty()) return
        val reportedSelected = options.firstOrNull { it.id != AudioTrackOption.AUTO_ID && it.isSelected }
            ?: options.firstOrNull { it.isSelected }
            ?: options.firstOrNull { it.id == _selectedAudioTrack.value.id }
            ?: options.first()
        _availableAudioTracks.value = options.map {
            it.copy(isSelected = it.id == reportedSelected.id)
        }
    }

    // Altyazı Parçası
    private val _availableSubtitleTracks = MutableStateFlow<List<SubtitleTrackOption>>(listOf(SubtitleTrackOption.off(true)))
    val availableSubtitleTracks: StateFlow<List<SubtitleTrackOption>> = _availableSubtitleTracks.asStateFlow()

    private val _selectedSubtitleTrack = MutableStateFlow<SubtitleTrackOption>(SubtitleTrackOption.off(true))
    val selectedSubtitleTrack: StateFlow<SubtitleTrackOption> = _selectedSubtitleTrack.asStateFlow()

    private val _subtitleSelectionEvent = MutableSharedFlow<SubtitleTrackOption>(extraBufferCapacity = 1)
    val subtitleSelectionEvent: SharedFlow<SubtitleTrackOption> = _subtitleSelectionEvent.asSharedFlow()

    fun selectSubtitleTrack(option: SubtitleTrackOption) {
        _selectedSubtitleTrack.value = option
        _subtitleSelectionEvent.tryEmit(option)
        _availableSubtitleTracks.value = _availableSubtitleTracks.value.map {
            it.copy(isSelected = it.id == option.id)
        }
        closeQualityDialog()
        triggerOsd(4500L)
    }

    fun updateAvailableSubtitleTracks(options: List<SubtitleTrackOption>) {
        if (options.isEmpty()) return
        val reportedSelected = options.firstOrNull { it.id != SubtitleTrackOption.OFF_ID && it.isSelected }
            ?: options.firstOrNull { it.isSelected }
            ?: options.firstOrNull { it.id == _selectedSubtitleTrack.value.id }
            ?: options.first()
        _selectedSubtitleTrack.value = reportedSelected.copy(isSelected = true)
        _availableSubtitleTracks.value = options.map {
            it.copy(isSelected = it.id == reportedSelected.id)
        }
    }

    // Altyazı Görünüm & Senkronizasyon Ayarları
    private val _subtitleStyle = MutableStateFlow(
        SubtitleStyleConfig(
            size = preferences?.subtitleSize ?: SubtitleSize.MEDIUM,
            color = preferences?.subtitleColor ?: SubtitleColor.WHITE,
            background = preferences?.subtitleBackground ?: SubtitleBackground.SHADOW,
            delayMs = preferences?.subtitleDelayMs ?: 0L
        )
    )
    val subtitleStyle: StateFlow<SubtitleStyleConfig> = _subtitleStyle.asStateFlow()

    private val _audioDelayMs = MutableStateFlow(
        (preferences?.audioDelayMs ?: 0L).let { saved ->
            saved.coerceIn(0L, 2000L).also { supported ->
                if (supported != saved) preferences?.audioDelayMs = supported
            }
        }
    )
    val audioDelayMs: StateFlow<Long> = _audioDelayMs.asStateFlow()

    fun setSubtitleSize(size: SubtitleSize) {
        preferences?.subtitleSize = size
        _subtitleStyle.value = _subtitleStyle.value.copy(size = size)
    }

    fun setSubtitleColor(color: SubtitleColor) {
        preferences?.subtitleColor = color
        _subtitleStyle.value = _subtitleStyle.value.copy(color = color)
    }

    fun setSubtitleBackground(bg: SubtitleBackground) {
        preferences?.subtitleBackground = bg
        _subtitleStyle.value = _subtitleStyle.value.copy(background = bg)
    }

    fun adjustSubtitleDelay(deltaMs: Long) {
        val newDelay = (_subtitleStyle.value.delayMs + deltaMs).coerceIn(-5000L, 5000L)
        preferences?.subtitleDelayMs = newDelay
        _subtitleStyle.value = _subtitleStyle.value.copy(delayMs = newDelay)
        val formatted = if (newDelay > 0) "+${newDelay / 1000.0}s" else if (newDelay < 0) "${newDelay / 1000.0}s" else "0.0s"
        sendFeedback(AppStrings.get(R.string.vm_subtitle_sync_status, formatted))
    }

    fun resetSubtitleDelay() {
        preferences?.subtitleDelayMs = 0L
        _subtitleStyle.value = _subtitleStyle.value.copy(delayMs = 0L)
        sendFeedback(AppStrings.get(R.string.vm_subtitle_sync_reset))
    }

    fun adjustAudioDelay(deltaMs: Long) {
        val newDelay = (_audioDelayMs.value + deltaMs).coerceIn(0L, 2000L)
        preferences?.audioDelayMs = newDelay
        _audioDelayMs.value = newDelay
        val formatted = if (newDelay > 0) "+${newDelay}ms" else if (newDelay < 0) "${newDelay}ms" else "0ms"
        sendFeedback(AppStrings.get(R.string.vm_audio_sync_status, formatted))
    }

    fun resetAudioDelay() {
        preferences?.audioDelayMs = 0L
        _audioDelayMs.value = 0L
        sendFeedback(AppStrings.get(R.string.vm_audio_sync_reset))
    }

    // Oynatma Hızı
    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _playbackSpeedEvent = MutableSharedFlow<Float>(extraBufferCapacity = 1)
    val playbackSpeedEvent: SharedFlow<Float> = _playbackSpeedEvent.asSharedFlow()

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        _playbackSpeedEvent.tryEmit(speed)
        closeQualityDialog()
        triggerOsd(4500L)
    }

    // Çoklu Kaynaklar / Sunucular (Mirrors)
    private val attemptedSourceKeys = mutableSetOf<String>()
    private val attemptedSourceEndpoints = mutableSetOf<String>()
    private val attemptedSourceFingerprints = mutableSetOf<String>()
    private var lastFallbackChannelId: String? = null

    private fun sourceEndpoint(url: String): String? =
        com.example.emirtv.plugin.extractStreamEndpoint(url)

    private fun sourceFingerprint(source: StreamSource): String? {
        val normalizedName = source.name.trim().lowercase()
        if (normalizedName.isBlank()) return null
        val endpoint = sourceEndpoint(source.url) ?: return null
        return "$normalizedName|$endpoint"
    }
    fun onSourcePlaybackStarted(rendered: Channel, height: Int = 0) {
        val current = _currentChannel.value ?: return
        if (current.id != rendered.id || current.streamUrl != rendered.streamUrl ||
            current.playbackSessionId != rendered.playbackSessionId) return
        playbackChannelResolver.rememberWorkingSource(current)
        sourceScanController.confirmPlayback(rendered, height)
        maybeStartBackgroundSourceScan(current)
    }

    private fun maybeStartBackgroundSourceScan(channel: Channel) {
        if (!_backgroundSourceScanEnabled.value) return
        if (sourceScanState.value.isBusy || sourceScanState.value.playbackStopped) return
        if (autoRecoveryScanJob?.isActive == true || backgroundSourceScanJob?.isActive == true) return
        if (backgroundSourceScanChannelId == channel.id || autoRecoveryScannedChannelId == channel.id) return
        val scanner = sourceScannerProvider(channel) ?: return

        backgroundSourceScanChannelId = channel.id
        val generation = ++backgroundSourceScanGeneration
        backgroundSourceScanJob = viewModelScope.launch {
            var completedNormally = false
            try {
                // Hızlı kanal geçişlerinde boşa çalışmaması ve açılış akıcılığını koruması için 2 sn bekle.
                delay(2_000L)
                if (generation != backgroundSourceScanGeneration ||
                    !_backgroundSourceScanEnabled.value ||
                    sourceScanState.value.isBusy ||
                    sourceScanState.value.playbackStopped ||
                    autoRecoveryScanJob?.isActive == true ||
                    _currentChannel.value?.id != channel.id
                ) {
                    return@launch
                }

                val finished = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                    kotlinx.coroutines.coroutineScope {
                        val queue = kotlinx.coroutines.channels.Channel<StreamSource>(
                            kotlinx.coroutines.channels.Channel.UNLIMITED
                        )
                        val reader = launch {
                            for (incoming in queue) {
                                if (generation != backgroundSourceScanGeneration ||
                                    !_backgroundSourceScanEnabled.value ||
                                    _currentChannel.value?.id != channel.id
                                ) {
                                    return@launch
                                }
                                val trimmedUrl = incoming.url.trim()
                                if (trimmedUrl.isBlank()) continue
                                val latest = _currentChannel.value ?: return@launch
                                if (latest.id != channel.id) return@launch
                                if (latest.sources.any { it.id == incoming.id || it.url.trim() == trimmedUrl }) continue
                                val updated = latest.copy(
                                    sources = latest.sources + incoming.copy(isSelected = false)
                                )
                                _currentChannel.value = updated
                                playbackChannelResolver.rememberWorkingSource(updated)
                            }
                        }
                        try {
                            scanner.scanSources(channel) { queue.trySend(it) }
                        } finally {
                            queue.close()
                        }
                        reader.join()
                    }
                    true
                }
                completedNormally = finished == true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.d("MainViewModel", "Arka plan yedek kaynak taraması sonlandı: ${error.message}")
            } finally {
                if (generation == backgroundSourceScanGeneration) {
                    backgroundSourceScanJob = null
                    if (completedNormally) {
                        autoRecoveryScannedChannelId = channel.id
                    }
                }
            }
        }
    }

    fun selectStreamSource(
        source: StreamSource,
        isUserInitiated: Boolean = true,
        keepDialogOpen: Boolean = false,
        cancelAutoRecovery: Boolean = isUserInitiated,
    ) {
        val current = _currentChannel.value ?: return
        val selectedSource = current.sources.firstOrNull { it.isSelected }
            ?: current.sources.firstOrNull { it.url == current.streamUrl }
        if (isUserInitiated && !_isResolvingStream.value && !sourceScanState.value.playbackStopped &&
            selectedSource?.id == source.id && current.streamUrl == source.url &&
            selectedSource.headers == source.headers && selectedSource.cloudPlayback == source.cloudPlayback) {
            if (!keepDialogOpen) {
                closeQualityDialog()
                triggerOsd(5000L)
            }
            return
        }
        if (isUserInitiated) {
            attemptedSourceKeys.clear()
            attemptedSourceEndpoints.clear()
            attemptedSourceFingerprints.clear()
            autoRecoveryScannedChannelId = null
            crossPluginRecoveryChannelId = null
            liveFallbackRecoveryChannelId = null
            _statusMessage.value = null
            _playbackFailureReason.value = null
        }
        val currentPos = _currentPositionMs.value
        val wasVod = isCurrentVod
        cancelPlaybackPreparation(
            preserveSourceTests = true,
            keepSourceDialogOpen = keepDialogOpen,
            cancelAutoRecovery = cancelAutoRecovery,
        )
        val selection = playbackSelectionGate.beginSelection()
        pendingVodStart = wasVod

        val switchingCrossPlugin = source.id.startsWith("tr_") ||
            selectedSource?.id?.startsWith("tr_") == true ||
            source.id.startsWith("iptv_vod_") ||
            selectedSource?.id?.startsWith("iptv_vod_") == true
        val mergedSubtitles = when {
            switchingCrossPlugin -> source.subtitles
            source.subtitles.isNotEmpty() -> (source.subtitles + current.subtitles).distinctBy { it.url.trim() }
            else -> current.subtitles
        }

        if (!com.example.emirtv.player.torrent.TorrentEngine.isTorrentUrl(source.url)) {
            val updatedSources = current.sources.map {
                it.copy(isSelected = it.id == source.id)
            }
            val updatedChannel = current.copy(
                streamUrl = source.url,
                resolverUrl = current.resolverUrl ?: current.streamUrl.takeIf { it.isNotBlank() && it != source.url },
                extraHeaders = source.headers,
                userAgent = source.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value,
                referer = source.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value,
                cloudPlayback = source.cloudPlayback,
                subtitles = mergedSubtitles,
                sources = updatedSources,
                resolverRetryCount = if (isUserInitiated) 0 else current.resolverRetryCount,
                playbackSessionId = System.currentTimeMillis(),
                startPositionMs = if (isCurrentVod) currentPos else 0L
            )
            _currentChannel.value = updatedChannel
            if (!keepDialogOpen) {
                closeQualityDialog()
                triggerOsd(5000L)
            }
            return
        }

        _isResolvingStream.value = true
        sourceSelectionJob = viewModelScope.launch {
            try {
                val effectiveUrl = try {
                    com.example.emirtv.player.torrent.TorrentEngine.transformToStreamUrl(source.url)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Torrent kaynak dönüştürme hatası: ${e.message}", e)
                    source.url
                }
                currentCoroutineContext().ensureActive()
                if (!playbackSelectionGate.isCurrent(selection)) return@launch
                val updatedSources = current.sources.map {
                    if (it.id == source.id) it.copy(isSelected = true, url = effectiveUrl)
                    else it.copy(isSelected = false)
                }
                val updatedChannel = current.copy(
                    streamUrl = effectiveUrl,
                    resolverUrl = current.resolverUrl ?: current.streamUrl.takeIf { it.isNotBlank() && it != effectiveUrl },
                    extraHeaders = source.headers,
                    userAgent = source.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value,
                    referer = source.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value,
                    cloudPlayback = source.cloudPlayback,
                    subtitles = mergedSubtitles,
                    sources = updatedSources,
                    resolverRetryCount = if (isUserInitiated) 0 else current.resolverRetryCount,
                    playbackSessionId = System.currentTimeMillis(),
                    startPositionMs = if (wasVod) currentPos else 0L
                )
                _currentChannel.value = updatedChannel
                if (!keepDialogOpen) {
                    closeQualityDialog()
                    triggerOsd(5000L)
                }
            } finally {
                if (playbackSelectionGate.isCurrent(selection)) {
                    sourceSelectionJob = null
                    _isResolvingStream.value = false
                }
            }
        }
    }

    fun autoFallbackToNextSource(): Boolean {
        if (sourceScanState.value.playbackStopped) return false
        if (playbackCatalogOpen && isCurrentVod) return false
        val current = _currentChannel.value ?: return false
        if (autoRecoveryScanJob?.isActive == true && autoRecoveryAwaitingSource) return true

        val sources = current.sources
        if (lastFallbackChannelId != current.id) {
            lastFallbackChannelId = current.id
            attemptedSourceKeys.clear()
            attemptedSourceEndpoints.clear()
            attemptedSourceFingerprints.clear()
        }

        // Doğrudan IPTV kanalında hatırlanan yedek kaynak bozulduysa önbellekten düşür
        if (!current.resolverUrl.isNullOrBlank() && !playbackChannelResolver.requiresResolution(current)) {
            playbackChannelResolver.invalidate(current)
        }

        // Mevcut seçili olan veya streamUrl ile eşleşen kaynağı denenmiş olarak kaydet
        val currentSource = sources.firstOrNull { it.url == current.streamUrl || it.isSelected }
        if (currentSource != null) {
            attemptedSourceKeys.add(currentSource.url.ifBlank { currentSource.id })
            sourceEndpoint(currentSource.url.ifBlank { current.streamUrl })?.let(attemptedSourceEndpoints::add)
            sourceFingerprint(currentSource)?.let(attemptedSourceFingerprints::add)
        } else if (current.streamUrl.isNotBlank()) {
            attemptedSourceKeys.add(current.streamUrl)
            sourceEndpoint(current.streamUrl)?.let(attemptedSourceEndpoints::add)
        }

        val untriedSources = sources.filter {
            val key = it.url.ifBlank { it.id }
            it.allowAutoFallback && key !in attemptedSourceKeys
        }

        fun switchToSource(next: StreamSource): Boolean {
            attemptedSourceKeys.add(next.url.ifBlank { next.id })
            _statusMessage.value = null
            selectStreamSource(
                source = next,
                isUserInitiated = false,
                keepDialogOpen = _isQualityDialogVisible.value,
                cancelAutoRecovery = false,
            )
            sendFeedback(AppStrings.get(R.string.vm_switched_to_source, next.name))
            return true
        }

        // 1. Öncelik: Henüz hata vermemiş farklı bir sunucudaki yedek kaynak
        val freshHostSource = untriedSources.firstOrNull { candidate ->
            val ep = sourceEndpoint(candidate.url)
            ep == null || ep !in attemptedSourceEndpoints
        }
        if (freshHostSource != null) {
            return switchToSource(freshHostSource)
        }

        // Arka plandaki kurtarma taraması hâlâ sürüyorsa hata ekranına düşmeden sıradaki farklı sunucuyu bekle
        if (autoRecoveryScanJob?.isActive == true) {
            val resumePosMs = if (isCurrentVod) _currentPositionMs.value else 0L
            autoRecoveryAwaitingSource = true
            _statusMessage.value = AppStrings.get(R.string.vm_searching_other_sources)
            _isResolvingStream.value = true
            _currentChannel.value = current.copy(
                streamUrl = "",
                resolverUrl = current.resolverUrl ?: current.streamUrl,
                startPositionMs = resumePosMs,
            )
            return true
        }

        // 2. Canlı TV'de elde yalnızca az önce başarısız olmuş aynı sunucunun kopyaları kaldıysa,
        // önce tarama/diğer eklentilerden gerçekten farklı bir sunucu arayıp bulmayı dene.
        val scanner = sourceScannerProvider(current)
        if (!isCurrentVod) {
            if (scanner != null && autoRecoveryScannedChannelId != current.id) {
                startAutoRecoverySourceScan(current, scanner)
                return true
            }
            if (startLiveChannelAutoRecovery(current)) {
                return true
            }
        }

        // 3. Farklı sunucu bulunamadıysa (veya VOD akışındaysak) aynı sunucudaki diğer kaliteleri/kopyaları dene
        val sameHostSource = untriedSources.firstOrNull { candidate ->
            val fp = sourceFingerprint(candidate)
            fp == null || fp !in attemptedSourceFingerprints
        } ?: untriedSources.firstOrNull()
        if (sameHostSource != null) {
            return switchToSource(sameHostSource)
        }

        if (scanner != null && autoRecoveryScannedChannelId != current.id) {
            startAutoRecoverySourceScan(current, scanner)
            return true
        }

        if (startCrossPluginAutoRecovery(current) || startLiveChannelAutoRecovery(current)) {
            return true
        }

        if (sources.size > 1 ||
            autoRecoveryScannedChannelId == current.id ||
            crossPluginRecoveryChannelId == current.id ||
            liveFallbackRecoveryChannelId == current.id
        ) {
            sendFeedback(AppStrings.get(R.string.vm_all_sources_failed))
        }
        return false
    }

    private fun startAutoRecoverySourceScan(
        current: Channel,
        scanner: com.example.emirtv.plugin.StreamSourceScanner,
    ) {
        cancelBackgroundSourceScan(resetHistory = false)
        cancelAutoRecoveryScan(resetHistory = false)
        val generation = ++autoRecoveryGeneration
        autoRecoveryScannedChannelId = current.id
        autoRecoveryAwaitingSource = true
        val resumePosMs = if (isCurrentVod) _currentPositionMs.value else 0L
        val knownIds = current.sources.mapTo(hashSetOf()) { it.id }
        val knownUrls = current.sources.mapTo(hashSetOf()) { it.url.trim() }
        if (current.streamUrl.isNotBlank()) knownUrls.add(current.streamUrl.trim())
        val deferredCandidates = mutableListOf<StreamSource>()

        _statusMessage.value = AppStrings.get(R.string.vm_searching_other_sources)
        _isResolvingStream.value = true
        _currentChannel.value = current.copy(
            streamUrl = "",
            resolverUrl = current.resolverUrl ?: current.streamUrl,
            startPositionMs = resumePosMs,
        )

        fun switchToRecoveredCandidate(candidate: StreamSource) {
            val latest = _currentChannel.value ?: return
            if (latest.id != current.id) return
            val trimmedUrl = candidate.url.trim()
            val merged = latest.sources.toMutableList()
            if (merged.none { it.id == candidate.id || it.url.trim() == trimmedUrl }) {
                merged.add(candidate)
            }
            val key = candidate.url.ifBlank { candidate.id }
            autoRecoveryAwaitingSource = false
            attemptedSourceKeys.add(key)
            _currentChannel.value = latest.copy(
                sources = merged,
                startPositionMs = if (isCurrentVod) _currentPositionMs.value.coerceAtLeast(resumePosMs) else 0L,
            )
            _statusMessage.value = null
            _isResolvingStream.value = false
            selectStreamSource(
                source = candidate,
                isUserInitiated = false,
                keepDialogOpen = _isQualityDialogVisible.value,
                cancelAutoRecovery = false,
            )
            sendFeedback(AppStrings.get(R.string.vm_switched_to_source, candidate.name))
        }

        autoRecoveryScanJob = viewModelScope.launch {
            try {
                kotlinx.coroutines.withTimeoutOrNull(15_000L) {
                    kotlinx.coroutines.coroutineScope {
                        val queue = kotlinx.coroutines.channels.Channel<StreamSource>(
                            kotlinx.coroutines.channels.Channel.UNLIMITED
                        )
                        val reader = launch {
                            for (incoming in queue) {
                                if (generation != autoRecoveryGeneration || _currentChannel.value?.id != current.id) {
                                    return@launch
                                }
                                val trimmedUrl = incoming.url.trim()
                                if (trimmedUrl.isBlank()) continue
                                if (incoming.id in knownIds || !knownUrls.add(trimmedUrl)) continue
                                knownIds.add(incoming.id)
                                val candidate = incoming.copy(isSelected = false)

                                val key = candidate.url.ifBlank { candidate.id }
                                val endpoint = sourceEndpoint(candidate.url)
                                val fingerprint = sourceFingerprint(candidate)
                                val isRepeatedFailedHost =
                                    (endpoint != null && endpoint in attemptedSourceEndpoints) ||
                                        (fingerprint != null && fingerprint in attemptedSourceFingerprints)
                                if (isRepeatedFailedHost) {
                                    // Az önce hata vermiş aynı sunucu farklı isim/kalite/token ile döndüyse sona bırak
                                    deferredCandidates.add(candidate)
                                    continue
                                }

                                if (autoRecoveryAwaitingSource && key !in attemptedSourceKeys) {
                                    switchToRecoveredCandidate(candidate)
                                } else {
                                    val latest = _currentChannel.value
                                    if (latest?.id == current.id) {
                                        val merged = latest.sources.toMutableList()
                                        if (merged.none { it.id == candidate.id || it.url.trim() == trimmedUrl }) {
                                            merged.add(candidate)
                                            _currentChannel.value = latest.copy(sources = merged)
                                        }
                                    }
                                }
                            }
                        }
                        try {
                            scanner.scanSources(current) { queue.trySend(it) }
                        } finally {
                            queue.close()
                        }
                        reader.join()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w("MainViewModel", "Otomatik kaynak kurtarma taraması tamamlanamadı: ${error.message}")
            } finally {
                if (generation == autoRecoveryGeneration) {
                    autoRecoveryScanJob = null
                    if (autoRecoveryAwaitingSource && _currentChannel.value?.id == current.id) {
                        val latestForFallback = _currentChannel.value
                        if (!isCurrentVod &&
                            latestForFallback != null &&
                            latestForFallback.id == current.id &&
                            startLiveChannelAutoRecovery(latestForFallback, deferredCandidates)
                        ) {
                            return@launch
                        }
                        val deferred = deferredCandidates.firstOrNull {
                            val key = it.url.ifBlank { it.id }
                            key !in attemptedSourceKeys
                        } ?: latestForFallback?.sources?.firstOrNull {
                            val key = it.url.ifBlank { it.id }
                            it.allowAutoFallback && key !in attemptedSourceKeys
                        }
                        if (deferred != null) {
                            // Başka yeni sunucu çıkmadıysa taze bağlantı/alternatif kalite ihtimaline karşı bir kez dene
                            switchToRecoveredCandidate(deferred)
                        } else {
                            if (latestForFallback != null &&
                                latestForFallback.id == current.id &&
                                (startCrossPluginAutoRecovery(latestForFallback) || startLiveChannelAutoRecovery(latestForFallback))
                            ) {
                                return@launch
                            }
                            autoRecoveryAwaitingSource = false
                            _statusMessage.value = null
                            _isResolvingStream.value = false
                            sendFeedback(AppStrings.get(R.string.vm_all_sources_failed))
                        }
                    }
                }
            }
        }
    }

    /**
     * Son çare kurtarma: Film/dizi mevcut eklentide hiç açılamazsa diğer yüklü film/dizi eklentilerinden
     * (önce TR Dublaj/TR Altyazı, fragmanları atlayarak) çalışan kaynak bulup otomatik başlatır.
     */
    private fun startCrossPluginAutoRecovery(current: Channel): Boolean {
        val isVod = current.category == "Filmler" ||
            current.category == "Diziler" ||
            current.streamUrl.endsWith(".mp4", ignoreCase = true) ||
            current.streamUrl.endsWith(".mkv", ignoreCase = true)
        if (!isVod) return false
        if (crossPluginRecoveryChannelId == current.id) return false
        if (!turkishSourceFinder.hasEligibleProviders(current)) return false

        cancelBackgroundSourceScan(resetHistory = false)
        cancelAutoRecoveryScan(resetHistory = false)
        val generation = ++autoRecoveryGeneration
        crossPluginRecoveryChannelId = current.id
        autoRecoveryAwaitingSource = true
        val resumePosMs = _currentPositionMs.value.takeIf { it > 0L } ?: current.startPositionMs
        val knownIds = current.sources.mapTo(hashSetOf()) { it.id }
        val knownUrls = current.sources.mapTo(hashSetOf()) { it.url.trim() }
        if (current.streamUrl.isNotBlank()) knownUrls.add(current.streamUrl.trim())

        _statusMessage.value = AppStrings.get(R.string.vm_searching_other_extensions)
        _isResolvingStream.value = true
        _currentChannel.value = current.copy(
            streamUrl = "",
            resolverUrl = current.resolverUrl ?: current.streamUrl,
            startPositionMs = resumePosMs,
        )

        autoRecoveryScanJob = viewModelScope.launch {
            var unverifiedSourceAdded = false
            try {
                kotlinx.coroutines.coroutineScope {
                    // İkinci değer: eşleşme yıl/kimlikle doğrulandı mı. Doğrulanmayanlar sadece listeye eklenir.
                    val queue = kotlinx.coroutines.channels.Channel<Pair<StreamSource, Boolean>>(
                        kotlinx.coroutines.channels.Channel.UNLIMITED
                    )
                    val reader = launch {
                        for ((incoming, isVerifiedMatch) in queue) {
                            if (generation != autoRecoveryGeneration || _currentChannel.value?.id != current.id) {
                                return@launch
                            }
                            val trimmedUrl = incoming.url.trim()
                            if (trimmedUrl.isBlank()) continue
                            if (incoming.id in knownIds || !knownUrls.add(trimmedUrl)) continue
                            knownIds.add(incoming.id)
                            val candidate = incoming.copy(
                                isSelected = false,
                                allowAutoFallback = isVerifiedMatch,
                            )
                            val key = candidate.url.ifBlank { candidate.id }

                            val latest = _currentChannel.value ?: return@launch
                            if (latest.id != current.id) return@launch
                            val filteredExisting = latest.sources.filter {
                                it.id != candidate.id && it.url.trim() != trimmedUrl
                            }
                            val merged = if (isVerifiedMatch) {
                                listOf(candidate) + filteredExisting
                            } else {
                                filteredExisting + candidate
                            }

                            if (isVerifiedMatch && autoRecoveryAwaitingSource && key !in attemptedSourceKeys) {
                                autoRecoveryAwaitingSource = false
                                attemptedSourceKeys.add(key)
                                _currentChannel.value = latest.copy(
                                    sources = merged,
                                    startPositionMs = _currentPositionMs.value.coerceAtLeast(resumePosMs),
                                )
                                _statusMessage.value = null
                                _isResolvingStream.value = false
                                selectStreamSource(
                                    source = candidate,
                                    isUserInitiated = false,
                                    keepDialogOpen = _isQualityDialogVisible.value,
                                    cancelAutoRecovery = false,
                                )
                                sendFeedback(AppStrings.get(R.string.vm_switched_to_source, candidate.name))
                            } else {
                                if (!isVerifiedMatch) unverifiedSourceAdded = true
                                _currentChannel.value = latest.copy(sources = merged)
                            }
                        }
                    }
                    try {
                        turkishSourceFinder.find(
                            channel = current,
                            onSource = { src, _ -> queue.trySend(src to true) },
                            includeNonTurkishFallback = true,
                            skipTrailers = true,
                            minMatchScore = com.example.emirtv.plugin.TurkishSourceFinder.AUTO_RECOVERY_MIN_MATCH_SCORE,
                            requireVerifiedMatch = true,
                            onUnverifiedSource = { src, _ -> queue.trySend(src to false) },
                        )
                    } finally {
                        queue.close()
                    }
                    reader.join()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w("MainViewModel", "Çapraz eklenti kurtarma araması tamamlanamadı: ${error.message}")
            } finally {
                if (generation == autoRecoveryGeneration) {
                    autoRecoveryScanJob = null
                    if (autoRecoveryAwaitingSource && _currentChannel.value?.id == current.id) {
                        autoRecoveryAwaitingSource = false
                        _statusMessage.value = null
                        _isResolvingStream.value = false
                        sendFeedback(
                            if (unverifiedSourceAdded) {
                                AppStrings.get(R.string.vm_unverified_sources_added)
                            } else {
                                AppStrings.get(R.string.vm_no_working_source_other_extensions)
                            }
                        )
                    }
                }
            }
        }
        return true
    }

    /**
     * Son çare Canlı TV kurtarma: Aktif kanal açılmazsa önce aynı listedeki yedek kopyalarına,
     * ardından diğer yüklü Canlı TV eklentilerine (sıkı kanal adı/numara eşleşmesiyle) bakıp otomatik açar.
     */
    private fun startLiveChannelAutoRecovery(
        current: Channel,
        carriedDeferredCandidates: List<StreamSource> = emptyList(),
    ): Boolean {
        if (!com.example.emirtv.plugin.isLiveChannelCandidate(current)) return false
        if (liveFallbackRecoveryChannelId == current.id) return false
        val activeList = channelGuideIndex.value.sourceChannels
        val hasIndexedCatalog = (m3uSource.value?.count ?: 0) > 1
        if (!liveChannelFallbackFinder.hasCandidates(current, activeList, hasIndexedIptvCatalog = hasIndexedCatalog)) return false

        cancelBackgroundSourceScan(resetHistory = false)
        cancelAutoRecoveryScan(resetHistory = false)
        val generation = ++autoRecoveryGeneration
        liveFallbackRecoveryChannelId = current.id
        autoRecoveryAwaitingSource = true
        val knownIds = current.sources.mapTo(hashSetOf()) { it.id }
        val knownUrls = current.sources.mapTo(hashSetOf()) { it.url.trim() }
        if (current.streamUrl.isNotBlank()) knownUrls.add(current.streamUrl.trim())
        val deferredCandidates = carriedDeferredCandidates.toMutableList()
        val deprioritizedEndpoints = attemptedSourceEndpoints.toSet()

        fun switchToLiveCandidate(candidate: StreamSource) {
            val latest = _currentChannel.value ?: return
            if (latest.id != current.id) return
            val trimmedUrl = candidate.url.trim()
            val key = candidate.url.ifBlank { candidate.id }
            val merged = listOf(candidate) + latest.sources.filter {
                it.id != candidate.id && it.url.trim() != trimmedUrl
            }
            autoRecoveryAwaitingSource = false
            attemptedSourceKeys.add(key)
            _currentChannel.value = latest.copy(sources = merged)
            _statusMessage.value = null
            _isResolvingStream.value = false
            selectStreamSource(
                source = candidate,
                isUserInitiated = false,
                keepDialogOpen = _isQualityDialogVisible.value,
                cancelAutoRecovery = false,
            )
            sendFeedback(AppStrings.get(R.string.vm_switched_to_source, candidate.name))
        }

        _statusMessage.value = AppStrings.get(R.string.vm_searching_channel_other_sources, current.name)
        _isResolvingStream.value = true
        _currentChannel.value = current.copy(
            streamUrl = "",
            resolverUrl = current.resolverUrl ?: current.streamUrl,
        )

        autoRecoveryScanJob = viewModelScope.launch {
            try {
                kotlinx.coroutines.coroutineScope {
                    val queue = kotlinx.coroutines.channels.Channel<StreamSource>(
                        kotlinx.coroutines.channels.Channel.UNLIMITED
                    )
                    val reader = launch {
                        for (incoming in queue) {
                            if (generation != autoRecoveryGeneration || _currentChannel.value?.id != current.id) {
                                return@launch
                            }
                            val trimmedUrl = incoming.url.trim()
                            if (trimmedUrl.isBlank()) continue
                            if (incoming.id in knownIds || !knownUrls.add(trimmedUrl)) continue
                            knownIds.add(incoming.id)
                            val candidate = incoming.copy(isSelected = false)
                            val key = candidate.url.ifBlank { candidate.id }
                            val endpoint = sourceEndpoint(candidate.url)
                            val isRepeatedFailedHost = endpoint != null && endpoint in attemptedSourceEndpoints
                            if (isRepeatedFailedHost) {
                                // Aynı sorunlu sunucudan gelen kopyaları farklı sunucular bulunana kadar ertele
                                deferredCandidates.add(candidate)
                                continue
                            }

                            val latest = _currentChannel.value ?: return@launch
                            if (latest.id != current.id) return@launch
                            val merged = listOf(candidate) + latest.sources.filter {
                                it.id != candidate.id && it.url.trim() != trimmedUrl
                            }

                            if (autoRecoveryAwaitingSource && key !in attemptedSourceKeys) {
                                switchToLiveCandidate(candidate)
                            } else {
                                _currentChannel.value = latest.copy(sources = merged)
                            }
                        }
                    }
                    try {
                        liveChannelFallbackFinder.find(
                            current = current,
                            activePlaylistChannels = activeList,
                            onSource = { src -> queue.trySend(src) },
                            extraSiblingCandidatesSupplier = ::loadIndexedIptvSiblingCandidates,
                            deprioritizedEndpoints = deprioritizedEndpoints,
                        )
                    } finally {
                        queue.close()
                    }
                    reader.join()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w("MainViewModel", "Canlı TV yedek kaynak kurtarması tamamlanamadı: ${error.message}")
            } finally {
                if (generation == autoRecoveryGeneration) {
                    autoRecoveryScanJob = null
                    if (autoRecoveryAwaitingSource && _currentChannel.value?.id == current.id) {
                        val latest = _currentChannel.value
                        val fallbackCandidate = deferredCandidates.firstOrNull {
                            val key = it.url.ifBlank { it.id }
                            key !in attemptedSourceKeys
                        } ?: latest?.sources?.firstOrNull {
                            val key = it.url.ifBlank { it.id }
                            it.allowAutoFallback && key !in attemptedSourceKeys
                        }
                        if (fallbackCandidate != null) {
                            switchToLiveCandidate(fallbackCandidate)
                        } else {
                            autoRecoveryAwaitingSource = false
                            val diagnosed = diagnosePlaybackFailure(null, AppStrings.get(R.string.vm_source_link_unresolvable))
                            _playbackFailureReason.value = diagnosed
                            _statusMessage.value = null
                            _isResolvingStream.value = false
                            sendFeedback(
                                diagnosed?.replace('\n', ' ')
                                    ?: AppStrings.get(R.string.vm_no_working_stream_other_sources)
                            )
                        }
                    }
                }
            }
        }
        return true
    }

    // --- VOD (FİLM & DİZİ) OYNATICI VE SARMA DURUMLARI ---
    private val _isPlaying = MutableStateFlow(true)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    val isNextEpisodePromptVisible: StateFlow<Boolean> = combine(
        nextEpisode,
        _currentPositionMs,
        _durationMs,
        _isNextEpisodePromptDismissed
    ) { nextEp, pos, dur, dismissed ->
        if (nextEp == null || dismissed || dur <= 60_000L) {
            false
        } else {
            val remainingMs = dur - pos
            remainingMs in 1L..45_000L
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    // Kullanıcıya yönelik sistem Toast bildirim akışı (Başarı / Hata / Bilgilendirme)
    private val _userFeedbackEvent = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val userFeedbackEvent: SharedFlow<String> = _userFeedbackEvent.asSharedFlow()

    private val _seekEvent = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val seekEvent: SharedFlow<Long> = _seekEvent.asSharedFlow()

    private val _playPauseEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val playPauseEvent: SharedFlow<Unit> = _playPauseEvent.asSharedFlow()

    private val _seekHudMessage = MutableStateFlow<String?>(null)
    val seekHudMessage: StateFlow<String?> = _seekHudMessage.asStateFlow()

    private var seekHudJob: Job? = null

    private var lastSeekTimestamp: Long = 0L

    // Çoklu dokunuş (Multi-Tap) sarma biriktiricisi
    private var seekAccumulationJob: Job? = null
    private val _accumulatedDeltaMsFlow = MutableStateFlow(0L)
    val accumulatedDeltaMsFlow: StateFlow<Long> = _accumulatedDeltaMsFlow.asStateFlow()
    private var seekBasePositionMs: Long = 0L

    val isSeekingActive: Boolean
        get() = seekAccumulationJob?.isActive == true && _accumulatedDeltaMsFlow.value != 0L

    val currentAccumulatedDeltaMs: Long
        get() = _accumulatedDeltaMsFlow.value

    init {
        viewModelScope.launch {
            for ((generation, forward) in m3uZapEvents) {
                val source = m3uSource.value?.takeIf { it.generation == generation } ?: continue
                val current = _currentChannel.value ?: continue
                val next = withContext(Dispatchers.IO) { source.adjacent(current, forward) }
                if (next != null && m3uSource.value?.generation == generation && _currentChannel.value === current) {
                    playChannel(next, showOsd = true)
                }
            }
        }
        // Kanallar yüklendikçe yayın sunucu alan adlarını arka planda Cronet QUIC önbelleğine kaydet
        viewModelScope.launch(Dispatchers.Default) {
            val registeredHosts = HashSet<String>()
            allChannels.collect { channels ->
                for (channel in channels) {
                    val host = try { channel.streamUrl.toUri().host } catch (_: Exception) { null }
                    if (!host.isNullOrBlank() && registeredHosts.add(host)) {
                        com.example.emirtv.player.ExoPlayerConfig.registerQuicHost(host)
                    }
                }
            }
        }
    }

    val isCurrentVod: Boolean
        get() {
            val ch = _currentChannel.value ?: return false
            val cat = ch.category
            val url = ch.streamUrl
            return (cat == "Filmler" || cat == "Diziler") || (
                url.endsWith(".mp4", ignoreCase = true) ||
                url.endsWith(".mkv", ignoreCase = true)
            )
        }

    fun updateStreamDetails(details: StreamDetails?) {
        _streamDetails.value = details
    }

    fun updatePlaybackProgress(positionMs: Long, durationMs: Long, isPlaying: Boolean,
        playbackSessionId: Long? = null) {
        val sessionId = _currentChannel.value?.playbackSessionId
        if (playbackSessionId != null && playbackSessionId != sessionId) return
        if (isPlaying && !_isResolvingStream.value) pendingVodStart = false
        // Kullanıcı aktif olarak çoklu dokunuşla sarıyorsa veya son 1 sn içinde sarma tamamlandıysa
        // ExoPlayer'ın tampon süresinin konumu ezmesini engelle
        if (isSeekingActive || System.currentTimeMillis() - lastSeekTimestamp < 1000L) {
            _durationMs.value = durationMs
            _isPlaying.value = isPlaying
            return
        }
        _currentPositionMs.value = positionMs
        _durationMs.value = durationMs
        _isPlaying.value = isPlaying

        mediaResumeController.update(sessionId ?: 0L, positionMs, durationMs, isPlaying)

        // Geri sarma durumunda sonraki bölüm kartının tekrar çıkabilmesi için sıfırla
        if (_isNextEpisodePromptDismissed.value && durationMs - positionMs > 60_000L) {
            _isNextEpisodePromptDismissed.value = false
        }
    }

    private fun recordSeekResumePosition(targetMs: Long) {
        val sessionId = _currentChannel.value?.playbackSessionId ?: return
        val duration = _durationMs.value
        if (duration >= 30_000L && targetMs >= 0L) {
            mediaResumeController.update(sessionId, targetMs, duration, _isPlaying.value)
        }
    }

    fun flushVodWatchProgress() {
        if (!isCurrentVod) return
        commitSeekNow()
        mediaResumeController.flush()
    }

    fun commitSeekNow() {
        if (isSeekingActive) {
            seekAccumulationJob?.cancel()
            val duration = _durationMs.value
            val maxBound = if (duration > 0L) duration else Long.MAX_VALUE
            val currentDelta = _accumulatedDeltaMsFlow.value
            val target = (seekBasePositionMs + currentDelta).coerceIn(0L, maxBound)
            lastSeekTimestamp = System.currentTimeMillis()
            _currentPositionMs.value = target
            _seekEvent.tryEmit(target)
            _accumulatedDeltaMsFlow.value = 0L
            recordSeekResumePosition(target)
        }
    }

    /**
     * Çoklu Dokunuş (Multi-Tap) sarma biriktiricisi (+10s, +20s, +30s...)
     * 650ms debounce süresi içinde gelen her dokunuş süreyi artırır ve süreyi sıfırlar.
     * Süre dolduğunda ExoPlayer'a tek seferde zıplama (deferred seek) yapılır.
     */
    fun accumulateSeek(stepMs: Long) {
        val duration = _durationMs.value
        val maxBound = if (duration > 0L) duration else Long.MAX_VALUE
        val prevDelta = _accumulatedDeltaMsFlow.value

        val newDelta = if (isSeekingActive) {
            // Kullanıcı zıt yöne bastıysa (örneğin ileri sararken aniden geri bastıysa)
            if ((prevDelta > 0 && stepMs < 0) || (prevDelta < 0 && stepMs > 0)) {
                commitSeekNow()
                seekBasePositionMs = _currentPositionMs.value
                stepMs
            } else {
                prevDelta + stepMs
            }
        } else {
            seekBasePositionMs = _currentPositionMs.value
            stepMs
        }

        _accumulatedDeltaMsFlow.value = newDelta

        val target = (seekBasePositionMs + newDelta).coerceIn(0L, maxBound)
        _currentPositionMs.value = target

        val totalSec = kotlin.math.abs(newDelta) / 1000
        val sign = if (newDelta >= 0) "+${totalSec}s" else "-${totalSec}s"
        val formattedTime = TimeUtils.formatDuration(target)
        showSeekHud("$sign ($formattedTime)")
        triggerOsd(4500L)

        seekAccumulationJob?.cancel()
        seekAccumulationJob = viewModelScope.launch {
            delay(650.milliseconds)
            val finalTarget = (seekBasePositionMs + _accumulatedDeltaMsFlow.value).coerceIn(0L, maxBound)
            lastSeekTimestamp = System.currentTimeMillis()
            _currentPositionMs.value = finalTarget
            _seekEvent.tryEmit(finalTarget)
            _accumulatedDeltaMsFlow.value = 0L
            recordSeekResumePosition(finalTarget)
        }
    }

    fun seekBy(deltaMs: Long) {
        lastSeekTimestamp = System.currentTimeMillis()
        val current = _currentPositionMs.value
        val duration = _durationMs.value
        val maxBound = if (duration > 0L) duration else Long.MAX_VALUE
        val target = (current + deltaMs).coerceIn(0L, maxBound)
        _currentPositionMs.value = target
        _seekEvent.tryEmit(target)
        recordSeekResumePosition(target)

        val sign = if (deltaMs >= 0) "+${deltaMs / 1000}s" else "${deltaMs / 1000}s"
        val formattedTime = TimeUtils.formatDuration(target)
        showSeekHud("$sign ($formattedTime)")
        triggerOsd(4500L)
    }

    fun seekTo(positionMs: Long) {
        commitSeekNow()
        _accumulatedDeltaMsFlow.value = 0L
        lastSeekTimestamp = System.currentTimeMillis()
        val duration = _durationMs.value
        val maxBound = if (duration > 0L) duration else Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, maxBound)
        _currentPositionMs.value = target
        _seekEvent.tryEmit(target)
        recordSeekResumePosition(target)

        val formattedTime = TimeUtils.formatDuration(target)
        showSeekHud("$formattedTime")
        triggerOsd(4500L)
    }

    fun togglePlayPause() {
        commitSeekNow()
        val currentlyPlaying = _isPlaying.value
        val currentPos = _currentPositionMs.value
        val duration = _durationMs.value
        // Eğer video sonuna gelinmişse baştan başlat
        if (!currentlyPlaying && duration > 0L && currentPos >= duration - 1000L) {
            seekTo(0L)
        }
        _playPauseEvent.tryEmit(Unit)
        _isPlaying.value = !currentlyPlaying
        if (currentlyPlaying) {
            showSeekHud(AppStrings.get(R.string.vm_hud_paused))
        } else {
            showSeekHud(AppStrings.get(R.string.vm_hud_playing))
        }
        triggerOsd(4500L)
    }

    fun handleVideoEnded() {
        val current = currentChannel.value
        if (current != null && !isCurrentVod) {
            // Canlı TV akışı bitti sayılmaz; yedek kaynak veya kurtarma denenir.
            if (!autoFallbackToNextSource()) {
                retryCurrentChannel()
            }
            return
        }
        val next = nextEpisode.value
        if (isCurrentVod && current?.category == "Diziler" && next != null) {
            showSeekHud(AppStrings.get(R.string.vm_hud_next_episode))
            playNextEpisode()
        } else {
            _isPlaying.value = false
            showSeekHud(AppStrings.get(R.string.vm_hud_ended))
            triggerOsd(6000L)
        }
    }

    fun dismissNextEpisodePrompt() {
        _isNextEpisodePromptDismissed.value = true
    }

    fun playNextEpisode() {
        val next = nextEpisode.value ?: return
        val currentIptvEp = _currentPlayingEpisode.value
        val nextCloud = _currentNextResumeTarget.value
        if (currentIptvEp != null) {
            playEpisode(next)
        } else if (nextCloud != null) {
            resumeMedia(MediaResumeEntry(nextCloud, 0L, 0L, System.currentTimeMillis()), fromNextEpisode = true)
        }
    }

    fun openCurrentSeriesDialog() {
        val currentTarget = mediaResumeController.currentTarget
        val cloudItem = currentTarget?.cloudItem
        if (_currentChannel.value?.category == "Diziler" && cloudItem != null) {
            val playingFocus = currentTarget.episodeNumber?.let { epNum ->
                CloudDetailsFocusTarget(currentTarget.season ?: 1, epNum)
            }
            selectCloudMedia(cloudItem, initialFocus = playingFocus)
            return
        }
        val series = _currentPlayingSeries.value ?: _selectedSeriesForDialog.value
        if (series != null) {
            selectSeries(series)
        }
    }

    fun showSeekHud(message: String) {
        seekHudJob?.cancel()
        _seekHudMessage.value = message
        seekHudJob = viewModelScope.launch {
            delay(1_800.milliseconds)
            _seekHudMessage.value = null
        }
    }

    private val _currentProgram = MutableStateFlow<EpgProgram?>(null)
    val currentProgram: StateFlow<EpgProgram?> = _currentProgram.asStateFlow()

    private val _nextProgram = MutableStateFlow<EpgProgram?>(null)
    val nextProgram: StateFlow<EpgProgram?> = _nextProgram.asStateFlow()

    private var osdHideJob: Job? = null
    private var epgJob: Job? = null

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isResolvingStream = MutableStateFlow(false)
    val isResolvingStream: StateFlow<Boolean> = _isResolvingStream.asStateFlow()

    private val _playbackFailureReason = MutableStateFlow<String?>(null)
    val playbackFailureReason: StateFlow<String?> = _playbackFailureReason.asStateFlow()

    suspend fun diagnosePlaybackFailure(httpStatusCode: Int?, fallbackMessage: String): String? {
        val active = activePlaylist.value ?: return null
        val isIptvPlaylist = active.type.equals("XTREAM", ignoreCase = true) ||
            active.type.equals("M3U", ignoreCase = true)
        if (!isIptvPlaylist) return null
        val diagnosed = com.example.emirtv.player.IptvConnectionDiagnostics.diagnosePlaybackFailure(
            playlist = active,
            httpStatusCode = httpStatusCode,
            isIptv = true,
            fallbackMessage = fallbackMessage,
        )
        return diagnosed.takeIf { it != fallbackMessage }
    }

    private val _playlistSyncState = MutableStateFlow<PlaylistSyncState?>(null)
    val playlistSyncState: StateFlow<PlaylistSyncState?> = _playlistSyncState.asStateFlow()
    private val playlistLoadController = PlaylistLoadController(viewModelScope,
        onFinished = {
            _playlistSyncState.value = null
            _isLoading.value = false
        },
        onFailure = { error ->
            _statusMessage.value = AppStrings.get(R.string.vm_load_failed, error.localizedMessage.orEmpty())
            _userFeedbackEvent.tryEmit(_statusMessage.value.orEmpty())
            if (allChannels.value.isEmpty()) {
                viewModelScope.launch {
                    val count = try { repository.getPlaylistCount() } catch (_: Exception) { 0 }
                    if (count == 0) {
                        openWelcomeOnboarding()
                    }
                }
            }
        },
        onCancelled = {
            _statusMessage.value = AppStrings.get(R.string.vm_load_cancelled)
            _userFeedbackEvent.tryEmit(_statusMessage.value.orEmpty())
        })
    val canCancelPlaylistLoad = playlistLoadController.cancellable
    val isPlaybackPausedForPlaylistLoad = playlistLoadController.pausesPlayback

    fun cancelPlaylistLoad(): Boolean = playlistLoadController.cancel()
    private val _mandatoryUpdateInfo = MutableStateFlow<UpdateInfo?>(null)
    val mandatoryUpdateInfo: StateFlow<UpdateInfo?> = _mandatoryUpdateInfo.asStateFlow()


    init {
        viewModelScope.launch {
            combine(mediaResumeController.entries, adultAccess.visibility) { entries, _ -> entries }
                .collectLatest { entries -> _continueWatching.value = repository.visibleHistory(entries) }
        }
        viewModelScope.launch {
            adultAccess.visibility.collect { allowed ->
                if (!allowed) {
                    if (_currentChannel.value?.isIptvAdult == true) stopVodPlayback()
                    if (lastLiveChannel?.isIptvAdult == true) lastLiveChannel = null
                    if (mediaSearchState.value.iptvResult != null) mediaSearchController.dismissResults()
                    _movies.value = _movies.value.filterNot { it.isIptvAdult }
                    _seriesList.value = _seriesList.value.filterNot { it.isIptvAdult }
                }
                if (_currentSection.value == MainSection.MEDIA && selectedCloudProviderId() == null) loadMediaCatalog()
            }
        }

        // 1. Önbellekten (Room) kanallar geldiğinde beklemeden anında oynat
        viewModelScope.launch {
            PluginSettingsBridge.applied.collect { change ->
                playbackChannelResolver.invalidateProviders(listOf(change.providerId))
                bumpPluginTick()
                if (selectedCloudProviderId() == change.providerId) loadCloudMedia(forceRefresh = true)
                val active = repository.getActivePlaylist().firstOrNull()
                if (active?.type.equals("PLUGIN", true) && active?.url == change.providerId) {
                    playlistRefreshJob?.cancel()
                    playlistRefreshJob = playlistLoadController.launch {
                        _isLoading.value = true
                        _playlistSyncState.value = PlaylistSyncState(
                            AppStrings.get(R.string.vm_applying_source_settings),
                            AppStrings.get(R.string.vm_refreshing_channel_list),
                        )
                        val count = repository.applyPluginSettings(change.providerId, change.emptyConfirmed).getOrThrow()
                        playlistLoadController.markCommitted()
                        recordPlaylistRefreshSuccess(active.id)
                        _statusMessage.value = AppStrings.get(R.string.vm_source_settings_applied, count)
                        _userFeedbackEvent.tryEmit(_statusMessage.value.orEmpty())
                    }
                }
            }
        }
        viewModelScope.launch {
            allChannels.collect { list ->
                val current = _currentChannel.value
                if (list.isNotEmpty() && current == null && _currentSection.value == MainSection.LIVE_TV) {
                    val savedChannelId = preferences?.lastChannelId
                    val initialChannel = if (!savedChannelId.isNullOrBlank()) {
                        repository.m3uSource().firstOrNull()?.channel(savedChannelId)
                            ?: list.firstOrNull { it.id == savedChannelId } ?: list.first()
                    } else {
                        list.first()
                    }
                    playChannel(initialChannel, showOsd = true)
                } else if (current != null && current.resolverUrl == null) {
                    val refreshedChannel = list.firstOrNull { it.id == current.id }
                    if (refreshedChannel != null &&
                        refreshedChannel.streamUrl != current.streamUrl &&
                        playbackChannelResolver.requiresResolution(refreshedChannel)
                    ) {
                        playChannel(refreshedChannel, showOsd = false)
                    }
                }
            }
        }
        // 2. Aktif liste varsa ilk yayına öncelik tanıyıp gerekliyse arka planda tazele;
        // boş ilk açılışta indirme yapmadan hoş geldin ekranını hemen aç.
        refreshActivePlaylistInternal(
            isManual = false,
            openOnboardingIfEmpty = true,
            initialDelayMs = startupRefreshDelayMs,
        )
    }

    fun setSection(section: MainSection) {
        if (section == MainSection.LIVE_TV) {
            if (isCurrentVod) stopVodPlayback()
            else if (resumeLoadJob?.isActive == true) cancelPlaybackPreparation()
        }
        val wasMedia = _currentSection.value == MainSection.MEDIA
        _currentSection.value = section
        if (section == MainSection.MEDIA) {
            // Keep the selected IPTV archive when returning from live TV.
            val sourceType = activePlaylist.value?.type
            if ((sourceType.equals("M3U", true) || sourceType.equals("XTREAM", true)) &&
                _selectedCloudProviderId.value == null) {
                _activeMediaExtensionId.value = null
                _selectedCloudProviderId.value = null
                if (!wasMedia) loadMediaCatalog()
                return
            }
            val registeredMediaProviders = PluginManager.getRegisteredProviders()
                .filter { provider ->
                    when (provider) {
                        is CloudStreamCatalogProvider -> provider.supportsMediaCatalog
                        is com.example.emirtv.plugin.VodStreamProvider -> true
                        else -> false
                    }
                }
            val lastId = preferences?.lastMediaExtensionId
            val candidateId = registeredMediaProviders.firstOrNull { it.id == lastId }?.id
                ?: registeredMediaProviders.firstOrNull { it is CloudStreamCatalogProvider }?.id
                ?: registeredMediaProviders.firstOrNull()?.id

            val currentActiveProvider = _activeMediaExtensionId.value?.let(PluginManager::peekProvider)
            val isCurrentPureLive = (currentActiveProvider as? CloudStreamCatalogProvider)?.supportsMediaCatalog == false
            if (_activeMediaExtensionId.value == null || isCurrentPureLive ||
                (preferences?.lastMediaExtensionId == null && registeredMediaProviders.none { it.id == _activeMediaExtensionId.value })) {
                _activeMediaExtensionId.value = candidateId
                preferences?.lastMediaExtensionId = candidateId
            }
            val activeId = _activeMediaExtensionId.value
            val activeProvider = activeId?.let(PluginManager::peekProvider)
            if (activeProvider is CloudStreamCatalogProvider) {
                _selectedCloudProviderId.value = activeId
            } else if (activeProvider is com.example.emirtv.plugin.VodStreamProvider) {
                _selectedCloudProviderId.value = null
                viewModelScope.launch {
                    val existing = repository.getPluginPlaylists(activeId).firstOrNull()
                    if (existing != null) {
                        repository.setActivePlaylist(existing.id)
                    }
                }
            }
            if (!wasMedia) {
                loadMediaCatalog()
            }
        }
    }

    private fun loadMediaCatalog() {
        if (selectedCloudProviderId() == null) {
            loadMovieCategories()
            loadSeriesCategories()
        }
        loadCloudMedia()
    }

    private fun selectedCloudProviderId(): String? {
        val targetId = _activeMediaExtensionId.value
            ?: _selectedCloudProviderId.value
            ?: activePlaylist.value?.takeIf {
                it.type.equals(com.example.emirtv.model.PlaylistType.PLUGIN.name, true)
            }?.url ?: return null
        val provider = PluginManager.peekProvider(targetId) as? CloudStreamCatalogProvider ?: return null
        if (!provider.supportsMediaCatalog) return null
        return if (LegacyPluginCompatibility.isFormerCatalogId(provider, targetId)) provider.id else targetId
    }

    fun loadCloudMedia(forceRefresh: Boolean = false) {
        val activeId = _activeMediaExtensionId.value
        val providerId = selectedCloudProviderId()
        if (activeId != null && providerId != null && activeId != providerId) {
            _activeMediaExtensionId.value = providerId
            _selectedCloudProviderId.value = providerId
            preferences?.lastMediaExtensionId = providerId
        }
        mediaHomeController.load(providerId, forceRefresh)
    }

    fun loadMoreCloudMedia(rowId: String) = mediaHomeController.loadMore(rowId)
    fun loadMoreCloudPreviews() = mediaHomeController.loadMorePreviews()

    fun updateMediaSearchQuery(query: String) {
        mediaSearchController.updateQuery(query)
    }

    fun updateMediaSearchScope(scope: MediaSearchScope) {
        mediaSearchController.updateScope(scope)
    }

    fun submitMediaSearch() {
        mediaSearchController.submit()
    }

    fun dismissMediaSearchResults() {
        mediaSearchController.dismissResults()
    }

    fun openSearchedChannel(channel: Channel) {
        setSection(MainSection.LIVE_TV)
        playChannel(channel, showOsd = true)
    }

    private fun hasActiveIptvSearchable(): Boolean {
        if (m3uSource.value != null) return true
        val active = activePlaylist.value ?: return false
        if (active.type.equals(com.example.emirtv.model.PlaylistType.PLUGIN.name, true) &&
            PluginManager.peekProvider(active.url.orEmpty()) is CloudStreamCatalogProvider
        ) {
            return false
        }
        return true
    }

    fun cancelPendingCloudMediaOpen(): Boolean {
        val activeJob = cloudDetailsLoadJob?.takeIf { it.isActive } ?: return false
        activeJob.cancel()
        cloudDetailsLoadJob = null
        _cloudMediaLoading.value = false
        if (_mediaOpeningFeedback.value?.isError == false) {
            _mediaOpeningFeedback.value = null
        }
        return true
    }

    private fun showMediaOpeningError(message: String) {
        _statusMessage.value = message
        if (_selectedCloudMediaDetails.value != null) {
            sendFeedback(message)
        }
        _mediaOpeningFeedback.value = MediaOpeningFeedback(message = message, isError = true)
        mediaOpeningFeedbackDismissJob?.cancel()
        mediaOpeningFeedbackDismissJob = viewModelScope.launch {
            delay(4_000L)
            if (_mediaOpeningFeedback.value?.isError == true && _mediaOpeningFeedback.value?.message == message) {
                _mediaOpeningFeedback.value = null
            }
        }
    }

    fun selectCloudMedia(
        item: CloudMediaItem,
        pushCurrent: Boolean = false,
        initialFocus: CloudDetailsFocusTarget? = null,
    ) {
        val previousDetails = if (pushCurrent) {
            _selectedCloudMediaDetails.value?.takeIf { it.item.id != item.id }
        } else {
            cloudDetailsBackStack.clear()
            null
        }
        _cloudDetailsInitialFocus.value = initialFocus
        cloudDetailsLoadJob?.cancel()
        mediaOpeningFeedbackDismissJob?.cancel()
        _cloudMediaLoading.value = true
        _mediaOpeningFeedback.value = MediaOpeningFeedback(
            message = AppStrings.get(R.string.vm_opening_media, item.title),
            isError = false,
        )
        lateinit var job: Job
        job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val details = cloudMediaDetailsLoader(item)
                if (details != null) {
                    if (previousDetails != null && cloudDetailsBackStack.lastOrNull()?.item?.id != previousDetails.item.id) {
                        cloudDetailsBackStack.add(previousDetails)
                    }
                    _selectedCloudMediaDetails.value = details
                    _mediaOpeningFeedback.value = null
                } else {
                    showMediaOpeningError(AppStrings.get(R.string.vm_media_details_load_failed, item.title))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = e.localizedMessage?.takeIf { it.isNotBlank() } ?: AppStrings.get(R.string.vm_server_no_response)
                showMediaOpeningError(AppStrings.get(R.string.vm_media_open_failed, item.title, reason))
            } finally {
                if (cloudDetailsLoadJob === job) {
                    cloudDetailsLoadJob = null
                    _cloudMediaLoading.value = false
                    if (_mediaOpeningFeedback.value?.isError == false) {
                        _mediaOpeningFeedback.value = null
                    }
                }
            }
        }
        cloudDetailsLoadJob = job
        job.start()
    }

    fun closeCloudMediaDetails() {
        cloudDetailsLoadJob?.cancel()
        cloudDetailsLoadJob = null
        _cloudMediaLoading.value = false
        if (_mediaOpeningFeedback.value?.isError == false) {
            _mediaOpeningFeedback.value = null
        }
        val previous = cloudDetailsBackStack.removeLastOrNull()
        if (previous != null) {
            _cloudDetailsInitialFocus.value = null
            _selectedCloudMediaDetails.value = previous
            return
        }
        _selectedCloudMediaDetails.value = null
        _cloudDetailsInitialFocus.value = null
        if (_mediaNavigationState.value.lastOpenedTargetKey != null) {
            _mediaNavigationState.update { it.copy(restoreFocusPending = true) }
        }
    }

    fun playCloudMedia(details: CloudMediaDetails, episode: CloudMediaEpisode? = null): Boolean {
        val data = episode?.data ?: details.playbackData
        val url = data?.let { CloudMediaCatalog.playbackUrl(details.item, it) }
        if (data == null || url == null) {
            showMediaOpeningError(AppStrings.get(R.string.vm_no_playback_link, details.item.title))
            return false
        }
        val isSeries = details.item.kind == CloudMediaKind.SERIES || episode != null
        val isLive = details.item.kind == CloudMediaKind.LIVE
        val title = if (episode == null) details.item.title else
            "${details.item.title} - S${episode.season}E${episode.number}: ${episode.title}"
        val channel = Channel(
            id = if (episode == null) details.item.id else "${details.item.id}:${episode.season}:${episode.number}",
            name = title,
            category = if (isLive) "Canlı TV" else if (isSeries) "Diziler" else "Filmler",
            logoUrl = details.item.posterUrl,
            streamUrl = url,
            mediaYear = details.year ?: details.item.year,
            mediaImdbId = details.externalIds.imdb,
            mediaTmdbId = details.externalIds.tmdb,
            mediaDurationMinutes = details.durationMinutes,
            mediaActors = details.actors.take(com.example.emirtv.plugin.MAX_MATCH_ACTORS),
        )
        _selectedCloudMediaDetails.value = null
        _cloudDetailsInitialFocus.value = null
        if (isLive) {
            vodReturnTarget = null
            cloudDetailsBackStack.clear()
            setSection(MainSection.LIVE_TV)
            syncLiveSourceForCloudMedia(details.item.providerId, details.item.title, details.item.url)
        } else {
            vodReturnTarget = VodPlaybackReturnTarget.CloudDetails(details, episode)
        }
        val target = if (isLive) null else cloudResumeTarget(details.item, episode)
        val savedPos = if (target != null) mediaResumeController.savedPositionMs(target.key) else 0L
        playChannel(
            channel,
            showOsd = true,
            resumeTarget = target,
            nextResumeTarget = if (isLive) null else nextCloudResumeTarget(details, episode),
            startPositionMs = savedPos,
        )
        return true
    }

    private fun restoreContinueWatchingCardFocus(entryKey: String) {
        _mediaNavigationState.update { state ->
            state.copy(
                selectedKey = MediaCatalogKeys.HOME,
                lastOpenedTargetKey = MediaFocusKeys.resume(entryKey),
                restoreFocusPending = true,
            )
        }
    }

    fun exitVodPlayerBack(): Boolean {
        val target = vodReturnTarget
        vodReturnTarget = null
        commitSeekNow()
        mediaResumeController.flush()
        releaseVodPlayback()
        _currentSection.value = MainSection.MEDIA
        return when (target) {
            is VodPlaybackReturnTarget.CloudDetails -> {
                _cloudDetailsInitialFocus.value = target.episode?.let {
                    CloudDetailsFocusTarget(it.season, it.number)
                }
                _selectedCloudMediaDetails.value = target.details
                _mediaNavigationState.update { it.copy(restoreFocusPending = true) }
                true
            }
            is VodPlaybackReturnTarget.IptvMovieDetails -> {
                _selectedMovieForDialog.value = target.movie
                _selectedMovieDetails.value = target.details
                _isMovieDetailsLoading.value = false
                _mediaNavigationState.update { it.copy(restoreFocusPending = true) }
                true
            }
            is VodPlaybackReturnTarget.IptvSeriesDetails -> {
                _currentPlayingSeries.value = target.series
                _currentPlayingEpisode.value = target.episode
                _currentPlayingSeriesEpisodes.value = target.episodes
                _selectedSeriesForDialog.value = target.series
                _selectedSeriesDetails.value = target.details
                _currentSeriesEpisodes.value = target.episodes
                _isLoading.value = false
                _mediaNavigationState.update { it.copy(restoreFocusPending = true) }
                true
            }
            is VodPlaybackReturnTarget.DirectResume -> {
                restoreContinueWatchingCardFocus(target.entryKey)
                false
            }
            null -> {
                _mediaNavigationState.update { state ->
                    state.copy(restoreFocusPending = state.lastOpenedTargetKey != null)
                }
                false
            }
        }
    }

    fun exitVodPlayerToHomeContinueWatching() {
        commitSeekNow()
        val activeKey = mediaResumeController.currentTarget?.key ?: fallbackResumeKeyFromVodReturnTarget()
        val flushed = mediaResumeController.flushEntry()
        if (flushed != null) {
            val (removedKey, savedEntry) = flushed
            val isTargetAdult = savedEntry != null && (
                savedEntry.target.movie?.isIptvAdult == true ||
                    savedEntry.target.series?.isIptvAdult == true ||
                    savedEntry.target.episode?.isIptvAdult == true
                )
            val allowedSaved = savedEntry?.takeIf { !isTargetAdult || adultAccess.unlocked }
            _continueWatching.update { current ->
                val remaining = current.filterNot {
                    it.target.key == removedKey || it.target.key == allowedSaved?.target?.key
                }
                if (allowedSaved != null) listOf(allowedSaved) + remaining else remaining
            }
        }
        vodReturnTarget = null
        cloudDetailsBackStack.clear()
        _cloudDetailsInitialFocus.value = null
        _selectedCloudMediaDetails.value = null
        movieDetailsJob?.cancel()
        _selectedMovieForDialog.value = null
        _selectedMovieDetails.value = null
        _isMovieDetailsLoading.value = false
        _selectedSeriesForDialog.value = null
        _selectedSeriesDetails.value = null
        _currentSeriesEpisodes.value = emptyList()
        releaseVodPlayback()
        _currentSection.value = MainSection.MEDIA
        val targetResumeKey = (flushed?.second?.target?.key ?: activeKey)?.takeIf { key ->
            _continueWatching.value.any { it.target.key == key }
        }
        _mediaNavigationState.update { state ->
            state.copy(
                selectedKey = MediaCatalogKeys.HOME,
                homeScroll = MediaScrollOffset(0, 0),
                rowScrolls = if (targetResumeKey != null) {
                    state.rowScrolls + (MediaCatalogKeys.CONTINUE_WATCHING_ROW to MediaScrollOffset(0, 0))
                } else state.rowScrolls,
                lastOpenedTargetKey = targetResumeKey?.let(MediaFocusKeys::resume),
                lastOpenedIndex = null,
                restoreFocusPending = true,
            )
        }
    }

    private fun fallbackResumeKeyFromVodReturnTarget(): String? = when (val target = vodReturnTarget) {
        is VodPlaybackReturnTarget.CloudDetails -> cloudResumeTarget(target.details.item, target.episode)?.key
        is VodPlaybackReturnTarget.IptvMovieDetails -> MediaResumeTarget(
            activePlaylist.value?.id.orEmpty(), activePlaylist.value?.name ?: "IPTV", movie = target.movie,
        ).key
        is VodPlaybackReturnTarget.IptvSeriesDetails -> target.episode?.let {
            MediaResumeTarget(
                activePlaylist.value?.id.orEmpty(), activePlaylist.value?.name ?: "IPTV", series = target.series, episode = it,
            ).key
        }
        is VodPlaybackReturnTarget.DirectResume -> target.entryKey
        null -> null
    }

    fun returnFromMediaCatalogToLiveTv() {
        setSection(MainSection.LIVE_TV)
        if (_currentChannel.value == null) {
            val channels = allChannels.value
            val savedId = preferences?.lastChannelId?.takeIf { it.isNotBlank() }
            val restoreChannel = lastLiveChannel?.takeIf { cached ->
                channels.isEmpty() || channels.any { it.id == cached.id }
            } ?: savedId?.let { id -> channels.firstOrNull { it.id == id } }
            if (restoreChannel != null) {
                playChannel(restoreChannel, showOsd = true)
            } else if (savedId != null) {
                viewModelScope.launch {
                    val m3uChannel = repository.m3uSource().firstOrNull()?.channel(savedId)
                        ?: channels.firstOrNull()
                    if (m3uChannel != null && _currentSection.value == MainSection.LIVE_TV && _currentChannel.value == null) {
                        playChannel(m3uChannel, showOsd = true)
                    }
                }
            } else {
                channels.firstOrNull()?.let { playChannel(it, showOsd = true) }
            }
        }
    }

    private fun syncLiveSourceForCloudMedia(providerId: String, itemTitle: String, itemUrl: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val provider = PluginManager.getProvider(providerId) ?: return@launch
                val active = repository.getActivePlaylist().firstOrNull()
                val isAlreadyActive = active != null &&
                    active.type.equals(com.example.emirtv.model.PlaylistType.PLUGIN.name, true) &&
                    active.url.equals(provider.id, true)

                val channels = if (!isAlreadyActive) {
                    val existing = repository.getPluginPlaylists(provider.id).firstOrNull()
                    val loaded = repository.loadPluginChannels(provider)
                    if (loaded.isEmpty()) return@launch

                    val targetPlaylistId = if (existing != null) {
                        existing.id
                    } else {
                        val newId = "cloud_live_${provider.id}"
                        val newPl = com.example.emirtv.model.Playlist(
                            id = newId,
                            name = provider.name,
                            type = com.example.emirtv.model.PlaylistType.PLUGIN,
                            url = provider.id,
                            isActive = false
                        )
                        repository.insertPlaylistRecord(newPl)
                        newId
                    }

                    repository.setActivePlaylist(targetPlaylistId, loaded).onSuccess {
                        _selectedCloudProviderId.value = if (provider is CloudStreamPluginAdapter) provider.id else null
                    }
                    loaded
                } else {
                    allChannels.value
                }

                val encodedUrl = try { java.net.URLEncoder.encode(itemUrl, "UTF-8") } catch (_: Exception) { "" }
                val matching = channels.firstOrNull { ch ->
                    ch.name.equals(itemTitle, ignoreCase = true) ||
                    (encodedUrl.isNotBlank() && ch.streamUrl.contains(encodedUrl))
                }
                if (matching != null) {
                    val current = _currentChannel.value
                    if (current != null && current.name.equals(itemTitle, ignoreCase = true)) {
                        _currentChannel.value = matching.copy(
                            streamUrl = current.streamUrl,
                            playbackSessionId = current.playbackSessionId,
                            extraHeaders = current.extraHeaders,
                            userAgent = current.userAgent,
                            referer = current.referer,
                            cloudPlayback = current.cloudPlayback,
                            preferIpv4 = current.preferIpv4
                        )
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "syncLiveSourceForCloudMedia hatasi", e)
            }
        }
    }

    fun resumeMedia(entry: MediaResumeEntry, fromNextEpisode: Boolean = false, onStarted: (Boolean) -> Unit = {}) {
        cancelPlaybackPreparation()
        _playbackFailureReason.value = null
        val selection = playbackSelectionGate.beginSelection()
        if (fromNextEpisode) {
            val currentTarget = vodReturnTarget
            vodReturnTarget = when (currentTarget) {
                is VodPlaybackReturnTarget.CloudDetails -> {
                    val matchedEp = currentTarget.details.episodes.firstOrNull {
                        it.season == entry.target.season && it.number == entry.target.episodeNumber
                    } ?: currentTarget.episode
                    currentTarget.copy(episode = matchedEp)
                }
                else -> VodPlaybackReturnTarget.DirectResume(entry.target.key)
            }
        }
        val resolvingMessage = AppStrings.get(R.string.vm_resolving_link, entry.target.title)
        val previousVodReturnTarget = vodReturnTarget
        var updatedReturnTarget = false
        resumeLoadJob = viewModelScope.launch {
            try {
                check(repository.allowsResume(entry.target)) { AppStrings.get(R.string.vm_adult_unlock_settings) }
                if (!fromNextEpisode) {
                    cloudDetailsBackStack.clear()
                    vodReturnTarget = VodPlaybackReturnTarget.DirectResume(entry.target.key)
                    updatedReturnTarget = true
                }
                _statusMessage.value = resolvingMessage
                _isResolvingStream.value = true
                val playback = mediaResumeResolver.resolve(entry)
                if (!playbackSelectionGate.isCurrent(selection)) return@launch
                _selectedCloudMediaDetails.value = null
                _cloudDetailsInitialFocus.value = null
                _selectedSeriesForDialog.value = null
                _selectedSeriesDetails.value = null
                _currentSeriesEpisodes.value = emptyList()
                resumeLoadJob = null
                playChannel(playback.channel, resumeTarget = playback.target,
                    nextResumeTarget = playback.nextTarget, startPositionMs = entry.positionMs,
                    onResolutionComplete = { success ->
                        if (success && playback.target.series != null) {
                            _currentPlayingSeries.value = playback.target.series
                            _currentPlayingEpisode.value = playback.target.episode
                            _currentPlayingSeriesEpisodes.value = playback.episodes
                        } else if (!success && !fromNextEpisode) {
                            _statusMessage.value?.takeIf { it.isNotBlank() }?.let(::sendFeedback)
                            restoreContinueWatchingCardFocus(entry.target.key)
                        }
                        onStarted(success)
                    })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (playbackSelectionGate.isCurrent(selection)) {
                    if (updatedReturnTarget) vodReturnTarget = previousVodReturnTarget
                    _isResolvingStream.value = false
                    if (_statusMessage.value == resolvingMessage) _statusMessage.value = null
                    if (!fromNextEpisode) {
                        restoreContinueWatchingCardFocus(entry.target.key)
                    }
                    sendFeedback(AppStrings.get(R.string.vm_resume_failed, entry.target.title, error.localizedMessage.orEmpty()))
                    onStarted(false)
                }
            }
        }
    }

    fun removeResumeEntry(key: String) {
        mediaResumeController.removeEntry(key)
    }

    fun clearAllResumeEntries() {
        mediaResumeController.clearAllEntries()
    }

    fun openWelcomeOnboarding() {
        _isWelcomeOnboardingVisible.value = true
    }

    fun closeWelcomeOnboarding() {
        _isWelcomeOnboardingVisible.value = false
    }

    fun openPlaylistWizard(initialTab: Int = 0) {
        _playlistWizardInitialTab.value = initialTab
        _isPlaylistWizardVisible.value = true
    }

    fun closePlaylistWizard() {
        _isPlaylistWizardVisible.value = false
    }

    private var movieCategoriesJob: Job? = null
    fun loadMovieCategories() {
        movieCategoriesJob?.cancel()
        movieCategoriesJob = viewModelScope.launch {
            _isLoading.value = true
            try {
                val cats = repository.getVodCategories()
                _movieCategories.value = cats
                _selectedMovieCategory.value = null
                loadMovies(null)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _isLoading.value = false
            }
        }
    }

    private var movieLoadJob: Job? = null
    fun loadMovies(categoryId: String? = null) {
        _selectedMovieCategory.value = categoryId
        movieLoadJob?.cancel()
        movieLoadJob = viewModelScope.launch {
            try {
                delay(150.milliseconds)
                _isLoading.value = true
                val list = repository.getMovies(categoryId)
                _movies.value = list
            } finally {
                _isLoading.value = false
            }
        }
    }

    private var seriesCategoriesJob: Job? = null
    fun loadSeriesCategories() {
        seriesCategoriesJob?.cancel()
        seriesCategoriesJob = viewModelScope.launch {
            _isLoading.value = true
            try {
                val cats = repository.getSeriesCategories()
                _seriesCategories.value = cats
                _selectedSeriesCategory.value = null
                loadSeries(null)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _isLoading.value = false
            }
        }
    }

    private var seriesLoadJob: Job? = null
    fun loadSeries(categoryId: String? = null) {
        _selectedSeriesCategory.value = categoryId
        seriesLoadJob?.cancel()
        seriesLoadJob = viewModelScope.launch {
            try {
                delay(150.milliseconds)
                _isLoading.value = true
                val list = repository.getSeries(categoryId)
                _seriesList.value = list
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun openResumeDetails(entry: MediaResumeEntry) {
        val target = entry.target
        target.cloudItem?.let { item ->
            val focus = target.episodeNumber?.let { CloudDetailsFocusTarget(target.season ?: 1, it) }
            selectCloudMedia(item, initialFocus = focus)
            return
        }
        target.series?.let { series ->
            selectSeries(series, playlistId = target.sourceId)
            return
        }
        val storedMovie = target.movie ?: return
        viewModelScope.launch {
            try {
                if (!repository.allowsResume(target)) {
                    sendFeedback(AppStrings.get(R.string.vm_adult_unlock_settings))
                    return@launch
                }
                val freshMovie = if (storedMovie.id.startsWith("m3u:")) {
                    repository.getM3UMovie(storedMovie.id, target.sourceId)
                } else {
                    repository.getMovies(storedMovie.categoryId, playlistId = target.sourceId)
                        .firstOrNull { it.id == storedMovie.id }
                }
                if (freshMovie != null) {
                    openMovieDetails(freshMovie)
                } else {
                    sendFeedback(AppStrings.get(R.string.resume_err_movie_not_in_iptv))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendFeedback(AppStrings.get(R.string.vm_movie_details_open_failed, storedMovie.name))
            }
        }
    }

    fun selectSeries(series: Series, playlistId: String? = null) {
        if (series.isIptvAdult && !adultAccess.unlocked) { sendFeedback(AppStrings.get(R.string.vm_adult_unlock_pin)); return }
        seriesDetailsJob?.cancel()
        _selectedSeriesForDialog.value = series
        _selectedSeriesDetails.value = null
        // Oynatılan dizi zaten bu dizi ise önceden yüklenmiş bölümleri hemen göster
        if (_currentPlayingSeries.value?.seriesId == series.seriesId && _currentPlayingSeriesEpisodes.value.isNotEmpty()) {
            _currentSeriesEpisodes.value = _currentPlayingSeriesEpisodes.value
            _isSeriesDetailsLoading.value = false
        } else {
            _currentSeriesEpisodes.value = emptyList()
            _isSeriesDetailsLoading.value = true
        }
        lateinit var job: Job
        job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val info = repository.getSeriesEpisodesWithDetails(
                    seriesId = series.seriesId,
                    playlistId = playlistId,
                    seriesKey = series.id.takeIf { it.startsWith("m3u:") },
                )
                if (_selectedSeriesForDialog.value?.id == series.id) {
                    _currentSeriesEpisodes.value = info.episodes
                    _selectedSeriesDetails.value = info.details
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (_selectedSeriesForDialog.value?.id == series.id) {
                    sendFeedback(AppStrings.get(R.string.vm_series_episodes_load_failed, series.name))
                }
            } finally {
                if (seriesDetailsJob === job) {
                    seriesDetailsJob = null
                    _isSeriesDetailsLoading.value = false
                }
            }
        }
        seriesDetailsJob = job
        job.start()
    }

    fun closeSeriesDialog() {
        seriesDetailsJob?.cancel()
        seriesDetailsJob = null
        _isSeriesDetailsLoading.value = false
        _selectedSeriesForDialog.value = null
        _selectedSeriesDetails.value = null
        _currentSeriesEpisodes.value = emptyList()
        if (_mediaNavigationState.value.lastOpenedTargetKey != null) {
            _mediaNavigationState.update { it.copy(restoreFocusPending = true) }
        }
    }

    fun openMovieDetails(movie: Movie) {
        if (movie.isIptvAdult && !adultAccess.unlocked) { sendFeedback(AppStrings.get(R.string.vm_adult_unlock_pin)); return }
        movieDetailsJob?.cancel()
        _selectedMovieForDialog.value = movie
        _selectedMovieDetails.value = null
        _isMovieDetailsLoading.value = true
        movieDetailsJob = viewModelScope.launch {
            val details = repository.getMovieDetails(movie)
            if (_selectedMovieForDialog.value?.id == movie.id) {
                _selectedMovieDetails.value = details
                _isMovieDetailsLoading.value = false
            }
        }
    }

    fun closeMovieDetails() {
        movieDetailsJob?.cancel()
        _selectedMovieForDialog.value = null
        _selectedMovieDetails.value = null
        _isMovieDetailsLoading.value = false
        if (_mediaNavigationState.value.lastOpenedTargetKey != null) {
            _mediaNavigationState.update { it.copy(restoreFocusPending = true) }
        }
    }

    private fun clearVodState() {
        movieCategoriesJob?.cancel()
        seriesCategoriesJob?.cancel()
        movieLoadJob?.cancel()
        seriesLoadJob?.cancel()
        seriesDetailsJob?.cancel()
        seriesDetailsJob = null
        cloudDetailsLoadJob?.cancel()
        cloudDetailsLoadJob = null
        _cloudMediaLoading.value = false
        _isSeriesDetailsLoading.value = false
        _movieCategories.value = emptyList()
        _movies.value = emptyList()
        _selectedMovieCategory.value = null
        _seriesCategories.value = emptyList()
        _seriesList.value = emptyList()
        _selectedSeriesCategory.value = null
        _selectedSeriesForDialog.value = null
        _selectedSeriesDetails.value = null
        _currentSeriesEpisodes.value = emptyList()
        movieDetailsJob?.cancel()
        _selectedMovieForDialog.value = null
        _selectedMovieDetails.value = null
        _isMovieDetailsLoading.value = false
        _currentPlayingSeries.value = null
        _currentPlayingEpisode.value = null
        _currentPlayingSeriesEpisodes.value = emptyList()
        _isNextEpisodePromptDismissed.value = false
        _currentNextResumeTarget.value = null
        mediaHomeController.clear()
        mediaSearchController.dismissResults()
        _selectedCloudMediaDetails.value = null
        _cloudDetailsInitialFocus.value = null
        cloudDetailsBackStack.clear()
        vodReturnTarget = null
        _mediaNavigationState.value = MediaCatalogNavigationState()
    }

    fun playMovie(movie: Movie) {
        _streamDetails.value = null
        val detailsSnapshot = _selectedMovieDetails.value
        vodReturnTarget = VodPlaybackReturnTarget.IptvMovieDetails(movie, detailsSnapshot)
        movieDetailsJob?.cancel()
        _selectedMovieForDialog.value = null
        _selectedMovieDetails.value = null
        _isMovieDetailsLoading.value = false
        val target = MediaResumeTarget(
            activePlaylist.value?.id.orEmpty(), activePlaylist.value?.name ?: "IPTV", movie = movie
        )
        val savedPos = mediaResumeController.savedPositionMs(target.key)
        val virtualChannel = Channel(
            id = movie.id,
            name = movie.name,
            category = "Filmler",
            logoUrl = movie.posterUrl,
            streamUrl = movie.streamUrl, userAgent = movie.userAgent, referer = movie.referer, isIptvAdult = movie.isIptvAdult,
            mediaYear = com.example.emirtv.plugin.extractYearFromText(detailsSnapshot?.releaseDate),
            mediaDurationMinutes = com.example.emirtv.plugin.parseDurationMinutes(detailsSnapshot?.duration),
            mediaActors = com.example.emirtv.plugin.splitCastNames(detailsSnapshot?.cast),
        )
        playChannel(
            virtualChannel,
            showOsd = true,
            resumeTarget = target,
            startPositionMs = savedPos,
        )
    }

    fun playEpisode(episode: Episode) {
        _streamDetails.value = null
        val series = _selectedSeriesForDialog.value ?: _currentPlayingSeries.value
        if (series != null) {
            _currentPlayingSeries.value = series
        }
        val episodes = _currentSeriesEpisodes.value.ifEmpty { _currentPlayingSeriesEpisodes.value }
        if (episodes.isNotEmpty()) {
            _currentPlayingSeriesEpisodes.value = episodes
        }
        _currentPlayingEpisode.value = episode
        _isNextEpisodePromptDismissed.value = false

        val seriesTitle = series?.name ?: AppStrings.get(R.string.vm_default_series_title)
        val parent = series ?: Series("series:${episode.seriesId}", seriesTitle, episode.seriesId)
        vodReturnTarget = VodPlaybackReturnTarget.IptvSeriesDetails(
            series = parent,
            details = _selectedSeriesDetails.value,
            episodes = episodes,
            episode = episode,
        )
        val virtualChannel = Channel(
            id = episode.id,
            name = "$seriesTitle - S${episode.seasonNum}E${episode.episodeNum}: ${episode.title}",
            category = "Diziler",
            logoUrl = series?.posterUrl,
            streamUrl = episode.streamUrl, userAgent = episode.userAgent, referer = episode.referer, isIptvAdult = episode.isIptvAdult,
            mediaYear = com.example.emirtv.plugin.extractYearFromText(_selectedSeriesDetails.value?.releaseDate),
            mediaActors = com.example.emirtv.plugin.splitCastNames(_selectedSeriesDetails.value?.cast),
        )
        _selectedSeriesForDialog.value = null
        _selectedSeriesDetails.value = null
        _currentSeriesEpisodes.value = emptyList()
        val target = MediaResumeTarget(activePlaylist.value?.id.orEmpty(),
            activePlaylist.value?.name ?: "IPTV", series = parent, episode = episode)
        val savedPos = mediaResumeController.savedPositionMs(target.key)
        val index = episodes.indexOfFirst { it.id == episode.id }
        playChannel(
            virtualChannel,
            showOsd = true,
            resumeTarget = target,
            nextResumeTarget = episodes.getOrNull(index.takeIf { it >= 0 }?.plus(1) ?: -1)?.let {
                target.copy(episode = it, season = it.seasonNum, episodeNumber = it.episodeNum)
            },
            startPositionMs = savedPos,
        )
    }

    fun addPlaylist(
        name: String,
        type: com.example.emirtv.model.PlaylistType,
        url: String? = null,
        serverUrl: String? = null,
        username: String? = null,
        password: String? = null,
        preloadedPluginChannels: List<Channel>? = null,
    ) {
        setSection(MainSection.LIVE_TV)
        playlistLoadController.launch(
            progressAware = type == com.example.emirtv.model.PlaylistType.M3U,
            pausePlayback = type == com.example.emirtv.model.PlaylistType.M3U,
        ) {
            val reportProgress = playlistLoadController.progressReporter()
            _isLoading.value = true
            _playlistSyncState.value = PlaylistSyncState(
                AppStrings.get(R.string.vm_adding_playlist),
                AppStrings.get(R.string.importer_connecting),
            )
            _statusMessage.value = AppStrings.get(R.string.vm_adding_new_playlist)
            closeWelcomeOnboarding()
            closePlaylistWizard()
            val id = "pl_${System.currentTimeMillis()}"
            val newPl = com.example.emirtv.model.Playlist(
                id = id,
                name = name,
                type = type,
                url = url,
                serverUrl = serverUrl,
                username = username,
                password = password,
                isActive = true
            )
            val result = repository.addPlaylist(newPl, preloadedPluginChannels) { title, detail ->
                reportProgress()
                _playlistSyncState.value = PlaylistSyncState(title, detail)
                _statusMessage.value = "$title ${detail ?: ""}".trim()
            }
            result.onSuccess {
                playlistLoadController.markCommitted()
                recordPlaylistRefreshSuccess(newPl.id)
                _selectedCloudProviderId.value = if (type == com.example.emirtv.model.PlaylistType.PLUGIN &&
                    PluginManager.peekProvider(url.orEmpty()) is CloudStreamCatalogProvider) url else null
                mediaResumeController.begin(0L, null)
                cancelPlaybackPreparation()
                _currentChannel.value = null
                playbackChannelResolver.clearCache()
                val count = preloadedPluginChannels?.size ?: repository.getCachedChannelCount()
                _playlistSyncState.value = PlaylistSyncState(
                    if (count > 0) AppStrings.get(R.string.vm_channels_prepared, count) else AppStrings.get(R.string.vm_list_prepared),
                    AppStrings.get(R.string.vm_starting_playback),
                )
                _statusMessage.value = AppStrings.get(R.string.vm_playlist_added_active, name)
                if (type == com.example.emirtv.model.PlaylistType.PLUGIN) {
                    bumpPluginTick()
                }
                delay(700)
                _playlistSyncState.value = null
                _isLoading.value = false
                closeWelcomeOnboarding()
                closePlaylistWizard()
                clearVodState()
                (preloadedPluginChannels?.firstOrNull() ?: allChannels.value.firstOrNull())?.let {
                    playChannel(it, showOsd = true)
                }
                if (_currentSection.value == MainSection.MEDIA) loadMediaCatalog()
            }.onFailure { err ->
                throw err
            }
        }
    }

    /**
    * İlk açılışta veya boş ekranda demo listeyi tek seferde indirip aktif eder.
    */
    fun startWithDefaultPlaylist(
        name: String = DemoPlaylistConfig.NAME,
        url: String = DEFAULT_PLAYLIST_URL,
    ) {
        if (url.isBlank()) return
        addPlaylist(name.ifBlank { AppStrings.get(R.string.qr_default_playlist_name) }, com.example.emirtv.model.PlaylistType.M3U, url)
    }

    fun selectPlaylist(playlistId: String, preloadedPluginChannels: List<Channel>? = null) {
        setSection(MainSection.LIVE_TV)
        playlistLoadController.launch(
            progressAware = playlists.value.firstOrNull { it.id == playlistId }?.type.equals("M3U", true),
            pausePlayback = playlists.value.firstOrNull { it.id == playlistId }?.type.equals("M3U", true),
        ) {
            val reportProgress = playlistLoadController.progressReporter()
            val reportPlaybackPause = playlistLoadController.playbackPauseReporter()
            reportPlaybackPause(repository.getPlaylistById(playlistId)?.type.equals("M3U", true))
            _isLoading.value = true
            _playlistSyncState.value = PlaylistSyncState(
                AppStrings.get(R.string.vm_preparing_playlist),
                AppStrings.get(R.string.importer_connecting),
            )
            _statusMessage.value = AppStrings.get(R.string.vm_switching_playlist)
            closePlaylistWizard()
            val result = repository.setActivePlaylist(playlistId, preloadedPluginChannels) { title, detail ->
                reportProgress()
                _playlistSyncState.value = PlaylistSyncState(title, detail)
                _statusMessage.value = "$title ${detail ?: ""}".trim()
            }
            result.onSuccess { count ->
                playlistLoadController.markCommitted()
                recordPlaylistRefreshSuccess(playlistId)
                _selectedCloudProviderId.value = if (preloadedPluginChannels != null) {
                    repository.getPlaylistById(playlistId)?.url?.takeIf {
                        PluginManager.peekProvider(it) is CloudStreamCatalogProvider
                    }
                } else null
                cancelPlaybackPreparation()
                _currentChannel.value = null
                clearVodState()
                playbackChannelResolver.clearCache()
                _playlistSyncState.value = PlaylistSyncState(
                    AppStrings.get(R.string.vm_channels_loaded_title, count),
                    AppStrings.get(R.string.vm_starting_playback),
                )
                _statusMessage.value = AppStrings.get(R.string.vm_channels_loaded_status, count)
                delay(700)
                _playlistSyncState.value = null
                _isLoading.value = false
                (preloadedPluginChannels?.firstOrNull() ?: allChannels.value.firstOrNull())?.let {
                    playChannel(it, showOsd = true)
                }
                if (_currentSection.value == MainSection.MEDIA) loadMediaCatalog()
            }.onFailure { err ->
                throw err
            }
        }
    }

    fun updatePlaylist(playlist: com.example.emirtv.data.local.PlaylistEntity) {
        viewModelScope.launch {
            repository.updatePlaylist(playlist).onSuccess {
                _userFeedbackEvent.tryEmit(AppStrings.get(R.string.vm_playlist_updated, playlist.name))
                _statusMessage.value = AppStrings.get(R.string.vm_playlist_updated_dot, playlist.name)
                val active = activePlaylist.value
                if (active?.id == playlist.id) {
                    refreshActivePlaylist(isManual = true)
                }
            }.onFailure { err ->
                _userFeedbackEvent.tryEmit(AppStrings.get(R.string.vm_update_error, err.message.orEmpty()))
            }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            val existing = try {
                repository.getPlaylistById(playlistId)
            } catch (_: Exception) {
                null
            }
            // Demo liste korunur: silme isteği engellenir.
            if (existing?.url == DEFAULT_PLAYLIST_URL) {
                _userFeedbackEvent.tryEmit(AppStrings.get(R.string.vm_demo_playlist_protected_toast))
                _statusMessage.value = AppStrings.get(R.string.vm_demo_playlist_protected_status)
                return@launch
            }
            repository.deletePlaylist(playlistId)
            _userFeedbackEvent.tryEmit(AppStrings.get(R.string.vm_playlist_deleted))
            _statusMessage.value = AppStrings.get(R.string.vm_playlist_deleted_dot)
            clearVodState()
            if (_currentSection.value == MainSection.MEDIA) loadMediaCatalog()
        }
    }

    /** Repo eklentisini tamamen kaldırır: dosya + kayıt + bağlı listeler. */
    fun uninstallPlugin(providerId: String) {
        viewModelScope.launch {
            val cleanId = providerId.trim()
            val provName = com.example.emirtv.plugin.PluginManager.peekProvider(cleanId)?.name ?: cleanId
            _playlistSyncState.value = PlaylistSyncState(
                AppStrings.get(R.string.vm_uninstalling_plugin, provName),
                AppStrings.get(R.string.vm_cleaning_files_and_list),
            )
            sendFeedback(AppStrings.get(R.string.vm_uninstalling_plugin, provName))
            val related = try {
                repository.getPluginPlaylists(cleanId)
            } catch (_: Exception) {
                emptyList()
            }
            val wasActiveId = activePlaylist.value?.id
            val (resumeProviderIds, resumePackageId) = repository.pluginResumeScope(cleanId)
            val filesOk = try {
                repository.uninstallPluginFiles(cleanId)
            } catch (_: Exception) {
                false
            }
            if (!filesOk) {
                _playlistSyncState.value = null
                _statusMessage.value = AppStrings.get(R.string.vm_uninstall_failed_dot, provName)
                sendFeedback(AppStrings.get(R.string.vm_uninstall_failed, provName))
                return@launch
            }
            mediaResumeController.removeEntriesForProviders(resumeProviderIds, resumePackageId)
            _continueWatching.update { list ->
                list.filterNot { matchesPluginResumeScope(it.target, resumeProviderIds, resumePackageId) }
            }
            related.forEach {
                try {
                    repository.deletePlaylist(it.id)
                } catch (_: Exception) {}
            }
            if (_activeMediaExtensionId.value.equals(cleanId, ignoreCase = true)) {
                _activeMediaExtensionId.value = null
                preferences?.lastMediaExtensionId = null
                mediaSearchController.onSelectedProviderChanged()
                setSection(MainSection.LIVE_TV)
            }
            if (_selectedCloudProviderId.value.equals(cleanId, ignoreCase = true)) {
                _selectedCloudProviderId.value = null
            }
            clearVodState()
            playbackChannelResolver.clearCache()
            if (wasActiveId != null && related.any { it.id == wasActiveId }) {
                mediaResumeController.begin(0L, null)
                cancelPlaybackPreparation()
                _currentChannel.value = null
                try {
                    repository.clearChannels()
                } catch (_: Exception) {}
                val remaining = try {
                    repository.getPlaylistCount()
                } catch (_: Exception) {
                    0
                }
                if (remaining == 0) {
                    openWelcomeOnboarding()
                }
            }
            _playlistSyncState.value = null
            _isLoading.value = false
            _statusMessage.value = AppStrings.get(R.string.vm_uninstalled_dot, provName)
            sendFeedback(AppStrings.get(R.string.vm_uninstalled, provName))
            bumpPluginTick()
            if (_currentSection.value == MainSection.MEDIA) loadMediaCatalog()
        }
    }

    fun refreshActivePlaylist(isManual: Boolean = false) =
        refreshActivePlaylistInternal(isManual = isManual, openOnboardingIfEmpty = false)

    private fun refreshActivePlaylistInternal(
        isManual: Boolean,
        openOnboardingIfEmpty: Boolean,
        initialDelayMs: Long = 0L,
    ) {
        // Lifecycle refreshes must not interrupt source selection or restart an
        // in-flight refresh. Explicit user operations may still replace it.
        if (!isManual && playlistLoadController.isRunning) return
        playlistRefreshJob?.cancel()
        playlistRefreshJob = playlistLoadController.launch(
            progressAware = activePlaylist.value == null || activePlaylist.value?.type.equals("M3U", true),
            pausePlayback = isManual && activePlaylist.value?.type.equals("M3U", true),
        ) {
            val activeAtStart = repository.getActivePlaylist().firstOrNull()
            val cachedCount = repository.getCachedChannelCount()
            if (!isManual &&
                activeAtStart == null &&
                repository.getPlaylistCount() == 0 &&
                cachedCount == 0
            ) {
                _isLoading.value = false
                if (openOnboardingIfEmpty) openWelcomeOnboarding()
                return@launch
            }
            if (!isManual && shouldSkipSilentRefresh(activeAtStart, cachedCount)) {
                _isLoading.value = false
                return@launch
            }
            if (!isManual && initialDelayMs > 0L && cachedCount > 0) {
                delay(initialDelayMs)
                val recheckedActive = repository.getActivePlaylist().firstOrNull()
                if (shouldSkipSilentRefresh(recheckedActive, repository.getCachedChannelCount())) {
                    _isLoading.value = false
                    return@launch
                }
            }
            if (isManual) {
                if (activeAtStart?.type.equals("PLUGIN", true) && !activeAtStart?.url.isNullOrBlank()) {
                    playbackChannelResolver.invalidateProviders(listOf(requireNotNull(activeAtStart?.url)))
                } else {
                    playbackChannelResolver.clearCache()
                }
            }
            val reportProgress = playlistLoadController.progressReporter()
            if (isManual) {
                val reportPlaybackPause = playlistLoadController.playbackPauseReporter()
                val active = repository.getActivePlaylist().firstOrNull()
                reportPlaybackPause(active == null || active.type.equals("M3U", true))
            }
            _isLoading.value = true
            if (isManual) {
                _playlistSyncState.value = PlaylistSyncState(
                    AppStrings.get(R.string.vm_updating_playlist),
                    AppStrings.get(R.string.vm_keeping_current_list),
                )
            }
            _statusMessage.value = AppStrings.get(R.string.vm_updating_playlist)
            if (isManual) {
                _userFeedbackEvent.tryEmit(AppStrings.get(R.string.vm_updating_list_toast))
            }
            val result = repository.refreshActivePlaylist(DEFAULT_PLAYLIST_URL) { title, detail ->
                reportProgress()
                if (isManual) _playlistSyncState.value = PlaylistSyncState(title, detail)
            }
            result.onSuccess { count ->
                playlistLoadController.markCommitted()
                val refreshed = repository.getActivePlaylist().firstOrNull()
                recordPlaylistRefreshSuccess(refreshed?.id)
                val refreshedPluginId = refreshed?.takeIf { it.type.equals("PLUGIN", true) }?.url
                if (!isManual && !refreshedPluginId.isNullOrBlank()) {
                    playbackChannelResolver.invalidateProviders(listOf(refreshedPluginId))
                }
                _statusMessage.value = AppStrings.get(R.string.vm_channels_updated, count)
                _isLoading.value = false
                if (isManual) {
                    _userFeedbackEvent.tryEmit(AppStrings.get(R.string.vm_channels_updated_toast, count))
                }
                val first = allChannels.value.firstOrNull()
                if (first != null && _currentChannel.value == null) {
                    playChannel(first, showOsd = true)
                }
            }.onFailure { error ->
                // A failed extension/account must not silently turn into the demo source.
                val active = repository.getActivePlaylist().firstOrNull()
                if (active != null && active.url != DEFAULT_PLAYLIST_URL) throw error
                // Birincil adres başarısız olursa fallback URL dene
                val fallbackRes = repository.refreshChannelsFromUrl(FALLBACK_PLAYLIST_URL)
                fallbackRes.onSuccess { count ->
                    playlistLoadController.markCommitted()
                    recordPlaylistRefreshSuccess(repository.getActivePlaylist().firstOrNull()?.id)
                    _statusMessage.value = AppStrings.get(R.string.vm_channels_updated_backup, count)
                    _isLoading.value = false
                    if (isManual) {
                        _userFeedbackEvent.tryEmit(AppStrings.get(R.string.vm_channels_updated_backup_toast, count))
                    }
                }.onFailure { fallbackErr ->
                    if (isManual) {
                        throw fallbackErr
                    } else {
                        val errorMsg = fallbackErr.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: AppStrings.get(R.string.vm_connection_error)
                        _statusMessage.value = AppStrings.get(R.string.vm_load_error, errorMsg)
                        _isLoading.value = false
                    }
                }
            }
        }
    }

    fun playChannel(
        channel: Channel,
        showOsd: Boolean = true,
        onResolutionComplete: ((Boolean) -> Unit)? = null,
        resumeTarget: MediaResumeTarget? = null,
        nextResumeTarget: MediaResumeTarget? = null,
        startPositionMs: Long = 0L,
    ) {
        if (channel.isIptvAdult && !adultAccess.unlocked) {
            sendFeedback(AppStrings.get(R.string.vm_adult_unlock_settings))
            onResolutionComplete?.invoke(false)
            return
        }
        cancelPlaybackPreparation()
        _playbackFailureReason.value = null
        val selection = playbackSelectionGate.beginSelection()
        pendingVodStart = channel.category == "Filmler" || channel.category == "Diziler"
        val selectedChannel = if (resumeTarget != null || pendingVodStart) channel.copy(
            playbackSessionId = selection, startPositionMs = startPositionMs.coerceAtLeast(0L)) else channel

        if (playbackChannelResolver.requiresResolution(selectedChannel)) {
            val isCached = playbackChannelResolver.isCached(channel) && channel.resolverRetryCount == 0
            if (!isCached) {
                _statusMessage.value = AppStrings.get(R.string.vm_resolving_link, channel.name)
                _isResolvingStream.value = true
                applySelectedChannel(
                    channel = selectedChannel.copy(
                        streamUrl = "",
                        resolverUrl = selectedChannel.streamUrl
                    ),
                    showOsd = showOsd,
                    resumeTarget = resumeTarget,
                    nextResumeTarget = nextResumeTarget
                )
            }
            playbackResolutionJob = viewModelScope.launch {
                try {
                    val resolvedChannel = playbackChannelResolver.resolve(selectedChannel).let {
                        it.copy(isIptvAdult = it.isIptvAdult || selectedChannel.isIptvAdult)
                    }
                    if (!playbackSelectionGate.isCurrent(selection)) return@launch
                    if (resolvedChannel.isIptvAdult && !adultAccess.unlocked) {
                        onResolutionComplete?.invoke(false); return@launch
                    }
                    if (resolvedChannel.streamUrl.isBlank()) {
                        val failedChannel = resolvedChannel.copy(
                            streamUrl = "",
                            resolverUrl = resolvedChannel.resolverUrl ?: selectedChannel.resolverUrl ?: selectedChannel.streamUrl,
                        )
                        applySelectedChannel(failedChannel, showOsd, resumeTarget, nextResumeTarget)
                        if (startCrossPluginAutoRecovery(failedChannel) || startLiveChannelAutoRecovery(failedChannel)) {
                            onResolutionComplete?.invoke(true)
                        } else {
                            _statusMessage.value = null
                            _isResolvingStream.value = false
                            onResolutionComplete?.invoke(false)
                        }
                        return@launch
                    }
                    _statusMessage.value = null
                    _isResolvingStream.value = false
                    applySelectedChannel(resolvedChannel, showOsd, resumeTarget, nextResumeTarget)
                    onResolutionComplete?.invoke(true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (playbackSelectionGate.isCurrent(selection)) {
                        val failedChannel = selectedChannel.copy(
                            streamUrl = "",
                            resolverUrl = channel.resolverUrl ?: channel.streamUrl
                        )
                        applySelectedChannel(failedChannel, showOsd, resumeTarget, nextResumeTarget)
                        if (startCrossPluginAutoRecovery(failedChannel) || startLiveChannelAutoRecovery(failedChannel)) {
                            onResolutionComplete?.invoke(true)
                        } else {
                            _statusMessage.value = AppStrings.get(
                                R.string.vm_channel_link_failed,
                                channel.name,
                                error.localizedMessage.orEmpty(),
                            )
                            _isResolvingStream.value = false
                            onResolutionComplete?.invoke(false)
                        }
                    }
                } finally {
                    if (playbackSelectionGate.isCurrent(selection)) {
                        if (!autoRecoveryAwaitingSource) _isResolvingStream.value = false
                        playbackResolutionJob = null
                    }
                }
            }
            return
        }

        val effectiveChannel = playbackChannelResolver.applyRememberedWorkingSource(selectedChannel)
        _statusMessage.value = null
        _isResolvingStream.value = false
        applySelectedChannel(effectiveChannel, showOsd, resumeTarget, nextResumeTarget)
        onResolutionComplete?.invoke(true)
    }

    fun refreshDynamicStream(channel: Channel, onComplete: (Boolean) -> Unit) {
        playbackChannelResolver.invalidate(channel)
        val resolverUrl = channel.resolverUrl ?: return
        playChannel(
            channel = channel.copy(
                streamUrl = resolverUrl,
                resolverRetryCount = channel.resolverRetryCount + 1
            ),
            showOsd = false,
            onResolutionComplete = onComplete,
            resumeTarget = mediaResumeController.currentTarget,
            nextResumeTarget = mediaResumeController.nextTarget,
            startPositionMs = if (isCurrentVod) _currentPositionMs.value else 0L,
        )
    }

    private fun applySelectedChannel(channel: Channel, showOsd: Boolean,
        resumeTarget: MediaResumeTarget? = null, nextResumeTarget: MediaResumeTarget? = null) {
        if (channel.isIptvAdult && !adultAccess.unlocked) return
        attemptedSourceKeys.clear()
        attemptedSourceEndpoints.clear()
        attemptedSourceFingerprints.clear()
        autoRecoveryAwaitingSource = false
        lastFallbackChannelId = channel.id
        _currentNextResumeTarget.value = nextResumeTarget
        mediaResumeController.begin(channel.playbackSessionId, resumeTarget, nextResumeTarget)
        _streamDetails.value = null
        _availableQualityOptions.value = listOf(VideoTrackOption.createAuto(true))
        _selectedQualityOption.value = VideoTrackOption.createAuto(true)
        _availableAudioTracks.value = listOf(AudioTrackOption.auto(true))
        _selectedAudioTrack.value = AudioTrackOption.auto(true)
        _availableSubtitleTracks.value = listOf(SubtitleTrackOption.off(true))
        _selectedSubtitleTrack.value = SubtitleTrackOption.off(true)
        _playbackSpeed.value = 1.0f
        _playbackSpeedEvent.tryEmit(1.0f)
        _currentChannel.value = channel
        _currentPositionMs.value = channel.startPositionMs
        _durationMs.value = 0L
        _isPlaying.value = true
        _seekHudMessage.value = null
        // Önceki kanalın EPG bilgilerini anında temizle
        _currentProgram.value = null
        _nextProgram.value = null

        // Dizi değilse dizi oynatma durumunu temizle
        if (channel.category != "Diziler" || resumeTarget?.cloudItem != null) {
            _currentPlayingSeries.value = null
            _currentPlayingEpisode.value = null
            _currentPlayingSeriesEpisodes.value = emptyList()
            _isNextEpisodePromptDismissed.value = false
        }

        // Canlı TV kanalı ise son izlenen kanal tercihini kaydet
        if (channel.category != "Filmler" && channel.category != "Diziler" && channel.id.isNotBlank()) {
            lastLiveChannel = channel
            preferences?.lastChannelId = channel.id
        }

        // EPG program akışını dinle (sadece canlı kanallar için)
        epgJob?.cancel()
        if (channel.category != "Filmler" && channel.category != "Diziler") {
            epgJob = viewModelScope.launch {
                launch {
                    repository.getCurrentProgram(channel.id).collect {
                        _currentProgram.value = it
                    }
                }
                launch {
                    repository.getNextProgram(channel.id).collect {
                        _nextProgram.value = it
                    }
                }
            }
        }

        if (showOsd) {
            triggerOsd(4500L)
        }
    }

    // Hızlı Kanal Geçişi: Sonraki Kanal (Kategoriye Kilitli)
    fun nextChannel() {
        val current = _currentChannel.value
        // Film veya Dizi izlenirken zaplama yerine OSD bilgi çubuğunu aç
        if (current?.category == "Filmler" || current?.category == "Diziler") {
            triggerOsd(4500L)
            return
        }
        m3uSource.value?.let { source ->
            m3uZapEvents.trySend(source.generation to true)
            return
        }
        val categoryIndex = navigationIndexFor(current?.category)
        val list = categoryIndex.channels
        if (list.isEmpty()) return
        val currentIndex = current?.id?.let { categoryIndex.firstPositionByChannelId[it] } ?: -1
        val nextIndex = if (currentIndex in 0 until list.size - 1) currentIndex + 1 else 0
        playChannel(list[nextIndex], showOsd = true)
    }

    // Hızlı Kanal Geçişi: Önceki Kanal (Kategoriye Kilitli)
    fun previousChannel() {
        val current = _currentChannel.value
        // Film veya Dizi izlenirken zaplama yerine OSD bilgi çubuğunu aç
        if (current?.category == "Filmler" || current?.category == "Diziler") {
            triggerOsd(4500L)
            return
        }
        m3uSource.value?.let { source ->
            m3uZapEvents.trySend(source.generation to false)
            return
        }
        val categoryIndex = navigationIndexFor(current?.category)
        val list = categoryIndex.channels
        if (list.isEmpty()) return
        val currentIndex = current?.id?.let { categoryIndex.firstPositionByChannelId[it] } ?: -1
        val prevIndex = if (currentIndex > 0) currentIndex - 1 else list.size - 1
        playChannel(list[prevIndex], showOsd = true)
    }

    fun triggerOsd(autoHideMs: Long = 4000L) {
        osdHideJob?.cancel()
        _isOsdVisible.value = true
        osdHideJob = viewModelScope.launch {
            delay(autoHideMs.milliseconds)
            _isOsdVisible.value = false
        }
    }

    fun hideOsd() {
        osdHideJob?.cancel()
        _isOsdVisible.value = false
    }

    /** Eklenti sekmesi gibi harici UI akışlarından sistem bildirimine (Toast) mesaj düşer. */
    fun sendFeedback(message: String) {
        _userFeedbackEvent.tryEmit(message)
    }

    fun getCurrentChannelNumber(): Int {
        if (m3uSource.value != null) return currentChannelNumber.value
        val current = _currentChannel.value ?: return 0
        val categoryIndex = navigationIndexFor(current.category)
        return categoryIndex.firstPositionByChannelId[current.id]?.plus(1) ?: 0
    }

    private fun navigationIndexFor(category: String?): ChannelCategoryIndex =
        channelGuideIndex.value.channelsFor(category)

    fun checkForUpdates(context: Context) {
        viewModelScope.launch {
            val updateInfo = AppUpdater.checkForUpdates(context)
            if (updateInfo != null) {
                _mandatoryUpdateInfo.value = updateInfo
            }
        }
    }
}

data class MediaOpeningFeedback(
    val message: String,
    val isError: Boolean = false,
)
