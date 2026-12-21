package com.example.emirtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.ui.theme.EmirFocusBorder

@Composable
internal fun CompactInputField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    icon: String,
    isTv: Boolean,
    focused: Boolean,
    readOnly: Boolean,
    modifier: Modifier,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    isLoading: Boolean = false,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePassword: (() -> Unit)? = null,
    boxMinHeight: Dp = if (isTv) 36.dp else 48.dp,
    fieldMinHeight: Dp = 36.dp,
    textFontSize: TextUnit = 13.sp,
    placeholderFontSize: TextUnit = 12.sp,
) {
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        textStyle = TextStyle(color = Color.White, fontSize = textFontSize),
        cursorBrush = SolidColor(EmirFocusBorder),
        singleLine = true,
        readOnly = readOnly,
        visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        decorationBox = { input ->
            Box(Modifier.fillMaxWidth().heightIn(min = boxMinHeight),
                contentAlignment = Alignment.Center) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = fieldMinHeight)
                        .background(if (focused) Color(0xFF152030) else Color(0xFF101724), shape)
                        .border(if (focused) 2.dp else 1.dp,
                            if (focused) EmirFocusBorder else Color(0xFF2E415A), shape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (icon.isNotBlank()) {
                        FieldLineIcon(icon, if (focused) EmirFocusBorder else Color(0xFF8FA3B9),
                            Modifier.size(16.dp))
                    }
                    Box(Modifier.weight(1f)) {
                        if (value.text.isEmpty()) {
                            Text(placeholder, color = Color(0xFF8FA3B9), fontSize = placeholderFontSize,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        input()
                    }
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp).testTag("compact_input_loading"),
                            color = EmirFocusBorder,
                            strokeWidth = 2.dp,
                        )
                    } else if (isPassword && onTogglePassword != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onTogglePassword)
                                .padding(2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            FieldLineIcon(
                                icon = "eye",
                                tint = if (passwordVisible) Color(0xFF00E5FF) else Color(0xFF8FA3B9),
                                modifier = Modifier.size(15.dp),
                                isPasswordVisible = passwordVisible,
                            )
                        }
                    }
                }
            }
        },
    )
}
