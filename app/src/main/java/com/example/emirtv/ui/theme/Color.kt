package com.example.emirtv.ui.theme

import androidx.compose.ui.graphics.Color

// EmirTV Koyu TV Renk Paleti
val EmirDarkBackground = Color(0xFF060606)       // Ultra koyu TV arka planı
val EmirSurfaceDark = Color(0xFF10141D)          // Derin panel/menü zemini
val EmirCardSurface = Color(0xFF142B3D)          // Kart arka planı
val EmirCardSurfaceFocused = Color(0xFF1F415C)   // Odaklanmış kart zemini
val EmirFocusBlue = Color(0xFF2196F3)            // Birincil odak mavisi
val EmirFocusGlow = Color(0x602196F3)            // Dış parıltı / halo
val EmirCyan = Color(0xFF00E5FF)                 // Aktif rozet / canlı yayın cyan vurgusu
val EmirFocusBorder = EmirCyan               // Uygulama genelindeki ortak odak çerçevesi
val EmirAmber = Color(0xFFFFC107)                // Yıldız / favori / uyarı sarısı
val EmirTextPrimary = Color(0xFFFFFFFF)          // Beyaz metin
val EmirTextSecondary = Color(0xFFB0BEC5)        // Açık gri ikincil metin
val EmirTextMuted = Color(0xFF607D8B)            // Soluk metin

// Geriye dönük uyumluluk için renk takma adları:
val Purple80 = EmirFocusBlue
val PurpleGrey80 = EmirCyan
val Pink80 = EmirAmber
val Purple40 = EmirCardSurfaceFocused
val PurpleGrey40 = EmirCardSurface
val Pink40 = EmirAmber