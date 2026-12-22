package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.i18n.AppLanguages
import com.example.i18n.LocalAppStrings
import com.example.i18n.stringsForLanguage

private val DarkColorScheme = darkColorScheme(
    primary = LuminousIndigo,
    onPrimary = Color(0xFF0E1030),
    primaryContainer = DeepIndigoContainer,
    onPrimaryContainer = Color(0xFFE0E2FF),
    secondary = SkyGlow,
    onSecondary = Color(0xFF04263B),
    secondaryContainer = DeepCyanContainer,
    onSecondaryContainer = Color(0xFFD3F1FF),
    tertiary = SoftMint,
    onTertiary = Color(0xFF042E21),
    tertiaryContainer = DeepEmeraldContainer,
    onTertiaryContainer = Color(0xFFCBF8E8),
    background = MidnightBg,
    onBackground = MidnightOnSurface,
    surface = MidnightSurface,
    onSurface = MidnightOnSurface,
    surfaceVariant = MidnightSurfaceHigh,
    onSurfaceVariant = MidnightOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF080A16),
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightSurfaceHigh,
    surfaceContainerHigh = MidnightSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2D345B),
    outline = MidnightOutline,
    outlineVariant = MidnightOutlineVariant,
    error = CoralRose,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = ElectricIndigo,
    onPrimary = Color.White,
    primaryContainer = SoftIndigoContainer,
    onPrimaryContainer = Color(0xFF1A1B66),
    secondary = RadiantCyan,
    onSecondary = Color.White,
    secondaryContainer = SoftCyanContainer,
    onSecondaryContainer = Color(0xFF063754),
    tertiary = MintEmerald,
    onTertiary = Color.White,
    tertiaryContainer = SoftEmeraldContainer,
    onTertiaryContainer = Color(0xFF06402E),
    background = PearlBg,
    onBackground = PearlOnSurface,
    surface = PearlSurface,
    onSurface = PearlOnSurface,
    surfaceVariant = PearlSurfaceHigh,
    onSurfaceVariant = PearlOnSurfaceVariant,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFBFD),
    surfaceContainer = PearlSurfaceHigh,
    surfaceContainerHigh = PearlSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD8DFEF),
    outline = PearlOutline,
    outlineVariant = PearlOutlineVariant,
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LinkHubTheme(
    themeMode: String = "system",
    languageCode: String = "ar",
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    val colorScheme = if (useDarkTheme) DarkColorScheme else LightColorScheme
    val layoutDirection = androidx.compose.runtime.remember(languageCode) {
        if (AppLanguages.isRtl(languageCode)) LayoutDirection.Rtl else LayoutDirection.Ltr
    }
    val strings = androidx.compose.runtime.remember(languageCode) {
        stringsForLanguage(languageCode)
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalAppStrings provides strings
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
