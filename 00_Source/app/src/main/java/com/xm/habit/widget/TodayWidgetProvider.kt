package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.util.TypedValue
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import java.time.LocalDate

/**
 * 今日清单组件：一行一个习惯，整行可点，点一下就是今天的打卡。
 * 不跳转 App。
 */
class TodayWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = Repository(context)
        ids.forEach { manager.updateAppWidget(it, build(context, repo)) }
    }

    companion object {
        private const val MAX_HABITS = 5

        fun build(context: Context, repo: Repository): RemoteViews {
            val p = WidgetStyle.currentPalette(repo)
            val rv = RemoteViews(context.packageName, R.layout.widget_today)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))
            rv.removeAllViews(R.id.widget_root)

            val today = LocalDate.now().toString()
            val checks = repo.checks().filter { it.date == today }.associateBy { it.habitId }
            val skips = repo.skips().filter { it.date == today }.map { it.habitId }.toSet()
            val habits = repo.habits(false).filter { it.id !in skips }
            val shown = habits.take(MAX_HABITS)
            val doneCount = shown.count { (checks[it.id]?.count ?: 0) > 0 }

            val primary = WidgetStyle.argb(p.primary)
            val muted = WidgetStyle.argb(p.widgetMuted)
            val textColor = WidgetStyle.argb(p.widgetText)
            val checkColor = WidgetStyle.argb(p.widgetCheck)

            // —— 顶栏：完成比例圆点 + 当日日期 ——
            val head = RemoteViews(context.packageName, R.layout.widget_head_row)
            head.setTextViewText(
                R.id.dots,
                (0 until shown.size).joinToString("") { if (it < doneCount) "●" else "○" }
            )
            head.setTextColor(R.id.dots, primary)
            head.setTextViewTextSize(R.id.dots, TypedValue.COMPLEX_UNIT_SP, 9f)
            head.setTextViewText(R.id.range, "$doneCount/${shown.size}")
            head.setTextColor(R.id.range, muted)
            head.setTextViewTextSize(R.id.range, TypedValue.COMPLEX_UNIT_SP, 10f)
            head.setOnClickPendingIntent(R.id.head, WidgetStyle.openApp(context))
            rv.addView(R.id.widget_root, head)

            if (shown.isEmpty()) {
                rv.addView(
                    R.id.widget_root,
                    WidgetStyle.text(context, context.getString(R.string.all_done_today), 11f, muted)
                )
                return rv
            }

            // —— 习惯行：整行点击 = 今日打卡 ——
            shown.forEach { habit ->
                val count = checks[habit.id]?.count ?: 0
                val done = count > 0
                val row = WidgetStyle.rowAnchor(
                    context,
                    (habit.icon ?: "") + habit.name,
                    11f,
                    textColor
                )
                row.addView(
                    R.id.row,
                    WidgetStyle.count(context, "$count/${habit.dailyTarget}", muted)
                )
                row.addView(
                    R.id.row,
                    WidgetStyle.cell(
                        ctx = context,
                        mark = if (done) "✓" else "",
                        markColor = if (done) checkColor else primary,
                        fill = if (done) WidgetStyle.habitColor(habit.color, p) else WidgetStyle.argb(p.widgetEmpty),
                        stroke = if (done) null else primary
                    )
                )
                row.setOnClickPendingIntent(
                    R.id.row,
                    WidgetStyle.checkIn(context, habit.id, today)
                )
                rv.addView(R.id.widget_root, row)
            }
            return rv
        }
    }
}
