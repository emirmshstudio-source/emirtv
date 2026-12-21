package com.example.emirtv.ui.screens.settings

import androidx.annotation.StringRes
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.ui.theme.EmirCyan
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.R
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.ui.components.TvInputField
import com.example.emirtv.ui.components.TvPrimaryButton
import com.example.emirtv.util.IptvInputParser
import com.example.emirtv.util.ParsedIptvClipboard
import com.example.emirtv.util.onDpadClick

enum class IptvSourceType(
    @get:StringRes val titleResId: Int,
    @get:StringRes val subtitleResId: Int,
    val iconResId: Int? = null,
    val icon: String = ""
) {
    QR(
        titleResId = R.string.settings_iptv_source_qr_title,
        subtitleResId = R.string.settings_iptv_source_qr_subtitle,
        iconResId = R.drawable.ic_link
    ),
    M3U(
        titleResId = R.string.settings_iptv_source_m3u_title,
        subtitleResId = R.string.settings_iptv_source_m3u_subtitle,
        iconResId = R.drawable.ic_link
    ),
    XTREAM(
        titleResId = R.string.settings_iptv_source_xtream_title,
        subtitleResId = R.string.settings_iptv_source_xtream_subtitle,
        iconResId = R.drawable.ic_bolt
    );

    val title: String get() = AppStrings.get(titleResId)
    val subtitle: String get() = AppStrings.get(subtitleResId)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun IptvAddListTab(
    isTv: Boolean,
    onAddPlaylist: (
        name: String,
        type: PlaylistType,
        url: String?,
        serverUrl: String?,
        username: String?,
        password: String?,
    ) -> Unit,
    onFeedback: ((String) -> Unit)? = null,
    onSuccess: () -> Unit,
    leftMenuFocusRequester: FocusRequester? = null,
    initialSourceType: IptvSourceType? = null,
) {
    val availableTypes = remember(isTv) {
        if (isTv) listOf(IptvSourceType.QR, IptvSourceType.M3U, IptvSourceType.XTREAM)
        else listOf(IptvSourceType.M3U, IptvSourceType.XTREAM)
    }
    var selectedSourceType by remember(isTv, initialSourceType) {
        val defaultType = if (isTv) IptvSourceType.QR else IptvSourceType.M3U
        val chosen = initialSourceType?.takeIf { it in availableTypes } ?: defaultType
        mutableStateOf(chosen)
    }

    // M3U Form State
    var m3uName by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }

    // Xtream Form State
    var xcName by remember { mutableStateOf("") }
    var xcServer by remember { mutableStateOf("") }
    var xcUser by remember { mutableStateOf("") }
    var xcPass by remember { mutableStateOf("") }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val phoneLandscape = !isTv &&
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val useTwoColumns = isTv || phoneLandscape
    val useCompactInputs = !isTv
    val compactFieldHeight = 36.dp

    val qrChipFocus = remember { FocusRequester() }
    val m3uChipFocus = remember { FocusRequester() }
    val xtreamChipFocus = remember { FocusRequester() }
    val qrRefreshFocus = remember { FocusRequester() }
    val m3uNameFocus = remember { FocusRequester() }
    val m3uUrlFocus = remember { FocusRequester() }
    val xcNameFocus = remember { FocusRequester() }
    val xcServerFocus = remember { FocusRequester() }
    val xcUserFocus = remember { FocusRequester() }
    val xcPassFocus = remember { FocusRequester() }
    val submitFocus = remember { FocusRequester() }
    val firstFieldFocus = when (selectedSourceType) {
        IptvSourceType.QR -> qrRefreshFocus
        IptvSourceType.M3U -> m3uNameFocus
        IptvSourceType.XTREAM -> xcNameFocus
    }

    fun chipRequesterFor(type: IptvSourceType): FocusRequester = when (type) {
        IptvSourceType.QR -> qrChipFocus
        IptvSourceType.M3U -> m3uChipFocus
        IptvSourceType.XTREAM -> xtreamChipFocus
    }

    fun pasteFromClipboard() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val raw = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
            ?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (raw.isBlank()) {
            onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_clipboard_empty))
            return
        }
        when (val parsed = IptvInputParser.parseClipboardInput(raw)) {
            is ParsedIptvClipboard.Xtream -> {
                val c = parsed.credentials
                xcServer = c.serverUrl
                xcUser = c.username
                xcPass = c.password
                if (xcName.isBlank()) xcName = c.suggestedName
                selectedSourceType = IptvSourceType.XTREAM
                onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_clipboard_xtream_filled))
            }
            is ParsedIptvClipboard.M3u -> {
                m3uUrl = parsed.url
                if (m3uName.isBlank()) m3uName = parsed.suggestedName
                selectedSourceType = IptvSourceType.M3U
                onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_clipboard_m3u_pasted))
            }
            null -> {
                if (selectedSourceType == IptvSourceType.XTREAM) xcServer = raw else m3uUrl = raw
                onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_clipboard_text_pasted))
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (phoneLandscape) 8.dp else 12.dp)
    ) {
        // Kaynak Türü Seçim Çipleri: TV'de [ QR ] [ M3U ] [ Xtream ], Telefonda [ M3U ] [ Xtream ] + [ Panodan Yapıştır ]
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                availableTypes.forEachIndexed { index, type ->
                    val isSelected = type == selectedSourceType
                    val chipFocus = chipRequesterFor(type)
                    val prevChip = availableTypes.getOrNull(index - 1)?.let(::chipRequesterFor)
                    val nextChip = availableTypes.getOrNull(index + 1)?.let(::chipRequesterFor)

                    if (isTv) {
                        var isFocused by remember { mutableStateOf(false) }
                        TvSurface(
                            onClick = { selectedSourceType = type },
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isSelected) Color(0xFF1E3F68) else Color(0xFF131A26),
                                focusedContainerColor = Color(0xFF264F82)
                            ),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                            modifier = Modifier
                                .focusRequester(chipFocus)
                                .onFocusChanged { isFocused = it.isFocused }
                                .focusProperties {
                                    if (prevChip != null) left = prevChip
                                    else if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                    if (nextChip != null) right = nextChip
                                    down = firstFieldFocus
                                }
                                .onDpadClick { selectedSourceType = type }
                                // Turkuaz çerçeve yalnızca kumanda odağıdır; seçim ikon ile gösterilir.
                                .border(
                                    BorderStroke(
                                        if (isFocused) 2.dp else if (isSelected) 1.dp else 0.dp,
                                        if (isFocused) EmirFocusBorder else if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.5f) else Color.Transparent
                                    ),
                                    RoundedCornerShape(8.dp)
                                )
                                .testTag("iptv_source_chip_${type.name}")
                        ) {
                            SourceTypeChipLabel(
                                title = stringResource(type.titleResId),
                                iconResId = type.iconResId,
                                isSelected = isSelected,
                                isFocused = isFocused,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Color(0xFF1E3F68) else Color(0xFF131A26))
                                .border(
                                    1.dp,
                                    if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.5f) else Color.Transparent,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { selectedSourceType = type }
                                .padding(
                                    horizontal = if (phoneLandscape) 12.dp else 13.dp,
                                    vertical = if (phoneLandscape) 6.dp else 7.dp
                                )
                                .testTag("iptv_source_chip_${type.name}")
                        ) {
                            SourceTypeChipLabel(
                                title = stringResource(type.titleResId),
                                iconResId = type.iconResId,
                                isSelected = isSelected,
                                isFocused = false,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
                if (!isTv) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF102A3A))
                            .border(1.dp, EmirCyan.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .clickable { pasteFromClipboard() }
                            .padding(
                                horizontal = if (phoneLandscape) 10.dp else 12.dp,
                                vertical = if (phoneLandscape) 6.dp else 7.dp
                            )
                            .testTag("iptv_paste_clipboard")
                    ) {
                        Text(
                            text = stringResource(R.string.settings_action_paste),
                            color = EmirCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Form İçeriği
        item {
            val fieldSpacing = if (phoneLandscape) 6.dp else if (isTv) 10.dp else 8.dp
            val colSpacing = if (isTv) 12.dp else 10.dp
            val boxPadding = if (isTv) 16.dp else if (phoneLandscape) 10.dp else 12.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(if (isTv) 14.dp else 12.dp))
                    .background(Color(0xFF131A26))
                    .border(1.dp, Color(0xFF24344A), RoundedCornerShape(if (isTv) 14.dp else 12.dp))
                    .padding(boxPadding)
            ) {
                when (selectedSourceType) {
                    IptvSourceType.QR -> {
                        IptvQrTransferPanel(
                            onAddPlaylist = onAddPlaylist,
                            onFeedback = onFeedback,
                            onSuccess = onSuccess,
                            refreshFocusRequester = qrRefreshFocus,
                            upFocusRequester = qrChipFocus,
                            leftMenuFocusRequester = leftMenuFocusRequester,
                        )
                    }

                    IptvSourceType.M3U -> {
                        val cleanM3uUrl = sanitizeUrl(m3uUrl)
                        val cleanM3uName = m3uName.trim().ifBlank {
                            IptvInputParser.suggestPlaylistName(cleanM3uUrl, fallback = stringResource(R.string.settings_iptv_default_list_name))
                        }
                        val detectedXtream = remember(m3uUrl) { IptvInputParser.parseXtreamFromUrl(m3uUrl) }
                        val isM3uValid = cleanM3uUrl.isNotBlank() &&
                                (cleanM3uUrl.startsWith("http://") || cleanM3uUrl.startsWith("https://"))

                        val nameField: @Composable (Modifier) -> Unit = { mod ->
                            AddFormField(
                                value = m3uName, onValueChange = { m3uName = it },
                                label = stringResource(R.string.settings_iptv_field_list_name_optional),
                                placeholder = stringResource(R.string.settings_iptv_field_list_name_placeholder), icon = "tag",
                                compact = useCompactInputs, compactHeight = compactFieldHeight,
                                horizontalDpad = isTv && useTwoColumns, keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                                modifier = mod.focusRequester(m3uNameFocus).focusProperties {
                                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                    if (useTwoColumns) right = m3uUrlFocus
                                    down = if (useTwoColumns) submitFocus else m3uUrlFocus
                                    up = m3uChipFocus
                                },
                            )
                        }
                        val urlField: @Composable (Modifier) -> Unit = { mod ->
                            AddFormField(
                                value = m3uUrl, onValueChange = { m3uUrl = it },
                                label = stringResource(R.string.settings_iptv_field_m3u_url), placeholder = "http://iptv-server.com/playlist.m3u", icon = "link",
                                compact = useCompactInputs, compactHeight = compactFieldHeight,
                                horizontalDpad = isTv && useTwoColumns, keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done,
                                keyboardActions = KeyboardActions(onDone = {
                                    keyboardController?.hide()
                                    focusManager.moveFocus(FocusDirection.Down)
                                }),
                                modifier = mod.focusRequester(m3uUrlFocus).focusProperties {
                                    if (useTwoColumns) left = m3uNameFocus
                                    else if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                    down = submitFocus
                                    up = if (useTwoColumns) m3uChipFocus else m3uNameFocus
                                },
                            )
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(fieldSpacing)
                        ) {
                            if (useTwoColumns) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(colSpacing),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(modifier = Modifier.weight(0.36f)) { nameField(Modifier) }
                                    Box(modifier = Modifier.weight(0.64f)) { urlField(Modifier) }
                                }
                            } else {
                                nameField(Modifier.fillMaxWidth())
                                urlField(Modifier.fillMaxWidth())
                            }

                            if (detectedXtream != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF102A3A))
                                        .border(1.dp, EmirCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_iptv_detected_xtream_hint, detectedXtream.suggestedName),
                                        color = Color(0xFFBAE6FD),
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val switchToXtream: () -> Unit = {
                                        xcServer = detectedXtream.serverUrl
                                        xcUser = detectedXtream.username
                                        xcPass = detectedXtream.password
                                        if (xcName.isBlank()) xcName = m3uName.trim().ifBlank { detectedXtream.suggestedName }
                                        selectedSourceType = IptvSourceType.XTREAM
                                    }
                                    if (isTv) {
                                        var isSwitchFocused by remember { mutableStateOf(false) }
                                        TvSurface(
                                            onClick = switchToXtream,
                                            colors = ClickableSurfaceDefaults.colors(
                                                containerColor = EmirCyan,
                                                focusedContainerColor = Color.White,
                                            ),
                                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                                            modifier = Modifier
                                                .onFocusChanged { isSwitchFocused = it.isFocused }
                                                .onDpadClick(switchToXtream)
                                                .border(
                                                    BorderStroke(
                                                        width = if (isSwitchFocused) 2.dp else 0.dp,
                                                        color = if (isSwitchFocused) EmirFocusBorder else Color.Transparent,
                                                    ),
                                                    RoundedCornerShape(8.dp),
                                                )
                                                .testTag("iptv_switch_to_detected_xtream")
                                        ) {
                                            Text(
                                                text = stringResource(R.string.settings_iptv_transfer_to_xtream),
                                                color = Color(0xFF081018),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(EmirCyan)
                                                .clickable(onClick = switchToXtream)
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                                .testTag("iptv_switch_to_detected_xtream")
                                        ) {
                                            Text(
                                                text = stringResource(R.string.settings_iptv_transfer_to_xtream),
                                                color = Color(0xFF081018),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                            )
                                        }
                                    }
                                }
                            }

                            TvPrimaryButton(
                                text = stringResource(R.string.settings_iptv_add_m3u_button),
                                enabled = isM3uValid,
                                compact = useCompactInputs,
                                modifier = Modifier
                                    .padding(top = if (phoneLandscape) 2.dp else 4.dp)
                                    .focusRequester(submitFocus)
                                    .focusProperties {
                                        if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                        up = if (useTwoColumns) m3uNameFocus else m3uUrlFocus
                                    },
                                onClick = {
                                    onAddPlaylist(
                                        cleanM3uName,
                                        PlaylistType.M3U,
                                        cleanM3uUrl,
                                        null,
                                        null,
                                        null
                                    )
                                    onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_list_added_feedback, cleanM3uName))
                                    onSuccess()
                                }
                            )
                        }
                    }

                    IptvSourceType.XTREAM -> {
                        val cleanXcServer = sanitizeUrl(xcServer)
                        val cleanXcName = xcName.trim().ifBlank {
                            IptvInputParser.suggestPlaylistName(cleanXcServer, fallback = stringResource(R.string.settings_iptv_default_xtream_name))
                        }
                        val cleanXcUser = xcUser.trim()
                        val cleanXcPass = xcPass.trim()
                        val isXcValid = cleanXcServer.isNotBlank() &&
                                cleanXcUser.isNotBlank() &&
                                cleanXcPass.isNotBlank()

                        val nameField: @Composable (Modifier) -> Unit = { mod ->
                            AddFormField(
                                value = xcName, onValueChange = { xcName = it },
                                label = stringResource(R.string.settings_iptv_field_provider_name_optional),
                                placeholder = stringResource(R.string.settings_iptv_field_provider_name_placeholder), icon = "tag",
                                compact = useCompactInputs, compactHeight = compactFieldHeight,
                                horizontalDpad = isTv && useTwoColumns, keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                                modifier = mod.focusRequester(xcNameFocus).focusProperties {
                                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                    if (useTwoColumns) right = xcServerFocus
                                    down = if (useTwoColumns) xcUserFocus else xcServerFocus
                                    up = xtreamChipFocus
                                },
                            )
                        }
                        val serverField: @Composable (Modifier) -> Unit = { mod ->
                            AddFormField(
                                value = xcServer,
                                onValueChange = { incoming ->
                                    val parsed = IptvInputParser.parseXtreamFromUrl(incoming)
                                    if (parsed != null) {
                                        xcServer = parsed.serverUrl
                                        if (xcUser.isBlank()) xcUser = parsed.username
                                        if (xcPass.isBlank()) xcPass = parsed.password
                                        if (xcName.isBlank()) xcName = parsed.suggestedName
                                    } else {
                                        xcServer = incoming
                                    }
                                },
                                label = stringResource(R.string.settings_iptv_field_server_url_port), placeholder = "http://iptv-server.com:8080", icon = "globe",
                                compact = useCompactInputs, compactHeight = compactFieldHeight,
                                horizontalDpad = isTv && useTwoColumns, keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                                modifier = mod.focusRequester(xcServerFocus).focusProperties {
                                    if (useTwoColumns) left = xcNameFocus
                                    else if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                    down = if (useTwoColumns) xcPassFocus else xcUserFocus
                                    up = if (useTwoColumns) xtreamChipFocus else xcNameFocus
                                },
                            )
                        }
                        val userField: @Composable (Modifier) -> Unit = { mod ->
                            AddFormField(
                                value = xcUser, onValueChange = { xcUser = it },
                                label = stringResource(R.string.settings_iptv_field_username),
                                placeholder = stringResource(R.string.settings_iptv_field_username_placeholder), icon = "user",
                                compact = useCompactInputs, compactHeight = compactFieldHeight,
                                horizontalDpad = isTv && useTwoColumns, keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                                modifier = mod.focusRequester(xcUserFocus).focusProperties {
                                    if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                    if (useTwoColumns) right = xcPassFocus
                                    down = if (useTwoColumns) submitFocus else xcPassFocus
                                    up = if (useTwoColumns) xcNameFocus else xcServerFocus
                                },
                            )
                        }
                        val passField: @Composable (Modifier) -> Unit = { mod ->
                            AddFormField(
                                value = xcPass, onValueChange = { xcPass = it },
                                label = stringResource(R.string.settings_iptv_field_password),
                                placeholder = stringResource(R.string.settings_iptv_field_password_placeholder), icon = "lock",
                                isPassword = true, compact = useCompactInputs, compactHeight = compactFieldHeight,
                                horizontalDpad = isTv && useTwoColumns, keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                                keyboardActions = KeyboardActions(onDone = {
                                    keyboardController?.hide()
                                    focusManager.moveFocus(FocusDirection.Down)
                                }),
                                modifier = mod.focusRequester(xcPassFocus).focusProperties {
                                    if (useTwoColumns) left = xcUserFocus
                                    else if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                    down = submitFocus
                                    up = if (useTwoColumns) xcServerFocus else xcUserFocus
                                },
                            )
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(fieldSpacing)
                        ) {
                            if (useTwoColumns) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(colSpacing),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(modifier = Modifier.weight(1f)) { nameField(Modifier) }
                                    Box(modifier = Modifier.weight(1f)) { serverField(Modifier) }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(colSpacing),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(modifier = Modifier.weight(1f)) { userField(Modifier) }
                                    Box(modifier = Modifier.weight(1f)) { passField(Modifier) }
                                }
                            } else {
                                nameField(Modifier.fillMaxWidth())
                                serverField(Modifier.fillMaxWidth())
                                userField(Modifier.fillMaxWidth())
                                passField(Modifier.fillMaxWidth())
                            }

                            TvPrimaryButton(
                                text = stringResource(R.string.settings_iptv_add_xtream_button),
                                enabled = isXcValid,
                                compact = useCompactInputs,
                                modifier = Modifier
                                    .padding(top = if (phoneLandscape) 2.dp else 4.dp)
                                    .focusRequester(submitFocus)
                                    .focusProperties {
                                        if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                                        up = if (useTwoColumns) xcUserFocus else xcPassFocus
                                    },
                                onClick = {
                                    onAddPlaylist(
                                        cleanXcName,
                                        PlaylistType.XTREAM,
                                        null,
                                        cleanXcServer,
                                        cleanXcUser,
                                        cleanXcPass
                                    )
                                    onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_xtream_connected_feedback, cleanXcName))
                                    onSuccess()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddFormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    icon: String,
    compact: Boolean,
    compactHeight: androidx.compose.ui.unit.Dp,
    horizontalDpad: Boolean,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
) {
    TvInputField(
        value = value,
        onValueChange = onValueChange,
        emphasized = !compact,
        compact = compact,
        compactHeight = if (compact) compactHeight else null,
        tvNavigation = horizontalDpad || !compact,
        horizontalDpadNavigation = horizontalDpad,
        label = label,
        placeholder = placeholder,
        icon = icon,
        isPassword = isPassword,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = keyboardActions,
        modifier = modifier,
    )
}

@Composable
private fun SourceTypeChipLabel(
    title: String,
    iconResId: Int?,
    isSelected: Boolean,
    isFocused: Boolean,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (iconResId != null) {
            Icon(
                painter = painterResource(iconResId),
                contentDescription = null,
                tint = if (isSelected) EmirCyan else if (isFocused) Color.White else Color(0xFFA0B3CC),
                modifier = Modifier.size(14.dp)
            )
        } else if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(R.string.settings_state_selected),
                tint = EmirCyan,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = title,
            color = if (isSelected || isFocused) Color.White else Color(0xFFA0B3CC),
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontSize = fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun sanitizeUrl(input: String): String {
    return com.example.emirtv.util.normalizeIptvUrl(input)
}
