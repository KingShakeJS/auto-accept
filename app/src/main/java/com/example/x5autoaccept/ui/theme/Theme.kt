package com.example.x5autoaccept.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = X5NightAccent,
    onPrimary = X5NightText,
    primaryContainer = X5NightSurface,
    onPrimaryContainer = X5NightText,
    secondary = X5NightAccent,
    onSecondary = X5NightBackground,
    secondaryContainer = X5NightSurface,
    onSecondaryContainer = X5NightText,
    tertiary = X5NightAccent,
    onTertiary = X5NightBackground,
    background = X5NightBackground,
    onBackground = X5NightText,
    surface = X5NightSurface,
    onSurface = X5NightText,
    surfaceVariant = X5NightField,
    onSurfaceVariant = X5NightSecondaryText,
    outline = X5NightAccent.copy(alpha = 0.35f),
    error = Color(0xFFFF6B6B),
    onError = Color.White,
)

private val LightColorScheme = lightColorScheme(
    primary = X5Lime,
    onPrimary = X5DarkGreen,
    primaryContainer = X5DarkGreen,
    onPrimaryContainer = Color.White,
    secondary = X5Lime,
    onSecondary = X5DarkGreen,
    secondaryContainer = X5DarkGreen,
    onSecondaryContainer = Color.White,
    tertiary = X5Lime,
    onTertiary = X5DarkGreen,
    background = X5Green,
    onBackground = Color.White,
    surface = X5DarkGreen,
    onSurface = Color.White,
    surfaceVariant = X5DarkGreen,
    onSurfaceVariant = X5SoftText,
    outline = X5Lime.copy(alpha = 0.4f),
    error = Color(0xFFFF6B6B),
    onError = Color.White,
)

@Composable
fun X5AutoAcceptTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
