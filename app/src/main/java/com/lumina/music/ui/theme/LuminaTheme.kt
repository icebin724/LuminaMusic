package com.lumina.music.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lumina.music.data.model.ThemeMode

/**
 * Disciplined 3-Color Minimalist Palette with harmonized Light Porcelain & Dark Obsidian Liquid Glass modes:
 * 1. Porcelain White / Obsidian Dark surfaces
 * 2. Ink Charcoal / Luminous Mist typography
 * 3. Signature Apple Music Rose-Crimson (#FA2D48) focal accent
 */
@Immutable
data class LuminaColors(
    val isDark: Boolean,
    val canvas: Color,
    val surfacePure: Color,
    val surfaceSoft: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val divider: Color,
    val accent: Color,
    val accentSoft: Color,
    val primaryButtonBg: Color,
    val primaryButtonFg: Color,
    val glassFill: Color,
    val glassFillStrong: Color,
    val glassBorderTop: Color,
    val glassBorderMid: Color,
    val glassBorderBottom: Color,
    val glassShadow: Color,
    val cardSpecularBorderTop: Color,
    val cardSpecularBorderBottom: Color,
)

val LightLuminaColors = LuminaColors(
    isDark = false,
    canvas = Color(0xFFF5F6F8),
    surfacePure = Color(0xFFFFFFFF),
    surfaceSoft = Color(0xFFEDF0F4),
    inkPrimary = Color(0xFF141518),
    inkSecondary = Color(0xFF6E737D),
    inkTertiary = Color(0xFF9EA4B0),
    divider = Color(0xFFE7EAF0),
    accent = Color(0xFFFA2D48),
    accentSoft = Color(0x16FA2D48),
    primaryButtonBg = Color(0xFF141518),
    primaryButtonFg = Color(0xFFFFFFFF),
    glassFill = Color(0xB8FFFFFF),
    glassFillStrong = Color(0xDCFFFFFF),
    glassBorderTop = Color(0xF5FFFFFF),
    glassBorderMid = Color(0x66FFFFFF),
    glassBorderBottom = Color(0x99D6DCE6),
    glassShadow = Color(0x16141518),
    cardSpecularBorderTop = Color(0x00FFFFFF),
    cardSpecularBorderBottom = Color(0x00FFFFFF),
)

val DarkLuminaColors = LuminaColors(
    isDark = true,
    canvas = Color(0xFF0A0B0F),
    surfacePure = Color(0xFF15171F),
    surfaceSoft = Color(0xFF1F222E),
    inkPrimary = Color(0xFFF4F6FA),
    inkSecondary = Color(0xFF9DA3B2),
    inkTertiary = Color(0xFF666D7E),
    divider = Color(0xFF242836),
    accent = Color(0xFFFA2D48),
    accentSoft = Color(0x2CFA2D48),
    primaryButtonBg = Color(0xFFF4F6FA),
    primaryButtonFg = Color(0xFF0E1015),
    glassFill = Color(0xA6191C26),
    glassFillStrong = Color(0xD81B1E29),
    glassBorderTop = Color(0x4CFFFFFF),
    glassBorderMid = Color(0x16FFFFFF),
    glassBorderBottom = Color(0x28FFFFFF),
    glassShadow = Color(0x66000000),
    cardSpecularBorderTop = Color(0x24FFFFFF),
    cardSpecularBorderBottom = Color(0x0AFFFFFF),
)

val LocalLuminaColors = staticCompositionLocalOf { LightLuminaColors }

object LuminaPalette {
    val Accent = Color(0xFFFA2D48)
    val DarkCanvas = Color(0xFF0B0C10)
    val DarkGlassFill = Color(0x3DFFFFFF)
    val DarkGlassBorderTop = Color(0x52FFFFFF)
    val DarkGlassBorderBottom = Color(0x1AFFFFFF)
}

@Composable
fun rememberIsDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun LuminaTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkLuminaColors else LightLuminaColors
    val m3Scheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            secondary = palette.inkPrimary,
            onSecondary = palette.canvas,
            background = palette.canvas,
            onBackground = palette.inkPrimary,
            surface = palette.surfacePure,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surfaceSoft,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.divider,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            secondary = palette.inkPrimary,
            onSecondary = Color.White,
            background = palette.canvas,
            onBackground = palette.inkPrimary,
            surface = palette.surfacePure,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surfaceSoft,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.divider,
        )
    }

    val typography = Typography(
        displaySmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.8).sp,
            color = palette.inkPrimary,
        ),
        headlineSmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.4).sp,
            color = palette.inkPrimary,
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 19.sp,
            lineHeight = 24.sp,
            letterSpacing = (-0.3).sp,
            color = palette.inkPrimary,
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            color = palette.inkPrimary,
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = palette.inkPrimary,
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = palette.inkSecondary,
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = palette.inkPrimary,
        ),
    )

    CompositionLocalProvider(LocalLuminaColors provides palette) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = typography,
            content = content,
        )
    }
}
