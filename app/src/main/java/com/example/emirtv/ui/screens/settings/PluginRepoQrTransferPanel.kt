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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.LocalPlaylistTransferServer
import com.example.emirtv.util.TransferMode
import com.example.emirtv.util.onDpadClick
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * TV'deki "Depo Ekle" penceresinde uzun GitHub / repo.json adreslerini
 * telefondan QR ile tek tıkla göndermeyi sağlayan yerel Wi-Fi aktarım paneli.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PluginRepoQrTransferPanel(
    onRepoSubmitted: suspend (String) -> Result<String>,
    onRepoAddedSuccess: () -> Unit,
    refreshFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    rightFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestSubmit by rememberUpdatedState(onRepoSubmitted)
    val latestSuccess by rememberUpdatedState(onRepoAddedSuccess)

    var sessionNonce by remember { mutableIntStateOf(0) }
    var transferUrl by remember { mutableStateOf<String?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var statusIsSuccess by remember { mutableStateOf(false) }

    DisposableEffect(sessionNonce) {
        statusText = null
        statusIsError = false
        statusIsSuccess = false
        val server = LocalPlaylistTransferServer(
            mode = TransferMode.PLUGIN_REPO,
            onRepoReceived = { rawUrl ->
                val deferred = CompletableDeferred<Result<String>>()
                scope.launch(Dispatchers.Main) {
                    statusText = AppStrings.get(context, R.string.settings_plugin_repo_qr_received_scanning)
                    statusIsError = false
                    statusIsSuccess = false
                    val outcome = runCatching { latestSubmit(rawUrl) }.fold(
                        onSuccess = { it },
                        onFailure = { Result.failure(it) },
                    )
                    if (outcome.isSuccess) {
                        statusText = "✓ ${outcome.getOrNull().orEmpty().ifBlank { AppStrings.get(context, R.string.settings_plugin_repo_saved_short) }}"
                        statusIsError = false
                        statusIsSuccess = true
                    } else {
                        statusText = outcome.exceptionOrNull()?.message ?: AppStrings.get(context, R.string.settings_plugin_repo_save_failed)
                        statusIsError = true
                        statusIsSuccess = false
                    }
                    deferred.complete(outcome)
                }
                runBlocking {
                    runCatching { withTimeout(22_000) { deferred.await() } }.getOrElse {
                        Result.failure(IllegalStateException(AppStrings.get(context, R.string.settings_plugin_repo_scan_timeout)))
                    }
                }
            },
            onRepoResponseSent = { outcome ->
                if (outcome.isSuccess) {
                    scope.launch(Dispatchers.Main) {
                        latestSuccess()
                    }
                }
            },
        )
        val started = server.start()
        started.onSuccess { url ->
            transferUrl = url
            qrBitmap = runCatching { LocalPlaylistTransferServer.generateQrBitmap(url, sizePx = 360) }.getOrNull()
        }.onFailure { err ->
            transferUrl = null
            qrBitmap = null
            statusText = err.message ?: AppStrings.get(context, R.string.settings_qr_server_start_failed)
            statusIsError = true
        }
        onDispose {
            server.stop()
        }
    }

    Column(
        modifier = modifier.testTag("plugin_repo_qr_panel"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_iptv_source_qr_title),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
        Box(
            modifier = Modifier
                .size(144.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (qrBitmap != null) Color.White else Color(0xFF0E1420))
                .border(1.dp, Color(0xFF2B3D57), RoundedCornerShape(12.dp))
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = qrBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.settings_plugin_repo_qr_image_cd),
                    modifier = Modifier.size(128.dp).testTag("plugin_repo_qr_image"),
                )
            } else {
                Text(
                    text = statusText ?: stringResource(R.string.settings_qr_preparing),
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }

        val activeUrl = transferUrl
        if (activeUrl != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFF0B1017))
                    .border(1.dp, Color(0xFF263850), RoundedCornerShape(7.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = activeUrl,
                    color = EmirCyan,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("plugin_repo_qr_url"),
                )
            }
        }

        Text(
            text = statusText ?: stringResource(R.string.settings_plugin_repo_qr_hint),
            color = when {
                statusIsSuccess -> Color(0xFF00E676)
                statusIsError -> Color(0xFFFF8A80)
                else -> Color(0xFF94A3B8)
            },
            fontSize = 11.sp,
            lineHeight = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("plugin_repo_qr_status"),
        )

        var isRefreshFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = { sessionNonce++ },
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF1A2434),
                focusedContainerColor = Color(0xFF1E3F68),
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            modifier = Modifier
                .focusRequester(refreshFocusRequester)
                .onFocusChanged { isRefreshFocused = it.isFocused }
                .focusProperties {
                    up = upFocusRequester
                    right = rightFocusRequester
                }
                .onDpadClick { sessionNonce++ }
                .border(
                    BorderStroke(
                        width = if (isRefreshFocused) 2.dp else 1.dp,
                        color = if (isRefreshFocused) EmirFocusBorder else Color(0xFF2D405B),
                    ),
                    RoundedCornerShape(8.dp),
                )
                .testTag("plugin_repo_qr_refresh"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = if (isRefreshFocused) Color.White else EmirCyan,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.settings_plugin_repo_qr_refresh_button),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
