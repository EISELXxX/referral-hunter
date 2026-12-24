package dev.referralhunter.catcher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF18204A)
private val Cobalt = Color(0xFF2B4BDB)
private val Mist = Color(0xFFE9EDF8)
private val Slate = Color(0xFF5A6285)

/** Талон одинаково жёлтый в обеих темах: это главный сигнал приложения. */
val TicketYellow = Color(0xFFFFCF33)
val TicketInk = Navy

private val Light = lightColorScheme(
    primary = Cobalt,
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Navy,
    surface = Color.White,
    onSurface = Navy,
    surfaceVariant = Mist,
    onSurfaceVariant = Slate,
    surfaceContainer = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color.White,
    outlineVariant = Color(0xFFDDE2F1),
    inverseSurface = Navy,
    inverseOnSurface = Color.White,
    inversePrimary = TicketYellow,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA9B8FF),
    onPrimary = Color(0xFF111738),
    background = Color(0xFF111738),
    onBackground = Color(0xFFEDF0FF),
    surface = Color(0xFF111738),
    onSurface = Color(0xFFEDF0FF),
    surfaceVariant = Color(0xFF232C5C),
    onSurfaceVariant = Color(0xFFACB5DC),
    surfaceContainer = Color(0xFF1B2350),
    surfaceContainerLow = Color(0xFF1B2350),
    surfaceContainerHigh = Color(0xFF1B2350),
    outlineVariant = Color(0xFF2C3568),
    inverseSurface = Color(0xFFEDF0FF),
    inverseOnSurface = Navy,
    inversePrimary = Cobalt,
)

// Шрифт системный: пользователь уже выбрал его в телефоне. Характер задают размер и вес.
private val Type = Typography(
    headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.02).em),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.01).em),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
)

@Composable
fun CatcherTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}
