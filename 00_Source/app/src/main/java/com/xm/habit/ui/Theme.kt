package com.xm.habit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.xm.habit.data.Prefs

import androidx.annotation.StringRes
import com.xm.habit.R

// ===== 原版 UI 设计资产（从 SevenGrid 1.5.5 安装包提取）=====
// 字体：Inter-Medium（正文）、JetBrainsMono-Regular（数字/等宽）
val InterFamily = FontFamily(Font(R.font.inter_medium))
val MonoFamily = FontFamily(Font(R.font.jetbrains_mono_regular))

// 原版权威配色（app_config_pretty.json）
private val OriginalTeal = Color(0xFF1DC7B7)      // 主色（通知图标色）
private val OriginalWarmWhite = Color(0xFFFBFAF7) // 浅色背景
private val OriginalDarkBg = Color(0xFF0A0F12)    // 深色背景（状态栏/splash 暗色）

// 深色主题色板（原包 bundle 提取）
private val DarkSurface = Color(0xFF11181D)
private val DarkSurfaceVariant = Color(0xFF1A2228)
private val DarkOutline = Color(0xFF2B2233)

/** 数字/格子标记用的等宽样式（原版 JetBrainsMono）。 */
val MaterialTheme.digitStyle: TextStyle
    @Composable get() = typography.bodyMedium.copy(fontFamily = MonoFamily)

/** 原版排版：正文 Inter，数字等宽 JetBrainsMono。 */
val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 57.sp),
    displayMedium = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 45.sp),
    displaySmall = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 36.sp),
    headlineLarge = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 32.sp),
    headlineMedium = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 28.sp),
    headlineSmall = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 24.sp),
    titleLarge = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = InterFamily, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 14.sp),
    bodySmall = TextStyle(fontFamily = InterFamily, fontSize = 12.sp),
    labelLarge = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = InterFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp)
)

data class Palette(val name: String, val primary: Color, val background: Color, val surface: Color, val dark: Boolean, @StringRes val labelRes: Int)

val PALETTES = listOf(
    // 原版默认：aurora = 原包配色（暖白 + 青绿）
    Palette("aurora", OriginalTeal, OriginalWarmWhite, Color(0xFFFFFFFF), false, R.string.theme_aurora),
    Palette("cream", Color(0xFFC2683C), Color(0xFFFBF4E6), Color(0xFFFFFBF2), false, R.string.theme_cream),
    Palette("paper", Color(0xFF4A6572), Color(0xFFF5F5F3), Color(0xFFFFFFFF), false, R.string.theme_paper),
    Palette("sienna", Color(0xFFB5532F), Color(0xFFF6EDE6), Color(0xFFFDF7F2), false, R.string.theme_sienna),
    // 原版深色：night = 原包深色色板（#0A0F12 底 + #1DC7B7 主色）
    Palette("night", OriginalTeal, OriginalDarkBg, DarkSurface, true, R.string.theme_night),
    Palette("oled", OriginalTeal, Color(0xFF000000), Color(0xFF0A0A0A), true, R.string.theme_oled),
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
            surfaceVariant = DarkSurfaceVariant,
            outline = DarkOutline,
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
    MaterialTheme(colorScheme = colors, typography = AppTypography, content = content)
}
