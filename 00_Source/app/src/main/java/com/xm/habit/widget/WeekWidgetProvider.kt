package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

/**
 * 周网格组件：左侧习惯名 + 7 个可点击格子 + 右侧「已完成/目标」。
 * 每个格子绑定自己那一格（习惯 × 日期）的打卡动作，点完原地刷新，不打开 App。
 */
class WeekWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = Repository(context)
        ids.forEach { manager.updateAppWidget(it, build(context, repo)) }
    }

    companion object {
        private const val MAX_HABITS = 4

        fun build(context: Context, repo: Repository): RemoteViews {
            val p = WidgetStyle.currentPalette(repo)
            val rv = RemoteViews(context.packageName, R.layout.widget_week)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))
            rv.removeAllViews(R.id.widget_root)

            val start = WeekUtils.weekStart(repo.prefs.weekStart)
            val dates = WeekUtils.dates(LocalDate.now(), start)
            val from = dates.first().toString()
            val to = dates.last().toString()
            val checks = repo.checks(from = from, to = to).associateBy { it.habitId to it.date }
            val skips = repo.skips().map { it.habitId to it.date }.toSet()
            val today = LocalDate.now().toString()
            val habits = repo.habits(false).take(MAX_HABITS)
            val labels = WeekUtils.labels()
            val primary = WidgetStyle.argb(p.primary)
            val muted = WidgetStyle.argb(p.widgetMuted)
            val textColor = WidgetStyle.argb(p.widgetText)

            // —— 顶栏：本周活跃日圆点 + 日期范围 ——
            val activeDays = dates.count { d ->
                habits.any { h -> (checks[h.id to d.toString()]?.count ?: 0) > 0 }
            }
            val dots = (0 until 7).joinToString("") { if (it < activeDays) "●" else "○" }
            val head = RemoteViews(context.packageName, R.layout.widget_head_row)
            head.setTextViewText(R.id.dots, dots)
            head.setTextColor(R.id.dots, primary)
            head.setTextViewTextSize(R.id.dots, TypedValue.COMPLEX_UNIT_SP, 9f)
            head.setTextViewText(R.id.range, rangeText(dates.first(), dates.last()))
            head.setTextColor(R.id.range, muted)
            head.setTextViewTextSize(R.id.range, TypedValue.COMPLEX_UNIT_SP, 10f)
            head.setOnClickPendingIntent(R.id.head, WidgetStyle.openApp(context))
            rv.addView(R.id.widget_root, head)

            // —— 表头：与格子同宽的星期标签 ——
            val header = WidgetStyle.rowAnchor(context, "", 9f, muted)
            dates.forEachIndexed { i, d ->
                val isToday = d.toString() == today
                header.addView(R.id.row, WidgetStyle.dayLabel(
                    context,
                    labels.getOrElse(i) { "" }.take(2),
                    if (isToday) primary else muted
                ))
            }
            header.addView(R.id.row, WidgetStyle.spacer(context))
            rv.addView(R.id.widget_root, header)

            if (habits.isEmpty()) {
                rv.addView(R.id.widget_root, WidgetStyle.text(
                    context, context.getString(R.string.widget_add_habit_hint), 11f, muted
                ))
                return rv
            }

            // —— 习惯行 ——
            habits.forEach { habit ->
                val row = WidgetStyle.rowAnchor(
                    context,
                    (habit.icon ?: "") + habit.name,
                    11f,
                    textColor
                )
                val doneDays = dates.count { d ->
                    val key = habit.id to d.toString()
                    (checks[key]?.count ?: 0) > 0 && key !in skips
                }
                dates.forEach { date ->
                    val key = habit.id to date.toString()
                    val count = checks[key]?.count ?: 0
                    val skipped = key in skips
                    val isToday = date.toString() == today
                    val done = count > 0 && !skipped
                    val label = when {
                        skipped -> "–"
                        done && repo.prefs.showCountOnWidget && habit.dailyTarget > 1 -> count.toString()
                        done -> "✓"
                        else -> ""
                    }
                    val showCount = done && label == count.toString()
                    row.addView(
                        R.id.row,
                        WidgetStyle.cell(
                            ctx = context,
                            mark = if (skipped) "–" else label,
                            markColor = when {
                                skipped -> muted
                                done && showCount -> WidgetStyle.argb(p.widgetCheck)
                                done -> WidgetStyle.argb(p.widgetCheck)
                                isToday -> primary
                                else -> muted
                            },
                            fill = when {
                                skipped -> null
                                done -> WidgetStyle.habitColor(habit.color, p)
                                else -> WidgetStyle.argb(p.widgetEmpty)
                            },
                            stroke = if (!done && isToday) primary else null,
                            click = WidgetStyle.checkIn(context, habit.id, date.toString())
                        )
                    )
                }
                row.addView(R.id.row, WidgetStyle.count(context, "$doneDays/${habit.weeklyGoal}", muted))
                rv.addView(R.id.widget_root, row)
            }
            return rv
        }

        /** 日期范围，紧凑数字格式：11/30 – 12/6 */
        private fun rangeText(first: LocalDate, last: LocalDate): String =
            "${first.monthValue}/${first.dayOfMonth} – ${last.monthValue}/${last.dayOfMonth}"

        // —— 以下两个工具供其余组件复用 ——

        fun textRv(pkg: String, text: String, size: Float, color: Int): RemoteViews =
            RemoteViews(pkg, R.layout.widget_text).apply {
                setTextViewText(R.id.text, text)
                setTextColor(R.id.text, color)
                setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, size)
            }

        fun tint(hex: String, count: Int, target: Int): Int {
            val base = try {
                Color.parseColor(hex)
            } catch (e: Exception) {
                Color.parseColor("#1DC7B7")
            }
            val ratio = (count.toFloat() / maxOf(1, target)).coerceIn(0.25f, 1f)
            return Color.argb((110 + 145 * ratio).toInt(), Color.red(base), Color.green(base), Color.blue(base))
        }
    }
}
