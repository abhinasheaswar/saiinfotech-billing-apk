package com.example.myapplication.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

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
    onSurface = Color.White,
    outlineVariant = Color(0xFF334155)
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
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    outlineVariant = CardBorderLight
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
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

    // Adaptive compact scaling so boxes, cards, inputs, and text fit comfortably on all phone sizes
    val configuration = LocalConfiguration.current
    val baseDensity = LocalDensity.current
    val screenWidthDp = configuration.screenWidthDp
    val uiScale = when {
        screenWidthDp <= 340 -> 0.78f
        screenWidthDp <= 365 -> 0.82f
        screenWidthDp <= 395 -> 0.85f
        screenWidthDp <= 430 -> 0.88f
        else -> 0.90f
    }
    val compactFontScale = (baseDensity.fontScale * 0.94f).coerceIn(0.82f, 1.05f)
    val compactDensity = remember(baseDensity, uiScale, compactFontScale) {
        Density(
            density = baseDensity.density * uiScale,
            fontScale = compactFontScale
        )
    }

    CompositionLocalProvider(LocalDensity provides compactDensity) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
