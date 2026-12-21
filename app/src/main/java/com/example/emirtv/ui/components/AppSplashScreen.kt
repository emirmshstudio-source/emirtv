package com.example.emirtv.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.BuildConfig
import com.example.emirtv.R

/**
 * Uygulama açılış karşılama ekranı (Splash Screen)
 * TV veya mobilde uygulama başlarken kanallar yüklenene kadar
 * Siyah zeminde vektör logosunu gösterir; başlangıç süresine bekleme eklemez.
 */
@Composable
fun AppSplashScreen(
    isTv: Boolean,
    modifier: Modifier = Modifier
) {
    var isStarted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isStarted = true
    }

    val contentAlpha by animateFloatAsState(
        targetValue = if (isStarted) 1f else 0f,
        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
        label = "splashAlpha"
    )
    val contentScale by animateFloatAsState(
        targetValue = if (isStarted) 1f else 0.93f,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "splashScale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .alpha(contentAlpha)
                .scale(contentScale)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_splash_logo),
                contentDescription = BuildConfig.APP_DISPLAY_NAME,
                modifier = Modifier.size(if (isTv) 220.dp else 184.dp),
                contentScale = ContentScale.Fit
            )

            Spacer(modifier = Modifier.height(24.dp))

            val splashAccent = if (BuildConfig.IS_PUBLIC_EDITION) Color(0xFF00D9FF) else Color(0xFFFFB800)
            LinearProgressIndicator(
                modifier = Modifier.width(56.dp).height(2.dp),
                color = splashAccent,
                trackColor = splashAccent.copy(alpha = 0.12f)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.splash_preparing_streams),
                color = Color(0xFF737B87),
                fontSize = if (isTv) 13.sp else 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp
            )
        }
    }
}
