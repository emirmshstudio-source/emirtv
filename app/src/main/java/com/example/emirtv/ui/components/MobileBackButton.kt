package com.example.emirtv.ui.components

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.emirtv.R
import com.example.emirtv.ui.theme.EmirFocusBlue
import com.example.emirtv.util.onDpadClick

@Composable
internal fun MobileBackButton(modifier: Modifier = Modifier) {
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    var focused by remember { mutableStateOf(false) }
    val goBack = { backDispatcher?.onBackPressed(); Unit }

    IconButton(
        onClick = goBack,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (focused) EmirFocusBlue else Color(0xAA10141D))
            .border(1.dp, if (focused) EmirFocusBorder else Color.Transparent, CircleShape)
            .onFocusChanged { focused = it.isFocused }
            .onDpadClick(goBack),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_arrow_back),
            contentDescription = stringResource(R.string.osd_back),
            tint = Color(0xFFE1E5EB),
            modifier = Modifier.size(20.dp),
        )
    }
}
