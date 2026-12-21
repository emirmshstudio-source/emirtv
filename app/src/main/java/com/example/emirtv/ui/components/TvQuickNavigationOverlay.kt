package com.example.emirtv.ui.components

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.example.emirtv.R
import com.example.emirtv.model.InfoBarStyle
import com.example.emirtv.model.MainSection
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirFocusBorder

private data class QuickNavigationItem(
    val section: MainSection?,
    val title: String,
    val subtitle: String? = null,
    val action: QuickNavigationAction,
    val targetStyle: InfoBarStyle? = null,
    val groupHeader: String? = null,
    val iconResId: Int? = null,
    val iconVector: ImageVector? = null,
    val infoStyleIcon: InfoBarStyle? = null,
)

private enum class QuickNavigationAction { SECTION, SOURCES, INFO_STYLE }

private class QuickNavigationFocusMemory {
    var lastFocusedRequester by mutableStateOf<FocusRequester?>(null)
    var lastFocusedWasLeftEdge by mutableStateOf(false)
    var activeFocusedRequester by mutableStateOf<FocusRequester?>(null)
    var activeLeftEdgeRequester by mutableStateOf<FocusRequester?>(null)
    val isAtLeftEdge: Boolean get() = activeLeftEdgeRequester != null
}

private val LocalQuickNavigationFocusMemory = compositionLocalOf<QuickNavigationFocusMemory?> { null }
internal val LocalTvQuickNavigationExpanded = compositionLocalOf { false }

/** Records the exact TV focus target so dismissing the overlay can return to it. */
fun Modifier.trackTvQuickNavigationFocus(isLeftEdge: Boolean = false): Modifier = composed {
    val memory = LocalQuickNavigationFocusMemory.current ?: return@composed this
    val requester = remember { FocusRequester() }
    DisposableEffect(requester) {
        onDispose {
            if (memory.activeFocusedRequester == requester) {
                memory.activeFocusedRequester = null
            }
            if (memory.activeLeftEdgeRequester == requester) {
                memory.activeLeftEdgeRequester = null
            }
        }
    }
    this
        .focusRequester(requester)
        .onFocusChanged {
            if (it.isFocused) {
                memory.activeFocusedRequester = requester
                memory.lastFocusedRequester = requester
                memory.lastFocusedWasLeftEdge = isLeftEdge
                if (isLeftEdge) memory.activeLeftEdgeRequester = requester
                else if (memory.activeLeftEdgeRequester == requester) memory.activeLeftEdgeRequester = null
            } else {
                if (memory.activeFocusedRequester == requester) memory.activeFocusedRequester = null
                if (isLeftEdge && memory.activeLeftEdgeRequester == requester) memory.activeLeftEdgeRequester = null
            }
        }
}

/**
 * TV içeriğine doğal odak aramasına katılan görünmez bir sol sınır ve gizli Hızlı Menü ekler.
 * İçerikte hedef bulunduğu sürece LEFT olayı bu bileşene ulaşmaz; yalnızca en soldaki
 * öğeden bir kez daha sola gidildiğinde görünmez sınır odak alıp menüyü açar.
 */
@Composable
fun TvQuickNavigationHost(
    isTv: Boolean,
    currentSection: MainSection,
    onSectionSelected: (MainSection) -> Unit,
    onSourcesSelected: () -> Unit,
    isSourcesFlowActive: Boolean = false,
    isModalDialogOpen: Boolean = false,
    suppressBoundaryFocus: Boolean = false,
    onInfoBarStyleSelected: (() -> Unit)? = null,
    infoBarStyle: InfoBarStyle = InfoBarStyle.COMPACT,
    fallbackFocusRequester: FocusRequester? = null,
    activePlaylistName: String? = null,
    activeMediaExtensionName: String? = null,
    content: @Composable () -> Unit,
) {
    if (!isTv) {
        content()
        return
    }

    var isVisible by remember { mutableStateOf(false) }
    var restoreContentFocus by remember { mutableStateOf(false) }
    var focusToRestore by remember { mutableStateOf<FocusRequester?>(null) }
    var awaitingSourcesFlowCompletion by remember { mutableStateOf(false) }
    var sourcesFlowWasActive by remember { mutableStateOf(false) }
    val boundaryFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val focusMemory = remember { QuickNavigationFocusMemory() }
    val windowInfo = LocalWindowInfo.current
    var wasModalDialogOpen by remember { mutableStateOf(isModalDialogOpen) }
    var pendingDialogFocusRestore by remember { mutableStateOf(false) }

    fun requestTrackedContentFocus(): Boolean {
        val rememberedFocusRestored = focusToRestore?.let { requester ->
            runCatching { requester.requestFocus() }.getOrDefault(false)
        } ?: false
        if (rememberedFocusRestored) return true

        return fallbackFocusRequester?.let { requester ->
            runCatching { requester.requestFocus() }.getOrDefault(false)
        } ?: false
    }

    fun tryRestoreLastContentFocus(): Boolean {
        val restored = focusMemory.lastFocusedRequester?.let { requester ->
            runCatching { requester.requestFocus() }.getOrDefault(false)
        } ?: false
        if (restored) return true
        return fallbackFocusRequester?.let { requester ->
            runCatching { requester.requestFocus() }.getOrDefault(false)
        } ?: false
    }

    LaunchedEffect(isModalDialogOpen, windowInfo.isWindowFocused) {
        if (wasModalDialogOpen && !isModalDialogOpen) {
            pendingDialogFocusRestore = true
        }
        wasModalDialogOpen = isModalDialogOpen
        if (pendingDialogFocusRestore && !isModalDialogOpen && !isVisible && !isSourcesFlowActive &&
            !awaitingSourcesFlowCompletion && windowInfo.isWindowFocused
        ) {
            val restored = if (focusMemory.activeFocusedRequester != null) {
                true
            } else {
                tryRestoreLastContentFocus()
            }
            if (!restored) {
                withFrameNanos { }
                if (focusMemory.activeFocusedRequester == null) {
                    tryRestoreLastContentFocus()
                }
            }
            pendingDialogFocusRestore = false
        }
    }

    LaunchedEffect(isSourcesFlowActive, awaitingSourcesFlowCompletion) {
        if (awaitingSourcesFlowCompletion) {
            if (isSourcesFlowActive) {
                sourcesFlowWasActive = true
            } else if (sourcesFlowWasActive) {
                sourcesFlowWasActive = false
                awaitingSourcesFlowCompletion = false
                restoreContentFocus = true
            }
        }
    }

    LaunchedEffect(isVisible, restoreContentFocus) {
        if (!isVisible && restoreContentFocus) {
            withFrameNanos { }
            val restored = requestTrackedContentFocus()
            if (!restored) {
                withFrameNanos { }
                runCatching { boundaryFocusRequester.requestFocus() }
                withFrameNanos { }
                focusManager.moveFocus(FocusDirection.Right)
            }
            if (!awaitingSourcesFlowCompletion) {
                focusToRestore = null
            }
            restoreContentFocus = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalQuickNavigationFocusMemory provides focusMemory,
                LocalTvQuickNavigationExpanded provides isVisible,
            ) {
                content()
            }
        }

        // Tam yükseklikteki dar sınır yalnızca sol kenardaki bir öğe odaklıyken yatay odak aramasında aday olur.
        val canOpenQuickNavFromEdge = !isVisible &&
            !isSourcesFlowActive &&
            !awaitingSourcesFlowCompletion &&
            !isModalDialogOpen &&
            !suppressBoundaryFocus &&
            focusMemory.lastFocusedRequester != null &&
            focusMemory.lastFocusedWasLeftEdge
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(1.dp)
                .alpha(0f)
                .focusRequester(boundaryFocusRequester)
                .onFocusChanged { state ->
                    if (state.isFocused && canOpenQuickNavFromEdge && !restoreContentFocus) {
                        focusToRestore = focusMemory.lastFocusedRequester
                        isVisible = true
                    }
                }
                .focusable(canOpenQuickNavFromEdge || restoreContentFocus)
                .testTag("tv_quick_navigation_boundary"),
        )

        if (!isVisible && !isSourcesFlowActive && !awaitingSourcesFlowCompletion) {
            TvQuickNavigationEdgeCue(
                highlighted = focusMemory.isAtLeftEdge,
                onClick = {
                    focusToRestore = focusMemory.lastFocusedRequester
                    isVisible = true
                },
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }

        TvQuickNavigationOverlay(
            isVisible = isVisible,
            currentSection = currentSection,
            infoBarStyle = infoBarStyle,
            activePlaylistName = activePlaylistName,
            activeMediaExtensionName = activeMediaExtensionName,
            onSectionSelected = { section ->
                if (section != currentSection) {
                    focusToRestore = null
                    onSectionSelected(section)
                }
            },
            onSourcesSelected = {
                isVisible = false
                awaitingSourcesFlowCompletion = true
                sourcesFlowWasActive = false
                restoreContentFocus = false
                onSourcesSelected()
            },
            onInfoBarStyleSelected = onInfoBarStyleSelected,
            onDismiss = {
                // Menü öğesi kaldırılmadan önce odağı içeriğe taşı; aksi halde odak üst çubuğa kayabilir.
                val restoredBeforeDismiss = requestTrackedContentFocus()
                isVisible = false
                restoreContentFocus = !restoredBeforeDismiss
                if (restoredBeforeDismiss) {
                    focusToRestore = null
                }
            },
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvQuickNavigationOverlay(
    isVisible: Boolean,
    currentSection: MainSection,
    onSectionSelected: (MainSection) -> Unit,
    onSourcesSelected: () -> Unit,
    onInfoBarStyleSelected: (() -> Unit)?,
    onDismiss: () -> Unit,
    infoBarStyle: InfoBarStyle = InfoBarStyle.COMPACT,
    activePlaylistName: String? = null,
    activeMediaExtensionName: String? = null,
) {
    if (!isVisible) return

    val liveTvTitle = stringResource(R.string.quick_nav_live_tv)
    val mediaTitle = stringResource(R.string.quick_nav_movies_series)
    val settingsTitle = stringResource(R.string.quick_nav_settings)
    val appearanceGroup = stringResource(R.string.quick_nav_group_appearance)
    val compactTitle = stringResource(R.string.quick_nav_style_compact)
    val detailedTitle = stringResource(R.string.quick_nav_style_detailed)

    val items = remember(
        onInfoBarStyleSelected,
        infoBarStyle,
        activePlaylistName,
        activeMediaExtensionName,
        liveTvTitle,
        mediaTitle,
        settingsTitle,
        appearanceGroup,
        compactTitle,
        detailedTitle,
    ) {
        buildQuickNavigationItems(
            activePlaylistName = activePlaylistName,
            activeMediaExtensionName = activeMediaExtensionName,
            hasInfoStyleToggle = onInfoBarStyleSelected != null,
            liveTvTitle = liveTvTitle,
            mediaTitle = mediaTitle,
            settingsTitle = settingsTitle,
            appearanceGroup = appearanceGroup,
            compactTitle = compactTitle,
            detailedTitle = detailedTitle,
        )
    }
    val itemFocusRequesters = remember(items.size) { List(items.size) { FocusRequester() } }
    val selectedIndex = items.indexOfFirst { it.section == currentSection }.coerceAtLeast(0)

    BackHandler(enabled = true, onBack = onDismiss)

    LaunchedEffect(currentSection) {
        withFrameNanos { }
        itemFocusRequesters[selectedIndex].requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .testTag("tv_quick_navigation"),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.225f)
                .border(1.dp, Color.White.copy(alpha = 0.10f), RectangleShape),
            shape = RectangleShape,
            colors = SurfaceDefaults.colors(containerColor = Color(0xFF070B12)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.quick_nav_title),
                    color = EmirCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.10f)),
                )
                Spacer(modifier = Modifier.height(32.dp))

                Column(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items.forEachIndexed { index, item ->
                        if (item.groupHeader != null) {
                            if (index > 0) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp)
                                        .height(1.dp)
                                        .background(Color.White.copy(alpha = 0.08f)),
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                            if (item.groupHeader.isNotBlank()) {
                                Text(
                                    text = item.groupHeader,
                                    color = Color.LightGray.copy(alpha = 0.55f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 14.dp, top = 2.dp, bottom = 4.dp),
                                )
                            }
                        }

                        val isSelected = when (item.action) {
                            QuickNavigationAction.SECTION -> item.section == currentSection
                            QuickNavigationAction.INFO_STYLE -> item.targetStyle == infoBarStyle
                            QuickNavigationAction.SOURCES -> false
                        }
                        val selectItem: () -> Unit = {
                            when (item.action) {
                                QuickNavigationAction.SECTION -> {
                                    if (item.section == currentSection) onDismiss()
                                    else item.section?.let(onSectionSelected)
                                }
                                QuickNavigationAction.SOURCES -> onSourcesSelected()
                                QuickNavigationAction.INFO_STYLE -> {
                                    if (item.targetStyle == infoBarStyle) onDismiss()
                                    else if (item.targetStyle != null) onInfoBarStyleSelected?.invoke()
                                }
                            }
                        }

                        QuickNavigationMenuItem(
                            item = item,
                            isSelected = isSelected,
                            focusRequester = itemFocusRequesters[index],
                            upFocusRequester = if (index > 0) itemFocusRequesters[index - 1] else FocusRequester.Cancel,
                            downFocusRequester = if (index < items.lastIndex) itemFocusRequesters[index + 1] else FocusRequester.Cancel,
                            onDismiss = onDismiss,
                            onSelect = selectItem,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickNavigationMenuItem(
    item: QuickNavigationItem,
    isSelected: Boolean,
    focusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onDismiss: () -> Unit,
    onSelect: () -> Unit,
) {
    var isFocused by remember(item.title, item.action, item.targetStyle) { mutableStateOf(false) }
    val containerBg = when {
        isFocused -> Color(0xFF1E3F68)
        isSelected -> Color(0xFF16253B)
        else -> Color.Transparent
    }
    val borderStroke = if (isFocused) BorderStroke(2.dp, EmirFocusBorder) else BorderStroke(0.dp, Color.Transparent)
    val itemTag = when (item.action) {
        QuickNavigationAction.SECTION -> "tv_quick_navigation_${item.section?.name}"
        QuickNavigationAction.SOURCES -> "tv_quick_navigation_SOURCES"
        QuickNavigationAction.INFO_STYLE -> "tv_quick_navigation_${item.action.name}_${item.targetStyle?.name}"
    }

    Surface(
        onClick = onSelect,
        colors = ClickableSurfaceDefaults.colors(containerColor = containerBg, focusedContainerColor = containerBg),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .focusProperties {
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
                up = upFocusRequester
                down = downFocusRequester
            }
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                when {
                    event.key == Key.DirectionRight || event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (event.type == KeyEventType.KeyUp) onDismiss()
                        true
                    }
                    event.key == Key.DirectionCenter || event.key == Key.Enter ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER -> {
                        if (event.type == KeyEventType.KeyUp) onSelect()
                        true
                    }
                    else -> false
                }
            }
            .border(borderStroke, RoundedCornerShape(8.dp))
            .testTag(itemTag),
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .width(3.5.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFF00E5FF)),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val iconTint = if (isFocused || isSelected) Color.White else Color(0xFFBAC7D5)
                when {
                    item.infoStyleIcon != null -> InfoStyleLineIcon(item.infoStyleIcon, iconTint, Modifier.size(18.dp))
                    item.iconVector != null -> Icon(item.iconVector, null, Modifier.size(18.dp), tint = iconTint)
                    item.iconResId != null -> Icon(painterResource(item.iconResId), null, Modifier.size(18.dp), tint = iconTint)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = if (isFocused || isSelected) Color.White else Color.LightGray.copy(alpha = 0.85f),
                        fontSize = 13.5.sp,
                        fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!item.subtitle.isNullOrBlank()) {
                        Text(
                            text = item.subtitle,
                            color = if (isFocused || isSelected) EmirCyan.copy(alpha = 0.9f) else Color.LightGray.copy(alpha = 0.55f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color(0xFF00E5FF),
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoStyleLineIcon(
    style: InfoBarStyle,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stroke = 1.6.dp.toPx()
        val rectW = size.width * 0.84f
        val rectH = size.height * 0.64f
        val left = (size.width - rectW) / 2f
        val top = (size.height - rectH) / 2f
        drawRoundRect(
            color = tint,
            topLeft = Offset(left, top),
            size = Size(rectW, rectH),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = Stroke(width = stroke),
        )
        if (style == InfoBarStyle.COMPACT) {
            val lineY = top + rectH * 0.70f
            drawLine(tint, Offset(left + rectW * 0.22f, lineY), Offset(left + rectW * 0.78f, lineY), stroke * 1.15f, cap = StrokeCap.Round)
        } else {
            val y1 = top + rectH * 0.50f
            val y2 = top + rectH * 0.74f
            drawLine(tint, Offset(left + rectW * 0.20f, y1), Offset(left + rectW * 0.80f, y1), stroke, cap = StrokeCap.Round)
            drawLine(tint, Offset(left + rectW * 0.20f, y2), Offset(left + rectW * 0.58f, y2), stroke, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun TvQuickNavigationEdgeCue(
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val arrowArm by animateDpAsState(if (highlighted) 3.4.dp else 2.8.dp, tween(160), label = "tv_edge_cue_arm")
    val arrowStroke by animateDpAsState(if (highlighted) 2.1.dp else 1.6.dp, tween(160), label = "tv_edge_cue_stroke")
    val arrowColor by animateColorAsState(
        if (highlighted) Color(0xFF00E5FF) else Color(0xFF9FB0C4).copy(alpha = 0.65f),
        tween(160),
        label = "tv_edge_cue_arrow",
    )
    val edgeCueCd = stringResource(R.string.quick_nav_edge_cue_cd)
    Box(
        modifier = modifier
            .width(10.dp)
            .height(36.dp)
            .focusProperties { canFocus = false }
            .pointerInput(Unit) { detectTapGestures { onClick() } }
            .semantics { contentDescription = edgeCueCd }
            .testTag("tv_quick_navigation_edge_cue"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = 4.5.dp.toPx()
            val cy = size.height * 0.50f
            val arm = arrowArm.toPx()
            val chevron = Path().apply {
                moveTo(cx + arm * 0.55f, cy - arm)
                lineTo(cx - arm * 0.65f, cy)
                lineTo(cx + arm * 0.55f, cy + arm)
            }
            drawPath(
                path = chevron,
                color = arrowColor,
                style = Stroke(width = arrowStroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private fun buildQuickNavigationItems(
    activePlaylistName: String?,
    activeMediaExtensionName: String?,
    hasInfoStyleToggle: Boolean,
    liveTvTitle: String,
    mediaTitle: String,
    settingsTitle: String,
    appearanceGroup: String,
    compactTitle: String,
    detailedTitle: String,
): List<QuickNavigationItem> = buildList {
    add(QuickNavigationItem(MainSection.LIVE_TV, liveTvTitle, activePlaylistName?.ifBlank { null }, QuickNavigationAction.SECTION, iconResId = R.drawable.ic_live_tv))
    add(QuickNavigationItem(MainSection.MEDIA, mediaTitle, activeMediaExtensionName?.ifBlank { null }, QuickNavigationAction.SECTION, iconResId = R.drawable.ic_video_library))
    add(QuickNavigationItem(null, settingsTitle, action = QuickNavigationAction.SOURCES, groupHeader = "", iconVector = Icons.Default.Settings))
    if (hasInfoStyleToggle) {
        add(QuickNavigationItem(null, compactTitle, action = QuickNavigationAction.INFO_STYLE, targetStyle = InfoBarStyle.COMPACT, groupHeader = appearanceGroup, infoStyleIcon = InfoBarStyle.COMPACT))
        add(QuickNavigationItem(null, detailedTitle, action = QuickNavigationAction.INFO_STYLE, targetStyle = InfoBarStyle.MODERN, infoStyleIcon = InfoBarStyle.MODERN))
    }
}
