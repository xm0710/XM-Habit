package com.xm.habit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.xm.habit.data.Prefs

import androidx.annotation.StringRes
import com.xm.habit.R

data class Palette(val name: String, val primary: Color, val background: Color, val surface: Color, val dark: Boolean, @StringRes val labelRes: Int)

val PALETTES = listOf(
    Palette("aurora", Color(0xFF1DC7B7), Color(0xFFFBFAF7), Color(0xFFFFFFFF), false, R.string.theme_aurora),
    Palette("cream", Color(0xFFC2683C), Color(0xFFFBF4E6), Color(0xFFFFFBF2), false, R.string.theme_cream),
    Palette("paper", Color(0xFF4A6572), Color(0xFFF5F5F3), Color(0xFFFFFFFF), false, R.string.theme_paper),
    Palette("sienna", Color(0xFFB5532F), Color(0xFFF6EDE6), Color(0xFFFDF7F2), false, R.string.theme_sienna),
    Palette("night", Color(0xFF5AD1C1), Color(0xFF10181C), Color(0xFF182228), true, R.string.theme_night),
    Palette("oled", Color(0xFF1DC7B7), Color(0xFF000000), Color(0xFF0A0A0A), true, R.string.theme_oled),
    Palette("ocean", Color(0xFF2D7FF9), Color(0xFFF2F7FC), Color(0xFFFFFFFF), false, R.string.theme_ocean),
    Palette("lavender", Color(0xFF7C5CFC), Color(0xFFF7F4FE), Color(0xFFFFFFFF), false, R.string.theme_lavender),
    Palette("moss", Color(0xFF4E7A4E), Color(0xFFF3F6F0), Color(0xFFFFFFFF), false, R.string.theme_moss)
)

fun palette(name: String): Palette = PALETTES.firstOrNull { it.name == name } ?: PALETTES.first()

@Composable
fun XMHabitTheme(prefs: Prefs, content: @Composable () -> Unit) {
    val p = palette(prefs.theme)
    val dark = if (p.name == "system") isSystemInDarkTheme() else p.dark
    val colors = if (dark) {
        darkColorScheme(
            primary = p.primary,
            background = p.background,
            surface = p.surface,
            onBackground = Color(0xFFECEFEE),
            onSurface = Color(0xFFECEFEE)
        )
    } else {
        lightColorScheme(
            primary = p.primary,
            background = p.background,
            surface = p.surface,
            onBackground = Color(0xFF1B2226),
            onSurface = Color(0xFF1B2226)
        )
    }
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}
