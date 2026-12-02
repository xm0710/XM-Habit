package com.xm.habit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.xm.habit.data.Repository

import androidx.annotation.StringRes
import com.xm.habit.R

// ===== 原版 UI 设计资产（从 SevenGrid 1.5.5 安装包提取）=====
// 字体：Inter-Medium（正文）、JetBrainsMono-Regular（数字/等宽）
val InterFamily = FontFamily(Font(R.font.inter_medium))
val MonoFamily = FontFamily(Font(R.font.jetbrains_mono_regular))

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

/**
 * 一套视觉风格 = App 配色 + 小组件配色。
 * widget* 字段供 RemoteViews 使用（通过 .toArgb() 转成 android.graphics.Color）。
 * 设计基准来自原包 5 张预览图：深墨底 + 大圆角实心格 + 粗勾 + 进度点。
 */
data class Palette(
    val name: String,
    val primary: Color,
    val background: Color,
    val surface: Color,
    /**
     * 卡片/浅底容器色。
     *
     * 之前没定义，`MaterialTheme.colorScheme.surfaceVariant` 一直取的是 Material 默认的
     * 紫灰色 —— 暖白主题上铺一片薰衣草紫、深墨主题上铺一片灰紫，所有卡片都跟着脏。
     */
    val surfaceVariant: Color,
    val dark: Boolean,
    @StringRes val labelRes: Int,
    // App 正文与次要文字（每个主题单独适配，保证对比度）
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val onSurfaceFaint: Color,
    // 小组件专用（原版设计语言）
    val widgetBg: Color,          // 卡片底
    val widgetDone: Color,        // 完成格填充（主色）
    val widgetDoneAlt: Color,     // 完成格第二色（原版绿/蓝交替）
    val widgetCheck: Color,       // 勾的颜色
    val widgetText: Color,        // 主文字
    val widgetMuted: Color,       // 次要文字/进度条底
    val widgetEmpty: Color        // 未完成格（空心描边色）
)

// ===== 4 种风格（用户定稿）：原版深墨 / 暖白 / 自然绿 / 少女粉 =====
val PALETTES = listOf(
    // ① 原版深墨：忠实还原安装包预览图（深墨底 + 青绿实心格 + 粗勾）
    Palette(
        name = "aurora",
        primary = Color(0xFF1DC7B7), background = Color(0xFF10181D), surface = Color(0xFF1A2228),
        surfaceVariant = Color(0xFF1F262B),
        dark = true, labelRes = R.string.theme_aurora,
        onSurface = Color(0xFFECEFEE), onSurfaceMuted = Color(0xFF9FB0B4), onSurfaceFaint = Color(0xFF7E8F94),
        widgetBg = Color(0xFF10181D), widgetDone = Color(0xFF2E9E5B), widgetDoneAlt = Color(0xFF3B9AE1),
        widgetCheck = Color(0xFF0F1719), widgetText = Color(0xFFECEFEE), widgetMuted = Color(0xFF6E7B80),
        widgetEmpty = Color(0xFF39454B)
    ),
    // ② 暖白：赤陶主色，浅色暖调
    Palette(
        name = "cream",
        primary = Color(0xFFC2683C), background = Color(0xFFFBF4E6), surface = Color(0xFFFFFBF2),
        surfaceVariant = Color(0xFFF2E8D6),
        dark = false, labelRes = R.string.theme_cream,
        onSurface = Color(0xFF3A2A1F), onSurfaceMuted = Color(0xFF7B6553), onSurfaceFaint = Color(0xFF7E6A58),
        widgetBg = Color(0xFFFBF4E6), widgetDone = Color(0xFFC2683C), widgetDoneAlt = Color(0xFFD99A5B),
        widgetCheck = Color(0xFFFFFFFF), widgetText = Color(0xFF4A3428), widgetMuted = Color(0xFFC9B9A3),
        widgetEmpty = Color(0xFFD8C9B3)
    ),
    // ③ 自然绿：苔绿主色，清爽浅调
    Palette(
        name = "moss",
        primary = Color(0xFF4E7A4E), background = Color(0xFFF3F6F0), surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFE8EEE2),
        dark = false, labelRes = R.string.theme_moss,
        onSurface = Color(0xFF22331F), onSurfaceMuted = Color(0xFF5C6E57), onSurfaceFaint = Color(0xFF5F7154),
        widgetBg = Color(0xFFF3F6F0), widgetDone = Color(0xFF4E7A4E), widgetDoneAlt = Color(0xFF7FA86B),
        widgetCheck = Color(0xFFFFFFFF), widgetText = Color(0xFF263A28), widgetMuted = Color(0xFFB9C8B4),
        widgetEmpty = Color(0xFFC7D4C2)
    ),
    // ④ 少女粉：柔粉主色，明亮甜美
    Palette(
        name = "pink",
        primary = Color(0xFFE86FA0), background = Color(0xFFFFF5F8), surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFFBE8EE),
        dark = false, labelRes = R.string.theme_pink,
        onSurface = Color(0xFF472636), onSurfaceMuted = Color(0xFF8A6072), onSurfaceFaint = Color(0xFF7E5568),
        widgetBg = Color(0xFFFFF5F8), widgetDone = Color(0xFFE86FA0), widgetDoneAlt = Color(0xFFF4A6C4),
        widgetCheck = Color(0xFFFFFFFF), widgetText = Color(0xFF5A3042), widgetMuted = Color(0xFFE8CDD8),
        widgetEmpty = Color(0xFFF0D9E2)
    )
)

fun palette(name: String): Palette = PALETTES.firstOrNull { it.name == name } ?: PALETTES.first()

/**
 * 当前主题。给需要第三档文字色（faint）的地方用——
 * MaterialTheme 的 colorScheme 只承载两档文字色，剩下的语义色从这里取。
 */
val LocalPalette = androidx.compose.runtime.staticCompositionLocalOf { PALETTES.first() }

/**
 * 当前主题名。
 *
 * 必须真的**读取** version 才会注册快照依赖：Kotlin 只在变量被使用处插入 `getValue`，
 * 声明了却不用等于没订阅——这正是之前「切主题后勾选不刷新、要重启才生效」的根因。
 */
@Composable
fun currentThemeName(repo: Repository): String {
    val version by repo.version.collectAsState()
    return remember(version) { repo.prefs.theme }
}

@Composable
fun XMHabitTheme(repo: Repository, content: @Composable () -> Unit) {
    val p = palette(currentThemeName(repo))
    // 每个主题自带正文/次要文字色，避免浅色主题白字、深色主题黑字这类低对比问题
    val colors = if (p.dark) {
        darkColorScheme(
            primary = p.primary,
            background = p.background,
            surface = p.surface,
            surfaceVariant = p.surfaceVariant,
            onPrimary = Color.White,
            onBackground = p.onSurface,
            onSurface = p.onSurface,
            onSurfaceVariant = p.onSurfaceMuted,
            outline = p.onSurfaceMuted
        )
    } else {
        lightColorScheme(
            primary = p.primary,
            background = p.background,
            surface = p.surface,
            surfaceVariant = p.surfaceVariant,
            onPrimary = Color.White,
            onBackground = p.onSurface,
            onSurface = p.onSurface,
            onSurfaceVariant = p.onSurfaceMuted,
            outline = p.onSurfaceMuted
        )
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = colors, typography = AppTypography, content = content)
    }
}
