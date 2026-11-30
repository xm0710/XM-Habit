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
            val rv = RemoteViews(pkg, R.layout.widget_week)
            rv.removeAllViews(R.id.widget_root)
            val start = WeekUtils.weekStart(repo.prefs.weekStart)
            val dates = WeekUtils.dates(LocalDate.now(), start)
            val checks = repo.checks(from = dates.first().toString(), to = dates.last().toString())
                .associateBy { it.habitId to it.date }
            val skips = repo.skips().map { it.habitId to it.date }.toSet()
            val today = LocalDate.now().toString()
            val habits = repo.habits(false).take(5)

            rv.addView(R.id.widget_root, textRv(pkg, "XM Habit · ${dates.first().monthValue}/${dates.first().dayOfMonth}", 13f, Color.DKGRAY))
            if (habits.isEmpty()) {
                rv.addView(R.id.widget_root, textRv(pkg, context.getString(R.string.widget_add_habit_hint), 11f, Color.GRAY))
            }
            habits.forEach { habit ->
                val row = RemoteViews(pkg, R.layout.widget_row)
                row.addView(R.id.row, textRv(pkg, (habit.icon ?: "") + habit.name.take(9), 10f, Color.DKGRAY))
                dates.forEach { date ->
                    val key = habit.id to date.toString()
                    val count = checks[key]?.count ?: 0
                    val skipped = key in skips
                    val isToday = date.toString() == today
                    val label = when {
                        skipped -> "–"
                        count > 0 && repo.prefs.showCountOnWidget && habit.dailyTarget > 1 -> count.toString()
                        count > 0 -> "✓"
                        else -> "·"
                    }
                    val cell = textRv(pkg, label, 10f, if (count > 0 || skipped) Color.WHITE else Color.DKGRAY)
                    val base = if (skipped) Color.GRAY else if (count > 0) tint(habit.color, count, habit.dailyTarget) else Color.parseColor("#E8E8E8")
                    cell.setInt(R.id.text, "setBackgroundColor", if (isToday && count == 0 && !skipped) tint(habit.color, 1, 3) else base)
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
