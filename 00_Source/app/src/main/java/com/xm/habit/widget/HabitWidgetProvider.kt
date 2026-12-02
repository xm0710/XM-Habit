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
        val repo = runCatching { Repository(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            val rv = if (repo == null) {
                WidgetStyle.fallback(context, msg)
            } else {
                runCatching { build(context, repo, id) }.getOrElse { WidgetStyle.fallback(context, msg) }
            }
            manager.updateAppWidget(id, rv)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetConfig.clear(context, it) }
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val pkg = context.packageName
            val p = WidgetStyle.currentPalette(repo)
            val rv = RemoteViews(pkg, R.layout.widget_habit)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))
            rv.removeAllViews(R.id.widget_root)

            val habits = repo.habits(false)
            val habitId = WidgetConfig.getHabitId(context, widgetId)
            val habit = habits.firstOrNull { it.id == habitId } ?: habits.firstOrNull()

            if (habit == null) {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.widget_add_habit_hint), 12f, WidgetStyle.argb(p.widgetMuted)))
            } else {
                // 顶部：习惯名 + 7 点进度
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, (habit.icon ?: "") + habit.name, 13f, WidgetStyle.argb(p.widgetText)))
                val dates = WeekUtils.dates(LocalDate.now(), WeekUtils.WEEK_START)
                val checks = repo.checks(from = dates.first().toString(), to = dates.last().toString())
                    .associateBy { it.habitId to it.date }
                val skips = repo.skips().map { it.habitId to it.date }.toSet()
                val today = LocalDate.now().toString()
                val doneDays = dates.count { d -> (checks[habit.id to d.toString()]?.count ?: 0) > 0 }
                val dotsRow = RemoteViews(pkg, R.layout.widget_row)
                repeat(7) { i ->
                    dotsRow.addView(R.id.row, WeekWidgetProvider.textRv(pkg, "●", 8f,
                        if (i < doneDays) WidgetStyle.argb(p.primary) else WidgetStyle.argb(p.widgetMuted)))
                }
                rv.addView(R.id.widget_root, dotsRow)

                val row = RemoteViews(pkg, R.layout.widget_row)
                dates.forEach { date ->
                    val key = habit.id to date.toString()
                    val count = checks[key]?.count ?: 0
                    val skipped = key in skips
                    val done = count > 0 && !skipped
                    val label = when {
                        skipped -> "–"
                        done && repo.prefs.showCountOnWidget && habit.dailyTarget > 1 -> count.toString()
                        done -> "✓"
                        else -> ""
                    }
                    val outline = if (date.toString() == today) WidgetStyle.argb(p.primary) else WidgetStyle.argb(p.widgetEmpty)
                    val cell = WidgetStyle.newCell(pkg)
                    WidgetStyle.styleCell(cell, done, label,
                        if (done) WidgetStyle.argb(p.widgetDone) else outline,
                        WidgetStyle.argb(p.widgetCheck))
                    row.addView(R.id.row, cell)
                }
                rv.addView(R.id.widget_root, row)
            }

            // 点击组件：给该习惯今日打卡一次，原地刷新，不跳转 App
            val checkIntent = Intent(context, CheckInReceiver::class.java).apply {
                action = CheckInReceiver.ACTION_CHECK_IN
                putExtra(CheckInReceiver.EXTRA_HABIT_ID, habit?.id)
            }
            val checkPi = PendingIntent.getBroadcast(
                context, widgetId * 10 + 1, checkIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.widget_root, checkPi)
            return rv
        }
    }
}
