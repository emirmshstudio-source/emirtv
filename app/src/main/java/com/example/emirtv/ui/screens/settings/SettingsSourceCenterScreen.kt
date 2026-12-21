package com.example.emirtv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import android.content.res.Configuration
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.model.InfoBarStyle
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.ui.components.PlaylistWizardDialog
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsSourceCenterScreen(
    isTv: Boolean,
    initialSection: SettingsSection = SettingsSection.IPTV,
    playlists: List<PlaylistEntity>,
    activePlaylist: PlaylistEntity?,
    activeChannelCount: Int,
    adultState: com.example.emirtv.parental.AdultAccessState = com.example.emirtv.parental.AdultAccessState(),
    onAdultToggle: () -> Unit = {},
    onAdultPinChange: () -> Unit = {},
    onAdultPinDismiss: () -> Unit = {},
    onAdultPinSubmit: (String, String) -> Unit = { _, _ -> },
    activeMediaExtensionId: String? = null,
    infoBarStyle: InfoBarStyle = InfoBarStyle.COMPACT,
    onToggleInfoBarStyle: () -> Unit = {},
    backgroundSourceScanEnabled: Boolean = false,
    onToggleBackgroundSourceScan: () -> Unit = {},
    phonePortraitAllowed: Boolean = false,
    onSetPhonePortraitAllowed: (Boolean) -> Unit = {},
    onDismiss: () -> Unit,
    onSelectPlaylist: (String) -> Unit = {},
    onSelectExtension: ((String) -> Unit)? = null,
    onDeletePlaylist: (String) -> Unit = {},
    onUpdatePlaylist: ((PlaylistEntity) -> Unit)? = null,
    onRefreshPlaylist: (() -> Unit)? = null,
    onAddDefaultPlaylist: (() -> Unit)? = null,
    demoPlaylistUrl: String? = null,
    onAddPlaylist: (
        name: String,
        type: PlaylistType,
        url: String?,
        serverUrl: String?,
        username: String?,
        password: String?,
    ) -> Unit,
    onFeedback: ((String) -> Unit)? = null,
    onUninstallPlugin: ((providerId: String) -> Unit)? = null,
    onPluginInstalled: (() -> Unit)? = null,
    providersTick: Int = 0,
    modifier: Modifier = Modifier,
    initialIptvSubTab: IptvSubTab = IptvSubTab.PLAYLISTS,
    initialIptvSourceType: IptvSourceType? = null,
) {
    val phoneLandscape = !isTv &&
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val sideNavigation = isTv || phoneLandscape
    var currentSection by remember { mutableStateOf(initialSection) }
    var isAddWizardOpen by remember { mutableStateOf(false) }

    val closeButtonFocusRequester = remember { FocusRequester() }
    val sectionFocusRequesters = remember { List(SettingsSection.entries.size) { FocusRequester() } }
    val contentFirstFocusRequester = remember { FocusRequester() }

    BackHandler(enabled = true) {
        if (isAddWizardOpen) {
            isAddWizardOpen = false
        } else {
            onDismiss()
        }
    }

    // Gerçek zamanlı saat
    var currentTimeString by remember {
        mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()))
    }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeString = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            delay(30000)
        }
    }

    // Açılışta aktif sekme butonuna odaklan
    LaunchedEffect(Unit) {
        if (!isTv) return@LaunchedEffect
        delay(60)
        try {
            val idx = SettingsSection.entries.indexOf(currentSection).coerceAtLeast(0)
            sectionFocusRequesters.getOrNull(idx)?.requestFocus()
        } catch (_: Exception) {}
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0F1522), Color(0xFF070A10))
                )
            )
            // Ayarlar ana ekranın üstünde aynı pencerede çizilir; D-Pad odağın
            // arkadaki görünmeyen ana ekran öğelerine kaçmasına izin verilmez.
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .onPreviewKeyEvent { event ->
                val isEscape = event.key == Key.Escape ||
                    event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE
                if (isEscape) {
                    if (event.type == KeyEventType.KeyUp) {
                        if (isAddWizardOpen) isAddWizardOpen = false else onDismiss()
                    }
                    true
                } else false
            }
            .testTag("settings_source_center_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!sideNavigation) {
                SettingsNavigation(
                    isTv = false,
                    selected = currentSection,
                    requesters = sectionFocusRequesters,
                    contentFocusRequester = contentFirstFocusRequester,
                    closeFocusRequester = closeButtonFocusRequester,
                    clockText = currentTimeString,
                    onClose = onDismiss,
                    onFocused = {},
                    onSelect = { currentSection = it }
                )
            }

            // ==========================================
            // 2. 2 BÖLMELİ GÖVDE (SPLIT-PANE BODY)
            // ==========================================
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (sideNavigation) {
                    SettingsNavigation(
                        isTv = isTv,
                        vertical = true,
                        selected = currentSection,
                        requesters = sectionFocusRequesters,
                        contentFocusRequester = contentFirstFocusRequester,
                        closeFocusRequester = closeButtonFocusRequester,
                        clockText = currentTimeString,
                        onClose = onDismiss,
                        onFocused = { currentSection = it },
                        onSelect = { currentSection = it }
                    )
                }

                // SAĞ SÜTUN: Seçili Bölümün Detay ve Kartları
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(Color(0xFF0B1017))
                        // Yan menü düzeninde sağ içerik soldaki ilk sekme (Canlı TV) ile
                        // aynı dikey başlangıç çizgisine hizalanır; geri + saat satırının
                        // hizasından aşağıda, düzenli başlar.
                        .then(if (sideNavigation) Modifier.padding(top = 24.dp) else Modifier)
                        // İçeriğin en altında AŞAĞI'ya basmak odağı soldaki menünün
                        // alt öğesine kaçırıp bölümü değiştiriyordu; aşağı çıkış engellenir.
                        .focusProperties {
                            onExit = {
                                if (requestedFocusDirection == FocusDirection.Down) cancelFocusChange()
                            }
                        }
                        .focusGroup()
                ) {
                    val activeSectionRequester = sectionFocusRequesters.getOrNull(
                        SettingsSection.entries.indexOf(currentSection).coerceAtLeast(0)
                    )

                    when (currentSection) {
                        SettingsSection.IPTV -> {
                            IptvManagementSection(
                                isTv = isTv,
                                playlists = playlists,
                                activePlaylist = activePlaylist,
                                activeChannelCount = activeChannelCount,
                                adultState = adultState, onAdultToggle = onAdultToggle,
                                onAdultPinChange = onAdultPinChange, onAdultPinDismiss = onAdultPinDismiss,
                                onAdultPinSubmit = onAdultPinSubmit,
                                onSelectPlaylist = onSelectPlaylist,
                                onDeletePlaylist = onDeletePlaylist,
                                onUpdatePlaylist = onUpdatePlaylist,
                                onRefreshPlaylist = onRefreshPlaylist,
                                onAddPlaylist = onAddPlaylist,
                                onAddDefaultPlaylist = onAddDefaultPlaylist,
                                demoPlaylistUrl = demoPlaylistUrl,
                                onFeedback = onFeedback,
                                onOpenAddWizard = { isAddWizardOpen = true },
                                firstItemFocusRequester = contentFirstFocusRequester,
                                providersTick = providersTick,
                                leftMenuFocusRequester = activeSectionRequester,
                                initialSubTab = initialIptvSubTab,
                                initialAddSourceType = initialIptvSourceType,
                            )
                        }
                        SettingsSection.PLUGINS -> {
                            PluginManagementSection(
                                isTv = isTv,
                                playlists = playlists,
                                activePlaylist = activePlaylist,
                                activeMediaExtensionId = activeMediaExtensionId,
                                onSelectPlaylist = onSelectPlaylist,
                                onSelectExtension = onSelectExtension,
                                onFeedback = onFeedback,
                                onUninstallPlugin = onUninstallPlugin,
                                onPluginInstalled = onPluginInstalled,
                                providersTick = providersTick,
                                onAddPlaylist = onAddPlaylist,
                                firstItemFocusRequester = contentFirstFocusRequester,
                                leftMenuFocusRequester = activeSectionRequester
                            )
                        }
                        SettingsSection.APPLICATION -> {
                            com.example.emirtv.ui.components.AppUpdateSettings(
                                isTv = isTv,
                                firstItemModifier = Modifier.focusRequester(contentFirstFocusRequester).focusProperties {
                                    if (activeSectionRequester != null) left = activeSectionRequester
                                },
                                leftMenuFocusRequester = activeSectionRequester,
                                extraContent = {
                                    AppLanguageSettingCard(
                                        isTv = isTv,
                                        leftMenuFocusRequester = activeSectionRequester,
                                    )
                                    if (!isTv) {
                                        PhoneOrientationSettingCard(
                                            phonePortraitAllowed = phonePortraitAllowed,
                                            onSetPhonePortraitAllowed = onSetPhonePortraitAllowed,
                                        )
                                    }
                                },
                            )
                        }
                        SettingsSection.PLAYER -> {
                            PlayerSettingsSection(
                                isTv = isTv,
                                infoBarStyle = infoBarStyle,
                                onToggleInfoBarStyle = onToggleInfoBarStyle,
                                backgroundSourceScanEnabled = backgroundSourceScanEnabled,
                                onToggleBackgroundSourceScan = onToggleBackgroundSourceScan,
                                firstItemFocusRequester = contentFirstFocusRequester,
                                leftMenuFocusRequester = activeSectionRequester
                            )
                        }
                    }
                }
            }
        }

        // Yeni IPTV Listesi Ekleme Sihirbazı (Gerektiğinde açılır)
        if (isAddWizardOpen) {
            PlaylistWizardDialog(
                initialTab = 1, // M3U sekmesiyle aç
                playlists = playlists,
                activePlaylist = activePlaylist,
                activeMediaExtensionId = activeMediaExtensionId,
                onDismiss = { isAddWizardOpen = false },
                onSelectPlaylist = onSelectPlaylist,
                onSelectExtension = onSelectExtension,
                onDeletePlaylist = onDeletePlaylist,
                onAddDefaultPlaylist = onAddDefaultPlaylist,
                demoPlaylistUrl = demoPlaylistUrl,
                onFeedback = onFeedback,
                onUninstallPlugin = onUninstallPlugin,
                onPluginInstalled = onPluginInstalled,
                providersTick = providersTick,
                onAddPlaylist = { name, type, url, serverUrl, user, pass ->
                    onAddPlaylist(name, type, url, serverUrl, user, pass)
                    isAddWizardOpen = false
                }
            )
        }
    }
}
