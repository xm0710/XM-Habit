package com.xm.habit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

/**
 * 单习惯组件：顶部名称与本周进度，中间本周 7 格，底部一个「今日打卡」大按钮。
 *
 * 点副标题（⇄）循环切换这个组件显示哪个习惯——不再靠"点哪里都换习惯"的隐藏行为。
 */
class HabitWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = runCatching { Repository(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            if (repo == null) {
                manager.updateAppWidget(id, WidgetKit.fallback(context, msg))
            } else {
                WidgetKit.update(context, manager, id, TAG) { build(context, repo, id) }
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetConfig.clear(context, it) }
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        private const val TAG = "habit"

        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val skin = WidgetKit.skin(repo)
            val rv = WidgetKit.shell(context, R.layout.widget_habit, skin)

            val habits = repo.habits(false)
            val habit = habits.firstOrNull { it.id == WidgetConfig.getHabitId(context, widgetId) }
                ?: habits.firstOrNull()

            if (habit == null) {
                WidgetKit.topBar(rv, context, skin, context.getString(R.string.widget_habit_label), "")
                rv.removeAllViews(R.id.today_slot)
                rv.addView(
                    R.id.today_slot,
                    WidgetKit.emptyHint(context, skin, context.getString(R.string.widget_add_habit_hint))
                )
                return rv
            }

            val dates = WidgetData.weekDates(WeekUtils.weekStart(repo.prefs.weekStart))
            val counts = WidgetData.weekCounts(repo, dates)
            val skips = WidgetData.weekSkips(repo, dates)
            val doneDays = WidgetData.weekDoneDays(habit, dates, counts, skips)
            val today = LocalDate.now().toString()
            val todayCount = counts[habit.id to today] ?: 0

            val cycle = PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 4,
                Intent(context, CheckInReceiver::class.java).apply {
                    action = CheckInReceiver.ACTION_CYCLE_HABIT
                    putExtra(CheckInReceiver.EXTRA_WIDGET_ID, widgetId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setTextViewText(R.id.title, (habit.icon ?: "") + habit.name)
            rv.setTextColor(R.id.title, skin.title)
            rv.setTextViewText(R.id.subtitle, "⇄ 本周 $doneDays/${habit.weeklyGoal}")
            rv.setTextColor(R.id.subtitle, skin.subtitle)
            rv.setOnClickPendingIntent(R.id.subtitle, cycle)
            rv.setOnClickPendingIntent(R.id.title, WidgetKit.openApp(context))

            // —— 本周 7 格 ——
            rv.removeAllViews(R.id.week_row)
            dates.forEach { date ->
                val key = habit.id to date.toString()
                val count = counts[key] ?: 0
                val click = WidgetKit.checkIn(context, habit.id, date.toString())
                val cell = when {
                    key in skips -> WidgetKit.skippedCell(context, skin, click)
                    count <= 0 -> WidgetKit.emptyCell(context, skin, date.toString() == today, click)
                    else -> WidgetKit.doneCell(context, skin, WidgetKit.habitTint(habit.color, skin), "✓", click)
                }
                rv.addView(R.id.week_row, cell)
            }

            // —— 今日大按钮 ——
            val done = todayCount > 0
            rv.removeAllViews(R.id.today_slot)
            rv.addView(
                R.id.today_slot,
                WidgetKit.todayBar(
                    ctx = context,
                    skin = skin,
                    text = if (done) {
                        context.getString(R.string.widget_today_done, todayCount, habit.dailyTarget)
                    } else {
                        context.getString(R.string.widget_today_check)
                    },
                    textColor = if (done) skin.cellMarkOn else skin.accent,
                    fill = if (done) WidgetKit.habitTint(habit.color, skin) else skin.cellFill,
                    click = WidgetKit.checkIn(context, habit.id, today)
                )
            )
            return rv
        }

    }
}
