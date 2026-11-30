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
            val p = WidgetStyle.currentPalette(repo)
            val rv = RemoteViews(pkg, R.layout.widget_today)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))
            rv.removeAllViews(R.id.widget_root)
            val today = LocalDate.now().toString()
            val checks = repo.checks().filter { it.date == today }.associateBy { it.habitId }
            val skips = repo.skips().filter { it.date == today }.map { it.habitId }.toSet()
            val habits = repo.habits(false).filter { it.id !in skips }.take(6)
            rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.tab_today), 14f, WidgetStyle.argb(p.widgetText)))
            if (habits.isEmpty()) {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.all_done_today), 11f, WidgetStyle.argb(p.widgetMuted)))
            }
            habits.forEach { habit ->
                val row = RemoteViews(pkg, R.layout.widget_row)
                val count = checks[habit.id]?.count ?: 0
                val done = count > 0
                // 左侧：彩色圆点 + 习惯名（原版 Today 风格）
                row.addView(R.id.row, WeekWidgetProvider.textRv(pkg, "●", 8f,
                    if (done) WidgetStyle.argb(p.widgetDone) else WidgetStyle.argb(p.primary)))
                row.addView(R.id.row, WeekWidgetProvider.textRv(pkg, (habit.icon ?: "") + habit.name.take(12), 10f,
                    WidgetStyle.argb(p.widgetText)))
                // 右侧：圆角方块（完成=实心+✓，未完成=主色空心）
                val box = WidgetStyle.newCell(pkg)
                WidgetStyle.styleCell(box, done, if (done) "✓" else "",
                    if (done) WidgetStyle.argb(p.widgetDone) else WidgetStyle.argb(p.primary),
                    WidgetStyle.argb(p.widgetCheck))
                box.setInt(R.id.text, "setMinimumWidth", 84)
                row.addView(R.id.row, box)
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
