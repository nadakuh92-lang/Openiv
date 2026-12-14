package com.openiv.lite.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val CyanPrimary = Color(0xFF38BDF8)
val CyanPrimaryDark = Color(0xFF0284C7)
val EmeraldAccent = Color(0xFF34D399)
val EmeraldDark = Color(0xFF059669)
val AmberCrypto = Color(0xFFFBBF24)
val AmberDark = Color(0xFFD97706)
val CoralDanger = Color(0xFFF87171)

private val DarkColors = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = Color(0xFF062033),
    primaryContainer = Color(0xFF0C3552),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = EmeraldAccent,
    onSecondary = Color(0xFF042F1E),
    secondaryContainer = Color(0xFF0D4430),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = AmberCrypto,
    onTertiary = Color(0xFF2B1C00),
    tertiaryContainer = Color(0xFF422C04),
    onTertiaryContainer = Color(0xFFFDE68A),
    error = CoralDanger,
    onError = Color(0xFF3B0909),
    errorContainer = Color(0xFF5C1515),
    onErrorContainer = Color(0xFFFECACA),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF131922),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1C2430),
    onSurfaceVariant = Color(0xFF9BA6B5),
    surfaceContainerLowest = Color(0xFF0A0E13),
    surfaceContainerLow = Color(0xFF131922),
    surfaceContainer = Color(0xFF18202B),
    surfaceContainerHigh = Color(0xFF1F2937),
    surfaceContainerHighest = Color(0xFF283444),
    outline = Color(0xFF303B4A),
    outlineVariant = Color(0xFF222B38)
)

private val LightColors = lightColorScheme(
    primary = CyanPrimaryDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = EmeraldDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = AmberDark,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    background = Color(0xFFF4F6FA),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFEBF0F6),
    onSurfaceVariant = Color(0xFF4B5563),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE8EEF5),
    surfaceContainerHighest = Color(0xFFDFE7F0),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

val OpenIvShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun OpenIvTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = OpenIvTypography,
        shapes = OpenIvShapes,
        content = content
    )
}
