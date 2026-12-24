package dev.referralhunter.catcher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.referralhunter.catcher.R
import dev.referralhunter.catcher.freshness

/** Единственный цвет приложения. Он значит одно: это новое. */
val Orange = Color(0xFFFF5F1A)
private val Soot = Color(0xFF0B0400)

/** Отступ текста и пластин от края экрана. */
val Edge = 20.dp

/** Как остывает ссылка: только что, час, три часа, девять часов, сутки. */
private val STEPS = listOf(0L, 1L, 3L, 9L, 24L).map { freshness(it * 60 * 60_000) }
private val LightCooling = listOf(Orange, Color(0xFFFF8A4A), Color(0xFFFFB78C), Color(0xFFF6DCCB), Color(0xFFE9ECEF))
private val DarkCooling = listOf(Orange, Color(0xFFC94A0C), Color(0xFF8A3810), Color(0xFF46291B), Color(0xFF22262A))

/** Свежая ссылка оранжевая, через сутки она цвета холодной стали. */
fun plateColor(age: Long, dark: Boolean): Color {
    val colors = if (dark) DarkCooling else LightCooling
    val now = freshness(age)
    val next = STEPS.indexOfFirst { it < now }
    return when (next) {
        -1 -> colors.last()
        0 -> colors.first()
        else -> lerp(colors[next], colors[next - 1], (now - STEPS[next]) / (STEPS[next - 1] - STEPS[next]))
    }
}

@Composable
@ReadOnlyComposable
fun plateColor(age: Long): Color = plateColor(age, dark = MaterialTheme.colorScheme.background.luminance() < 0.5f)

/** Чёрная или белая краска: та, которую лучше видно на этом фоне. */
fun inkOn(plate: Color): Color = if (plate.luminance() > 0.1825f) Soot else Color.White

/** surfaceVariant - холодная сталь, на ней лежат старые ссылки и подсказки. */
val LightColors = lightColorScheme(
    primary = Color(0xFF111315),
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Color(0xFF111315),
    surface = Color.White,
    onSurface = Color(0xFF111315),
    surfaceVariant = Color(0xFFE9ECEF),
    onSurfaceVariant = Color(0xFF5A646E),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE9ECEF),
    outline = Color(0xFF87919A),
    outlineVariant = Color(0xFFE4E7EA),
    inverseSurface = Color(0xFF111315),
    inverseOnSurface = Color.White,
    inversePrimary = Color.White,
)

val DarkColors = darkColorScheme(
    primary = Color(0xFFF2F4F6),
    onPrimary = Color(0xFF111315),
    background = Color.Black,
    onBackground = Color(0xFFF2F4F6),
    surface = Color.Black,
    onSurface = Color(0xFFF2F4F6),
    surfaceVariant = Color(0xFF22262A),
    onSurfaceVariant = Color(0xFF9DA6AF),
    surfaceContainerLow = Color(0xFF131517),
    surfaceContainer = Color(0xFF1B1E21),
    surfaceContainerHigh = Color(0xFF1B1E21),
    surfaceContainerHighest = Color(0xFF22262A),
    outline = Color(0xFF6C757E),
    outlineVariant = Color(0xFF272B2F),
    inverseSurface = Color(0xFFF2F4F6),
    inverseOnSurface = Color(0xFF111315),
    inversePrimary = Color(0xFF111315),
)

/** У TikTok Sans настраиваются жирность и ширина букв. [optical]: 12 - мелкий текст, 36 - крупный. */
@OptIn(ExperimentalTextApi::class)
private fun face(weight: FontWeight, axis: Int, width: Float = 100f, optical: Float = 18f) = Font(
    R.font.tiktok_sans,
    weight = weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(axis),
        FontVariation.width(width),
        FontVariation.Setting("opsz", optical),
    ),
)

private val Sans = FontFamily(
    face(FontWeight.Normal, 400),
    face(FontWeight.Medium, 560),
    face(FontWeight.SemiBold, 660),
)

const val NARROW = 75f
const val WIDE = 150f

/** Плакатное начертание для названий. [width] от [NARROW] до [WIDE]. */
fun poster(width: Float = 125f) = TextStyle(
    fontFamily = FontFamily(face(FontWeight.ExtraBold, 800, width, optical = 36f)),
    fontWeight = FontWeight.ExtraBold,
    letterSpacing = (-0.03).em,
)

private fun sans(size: Double, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Sans, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val Type = Typography(
    headlineLarge = poster().copy(fontSize = 32.sp, lineHeight = 37.sp),
    headlineMedium = poster().copy(fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = poster().copy(fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = poster().copy(fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.02).em),
    titleMedium = sans(16.0, 22, FontWeight.SemiBold),
    titleSmall = sans(15.0, 20, FontWeight.SemiBold),
    bodyLarge = sans(16.0, 23),
    bodyMedium = sans(14.5, 20),
    bodySmall = sans(13.5, 18),
    labelLarge = sans(16.0, 20, FontWeight.SemiBold),
    labelMedium = sans(15.0, 20, FontWeight.Medium),
    labelSmall = sans(12.0, 16, FontWeight.Medium),
)

@Composable
fun CatcherTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = Type, content = content)
}
