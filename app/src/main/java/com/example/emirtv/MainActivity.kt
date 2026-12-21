package com.example.emirtv

import android.app.UiModeManager
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface as MobileSurface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import com.example.emirtv.data.local.AppDatabase
import com.example.emirtv.data.local.AppPreferences
import com.example.emirtv.data.repository.ChannelRepository
import com.example.emirtv.data.worker.UpdateTvGuideWorker
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.InfoBarStyle
import com.example.emirtv.ui.components.vodOsdClearance
import com.example.emirtv.model.MainSection
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.plugin.PluginManager
import com.example.emirtv.plugin.CloudPluginUpdates
import com.example.emirtv.plugin.CloudStreamCatalogProvider
import com.example.emirtv.plugin.CloudStreamPluginAdapter
import com.example.emirtv.ui.components.ChannelInfoBar
import com.example.emirtv.ui.components.CloudMediaDetailsDialog
import com.example.emirtv.ui.components.NextEpisodeCard
import com.example.emirtv.ui.components.PlaylistWizardDialog
import com.example.emirtv.ui.screens.settings.SettingsSourceCenterScreen
import com.example.emirtv.ui.screens.settings.SettingsSection
import com.example.emirtv.ui.screens.settings.resolveRequestedActivityOrientation
import com.example.emirtv.ui.components.ExtensionSource
import com.example.emirtv.ui.components.PlaylistSyncHud
import com.example.emirtv.ui.components.SeriesEpisodesDialog
import com.example.emirtv.ui.components.IptvMovieDetailsDialog
import com.example.emirtv.ui.components.VideoQualityDialog
import com.example.emirtv.ui.components.PlayerSettingsDialog
import com.example.emirtv.ui.components.VideoPlayer
import com.example.emirtv.ui.components.PlayerGestureOverlay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.example.emirtv.ui.components.AppSplashScreen
import com.example.emirtv.ui.components.WelcomeOnboardingDialog
import com.example.emirtv.ui.screens.HomeScreen
import com.example.emirtv.ui.theme.EmirTVTheme
import com.example.emirtv.ui.viewmodel.MainViewModel
import com.example.emirtv.ui.viewmodel.MainViewModelFactory
import com.example.emirtv.util.TimeUtils
import com.example.emirtv.ui.components.AppUpdateHost
import com.example.emirtv.ui.components.ObservePluginDataUpdates
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

class MainActivity : AppCompatActivity() {
    private var viewModelRef: MainViewModel? = null
    private var isMenuVisibleState = mutableStateOf(value = false)
    private var isPlaybackErrorVisibleState = mutableStateOf(value = false)
    private var isNextEpisodeCardFocusedState = mutableStateOf(value = false)
    private var lastInteractionTrigger = mutableLongStateOf(0L)
    private var reopenCatalogOnDetailsDismiss = false

    private fun handleVodPlayerBack(vm: MainViewModel) {
        val reopenedDetails = vm.exitVodPlayerBack()
        reopenCatalogOnDetailsDismiss = reopenedDetails
        isMenuVisibleState.value = !reopenedDetails
    }

    private fun handleVodPlayerMenuShortcut(vm: MainViewModel) {
        reopenCatalogOnDetailsDismiss = false
        vm.exitVodPlayerToHomeContinueWatching()
        isMenuVisibleState.value = true
        vm.hideOsd()
    }

    private fun dismissSeriesDetails(vm: MainViewModel) {
        vm.closeSeriesDialog()
        revealCatalogAfterDetailsDismissIfNeeded(vm)
    }

    private fun dismissMovieDetails(vm: MainViewModel) {
        vm.closeMovieDetails()
        revealCatalogAfterDetailsDismissIfNeeded(vm)
    }

    private fun dismissCloudDetails(vm: MainViewModel) {
        vm.closeCloudMediaDetails()
        if (vm.selectedCloudMediaDetails.value == null) {
            revealCatalogAfterDetailsDismissIfNeeded(vm)
        }
    }

    private fun revealCatalogAfterDetailsDismissIfNeeded(vm: MainViewModel) {
        if (reopenCatalogOnDetailsDismiss) {
            reopenCatalogOnDetailsDismiss = false
            if (!vm.isCurrentVod && !vm.isResolvingStream.value && vm.currentSection.value == MainSection.MEDIA) {
                isMenuVisibleState.value = true
            }
        }
    }

    private var lastBackPressTimeMs = 0L

    private fun isEmptyWithoutCatalog(vm: MainViewModel): Boolean =
        vm.allChannels.value.isEmpty() &&
            vm.currentChannel.value == null &&
            !isMenuVisibleState.value &&
            !vm.isResolvingStream.value

    private fun confirmExitWithDoubleBack(nowMs: Long = System.currentTimeMillis()) {
        if ((nowMs - lastBackPressTimeMs) < 2500L) {
            finish()
        } else {
            lastBackPressTimeMs = nowMs
            Toast.makeText(this, AppStrings.get(this, R.string.main_press_back_again_to_exit), Toast.LENGTH_SHORT).show()
        }
    }

    private fun dismissWelcomeOnboarding(vm: MainViewModel) {
        vm.closeWelcomeOnboarding()
        if (isEmptyWithoutCatalog(vm)) {
            vm.openPlaylistWizard(initialTab = 0)
        }
    }

    private fun dismissPlaylistWizard(vm: MainViewModel) {
        if (isEmptyWithoutCatalog(vm)) {
            confirmExitWithDoubleBack()
        } else {
            vm.closePlaylistWizard()
        }
    }

    @OptIn(ExperimentalTvMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Modern telefonlarda çentiğin (cutout) sağı ve soluna kadar tam ekran yayılma
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        // Status Bar (üst çubuk) ve Navigation Bar (alt çubuk) gizleme (Immersive Sticky Mode)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()

        val uiModeManager = getSystemService(UI_MODE_SERVICE) as UiModeManager
        val isTv = (uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) ||
                packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
                packageManager.hasSystemFeature("android.hardware.type.television")

        val database = AppDatabase.getDatabase(applicationContext)
        val repository = ChannelRepository(
            channelDao = database?.channelDao(),
            epgDao = database?.epgDao(),
            playlistDao = database?.playlistDao(),
            appContext = applicationContext,
            database = database,
            adultAccess = com.example.emirtv.parental.IptvAdultAccess(com.example.emirtv.parental.FileAdultPinStore(applicationContext)),
        )
        val preferences = AppPreferences(applicationContext)
        requestedOrientation = resolveRequestedActivityOrientation(
            isTv = isTv,
            phonePortraitAllowed = preferences.phonePortraitAllowed,
        )
        val historyStore = database?.let { com.example.emirtv.data.repository.RoomMediaResumeStore(it.mediaResumeDao()) }
            ?: com.example.emirtv.data.repository.UnavailableMediaResumeStore()
        val factory = MainViewModelFactory(repository, preferences, historyStore,
            com.example.emirtv.player.ExoStreamSourceTester(applicationContext))

        val reopenedSettingsSection = com.example.emirtv.i18n.AppLanguageManager.consumePendingSettingsReopen()
        setContent {
            EmirTVTheme {
                val startupStartedAt = remember { android.os.SystemClock.elapsedRealtime() }
                var pluginsReady by remember { mutableStateOf(false) }
                var isSplashVisible by remember { mutableStateOf(reopenedSettingsSection == null) }
                var pendingSettingsSection by remember { mutableStateOf(reopenedSettingsSection) }
                LaunchedEffect(Unit) {
                    try {
                        PluginManager.initialize(this@MainActivity)
                        pluginsReady = true
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Toast.makeText(
                            this@MainActivity,
                            AppStrings.get(this@MainActivity, R.string.main_plugins_init_failed, error.message.orEmpty()),
                            Toast.LENGTH_LONG
                        ).show()
                        pluginsReady = true // Preserve ordinary IPTV access if the SDK environment fails.
                    }
                }
                Box(modifier = Modifier.fillMaxSize()) startupContent@ {
                    // Keep the same splash composition while plugin loading hands off to the main UI.
                    AnimatedVisibility(
                        visible = isSplashVisible,
                        modifier = Modifier.fillMaxSize().zIndex(1f),
                        enter = fadeIn(),
                        exit = fadeOut(animationSpec = tween(durationMillis = 400))
                    ) {
                        AppSplashScreen(isTv = isTv)
                    }
                    if (!pluginsReady) return@startupContent
                    val viewModel: MainViewModel = viewModel(factory = factory)
                    viewModelRef = viewModel
                    LaunchedEffect(pendingSettingsSection) {
                        if (pendingSettingsSection != null && !viewModel.isPlaylistWizardVisible.value) {
                            viewModel.openPlaylistWizard()
                        }
                    }
                    LaunchedEffect(viewModel) {
                        if (PluginManager.indexPendingPluginsInBackground(this@MainActivity)) {
                            viewModel.onPluginInstalled()
                        }
                    }
                    ObservePluginDataUpdates(initialDelayMs = 6_000L) { viewModel.checkPluginDataUpdates() }
                    val coroutineScope = rememberCoroutineScope()
                    LaunchedEffect(Unit) {
                        delay(5_000L)
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            UpdateTvGuideWorker.schedulePeriodic(applicationContext)
                        }
                    }
                    LaunchedEffect(viewModel) {
                        delay(4_500L)
                        try {
                            val report = CloudPluginUpdates.runAtStartup(this@MainActivity)
                            if (report.updated > 0 || report.disabled > 0) viewModel.onPluginInstalled()
                            if (report.updatedNames.isNotEmpty()) Toast.makeText(
                                this@MainActivity,
                                AppStrings.get(this@MainActivity, R.string.main_plugins_updated, report.updatedNames.joinToString(", ")),
                                Toast.LENGTH_SHORT
                            ).show()
                            if (report.failures.isNotEmpty()) Toast.makeText(
                                this@MainActivity,
                                AppStrings.get(this@MainActivity, R.string.main_plugins_update_partial_fail, report.failures.size),
                                Toast.LENGTH_LONG
                            ).show()
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            android.util.Log.e("CloudPluginUpdates", "Otomatik güncelleme başarısız", error)
                            Toast.makeText(
                                this@MainActivity,
                                AppStrings.get(this@MainActivity, R.string.main_plugins_update_failed),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }

                    val allChannels by viewModel.allChannels.collectAsState()
                    val m3uSource by viewModel.m3uSource.collectAsState()
                    val totalChannelCount by viewModel.totalChannelCount.collectAsState()
                    val currentChannelNumber by viewModel.currentChannelNumber.collectAsState()
                    val channelGuideIndex by viewModel.channelGuideIndex.collectAsState()
                    val categoriesList by viewModel.categories.collectAsState()
                    val currentChannel by viewModel.currentChannel.collectAsState()
                    val currentProgram by viewModel.currentProgram.collectAsState()
                    val nextProgram by viewModel.nextProgram.collectAsState()
                    val isOsdVisible by viewModel.isOsdVisible.collectAsState()
                    val statusMessage by viewModel.statusMessage.collectAsState()
                    val isMenuVisible by isMenuVisibleState
                    val isPlaybackErrorVisible by isPlaybackErrorVisibleState
                    val infoBarStyle by viewModel.infoBarStyle.collectAsState()
                    val backgroundSourceScanEnabled by viewModel.backgroundSourceScanEnabled.collectAsState()
                    val phonePortraitAllowed by viewModel.phonePortraitAllowed.collectAsState()
                    LaunchedEffect(isTv, phonePortraitAllowed) {
                        val desired = resolveRequestedActivityOrientation(
                            isTv = isTv,
                            phonePortraitAllowed = phonePortraitAllowed,
                        )
                        if (requestedOrientation != desired) {
                            requestedOrientation = desired
                        }
                    }
                    // Görünüm değişince 2 sn görünüp kaybolan bilgi baloncuğu
                    var infoBarHudMessage by remember { mutableStateOf<String?>(null) }

                    val playlists by viewModel.playlists.collectAsState()
                    val mediaExcludedPlaylistIds by viewModel.mediaExcludedPlaylistIds.collectAsState()
                    val activePlaylist by viewModel.activePlaylist.collectAsState()
                    val activeMediaExtensionId by viewModel.activeMediaExtensionId.collectAsState()
                    val pluginTick by viewModel.pluginTick.collectAsState()
                    val extensionSources = remember(pluginTick) {
                        PluginManager.getRegisteredProviders()
                            .mapNotNull { provider ->
                                when (provider) {
                                    is CloudStreamCatalogProvider -> {
                                        ExtensionSource(
                                            id = provider.id,
                                            name = provider.name,
                                            supportsLive = provider.supportsLiveCatalog,
                                            supportsMedia = provider.supportsMediaCatalog
                                        )
                                    }
                                    is com.example.emirtv.plugin.VodStreamProvider -> {
                                        ExtensionSource(
                                            id = provider.id,
                                            name = provider.name,
                                            supportsLive = true,
                                            supportsMedia = true
                                        )
                                    }
                                    else -> {
                                        ExtensionSource(
                                            id = provider.id,
                                            name = provider.name,
                                            supportsLive = true,
                                            supportsMedia = false
                                        )
                                    }
                                }
                            }
                    }
                    val isPlaylistWizardVisible by viewModel.isPlaylistWizardVisible.collectAsState()
                    val playlistWizardInitialTab by viewModel.playlistWizardInitialTab.collectAsState()
                    val isWelcomeOnboardingVisible by viewModel.isWelcomeOnboardingVisible.collectAsState()

                    // VOD (Film & Dizi) Durumları
                    val currentSection by viewModel.currentSection.collectAsState()
                    val movieCategories by viewModel.movieCategories.collectAsState()
                    val movies by viewModel.movies.collectAsState()
                    val selectedMovieCategory by viewModel.selectedMovieCategory.collectAsState()
                    val seriesCategories by viewModel.seriesCategories.collectAsState()
                    val seriesList by viewModel.seriesList.collectAsState()
                    val selectedSeriesCategory by viewModel.selectedSeriesCategory.collectAsState()
                    val cloudMediaRows by viewModel.cloudMediaRows.collectAsState()
                    val continueWatching by viewModel.continueWatching.collectAsState()
                    val cloudMediaLoading by viewModel.cloudMediaLoading.collectAsState()
                    val mediaOpeningFeedback by viewModel.mediaOpeningFeedback.collectAsState()
                    val cloudMediaPreviews by viewModel.cloudMediaPreviews.collectAsState()
                    val cloudMediaMorePreviews by viewModel.cloudMediaMorePreviews.collectAsState()
                    val cloudMediaLoadingRows by viewModel.cloudMediaLoadingRows.collectAsState()
                    val cloudMediaRowErrors by viewModel.cloudMediaRowErrors.collectAsState()
                    val cloudMediaHomeError by viewModel.cloudMediaHomeError.collectAsState()
                    val cloudLiveImportModes by viewModel.cloudLiveImportModes.collectAsState()
                    val cloudLiveImportStatus by viewModel.cloudLiveImportStatus.collectAsState()
                    val mediaSearchState by viewModel.mediaSearchState.collectAsState()
                    val mediaNavigationState by viewModel.mediaNavigationState.collectAsState()
                    val selectedCloudMediaDetails by viewModel.selectedCloudMediaDetails.collectAsState()
                    val cloudDetailsInitialFocus by viewModel.cloudDetailsInitialFocus.collectAsState()
                    val currentSeriesEpisodes by viewModel.currentSeriesEpisodes.collectAsState()
                    val selectedSeriesForDialog by viewModel.selectedSeriesForDialog.collectAsState()
                    val selectedSeriesDetails by viewModel.selectedSeriesDetails.collectAsState()
                    val isSeriesDetailsLoading by viewModel.isSeriesDetailsLoading.collectAsState()
                    val selectedMovieForDialog by viewModel.selectedMovieForDialog.collectAsState()
                    val selectedMovieDetails by viewModel.selectedMovieDetails.collectAsState()
                    val isMovieDetailsLoading by viewModel.isMovieDetailsLoading.collectAsState()
                    val currentPlayingEpisode by viewModel.currentPlayingEpisode.collectAsState()
                    val nextEpisode by viewModel.nextEpisode.collectAsState()
                    val isNextEpisodePromptVisible by viewModel.isNextEpisodePromptVisible.collectAsState()
                    val isLoading by viewModel.isLoading.collectAsState()

                    // Açılış Karşılama (Splash) Ekranı State
                    LaunchedEffect(Unit) {
                        val startTime = startupStartedAt
                        val minSplashMs = 900L
                        val maxSplashMs = 2800L
                        while (android.os.SystemClock.elapsedRealtime() - startTime < maxSplashMs) {
                            val hasPassedMin = android.os.SystemClock.elapsedRealtime() - startTime >= minSplashMs
                            val isReady = (viewModel.currentChannel.value != null) ||
                                    viewModel.isWelcomeOnboardingVisible.value ||
                                    (viewModel.allChannels.value.isNotEmpty())
                            if (hasPassedMin && isReady) {
                                break
                            }
                            delay(50L)
                        }
                        isSplashVisible = false
                    }

                    // ViewModel kaynaklı kullanıcı bildirimleri (Toast)
                    LaunchedEffect(Unit) {
                        viewModel.userFeedbackEvent.collect { message ->
                            Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                        }
                    }

                    // Bilgi baloncuğu 2 sn sonra kendiliğinden kaybolur
                    LaunchedEffect(infoBarHudMessage) {
                        if (infoBarHudMessage != null) {
                            delay(2000L)
                            infoBarHudMessage = null
                        }
                    }

                    // TV 5-Tuş Navigasyon: Tek merkezli Geri (BACK / ESC) Yönetimi
                    BackHandler(enabled = true) {
                        val currentTime = System.currentTimeMillis()
                        if (viewModel.adultAccessState.value.mode != null) {
                            viewModel.adultAccess.dismiss()
                        } else if (viewModel.playlistSyncState.value != null && viewModel.cancelPlaylistLoad()) {
                            if (isEmptyWithoutCatalog(viewModel) && !viewModel.isWelcomeOnboardingVisible.value) {
                                viewModel.openPlaylistWizard(initialTab = 0)
                            }
                        } else if (isSplashVisible) {
                            // Açılış ekranı aktifken geri tuşu göz ardı edilir
                        } else if (viewModel.isWelcomeOnboardingVisible.value) {
                            dismissWelcomeOnboarding(viewModel)
                        } else if (viewModel.isQualityDialogVisible.value) {
                            viewModel.closeQualityDialog()
                        } else if (viewModel.selectedSeriesForDialog.value != null) {
                            dismissSeriesDetails(viewModel)
                        } else if (viewModel.selectedMovieForDialog.value != null) {
                            dismissMovieDetails(viewModel)
                        } else if (viewModel.selectedCloudMediaDetails.value != null) {
                            dismissCloudDetails(viewModel)
                        } else if (viewModel.isPlaylistWizardVisible.value) {
                            dismissPlaylistWizard(viewModel)
                        } else if (viewModel.cancelPendingCloudMediaOpen()) {
                            // Açılmakta olan film/dizi isteği iptal edildi
                        } else if (isMenuVisible) {
                            val returningFromMedia = currentSection == MainSection.MEDIA && !viewModel.isCurrentVod
                            if (returningFromMedia) {
                                if (!viewModel.canReturnToLiveTv()) {
                                    confirmExitWithDoubleBack(currentTime)
                                    return@BackHandler
                                }
                                viewModel.returnFromMediaCatalogToLiveTv()
                                isMenuVisibleState.value = false
                                viewModel.triggerOsd(3000L)
                            } else {
                                // Canlı TV rehberinde (kategorilerde veya telefon listesinde) Geri çift basışla çıkış onayı verir
                                confirmExitWithDoubleBack(currentTime)
                            }
                        } else if (isNextEpisodePromptVisible) {
                            // Sonraki bölüm bildirimi açıksa önce onu kapat
                            viewModel.dismissNextEpisodePrompt()
                        } else if (isOsdVisible) {
                            // OSD açıkken: OSD bilgi çubuğunu / hızlı menüyü kapat
                            viewModel.hideOsd()
                        } else if (viewModel.isCurrentVod || (currentSection == MainSection.MEDIA && viewModel.isResolvingStream.value)) {
                            // VOD oynatılırken / yüklenirken: Detay veya çıkış kartına geri dön
                            handleVodPlayerBack(viewModel)
                        } else if (viewModel.cancelLiveStreamResolution()) {
                            // Canlı TV kanalı/kaynağı çözümlenirken iptal edip ilgili listeye dön
                            viewModel.setSection(if (viewModel.canReturnToLiveTv()) MainSection.LIVE_TV else MainSection.MEDIA)
                            isMenuVisibleState.value = true
                            viewModel.hideOsd()
                        } else if (viewModel.canReturnToLiveTv()) {
                            // Canlı TV tam ekrandayken: Önce Kanal Rehberi'ni aç (rehberden çıkış çift Geri ile yapılır)
                            viewModel.setSection(MainSection.LIVE_TV)
                            isMenuVisibleState.value = true
                            viewModel.hideOsd()
                        } else if (viewModel.currentChannel.value != null) {
                            // IPTV listesi olmadan eklentiden açılan canlı yayından kataloğa dön
                            viewModel.setSection(MainSection.MEDIA)
                            isMenuVisibleState.value = true
                            viewModel.hideOsd()
                        } else {
                            // Boş ekrandayken: Kazara çıkışı önlemek için çift basış onayı
                            confirmExitWithDoubleBack(currentTime)
                        }
                    }

                    // Menü açıkken (sadece Canlı TV'de ve diyaloglar kapalıyken) kullanıcı 60 saniye boyunca hiçbir tuşa basmazsa otomatik kapat
                    // lastInteractionTrigger'ı kök composition yerine yalnız bu efekt içinde izleyerek her tuşta tüm ekranı yeniden çizme.
                    LaunchedEffect(isMenuVisible, selectedSeriesForDialog, selectedMovieForDialog, selectedCloudMediaDetails, isPlaylistWizardVisible, isWelcomeOnboardingVisible, currentSection) {
                        if ((isMenuVisible) && (selectedSeriesForDialog == null) && (selectedMovieForDialog == null) && (selectedCloudMediaDetails == null) && (!isPlaylistWizardVisible) && (!isWelcomeOnboardingVisible) && (currentSection == MainSection.LIVE_TV)) {
                            androidx.compose.runtime.snapshotFlow { lastInteractionTrigger.longValue }.collectLatest {
                                delay(1.minutes)
                                isMenuVisibleState.value = false
                            }
                        }
                    }

                    val rootBoxModifier = Modifier.fillMaxSize()

                    Box(
                        modifier = rootBoxModifier,
                    ) {
                        val currentAspectRatio by viewModel.aspectRatioMode.collectAsState()
                        val isPlaying by viewModel.isPlaying.collectAsState()
                        val currentPositionMs by viewModel.currentPositionMs.collectAsState()
                        val durationMs by viewModel.durationMs.collectAsState()
                        val accumulatedDeltaMs by viewModel.accumulatedDeltaMsFlow.collectAsState()
                        val seekHudMessage by viewModel.seekHudMessage.collectAsState()
                        val isResolvingStream by viewModel.isResolvingStream.collectAsState()
                        val playlistSyncState by viewModel.playlistSyncState.collectAsState()
                        val adultAccessState by viewModel.adultAccessState.collectAsState()
                        val canCancelPlaylistLoad by viewModel.canCancelPlaylistLoad.collectAsState()
                        val isPlaybackPausedForPlaylistLoad by viewModel.isPlaybackPausedForPlaylistLoad.collectAsState()
                        val isVod = viewModel.isCurrentVod
                        val streamDetails by viewModel.streamDetails.collectAsState()
                        val sourceScanState by viewModel.sourceScanState.collectAsState()
                        val isQualityDialogVisible by viewModel.isQualityDialogVisible.collectAsState()
                        val playerSettingsInitialTab by viewModel.playerSettingsInitialTab.collectAsState()
                        val availableQualityOptions by viewModel.availableQualityOptions.collectAsState()
                    val availableAudioTracks by viewModel.availableAudioTracks.collectAsState()
                    val availableSubtitleTracks by viewModel.availableSubtitleTracks.collectAsState()
                    val currentPlaybackSpeed by viewModel.playbackSpeed.collectAsState()
                    val subtitleStyle by viewModel.subtitleStyle.collectAsState()
                    val audioDelayMs by viewModel.audioDelayMs.collectAsState()
                    val playbackFailureReason by viewModel.playbackFailureReason.collectAsState()
                        val isModalOrMenuOpen =
                            isMenuVisible ||
                                selectedSeriesForDialog != null ||
                                selectedMovieForDialog != null ||
                                selectedCloudMediaDetails != null ||
                                isPlaylistWizardVisible ||
                                isWelcomeOnboardingVisible ||
                                isQualityDialogVisible
                        val isForegroundUiVisible =
                            isModalOrMenuOpen || isOsdVisible

                        val configuration = LocalConfiguration.current
                        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

                        val videoPlayerModifier = Modifier.fillMaxSize()

                        // 1. KATMAN -> Arka Planda Kesintisiz Oynayan Canlı Video / Film / Dizi
                        val shouldPauseForVodCatalog = isMenuVisible && (isVod || currentSection == MainSection.MEDIA)
                        LaunchedEffect(isMenuVisible) {
                            if (isMenuVisible) viewModel.onPlaybackCatalogOpened()
                            else viewModel.onPlaybackCatalogClosed()
                        }
                        val hasAlternativeSources = remember(
                            currentChannel?.id,
                            currentChannel?.streamUrl,
                            currentChannel?.sources?.size,
                            pluginTick,
                            totalChannelCount,
                        ) {
                            viewModel.hasSourceSwitchOptions(currentChannel)
                        }
                        VideoPlayer(
                            channel = currentChannel,
                            modifier = videoPlayerModifier,
                            isIptvPlayback = com.example.emirtv.player.IptvReconnectPolicy.isIptvLive(
                                activePlaylist?.type, m3uSource != null, isVod, currentChannel),
                            aspectRatioMode = currentAspectRatio,
                            seekEvent = viewModel.seekEvent,
                            playPauseEvent = viewModel.playPauseEvent,
                            isPausedByApp = shouldPauseForVodCatalog || isPlaybackPausedForPlaylistLoad || sourceScanState.playbackStopped,
                            sourceScanWaitingForStop = sourceScanState.waitingForPlaybackStop,
                            onSourceScanPlaybackStopped = viewModel::onSourceScanPlaybackStopped,
                            onSourcePlaybackStarted = viewModel::onSourcePlaybackStarted,
                            canResumePlayback = viewModel::canResumeCurrentPlayback,
                            onSessionProgressUpdate = { sessionId, pos, dur, playing ->
                                viewModel.updatePlaybackProgress(pos, dur, playing, sessionId)
                            },
                            onStreamDetailsUpdate = { details ->
                                viewModel.updateStreamDetails(details)
                            },
                            onVideoEnded = {
                                viewModel.handleVideoEnded()
                            },
                            seekHudMessage = seekHudMessage,
                            statusMessage = statusMessage,
                            isResolving = isResolvingStream,
                            onNextChannel = { viewModel.nextChannel() },
                            onPreviousChannel = { viewModel.previousChannel() },
                            areErrorActionsEnabled = !isForegroundUiVisible,
                            showErrorCard = !isModalOrMenuOpen,
                            onDynamicStreamRefresh = { failedChannel, onComplete ->
                                viewModel.refreshDynamicStream(failedChannel, onComplete)
                            },
                            onAvailableQualityOptionsChanged = { options ->
                                viewModel.updateAvailableQualityOptions(options)
                            },
                            qualitySelectionEvent = viewModel.qualitySelectionEvent,
                            onAvailableAudioTracksChanged = { options ->
                                viewModel.updateAvailableAudioTracks(options)
                            },
                            audioSelectionEvent = viewModel.audioSelectionEvent,
                            onAvailableSubtitleTracksChanged = { options ->
                                viewModel.updateAvailableSubtitleTracks(options)
                            },
                            subtitleSelectionEvent = viewModel.subtitleSelectionEvent,
                            playbackSpeed = currentPlaybackSpeed,
                            playbackSpeedEvent = viewModel.playbackSpeedEvent,
                            subtitleStyle = subtitleStyle,
                            audioDelayMs = audioDelayMs,
                            isTv = isTv,
                            hasAlternativeSources = hasAlternativeSources,
                            externalErrorMessage = playbackFailureReason,
                            onDiagnosePlaybackError = viewModel::diagnosePlaybackFailure,
                            onPlaybackErrorChanged = { hasError ->
                                val wasError = isPlaybackErrorVisibleState.value
                                isPlaybackErrorVisibleState.value = hasError
                                if (hasError && !wasError && !isMenuVisibleState.value && !isModalOrMenuOpen) {
                                    // Hem Canlı TV'de hem Film/Dizi'de hata aksiyonları (Kaynaklar, Tekrar Dene)
                                    // alt çubuk tarafından gizlenmeden hemen görünür ve kumanda odaklı olsun.
                                    viewModel.hideOsd()
                                }
                            },
                            onRetryPlayback = { viewModel.retryCurrentChannel() },
                            onOpenSources = { viewModel.openSourcesDialog() },
                            onToggleOsd = {
                                if (!isMenuVisible) {
                                    if (isOsdVisible) viewModel.hideOsd() else viewModel.triggerOsd(6000L)
                                }
                            },
                            onAutoFallbackToNextSource = {
                                viewModel.autoFallbackToNextSource()
                            },
                        ) {
                            isMenuVisibleState.value = true
                            viewModel.hideOsd()
                        }

                        // 1.25 KATMAN -> Kanal listesi boşken siyah ekranda kalınmaması için Kaynaklar'a yönlendir.
                        LaunchedEffect(allChannels, currentChannel, isModalOrMenuOpen, isSplashVisible, playlistSyncState, isLoading, currentSection) {
                            if (!isSplashVisible && !isLoading && playlistSyncState == null &&
                                currentSection == MainSection.LIVE_TV && isEmptyWithoutCatalog(viewModel) && !isModalOrMenuOpen
                            ) {
                                viewModel.openPlaylistWizard(initialTab = 0)
                            }
                        }

                        // 1.5 KATMAN -> Mobil Dokunmatik Kontroller (Parlaklık, Ses, Sarma)
                        if (!isTv && !isPlaybackErrorVisible) {
                            PlayerGestureOverlay(
                                isTv = isTv,
                                onSingleTap = {
                                    if (!isMenuVisible) {
                                        if (isOsdVisible) viewModel.hideOsd() else viewModel.triggerOsd(6000L)
                                    }
                                },
                                onDoubleTapSeek = { deltaMs ->
                                    viewModel.accumulateSeek(deltaMs)
                                },
                                onNextChannel = { viewModel.nextChannel() },
                                onPreviousChannel = { viewModel.previousChannel() },
                                isVod = isVod,
                                isSeekingActive = viewModel.isSeekingActive
                            )
                        }

                        // 2. KATMAN -> Şeffaf OSD Kanal Bilgi Barı (Alt Kısım)
                        if (!isMenuVisible) {
                            ChannelInfoBar(
                                channel = currentChannel,
                                channelNumber = currentChannelNumber,
                                isVisible = isOsdVisible,
                                isTv = isTv,
                                isVod = isVod,
                                isPlaying = isPlaying,
                                currentPositionMs = currentPositionMs,
                                durationMs = durationMs,
                                accumulatedDeltaMs = accumulatedDeltaMs,
                                currentProgram = currentProgram,
                                nextProgram = nextProgram,
                                streamDetails = streamDetails,
                                aspectRatioMode = currentAspectRatio,
                                infoBarStyle = infoBarStyle,
                                channels = com.example.emirtv.ui.components.rememberM3UChannelIndex(
                                    m3uSource, currentChannel?.category, currentChannel, viewModel::sendFeedback
                                )?.channels ?: channelGuideIndex.byCategory[currentChannel?.category.orEmpty()]?.channels.orEmpty(),
                                onSelectChannel = { ch ->
                                    viewModel.playChannel(ch, showOsd = true)
                                },
                                onToggleAspectRatio = {
                                    viewModel.toggleAspectRatio()
                                    viewModel.triggerOsd(4500L)
                                },
                                onOpenQualityClick = {
                                    viewModel.openQualityDialog()
                                },
                                onOpenSourcesClick = {
                                    viewModel.openSourcesDialog()
                                },
                                hasSourceOptions = hasAlternativeSources ||
                                    currentChannel?.sources?.isNotEmpty() == true,
                                hasSubtitleOptions = availableSubtitleTracks.any {
                                    it.id != com.example.emirtv.model.SubtitleTrackOption.OFF_ID
                                },
                                isSubtitleActive = availableSubtitleTracks.any {
                                    it.isSelected && it.id != com.example.emirtv.model.SubtitleTrackOption.OFF_ID
                                },
                                hasMultipleAudioTracks = availableAudioTracks.count {
                                    it.id != com.example.emirtv.model.AudioTrackOption.AUTO_ID
                                } > 1,
                                onOpenSubtitlesClick = {
                                    viewModel.openSubtitleDialog()
                                },
                                onOpenAudioClick = {
                                    viewModel.openAudioDialog()
                                },
                                onOpenMoviesClick = {
                                    viewModel.setSection(MainSection.MEDIA)
                                    isMenuVisibleState.value = true
                                    viewModel.hideOsd()
                                },
                                onOpenSeriesCatalogClick = {
                                    viewModel.setSection(MainSection.MEDIA)
                                    isMenuVisibleState.value = true
                                    viewModel.hideOsd()
                                },
                                onOpenEpisodesClick = {
                                    viewModel.openCurrentSeriesDialog()
                                },
                                episodesDialogVisible = selectedSeriesForDialog != null ||
                                    (currentChannel?.category == "Diziler" && selectedCloudMediaDetails != null),
                                nextEpisode = nextEpisode,
                                onPlayNextEpisode = { viewModel.playNextEpisode() },
                                onSeekBy = { delta -> viewModel.accumulateSeek(delta) },
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                onDismissOsd = { viewModel.hideOsd() },
                                onPreviousClick = { viewModel.previousChannel() },
                                onNextClick = { viewModel.nextChannel() },
                                onSeekTo = { targetMs -> viewModel.seekTo(targetMs) },
                                onOpenMenuClick = {
                                    if (isVod || (currentSection == MainSection.MEDIA && isResolvingStream)) {
                                        handleVodPlayerMenuShortcut(viewModel)
                                    } else {
                                        viewModel.setSection(MainSection.LIVE_TV)
                                        isMenuVisibleState.value = true
                                        viewModel.hideOsd()
                                    }
                                },
                                onInteraction = {
                                    viewModel.triggerOsd(6000L)
                                },
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )

                            com.example.emirtv.ui.components.PhonePlayerBackOverlay(
                                isVisible = com.example.emirtv.ui.components.shouldShowPhonePlayerBack(
                                    isTv = isTv,
                                    isModalOrMenuOpen = isModalOrMenuOpen,
                                    isOsdVisible = isOsdVisible,
                                    hasChannel = currentChannel != null,
                                    isPlaybackErrorVisible = isPlaybackErrorVisible,
                                    isResolvingStream = isResolvingStream,
                                ),
                                isTv = isTv,
                                onBackClick = {
                                    if (isVod || (currentSection == MainSection.MEDIA && isResolvingStream)) {
                                        handleVodPlayerBack(viewModel)
                                    } else {
                                        viewModel.cancelLiveStreamResolution()
                                        viewModel.setSection(
                                            if (viewModel.canReturnToLiveTv()) MainSection.LIVE_TV else MainSection.MEDIA
                                        )
                                        isMenuVisibleState.value = true
                                        viewModel.hideOsd()
                                    }
                                },
                                modifier = Modifier.align(Alignment.TopStart),
                            )
                        }

                        // Yüzen Sonraki Bölüm Kartı (Dizi izlenirken sona 45 sn kala sağ altta göster)
                        if (!isModalOrMenuOpen && nextEpisode != null) {
                            val remainingSec = if (durationMs > currentPositionMs) {
                                ((durationMs - currentPositionMs) / 1000).toInt()
                            } else null

                            val bottomPadding = if (isOsdVisible) vodOsdClearance(isTv, isVod, infoBarStyle) else (if (isTv) 32.dp else 24.dp)
                            val endPadding = if (isTv) 32.dp else 20.dp

                            NextEpisodeCard(
                                episode = nextEpisode!!,
                                isVisible = isNextEpisodePromptVisible,
                                isTv = isTv,
                                remainingSeconds = remainingSec,
                                autoRequestFocus = !isOsdVisible,
                                onFocusInCardChanged = { isNextEpisodeCardFocusedState.value = it },
                                onPlayNext = {
                                    viewModel.playNextEpisode()
                                },
                                onDismiss = {
                                    viewModel.dismissNextEpisodePrompt()
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = endPadding, bottom = bottomPadding)
                            )
                        }

                        // 3. KATMAN -> Şeffaf Kategori & Kanal Menüsü (Canlı TV / Filmler / Diziler)
                        if (isMenuVisible) {
                            val selectedCloudProviderId = activeMediaExtensionId ?: activePlaylist
                                ?.takeIf { it.type.equals(PlaylistType.PLUGIN.name, true) &&
                                    (PluginManager.peekProvider(it.url.orEmpty()) as? CloudStreamCatalogProvider)?.supportsMediaCatalog == true }
                                ?.url
                            val displayedCloudRows = if (selectedCloudProviderId == null) emptyList() else
                                cloudMediaRows.mapNotNull { row ->
                                    val items = row.items.filter { it.providerId.equals(selectedCloudProviderId, true) }
                                    if (items.isEmpty()) null else row.copy(items = items)
                                }
                            val activeMediaExtensionName = extensionSources
                                .firstOrNull { it.id.equals(selectedCloudProviderId, ignoreCase = true) }
                                ?.name
                            val homeScreenContent = @Composable {
                                HomeScreen(
                                    isTv = isTv,
                                    currentSection = currentSection,
                                    onSectionChange = { section -> viewModel.setSection(section) },
                                    // Canlı TV
                                    categories = categoriesList,
                                    allChannels = allChannels,
                                    channelGuideIndex = channelGuideIndex,
                                    m3uSource = m3uSource,
                                    onChannelLoadFailure = viewModel::sendFeedback,
                                    currentChannel = currentChannel,
                                    onChannelClick = { channel ->
                                        if (currentChannel?.id == channel.id) {
                                            // Oynatılan kanala tekrar basıldı: Yayını yenilemeden rehberi kapat ve OSD'yi göster
                                            isMenuVisibleState.value = false
                                            viewModel.triggerOsd(3000L)
                                        } else {
                                            // Farklı bir kanal seçildi: Arka planda yayını başlat ama rehberi açık tut (hızlı zap imkanı)
                                            viewModel.playChannel(channel, showOsd = false)
                                        }
                                    },
                                    // Filmler (VOD)
                                    movieCategories = if (selectedCloudProviderId == null) movieCategories else emptyList(),
                                    movies = if (selectedCloudProviderId == null) movies else emptyList(),
                                    m3uMediaSource = if (selectedCloudProviderId == null) m3uSource?.media else null,
                                    selectedMovieCategory = selectedMovieCategory,
                                    onSelectMovieCategory = { catId -> viewModel.loadMovies(catId) },
                                    onMovieClick = { movie ->
                                        viewModel.openMovieDetails(movie)
                                    },
                                    // Diziler
                                    seriesCategories = if (selectedCloudProviderId == null) seriesCategories else emptyList(),
                                    seriesList = if (selectedCloudProviderId == null) seriesList else emptyList(),
                                    selectedSeriesCategory = selectedSeriesCategory,
                                    onSelectSeriesCategory = { catId -> viewModel.loadSeries(catId) },
                                    onSeriesClick = { series ->
                                        viewModel.selectSeries(series)
                                    },
                                    cloudMediaRows = displayedCloudRows,
                                    continueWatching = continueWatching,
                                    onContinueWatchingClick = { entry ->
                                        reopenCatalogOnDetailsDismiss = false
                                        isMenuVisibleState.value = false
                                        viewModel.resumeMedia(entry) { started ->
                                            if (!started) {
                                                reopenCatalogOnDetailsDismiss = false
                                                isMenuVisibleState.value = true
                                            }
                                        }
                                    },
                                    onRestartContinueWatching = { entry ->
                                        reopenCatalogOnDetailsDismiss = false
                                        isMenuVisibleState.value = false
                                        viewModel.resumeMedia(entry.copy(positionMs = 0L)) { started ->
                                            if (!started) {
                                                reopenCatalogOnDetailsDismiss = false
                                                isMenuVisibleState.value = true
                                            }
                                        }
                                    },
                                    onOpenContinueWatchingDetails = { entry ->
                                        reopenCatalogOnDetailsDismiss = false
                                        viewModel.openResumeDetails(entry)
                                    },
                                    onRemoveContinueWatching = { entry ->
                                        viewModel.removeResumeEntry(entry.target.key)
                                    },
                                    onClearAllContinueWatching = viewModel::clearAllResumeEntries,
                                    cloudMediaLoading = cloudMediaLoading,
                                    mediaOpeningFeedback = mediaOpeningFeedback,
                                    isLoading = isLoading,
                                    cloudMediaPreviews = cloudMediaPreviews,
                                    cloudMediaMorePreviews = cloudMediaMorePreviews,
                                    cloudMediaLoadingRows = cloudMediaLoadingRows,
                                    cloudMediaRowErrors = cloudMediaRowErrors,
                                    cloudMediaHomeError = cloudMediaHomeError,
                                    cloudLiveImportModes = cloudLiveImportModes,
                                    cloudLiveImportStatus = cloudLiveImportStatus,
                                    onCloudLiveImport = viewModel::saveCloudLiveImport,
                                    onMoreCloudPreviews = viewModel::loadMoreCloudPreviews,
                                    onLoadMoreCloudMedia = viewModel::loadMoreCloudMedia,
                                    onCloudMediaClick = viewModel::selectCloudMedia,
                                    mediaSearchState = mediaSearchState,
                                    activeMediaExtensionName = activeMediaExtensionName,
                                    onMediaSearchQueryChange = viewModel::updateMediaSearchQuery,
                                    onMediaSearchScopeChange = viewModel::updateMediaSearchScope,
                                    onMediaSearchSubmit = viewModel::submitMediaSearch,
                                    onMediaSearchDismiss = viewModel::dismissMediaSearchResults,
                                    onMediaSearchChannelClick = { ch ->
                                        viewModel.openSearchedChannel(ch)
                                        isMenuVisibleState.value = false
                                    },
                                    mediaNavigationState = mediaNavigationState,
                                    onUpdateMediaNavigationState = viewModel::updateMediaNavigationState,
                                    onConsumeMediaRestoreFocus = viewModel::consumeMediaRestoreFocus,
                                    onRefreshClick = {
                                        if (currentSection == MainSection.MEDIA && selectedCloudProviderId != null) viewModel.loadCloudMedia(forceRefresh = true)
                                        else viewModel.refreshActivePlaylist(isManual = true)
                                    },
                                    onPlaylistsClick = {
                                        val initialTab = if (currentSection == MainSection.MEDIA) 2 else 0
                                        viewModel.openPlaylistWizard(initialTab)
                                    },
                                    isSourcesFlowActive = isPlaylistWizardVisible || playlistSyncState != null,
                                    isModalDialogOpen = selectedSeriesForDialog != null ||
                                        selectedMovieForDialog != null ||
                                        selectedCloudMediaDetails != null ||
                                        isQualityDialogVisible,
                                    playlists = playlists,
                                    mediaExcludedPlaylistIds = mediaExcludedPlaylistIds,
                                    activePlaylist = activePlaylist,
                                    extensions = extensionSources,
                                    activeExtensionId = activeMediaExtensionId,
                                    onSelectExtension = viewModel::selectInstalledExtension,
                                    onSelectPlaylist = { id ->
                                        viewModel.selectSourcePlaylist(id)
                                    },
                                    onDeletePlaylist = { id ->
                                        viewModel.deletePlaylist(id)
                                    },
                                    demoPlaylistUrl = MainViewModel.DEFAULT_PLAYLIST_URL.takeIf { it.isNotBlank() },
                                    statusMessage = statusMessage,
                                    infoBarStyle = infoBarStyle,
                                    onToggleInfoBarStyle = {
                                        viewModel.toggleInfoBarStyle()
                                        infoBarHudMessage = viewModel.infoBarStyle.value.displayName
                                    },
                                    onDismissMenu = {
                                        isMenuVisibleState.value = false
                                    },
                                )
                            }

                            val containerBg = if (currentSection == MainSection.LIVE_TV && isTv) {
                                Color.Transparent
                            } else {
                                Color.Black.copy(alpha = 0.78f)
                            }

                            if (isTv) {
                                Surface(
                                    modifier = Modifier.fillMaxSize(),
                                    shape = RectangleShape,
                                    colors = SurfaceDefaults.colors(
                                        containerColor = containerBg,
                                    )
                                ) {
                                    homeScreenContent()
                                }
                            } else {
                                MobileSurface(
                                    modifier = Modifier.fillMaxSize(),
                                    color = containerBg
                                ) {
                                    homeScreenContent()
                                }
                            }
                        }

                        AppUpdateHost(isTv)

                        LaunchedEffect(selectedSeriesForDialog, selectedMovieForDialog, selectedCloudMediaDetails) {
                            if (selectedSeriesForDialog == null &&
                                selectedMovieForDialog == null &&
                                selectedCloudMediaDetails == null
                            ) {
                                revealCatalogAfterDetailsDismissIfNeeded(viewModel)
                            }
                        }

                        if (!isMenuVisible && (selectedSeriesForDialog != null || selectedMovieForDialog != null || selectedCloudMediaDetails != null)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF070B12))
                            )
                        }

                        // 4. KATMAN -> Dizi Sezon & Bölüm Seçim Penceresi
                        selectedSeriesForDialog?.let { series ->
                            val seriesResumeKey = "iptv:${activePlaylist?.id.orEmpty()}:series:${
                                if (series.id.startsWith("m3u:")) series.id else series.seriesId
                            }"
                            val seriesResumeEntry = continueWatching.firstOrNull { it.target.key == seriesResumeKey }
                            SeriesEpisodesDialog(
                                series = series,
                                episodes = currentSeriesEpisodes,
                                isLoading = isSeriesDetailsLoading,
                                isTv = isTv,
                                onDismiss = { dismissSeriesDetails(viewModel) },
                                currentPlayingEpisodeId = currentPlayingEpisode?.id,
                                details = selectedSeriesDetails,
                                resumeEntry = seriesResumeEntry,
                            ) { episode ->
                                reopenCatalogOnDetailsDismiss = false
                                viewModel.playEpisode(episode)
                                viewModel.closeSeriesDialog()
                                isMenuVisibleState.value = false
                                Toast.makeText(
                                    this@MainActivity,
                                    AppStrings.get(this@MainActivity, R.string.main_starting_item, episode.title),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }

                        // IPTV Film Bilgi Kartı
                        selectedMovieForDialog?.let { movie ->
                            val movieResumeKey = "iptv:${activePlaylist?.id.orEmpty()}:movie:${movie.id}"
                            val movieResumeEntry = continueWatching.firstOrNull { it.target.key == movieResumeKey }
                            IptvMovieDetailsDialog(
                                movie = movie,
                                details = selectedMovieDetails,
                                isLoading = isMovieDetailsLoading,
                                isTv = isTv,
                                resumeEntry = movieResumeEntry,
                                onDismiss = { dismissMovieDetails(viewModel) },
                                onPlay = {
                                    reopenCatalogOnDetailsDismiss = false
                                    viewModel.playMovie(movie)
                                    isMenuVisibleState.value = false
                                    Toast.makeText(
                                        this@MainActivity,
                                        AppStrings.get(this@MainActivity, R.string.main_playing_item, movie.name),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        }

                        selectedCloudMediaDetails?.let { details ->
                            val cloudResumeKey = com.example.emirtv.player.cloudResumeTarget(details.item).key
                            val cloudResumeEntry = continueWatching.firstOrNull { it.target.key == cloudResumeKey }
                            val playingCloudEpData = details.episodes.firstOrNull { ep ->
                                currentChannel?.id == "${details.item.id}:${ep.season}:${ep.number}"
                            }?.data
                            CloudMediaDetailsDialog(
                                details = details,
                                isTv = isTv,
                                initialSeason = cloudDetailsInitialFocus?.season,
                                initialEpisodeNumber = cloudDetailsInitialFocus?.episodeNumber,
                                currentPlayingEpisodeData = playingCloudEpData,
                                resumeEntry = cloudResumeEntry,
                                openingFeedback = mediaOpeningFeedback,
                                onDismiss = { dismissCloudDetails(viewModel) },
                                onPlay = { episode ->
                                    if (viewModel.playCloudMedia(details, episode)) {
                                        reopenCatalogOnDetailsDismiss = false
                                        isMenuVisibleState.value = false
                                    }
                                },
                                onMediaClick = { recItem ->
                                    viewModel.selectCloudMedia(recItem, pushCurrent = true)
                                }
                            )
                        }

                        // 5. KATMAN -> Modern Tam Ekran Ayarlar ve Kaynak Yönetim Merkezi
                        if (isPlaylistWizardVisible) {
                            val initialSection = pendingSettingsSection ?: when (playlistWizardInitialTab) {
                                2 -> SettingsSection.PLUGINS
                                else -> SettingsSection.IPTV
                            }
                            LaunchedEffect(pendingSettingsSection) {
                                if (pendingSettingsSection != null) {
                                    pendingSettingsSection = null
                                }
                            }
                            val initialIptvSubTab = when (playlistWizardInitialTab) {
                                1, 3, 4 -> com.example.emirtv.ui.screens.settings.IptvSubTab.ADD
                                else -> com.example.emirtv.ui.screens.settings.IptvSubTab.PLAYLISTS
                            }
                            val initialIptvSourceType = when (playlistWizardInitialTab) {
                                1 -> com.example.emirtv.ui.screens.settings.IptvSourceType.M3U
                                3 -> com.example.emirtv.ui.screens.settings.IptvSourceType.XTREAM
                                4 -> com.example.emirtv.ui.screens.settings.IptvSourceType.QR
                                else -> null
                            }
                            val hasDemoPlaylist = com.example.emirtv.data.DemoPlaylistConfig.isEnabled
                            SettingsSourceCenterScreen(
                                isTv = isTv,
                                initialSection = initialSection,
                                initialIptvSubTab = initialIptvSubTab,
                                initialIptvSourceType = initialIptvSourceType,
                                playlists = playlists,
                                activePlaylist = activePlaylist,
                                activeChannelCount = totalChannelCount,
                                adultState = adultAccessState,
                                onAdultToggle = viewModel::requestAdultToggle,
                                onAdultPinChange = viewModel::requestAdultPinChange,
                                onAdultPinDismiss = viewModel.adultAccess::dismiss,
                                onAdultPinSubmit = viewModel::submitAdultPin,
                                activeMediaExtensionId = activeMediaExtensionId,
                                infoBarStyle = infoBarStyle,
                                onToggleInfoBarStyle = {
                                    viewModel.toggleInfoBarStyle()
                                    infoBarHudMessage = viewModel.infoBarStyle.value.displayName
                                },
                                backgroundSourceScanEnabled = backgroundSourceScanEnabled,
                                onToggleBackgroundSourceScan = viewModel::toggleBackgroundSourceScan,
                                phonePortraitAllowed = phonePortraitAllowed,
                                onSetPhonePortraitAllowed = viewModel::setPhonePortraitAllowed,
                                onDismiss = { dismissPlaylistWizard(viewModel) },
                                onSelectPlaylist = { id ->
                                    viewModel.selectSourcePlaylist(id)
                                },
                                onSelectExtension = { providerId ->
                                    viewModel.selectInstalledExtension(providerId)
                                    viewModel.closePlaylistWizard()
                                },
                                onDeletePlaylist = { id ->
                                    viewModel.deletePlaylist(id)
                                },
                                onUpdatePlaylist = { playlist ->
                                    viewModel.updatePlaylist(playlist)
                                },
                                onRefreshPlaylist = {
                                    viewModel.refreshActivePlaylist(isManual = true)
                                },
                                onAddDefaultPlaylist = if (hasDemoPlaylist) {
                                    {
                                        viewModel.startWithDefaultPlaylist()
                                        Toast.makeText(
                                            this@MainActivity,
                                            AppStrings.get(this@MainActivity, R.string.main_setting_up_playlist, com.example.emirtv.data.DemoPlaylistConfig.NAME),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                } else null,
                                demoPlaylistUrl = MainViewModel.DEFAULT_PLAYLIST_URL.takeIf { it.isNotBlank() },
                                onFeedback = { message ->
                                    viewModel.sendFeedback(message)
                                },
                                onUninstallPlugin = { providerId ->
                                    viewModel.uninstallPlugin(providerId)
                                },
                                onPluginInstalled = viewModel::onPluginInstalled,
                                providersTick = pluginTick,
                                onAddPlaylist = { name, type, url, serverUrl, user, pass ->
                                    viewModel.addPlaylist(name, type, url, serverUrl, user, pass)
                                }
                            )
                        }

                        // 6. KATMAN -> İlk Açılış Hoş Geldin Karşılama Ekranı (Onboarding)
                        if (isWelcomeOnboardingVisible) {
                            val hasDemoPlaylist = com.example.emirtv.data.DemoPlaylistConfig.isEnabled
                            WelcomeOnboardingDialog(
                                onDismiss = {
                                    dismissWelcomeOnboarding(viewModel)
                                },
                                onSelectXtream = {
                                    viewModel.closeWelcomeOnboarding()
                                    viewModel.openPlaylistWizard(initialTab = 3)
                                },
                                onSelectM3u = {
                                    viewModel.closeWelcomeOnboarding()
                                    viewModel.openPlaylistWizard(initialTab = 1)
                                },
                                onSelectPluginRepo = {
                                    viewModel.closeWelcomeOnboarding()
                                    viewModel.openPlaylistWizard(initialTab = 2)
                                },
                                onStartWithDefault = if (hasDemoPlaylist) {
                                    {
                                        viewModel.startWithDefaultPlaylist()
                                        Toast.makeText(
                                            this@MainActivity,
                                            AppStrings.get(this@MainActivity, R.string.main_setting_up_playlist, com.example.emirtv.data.DemoPlaylistConfig.NAME),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                } else null,
                                onSelectQrTransfer = if (isTv && !hasDemoPlaylist) {
                                    {
                                        viewModel.closeWelcomeOnboarding()
                                        viewModel.openPlaylistWizard(initialTab = 4)
                                    }
                                } else null,
                            )
                        }

                        // Video Kalitesi / Ses Dili / Altyazı / Hız / Sunucu Seçim Penceresi
                        if (isQualityDialogVisible) {
                            PlayerSettingsDialog(
                                qualityOptions = availableQualityOptions,
                                audioOptions = availableAudioTracks,
                                subtitleOptions = availableSubtitleTracks,
                                currentSpeed = currentPlaybackSpeed,
                                sources = currentChannel?.sources.orEmpty(),
                                sourceScanState = sourceScanState,
                                onScanAllSources = if (viewModel.canScanCurrentSources()) ({ viewModel.scanAllSources() }) else null,
                                onStopSourceScan = viewModel::stopSourceScan,
                                onTestSources = if (viewModel.canTestCurrentSources()) viewModel::testCurrentSources else null,
                                onFindTurkishSources = if (viewModel.canFindTurkishSources(currentChannel)) ({ viewModel.findTurkishSources() }) else null,
                                onDeepScanLiveSources = if (viewModel.canDeepScanLiveSources(currentChannel)) ({ viewModel.deepScanLiveSources() }) else null,
                                isTv = isTv,
                                isVod = isVod,
                                initialTab = playerSettingsInitialTab,
                                currentResolutionLabel = streamDetails?.videoQualityBadge ?: streamDetails?.resolutionLabel,
                                onDismiss = { viewModel.closeQualityDialog() },
                                onSelectQuality = { option -> viewModel.selectQualityOption(option) },
                                onSelectAudio = { option -> viewModel.selectAudioTrack(option) },
                                onSelectSubtitle = { option -> viewModel.selectSubtitleTrack(option) },
                                onSelectSpeed = { speed -> viewModel.setPlaybackSpeed(speed) },
                                onSelectSource = { source -> viewModel.selectStreamSource(source) },
                                subtitleStyle = subtitleStyle,
                                audioDelayMs = audioDelayMs,
                                onSelectSubtitleSize = { size -> viewModel.setSubtitleSize(size) },
                                onSelectSubtitleColor = { color -> viewModel.setSubtitleColor(color) },
                                onSelectSubtitleBackground = { bg -> viewModel.setSubtitleBackground(bg) },
                                onAdjustSubtitleDelay = { delta -> viewModel.adjustSubtitleDelay(delta) },
                                onResetSubtitleDelay = { viewModel.resetSubtitleDelay() },
                                onAdjustAudioDelay = { delta -> viewModel.adjustAudioDelay(delta) },
                                onResetAudioDelay = { viewModel.resetAudioDelay() }
                            )
                        }

                        // 7. KATMAN -> Çalma Listesi & Sağlayıcı Senkronizasyon HUD'ı (En Üst Z-Layer)
                        playlistSyncState?.let { syncState ->
                            PlaylistSyncHud(
                                syncState = syncState,
                                onCancel = if (canCancelPlaylistLoad) ({ viewModel.cancelPlaylistLoad(); Unit }) else null,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }

                        // Görünüm değişince en üstte belirip kaybolan bilgi baloncuğu
                        // (beyaz zeminli sistem mesajı kılığında, renkli yazılı ve simgeli)
                        if (infoBarHudMessage != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 48.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Color.White.copy(alpha = 0.95f))
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = buildAnnotatedString {
                                            withStyle(
                                                style = SpanStyle(
                                                    color = Color(0xFF0091FF),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            ) {
                                                append(androidx.compose.ui.res.stringResource(R.string.main_view_label))
                                            }
                                            withStyle(
                                                style = SpanStyle(
                                                    color = Color.Black,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            ) {
                                                append(androidx.compose.ui.res.stringResource(R.string.main_view_selected, infoBarHudMessage.orEmpty()))
                                            }
                                        },
                                        fontSize = 15.sp
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF00A651),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * TV Donanım / Uzaktan Kumanda Tuş Yakalama Mekanizması:
     * - DPAD_UP / CHANNEL_UP -> Bir sonraki kanala (5 -> 6) zapla
     * - DPAD_DOWN / CHANNEL_DOWN -> Bir önceki kanala (5 -> 4) zapla
     * - DPAD_CENTER / ENTER -> OSD bilgi barını tetikle
     * - DPAD_LEFT -> Yan menüyü aç / VOD'da çoklu dokunuşla geri sar
     * - DPAD_RIGHT -> VOD'da çoklu dokunuşla ileri sar / Canlı TV'de OSD aç
     * - BACK -> Menü açıksa kapat
     */

    override fun onStop() {
        viewModelRef?.flushVodWatchProgress()
        viewModelRef?.onSourceScanBackgrounded()
        viewModelRef?.lockAdultContent()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Uygulama ekrana geldiğinde veya arka plandan açıldığında aktif çalma listesini sessizce yenile
        viewModelRef?.refreshActivePlaylist()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastInteractionTrigger.longValue = System.currentTimeMillis()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        lastInteractionTrigger.longValue = System.currentTimeMillis()
        if (event?.action == KeyEvent.ACTION_DOWN) {
            // ESC tuşunu BACK ile aynı tek-katmanlı BackHandler zincirine bağla;
            // DOWN anında kapatıp UP olayını arkadaki ekrana sızdırma.
            if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (event.repeatCount == 0) {
                    event.startTracking()
                }
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                return super.onKeyDown(keyCode, event)
            }

            val vm = viewModelRef

            // Herhangi bir diyalog penceresi (Onboarding, Sihirbaz, Dizi Seçici) açıkken
            // D-Pad, Enter ve form tuşları doğrudan diyalog içi Compose odak sistemine aktarılmalıdır
            val isDialogOpen = vm?.let {
                (it.isWelcomeOnboardingVisible.value) ||
                (it.isPlaylistWizardVisible.value) ||
                (it.selectedSeriesForDialog.value != null) ||
                (it.selectedMovieForDialog.value != null) ||
                (it.selectedCloudMediaDetails.value != null) ||
                (it.canCancelPlaylistLoad.value && it.playlistSyncState.value != null) ||
                (it.isQualityDialogVisible.value) || (it.adultAccessState.value.mode != null)
            } ?: false

            if (isDialogOpen) {
                return super.onKeyDown(keyCode, event)
            }

            when (keyCode) {
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    if (!isMenuVisibleState.value && vm != null) {
                        if (vm.allChannels.value.isEmpty() && vm.m3uSource.value == null) {
                            return super.onKeyDown(keyCode, event)
                        }
                        // Klasik TV kumandası: CH ^ bir sonraki kanala (5 -> 6) geçer.
                        vm.nextChannel()
                        return true
                    }
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    if (!isMenuVisibleState.value && vm != null) {
                        if (vm.allChannels.value.isEmpty() && vm.m3uSource.value == null) {
                            return super.onKeyDown(keyCode, event)
                        }
                        // Klasik TV kumandası: CH v bir önceki kanala (5 -> 4) geçer.
                        vm.previousChannel()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (!isMenuVisibleState.value && vm != null) {
                        if (vm.isOsdVisible.value && (vm.isCurrentVod || vm.infoBarStyle.value == InfoBarStyle.MODERN)) {
                            return super.onKeyDown(keyCode, event)
                        }
                        if (vm.isCurrentVod && !vm.isOsdVisible.value) {
                            if (vm.isNextEpisodePromptVisible.value && !isPlaybackErrorVisibleState.value) {
                                return super.onKeyDown(keyCode, event)
                            }
                            vm.triggerOsd(4500L)
                            return true
                        }
                        if (vm.allChannels.value.isEmpty() && vm.m3uSource.value == null) {
                            return super.onKeyDown(keyCode, event)
                        }
                        // Klasik TV kumandası: Yukarı tuşu kanal numarasını yükseltir (5 -> 6).
                        vm.nextChannel()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!isMenuVisibleState.value && vm != null) {
                        if (vm.isOsdVisible.value && (vm.isCurrentVod || vm.infoBarStyle.value == InfoBarStyle.MODERN)) {
                            return super.onKeyDown(keyCode, event)
                        }
                        if (vm.isCurrentVod && !vm.isOsdVisible.value) {
                            if (vm.isNextEpisodePromptVisible.value && !isPlaybackErrorVisibleState.value) {
                                return super.onKeyDown(keyCode, event)
                            }
                            vm.triggerOsd(4500L)
                            return true
                        }
                        if (vm.allChannels.value.isEmpty() && vm.m3uSource.value == null) {
                            return super.onKeyDown(keyCode, event)
                        }
                        // Klasik TV kumandası: Aşağı tuşu kanal numarasını düşürür (5 -> 4).
                        vm.previousChannel()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (!isMenuVisibleState.value && vm != null) {
                        if (isPlaybackErrorVisibleState.value && !vm.isOsdVisible.value) {
                            return super.onKeyDown(keyCode, event)
                        }
                        if (vm.allChannels.value.isEmpty() && vm.m3uSource.value == null && vm.currentChannel.value == null) {
                            return super.onKeyDown(keyCode, event)
                        }
                        if (vm.isOsdVisible.value) {
                            return super.onKeyDown(keyCode, event)
                        }
                        if (vm.isNextEpisodePromptVisible.value) {
                            if (isNextEpisodeCardFocusedState.value) {
                                return super.onKeyDown(keyCode, event)
                            }
                            vm.playNextEpisode()
                            return true
                        }
                        // Film/dizide ilk OK yalnızca bilgi ekranını açar; duraklatma ekrandaki tuşla yapılır.
                        vm.triggerOsd(4500L)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!isMenuVisibleState.value && vm != null) {
                        if (vm.isOsdVisible.value || isPlaybackErrorVisibleState.value) {
                            return super.onKeyDown(keyCode, event)
                        }
                        if (vm.isCurrentVod) {
                            vm.accumulateSeek(-10_000L)
                        } else {
                            vm.setSection(if (vm.canReturnToLiveTv()) MainSection.LIVE_TV else MainSection.MEDIA)
                            isMenuVisibleState.value = true
                            vm.hideOsd()
                        }
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!isMenuVisibleState.value && vm != null) {
                        if (vm.isOsdVisible.value || isPlaybackErrorVisibleState.value) {
                            return super.onKeyDown(keyCode, event)
                        }
                        if (vm.isCurrentVod) {
                            vm.accumulateSeek(+10_000L)
                            return true
                        } else {
                            // Canlı yayındayken SAĞ tuş OSD bilgi çubuğunu açar
                            vm.triggerOsd(4500L)
                            return true
                        }
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    vm?.togglePlayPause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    if (vm != null && vm.isCurrentVod) {
                        vm.accumulateSeek(+10_000L)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (vm != null && vm.isCurrentVod) {
                        vm.accumulateSeek(-10_000L)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_TV, KeyEvent.KEYCODE_TV_CONTENTS_MENU -> {
                    if (!isMenuVisibleState.value) {
                        if (vm != null && (vm.isCurrentVod || (vm.currentSection.value == MainSection.MEDIA && vm.isResolvingStream.value))) {
                            handleVodPlayerMenuShortcut(vm)
                        } else {
                            reopenCatalogOnDetailsDismiss = false
                            if (vm != null) {
                                vm.setSection(if (vm.canReturnToLiveTv()) MainSection.LIVE_TV else MainSection.MEDIA)
                            }
                            isMenuVisibleState.value = true
                            vm?.hideOsd()
                        }
                        return true
                    } else {
                        val returningFromMedia = vm != null && vm.currentSection.value == MainSection.MEDIA && !vm.isCurrentVod
                        if (returningFromMedia) {
                            if (!vm!!.canReturnToLiveTv()) return true
                            vm.returnFromMediaCatalogToLiveTv()
                        }
                        isMenuVisibleState.value = false
                        if (returningFromMedia) {
                            vm?.triggerOsd(3000L)
                        } else {
                            vm?.hideOsd()
                        }
                        return true
                    }
                }
                KeyEvent.KEYCODE_INFO -> {
                    vm?.triggerOsd(4500L)
                    return true
                }
                KeyEvent.KEYCODE_PROG_YELLOW, KeyEvent.KEYCODE_WINDOW, KeyEvent.KEYCODE_TV_ZOOM_MODE, 228 -> {
                    vm?.toggleAspectRatio()
                    vm?.triggerOsd(3000L)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && event?.isTracking == true && !event.isCanceled) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun hideSystemBars() {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }
}

