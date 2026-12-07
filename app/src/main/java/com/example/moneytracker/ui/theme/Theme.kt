// Copyright (c) 2026 Kevin D.L. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui.theme

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Maya-style glow-up (v2.97): White and Dark AMOLED in vivid green.
 * v2.99 adds PINK — hot pink on true-black AMOLED. Three looks, one suit
 * per look: every screen shares the active palette, so the app still looks
 * designed instead of assembled.
 */
enum class ThemeMode { LIGHT, DARK, PINK }

private const val PREFS = "moneytracker_theme"
private const val KEY_MODE = "theme_mode"

/**
 * Old installs stored SYSTEM/LIGHT/DARK/AMOLED: LIGHT stays LIGHT,
 * everything else lands on DARK (AMOLED blacks). Fresh installs get DARK.
 */
fun loadThemeMode(context: Context): ThemeMode {
    val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_MODE, ThemeMode.DARK.name)
    return when (name) {
        ThemeMode.LIGHT.name -> ThemeMode.LIGHT
        ThemeMode.PINK.name -> ThemeMode.PINK
        else -> ThemeMode.DARK
    }
}

fun saveThemeMode(context: Context, mode: ThemeMode) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_MODE, mode.name).apply()
}

// Vivid fintech green, tuned per mode. Dark buttons pair green with
// near-black text (the Maya signature); light mode deepens the green so
// text/icons on white stay readable. Error stays red in both — semantic
// colors never bend for fashion.
private fun lightScheme() = lightColorScheme(
    primary = Color(0xFF008F4C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC9F2D9),
    onPrimaryContainer = Color(0xFF062E1B),
    secondary = Color(0xFF3E6B4F),
    secondaryContainer = Color(0xFFD4EBDD),
    tertiary = Color(0xFF00B37A),
    background = Color(0xFFF6F8F6),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE7EEE8),
    onSurfaceVariant = Color(0xFF44534A),
    error = Color(0xFFC62828)
)

private fun darkScheme() = darkColorScheme(
    primary = Color(0xFF00D264),
    onPrimary = Color(0xFF00331A),
    primaryContainer = Color(0xFF0B3D22),
    onPrimaryContainer = Color(0xFF7DFFB2),
    secondary = Color(0xFF8FE3B0),
    secondaryContainer = Color(0xFF123B26),
    tertiary = Color(0xFF4DD0A6),
    // True-black AMOLED surfaces (battery-friendly + sleek). Cards keep a
    // whisper of lift so layers still separate.
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceBright = Color(0xFF2A2A2A),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0E0E0E),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF222222),
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFF9DB3A6),
    error = Color(0xFFFF6B6B)
)

// Pink party (v2.99): same true-black AMOLED canvas as Dark, but the
// green suit is swapped for hot pink. Error stays red — semantic colors
// never bend for fashion.
private fun pinkScheme() = darkColorScheme(
    primary = Color(0xFFFF5CA8),
    onPrimary = Color(0xFF3B0020),
    primaryContainer = Color(0xFF4A0E2E),
    onPrimaryContainer = Color(0xFFFFB1D4),
    secondary = Color(0xFFF49AC1),
    secondaryContainer = Color(0xFF3D1226),
    tertiary = Color(0xFFFF7EB6),
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceBright = Color(0xFF2A2A2A),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0E0E0E),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF222222),
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFFB8A3AE),
    error = Color(0xFFFF6B6B)
)

// Maya geometry: everything round, buttons pill. Cards pick these up
// automatically; dialogs and sheets follow.
private val MayaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/**
 * App-darkness from the applied scheme — NOT the system setting. Screens
 * must use this (White mode on a dark phone is still light).
 */
@Composable
fun isAppDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
fun MoneyTrackerTheme(
    mode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = when (mode) {
            ThemeMode.LIGHT -> lightScheme()
            ThemeMode.PINK -> pinkScheme()
            else -> darkScheme()
        },
        shapes = MayaShapes,
        content = content
    )
}
