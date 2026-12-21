package ru.certify.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ru.certify.app.R

object C {
    val Primary = Color(0xFF3B3BD8)
    val Primary50 = Color(0xFFEEEEFD)
    val Trust = Color(0xFF0B7A55)
    val Trust50 = Color(0xFFE3F4EC)
    val Warning = Color(0xFF8A4B00)
    val Warning50 = Color(0xFFFDF0DC)
    val Danger = Color(0xFFC2272D)
    val Danger50 = Color(0xFFFDECEC)
    val Ink900 = Color(0xFF141826)
    val Ink600 = Color(0xFF4A5163)
    val Ink500 = Color(0xFF6B7183)
    val Line = Color(0xFFE3E5EC)
    val Ground = Color(0xFFF6F7FB)
    val Field = Color(0xFFECEEF3)
    val Neutral50 = Color(0xFFEEF0F4)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Manrope = FontFamily(variable(R.font.manrope, 700), variable(R.font.manrope, 800))
val Inter = FontFamily(variable(R.font.inter, 400), variable(R.font.inter, 500), variable(R.font.inter, 600), variable(R.font.inter, 700))

object T {
    val Display = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 34.sp, color = C.Ink900)
    val Screen = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, color = C.Ink900)
    val Price = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 28.sp, color = C.Ink900)
    val Subtitle = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, color = C.Ink900)
    val Body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp, color = C.Ink900)
    val BodyStrong = Body.copy(fontWeight = FontWeight.SemiBold)
    val Secondary = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, color = C.Ink600)
    val Caption = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, color = C.Ink500, letterSpacing = 0.3.sp)
    val Button = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp)
}

@Composable
fun CertifyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = C.Primary,
            onPrimary = Color.White,
            primaryContainer = C.Primary50,
            secondary = C.Trust,
            error = C.Danger,
            background = C.Ground,
            surface = Color.White,
            onSurface = C.Ink900,
            onBackground = C.Ink900,
            outline = C.Line,
            surfaceVariant = C.Field,
        ),
        typography = Typography(
            bodyLarge = T.Body,
            bodyMedium = T.Secondary,
            titleLarge = T.Screen,
            labelLarge = T.Button,
        ),
        content = content,
    )
}
