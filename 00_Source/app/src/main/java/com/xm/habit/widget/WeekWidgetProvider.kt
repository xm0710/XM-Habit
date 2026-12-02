package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

/**
 * 本周组件：顶栏 7 个进度点 + 星期表头（固定）+ 可上下滚动的习惯列表。
 *
 * 三条关键约束（都是踩坑换来的，别轻易改）：
 *
 * 1. **列表必须走 ListView + [WeekWidgetService]**。RemoteViews 里能滚的只有
 *    collection 类；`ScrollView` 不在 `@RemoteView` 白名单，桌面进程 inflate 会抛
 *    InflateException 并显示「载入窗口小部件时出现问题」，而 App 侧完全无感 ——
 *    这是 v1.16.0 beta 4/5 加载失败的真因。
 *
 * 2. **7 个格子预置在 `widget_week_row.xml` 里靠 weight 均分**。动态 `addView` 会丢
 *    `layout_weight`，格子只能固定 22dp，两侧留一大片空白。
 *
 * 3. **列表点击走 fillInIntent**，不能用 `setOnClickPendingIntent`（item 复用会互相覆盖）。
 */
class WeekWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = runCatching { Repository(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            if (repo == null) {
                manager.updateAppWidget(id, WidgetKit.fallback(context, msg))
            } else {
                WidgetKit.update(context, manager, id, "week", checkInflate = false) { build(context, repo, id) }
            }
        }
    }

    /** 拉伸组件只影响可见行数，ListView 自己处理，但顶栏要按新尺寸刷新一次。 */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle
    ) {
        val repo = runCatching { Repository(context) }.getOrNull() ?: return
        WidgetKit.update(context, manager, widgetId, "week", checkInflate = false) { build(context, repo, widgetId) }
    }

    companion object {
        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            // 含 ListView 的布局不做完整 apply 自检（setRemoteAdapter 会去 bindService），
            // 只验布局本身能否被 RemoteViews 接受 —— ScrollView 这类非白名单 View 在这里就会炸
            WidgetKit.checkLayout(context, R.layout.widget_week)?.let { throw it }
            WidgetKit.checkLayout(context, R.layout.widget_week_row)?.let { throw it }

            val skin = WidgetKit.skin(repo)
            val rv = WidgetKit.shell(context, R.layout.widget_week, skin)
            val start = WeekUtils.weekStart(repo.prefs.weekStart)
            val dates = WidgetData.weekDates(start)

            fillTopBar(context, rv, repo, skin, dates)

            // 星期表头（固定不滚，与列表行的格子同构所以天然对齐）
            val labels = WeekUtils.labels(start)
            val todayIndex = dates.indexOfFirst { it.toString() == LocalDate.now().toString() }
            WidgetKit.paintHead(rv, labels, todayIndex, skin)

            // 习惯列表：交给 RemoteViewsService，表头保持固定
            val svc = Intent(context, WeekWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                // data 必须每个组件实例都不同，否则多个实例会共用同一个 adapter 串数据
                data = Uri.parse("xmhabit://week/$widgetId")
            }
            rv.setRemoteAdapter(R.id.habit_list, svc)
            rv.setEmptyView(R.id.habit_list, R.id.empty)
            rv.setPendingIntentTemplate(R.id.habit_list, WidgetKit.checkInTemplate(context))
            rv.setTextViewText(R.id.empty, context.getString(R.string.widget_add_habit_hint))
            rv.setTextColor(R.id.empty, skin.subtitle)
            return rv
        }

        /**
         * 只含顶栏的版本，给打卡后的局部刷新用。
         *
         * 打卡后如果整块重建 RemoteViews，ListView 会滚回顶部 —— 点了第 5 行的格子
         * 结果列表跳回第一行，很难受。所以顶栏走 partiallyUpdateAppWidget，
         * 列表走 notifyAppWidgetViewDataChanged，滚动位置能保住。
         */
        fun buildTopBar(context: Context, repo: Repository): RemoteViews {
            val skin = WidgetKit.skin(repo)
            val rv = RemoteViews(context.packageName, R.layout.widget_week)
            val start = WeekUtils.weekStart(repo.prefs.weekStart)
            fillTopBar(context, rv, repo, skin, WidgetData.weekDates(start))
            return rv
        }

        private fun fillTopBar(
            context: Context,
            rv: RemoteViews,
            repo: Repository,
            skin: WidgetSkin,
            dates: List<LocalDate>
        ) {
            val counts = WidgetData.weekCounts(repo, dates)
            val skips = WidgetData.weekSkips(repo, dates)
            val habits = repo.habits(false)

            // 7 个进度点 = 今天在这一周的位置：周一到今天都实心（周三亮 3 个）。
            // 早先按「这天有打卡」点亮，结果周三只亮 2 个，看着像坏了。
            val todayIdx = dates.indexOfFirst { it.toString() == LocalDate.now().toString() }
            val dots = BooleanArray(7) { i -> todayIdx >= 0 && i <= todayIdx }
            WidgetKit.paintDots(rv, dots, skin)

            val reached = habits.count {
                WidgetData.weekDoneDays(it, dates, counts, skips) >= it.weeklyGoal
            }
            rv.setTextViewText(
                R.id.subtitle,
                "${WidgetData.rangeText(dates)} · $reached/${habits.size}"
            )
            rv.setTextColor(R.id.subtitle, skin.subtitle)
            rv.setOnClickPendingIntent(R.id.top_bar, WidgetKit.openApp(context))
        }
    }
}
