package com.yunus.camasirhane.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// ═══════════════════════════════════════
// 🌙 Deep Midnight (Dark Color Scheme)
// ═══════════════════════════════════════
private val DarkColorScheme = darkColorScheme(
    primary = AccentPastelBlue,
    secondary = AccentPurple,
    tertiary = AccentPastelGreen,
    background = DarkBackground,
    surface = DarkSurface,
    surfaceVariant = DarkCard,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = TextPrimaryDark,
    onSurface = TextPrimaryDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = CardBorder,
    error = AccentPastelPink
)

// ═══════════════════════════════════════
// ☁️ Soft Cloud (Light Color Scheme)
// ═══════════════════════════════════════
private val LightColorScheme = lightColorScheme(
    primary = AccentPastelBlue,
    secondary = AccentPurple,
    tertiary = AccentPastelGreen,
    background = Color(0xFFF9FAFF),
    surface = Color.White,
    surfaceVariant = Color(0xFFEFF1F7),
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color(0xFF000000), // Pure Black for text
    onSurface = Color(0xFF000000),    // Pure Black for text
    onSurfaceVariant = Color(0xFF404040), // Very Dark Grey for descriptions
    outline = Color(0xFFD1D1D1),
    error = Color(0xFFB00020) // Standard Red for contrast
)

// ═══════════════════════════════════════
// 🔧 Theme Manager (Observable State)
// ═══════════════════════════════════════
class ThemeManager(isDark: Boolean) {
    var isDarkTheme by mutableStateOf(isDark)
}

val LocalThemeManager = compositionLocalOf<ThemeManager> { error("No ThemeManager provided") }
val LocalThemeIsDark = compositionLocalOf { true }

// ═══════════════════════════════════════
// 🎨 Main Theme Composable
// ═══════════════════════════════════════
@Composable
fun CamasirAppTheme(
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // Shared ThemeManager state
    val themeManager = remember(isDarkTheme) { ThemeManager(isDarkTheme) }

    val colorScheme = if (themeManager.isDarkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !themeManager.isDarkTheme
        }
    }

    CompositionLocalProvider(
        LocalThemeManager provides themeManager,
        LocalThemeIsDark provides themeManager.isDarkTheme
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
