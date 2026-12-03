package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 时钟组件：时间大字 + 日期 + 今日未完成（最多 3 条，点行打卡）。
 *
 * 原来时间下方直接跟几行文字、整体顶对齐，组件一高就留一大片白。
 * 现在内容整体垂直居中，并用分隔线把"现在几点"和"还剩什么"分开。
 */
class ClockWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = runCatching { RepoHolder.get(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            if (repo == null) {
                manager.updateAppWidget(id, WidgetKit.fallback(context, msg))
            } else {
                WidgetKit.update(context, manager, id, TAG) { build(context, repo, id) }
            }
        }
    }

    /**
     * 缩放后重建：时钟组件的「今日未完成」条数按可用高度算，
     * 不重算的话拉高组件也不会多显示几条。
     */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle
    ) {
        val repo = runCatching { RepoHolder.get(context) }.getOrNull() ?: return
        WidgetKit.update(context, manager, widgetId, TAG) { build(context, repo, widgetId) }
    }

    companion object {
        private const val TAG = "clock"

        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
        private const val MAX_ROWS = 3

        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val skin = WidgetKit.skin(repo)
            val rv = WidgetKit.shell(context, R.layout.widget_clock, skin, widgetId)

            val now = LocalTime.now()
            val today = LocalDate.now()
            val labels = WeekUtils.labels(WeekUtils.weekStart(repo.prefs.weekStart))
            val weekday = labels.getOrElse(today.dayOfWeek.value - 1) { "" }

            rv.setTextViewText(R.id.title, now.format(TIME_FMT))
            rv.setTextColor(R.id.title, skin.title)
            rv.setTextViewText(R.id.subtitle, "$weekday ${today.monthValue}/${today.dayOfMonth}")
            rv.setTextColor(R.id.subtitle, skin.subtitle)
            rv.setOnClickPendingIntent(R.id.top_bar, WidgetKit.openApp(context))
            rv.setInt(R.id.divider, "setBackgroundColor", skin.divider)

            val counts = WidgetData.todayCounts(repo)
            val skipped = WidgetData.todaySkips(repo)
            val open = repo.habits(false)
                .filter { it.id !in skipped && (counts[it.id] ?: 0) == 0 }
                .take(MAX_ROWS)

            rv.removeAllViews(R.id.list_container)
            if (open.isEmpty()) {
                rv.addView(
                    R.id.list_container,
                    WidgetKit.textBlock(context, context.getString(R.string.all_done_today), 12f, skin.subtitle, skin)
                )
                return rv
            }

            open.forEachIndexed { idx, habit ->
                val click = WidgetKit.checkIn(context, habit.id, today.toString())
                val row = WidgetKit.rowAnchor(context, (habit.icon ?: "○") + " " + habit.name, 12f, skin.body, skin)
                row.addView(R.id.row, WidgetKit.emptyCell(context, skin, isToday = false, click = click))
                row.setOnClickPendingIntent(R.id.row, click)
                rv.addView(R.id.list_container, row)
                if (idx != open.lastIndex) {
                    rv.addView(R.id.list_container, WidgetKit.rowGap(context, skin))
                }
            }
            return rv
        }
    }
}
