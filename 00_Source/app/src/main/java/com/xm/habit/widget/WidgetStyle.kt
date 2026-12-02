package com.xm.habit.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import android.util.TypedValue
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
 * 圆角：RemoteViews 无法给 TextView 背景动态着色并保留圆角（setColorFilter 只对
 * ImageView 生效）。这里改用「ImageView + 运行时生成的圆角位图」，颜色任意、
 * 圆角保留、API 24 起全兼容，位图按尺寸+配色缓存。
 *
 * 逐格点击：每个格子是独立子 RemoteViews，在 addView 之前调用它自己的
 * setOnClickPendingIntent，动作只作用于该子视图树，不会互相覆盖。
 */
object WidgetStyle {

    /** 格子边长（dp），需与 widget_cell.xml 保持一致。 */
    const val CELL_DP = 26

    private val bitmapCache = LruCache<String, Bitmap>(96)

    fun currentPalette(repo: Repository): Palette = palette(repo.prefs.theme)

    fun argb(color: androidx.compose.ui.graphics.Color): Int = color.toArgb()

    // ---------- 位图 ----------

    /**
     * 圆角矩形位图。
     * @param fill 填充色，null 表示不填充
     * @param stroke 描边色，null 表示无描边
     */
    fun cellBitmap(ctx: Context, fill: Int?, stroke: Int?, sizeDp: Int = CELL_DP): Bitmap {
        val key = "$sizeDp|${fill ?: -1}|${stroke ?: -1}"
        bitmapCache.get(key)?.let { return it }

        val density = ctx.resources.displayMetrics.density
        val px = (sizeDp * density).toInt().coerceAtLeast(8)
        val radius = 7f * density
        val strokePx = 1.5f * density

        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val inset = strokePx / 2f
        val rect = RectF(inset, inset, px - inset, px - inset)

        if (fill != null) {
            canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fill
                style = Paint.Style.FILL
            })
        }
        if (stroke != null) {
            canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stroke
                style = Paint.Style.STROKE
                strokeWidth = strokePx
            })
        }
        bitmapCache.put(key, bmp)
        return bmp
    }

    // ---------- 组件块 ----------

    /** 一个格子：圆角底 + 居中标记 + 该格自己的点击动作。 */
    fun cell(
        ctx: Context,
        mark: String,
        markColor: Int,
        fill: Int?,
        stroke: Int?,
        click: PendingIntent? = null
    ): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_cell).apply {
        setImageViewBitmap(R.id.cell_bg, cellBitmap(ctx, fill, stroke))
        setTextViewText(R.id.cell_mark, mark)
        setTextColor(R.id.cell_mark, markColor)
        setTextViewTextSize(R.id.cell_mark, TypedValue.COMPLEX_UNIT_SP, 14f)
        if (click != null) setOnClickPendingIntent(R.id.cell_root, click)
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
