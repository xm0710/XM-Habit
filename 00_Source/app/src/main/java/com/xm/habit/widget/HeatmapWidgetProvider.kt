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
            val rv = RemoteViews(pkg, R.layout.widget_heatmap)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))
            rv.removeAllViews(R.id.widget_root)

            val habits = repo.habits(false)
            val habit = habits.firstOrNull { it.id == WidgetConfig.getHabitId(context, widgetId) } ?: habits.firstOrNull()
            if (habit == null) {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.widget_add_habit_hint), 12f, WidgetStyle.argb(p.widgetMuted)))
            } else {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, (habit.icon ?: "") + habit.name + " · 近一个月", 13f, WidgetStyle.argb(p.widgetText)))
                val todayStart = WeekUtils.dates(LocalDate.now(), WeekUtils.WEEK_START).first()
                val checks = repo.checks(habit.id).associateBy { it.date }
                val weeks = (4 downTo 0) // 4 周前 → 本周
                weeks.forEach { offset ->
                    val row = RemoteViews(pkg, R.layout.widget_row)
                    val first = todayStart.minusWeeks(offset.toLong())
                    (0..6).forEach { d ->
                        val date = first.plusDays(d.toLong())
                        val count = checks[date.toString()]?.count ?: 0
                        val level = if (count <= 0) 0 else {
                            val ratio = count.toFloat() / maxOf(1, habit.dailyTarget)
                            when { ratio >= 1.5f -> 4; ratio >= 1f -> 3; ratio >= 0.5f -> 2; else -> 1 }
                        }
                        val cell = WidgetStyle.newCell(pkg)
                        if (level == 0) {
                            // 未完成：小圆角空心/淡块
                            WidgetStyle.styleCell(cell, false, "",
                                WidgetStyle.argb(p.widgetEmpty), WidgetStyle.argb(p.widgetEmpty))
                        } else {
                            // 完成：圆角实心，按等级用主色/次色
                            val color = if (level >= 3) WidgetStyle.argb(p.widgetDone) else WidgetStyle.argb(p.widgetDoneAlt)
                            WidgetStyle.styleCell(cell, true, "", color, WidgetStyle.argb(p.widgetCheck))
                        }
                        cell.setInt(R.id.text, "setMinimumWidth", 60)
                        cell.setInt(R.id.text, "setMinimumHeight", 60)
                        row.addView(R.id.row, cell)
                    }
                    rv.addView(R.id.widget_root, row)
                }
            }

            // 点击组件：给该习惯今日打卡一次，原地刷新，不跳转 App
            val checkIntent = Intent(context, CheckInReceiver::class.java).apply {
                action = CheckInReceiver.ACTION_CHECK_IN
                putExtra(CheckInReceiver.EXTRA_HABIT_ID, habit?.id)
            }
            val checkPi = PendingIntent.getBroadcast(
                context, widgetId * 10 + 2, checkIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.widget_root, checkPi)
            return rv
        }
    }
}
