package com.xm.habit.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.ui.MainActivity
import com.xm.habit.ui.Palette
import com.xm.habit.ui.palette
import java.time.LocalDate

/**
 * 小组件视觉层：统一圆角格子、文字样式与点击动作。
 *
 * **格子不上位图。** 早先的实现用「ImageView + 运行时生成的圆角位图」来保留圆角，
 * 但 RemoteViews 走 Binder 事务（上限 1MB）：每格一张 78×78 ARGB 位图约 24KB，
 * 8 行 × 7 天 = 56 格 ≈ 1.3MB，直接抛 TransactionTooLargeException，
 * 桌面就显示「加载小组件时出现问题」。习惯越多越必崩。
 *
 * 现在改成「静态圆角 drawable + setColorFilter 染色」：颜色只传一个 int，
 * 传输量与格子数量无关，圆角也照样保留。
 *
 * 逐格点击：每个格子是独立子 RemoteViews，在 addView 之前调用它自己的
 * setOnClickPendingIntent，动作只作用于该子视图树，不会互相覆盖。
 */
object WidgetStyle {

    fun currentPalette(repo: Repository): Palette = palette(repo.prefs.theme)

    fun argb(color: androidx.compose.ui.graphics.Color): Int = color.toArgb()

    // ---------- 组件块 ----------

    /**
     * 一个格子：圆角底 + 居中标记 + 该格自己的点击动作。
     *
     * @param fill 填充色，null 表示不填充
     * @param stroke 描边色，null 表示无描边
     */
    fun cell(
        ctx: Context,
        mark: String,
        markColor: Int,
        fill: Int?,
        stroke: Int?,
        click: PendingIntent? = null
    ): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_cell).apply {
        setTextViewText(R.id.cell_mark, mark)
        setTextColor(R.id.cell_mark, markColor)
        setTextViewTextSize(R.id.cell_mark, TypedValue.COMPLEX_UNIT_SP, 14f)
        tintLayer(R.id.cell_fill, fill)
        tintLayer(R.id.cell_stroke, stroke)
        if (click != null) setOnClickPendingIntent(R.id.cell_root, click)
    }

    /** 给圆角 drawable 染色；颜色为 null 时直接隐藏该层。 */
    private fun RemoteViews.tintLayer(viewId: Int, color: Int?) {
        if (color == null) {
            setViewVisibility(viewId, View.GONE)
            return
        }
        setViewVisibility(viewId, View.VISIBLE)
        // setColorFilter(int) 只对 ImageView 生效，圆角形状由 drawable 保留
        setInt(viewId, "setColorFilter", color)
    }

    /** 表头星期标签（与格子同宽，保证纵向对齐）。 */
    fun dayLabel(ctx: Context, text: String, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_day_label).apply {
            setTextViewText(R.id.text, text)
            setTextColor(R.id.text, color)
        }

    /** 右侧计数（定宽 32dp，表头用 spacer 占位对齐）。 */
    fun count(ctx: Context, text: String, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_count).apply {
            setTextViewText(R.id.count, text)
            setTextColor(R.id.count, color)
        }

    fun spacer(ctx: Context): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_spacer)

    /** 纯文字块。 */
    fun text(ctx: Context, text: String, sizeSp: Float, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_text).apply {
            setTextViewText(R.id.text, text)
            setTextColor(R.id.text, color)
            setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, sizeSp)
        }

    /** 行首：名称占满剩余宽度，后续格子与计数追加在其后。 */
    fun rowAnchor(ctx: Context, name: String, sizeSp: Float, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_row_anchor).apply {
            setTextViewText(R.id.name, name)
            setTextColor(R.id.name, color)
            setTextViewTextSize(R.id.name, TypedValue.COMPLEX_UNIT_SP, sizeSp)
        }

    /**
     * 兜底视图：构建失败时用它替换，避免桌面出现系统级的「加载不出来」错误块。
     * 只用最轻的纯文字布局，保证任何情况下都能 inflate。
     */
    fun fallback(ctx: Context, message: String): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_text).apply {
            setTextViewText(R.id.text, message)
            setTextColor(R.id.text, 0xFF8A8A8A.toInt())
            setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, 12f)
            // 兜底视图也要能点开 App，否则用户只能长按删除
            setOnClickPendingIntent(R.id.text, openApp(ctx))
        }

    // ---------- 点击动作 ----------

    /** 打卡指定习惯的指定日期，不跳转 App。 */
    fun checkIn(ctx: Context, habitId: String, date: String): PendingIntent {
        val intent = Intent(ctx, CheckInReceiver::class.java).apply {
            action = CheckInReceiver.ACTION_CHECK_IN
            putExtra(CheckInReceiver.EXTRA_HABIT_ID, habitId)
            putExtra(CheckInReceiver.EXTRA_DATE, date)
        }
        return PendingIntent.getBroadcast(
            ctx,
            31 * habitId.hashCode() + date.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 打开 App（只用于标题区，不与打卡混用）。 */
    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx,
        7,
        Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun today(): String = LocalDate.now().toString()

    /** 解析习惯颜色，异常时回落到主题主色。 */
    fun habitColor(hex: String, palette: Palette): Int = try {
        Color.parseColor(hex)
    } catch (e: Exception) {
        argb(palette.primary)
    }

    // ---------- 旧版方块格子（Habit / Heatmap / Clock 暂仍使用） ----------

    fun newCell(pkg: String): RemoteViews = RemoteViews(pkg, R.layout.widget_text)

    fun styleCell(cell: RemoteViews, filled: Boolean, label: String, fillColor: Int, checkColor: Int) {
        cell.setInt(R.id.text, "setBackgroundColor", if (filled) fillColor else Color.TRANSPARENT)
        cell.setTextColor(R.id.text, if (filled) checkColor else fillColor)
        cell.setTextViewText(R.id.text, label)
        cell.setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, 13f)
    }
}
