package com.example.emirtv.ui.screens.settings

import android.content.pm.ActivityInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R

internal fun resolveRequestedActivityOrientation(
    isTv: Boolean,
    phonePortraitAllowed: Boolean,
): Int = when {
    isTv -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    phonePortraitAllowed -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}

@Composable
internal fun PhoneOrientationSettingCard(
    phonePortraitAllowed: Boolean,
    onSetPhonePortraitAllowed: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(14.dp)
    val accent = Color(0xFF00E5FF)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Color(0xFF131A26))
            .border(1.dp, Color(0xFF26354A), cardShape)
            .padding(16.dp)
            .testTag("settings_phone_orientation_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_aspect_ratio),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_orientation_title),
                    color = Color.White,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(
                        if (phonePortraitAllowed) {
                            R.string.settings_orientation_auto_desc
                        } else {
                            R.string.settings_orientation_landscape_desc
                        }
                    ),
                    color = Color(0xFF90A3BF),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OrientationChoicePill(
                label = stringResource(R.string.settings_orientation_landscape),
                isSelected = !phonePortraitAllowed,
                tag = "settings_orientation_landscape",
                onClick = { onSetPhonePortraitAllowed(false) },
                modifier = Modifier.weight(1f),
            )
            OrientationChoicePill(
                label = stringResource(R.string.settings_orientation_auto),
                isSelected = phonePortraitAllowed,
                tag = "settings_orientation_auto",
                onClick = { onSetPhonePortraitAllowed(true) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun OrientationChoicePill(
    label: String,
    isSelected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(10.dp)
    val accent = Color(0xFF00E5FF)
    Row(
        modifier = modifier
            .clip(pillShape)
            .background(if (isSelected) accent.copy(alpha = 0.16f) else Color(0xFF0E1520))
            .border(
                width = if (isSelected) 1.4.dp else 1.dp,
                color = if (isSelected) accent else Color(0xFF26354A),
                shape = pillShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { selected = isSelected }
            .testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = label,
            color = if (isSelected) Color.White else Color(0xFFB4C3D8),
            fontSize = 13.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
