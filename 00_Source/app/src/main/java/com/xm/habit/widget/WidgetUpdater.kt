package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

object WidgetUpdater {
    fun update(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        listOf(
            WeekWidgetProvider::class.java,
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
}
