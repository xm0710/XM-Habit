package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import java.time.LocalDate

/**
 * 今日组件：一行一个习惯，右侧是今天的格子，点格子打卡。
 *
 * 与本周组件同构，只是没有星期表头 —— 两块的体感保持一致。
 * 同样**不用 ScrollView**（不在 RemoteViews 白名单，桌面 inflate 会失败），
 * 按组件高度裁剪行数。
 */
class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = runCatching { RepoHolder.get(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            if (repo == null) {
                manager.updateAppWidget(id, WidgetKit.fallback(context, msg))
            } else {
                WidgetKit.update(context, manager, id, "today") { build(context, repo, id) }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle
    ) {
        val repo = runCatching { RepoHolder.get(context) }.getOrNull() ?: return
        WidgetKit.update(context, manager, widgetId, "today") { build(context, repo, widgetId) }
    }

    companion object {
        /** 内边距 14×2 + 顶栏 26 */
        private const val RESERVED_DP = 54
        private const val ROW_DP = 26
        private const val FALLBACK_HEIGHT_DP = 180
        private const val MAX_ROWS = 10

        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val skin = WidgetKit.skin(repo)
            val rv = WidgetKit.shell(context, R.layout.widget_today, skin, widgetId)

            val todayDate = LocalDate.now()
            val today = todayDate.toString()
            val counts = WidgetData.todayCounts(repo)
            val skipped = WidgetData.todaySkips(repo)
            val all = repo.habits(false).filter { it.id !in skipped }
            // 行数估算要把行间空隙算进去：宽松档每行多占 7dp，不算的话末行会被裁掉
            val rows = WidgetKit.visibleRows(
                context, widgetId, RESERVED_DP,
                ROW_DP + skin.spacingScale.toInt().coerceAtLeast(0),
                FALLBACK_HEIGHT_DP
            ).coerceAtMost(MAX_ROWS)
            val habits = all.take(rows)
            val done = habits.count { (counts[it.id] ?: 0) > 0 }

            WidgetKit.topBar(
                rv, context, skin,
                context.getString(R.string.tab_today),
                "${todayDate.monthValue}/${todayDate.dayOfMonth} · $done/${habits.size}"
            )

            rv.removeAllViews(R.id.list_container)
            if (habits.isEmpty()) {
                rv.addView(
                    R.id.list_container,
                    WidgetKit.emptyHint(context, skin, context.getString(R.string.all_done_today))
                )
                return rv
            }

            habits.forEachIndexed { idx, habit ->
                val count = counts[habit.id] ?: 0
                val click = WidgetKit.checkIn(context, habit.id, today)
                val row = WidgetKit.rowAnchor(context, (habit.icon ?: "") + habit.name, 12f, skin.body, skin)
                row.addView(R.id.row, WidgetKit.countText(context, "$count/${habit.dailyTarget}", skin.subtitle))
                row.addView(
                    R.id.row,
                    if (count > 0) {
                        WidgetKit.doneCell(
                            context, skin,
                            WidgetKit.habitTint(habit.color, skin),
                            if (habit.dailyTarget > 1) count.toString() else "✓",
                            click
                        )
                    } else {
                        WidgetKit.emptyCell(context, skin, isToday = true, click = click)
                    }
                )
                rv.addView(R.id.list_container, row)
                // 行间距由「间距设置」控制；最后一行后面不加，避免底部多出一截
                if (idx != habits.lastIndex) {
                    rv.addView(R.id.list_container, WidgetKit.rowGap(context, skin))
                }
            }

            if (all.size > habits.size) {
                rv.addView(
                    R.id.list_container,
                    WidgetKit.emptyHint(
                        context, skin,
                        context.getString(R.string.widget_more_habits, all.size - habits.size)
                    )
                )
            }
            return rv
        }
    }
}
