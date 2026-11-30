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
import com.xm.habit.domain.CheckLogic
import com.xm.habit.ui.MainActivity
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

/** 单习惯组件：显示一个习惯的本周 7 天；点击整体循环切换习惯，长按格子区打开 App。 */
class HabitWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = Repository(context)
        ids.forEach { id ->
            manager.updateAppWidget(id, build(context, repo, id))
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetConfig.clear(context, it) }
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val pkg = context.packageName
            val rv = RemoteViews(pkg, R.layout.widget_habit)
            rv.removeAllViews(R.id.widget_root)

            val habits = repo.habits(false)
            val habitId = WidgetConfig.getHabitId(context, widgetId)
            val habit = habits.firstOrNull { it.id == habitId } ?: habits.firstOrNull()

            if (habit == null) {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.widget_add_habit_hint), 11f, Color.GRAY))
            } else {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, (habit.icon ?: "") + habit.name, 12f, Color.DKGRAY))
                val dates = WeekUtils.dates(LocalDate.now(), WeekUtils.WEEK_START)
                val checks = repo.checks(from = dates.first().toString(), to = dates.last().toString())
                    .associateBy { it.habitId to it.date }
                val skips = repo.skips().map { it.habitId to it.date }.toSet()
                val row = RemoteViews(pkg, R.layout.widget_row)
                dates.forEach { date ->
                    val key = habit.id to date.toString()
                    val count = checks[key]?.count ?: 0
                    val skipped = key in skips
                    val label = when {
                        skipped -> "–"
                        count > 0 && repo.prefs.showCountOnWidget && habit.dailyTarget > 1 -> count.toString()
                        count > 0 -> "✓"
                        else -> WeekUtils.labels().getOrNull(dates.indexOf(date))?.take(1) ?: "·"
                    }
                    val cell = WeekWidgetProvider.textRv(pkg, label, 9f, if (count > 0 || skipped) Color.WHITE else Color.DKGRAY)
                    val alpha = if (count > 0) CheckLogic.cellAlpha(count, habit.dailyTarget) else 1f
                    val base = WeekWidgetProvider.tint(habit.color, (alpha * 4).toInt().coerceAtLeast(1), 4)
                    cell.setInt(R.id.text, "setBackgroundColor", if (skipped) Color.GRAY else if (count > 0) base else Color.parseColor("#E8E8E8"))
                    row.addView(R.id.row, cell)
                }
                rv.addView(R.id.widget_root, row)
            }

            // 点击组件：循环切换习惯
            val switchIntent = Intent(context, HabitWidgetProvider::class.java).apply {
                action = ACTION_SWITCH_HABIT
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            val switchPi = PendingIntent.getBroadcast(
                context, widgetId * 10 + 1, switchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.widget_root, switchPi)
            return rv
        }

        const val ACTION_SWITCH_HABIT = "com.xm.habit.widget.HABIT_SWITCH"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_SWITCH_HABIT) {
            val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
            if (widgetId >= 0) {
                val repo = Repository(context)
                val ids = repo.habits(false).map { it.id }
                WidgetConfig.cycleHabit(context, widgetId, ids)
                val manager = AppWidgetManager.getInstance(context)
                manager.updateAppWidget(widgetId, build(context, repo, widgetId))
                return
            }
        }
        super.onReceive(context, intent)
    }
}
