package com.heychats.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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

val Emerald = Color(0xFF19C37D)
val EmeraldDeep = Color(0xFF0E8C63)
val SkyBlue = Color(0xFF6FA8FF)
val Ink = Color(0xFF0B0F14)
val InkSurface = Color(0xFF12161D)
val InkElevated = Color(0xFF19202A)
val InkOutline = Color(0xFF2A323D)
val SoftText = Color(0xFFE6EAF0)
val MutedText = Color(0xFF97A2B2)

val BrandGradient = Brush.linearGradient(listOf(Emerald, Color(0xFF35E0A1), SkyBlue))

private val DarkScheme = darkColorScheme(
    primary = Emerald,
    onPrimary = Color(0xFF04120C),
    primaryContainer = Color(0xFF10352A),
    onPrimaryContainer = Color(0xFFB9F5DC),
    secondary = SkyBlue,
    onSecondary = Color(0xFF05131F),
    secondaryContainer = Color(0xFF1B2A3D),
    onSecondaryContainer = Color(0xFFD7E6FF),
    background = Ink,
    onBackground = SoftText,
    surface = InkSurface,
    onSurface = SoftText,
    surfaceVariant = InkElevated,
    onSurfaceVariant = MutedText,
    surfaceContainer = InkSurface,
    surfaceContainerHigh = InkElevated,
    outline = InkOutline,
    outlineVariant = Color(0xFF232B35),
    error = Color(0xFFFF7A7A),
)

private val LightScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F5E7),
    onPrimaryContainer = Color(0xFF063A29),
    secondary = Color(0xFF3B6FD4),
    onSecondary = Color.White,
    background = Color(0xFFFCFCFD),
    onBackground = Color(0xFF11151A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF11151A),
    surfaceVariant = Color(0xFFF1F3F6),
    onSurfaceVariant = Color(0xFF57606B),
    surfaceContainer = Color(0xFFF7F8FA),
    surfaceContainerHigh = Color(0xFFEFF2F6),
    outline = Color(0xFFDCE1E8),
    outlineVariant = Color(0xFFE8ECF1),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun HeyChatsTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colors = if (dark) DarkScheme else LightScheme
    val typography = androidx.compose.material3.Typography(
        headlineSmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            letterSpacing = (-0.4).sp,
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            letterSpacing = (-0.2).sp,
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = 16.sp,
            lineHeight = 24.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = 14.sp,
            lineHeight = 21.sp,
        ),
        labelSmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            letterSpacing = 0.3.sp,
        ),
    )
    MaterialTheme(colorScheme = colors, shapes = AppShapes, typography = typography, content = content)
}
