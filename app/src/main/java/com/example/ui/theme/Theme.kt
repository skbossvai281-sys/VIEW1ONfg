package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class PremiumPaletteTokens(
    val isDark: Boolean,
    val glassSurface: Color,
    val glassElevated: Color,
    val glassBorderBrush: Brush,
    val primaryGradient: Brush,
    val ambientBackdrop: Brush,
    val neonPurpleGlow: Color,
    val neonBlueGlow: Color
)

val LocalPremiumPalette = staticCompositionLocalOf {
    PremiumPaletteTokens(
        isDark = true,
        glassSurface = DarkGlassSurface,
        glassElevated = DarkGlassElevated,
        glassBorderBrush = Brush.linearGradient(
            listOf(DeepPurple.copy(alpha = 0.55f), ElectricCyan.copy(alpha = 0.42f))
        ),
        primaryGradient = Brush.linearGradient(
            listOf(DeepPurple, ElectricBlue, ElectricCyan)
        ),
        ambientBackdrop = Brush.verticalGradient(
            listOf(Color(0xFF0D081D), DarkBlackBg, DarkBlackBg)
        ),
        neonPurpleGlow = DeepPurpleGlow,
        neonBlueGlow = ElectricBlueGlow
    )
}

private val LightColorScheme = lightColorScheme(
    primary = DeepPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = DeepPurpleDark,
    secondary = ElectricBlue,
    onSecondary = Color.White,
    secondaryContainer = VerifiedBlueSoft,
    onSecondaryContainer = ElectricBlue,
    tertiary = MonetizationGreen,
    onTertiary = Color.White,
    tertiaryContainer = MonetizationGreenSoft,
    onTertiaryContainer = MonetizationGreen,
    background = LightBackground,
    onBackground = LightInkPrimary,
    surface = LightSurface,
    onSurface = LightInkPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightInkSecondary,
    surfaceContainerLowest = LightBackground,
    surfaceContainerLow = LightSurfaceElevated,
    surfaceContainer = LightSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineStrong,
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorRedSoft,
    onErrorContainer = ErrorRed
)

private val DarkColorScheme = darkColorScheme(
    primary = DeepPurple,
    onPrimary = TextWhite,
    primaryContainer = DeepPurpleSoft,
    onPrimaryContainer = Color(0xFFE9D5FF),
    secondary = ElectricCyan,
    onSecondary = Color(0xFF041427),
    secondaryContainer = ElectricBlueSoft,
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = Color(0xFF4ADE80),
    onTertiary = Color(0xFF03210E),
    background = DarkBlackBg,
    onBackground = TextWhite,
    surface = DarkVoidSurface,
    onSurface = TextWhite,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextLightGray,
    surfaceContainerLowest = DarkBlackBg,
    surfaceContainerLow = DarkVoidSurface,
    surfaceContainer = DarkSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkGlassBorder,
    error = Color(0xFFFF6B6B),
    onError = Color.Black,
    errorContainer = Color(0xFF451118),
    onErrorContainer = Color(0xFFFFDADE)
)

val View1onShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun View1onTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val premiumTokens = if (darkTheme) {
        PremiumPaletteTokens(
            isDark = true,
            glassSurface = DarkGlassSurface,
            glassElevated = DarkGlassElevated,
            glassBorderBrush = Brush.linearGradient(
                listOf(DeepPurple.copy(alpha = 0.55f), ElectricCyan.copy(alpha = 0.42f))
            ),
            primaryGradient = Brush.linearGradient(
                listOf(DeepPurple, ElectricBlue, ElectricCyan)
            ),
            ambientBackdrop = Brush.verticalGradient(
                listOf(Color(0xFF0E0922), DarkBlackBg, DarkBlackBg)
            ),
            neonPurpleGlow = DeepPurpleGlow,
            neonBlueGlow = ElectricBlueGlow
        )
    } else {
        PremiumPaletteTokens(
            isDark = false,
            glassSurface = Color(0xE6FFFFFF),
            glassElevated = LightSurfaceElevated,
            glassBorderBrush = Brush.linearGradient(
                listOf(DeepPurple.copy(alpha = 0.3f), ElectricBlue.copy(alpha = 0.25f))
            ),
            primaryGradient = Brush.linearGradient(
                listOf(DeepPurple, ElectricBlue)
            ),
            ambientBackdrop = Brush.verticalGradient(
                listOf(Color(0xFFF3EEFF), LightBackground, LightBackground)
            ),
            neonPurpleGlow = DeepPurple.copy(alpha = 0.2f),
            neonBlueGlow = ElectricBlue.copy(alpha = 0.2f)
        )
    }

    CompositionLocalProvider(LocalPremiumPalette provides premiumTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = View1onTypography,
            shapes = View1onShapes,
            content = content
        )
    }
}
