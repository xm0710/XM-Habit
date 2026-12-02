package com.xm.habit.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("sevengrid_prefs", Context.MODE_PRIVATE)

    var theme: String
        get() = sp.getString("theme", "aurora") ?: "aurora"
        set(value) = sp.edit().putString("theme", value).apply()

    /** 周起始日固定周一（PRD 定稿）。保留键位兼容旧备份，但读取恒为周一。 */
    val weekStart: Int
        get() = 1

    /** 默认简体中文（PRD 定稿）；system/en/de 可选。 */
    var language: String
        get() = sp.getString("language", "zh") ?: "zh"
        set(value) = sp.edit().putString("language", value).apply()

    /** 自定义应用内显示名称（留空则用默认 app_name）。桌面图标名只能从预置别名里选。 */
    var appDisplayName: String
        get() = sp.getString("app_display_name", "") ?: ""
        set(value) = sp.edit().putString("app_display_name", value.trim()).apply()

    /** 桌面显示名对应的别名序号（见 AppAlias.ENTRIES）。 */
    var appAlias: Int
        get() = sp.getInt("appAlias", 0)
        set(value) = sp.edit().putInt("appAlias", value).apply()

    /** 线上更新源：GitHub 仓库 owner/name，为空则不检查。 */
    var updateRepo: String
        get() = sp.getString("update_repo", "") ?: ""
        set(value) = sp.edit().putString("update_repo", value.trim()).apply()

    var startTab: String
        get() = sp.getString("start_tab", "week") ?: "week"
        set(value) = sp.edit().putString("start_tab", value).apply()

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding_done", false)
        set(value) = sp.edit().putBoolean("onboarding_done", value).apply()

    var remindersEnabled: Boolean
        get() = sp.getBoolean("reminders_enabled", false)
        set(value) = sp.edit().putBoolean("reminders_enabled", value).apply()

    var quietStart: String
        get() = sp.getString("quiet_start", "22:00") ?: "22:00"
        set(value) = sp.edit().putString("quiet_start", value).apply()

    var quietEnd: String
        get() = sp.getString("quiet_end", "07:00") ?: "07:00"
        set(value) = sp.edit().putString("quiet_end", value).apply()

    var showCountOnWidget: Boolean
        get() = sp.getBoolean("widget_show_count", true)
        set(value) = sp.edit().putBoolean("widget_show_count", value).apply()

    /** 是否把上周复盘里"下周聚焦"的习惯在 Today 页置顶。 */
    var focusPinEnabled: Boolean
        get() = sp.getBoolean("focus_pin_enabled", true)
        set(value) = sp.edit().putBoolean("focus_pin_enabled", value).apply()

    var widgetThemeMode: String
        get() = sp.getString("widget_theme_mode", "system") ?: "system"
        set(value) = sp.edit().putString("widget_theme_mode", value).apply()

    fun all(): Map<String, String> = sp.all.mapValues { it.value.toString() }

    fun applyAll(values: Map<String, String>) {
        val editor = sp.edit()
        values.forEach { (k, v) -> editor.putString(k, v) }
        editor.apply()
    }
}
