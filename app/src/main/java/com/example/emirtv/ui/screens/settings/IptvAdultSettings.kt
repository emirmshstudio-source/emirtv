package com.example.emirtv.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.parental.AdultAccessState
import com.example.emirtv.parental.AdultPinMode
import com.example.emirtv.ui.components.TvInputField
import com.example.emirtv.ui.screens.ActionSidebarButton
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick
import com.example.emirtv.util.requestInitialFocus

@Composable
internal fun IptvAdultSettings(
    isTv: Boolean, state: AdultAccessState, onToggle: () -> Unit, onChange: () -> Unit,
    onDismissPin: () -> Unit, onSubmit: (String, String) -> Unit,
    leftFocus: FocusRequester? = null,
) {
    val toggleFocus = remember { FocusRequester() }
    var previousMode by remember { mutableStateOf<AdultPinMode?>(null) }
    LaunchedEffect(state.mode) {
        if (previousMode != null && state.mode == null) runCatching { toggleFocus.requestFocus() }
        previousMode = state.mode
    }
    // Sekme satırının sağında duran küçük düğmeler; ayrı bir satır kaplamaz.
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AdultChipButton(
                isTv,
                stringResource(if (state.unlocked) R.string.settings_iptv_adult_unlocked else R.string.settings_iptv_adult_locked),
                highlighted = state.unlocked, onClick = { if (!state.busy) onToggle() },
                modifier = Modifier.focusRequester(toggleFocus).focusProperties { if (leftFocus != null) left = leftFocus }
                    .testTag("iptv_adult_toggle"))
            if (state.hasPin) AdultChipButton(isTv, stringResource(R.string.settings_iptv_adult_change_pin), highlighted = false,
                onClick = { if (!state.busy) onChange() }, showLock = false,
                modifier = Modifier.testTag("iptv_adult_change_pin"))
        }
        if (state.unavailable) Text(state.error.orEmpty(), color = Color(0xFFFFB4AB), fontSize = 12.sp)
    }
    state.mode?.let { mode ->
        AdultPinDialog(isTv, mode, state.busy, state.error, state.errorRevision, onDismissPin, onSubmit)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AdultChipButton(
    isTv: Boolean, text: String, highlighted: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, showLock: Boolean = true,
) {
    // Açıkken kehribar renk, kapalıyken sekmelerle aynı sakin ton.
    val accent = if (highlighted) Color(0xFFFFB300) else Color(0xFFA0B3CC)
    val content: @Composable (Boolean) -> Unit = { focused ->
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showLock) Icon(Icons.Default.Lock, contentDescription = null,
                tint = if (focused) Color.White else accent, modifier = Modifier.size(15.dp))
            Text(text, color = if (focused || highlighted) Color.White else accent,
                fontWeight = FontWeight.Medium, fontSize = if (isTv) 13.sp else 12.sp)
        }
    }
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF131A26), focusedContainerColor = Color(0xFF264F82)),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
            modifier = modifier
                .onFocusChanged { isFocused = it.isFocused }
                .onDpadClick(onClick)
                .border(BorderStroke(if (isFocused) 2.dp else 1.dp,
                    if (isFocused) EmirFocusBorder else Color.White.copy(alpha = 0.08f)), RoundedCornerShape(8.dp))
        ) { content(isFocused) }
    } else {
        Box(modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF131A26))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)) { content(false) }
    }
}

@Composable
internal fun AdultPinDialog(
    isTv: Boolean, mode: AdultPinMode, busy: Boolean, error: String?,
    errorRevision: Int = 0,
    onDismiss: () -> Unit, onSubmit: (String, String) -> Unit,
) {
    var pin by remember(mode) { mutableStateOf("") }
    var confirmation by remember(mode) { mutableStateOf("") }
    val first = remember(mode) { FocusRequester() }
    val second = remember(mode) { FocusRequester() }
    val submit = remember(mode) { FocusRequester() }
    val cancel = remember(mode) { FocusRequester() }
    val creating = mode == AdultPinMode.SETUP || mode == AdultPinMode.CHANGE
    val keyboard = LocalSoftwareKeyboardController.current
    val submitAction = { if (!busy) onSubmit(pin, confirmation) }

    LaunchedEffect(errorRevision) {
        if (errorRevision > 0 && !creating) {
            pin = ""
        }
    }

    val shape = RoundedCornerShape(16.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnClickOutside = false)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 390.dp)
                .clip(shape)
                .background(Color(0xFF101724))
                .border(1.5.dp, Color(0xFF283D5B), shape)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF19283D)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(16.dp))
                }
                Text(
                    text = stringResource(
                        when (mode) {
                            AdultPinMode.SETUP -> R.string.settings_iptv_adult_pin_setup_title
                            AdultPinMode.UNLOCK -> R.string.settings_iptv_adult_pin_unlock_title
                            AdultPinMode.VERIFY_OLD -> R.string.settings_iptv_adult_pin_verify_title
                            AdultPinMode.CHANGE -> R.string.settings_iptv_adult_pin_change_title
                        }
                    ),
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = stringResource(R.string.settings_iptv_adult_pin_subtitle),
                color = Color(0xFF8FA3BD),
                fontSize = 11.5.sp,
            )
            TvInputField(
                value = pin,
                onValueChange = { pin = it.filter { digit -> digit in '0'..'9' }.take(4) },
                label = stringResource(R.string.settings_iptv_adult_pin_label),
                isPassword = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = if (creating) ImeAction.Next else ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { runCatching { second.requestFocus() } },
                    onDone = { keyboard?.hide(); runCatching { submit.requestFocus() } },
                ),
                modifier = Modifier
                    .focusRequester(first)
                    .requestInitialFocus(first)
                    .focusProperties { down = if (creating) second else submit }
                    .testTag("adult_pin_input"),
            )
            if (creating) {
                TvInputField(
                    value = confirmation,
                    onValueChange = { confirmation = it.filter { digit -> digit in '0'..'9' }.take(4) },
                    label = stringResource(R.string.settings_iptv_adult_pin_confirm_label),
                    isPassword = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { keyboard?.hide(); runCatching { submit.requestFocus() } },
                    ),
                    modifier = Modifier
                        .focusRequester(second)
                        .focusProperties { up = first; down = submit }
                        .testTag("adult_pin_confirmation"),
                )
            }
            error?.let {
                Text(it, color = Color(0xFFFF8A80), fontSize = 12.5.sp, modifier = Modifier.testTag("adult_pin_error"))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionSidebarButton(
                    isTv = isTv,
                    text = stringResource(R.string.settings_action_cancel),
                    backgroundColor = Color(0xFF1D293B),
                    textColor = Color(0xFFDCE7F5),
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(cancel)
                        .focusProperties {
                            up = if (creating) second else first
                            right = submit
                        }
                        .testTag("adult_pin_cancel"),
                )
                ActionSidebarButton(
                    isTv = isTv,
                    text = stringResource(
                        if (busy) R.string.settings_iptv_adult_pin_checking else when (mode) {
                            AdultPinMode.SETUP -> R.string.settings_iptv_adult_pin_create_unlock
                            AdultPinMode.UNLOCK -> R.string.settings_iptv_adult_pin_unlock_action
                            AdultPinMode.VERIFY_OLD -> R.string.settings_action_continue
                            AdultPinMode.CHANGE -> R.string.settings_action_save
                        }
                    ),
                    backgroundColor = Color(0xFF1D568C),
                    textColor = Color.White,
                    onClick = submitAction,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(submit)
                        .focusProperties {
                            up = if (creating) second else first
                            left = cancel
                        }
                        .testTag("adult_pin_submit"),
                )
            }
        }
    }
}
