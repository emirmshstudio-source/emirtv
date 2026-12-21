package com.example.emirtv.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

@OptIn(ExperimentalTvMaterial3Api::class)
val EmirDarkColorScheme = darkColorScheme(
    primary = EmirFocusBlue,
    onPrimary = EmirTextPrimary,
    primaryContainer = EmirCardSurfaceFocused,
    onPrimaryContainer = EmirTextPrimary,
    secondary = EmirCyan,
    onSecondary = Color.Black,
    tertiary = EmirAmber,
    onTertiary = Color.Black,
    background = EmirDarkBackground,
    onBackground = EmirTextPrimary,
    surface = EmirSurfaceDark,
    onSurface = EmirTextPrimary,
    surfaceVariant = EmirCardSurface,
    onSurfaceVariant = EmirTextSecondary
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EmirTVTheme(
    isInDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // TV ortamı için her zaman koyu EmirTV teması kullanılır
    MaterialTheme(
        colorScheme = EmirDarkColorScheme,
        typography = Typography,
        content = content
    )
}