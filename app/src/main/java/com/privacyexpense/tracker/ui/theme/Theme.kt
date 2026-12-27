package com.privacyexpense.tracker.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System");

    companion object {
        const val PREF_KEY = "theme_mode"

        fun fromStorage(raw: String?): ThemeMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
        }
    }
}

private val LightColorScheme = lightColorScheme(
    primary = TextBlack,
    onPrimary = BgWarmWhite,
    primaryContainer = AvatarPeach,
    onPrimaryContainer = TextBlack,
    secondary = AccentGold,
    onSecondary = TextBlack,
    background = BgWarmWhite,
    onBackground = TextBlack,
    surface = BgWarmWhite,
    onSurface = TextBlack,
    surfaceVariant = Color(0xFFF9FAFB),
    onSurfaceVariant = TextSecondary,
    outline = TableBorderBlack
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPennyColors.peach,
    onPrimary = DarkPennyColors.onPeach,
    primaryContainer = DarkPennyColors.surfaceElevated,
    onPrimaryContainer = DarkPennyColors.textPrimary,
    secondary = DarkPennyColors.gold,
    onSecondary = DarkPennyColors.onGold,
    background = DarkPennyColors.background,
    onBackground = DarkPennyColors.textPrimary,
    surface = DarkPennyColors.surface,
    onSurface = DarkPennyColors.textPrimary,
    surfaceVariant = DarkPennyColors.surfaceElevated,
    onSurfaceVariant = DarkPennyColors.textSecondary,
    outline = DarkPennyColors.borderSubtle
)

object PennyTheme {
    val colors: PennyColors
        @Composable get() = LocalPennyColors.current
}

@Composable
fun isThemeDark(themeMode: ThemeMode): Boolean {
    return when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
}

@Composable
fun PrivacyExpenseTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    systemStatusBarDark: Boolean = darkTheme,
    systemNavBarDark: Boolean = darkTheme,
    content: @Composable () -> Unit
) {
    val pennyColors = if (darkTheme) DarkPennyColors else LightPennyColors
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !systemStatusBarDark
                controller.isAppearanceLightNavigationBars = !systemNavBarDark
            }
        }
    }

    CompositionLocalProvider(LocalPennyColors provides pennyColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
