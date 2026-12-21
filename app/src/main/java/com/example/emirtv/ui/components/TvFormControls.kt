package com.example.emirtv.ui.components

import androidx.compose.ui.graphics.SolidColor
import com.example.emirtv.ui.theme.EmirFocusBorder
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.util.onDpadClick
import android.util.Log
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType

@Composable
internal fun FieldLineIcon(
    icon: String,
    tint: Color,
    modifier: Modifier = Modifier,
    isPasswordVisible: Boolean = false
) {
    Canvas(modifier = Modifier.testTag("field_line_icon_$icon").then(modifier).size(18.dp)) {
        val iconScale = (size.minDimension / 18.dp.toPx()).coerceAtLeast(0.1f)
        val stroke = Stroke(width = 1.5.dp.toPx() / iconScale.coerceAtLeast(0.8f), cap = StrokeCap.Round)
        scale(scale = iconScale, pivot = Offset.Zero) {
            when (icon) {
            "home" -> {
                val homeStroke = Stroke(
                    width = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val roofPath = Path().apply {
                    moveTo(2.5.dp.toPx(), 8.5.dp.toPx())
                    lineTo(9.dp.toPx(), 3.dp.toPx())
                    lineTo(15.5.dp.toPx(), 8.5.dp.toPx())
                }
                drawPath(path = roofPath, color = tint, style = homeStroke)

                val bodyPath = Path().apply {
                    moveTo(4.5.dp.toPx(), 8.5.dp.toPx())
                    lineTo(4.5.dp.toPx(), 15.5.dp.toPx())
                    lineTo(7.2.dp.toPx(), 15.5.dp.toPx())
                    lineTo(7.2.dp.toPx(), 11.2.dp.toPx())
                    lineTo(10.8.dp.toPx(), 11.2.dp.toPx())
                    lineTo(10.8.dp.toPx(), 15.5.dp.toPx())
                    lineTo(13.5.dp.toPx(), 15.5.dp.toPx())
                    lineTo(13.5.dp.toPx(), 8.5.dp.toPx())
                }
                drawPath(path = bodyPath, color = tint, style = homeStroke)
            }
            "search" -> {
                drawCircle(
                    color = tint,
                    center = Offset(7.5.dp.toPx(), 7.5.dp.toPx()),
                    radius = 4.8.dp.toPx(),
                    style = stroke,
                )
                drawLine(
                    color = tint,
                    start = Offset(11.dp.toPx(), 11.dp.toPx()),
                    end = Offset(16.dp.toPx(), 16.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round,
                )
            }
            "history" -> {
                val center = Offset(9.dp.toPx(), 9.dp.toPx())
                drawCircle(
                    color = tint,
                    center = center,
                    radius = 6.2.dp.toPx(),
                    style = stroke,
                )
                drawLine(
                    color = tint,
                    start = center,
                    end = Offset(9.dp.toPx(), 5.6.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = tint,
                    start = center,
                    end = Offset(11.8.dp.toPx(), 10.6.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round,
                )
            }
            "tv" -> {
                // TV Ekranı & Ayak
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(1.5.dp.toPx(), 2.dp.toPx()),
                    size = Size(15.dp.toPx(), 11.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = stroke
                )
                drawLine(
                    color = tint,
                    start = Offset(9.dp.toPx(), 13.dp.toPx()),
                    end = Offset(9.dp.toPx(), 15.5.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(5.5.dp.toPx(), 15.5.dp.toPx()),
                    end = Offset(12.5.dp.toPx(), 15.5.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
            }
            "live_tv" -> {
                // Canlı TV Ekranı & Anten
                drawLine(
                    color = tint,
                    start = Offset(6.2.dp.toPx(), 2.5.dp.toPx()),
                    end = Offset(9.dp.toPx(), 5.5.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(11.8.dp.toPx(), 2.5.dp.toPx()),
                    end = Offset(9.dp.toPx(), 5.5.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(2.dp.toPx(), 5.5.dp.toPx()),
                    size = Size(14.dp.toPx(), 10.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = stroke
                )
            }
            "movie" -> {
                // Film Şeridi Çerçevesi
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(2.dp.toPx(), 2.5.dp.toPx()),
                    size = Size(14.dp.toPx(), 13.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = stroke
                )
                drawLine(color = tint, start = Offset(5.dp.toPx(), 2.5.dp.toPx()), end = Offset(5.dp.toPx(), 15.5.dp.toPx()), strokeWidth = stroke.width)
                drawLine(color = tint, start = Offset(13.dp.toPx(), 2.5.dp.toPx()), end = Offset(13.dp.toPx(), 15.5.dp.toPx()), strokeWidth = stroke.width)
                drawLine(color = tint, start = Offset(5.dp.toPx(), 9.dp.toPx()), end = Offset(13.dp.toPx(), 9.dp.toPx()), strokeWidth = stroke.width)
                drawLine(color = tint, start = Offset(2.dp.toPx(), 6.8.dp.toPx()), end = Offset(5.dp.toPx(), 6.8.dp.toPx()), strokeWidth = stroke.width)
                drawLine(color = tint, start = Offset(2.dp.toPx(), 11.2.dp.toPx()), end = Offset(5.dp.toPx(), 11.2.dp.toPx()), strokeWidth = stroke.width)
                drawLine(color = tint, start = Offset(13.dp.toPx(), 6.8.dp.toPx()), end = Offset(16.dp.toPx(), 6.8.dp.toPx()), strokeWidth = stroke.width)
                drawLine(color = tint, start = Offset(13.dp.toPx(), 11.2.dp.toPx()), end = Offset(16.dp.toPx(), 11.2.dp.toPx()), strokeWidth = stroke.width)
            }
            "series" -> {
                // Dizi / Katmanlı Bölüm Kartları
                val lineStroke = Stroke(width = stroke.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val backCard = Path().apply {
                    moveTo(2.5.dp.toPx(), 12.5.dp.toPx())
                    lineTo(2.5.dp.toPx(), 4.5.dp.toPx())
                    quadraticTo(2.5.dp.toPx(), 2.8.dp.toPx(), 4.2.dp.toPx(), 2.8.dp.toPx())
                    lineTo(12.dp.toPx(), 2.8.dp.toPx())
                }
                drawPath(path = backCard, color = tint, style = lineStroke)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(5.2.dp.toPx(), 5.5.dp.toPx()),
                    size = Size(10.8.dp.toPx(), 10.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = stroke
                )
                val play = Path().apply {
                    moveTo(9.4.dp.toPx(), 8.3.dp.toPx())
                    lineTo(12.6.dp.toPx(), 10.5.dp.toPx())
                    lineTo(9.4.dp.toPx(), 12.7.dp.toPx())
                    close()
                }
                drawPath(path = play, color = tint, style = lineStroke)
            }
            "globe" -> {
                // Küre & Ağ Meridyenleri
                val center = Offset(9.dp.toPx(), 9.dp.toPx())
                val radius = 7.dp.toPx()
                drawCircle(color = tint, center = center, radius = radius, style = stroke)
                drawLine(
                    color = tint,
                    start = Offset(2.dp.toPx(), 9.dp.toPx()),
                    end = Offset(16.dp.toPx(), 9.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
                drawOval(
                    color = tint,
                    topLeft = Offset(5.5.dp.toPx(), 2.dp.toPx()),
                    size = Size(7.dp.toPx(), 14.dp.toPx()),
                    style = stroke
                )
            }
            "user" -> {
                // Kullanıcı Başı & Gövde Çizgisi
                drawCircle(
                    color = tint,
                    center = Offset(9.dp.toPx(), 5.5.dp.toPx()),
                    radius = 3.2.dp.toPx(),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 190f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(2.5.dp.toPx(), 10.dp.toPx()),
                    size = Size(13.dp.toPx(), 11.dp.toPx()),
                    style = stroke
                )
            }
            "lock" -> {
                // Asma Kilit
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(3.5.dp.toPx(), 7.5.dp.toPx()),
                    size = Size(11.dp.toPx(), 8.5.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(5.5.dp.toPx(), 2.2.dp.toPx()),
                    size = Size(7.dp.toPx(), 7.dp.toPx()),
                    style = stroke
                )
                drawCircle(
                    color = tint,
                    center = Offset(9.dp.toPx(), 11.7.dp.toPx()),
                    radius = 1.1.dp.toPx()
                )
            }
            "link" -> {
                // Bağlantı Zinciri
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(2.5.dp.toPx(), 4.dp.toPx()),
                    size = Size(7.5.dp.toPx(), 10.dp.toPx()),
                    cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx()),
                    style = stroke
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(8.dp.toPx(), 4.dp.toPx()),
                    size = Size(7.5.dp.toPx(), 10.dp.toPx()),
                    cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx()),
                    style = stroke
                )
            }
            "tag" -> {
                // Etiket (liste / sağlayıcı adı alanları)
                val tagPath = Path().apply {
                    moveTo(2.dp.toPx(), 9.dp.toPx())
                    lineTo(6.5.dp.toPx(), 4.dp.toPx())
                    lineTo(15.5.dp.toPx(), 4.dp.toPx())
                    lineTo(15.5.dp.toPx(), 14.dp.toPx())
                    lineTo(6.5.dp.toPx(), 14.dp.toPx())
                    close()
                }
                drawPath(
                    path = tagPath,
                    color = tint,
                    style = Stroke(width = stroke.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawCircle(
                    color = tint,
                    center = Offset(7.5.dp.toPx(), 9.dp.toPx()),
                    radius = 1.3.dp.toPx(),
                    style = stroke
                )
            }
            "plugin" -> {
                // Eklenti / Modül Küpü & Pini
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(3.dp.toPx(), 4.5.dp.toPx()),
                    size = Size(12.dp.toPx(), 10.5.dp.toPx()),
                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                    style = stroke
                )
                drawLine(
                    color = tint,
                    start = Offset(9.dp.toPx(), 2.dp.toPx()),
                    end = Offset(9.dp.toPx(), 4.5.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = tint,
                    center = Offset(9.dp.toPx(), 9.8.dp.toPx()),
                    radius = 1.8.dp.toPx(),
                    style = stroke
                )
            }
            "appearance" -> {
                // Görünüm kaydırıcıları (üst bar düğmesiyle aynı çizgi dili)
                drawLine(
                    color = tint,
                    start = Offset(2.dp.toPx(), 6.dp.toPx()),
                    end = Offset(16.dp.toPx(), 6.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(2.dp.toPx(), 12.dp.toPx()),
                    end = Offset(16.dp.toPx(), 12.dp.toPx()),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = tint,
                    center = Offset(6.5.dp.toPx(), 6.dp.toPx()),
                    radius = 2.2.dp.toPx(),
                    style = stroke
                )
                drawCircle(
                    color = tint,
                    center = Offset(11.5.dp.toPx(), 12.dp.toPx()),
                    radius = 2.2.dp.toPx(),
                    style = stroke
                )
            }
            "eye" -> {
                // Göz Konturu
                drawArc(
                    color = tint,
                    startAngle = 25f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(1.5.dp.toPx(), 2.dp.toPx()),
                    size = Size(15.dp.toPx(), 10.dp.toPx()),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(1.5.dp.toPx(), 6.dp.toPx()),
                    size = Size(15.dp.toPx(), 10.dp.toPx()),
                    style = stroke
                )
                // Göz Bebeği
                drawCircle(
                    color = tint,
                    center = Offset(9.dp.toPx(), 9.dp.toPx()),
                    radius = 2.dp.toPx(),
                    style = if (isPasswordVisible) Stroke(width = 1.6.dp.toPx() / iconScale.coerceAtLeast(0.8f)) else stroke
                )
                // Şifre gizliyken üzeri çizili (Eye-off)
                if (!isPasswordVisible) {
                    drawLine(
                        color = tint,
                        start = Offset(3.5.dp.toPx(), 14.5.dp.toPx()),
                        end = Offset(14.5.dp.toPx(), 3.5.dp.toPx()),
                        strokeWidth = stroke.width,
                        cap = StrokeCap.Round
                    )
                }
            }
            }
        }
    }
}

/** Klavyedeki İleri ile bir sonraki TvInputField'a geçilirken yazma modunu korur (yalnızca ana iş parçacığı). */
private var continueEditingOnNextFocus = false

private val emptyKeyboardActionScope = object : androidx.compose.foundation.text.KeyboardActionScope {
    override fun defaultKeyboardAction(imeAction: ImeAction) = Unit
}

@Composable
internal fun TvInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    icon: String = "",
    isLoading: Boolean = false,
    isPassword: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    tvNavigation: Boolean? = null,
    horizontalDpadNavigation: Boolean = false,
    compact: Boolean = false,
    compactHeight: Dp? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val isTv = tvNavigation ?: remember(context) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            context.packageManager.hasSystemFeature("android.hardware.type.television")
    }
    // String tabanlı TextField odak alınca, salt okunur değilse klavyeyi hemen açar ve
    // KeyboardOptions.showKeyboardOnFocus'u desteklemez. TV'de kutu, OK'a basılana
    // (veya klavyedeki İleri ile gelinene) kadar salt okunur tutulur. Telefonda
    // normal TextField davranışı korunur; dokunma doğrudan yazmayı başlatır.
    var isEditing by remember { mutableStateOf(false) }
    var pendingEnterSubmit by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(TextRange(value.length)) }
    var composition by remember { mutableStateOf<TextRange?>(null) }
    var syncedText by remember { mutableStateOf(value) }
    val activeSelection = if (value == syncedText) {
        TextRange(selection.start.coerceIn(0, value.length), selection.end.coerceIn(0, value.length))
    } else {
        TextRange(value.length)
    }
    val activeComposition = if (value == syncedText) composition else null
    val fieldValue = TextFieldValue(text = value, selection = activeSelection, composition = activeComposition)
    val handleFieldValueChange: (TextFieldValue) -> Unit = { next ->
        syncedText = next.text
        selection = next.selection
        composition = next.composition
        if (next.text != value) onValueChange(next.text)
    }
    // Şifre göz simgesi TextField'ın içinde kaldığı için D-Pad SAĞ ile ona açıkça geçilir.
    val fieldFocusRequester = remember { FocusRequester() }
    val eyeFocusRequester = remember { FocusRequester() }
    var isEyeFocused by remember { mutableStateOf(false) }
    val tvKeyboardActions = remember(keyboardActions) {
        val onNext = keyboardActions.onNext ?: return@remember keyboardActions
        KeyboardActions(
            onDone = keyboardActions.onDone,
            onGo = keyboardActions.onGo,
            onNext = {
                // Odak değişimi senkron işlenir; bayrak yalnızca bu geçiş sırasında geçerlidir.
                continueEditingOnNextFocus = true
                try { onNext() } finally { continueEditingOnNextFocus = false }
            },
            onPrevious = keyboardActions.onPrevious,
            onSearch = keyboardActions.onSearch,
            onSend = keyboardActions.onSend
        )
    }

    val fieldModifier = modifier
        .fillMaxWidth()
        .focusRequester(fieldFocusRequester)
        .onFocusChanged {
            // isFocused: kutunun kendisi odakta (göz simgesi odaktayken false).
            isFocused = it.isFocused
            isEditing = it.isFocused && (!isTv || continueEditingOnNextFocus)
            if (!it.isFocused) pendingEnterSubmit = false
        }
        .onPreviewKeyEvent { event ->
            val onSearchAction = tvKeyboardActions.onSearch
            if (isTv && isFocused && isEditing &&
                keyboardOptions.imeAction == ImeAction.Search && onSearchAction != null &&
                (event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Search)
            ) {
                when (event.type) {
                    KeyEventType.KeyDown -> {
                        pendingEnterSubmit = true
                        return@onPreviewKeyEvent true
                    }
                    KeyEventType.KeyUp -> if (pendingEnterSubmit) {
                        pendingEnterSubmit = false
                        isEditing = false
                        onSearchAction(emptyKeyboardActionScope)
                        return@onPreviewKeyEvent true
                    }
                    else -> Unit
                }
            }
            if (isTv && event.type == KeyEventType.KeyDown) {
                val atStart = fieldValue.selection.collapsed && fieldValue.selection.start == 0
                val atEnd = fieldValue.selection.collapsed && fieldValue.selection.end >= value.length
                when (event.key) {
                    Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                    Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                    // Şifre kutusunda SAĞ: göz (göster/gizle) simgesine geç; satır sonunda ise sıradaki düğmeye çık.
                    Key.DirectionRight -> when {
                        !isFocused -> false
                        isEditing -> if (horizontalDpadNavigation && atEnd) {
                            val moved = focusManager.moveFocus(FocusDirection.Right)
                            if (moved) isEditing = false
                            moved
                        } else false
                        isPassword -> runCatching { eyeFocusRequester.requestFocus() }.getOrDefault(false)
                        horizontalDpadNavigation -> focusManager.moveFocus(FocusDirection.Right)
                        else -> false
                    }
                    Key.DirectionLeft -> if (horizontalDpadNavigation && isFocused && (!isEditing || atStart)) {
                        val moved = focusManager.moveFocus(FocusDirection.Left)
                        if (moved) isEditing = false
                        moved
                    } else false
                    // OK: yazma moduna geç; klavyeyi TextField kendisi açar.
                    // Zaten yazma modundaysa olay TextField'a bırakılır (klavyeyi yeniden açar).
                    // Göz simgesi odaktaysa OK ona bırakılır.
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!isFocused || isEditing) false else { isEditing = true; true }
                    }
                    else -> false
                }
            } else false
        }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                fontSize = if (compact) 11.sp else if (emphasized) 12.sp else 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isFocused) Color(0xFF00E5FF) else if (emphasized) Color(0xFFD8E5F3) else Color(0xFFB0BDD0),
                modifier = Modifier.padding(start = 2.dp, bottom = if (compact) 2.dp else if (emphasized) 4.dp else 3.dp)
            )
        }

        if (compact) {
            CompactInputField(
                value = fieldValue, onValueChange = handleFieldValueChange, placeholder = placeholder,
                icon = icon, isTv = isTv, focused = isFocused, readOnly = isTv && !isEditing,
                modifier = fieldModifier, keyboardOptions = keyboardOptions,
                keyboardActions = if (isTv) tvKeyboardActions else keyboardActions,
                isLoading = isLoading,
                isPassword = isPassword,
                passwordVisible = passwordVisible,
                onTogglePassword = if (isPassword) ({ passwordVisible = !passwordVisible }) else null,
                boxMinHeight = compactHeight ?: if (isTv) 36.dp else 48.dp,
                fieldMinHeight = compactHeight ?: 36.dp,
                textFontSize = if (compactHeight != null) 12.sp else 13.sp,
                placeholderFontSize = if (compactHeight != null) 11.sp else 12.sp,
            )
            return@Column
        }

        OutlinedTextField(
            value = fieldValue,
            onValueChange = handleFieldValueChange,
            placeholder = {
                if (placeholder.isNotEmpty()) {
                    Text(placeholder, fontSize = 12.sp, color = if (emphasized) Color(0xFFB0C4DC) else Color(0xFF5A6B82))
                }
            },
            leadingIcon = if (icon.isNotEmpty()) {
                {
                    FieldLineIcon(
                        icon = icon,
                        tint = if (isFocused) Color(0xFF00E5FF) else if (emphasized) Color(0xFFB0C4DC) else Color(0xFF788BA6),
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            } else null,
            trailingIcon = when {
                isLoading -> {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color(0xFF00E5FF),
                            strokeWidth = 2.dp,
                        )
                    }
                }
                isPassword -> {
                    {
                        Box(
                            modifier = Modifier
                                .focusRequester(eyeFocusRequester)
                                .onFocusChanged { isEyeFocused = it.isFocused }
                                .onPreviewKeyEvent { event ->
                                    // Göz simgesinden SOL ile kutuya geri dön.
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                        runCatching { fieldFocusRequester.requestFocus() }.isSuccess
                                    } else false
                                }
                                .clip(CircleShape)
                                .border(
                                    width = 2.dp,
                                    color = if (isEyeFocused) EmirFocusBorder else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { passwordVisible = !passwordVisible }
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            FieldLineIcon(
                                icon = "eye",
                                tint = if (passwordVisible) Color(0xFF00E5FF) else if (isFocused) Color(0xFFB0BDD0) else Color(0xFF788BA6),
                                isPasswordVisible = passwordVisible
                            )
                        }
                    }
                }
                else -> null
            },
            singleLine = true,
            visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
            readOnly = isTv && !isEditing,
            keyboardOptions = keyboardOptions,
            keyboardActions = if (isTv) tvKeyboardActions else keyboardActions,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedContainerColor = if (emphasized) Color(0xFF223A50) else Color(0xFF152030),
                unfocusedContainerColor = if (emphasized) Color(0xFF1D2B40) else Color(0xFF101724),
                focusedBorderColor = EmirFocusBorder,
                unfocusedBorderColor = if (emphasized) Color(0xFF6D87A4) else Color(0xFF2E415A),
                focusedLabelColor = Color(0xFF00E5FF),
                unfocusedLabelColor = Color(0xFF8E9BAE)
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = fieldModifier,
        )
    }
}

@Composable
internal fun TvPrimaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 38.dp else 46.dp)
            .clip(RoundedCornerShape(if (compact) 10.dp else 12.dp))
            .background(
                when {
                    !enabled -> Brush.horizontalGradient(listOf(Color(0xFF182232), Color(0xFF131A26)))
                    isFocused -> Brush.horizontalGradient(
                        listOf(
                            Color(0xFF2EFAFA),
                            Color(0xFF00C6FF),
                            Color(0xFF0072FF)
                        )
                    )
                    else -> Brush.horizontalGradient(
                        listOf(
                            Color(0xFF00E5FF),
                            Color(0xFF0091FF),
                            Color(0xFF0052D4)
                        )
                    )
                }
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                brush = if (isFocused) SolidColor(EmirFocusBorder)
                else if (enabled) Brush.horizontalGradient(
                    listOf(
                        Color(0xFF67E8F9).copy(alpha = 0.7f),
                        Color(0xFF38BDF8).copy(alpha = 0.4f),
                        Color(0xFF1D4ED8).copy(alpha = 0.2f)
                    )
                )
                else Brush.horizontalGradient(
                    listOf(
                        Color(0xFF2C3C52),
                        Color(0xFF212D3E)
                    )
                ),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { 
                isFocused = it.isFocused 
                Log.d("TvFocus", "TvPrimaryButton[$text] focusChanged: isFocused=${it.isFocused}, enabled=$enabled")
            }
            .focusable(enabled = enabled)
            .then(if (enabled) Modifier.onDpadClick {
                Log.d("TvFocus", "TvPrimaryButton[$text] onDpadClick")
                onClick()
            } else Modifier)
            .clickable(enabled = enabled, onClick = {
                Log.d("TvFocus", "TvPrimaryButton[$text] clickable")
                onClick()
            }),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) Color.White else Color(0xFF7687A0),
            fontSize = if (compact) 12.5.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            letterSpacing = 0.3.sp
        )
    }
}

@Composable
internal fun TvSecondaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isFocused) Brush.horizontalGradient(
                    listOf(
                        Color(0xFF2EFAFA),
                        Color(0xFF00C6FF),
                        Color(0xFF0072FF)
                    )
                )
                else Brush.horizontalGradient(
                    listOf(
                        Color(0xFF0D3F66),
                        Color(0xFF0A5890),
                        Color(0xFF0077B6)
                    )
                )
            )
            .border(
                width = if (isFocused) 2.dp else 1.2.dp,
                brush = if (isFocused) SolidColor(EmirFocusBorder)
                else Brush.horizontalGradient(
                    listOf(
                        Color(0xFF00E5FF).copy(alpha = 0.8f),
                        Color(0xFF38BDF8).copy(alpha = 0.5f)
                    )
                ),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { 
                isFocused = it.isFocused 
                Log.d("TvFocus", "TvSecondaryButton[$text] focusChanged: isFocused=${it.isFocused}, enabled=$enabled")
            }
            .focusable(enabled = enabled)
            .then(if (enabled) Modifier.onDpadClick {
                Log.d("TvFocus", "TvSecondaryButton[$text] onDpadClick")
                onClick()
            } else Modifier)
            .clickable(enabled = enabled, onClick = {
                Log.d("TvFocus", "TvSecondaryButton[$text] clickable")
                onClick()
            }),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (isFocused) Color.Black else if (enabled) Color(0xFFE2E8F0) else Color(0xFF64748B),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp
        )
    }
}

@Composable
internal fun TvActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFocusableOnTv: Boolean = true
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(
                when {
                    !enabled -> if (isFocused) Brush.horizontalGradient(listOf(Color(0xFF1E2F45), Color(0xFF1E2F45)))
                                else Brush.horizontalGradient(listOf(Color(0xFF162232), Color(0xFF162232)))
                    isFocused -> Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF0091FF)))
                    else -> Brush.horizontalGradient(
                        listOf(
                            Color(0xFF00E5FF).copy(alpha = 0.22f),
                            Color(0xFF0091FF).copy(alpha = 0.22f)
                        )
                    )
                }
            )
            .border(
                width = if (isFocused) 1.5.dp else 1.2.dp,
                color = when {
                    isFocused -> EmirFocusBorder
                    !enabled -> Color(0xFF283A52)
                    else -> Color(0xFF00E5FF).copy(alpha = 0.8f)
                },
                shape = RoundedCornerShape(9.dp)
            )
            .onFocusChanged { 
                isFocused = it.isFocused 
                Log.d("TvFocus", "TvActionButton[$text] focusChanged: isFocused=${it.isFocused}, enabled=$enabled")
            }
            // clickable supplies the enabled action's focus target. A second target
            // loses the visible focus on native D-Pad Center; only disabled TV actions need one.
            .then(if (!enabled && isFocusableOnTv) Modifier.focusable() else Modifier)
            .then(if (enabled) Modifier.onDpadClick {
                Log.d("TvFocus", "TvActionButton[$text] onDpadClick")
                onClick()
            } else Modifier)
            .clickable(enabled = enabled, onClick = {
                Log.d("TvFocus", "TvActionButton[$text] clickable, enabled=$enabled")
                onClick()
            })
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = when {
                !enabled -> Color(0xFF00E5FF).copy(alpha = 0.6f)
                isFocused -> Color.Black
                else -> Color.White
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp
        )
    }
}
