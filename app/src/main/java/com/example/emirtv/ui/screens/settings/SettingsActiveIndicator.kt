package com.example.emirtv.ui.screens.settings

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.emirtv.ui.theme.EmirCyan

/**
 * Kullanılan kaynağı, kanal listesindeki oynatılan kanal gibi sol kenardaki dikey
 * şeritle gösterir. Turkuaz çerçeve yalnızca kumanda odağı için kalır.
 */
internal fun Modifier.activeSourceStripe(
    isActive: Boolean,
    color: Color = EmirCyan,
): Modifier =
    if (!isActive) this else drawBehind {
        val stripeHeight = (size.height * 0.56f).coerceAtLeast(24.dp.toPx())
        drawRoundRect(
            color = color,
            topLeft = Offset(3.dp.toPx(), (size.height - stripeHeight) / 2f),
            size = Size(3.5.dp.toPx(), stripeHeight),
            cornerRadius = CornerRadius(2.dp.toPx())
        )
    }
