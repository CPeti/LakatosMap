package com.pczumbel.navigator.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pczumbel.navigator.R

// Forest is the cave marker's green, limestone the light background, lamp the one accent: it is
// kept for what the user marked themselves (stars, ratings). Not the system's dynamic colours,
// which turn the whole app grey under a neutral wallpaper.
private val LightScheme = lightColorScheme(
    primary = Color(0xFF1B4332), onPrimary = Color.White,
    primaryContainer = Color(0xFFC3E3D0), onPrimaryContainer = Color(0xFF0B2A1C),
    inversePrimary = Color(0xFF95D5B2),
    secondary = Color(0xFF40664F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6E6DA), onSecondaryContainer = Color(0xFF14291D),
    tertiary = Color(0xFFC27C00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE0A3), onTertiaryContainer = Color(0xFF2C1D00),
    background = Color(0xFFF7F6F0), onBackground = Color(0xFF1A1F1B),
    surface = Color(0xFFF7F6F0), onSurface = Color(0xFF1A1F1B),
    surfaceVariant = Color(0xFFE6E5DB), onSurfaceVariant = Color(0xFF566059),
    surfaceTint = Color(0xFF1B4332),
    surfaceBright = Color(0xFFFCFBF7), surfaceDim = Color(0xFFDAD9CF),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFCFBF7),
    surfaceContainer = Color(0xFFEFEEE6), surfaceContainerHigh = Color(0xFFE9E8DF),
    surfaceContainerHighest = Color(0xFFE2E1D7),
    outline = Color(0xFF7F8981), outlineVariant = Color(0xFFD5D6CB),
    inverseSurface = Color(0xFF2B332D), inverseOnSurface = Color(0xFFF0F2EC),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF95D5B2), onPrimary = Color(0xFF0B2A1C),
    primaryContainer = Color(0xFF1F4A36), onPrimaryContainer = Color(0xFFC3E9D3),
    inversePrimary = Color(0xFF1B4332),
    secondary = Color(0xFFA9C7B5), onSecondary = Color(0xFF14291D),
    secondaryContainer = Color(0xFF283A30), onSecondaryContainer = Color(0xFFD0E6D9),
    tertiary = Color(0xFFF4C152), onTertiary = Color(0xFF3A2A00),
    tertiaryContainer = Color(0xFF4A3A10), onTertiaryContainer = Color(0xFFFFE3A3),
    background = Color(0xFF0F1311), onBackground = Color(0xFFE4EAE4),
    surface = Color(0xFF0F1311), onSurface = Color(0xFFE4EAE4),
    surfaceVariant = Color(0xFF242B26), onSurfaceVariant = Color(0xFFA3AEA5),
    surfaceTint = Color(0xFF95D5B2),
    surfaceBright = Color(0xFF353E37), surfaceDim = Color(0xFF0F1311),
    surfaceContainerLowest = Color(0xFF0B0E0C), surfaceContainerLow = Color(0xFF141916),
    surfaceContainer = Color(0xFF1A201C), surfaceContainerHigh = Color(0xFF222924),
    surfaceContainerHighest = Color(0xFF2B332D),
    outline = Color(0xFF78847B), outlineVariant = Color(0xFF313A34),
    inverseSurface = Color(0xFFE4EAE4), inverseOnSurface = Color(0xFF1A201C),
)

/** Colours with a meaning of their own, shared with the markers and lines drawn on the map. */
@Immutable
data class MapColors(val visited: Color, val event: Color, val route: Color, val north: Color)

private val LightMapColors = MapColors(Color(0xFF6A3FA0), Color(0xFFD9500A), Color(0xFF2D7DD2), Color(0xFFD93025))
private val DarkMapColors = LightMapColors.copy(visited = Color(0xFF8E63C7))

private val LocalMapColors = staticCompositionLocalOf { LightMapColors }

val MaterialTheme.mapColors: MapColors
    @Composable get() = LocalMapColors.current

@OptIn(ExperimentalTextApi::class)
private fun bricolage(weight: FontWeight) = Font(
    R.font.bricolage_grotesque, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Headings and figures only; running text stays in the system font. */
val HeadingFont = FontFamily(bricolage(FontWeight.SemiBold), bricolage(FontWeight.Bold))

private fun heading(size: Int, line: Int, weight: FontWeight = FontWeight.SemiBold) =
    TextStyle(fontFamily = HeadingFont, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val AppTypography = Typography(
    headlineLarge = heading(34, 38, FontWeight.Bold),
    headlineMedium = heading(30, 34, FontWeight.Bold),
    headlineSmall = heading(24, 29, FontWeight.Bold),
    titleLarge = heading(22, 27),
    titleMedium = heading(18, 23),
    titleSmall = heading(15, 20),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun NavigatorTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMapColors provides if (darkTheme) DarkMapColors else LightMapColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
