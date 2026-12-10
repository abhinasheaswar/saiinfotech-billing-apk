package com.example.myapplication.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = SaiOrangeLight,
    onPrimary = SaiPrimaryBlueDark,
    primaryContainer = SaiPrimaryBlueLight,
    onPrimaryContainer = Color.White,
    secondary = SaiOrange,
    onSecondary = Color.Black,
    secondaryContainer = SaiOrangeDark,
    onSecondaryContainer = Color.White,
    tertiary = SaiOrangeLight,
    background = SurfaceDark,
    surface = SurfaceDark,
    onBackground = Color.White,
    onSurface = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = SaiPrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = SaiPrimaryBlueContainer,
    onPrimaryContainer = SaiPrimaryBlueDark,
    secondary = SaiOrange,
    onSecondary = Color.White,
    secondaryContainer = SaiOrangeContainer,
    onSecondaryContainer = SaiOrangeDark,
    tertiary = SaiOrangeDark,
    background = SurfaceLight,
    surface = Color.White,
    onBackground = Color(0xFF1E293B),
    onSurface = Color(0xFF1E293B)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Set default dynamicColor = false to enforce SAI INFOTECH Premium Blue & Orange theme
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
