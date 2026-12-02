package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.util.TypedValue
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import java.time.LocalDate

/**
 * 今日清单组件：一行一个习惯，整行可点，点一下就是今天的打卡。
 * 不跳转 App。
 */
class TodayWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // 同 WeekWidgetProvider：构建失败也要给出可看的兜底视图，而不是系统错误块
        val repo = runCatching { Repository(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            val rv = if (repo == null) {
                WidgetStyle.fallback(context, msg)
            } else {
                runCatching { build(context, repo) }.getOrElse { WidgetStyle.fallback(context, msg) }
            }
            manager.updateAppWidget(id, rv)
        }
    }

    companion object {
        /** 列表可滚动，放宽到 8 行 */
        private const val MAX_HABITS = 8

        fun build(context: Context, repo: Repository): RemoteViews {
            val p = WidgetStyle.currentPalette(repo)
            val rv = RemoteViews(context.packageName, R.layout.widget_today)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))

            val todayDate = LocalDate.now()
            val today = todayDate.toString()
            val checks = repo.checks().filter { it.date == today }.associateBy { it.habitId }
            val skips = repo.skips().filter { it.date == today }.map { it.habitId }.toSet()
            val habits = repo.habits(false).filter { it.id !in skips }
            val shown = habits.take(MAX_HABITS)
            val doneCount = shown.count { (checks[it.id]?.count ?: 0) > 0 }

            val primary = WidgetStyle.argb(p.primary)
            val muted = WidgetStyle.argb(p.widgetMuted)
            val textColor = WidgetStyle.argb(p.widgetText)
            val checkColor = WidgetStyle.argb(p.widgetCheck)

            // —— 顶栏：整条点击进入 App ——
            rv.setTextViewText(R.id.title, context.getString(R.string.tab_today))
            rv.setTextColor(R.id.title, textColor)
            rv.setTextViewText(
                R.id.range,
                "${todayDate.monthValue}/${todayDate.dayOfMonth} · $doneCount/${shown.size}"
            )
            rv.setTextColor(R.id.range, muted)
            rv.setOnClickPendingIntent(R.id.top_bar, WidgetStyle.openApp(context))

            // —— 习惯列表（可上下滚动） ——
            rv.removeAllViews(R.id.list_container)
            if (shown.isEmpty()) {
                rv.addView(
                    R.id.list_container,
                    WidgetStyle.text(context, context.getString(R.string.all_done_today), 12f, muted)
                )
                return rv
            }

            shown.forEach { habit ->
                val count = checks[habit.id]?.count ?: 0
                val done = count > 0
                val row = WidgetStyle.rowAnchor(
                    context,
                    (habit.icon ?: "") + habit.name,
                    12f,
                    textColor
                )
                row.addView(
                    R.id.row,
                    WidgetStyle.count(context, "$count/${habit.dailyTarget}", muted)
                )
                row.addView(
                    R.id.row,
                    WidgetStyle.cell(
                        ctx = context,
                        mark = if (done) "✓" else "",
                        markColor = if (done) checkColor else primary,
                        fill = if (done) WidgetStyle.habitColor(habit.color, p) else WidgetStyle.argb(p.widgetEmpty),
                        stroke = if (done) null else primary
                    )
                )
                row.setOnClickPendingIntent(
                    R.id.row,
                    WidgetStyle.checkIn(context, habit.id, today)
                )
                rv.addView(R.id.list_container, row)
            }
            return rv
        }
    }
}
