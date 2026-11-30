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

/** 月度热力图组件：单习惯近 5 周 × 7 天的完成度色块；点击整体切换习惯，长按打开 App。 */
class HeatmapWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = Repository(context)
        ids.forEach { id -> manager.updateAppWidget(id, build(context, repo, id)) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetConfig.clear(context, it) }
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val pkg = context.packageName
            val rv = RemoteViews(pkg, R.layout.widget_heatmap)
            rv.removeAllViews(R.id.widget_root)

            val habits = repo.habits(false)
            val habit = habits.firstOrNull { it.id == WidgetConfig.getHabitId(context, widgetId) } ?: habits.firstOrNull()
            if (habit == null) {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.widget_add_habit_hint), 11f, Color.GRAY))
            } else {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, (habit.icon ?: "") + habit.name + " · 近5周", 12f, Color.DKGRAY))
                val todayStart = WeekUtils.dates(LocalDate.now(), WeekUtils.WEEK_START).first()
                val checks = repo.checks(habit.id).associateBy { it.date }
                val weeks = (4 downTo 0) // 4 周前 → 本周
                val today = LocalDate.now().toString()
                weeks.forEach { offset ->
                    val row = RemoteViews(pkg, R.layout.widget_row)
                    val first = todayStart.minusWeeks(offset.toLong())
                    (0..6).forEach { d ->
                        val date = first.plusDays(d.toLong())
                        val count = checks[date.toString()]?.count ?: 0
                        val cell = WeekWidgetProvider.textRv(pkg, "", 6f, Color.TRANSPARENT)
                        val base = if (count > 0) {
                            val alpha = CheckLogic.cellAlpha(count, habit.dailyTarget)
                            WeekWidgetProvider.tint(habit.color, (alpha * 4).toInt().coerceAtLeast(1), 4)
                        } else if (date.toString() == today) Color.parseColor("#DDDDDD") else Color.parseColor("#F0F0F0")
                        cell.setInt(R.id.text, "setBackgroundColor", base)
                        cell.setInt(R.id.text, "setMinimumWidth", 26)
                        cell.setInt(R.id.text, "setMinimumHeight", 26)
                        row.addView(R.id.row, cell)
                    }
                    rv.addView(R.id.widget_root, row)
                }
            }

            val switchIntent = Intent(context, HeatmapWidgetProvider::class.java).apply {
                action = HabitWidgetProvider.ACTION_SWITCH_HABIT
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            val switchPi = PendingIntent.getBroadcast(
                context, widgetId * 10 + 2, switchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.widget_root, switchPi)
            return rv
        }

        /** 热力图与单习惯组件共用切换 action，但接收方不同——这里复用同一 action 常量，由各自 receiver 处理。 */
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == HabitWidgetProvider.ACTION_SWITCH_HABIT) {
            val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
            if (widgetId >= 0) {
                val repo = Repository(context)
                WidgetConfig.cycleHabit(context, widgetId, repo.habits(false).map { it.id })
                val manager = AppWidgetManager.getInstance(context)
                manager.updateAppWidget(widgetId, build(context, repo, widgetId))
                return
            }
        }
        super.onReceive(context, intent)
    }
}
