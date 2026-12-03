package com.xm.habit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

/**
 * 热力图组件：单习惯近 5 周 × 7 天的完成度矩阵。
 *
 * 格子从 60px（≈20dp，且不跟 density 走）改成固定 16dp，
 * 颜色用主题派生的 5 级色阶——原来 level 0 用 `widgetEmpty`（浅粉/浅绿），
 * 在白底上几乎不可见，所以整块看着像空白。
 */
class HeatmapWidgetProvider : AppWidgetProvider() {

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
     * 缩放后必须重建一次 —— 这些组件的行数/字号是按可用高度算的，
     * 不重算就会出现「拉高了还是原来那么几行」。只有 Week 是 ListView 自适应，
     * 其余四个都得在这里补一次。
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

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetConfig.clear(context, it) }
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        private const val TAG = "heatmap"

        private const val WEEKS = 5

        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val skin = WidgetKit.skin(repo)
            val rv = WidgetKit.shell(context, R.layout.widget_heatmap, skin, widgetId)

            val habits = repo.habits(false)
            val habit = habits.firstOrNull { it.id == WidgetConfig.getHabitId(context, widgetId) }
                ?: habits.firstOrNull()

            if (habit == null) {
                WidgetKit.topBar(rv, context, skin, context.getString(R.string.widget_heatmap_label), "")
                rv.removeAllViews(R.id.heat_grid)
                rv.addView(
                    R.id.heat_grid,
                    WidgetKit.emptyHint(context, skin, context.getString(R.string.widget_add_habit_hint))
                )
                return rv
            }

            val cycle = PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 5,
                Intent(context, CheckInReceiver::class.java).apply {
                    action = CheckInReceiver.ACTION_CYCLE_HABIT
                    putExtra(CheckInReceiver.EXTRA_WIDGET_ID, widgetId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setTextViewText(R.id.title, (habit.icon ?: "") + habit.name)
            rv.setTextColor(R.id.title, skin.title)
            rv.setTextViewText(R.id.subtitle, "⇄ ${context.getString(R.string.widget_last_month)}")
            rv.setTextColor(R.id.subtitle, skin.subtitle)
            rv.setOnClickPendingIntent(R.id.subtitle, cycle)
            rv.setOnClickPendingIntent(R.id.title, WidgetKit.openApp(context))

            val counts = repo.checks(habit.id).associate { it.date to it.count }
            val skips = repo.skips(habit.id).map { it.date }.toSet()
            val thisMonday = WeekUtils.dates(LocalDate.now(), WeekUtils.weekStart(repo.prefs.weekStart)).first()
            val target = maxOf(1, habit.dailyTarget)

            rv.removeAllViews(R.id.heat_grid)
            (WEEKS - 1 downTo 0).forEach { offset ->
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                val weekStart = thisMonday.minusWeeks(offset.toLong())
                (0..6).forEach { d ->
                    val date = weekStart.plusDays(d.toLong()).toString()
                    val count = counts[date] ?: 0
                    val level = when {
                        date in skips || count <= 0 -> 0
                        else -> {
                            val ratio = count.toFloat() / target
                            when {
                                ratio >= 1.5f -> 4
                                ratio >= 1f -> 3
                                ratio >= 0.5f -> 2
                                else -> 1
                            }
                        }
                    }
                    val cell = WidgetKit.heatCell(context, skin.heat[level])
                    cell.setOnClickPendingIntent(R.id.heat_cell, WidgetKit.checkIn(context, habit.id, date))
                    row.addView(R.id.row, cell)
                }
                rv.addView(R.id.heat_grid, row)
            }
            return rv
        }
    }
}
