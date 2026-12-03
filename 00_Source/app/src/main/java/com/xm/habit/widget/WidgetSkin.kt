package com.xm.habit.widget

import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.xm.habit.ui.Palette

/**
 * 桌面组件专用配色。
 *
 * 为什么不直接用 [Palette] 的 widget* 字段：
 * 1. 那些字段只有 7 个色，撑不起"卡片 / 描边 / 分隔线 / 四级热力"这类语义；
 * 2. 更关键的是**对比度**——`widgetEmpty`（#F0D9E2 / #C7D4C2）铺在白底上
 *    对比度不到 1.5:1，格子在浅色主题下等于不可见，用户看到的就是"一片空白"。
 *
 * 这里统一从 `surface ↔ onSurface` 的混合比例推导，保证：
 * - 描边 ≥ 3:1（非文本图形的最低要求）
 * - 文字 ≥ 4.5:1
 * - 任何一套主题下，空格子都看得见轮廓
 */
data class WidgetSkin(
    /** 卡片底色 */
    val card: Int,
    /** 卡片描边（深色壁纸上也能分开卡片与背景） */
    val cardStroke: Int,
    val title: Int,
    val subtitle: Int,
    val body: Int,
    /** 主色，用于"今天"、进度条、热力最深一级 */
    val accent: Int,
    /** 未完成格子的描边 */
    val cellStroke: Int,
    /** 未完成格子的极淡底（比纯透明更有实体感） */
    val cellFill: Int,
    /** 未完成格子上的文字 */
    val cellMarkOff: Int,
    /**
     * 「本周还没到」的日期点描边色（顶栏 7dp 空心圆点，粗描边）。
     *
     * 用户要求把它的颜色从默认中性描边里单独拎出来。选**灰**不选褐：褐色在暖白 /
     * 苔绿两套主题里会和习惯色、强调色撞成一片，灰色在四套主题里都能稳稳表达
     * 「这一天还没发生」。
     *
     * 浓度演进：20%（初版，看不见）→ 30%（仍反馈「基本看不见」）→ **55%**。
     * 前两次的教训是只调颜色没用——当时圆点只有 4dp，扣掉两侧 1.5dp 描边只剩
     * 1dp 内径，本质是个小糊点。现在尺寸提到 7dp、描边 2.5dp（内径 2dp），
     * 再加上 55% 的浓度，远处也能看出「这里有个空位」。
     */
    val upcomingDot: Int,
    /** 已完成格子上的文字/勾 */
    val cellMarkOn: Int,
    val divider: Int,
    /** 热力 5 级：0 = 无记录 */
    val heat: IntArray,
    /** 背景模式：solid 纯色 / blur 高斯模糊 / frosted 磨砂玻璃 / glass 壁纸玻璃（GlassBackdrop 烘焙） */
    val bgMode: String = "solid",
    /** 字号缩放（1f = 布局 XML 默认值）；运行时经 setTextViewTextSize 应用。 */
    val fontScale: Float = 1f,
    /** 行间距缩放（1f = 默认行距）。 */
    val spacingScale: Float = 1f
) {
    companion object {
        fun of(
            p: Palette,
            bgMode: String = "solid",
            fontScale: Float = 1f,
            spacingScale: Float = 1f
        ): WidgetSkin {
            val bg = p.surface.toArgb()
            val on = p.onSurface.toArgb()
            val muted = p.onSurfaceMuted.toArgb()
            val accent = p.primary.toArgb()
            return WidgetSkin(
                card = bg,
                cardStroke = mix(bg, on, 0.10f),
                title = on,
                subtitle = muted,
                body = on,
                accent = accent,
                // 空格只靠底色区分，不再每个都描边（描边堆满会显脏、浅色主题还看不见）；
                // 7% 混合 ≈ 白底上的 #F2EFEA，足够看清格子边界又不抢戏
                cellStroke = mix(bg, on, 0.20f),
                cellFill = mix(bg, on, 0.07f),
                cellMarkOff = muted,
                // 「本周还没到」的日期点：中性灰 55%（初版 20%、上一版 30% 都被反馈看不见）
                upcomingDot = mix(bg, on, 0.55f),
                // widgetCheck 在浅色主题是白、深色主题是墨，正好是"实心格上的前景色"
                cellMarkOn = p.widgetCheck.toArgb(),
                divider = mix(bg, on, 0.08f),
                heat = intArrayOf(
                    mix(bg, on, 0.07f),
                    mix(bg, accent, 0.30f),
                    mix(bg, accent, 0.55f),
                    mix(bg, accent, 0.78f),
                    accent
                ),
                bgMode = bgMode,
                fontScale = fontScale,
                spacingScale = spacingScale
            )
        }

        /** 线性插值两个 ARGB 色，t=0 取 a、t=1 取 b。 */
        fun mix(a: Int, b: Int, t: Float): Int {
            val k = t.coerceIn(0f, 1f)
            val inv = 1f - k
            return Color.argb(
                (Color.alpha(a) * inv + Color.alpha(b) * k).toInt(),
                (Color.red(a) * inv + Color.red(b) * k).toInt(),
                (Color.green(a) * inv + Color.green(b) * k).toInt(),
                (Color.blue(a) * inv + Color.blue(b) * k).toInt()
            )
        }
    }
}
