package com.heychats.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heychats.data.ThemeMode

/**
 * A deliberately quiet palette: near-black canvases, one grey step per surface level, and a
 * single accent used only where the user can act. Colour is information, not decoration.
 */
val Emerald = Color(0xFF10A37F)
val EmeraldDeep = Color(0xFF0E8C63)
val SkyBlue = Color(0xFF8AB4F8)

val Ink = Color(0xFF0D0D0D)
val InkSurface = Color(0xFF171717)
val InkElevated = Color(0xFF212121)
val InkOutline = Color(0xFF333333)
val SoftText = Color(0xFFF2F2F2)
val MutedText = Color(0xFFA6A6A6)

val BrandGradient = Brush.linearGradient(listOf(Emerald, Color(0xFF2DD4A7)))

private val DarkScheme = darkColorScheme(
    primary = Emerald,
    onPrimary = Color(0xFF04120C),
    primaryContainer = Color(0xFF14322A),
    onPrimaryContainer = Color(0xFFC2F2E1),
    secondary = Color(0xFFB4B4B4),
    onSecondary = Color(0xFF101010),
    secondaryContainer = Color(0xFF262626),
    onSecondaryContainer = Color(0xFFEDEDED),
    background = Ink,
    onBackground = SoftText,
    surface = InkSurface,
    onSurface = SoftText,
    surfaceVariant = InkElevated,
    onSurfaceVariant = MutedText,
    surfaceContainerLowest = Color(0xFF0A0A0A),
    surfaceContainerLow = Color(0xFF141414),
    surfaceContainer = InkSurface,
    surfaceContainerHigh = InkElevated,
    surfaceContainerHighest = Color(0xFF2A2A2A),
    outline = InkOutline,
    outlineVariant = Color(0xFF262626),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF3A1515),
    onErrorContainer = Color(0xFFFECACA),
)

private val LightScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCF5EA),
    onPrimaryContainer = Color(0xFF063A29),
    secondary = Color(0xFF5D5D6B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEFEFF1),
    onSecondaryContainer = Color(0xFF1A1A1F),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0D0D0D),
    surface = Color(0xFFF7F7F8),
    onSurface = Color(0xFF0D0D0D),
    surfaceVariant = Color(0xFFF3F3F4),
    onSurfaceVariant = Color(0xFF5D5D6B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color(0xFFF7F7F8),
    surfaceContainerHigh = Color(0xFFF0F0F2),
    surfaceContainerHighest = Color(0xFFE8E8EB),
    outline = Color(0xFFD9D9DE),
    outlineVariant = Color(0xFFECECEF),
    error = Color(0xFFB42318),
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF7A271A),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val AppTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.05.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.5.sp,
        lineHeight = 19.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        letterSpacing = 0.1.sp,
    ),
)

@Composable
fun HeyChatsTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        shapes = AppShapes,
        typography = AppTypography,
        content = content,
    )
}
