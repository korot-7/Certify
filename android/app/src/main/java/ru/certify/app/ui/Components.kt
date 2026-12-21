package ru.certify.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.certify.app.data.Store

fun toneColors(tone: Tone): Pair<Color, Color> = when (tone) {
    Tone.Primary -> C.Primary50 to C.Primary
    Tone.Trust -> C.Trust50 to C.Trust
    Tone.Warning -> C.Warning50 to C.Warning
    Tone.Danger -> C.Danger50 to C.Danger
    Tone.Neutral -> C.Neutral50 to C.Ink600
    Tone.Ink -> C.Ink900 to Color.White
}

@Composable
fun Badge(text: String, tone: Tone, modifier: Modifier = Modifier) {
    val (bg, fg) = toneColors(tone)
    Text(
        text,
        style = T.Caption.copy(color = fg, letterSpacing = 0.sp),
        modifier = modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

fun parseColor(hex: String?): Color = runCatching { Color(android.graphics.Color.parseColor(hex ?: "#141826")) }.getOrDefault(C.Ink900)

@Composable
fun StoreTile(store: Store, size: Dp = 48.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(parseColor(store.brandColor)),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials(store.name), style = T.Body.copy(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = (size.value * 0.3f).sp))
    }
}

@Composable
fun Avatar(name: String, size: Dp = 44.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(C.Primary50), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), style = T.BodyStrong.copy(color = C.Primary))
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(16.dp), ambientColor = Color(0x14141826), spotColor = Color(0x14141826))
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(padding),
        content = content,
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false, color: Color = C.Primary) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White, disabledContainerColor = color.copy(alpha = 0.4f), disabledContentColor = Color.White),
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
        else Text(text, style = T.Button)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = C.Primary, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.5.dp, if (enabled) color else color.copy(alpha = 0.4f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) { Text(text, style = T.Button, textAlign = TextAlign.Center) }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(if (selected) C.Ink900 else Color.White)
            .border(1.dp, if (selected) C.Ink900 else C.Line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (selected) Color.White else C.Ink900)) }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    trailing: @Composable (() -> Unit)? = null,
    error: String? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Text(label, style = T.Secondary.copy(fontWeight = FontWeight.Medium, color = C.Ink900))
        Spacer(Modifier.height(6.dp))
        TextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().let { if (singleLine) it.height(52.dp) else it },
            placeholder = placeholder?.let { { Text(it, style = T.Body.copy(color = C.Ink500)) } },
            singleLine = singleLine,
            minLines = minLines,
            textStyle = T.Body,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon = trailing,
            isError = error != null,
            shape = RoundedCornerShape(8.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                errorContainerColor = Color.White,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
                cursorColor = C.Primary,
            ),
        )
        if (error != null) Text(error, style = T.Secondary.copy(color = C.Danger), modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack == null) 20.dp else 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = C.Ink900) }
        }
        Text(title, style = T.Screen, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(C.Ground).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = T.Caption)
        Spacer(Modifier.height(2.dp))
        Text(value, style = T.BodyStrong)
    }
}

@Composable
fun Banner(tone: Tone, title: String, text: String? = null, icon: ImageVector? = Icons.Outlined.VerifiedUser, trailing: @Composable (() -> Unit)? = null) {
    val (bg, fg) = toneColors(tone)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = T.BodyStrong.copy(color = fg))
            if (text != null) Text(text, style = T.Secondary.copy(color = fg))
        }
        trailing?.invoke()
    }
}

@Composable
fun ErrorText(message: String?) {
    if (message != null) Banner(Tone.Danger, message, icon = null)
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = C.Primary) }
}

@Composable
fun EmptyState(title: String, text: String, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = T.Subtitle, textAlign = TextAlign.Center)
        Text(text, style = T.Secondary, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

@Composable
fun NumberedSteps(steps: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        steps.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(C.Primary50), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", style = T.Secondary.copy(color = C.Primary, fontWeight = FontWeight.Bold))
                }
                Spacer(Modifier.width(12.dp))
                Text(s, style = T.Secondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
}

val ScreenPadding = PaddingValues(horizontal = 20.dp)
