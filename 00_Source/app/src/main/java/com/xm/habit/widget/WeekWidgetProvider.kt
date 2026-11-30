package com.xm.habit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.ui.MainActivity
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

class WeekWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = Repository(context)
        ids.forEach { manager.updateAppWidget(it, build(context, repo)) }
    }

    companion object {
        fun build(context: Context, repo: Repository): RemoteViews {
            val pkg = context.packageName
            val p = WidgetStyle.currentPalette(repo)
            val rv = RemoteViews(pkg, R.layout.widget_week)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))
            rv.removeAllViews(R.id.widget_root)
            val start = WeekUtils.weekStart(repo.prefs.weekStart)
            val dates = WeekUtils.dates(LocalDate.now(), start)
            val checks = repo.checks(from = dates.first().toString(), to = dates.last().toString())
                .associateBy { it.habitId to it.date }
            val skips = repo.skips().map { it.habitId to it.date }.toSet()
            val today = LocalDate.now().toString()
            val habits = repo.habits(false).take(5)

            // 顶部：标题 + 进度点（原版风格）
            rv.addView(R.id.widget_root, textRv(pkg, "XM Habit · ${dates.first().monthValue}/${dates.first().dayOfMonth}", 12f, WidgetStyle.argb(p.widgetText)))
            val doneDots = habits.count { h -> dates.any { d -> (checks[h.id to d.toString()]?.count ?: 0) > 0 } }
            val dotsRow = RemoteViews(pkg, R.layout.widget_row)
            repeat(7) { i ->
                val dot = textRv(pkg, "●", 9f,
                    if (i < doneDots) WidgetStyle.argb(p.primary) else WidgetStyle.argb(p.widgetMuted))
                dotsRow.addView(R.id.row, dot)
            }
            rv.addView(R.id.widget_root, dotsRow)

            if (habits.isEmpty()) {
                rv.addView(R.id.widget_root, textRv(pkg, context.getString(R.string.widget_add_habit_hint), 11f, WidgetStyle.argb(p.widgetMuted)))
            }
            habits.forEachIndexed { index, habit ->
                val row = RemoteViews(pkg, R.layout.widget_row)
                row.addView(R.id.row, textRv(pkg, (habit.icon ?: "") + habit.name.take(9), 10f, WidgetStyle.argb(p.widgetText)))
                dates.forEach { date ->
                    val key = habit.id to date.toString()
                    val count = checks[key]?.count ?: 0
                    val skipped = key in skips
                    val isToday = date.toString() == today
                    val done = count > 0 && !skipped
                    val label = when {
                        skipped -> "–"
                        done && repo.prefs.showCountOnWidget && habit.dailyTarget > 1 -> count.toString()
                        done -> "✓"
                        else -> ""
                    }
                    // 原版：完成=圆角实心（绿/蓝交替），未完成=空心描边；今日空心用主色描边
                    val fill = if (index % 2 == 0) WidgetStyle.argb(p.widgetDone) else WidgetStyle.argb(p.widgetDoneAlt)
                    val outline = if (isToday) WidgetStyle.argb(p.primary) else WidgetStyle.argb(p.widgetEmpty)
                    val cell = WidgetStyle.newCell(pkg)
                    WidgetStyle.styleCell(cell, done, label, if (done) fill else outline,
                        if (done) WidgetStyle.argb(p.widgetCheck) else WidgetStyle.argb(p.widgetText))
                    row.addView(R.id.row, cell)
                }
                rv.addView(R.id.widget_root, row)
            }
            rv.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(context, 11, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            return rv
        }

        fun textRv(pkg: String, text: String, size: Float, color: Int): RemoteViews =
            RemoteViews(pkg, R.layout.widget_text).apply {
                setTextViewText(R.id.text, text)
                setTextColor(R.id.text, color)
                setTextViewTextSize(R.id.text, android.util.TypedValue.COMPLEX_UNIT_SP, size)
            }

        fun tint(hex: String, count: Int, target: Int): Int {
            val base = try { Color.parseColor(hex) } catch (e: Exception) { Color.parseColor("#1DC7B7") }
            val ratio = (count.toFloat() / maxOf(1, target)).coerceIn(0.25f, 1f)
            return Color.argb((110 + 145 * ratio).toInt(), Color.red(base), Color.green(base), Color.blue(base))
        }
    }
}
