package com.example.emirtv.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.util.onDpadClick
import kotlin.math.abs

@Composable
internal fun BoxScope.VideoPlayerAspectHud(aspectRatioMode: AspectRatioMode) {
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF101520).copy(alpha = 0.92f))
            .border(1.5.dp, Color(0xFF00E5FF), RoundedCornerShape(20.dp))
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_aspect_ratio),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = Color(0xFF00E5FF),
            )
            Text(
                text = stringResource(R.string.player_aspect_ratio_hud, stringResource(aspectRatioMode.displayNameResId)),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
        }
    }
}

@Composable
internal fun BoxScope.VideoPlayerSeekHud(message: String) {
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF101520).copy(alpha = 0.94f))
            .border(1.5.dp, Color(0xFF00E5FF), RoundedCornerShape(16.dp))
            .padding(horizontal = 28.dp, vertical = 14.dp)
    ) {
        Text(
            text = message,
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
        )
    }
}

@Composable
internal fun VideoPlayerLoadingOverlay(
    channelName: String?,
    statusMessage: String?,
    recoveryStatusMessage: String?,
    isResolving: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.38f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            CircularProgressIndicator(
                color = Color(0xFF00E5FF),
                strokeWidth = 3.5.dp,
                modifier = Modifier.size(48.dp),
            )

            val displayMessage = when {
                !statusMessage.isNullOrBlank() -> statusMessage
                !recoveryStatusMessage.isNullOrBlank() -> recoveryStatusMessage
                isResolving -> if (!channelName.isNullOrBlank()) {
                    stringResource(R.string.player_resolving_named, channelName)
                } else {
                    stringResource(R.string.player_resolving_generic)
                }
                channelName != null -> stringResource(R.string.player_loading_named, channelName)
                else -> null
            }

            if (!displayMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0F1520).copy(alpha = 0.90f))
                        .border(1.dp, Color(0xFF00E5FF).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = displayMessage,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.VideoPlayerErrorOverlay(
    errorMessage: String,
    isTv: Boolean,
    isVodRequest: Boolean,
    areErrorActionsEnabled: Boolean,
    hasAlternativeSources: Boolean,
    onRetryPlayback: (() -> Unit)?,
    onOpenSources: (() -> Unit)?,
    onOpenMenu: (() -> Unit)?,
    onToggleOsd: (() -> Unit)?,
    onNextChannel: (() -> Unit)?,
    onPreviousChannel: (() -> Unit)?,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .then(
                if (!isTv && (onToggleOsd != null || (!isVodRequest && (onNextChannel != null || onPreviousChannel != null)))) {
                    Modifier.pointerInput(isVodRequest, onToggleOsd, onNextChannel, onPreviousChannel) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            val downPos = down.position
                            var isDragging = false
                            var totalDragX = 0f
                            var totalDragY = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                totalDragX = change.position.x - downPos.x
                                totalDragY = change.position.y - downPos.y
                                if (!isDragging && (change.position - downPos).getDistance() > viewConfiguration.touchSlop) {
                                    isDragging = true
                                }
                                if (isDragging) change.consume()
                            }
                            if (!isDragging) {
                                if (System.currentTimeMillis() - downTime < 400L) {
                                    onToggleOsd?.invoke()
                                }
                            } else if (!isVodRequest &&
                                abs(totalDragX) > abs(totalDragY) &&
                                abs(totalDragX) > 90f
                            ) {
                                if (totalDragX > 90f) onPreviousChannel?.invoke()
                                else onNextChannel?.invoke()
                            }
                        }
                    }
                } else Modifier
            )
            .testTag("playback_error_backdrop")
    )

    Box(
        modifier = Modifier
            .align(BiasAlignment(0f, -0.15f))
            .padding(horizontal = 24.dp)
            .widthIn(max = if (isTv) 480.dp else 340.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF101520).copy(alpha = 0.94f))
            .border(1.5.dp, Color(0xFF00E5FF), RoundedCornerShape(16.dp))
            .then(
                if (!isTv) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                } else Modifier
            )
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .testTag("playback_error_card"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = errorMessage,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                textAlign = TextAlign.Center,
            )
            if (areErrorActionsEnabled && onRetryPlayback != null) {
                val showSourcesButton = hasAlternativeSources && onOpenSources != null
                val showGuideButton = !isVodRequest && onOpenMenu != null
                if (isTv) {
                    VideoPlayerTvErrorActions(
                        isVodRequest = isVodRequest,
                        showSourcesButton = showSourcesButton,
                        showGuideButton = showGuideButton,
                        onOpenSources = onOpenSources,
                        onOpenMenu = onOpenMenu,
                        onRetryPlayback = onRetryPlayback,
                        onToggleOsd = onToggleOsd,
                        onNextChannel = onNextChannel,
                        onPreviousChannel = onPreviousChannel,
                    )
                } else {
                    VideoPlayerPhoneErrorActions(
                        showSourcesButton = showSourcesButton,
                        showGuideButton = showGuideButton,
                        onOpenSources = onOpenSources,
                        onOpenMenu = onOpenMenu,
                        onRetryPlayback = onRetryPlayback,
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoPlayerTvErrorActions(
    isVodRequest: Boolean,
    showSourcesButton: Boolean,
    showGuideButton: Boolean,
    onOpenSources: (() -> Unit)?,
    onOpenMenu: (() -> Unit)?,
    onRetryPlayback: () -> Unit,
    onToggleOsd: (() -> Unit)?,
    onNextChannel: (() -> Unit)?,
    onPreviousChannel: (() -> Unit)?,
) {
    val sourcesFocusRequester = remember { FocusRequester() }
    val guideFocusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }

    val initialFocusRequester = when {
        showSourcesButton -> sourcesFocusRequester
        showGuideButton -> guideFocusRequester
        else -> retryFocusRequester
    }

    LaunchedEffect(showSourcesButton, showGuideButton) {
        withFrameNanos { }
        runCatching { initialFocusRequester.requestFocus() }
    }

    Row(
        modifier = Modifier
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (!isVodRequest) {
                            onNextChannel?.let { it(); true } ?: false
                        } else {
                            onToggleOsd?.let { it(); true } ?: false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (!isVodRequest) {
                            onPreviousChannel?.let { it(); true } ?: false
                        } else {
                            onToggleOsd?.let { it(); true } ?: false
                        }
                    }
                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showSourcesButton && onOpenSources != null) {
            TvErrorActionButton(
                label = stringResource(R.string.player_error_action_sources),
                testTag = "playback_error_sources",
                focusRequester = sourcesFocusRequester,
                leftTarget = FocusRequester.Cancel,
                rightTarget = if (showGuideButton) guideFocusRequester else retryFocusRequester,
                onPreviewLeft = {
                    if (!isVodRequest) {
                        onOpenMenu?.let { it(); true } ?: false
                    } else {
                        onToggleOsd?.let { it(); true } ?: false
                    }
                },
                onClick = onOpenSources,
            )
        }
        if (showGuideButton) {
            TvErrorActionButton(
                label = stringResource(R.string.player_error_action_guide),
                testTag = "playback_error_guide",
                focusRequester = guideFocusRequester,
                leftTarget = if (showSourcesButton) sourcesFocusRequester else FocusRequester.Cancel,
                rightTarget = retryFocusRequester,
                onPreviewLeft = {
                    if (!showSourcesButton) {
                        onOpenMenu?.let { it(); true } ?: false
                    } else false
                },
                onClick = { onOpenMenu?.invoke() },
            )
        }
        TvErrorActionButton(
            label = stringResource(R.string.player_error_action_retry),
            testTag = "playback_error_retry",
            focusRequester = retryFocusRequester,
            leftTarget = when {
                showGuideButton -> guideFocusRequester
                showSourcesButton -> sourcesFocusRequester
                else -> FocusRequester.Cancel
            },
            rightTarget = FocusRequester.Cancel,
            onPreviewLeft = {
                if (!showSourcesButton && !showGuideButton) {
                    if (!isVodRequest) {
                        onOpenMenu?.let { it(); true } ?: false
                    } else {
                        onToggleOsd?.let { it(); true } ?: false
                    }
                } else false
            },
            onPreviewRight = { onToggleOsd?.let { it(); true } ?: false },
            onClick = onRetryPlayback,
        )
    }
}

@Composable
private fun TvErrorActionButton(
    label: String,
    testTag: String,
    focusRequester: FocusRequester,
    leftTarget: FocusRequester,
    rightTarget: FocusRequester,
    onPreviewLeft: () -> Boolean = { false },
    onPreviewRight: () -> Boolean = { false },
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val buttonShape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .focusRequester(focusRequester)
            .focusProperties {
                left = leftTarget
                right = rightTarget
                up = FocusRequester.Cancel
                down = FocusRequester.Cancel
            }
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> onPreviewLeft()
                    KeyEvent.KEYCODE_DPAD_RIGHT -> onPreviewRight()
                    else -> false
                }
            }
            .clip(buttonShape)
            .background(if (isFocused) Color(0xFF1E3F68) else Color(0xFF141C28))
            .border(
                BorderStroke(
                    width = if (isFocused) 2.dp else 1.dp,
                    color = if (isFocused) EmirFocusBorder else Color.White.copy(alpha = 0.20f),
                ),
                buttonShape,
            )
            .onDpadClick(onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            color = if (isFocused) Color.White else Color(0xFFD6E4F0),
            fontWeight = FontWeight.Bold,
            fontSize = 13.5.sp,
        )
    }
}

@Composable
private fun VideoPlayerPhoneErrorActions(
    showSourcesButton: Boolean,
    showGuideButton: Boolean,
    onOpenSources: (() -> Unit)?,
    onOpenMenu: (() -> Unit)?,
    onRetryPlayback: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val primaryIsSources = showSourcesButton
        val primaryIsGuide = !showSourcesButton && showGuideButton
        val primaryIsRetry = !showSourcesButton && !showGuideButton

        if (showSourcesButton && onOpenSources != null) {
            PhoneErrorActionButton(
                label = stringResource(R.string.player_error_action_sources),
                testTag = "playback_error_sources",
                isPrimary = primaryIsSources,
                onClick = onOpenSources,
            )
        }
        if (showGuideButton) {
            PhoneErrorActionButton(
                label = stringResource(R.string.player_error_action_guide),
                testTag = "playback_error_guide",
                isPrimary = primaryIsGuide,
                onClick = { onOpenMenu?.invoke() },
            )
        }
        PhoneErrorActionButton(
            label = stringResource(R.string.player_error_action_retry),
            testTag = "playback_error_retry",
            isPrimary = primaryIsRetry,
            onClick = onRetryPlayback,
        )
    }
}

@Composable
private fun PhoneErrorActionButton(
    label: String,
    testTag: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isPrimary) Color(0xFF00E5FF).copy(alpha = 0.18f)
                else Color.White.copy(alpha = 0.10f)
            )
            .border(
                1.dp,
                if (isPrimary) Color(0xFF00E5FF).copy(alpha = 0.7f)
                else Color.White.copy(alpha = 0.30f),
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            color = if (isPrimary) Color(0xFF00E5FF) else Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
        )
    }
}
