package com.kzhechev.locauto.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.data.repo.ThemeMode

private val Light = lightColorScheme(
    primary = Color(0xFFC03A00), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCC), onPrimaryContainer = Color(0xFF3A0E00),
    secondary = Color(0xFF4E5A6B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBCC), onSecondaryContainer = Color(0xFF3A0E00),
    tertiary = Color(0xFF00696E), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFA6EEF3), onTertiaryContainer = Color(0xFF002022),
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF5F6F8),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF43474E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F3F7),
    surfaceContainer = Color(0xFFEDEEF2),
    surfaceContainerHigh = Color(0xFFE7E8EC),
    surfaceContainerHighest = Color(0xFFFFFFFF),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6CF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF9055), onPrimary = Color(0xFF3D1200),
    primaryContainer = Color(0xFF8A2E00), onPrimaryContainer = Color(0xFFFFDBCC),
    secondary = Color(0xFFBCC7DC), onSecondary = Color(0xFF263141),
    secondaryContainer = Color(0xFF6B2A0C), onSecondaryContainer = Color(0xFFFFDBCC),
    tertiary = Color(0xFF5CE1E6), onTertiary = Color(0xFF00363A),
    tertiaryContainer = Color(0xFF004F54), onTertiaryContainer = Color(0xFFA6EEF3),
    background = Color(0xFF0E0F13),
    onBackground = Color(0xFFE2E2E6),
    surface = Color(0xFF0E0F13),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF43474E),
    onSurfaceVariant = Color(0xFFC4C6CF),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF17181D),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF1E2026),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF43474E),
)

/** Exo 2, a sporty typeface with Cyrillic, for titles and numbers. Text stays in the system font. */
@OptIn(ExperimentalTextApi::class)
val Display = FontFamily(
    listOf(FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).flatMap { weight ->
        val variation = FontVariation.Settings(FontVariation.weight(weight.weight))
        listOf(
            Font(R.font.exo2, weight, FontStyle.Normal, variationSettings = variation),
            Font(R.font.exo2_italic, weight, FontStyle.Italic, variationSettings = variation),
        )
    },
)

private val AppTypography = Typography().run {
    fun TextStyle.sporty(weight: FontWeight, style: FontStyle = FontStyle.Normal) =
        copy(fontFamily = Display, fontWeight = weight, fontStyle = style)
    copy(
        displayLarge = displayLarge.sporty(FontWeight.ExtraBold, FontStyle.Italic),
        displayMedium = displayMedium.sporty(FontWeight.ExtraBold, FontStyle.Italic),
        displaySmall = displaySmall.sporty(FontWeight.ExtraBold, FontStyle.Italic),
        headlineLarge = headlineLarge.sporty(FontWeight.Bold),
        headlineMedium = headlineMedium.sporty(FontWeight.Bold),
        headlineSmall = headlineSmall.sporty(FontWeight.Bold),
        titleLarge = titleLarge.sporty(FontWeight.Bold),
        titleMedium = titleMedium.sporty(FontWeight.Bold),
        titleSmall = titleSmall.sporty(FontWeight.SemiBold),
        labelLarge = labelLarge.sporty(FontWeight.SemiBold),
    )
}

private val AppShapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(20.dp))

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
        MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
