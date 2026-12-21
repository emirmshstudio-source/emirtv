package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.ui.components.TvInputField
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IptvEditPlaylistDialog(
    isTv: Boolean,
    playlist: PlaylistEntity,
    onDismiss: () -> Unit,
    onConfirm: (PlaylistEntity) -> Unit
) {
    val isXtream = playlist.type.equals("XTREAM", ignoreCase = true)
    val isPlugin = playlist.type.equals("PLUGIN", ignoreCase = true)
    val typeBadgeLabel = when {
        isPlugin -> stringResource(R.string.settings_source_type_plugin)
        isXtream -> "Xtream"
        else -> playlist.type.uppercase()
    }

    var name by remember { mutableStateOf(playlist.name) }
    var url by remember { mutableStateOf(playlist.url.orEmpty()) }
    var epgUrl by remember { mutableStateOf(playlist.epgUrl.orEmpty()) }

    var serverUrl by remember { mutableStateOf(playlist.serverUrl.orEmpty()) }
    var username by remember { mutableStateOf(playlist.username.orEmpty()) }
    var password by remember { mutableStateOf(playlist.password.orEmpty()) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val nameFocusRequester = remember { FocusRequester() }
    val lastFieldFocusRequester = remember { FocusRequester() }
    val cancelFocusRequester = remember { FocusRequester() }
    val saveFocusRequester = remember { FocusRequester() }

    val isValid = when {
        isPlugin -> name.isNotBlank()
        isXtream -> name.isNotBlank() && serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
        else -> name.isNotBlank() && url.isNotBlank()
    }

    BasicAlertDialog(
        onDismissRequest = onDismiss
    ) {
        val windowInfo = LocalWindowInfo.current
        LaunchedEffect(isTv, windowInfo) {
            if (isTv) {
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
                runCatching { nameFocusRequester.requestFocus() }
            }
        }
        Box(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(BorderStroke(1.dp, Color(0xFF2B3D54)), RoundedCornerShape(16.dp))
                .padding(20.dp)
                .testTag("iptv_edit_playlist_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.settings_iptv_edit_title),
                        color = Color.White,
                        fontSize = if (isTv) 17.sp else 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1E3F68))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = typeBadgeLabel,
                            color = Color(0xFF00E5FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                TvInputField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.settings_iptv_field_list_name),
                    placeholder = stringResource(R.string.settings_iptv_field_list_name_placeholder),
                    icon = "tag",
                    tvNavigation = isTv,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = if (isPlugin) ImeAction.Done else ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                        onDone = {
                            keyboardController?.hide()
                            runCatching { saveFocusRequester.requestFocus() }
                        }
                    ),
                    modifier = Modifier
                        .focusRequester(nameFocusRequester)
                        .then(if (isPlugin) Modifier.focusRequester(lastFieldFocusRequester).focusProperties {
                            down = if (isValid) saveFocusRequester else cancelFocusRequester
                        } else Modifier)
                        .testTag("iptv_edit_name_field")
                )

                if (isPlugin) {
                    Text(
                        text = stringResource(R.string.settings_iptv_edit_plugin_hint),
                        color = Color(0xFF8FA3BD),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.testTag("iptv_edit_plugin_hint")
                    )
                } else if (isXtream) {
                    TvInputField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = stringResource(R.string.settings_iptv_field_server_url),
                        placeholder = stringResource(R.string.settings_iptv_placeholder_server_url),
                        icon = "globe",
                        tvNavigation = isTv,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                    )

                    TvInputField(
                        value = username,
                        onValueChange = { username = it },
                        label = stringResource(R.string.settings_iptv_field_username),
                        placeholder = stringResource(R.string.settings_iptv_field_username_placeholder),
                        icon = "user",
                        tvNavigation = isTv,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                    )

                    TvInputField(
                        value = password,
                        onValueChange = { password = it },
                        label = stringResource(R.string.settings_iptv_field_password),
                        placeholder = stringResource(R.string.settings_iptv_field_password_placeholder),
                        icon = "lock",
                        isPassword = true,
                        tvNavigation = isTv,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            keyboardController?.hide()
                            // Form geçerliyse Kaydet'e git; değilse odak kutuda kalır.
                            runCatching { saveFocusRequester.requestFocus() }
                        }),
                        modifier = Modifier
                            .focusRequester(lastFieldFocusRequester)
                            .focusProperties {
                                down = if (isValid) saveFocusRequester else cancelFocusRequester
                            }
                    )
                } else {
                    TvInputField(
                        value = url,
                        onValueChange = { url = it },
                        label = stringResource(R.string.settings_iptv_field_m3u_url),
                        placeholder = stringResource(R.string.settings_iptv_placeholder_m3u_url),
                        icon = "link",
                        tvNavigation = isTv,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                    )

                    TvInputField(
                        value = epgUrl,
                        onValueChange = { epgUrl = it },
                        label = stringResource(R.string.settings_iptv_field_epg_url_optional),
                        placeholder = stringResource(R.string.settings_iptv_placeholder_epg_url),
                        icon = "globe",
                        tvNavigation = isTv,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            keyboardController?.hide()
                            // Form geçerliyse Kaydet'e git; değilse odak kutuda kalır.
                            runCatching { saveFocusRequester.requestFocus() }
                        }),
                        modifier = Modifier
                            .focusRequester(lastFieldFocusRequester)
                            .focusProperties {
                                down = if (isValid) saveFocusRequester else cancelFocusRequester
                            }
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvActionBtn(
                        isTv = isTv,
                        text = stringResource(R.string.settings_action_cancel_dialog),
                        icon = Icons.Default.Close,
                        onClick = onDismiss,
                        leftMenuFocusRequester = null,
                        modifier = Modifier
                            .focusRequester(cancelFocusRequester)
                            .focusProperties {
                                up = lastFieldFocusRequester
                                right = saveFocusRequester
                            }
                            .testTag("iptv_edit_cancel")
                    )
                    TvActionBtn(
                        isTv = isTv,
                        text = stringResource(R.string.settings_action_save),
                        icon = Icons.Default.Check,
                        enabled = isValid,
                        prominent = true,
                        leftMenuFocusRequester = null,
                        modifier = Modifier
                            .focusRequester(saveFocusRequester)
                            .focusProperties {
                                up = lastFieldFocusRequester
                                left = cancelFocusRequester
                            }
                            .testTag("iptv_edit_save"),
                        onClick = {
                            val updated = when {
                                isPlugin -> playlist.copy(name = name.trim())
                                isXtream -> playlist.copy(
                                    name = name.trim(),
                                    serverUrl = serverUrl.trim(),
                                    username = username.trim(),
                                    password = password.trim()
                                )
                                else -> playlist.copy(
                                    name = name.trim(),
                                    url = url.trim(),
                                    epgUrl = epgUrl.trim().takeIf { it.isNotBlank() }
                                )
                            }
                            onConfirm(updated)
                        }
                    )
                }
            }
        }
    }
}
