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
        // 任何一环抛异常，桌面都会显示系统级的「加载小组件时出现问题」。统一兜底成一段文字。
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
        /** 习惯数量上限：列表可滚动，放宽到 8 行 */
        private const val MAX_HABITS = 8

        fun build(context: Context, repo: Repository): RemoteViews {
            val p = WidgetStyle.currentPalette(repo)
            val rv = RemoteViews(context.packageName, R.layout.widget_week)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))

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

            // —— 顶栏：整条点击进入 App（打卡仍由下方格子各自负责） ——
            rv.setTextViewText(R.id.title, context.getString(R.string.tab_week))
            rv.setTextColor(R.id.title, textColor)
            rv.setTextViewText(R.id.range, rangeText(dates.first(), dates.last()))
            rv.setTextColor(R.id.range, muted)
            rv.setOnClickPendingIntent(R.id.top_bar, WidgetStyle.openApp(context))

            // —— 固定表头：与格子同宽的星期标签 ——
            rv.removeAllViews(R.id.head_row)
            val header = WidgetStyle.rowAnchor(context, "", 10f, muted)
            dates.forEachIndexed { i, d ->
                val isToday = d.toString() == today
                header.addView(
                    R.id.row,
                    WidgetStyle.dayLabel(
                        context,
                        labels.getOrElse(i) { "" }.take(2),
                        if (isToday) primary else muted
                    )
                )
            }
            header.addView(R.id.row, WidgetStyle.spacer(context))
            rv.addView(R.id.head_row, header)

            // —— 习惯列表（可上下滚动） ——
            rv.removeAllViews(R.id.list_container)
            if (habits.isEmpty()) {
                rv.addView(
                    R.id.list_container,
                    WidgetStyle.text(context, context.getString(R.string.widget_add_habit_hint), 12f, muted)
                )
                return rv
            }

            habits.forEach { habit ->
                val row = WidgetStyle.rowAnchor(
                    context,
                    (habit.icon ?: "") + habit.name,
                    12f,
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
                rv.addView(R.id.list_container, row)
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
