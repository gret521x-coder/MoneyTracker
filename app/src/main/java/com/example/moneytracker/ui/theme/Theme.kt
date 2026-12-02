package com.example.moneytracker.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Five hand-picked color themes, each with light + dark palettes. */
enum class AppTheme(val displayName: String, val dotColor: Color) {
    PLUM("Plum", Color(0xFF6750A4)),
    OCEAN("Ocean", Color(0xFF0061A4)),
    SUNSET("Sunset", Color(0xFFB02E00)),
    FOREST("Forest", Color(0xFF4C662B)),
    ROSE("Rose", Color(0xFF984061))
}

private const val PREFS = "moneytracker_theme"
private const val KEY_MODE = "theme_mode"
private const val KEY_THEME = "app_theme"

fun loadThemeMode(context: Context): ThemeMode {
    val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_MODE, ThemeMode.SYSTEM.name)
    return runCatching { ThemeMode.valueOf(name ?: ThemeMode.SYSTEM.name) }
        .getOrDefault(ThemeMode.SYSTEM)
}

fun saveThemeMode(context: Context, mode: ThemeMode) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_MODE, mode.name).apply()
}

fun loadAppTheme(context: Context): AppTheme {
    val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_THEME, AppTheme.PLUM.name)
    return runCatching { AppTheme.valueOf(name ?: AppTheme.PLUM.name) }
        .getOrDefault(AppTheme.PLUM)
}

fun saveAppTheme(context: Context, theme: AppTheme) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_THEME, theme.name).apply()
}

private fun lightScheme(theme: AppTheme) = when (theme) {
    AppTheme.PLUM -> lightColorScheme(
        primary = Color(0xFF6750A4),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFEADDFF),
        onPrimaryContainer = Color(0xFF21005D),
        secondary = Color(0xFF625B71),
        secondaryContainer = Color(0xFFE8DEF8),
        tertiary = Color(0xFF7D5260)
    )
    AppTheme.OCEAN -> lightColorScheme(
        primary = Color(0xFF0061A4),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD1E4FF),
        onPrimaryContainer = Color(0xFF001D35),
        secondary = Color(0xFF535F70),
        secondaryContainer = Color(0xFFD7E3F7),
        tertiary = Color(0xFF006A6A)
    )
    AppTheme.SUNSET -> lightColorScheme(
        primary = Color(0xFFB02E00),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDBCB),
        onPrimaryContainer = Color(0xFF360E00),
        secondary = Color(0xFF6E5B40),
        secondaryContainer = Color(0xFFF9DEBB),
        tertiary = Color(0xFF966800)
    )
    AppTheme.FOREST -> lightColorScheme(
        primary = Color(0xFF4C662B),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCDEDA3),
        onPrimaryContainer = Color(0xFF102000),
        secondary = Color(0xFF586249),
        secondaryContainer = Color(0xFFDCE7C8),
        tertiary = Color(0xFF386663)
    )
    AppTheme.ROSE -> lightColorScheme(
        primary = Color(0xFF984061),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD9E3),
        onPrimaryContainer = Color(0xFF40001B),
        secondary = Color(0xFF74565F),
        secondaryContainer = Color(0xFFFFD9E0),
        tertiary = Color(0xFF7D5260)
    )
}

private fun darkScheme(theme: AppTheme) = when (theme) {
    AppTheme.PLUM -> darkColorScheme(
        primary = Color(0xFFD0BCFF),
        onPrimary = Color(0xFF381E72),
        primaryContainer = Color(0xFF4F378B),
        onPrimaryContainer = Color(0xFFEADDFF),
        secondary = Color(0xFFCCC2DC),
        secondaryContainer = Color(0xFF4A4458),
        tertiary = Color(0xFFEFB8C8)
    )
    AppTheme.OCEAN -> darkColorScheme(
        primary = Color(0xFF9ECAFF),
        onPrimary = Color(0xFF003258),
        primaryContainer = Color(0xFF00497D),
        onPrimaryContainer = Color(0xFFD1E4FF),
        secondary = Color(0xFFBBC7DB),
        secondaryContainer = Color(0xFF414B5C),
        tertiary = Color(0xFF4DDADA)
    )
    AppTheme.SUNSET -> darkColorScheme(
        primary = Color(0xFFFFB68F),
        onPrimary = Color(0xFF5A1900),
        primaryContainer = Color(0xFF843200),
        onPrimaryContainer = Color(0xFFFFDBCB),
        secondary = Color(0xFFDDBA90),
        secondaryContainer = Color(0xFF54442C),
        tertiary = Color(0xFFE9C16E)
    )
    AppTheme.FOREST -> darkColorScheme(
        primary = Color(0xFFB1D18A),
        onPrimary = Color(0xFF1F3701),
        primaryContainer = Color(0xFF354E16),
        onPrimaryContainer = Color(0xFFCDEDA3),
        secondary = Color(0xFFBFC9AD),
        secondaryContainer = Color(0xFF414A37),
        tertiary = Color(0xFFA0CFCC)
    )
    AppTheme.ROSE -> darkColorScheme(
        primary = Color(0xFFFFB1C7),
        onPrimary = Color(0xFF5E1133),
        primaryContainer = Color(0xFF7A2949),
        onPrimaryContainer = Color(0xFFFFD9E3),
        secondary = Color(0xFFE2BDC6),
        secondaryContainer = Color(0xFF5C3F47),
        tertiary = Color(0xFFEFB8C8)
    )
}

@Composable
fun MoneyTrackerTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    theme: AppTheme = AppTheme.PLUM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) darkScheme(theme) else lightScheme(theme)
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
