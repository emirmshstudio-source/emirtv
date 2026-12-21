package com.example.emirtv.util

import android.view.KeyEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import java.util.Collections
import java.util.WeakHashMap

/**
 * Android TV için güvenli D-Pad "Enter/OK" (Center) tıklamalarını dinler.
 * Compose TV'de bazı donanımlar `.clickable` olayını yutabildiği için,
 * doğrudan donanım seviyesi key olayı yakalanır.
 */
fun Modifier.onDpadClick(onClick: () -> Unit): Modifier = this
    .onKeyEvent { event ->
        if (event.type == KeyEventType.KeyUp &&
            (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
             event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
        ) {
            onClick()
            true
        } else {
            false
        }
    }

/**
 * Hem normal OK hem de uzun basma / menü tuşunu dinleyen versiyon.
 * Uzun basma tetiklendikten sonra bırakılan KeyUp olayının normal tıklamaya dönüşmesini önler.
 */
fun Modifier.onDpadClick(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
): Modifier = this then DpadLongPressElement(onClick = onClick, onLongClick = onLongClick)

private data class DpadLongPressElement(
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)?,
) : ModifierNodeElement<DpadLongPressNode>() {
    override fun create() = DpadLongPressNode(onClick = onClick, onLongClick = onLongClick)

    override fun update(node: DpadLongPressNode) {
        node.onClick = onClick
        node.onLongClick = onLongClick
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "onDpadClick"
    }
}

private class DpadLongPressNode(
    var onClick: () -> Unit,
    var onLongClick: (() -> Unit)?,
) : Modifier.Node(), KeyInputModifierNode {
    private var sawFreshCenterDown = false
    private var longPressTriggered = false

    override fun onDetach() {
        sawFreshCenterDown = false
        longPressTriggered = false
    }

    override fun onPreKeyEvent(event: ComposeKeyEvent): Boolean {
        val native = event.nativeKeyEvent
        if (native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            native.keyCode == KeyEvent.KEYCODE_ENTER
        ) {
            return when (event.type) {
                KeyEventType.KeyDown -> {
                    if (native.repeatCount == 0) {
                        sawFreshCenterDown = true
                        longPressTriggered = false
                    } else if (onLongClick != null && (native.isLongPress || native.repeatCount > 0) && !longPressTriggered) {
                        longPressTriggered = true
                        onLongClick?.invoke()
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    val consumed = when {
                        longPressTriggered -> true
                        sawFreshCenterDown -> {
                            onClick()
                            true
                        }
                        else -> false
                    }
                    sawFreshCenterDown = false
                    longPressTriggered = false
                    consumed
                }
                else -> false
            }
        }
        if (onLongClick != null && event.type == KeyEventType.KeyUp &&
            (native.keyCode == KeyEvent.KEYCODE_MENU || native.keyCode == KeyEvent.KEYCODE_BUTTON_X)
        ) {
            onLongClick?.invoke()
            return true
        }
        return false
    }

    override fun onKeyEvent(event: ComposeKeyEvent): Boolean = false
}

/**
 * Bileşen ekrana çizildiği (layout tree'ye eklendiği) an
 * gecikmesiz olarak odak (focus) atanmasını sağlar.
 *
 * Tek seferliktir: her yerleşimde yeniden istemez, böylece arka plandaki
 * öğeler (bilgi çubuğu vb.) açık dialogtan odağı çalıp durmaz.
 *
 * Güvensiz `delay()` bazlı odaklanma hack'lerinin yerine kullanılmalıdır.
 */
private val initialFocusGranted: MutableSet<FocusRequester> =
    Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<FocusRequester, Boolean>()))

fun Modifier.requestInitialFocus(focusRequester: FocusRequester): Modifier = this
    .onGloballyPositioned {
        if (initialFocusGranted.add(focusRequester)) {
            try {
                focusRequester.requestFocus()
            } catch (e: Exception) {
                // Node daha yerleşmedi; bir sonraki yerleşimde tekrar dene.
                initialFocusGranted.remove(focusRequester)
            }
        }
    }
