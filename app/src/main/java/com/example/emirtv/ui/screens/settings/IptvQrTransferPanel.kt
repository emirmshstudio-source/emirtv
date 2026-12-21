package com.example.emirtv.ui.screens.settings

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.PlaylistType
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.LocalPlaylistTransferServer
import com.example.emirtv.util.onDpadClick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * TV kumandasıyla uzun adres yazmayı ortadan kaldıran yerel Wi-Fi QR aktarım paneli.
 * Yalnızca bu panel ekrandayken hafif bir yerel sunucu çalışır; kapatıldığında anında durdurulur.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun IptvQrTransferPanel(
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
    refreshFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    leftMenuFocusRequester: FocusRequester? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sessionNonce by remember { mutableIntStateOf(0) }
    var transferUrl by remember { mutableStateOf<String?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var receivedName by remember { mutableStateOf<String?>(null) }

    DisposableEffect(sessionNonce) {
        errorText = null
        receivedName = null
        val server = LocalPlaylistTransferServer(
            onReceived = { transferred ->
                scope.launch(Dispatchers.Main) {
                    receivedName = transferred.name
                    onAddPlaylist(
                        transferred.name,
                        transferred.type,
                        transferred.url,
                        transferred.serverUrl,
                        transferred.username,
                        transferred.password,
                    )
                    onFeedback?.invoke(AppStrings.get(context, R.string.settings_iptv_qr_added_feedback, transferred.name))
                    onSuccess()
                }
            }
        )
        val started = server.start()
        started.onSuccess { url ->
            transferUrl = url
            qrBitmap = runCatching { LocalPlaylistTransferServer.generateQrBitmap(url, sizePx = 420) }.getOrNull()
        }.onFailure { err ->
            transferUrl = null
            qrBitmap = null
            errorText = err.message ?: AppStrings.get(context, R.string.settings_qr_server_start_failed)
        }
        onDispose {
            server.stop()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("iptv_qr_transfer_panel"),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Sol: Beyaz çerçeveli net QR kod kutusu
        Box(
            modifier = Modifier
                .size(196.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (qrBitmap != null) Color.White else Color(0xFF0E1420))
                .border(1.dp, Color(0xFF2B3D57), RoundedCornerShape(14.dp))
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = qrBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.settings_iptv_qr_image_cd),
                    modifier = Modifier.size(176.dp).testTag("iptv_qr_image"),
                )
            } else {
                Text(
                    text = errorText ?: stringResource(R.string.settings_qr_preparing),
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                )
            }
        }

        // Sağ: 3 adımlı kısa yönerge + yerel adres + Yeni Kod düğmesi
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_iptv_qr_title),
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.settings_iptv_qr_instructions),
                color = Color(0xFFCBD5E1),
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )

            val activeUrl = transferUrl
            if (activeUrl != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0B1017))
                        .border(1.dp, Color(0xFF263850), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = activeUrl,
                        color = EmirCyan,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("iptv_qr_url"),
                    )
                }
            }

            Text(
                text = when {
                    receivedName != null -> stringResource(R.string.settings_iptv_qr_received_loading, receivedName!!)
                    errorText != null -> errorText!!
                    else -> stringResource(R.string.settings_iptv_qr_waiting)
                },
                color = when {
                    receivedName != null -> Color(0xFF00E676)
                    errorText != null -> Color(0xFFFF8A80)
                    else -> Color(0xFF8EA4BE)
                },
                fontSize = 12.sp,
            )

            Spacer(modifier = Modifier.height(2.dp))

            var isRefreshFocused by remember { mutableStateOf(false) }
            TvSurface(
                onClick = { sessionNonce++ },
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color(0xFF1A2434),
                    focusedContainerColor = Color(0xFF1E3F68),
                ),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                modifier = Modifier
                    .focusRequester(refreshFocusRequester)
                    .onFocusChanged { isRefreshFocused = it.isFocused }
                    .focusProperties {
                        up = upFocusRequester
                        if (leftMenuFocusRequester != null) left = leftMenuFocusRequester
                    }
                    .onDpadClick { sessionNonce++ }
                    .border(
                        BorderStroke(
                            width = if (isRefreshFocused) 2.dp else 1.dp,
                            color = if (isRefreshFocused) EmirFocusBorder else Color(0xFF2D405B),
                        ),
                        RoundedCornerShape(9.dp),
                    )
                    .testTag("iptv_qr_refresh"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = if (isRefreshFocused) Color.White else EmirCyan,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.settings_iptv_qr_refresh_button),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
