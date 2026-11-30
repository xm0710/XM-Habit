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
import com.xm.habit.ui.MainActivity
import java.time.LocalDate

class TodayWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = Repository(context)
        ids.forEach { manager.updateAppWidget(it, build(context, repo)) }
    }

    companion object {
        fun build(context: Context, repo: Repository): RemoteViews {
            val pkg = context.packageName
            val rv = RemoteViews(pkg, R.layout.widget_today)
            rv.removeAllViews(R.id.widget_root)
            val today = LocalDate.now().toString()
            val checks = repo.checks().filter { it.date == today }.associateBy { it.habitId }
            val skips = repo.skips().filter { it.date == today }.map { it.habitId }.toSet()
            val habits = repo.habits(false).filter { it.id !in skips }.take(6)
            rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.tab_today), 14f, Color.DKGRAY))
            if (habits.isEmpty()) {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.all_done_today), 11f, Color.GRAY))
            }
            habits.forEach { habit ->
                val row = RemoteViews(pkg, R.layout.widget_row)
                val count = checks[habit.id]?.count ?: 0
                val mark = if (count > 0) "✓" else "○"
                val label = WeekWidgetProvider.textRv(pkg, "$mark ${(habit.icon ?: "") + habit.name.take(14)}", 11f,
                    if (count > 0) WeekWidgetProvider.tint(habit.color, 2, 2) else Color.DKGRAY)
                row.addView(R.id.row, label)
                rv.addView(R.id.widget_root, row)
            }
            rv.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(context, 12, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            return rv
        }
    }
}
