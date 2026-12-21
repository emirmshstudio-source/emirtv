package com.example.emirtv.ui.components

import androidx.compose.ui.graphics.SolidColor
import com.example.emirtv.BuildConfig
import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusGroup
import com.example.emirtv.util.onDpadClick
import com.example.emirtv.util.requestInitialFocus
import com.example.emirtv.R

@Composable
fun WelcomeOnboardingDialog(
    onDismiss: () -> Unit = {},
    onSelectXtream: () -> Unit,
    onSelectM3u: () -> Unit,
    onSelectPluginRepo: () -> Unit = {},
    onStartWithDefault: (() -> Unit)? = null,
    onSelectQrTransfer: (() -> Unit)? = null,
) {
    // TV: dialog açılınca ilk kart odak alır.
    val firstCardFocusRequester = remember { FocusRequester() }
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp
    val screenHeightDp = configuration.screenHeightDp
    val isWideLandscape = screenWidthDp >= 640 && screenWidthDp > screenHeightDp
    val isShortLandscape = isWideLandscape && screenHeightDp <= 420
    val maxDialogHeight = (screenHeightDp - if (isShortLandscape) 20 else 36).coerceAtLeast(240).dp

    val defaultTitle = stringResource(R.string.onboarding_default_title)
    val defaultSubtitle = stringResource(R.string.onboarding_default_subtitle)
    val defaultBadge = stringResource(R.string.onboarding_default_badge)
    val xtreamTitle = stringResource(R.string.onboarding_xtream_title)
    val xtreamSubtitle = stringResource(R.string.onboarding_xtream_subtitle)
    val xtreamBadge = stringResource(R.string.onboarding_xtream_badge)
    val m3uTitle = stringResource(R.string.onboarding_m3u_title)
    val m3uSubtitle = stringResource(R.string.onboarding_m3u_subtitle)
    val m3uBadge = stringResource(R.string.onboarding_m3u_badge)
    val qrTitle = stringResource(R.string.onboarding_qr_title)
    val qrSubtitle = stringResource(R.string.onboarding_qr_subtitle)
    val qrBadge = stringResource(R.string.onboarding_qr_badge)
    val pluginsTitle = stringResource(R.string.onboarding_plugins_title)
    val pluginsSubtitle = stringResource(R.string.onboarding_plugins_subtitle)
    val pluginsBadge = stringResource(R.string.onboarding_plugins_badge)

    val optionCards = buildList {
        if (onStartWithDefault != null) {
            add(
                OnboardingCardSpec(
                    iconResId = R.drawable.ic_live_tv,
                    title = defaultTitle,
                    subtitle = defaultSubtitle,
                    badge = defaultBadge,
                    badgeColor = Color(0xFF00E676),
                    isPrimary = true,
                    onClick = onStartWithDefault,
                )
            )
        }
        add(
            OnboardingCardSpec(
                iconResId = R.drawable.ic_bolt,
                title = xtreamTitle,
                subtitle = xtreamSubtitle,
                badge = xtreamBadge,
                badgeColor = if (onStartWithDefault == null) Color(0xFF00E676) else Color(0xFF00E5FF),
                isPrimary = onStartWithDefault == null,
                onClick = onSelectXtream,
            )
        )
        add(
            OnboardingCardSpec(
                iconResId = R.drawable.ic_link,
                title = m3uTitle,
                subtitle = m3uSubtitle,
                badge = m3uBadge,
                badgeColor = Color(0xFF2979FF),
                isPrimary = false,
                onClick = onSelectM3u,
            )
        )
        if (onStartWithDefault == null && onSelectQrTransfer != null) {
            add(
                OnboardingCardSpec(
                    iconResId = R.drawable.ic_live_tv,
                    title = qrTitle,
                    subtitle = qrSubtitle,
                    badge = qrBadge,
                    badgeColor = Color(0xFF00E5FF),
                    isPrimary = false,
                    onClick = onSelectQrTransfer,
                )
            )
        }
        add(
            OnboardingCardSpec(
                iconResId = R.drawable.ic_extension,
                title = pluginsTitle,
                subtitle = pluginsSubtitle,
                badge = pluginsBadge,
                badgeColor = Color(0xFFAB47BC),
                isPrimary = false,
                onClick = onSelectPluginRepo,
            )
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = if (isShortLandscape) 10.dp else 18.dp)
                .then(
                    if (isWideLandscape) Modifier.widthIn(max = 880.dp).fillMaxWidth(0.94f)
                    else Modifier.widthIn(max = 560.dp).fillMaxWidth(0.95f)
                )
                .heightIn(max = maxDialogHeight)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF101520).copy(alpha = 0.98f))
                .border(1.5.dp, Color(0xFF263248), RoundedCornerShape(20.dp))
                .padding(
                    horizontal = if (isWideLandscape) 20.dp else 16.dp,
                    vertical = if (isWideLandscape && isShortLandscape) 12.dp else 16.dp
                )
        ) {
            // Ana İçerik (Kaydırılabilir)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val logoHeight = when {
                    isShortLandscape -> 44.dp
                    isWideLandscape -> 56.dp
                    else -> 96.dp
                }
                Image(
                    painter = painterResource(id = R.drawable.ic_tv_logo),
                    contentDescription = BuildConfig.APP_DISPLAY_NAME,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(logoHeight),
                    contentScale = ContentScale.Fit
                )
                Spacer(
                    modifier = Modifier.height(
                        when {
                            isShortLandscape -> 4.dp
                            isWideLandscape -> 6.dp
                            else -> 8.dp
                        }
                    )
                )
                Text(
                    text = if (BuildConfig.IS_PUBLIC_EDITION) {
                        stringResource(R.string.onboarding_welcome_title, BuildConfig.APP_DISPLAY_NAME)
                    } else {
                        stringResource(R.string.onboarding_welcome_title_alt, BuildConfig.APP_DISPLAY_NAME)
                    },
                    color = Color.White,
                    fontSize = if (isShortLandscape) 18.sp else 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(if (isWideLandscape) 3.dp else 4.dp))
                Text(
                    text = stringResource(R.string.onboarding_welcome_subtitle),
                    color = Color(0xFFB0BDD0),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                Spacer(modifier = Modifier.height(if (isShortLandscape) 10.dp else 14.dp))

                if (isWideLandscape) {
                    // TV / yatay geniş ekranda 2x2 kart ızgarası
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(if (isShortLandscape) 8.dp else 10.dp)
                    ) {
                        optionCards.chunked(2).forEachIndexed { rowIndex, rowCards ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowCards.forEachIndexed { colIndex, spec ->
                                    val isFirstCard = rowIndex == 0 && colIndex == 0
                                    OnboardingOptionCard(
                                        iconResId = spec.iconResId,
                                        title = spec.title,
                                        subtitle = spec.subtitle,
                                        badge = spec.badge,
                                        badgeColor = spec.badgeColor,
                                        isPrimary = spec.isPrimary,
                                        isCompact = isShortLandscape,
                                        isGridCard = true,
                                        focusRequester = if (isFirstCard) firstCardFocusRequester else null,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .then(
                                                if (isFirstCard) Modifier.requestInitialFocus(firstCardFocusRequester)
                                                else Modifier
                                            ),
                                        onClick = spec.onClick
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Dikey / dar ekranda tek sütun kaydırılabilir liste
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        optionCards.forEachIndexed { index, spec ->
                            val isFirstCard = index == 0
                            OnboardingOptionCard(
                                iconResId = spec.iconResId,
                                title = spec.title,
                                subtitle = spec.subtitle,
                                badge = spec.badge,
                                badgeColor = spec.badgeColor,
                                isPrimary = spec.isPrimary,
                                focusRequester = if (isFirstCard) firstCardFocusRequester else null,
                                modifier = if (isFirstCard) Modifier.requestInitialFocus(firstCardFocusRequester) else Modifier,
                                onClick = spec.onClick
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class OnboardingCardSpec(
    val iconResId: Int,
    val title: String,
    val subtitle: String,
    val badge: String,
    val badgeColor: Color,
    val isPrimary: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun OnboardingOptionCard(
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: Color,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false,
    isGridCard: Boolean = false,
    icon: String? = null,
    iconResId: Int? = null,
    iconVector: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isFocused) Color(0xFF1E293B)
                else if (isPrimary) Color(0xFF172422)
                else Color(0xFF131A26)
            )
            .border(
                width = if (isFocused) 2.dp else if (isPrimary) 1.5.dp else 1.2.dp,
                brush = if (isFocused) SolidColor(EmirFocusBorder)
                else if (isPrimary) Brush.horizontalGradient(listOf(Color(0xFF00E676).copy(alpha = 0.6f), Color(0xFF00E5FF).copy(alpha = 0.4f)))
                else Brush.horizontalGradient(listOf(Color(0xFF33435C), Color(0xFF33435C))),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable()
            .onDpadClick { onClick() }
            .clickable { onClick() }
            .padding(
                horizontal = if (isCompact) 12.dp else 14.dp,
                vertical = if (isCompact) 9.dp else 12.dp
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val iconBoxSize = when {
                isCompact -> 34.dp
                isGridCard -> 38.dp
                else -> 40.dp
            }
            val iconSize = when {
                isCompact -> 19.dp
                isGridCard -> 20.dp
                else -> 22.dp
            }
            Box(
                modifier = Modifier
                    .size(iconBoxSize)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                when {
                    iconResId != null -> Icon(painterResource(id = iconResId), null, Modifier.size(iconSize), tint = badgeColor)
                    iconVector != null -> Icon(iconVector, null, Modifier.size(iconSize), tint = badgeColor)
                    icon != null -> Text(text = icon, fontSize = if (isCompact) 17.sp else 20.sp)
                }
            }

            Spacer(modifier = Modifier.width(if (isGridCard) 10.dp else 12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                // Rozet başlığın üstünde bağımsız satırda yer alır
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(badgeColor.copy(alpha = 0.22f))
                        .padding(horizontal = 7.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = badge,
                        color = badgeColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.3.sp
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = if (isGridCard) 13.5.sp else 14.5.sp,
                    lineHeight = if (isGridCard) 18.sp else 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    color = Color(0xFFAEBBCB),
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (isFocused) Color(0xFF00E5FF) else Color(0xFF62738D)
            )
        }
    }
}
