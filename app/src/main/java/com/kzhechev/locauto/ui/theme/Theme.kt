package com.kzhechev.locauto.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.data.repo.ThemeMode

private val Light = lightColorScheme(
    primary = Color(0xFF1B5FA8), onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E3FF), onPrimaryContainer = Color(0xFF001B3C),
    secondary = Color(0xFF545F71), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8E3F8), onSecondaryContainer = Color(0xFF111C2B),
    tertiary = Color(0xFF6D5677), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF6D9FF), onTertiaryContainer = Color(0xFF271431),
    background = Color(0xFFF9F9FC),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF9F9FC),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF43474E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F3F7),
    surfaceContainer = Color(0xFFEDEEF2),
    surfaceContainerHigh = Color(0xFFE7E8EC),
    surfaceContainerHighest = Color(0xFFECEFF5),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6CF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA6C8FF), onPrimary = Color(0xFF00315F),
    primaryContainer = Color(0xFF004786), onPrimaryContainer = Color(0xFFD5E3FF),
    secondary = Color(0xFFBCC7DC), onSecondary = Color(0xFF263141),
    secondaryContainer = Color(0xFF3C4758), onSecondaryContainer = Color(0xFFD8E3F8),
    tertiary = Color(0xFFD9BDE3), onTertiary = Color(0xFF3D2946),
    tertiaryContainer = Color(0xFF543F5E), onTertiaryContainer = Color(0xFFF6D9FF),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E6),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF43474E),
    onSurfaceVariant = Color(0xFFC4C6CF),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF24272D),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF43474E),
)

/** Chart colors follow the category, not its rank, and are checked for color blindness. */
class ChartColors(private val types: Map<EntryType, Color>) {
    fun of(type: EntryType): Color = types.getValue(type)
}

private val LightCharts = ChartColors(
    mapOf(
        EntryType.FUEL to Color(0xFF257DE0), EntryType.SERVICE to Color(0xFFF47230),
        EntryType.REPAIR to Color(0xFF00B894), EntryType.TIRES to Color(0xFFF2A600),
        EntryType.EXPENSE to Color(0xFFEE7FAC), EntryType.ODOMETER to Color(0xFF666666),
    ),
)

private val DarkCharts = ChartColors(
    mapOf(
        EntryType.FUEL to Color(0xFF338CED), EntryType.SERVICE to Color(0xFFE76624),
        EntryType.REPAIR to Color(0xFF00A888), EntryType.TIRES to Color(0xFFD28E05),
        EntryType.EXPENSE to Color(0xFFE24D8B), EntryType.ODOMETER to Color(0xFF9C9C9C),
    ),
)

val LocalChartColors = staticCompositionLocalOf { LightCharts }

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun LocAutoTheme(dark: Boolean, dynamic: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        dynamic && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    CompositionLocalProvider(LocalChartColors provides if (dark) DarkCharts else LightCharts) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
