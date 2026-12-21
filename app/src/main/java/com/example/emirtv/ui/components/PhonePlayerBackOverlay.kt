package com.example.emirtv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.emirtv.R

internal fun shouldShowPhonePlayerBack(
    isTv: Boolean,
    isModalOrMenuOpen: Boolean,
    isOsdVisible: Boolean,
    hasChannel: Boolean,
    isPlaybackErrorVisible: Boolean,
    isResolvingStream: Boolean,
): Boolean = !isTv && !isModalOrMenuOpen && (
    (isOsdVisible && hasChannel) ||
        isPlaybackErrorVisible ||
        isResolvingStream
)

/**
 * Yalnızca telefon oynatıcısında (Canlı TV ve Film/Dizi) bilgi çubuğu,
 * oynatma hatası veya yükleme ekranı açıkken sol üstte beliren yarı saydam
 * geri düğmesi. TV ekranında gösterilmez.
 */
@Composable
fun PhonePlayerBackOverlay(
    isVisible: Boolean,
    isTv: Boolean,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isTv) return
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it / 2 }),
        modifier = modifier
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
            .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
            .padding(start = 16.dp, top = 14.dp),
    ) {
        Box(
            modifier = Modifier
                .testTag("phone_player_back_button")
                .size(42.dp)
                .clip(CircleShape)
                .background(Color(0xFF101824).copy(alpha = 0.88f))
                .border(BorderStroke(1.dp, Color(0xFF2D425B)), CircleShape)
                .clickable(onClick = onBackClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.osd_back),
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
