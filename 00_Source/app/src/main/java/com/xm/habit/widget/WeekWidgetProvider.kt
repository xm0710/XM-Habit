package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

/**
 * 本周组件：习惯名 + 7 个可点击格子 + 「已完成/目标」。
 *
 * 结构：圆角卡片 → 顶栏（点击进 App）→ 固定表头 → 网格。
 *
 * 网格**不能滚动** —— ScrollView 不在 RemoteViews 的 @RemoteView 白名单里，
 * 桌面进程 inflate 会抛 InflateException，用户看到「载入窗口小部件时出现问题」。
 * （v1.16.0 beta 4/5 就是这个原因，当时误判成位图超限，白改了两轮。）
 * 所以按组件实际高度只渲染放得下的行数，把组件拉高就能看到更多习惯。
 */
class WeekWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = runCatching { Repository(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            if (repo == null) {
                manager.updateAppWidget(id, WidgetKit.fallback(context, msg))
            } else {
                WidgetKit.update(context, manager, id, "week") { build(context, repo, id) }
            }
        }
    }

    /** 用户拉伸组件后行数要重算，否则不是留白就是溢出被裁。 */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle
    ) {
        val repo = runCatching { Repository(context) }.getOrNull() ?: return
        WidgetKit.update(context, manager, widgetId, "week") { build(context, repo, widgetId) }
    }

    companion object {
        /** 内边距 14×2 + 顶栏 26（20 文字 + 6 间距）+ 表头 20（18 文字 + 2 间距） */
        private const val RESERVED_DP = 74

        /** 行高：格子 22dp + 行间距 4dp */
        private const val ROW_DP = 26

        /** 拿不到组件实测高度时的默认值，对应 widget_week_info.xml 的 minHeight */
        private const val FALLBACK_HEIGHT_DP = 190

        /** 硬上限：再高也不渲染更多行，避免 Binder 事务被撑爆 */
        private const val MAX_ROWS = 10

        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val skin = WidgetKit.skin(repo)
            val rv = WidgetKit.shell(context, R.layout.widget_week, skin)

            val start = WeekUtils.weekStart(repo.prefs.weekStart)
            val dates = WidgetData.weekDates(start)
            val today = LocalDate.now().toString()
            val counts = WidgetData.weekCounts(repo, dates)
            val skips = WidgetData.weekSkips(repo, dates)

            val rows = WidgetKit.visibleRows(
                context, widgetId, RESERVED_DP, ROW_DP, FALLBACK_HEIGHT_DP
            ).coerceAtMost(MAX_ROWS)
            val all = repo.habits(false)
            val habits = all.take(rows)

            val reached = habits.count {
                WidgetData.weekDoneDays(it, dates, counts, skips) >= it.weeklyGoal
            }
            WidgetKit.topBar(
                rv, context, skin,
                context.getString(R.string.tab_week),
                "${WidgetData.rangeText(dates)} · $reached/${habits.size}"
            )

            // —— 表头：名称占位（weight=1）+ 7 个与格子等宽的星期标签 + 计数占位 ——
            rv.removeAllViews(R.id.head_row)
            val head = WidgetKit.rowAnchor(context, "", 10f, skin.subtitle)
            val labels = WeekUtils.labels(start)
            dates.forEachIndexed { i, d ->
                val isToday = d.toString() == today
                head.addView(
                    R.id.row,
                    WidgetKit.dayLabel(
                        context,
                        labels.getOrElse(i) { "" }.take(2),
                        if (isToday) skin.accent else skin.subtitle
                    )
                )
            }
            head.addView(R.id.row, WidgetKit.spacer(context))
            rv.addView(R.id.head_row, head)

            // —— 网格 ——
            rv.removeAllViews(R.id.list_container)
            if (habits.isEmpty()) {
                rv.addView(
                    R.id.list_container,
                    WidgetKit.emptyHint(context, skin, context.getString(R.string.widget_add_habit_hint))
                )
                return rv
            }

            habits.forEach { habit ->
                val row = WidgetKit.rowAnchor(context, (habit.icon ?: "") + habit.name, 12f, skin.body)
                dates.forEach { date ->
                    val key = habit.id to date.toString()
                    val count = counts[key] ?: 0
                    val skipped = key in skips
                    val isToday = date.toString() == today
                    val click = WidgetKit.checkIn(context, habit.id, date.toString())
                    val cell = when {
                        skipped -> WidgetKit.skippedCell(context, skin, click)
                        count <= 0 -> WidgetKit.emptyCell(context, skin, isToday, click)
                        count > 1 && repo.prefs.showCountOnWidget -> WidgetKit.doneCell(
                            context, skin, WidgetKit.habitTint(habit.color, skin), count.toString(), click
                        )
                        else -> WidgetKit.doneCell(
                            context, skin, WidgetKit.habitTint(habit.color, skin), "✓", click
                        )
                    }
                    row.addView(R.id.row, cell)
                }
                row.addView(
                    R.id.row,
                    WidgetKit.countText(
                        context,
                        "${WidgetData.weekDoneDays(habit, dates, counts, skips)}/${habit.weeklyGoal}",
                        skin.subtitle
                    )
                )
                rv.addView(R.id.list_container, row)
            }

            // 放不下的行给一句提示，别让用户以为习惯丢了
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
