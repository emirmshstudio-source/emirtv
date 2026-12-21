package com.example.emirtv.ui.components

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.annotation.StringRes
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.util.onDpadClick
import kotlinx.coroutines.delay


enum class ProviderType(
    @get:StringRes val titleResId: Int,
    val iconText: String = "",
    val iconResId: Int? = null,
) {
    PLUGINS(R.string.wizard_tab_plugins, iconResId = R.drawable.ic_extension),
    M3U(R.string.wizard_tab_m3u, iconResId = R.drawable.ic_link),
    XTREAM(R.string.wizard_tab_xtream, iconResId = R.drawable.ic_bolt);

    val title: String
        get() = AppStrings.get(titleResId)
}

internal fun sanitizeUrl(input: String): String {
    return com.example.emirtv.util.normalizeIptvUrl(input)
}

/**
 * Hafifletilmiş "Yeni Kaynak Ekle" Diyaloğu.
 * Listeler doğrudan ana ekrandaki PlaylistPickerBar'a taşındığı için bu pencere
 * yalnızca yeni sağlayıcı / eklenti kurulumu için optimize edilmiştir.
 */
@Composable
fun PlaylistWizardDialog(
    playlists: List<PlaylistEntity>,
    activePlaylist: PlaylistEntity?,
    activeMediaExtensionId: String? = null,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onSelectPlaylist: (String) -> Unit = {},
    onSelectExtension: ((String) -> Unit)? = null,
    onDeletePlaylist: (String) -> Unit = {},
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
) {
    var selectedProvider by remember(initialTab) {
        mutableStateOf(
            when (initialTab) {
                1 -> ProviderType.M3U
                2 -> ProviderType.XTREAM
                else -> ProviderType.PLUGINS
            }
        )
    }

    val tabFocusRequesters = remember { List(ProviderType.entries.size) { FocusRequester() } }
    val closeFocusRequester = remember { FocusRequester() }

    val m3uFirstFieldFocusRequester = remember { FocusRequester() }
    val xcFirstFieldFocusRequester = remember { FocusRequester() }
    val pluginsFirstFieldFocusRequester = remember { FocusRequester() }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Açılışta aktif sekmeye odaklan
    LaunchedEffect(Unit) {
        delay(50)
        try {
            val targetIdx = ProviderType.entries.indexOf(selectedProvider).coerceAtLeast(0)
            tabFocusRequesters.getOrNull(targetIdx)?.requestFocus()
        } catch (_: Exception) {}
    }

    var m3uName by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }

    var xcName by remember { mutableStateOf("") }
    var xcServer by remember { mutableStateOf("") }
    var xcUser by remember { mutableStateOf("") }
    var xcPass by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 660.dp)
                .fillMaxWidth(0.95f)
                .heightIn(max = 720.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF131A26), Color(0xFF0C1018))
                    )
                )
                .border(1.2.dp, Color(0xFF2B3C54), RoundedCornerShape(18.dp))
                .onPreviewKeyEvent { event ->
                    val isEscape = event.key == Key.Escape ||
                        event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE
                    if (isEscape) {
                        if (event.type == KeyEventType.KeyUp) onDismiss()
                        true
                    } else false
                }
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Üst Başlık ve Kapat Butonu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.wizard_title),
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.wizard_subtitle),
                            color = Color(0xFF8897AE),
                            fontSize = 11.5.sp
                        )
                    }

                    var isCloseFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCloseFocused) Color.White.copy(alpha = 0.15f) else Color(0xFF131A26))
                            .border(
                                width = if (isCloseFocused) 2.dp else 1.dp,
                                color = if (isCloseFocused) EmirFocusBorder else Color(0xFF26354A),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .focusRequester(closeFocusRequester)
                            .focusProperties {
                                val currentIdx = ProviderType.entries.indexOf(selectedProvider).coerceAtLeast(0)
                                down = tabFocusRequesters.getOrElse(currentIdx) { FocusRequester.Cancel }
                            }
                            .onFocusChanged { isCloseFocused = it.isFocused }
                            .focusable()
                            .onDpadClick { onDismiss() }
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.wizard_close),
                            tint = if (isCloseFocused) Color.White else Color(0xFF8E9EB5),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 3 Sağlayıcı Sekmesi: [ 🔌 Eklentiler ] [ 🔗 M3U ] [ ⚡ Xtream ]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0A0E15))
                        .border(1.dp, Color(0xFF1E2838), RoundedCornerShape(12.dp))
                        .padding(4.dp)
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProviderType.entries.forEachIndexed { index, provider ->
                        val isSelected = (selectedProvider == provider)
                        var isFocused by remember { mutableStateOf(false) }

                        val tabBg = remember(isSelected, isFocused) {
                            when {
                                isSelected -> Color(0xFF00E5FF).copy(alpha = 0.20f)
                                isFocused -> Color(0xFF1E293B)
                                else -> Color.Transparent
                            }
                        }
                        val tabBorderColor = when {
                            isFocused -> EmirFocusBorder
                            isSelected -> Color(0xFF00E5FF).copy(alpha = 0.35f)
                            else -> Color.Transparent
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(tabBg)
                                .border(
                                    width = if (isFocused) 2.dp else if (isSelected) 1.dp else 0.dp,
                                    color = tabBorderColor,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .focusRequester(tabFocusRequesters[index])
                                .focusProperties {
                                    up = closeFocusRequester
                                    if (isSelected) {
                                        when (provider) {
                                            ProviderType.M3U -> down = m3uFirstFieldFocusRequester
                                            ProviderType.XTREAM -> down = xcFirstFieldFocusRequester
                                            ProviderType.PLUGINS -> down = pluginsFirstFieldFocusRequester
                                        }
                                    }
                                }
                                .onFocusChanged { isFocused = it.isFocused }
                                .focusable()
                                .testTag("playlist_wizard_tab_${provider.name}")
                                .onDpadClick { selectedProvider = provider }
                                .clickable { selectedProvider = provider },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (provider.iconResId != null) {
                                    Icon(
                                        painter = painterResource(id = provider.iconResId),
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = when {
                                            isFocused -> Color.White
                                            isSelected -> Color(0xFF00E5FF)
                                            else -> Color(0xFF8E9EB5)
                                        }
                                    )
                                } else if (provider.iconText.isNotEmpty()) {
                                    Text(text = provider.iconText, fontSize = 13.sp)
                                }
                                Text(
                                    text = stringResource(provider.titleResId),
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                                    color = when {
                                        isFocused -> Color.White
                                        isSelected -> Color(0xFF00E5FF)
                                        else -> Color(0xFF8E9EB5)
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Sekme İçerikleri
                when (selectedProvider) {
                    ProviderType.PLUGINS -> {
                        // Eklentiler & Sağlayıcılar (CloudStream Motoru)
                        PluginExtensionTabContent(
                            playlists = playlists,
                            activePlaylist = activePlaylist,
                            activeMediaExtensionId = activeMediaExtensionId,
                            onSelectPlaylist = onSelectPlaylist,
                            onSelectExtension = onSelectExtension,
                            onFeedback = onFeedback,
                            onUninstallPlugin = onUninstallPlugin,
                            onPluginInstalled = onPluginInstalled,
                            providersTick = providersTick,
                            firstItemFocusRequester = pluginsFirstFieldFocusRequester,
                            onAddPlaylist = onAddPlaylist
                        )
                    }
                    ProviderType.M3U -> {
                        // M3U Çalma Listesi Formu
                        val cleanM3uUrl = sanitizeUrl(m3uUrl)
                        val defaultM3uName = stringResource(R.string.wizard_m3u_default_name)
                        val cleanM3uName = m3uName.trim().ifBlank {
                            com.example.emirtv.util.IptvInputParser.suggestPlaylistName(cleanM3uUrl, fallback = defaultM3uName)
                        }
                        val isM3uValid = cleanM3uUrl.startsWith("http://", true) || cleanM3uUrl.startsWith("https://", true)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                        ) {
                            TvInputField(
                                value = m3uName,
                                onValueChange = { m3uName = it },
                                label = stringResource(R.string.wizard_m3u_name_label),
                                placeholder = stringResource(R.string.wizard_name_placeholder_auto),
                                icon = "tag",
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Text,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                                modifier = Modifier.focusRequester(m3uFirstFieldFocusRequester)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            TvInputField(
                                value = m3uUrl,
                                onValueChange = { m3uUrl = it },
                                label = stringResource(R.string.wizard_m3u_url_label),
                                placeholder = "http://iptv-server.com/playlist.m3u",
                                icon = "link",
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = {
                                    keyboardController?.hide()
                                    focusManager.moveFocus(FocusDirection.Down)
                                })
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            TvPrimaryButton(
                                text = stringResource(R.string.wizard_m3u_submit),
                                enabled = isM3uValid,
                                onClick = {
                                    onAddPlaylist(
                                        cleanM3uName,
                                        PlaylistType.M3U,
                                        cleanM3uUrl,
                                        null,
                                        null,
                                        null
                                    )
                                }
                            )
                        }
                    }
                    ProviderType.XTREAM -> {
                        // Xtream Codes API Formu
                        val cleanXcServer = sanitizeUrl(xcServer)
                        val defaultXcName = stringResource(R.string.wizard_xtream_default_name)
                        val cleanXcName = xcName.trim().ifBlank {
                            com.example.emirtv.util.IptvInputParser.suggestPlaylistName(cleanXcServer, fallback = defaultXcName)
                        }
                        val cleanXcUser = xcUser.trim()
                        val cleanXcPass = xcPass.trim()
                        val isXcValid = (cleanXcServer.startsWith("http://", true) || cleanXcServer.startsWith("https://", true)) &&
                                cleanXcUser.isNotBlank() &&
                                cleanXcPass.isNotBlank()

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                        ) {
                            TvInputField(
                                value = xcName,
                                onValueChange = { xcName = it },
                                label = stringResource(R.string.wizard_xtream_name_label),
                                placeholder = stringResource(R.string.wizard_name_placeholder_auto),
                                icon = "tag",
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Text,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                                modifier = Modifier.focusRequester(xcFirstFieldFocusRequester)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TvInputField(
                                value = xcServer,
                                onValueChange = { incoming ->
                                    val parsed = com.example.emirtv.util.IptvInputParser.parseXtreamFromUrl(incoming)
                                    if (parsed != null) {
                                        xcServer = parsed.serverUrl
                                        if (xcUser.isBlank()) xcUser = parsed.username
                                        if (xcPass.isBlank()) xcPass = parsed.password
                                        if (xcName.isBlank()) xcName = parsed.suggestedName
                                    } else {
                                        xcServer = incoming
                                    }
                                },
                                label = stringResource(R.string.wizard_xtream_server_label),
                                placeholder = "http://iptv-server.com:8080",
                                icon = "globe",
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TvInputField(
                                value = xcUser,
                                onValueChange = { xcUser = it },
                                label = stringResource(R.string.wizard_xtream_username_label),
                                placeholder = stringResource(R.string.wizard_xtream_username_placeholder),
                                icon = "user",
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Text,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TvInputField(
                                value = xcPass,
                                onValueChange = { xcPass = it },
                                label = stringResource(R.string.wizard_xtream_password_label),
                                placeholder = stringResource(R.string.wizard_xtream_password_placeholder),
                                icon = "lock",
                                isPassword = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = {
                                    keyboardController?.hide()
                                    focusManager.moveFocus(FocusDirection.Down)
                                })
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            TvPrimaryButton(
                                text = stringResource(R.string.wizard_xtream_submit),
                                enabled = isXcValid,
                                onClick = {
                                    onAddPlaylist(
                                        cleanXcName,
                                        PlaylistType.XTREAM,
                                        null,
                                        cleanXcServer,
                                        cleanXcUser,
                                        cleanXcPass
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
