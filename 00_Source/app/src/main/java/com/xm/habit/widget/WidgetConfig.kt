package com.xm.habit.widget

import android.content.Context

/**
 * 小组件配置：把 appWidgetId 映射到习惯 id（用于单习惯 / 热力图 / 时钟组件选择习惯）。
 * 点击组件可循环切换习惯，无需额外配置 Activity。
 */
object WidgetConfig {
    private const val PREFS = "xmhabit_widget_config"
    private const val KEY_PREFIX = "habit_for_"

    fun getHabitId(context: Context, widgetId: Int): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PREFIX + widgetId, null)

    fun setHabitId(context: Context, widgetId: Int, habitId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PREFIX + widgetId, habitId).apply()
    }

    fun clear(context: Context, widgetId: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_PREFIX + widgetId).apply()
    }

    private const val CLOCK_FACE_PREFIX = "clock_face_for_"

    /** 时钟表盘样式 0-5（共 6 种）。 */
    fun getClockFace(context: Context, widgetId: Int): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(CLOCK_FACE_PREFIX + widgetId, 0)

    fun cycleClockFace(context: Context, widgetId: Int): Int {
        val next = (getClockFace(context, widgetId) + 1) % 6
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(CLOCK_FACE_PREFIX + widgetId, next).apply()
        return next
    }

    /** 循环到下一个习惯；返回选中的习惯 id。 */
    fun cycleHabit(context: Context, widgetId: Int, allHabitIds: List<String>): String? {
        if (allHabitIds.isEmpty()) return null
        val current = getHabitId(context, widgetId)
        val next = if (current == null) allHabitIds.first()
        else {
            val idx = allHabitIds.indexOf(current)
            allHabitIds[(idx + 1) % allHabitIds.size]
        }
        setHabitId(context, widgetId, next)
        return next
    }
}
