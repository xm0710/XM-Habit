package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.xm.habit.R
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository

object WidgetUpdater {

    fun update(context: Context) {
        val manager = AppWidgetManager.getInstance(context)

        // 本周组件是 ListView（collection）：整块重建 RemoteViews 会把滚动位置顶回顶部，
        // 点了第 5 行的格子结果跳回第一行。所以顶栏走局部更新、列表只推数据变化。
        updateWeek(context, manager)

        listOf(
            TodayWidgetProvider::class.java,
            HabitWidgetProvider::class.java,
            HeatmapWidgetProvider::class.java,
            ClockWidgetProvider::class.java
        ).forEach { provider ->
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids.isEmpty()) return@forEach
            val intent = Intent(context, provider).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }

    private fun updateWeek(context: Context, manager: AppWidgetManager) {
        val ids = manager.getAppWidgetIds(ComponentName(context, WeekWidgetProvider::class.java))
        if (ids.isEmpty()) return

        // 顶栏（进度点 + 日期范围 + 达标数）：只 apply 这几个 action，不动列表
        runCatching {
            val topBar = WeekWidgetProvider.buildTopBar(context, RepoHolder.get(context))
            ids.forEach { id -> manager.partiallyUpdateAppWidget(id, topBar) }
        }

        // 列表内容：重新走 onDataSetChanged，item 状态刷新但滚动位置保留
        runCatching { manager.notifyAppWidgetViewDataChanged(ids, R.id.habit_list) }
    }
}
