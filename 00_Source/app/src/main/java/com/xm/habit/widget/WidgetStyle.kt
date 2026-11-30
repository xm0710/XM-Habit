package com.xm.habit.widget

import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.ui.Palette
import com.xm.habit.ui.palette

/**
 * 小组件视觉样式（原版设计语言）：卡片底色 + 实心格 + 粗勾 + 进度点。
 * 所有 5 种小组件共用，配色来自当前 App 主题（Palette.widget* 字段）。
 *
 * 注：RemoteViews 无法给 TextView 背景动态着色并保留圆角（setColorFilter 仅对 ImageView
 * 生效），因此格子用纯色方块实现，配色与粗勾仍忠实原版；圆角 drawable 保留供 App 内使用。
 */
object WidgetStyle {

    /** 取当前 App 主题（小组件跟随主题）。 */
    fun currentPalette(repo: Repository): Palette = palette(repo.prefs.theme)

    /** androidx Color -> android.graphics.Color 的 ARGB Int。 */
    fun argb(color: androidx.compose.ui.graphics.Color): Int = color.toArgb()

    /**
     * 把格子 RemoteViews 变成原版风格：
     * - 完成：实心填充 + 深色/白色粗勾
     * - 未完成：透明底 + 描边色文字（空心观感）
     */
    fun styleCell(
        cell: RemoteViews,
        filled: Boolean,
        label: String,
        fillColor: Int,
        checkColor: Int
    ) {
        cell.setInt(R.id.text, "setBackgroundColor",
            if (filled) fillColor else android.graphics.Color.TRANSPARENT)
        cell.setTextColor(R.id.text, if (filled) checkColor else fillColor)
        cell.setTextViewText(R.id.text, label)
        cell.setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, 13f)
    }

    /** 创建一个空的小组件单元格 RemoteViews。 */
    fun newCell(pkg: String): RemoteViews = RemoteViews(pkg, R.layout.widget_text)
}
