package com.xm.habit.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("sevengrid_prefs", Context.MODE_PRIVATE)

    var theme: String
        get() = when (val saved = sp.getString("theme", "cream") ?: "cream") {
            // 极光（aurora）已移除。旧版本存量用户仍存着这个值，读的时候归一化到奶油，
            // 否则设置页 selected 判断对所有主题都为 false，一个勾都不显示。
            "aurora" -> "cream"
            else -> saved
        }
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

    /** 启动时自动检查新版本，发现更新弹窗提醒；设置里可关。 */
    var autoCheckUpdate: Boolean
        get() = sp.getBoolean("auto_check_update", true)
        set(value) = sp.edit().putBoolean("auto_check_update", value).apply()

    /** 最近一次弹窗提醒过的版本 tag：防止每次启动重复弹同一个版本。 */
    var notifiedVersion: String
        get() = sp.getString("notified_version", "") ?: ""
        set(value) = sp.edit().putString("notified_version", value).apply()

    /**
     * 上次自动检查更新的时间戳（毫秒）。
     * 自动检查被节流到至少间隔 6 小时：之前每次冷启动都查，
     * 有新版本时一天到晚都在弹提醒/跳安装授权页，用户不堪其扰。
     * 手动「检查更新」不走这个限制。
     */
    var lastAutoUpdateCheckAt: Long
        get() = sp.getLong("last_auto_update_check_at", 0L)
        set(value) = sp.edit().putLong("last_auto_update_check_at", value).apply()

    /** 小组件背景：solid 纯色 / blur 高斯模糊 / frosted 磨砂玻璃（壁纸透出）。 */
    var widgetBg: String
        get() = sp.getString("widget_bg", "solid") ?: "solid"
        set(value) = sp.edit().putString("widget_bg", value).apply()

    /** 小组件字号：small / normal / large。 */
    var widgetFont: String
        get() = sp.getString("widget_font", "normal") ?: "normal"
        set(value) = sp.edit().putString("widget_font", value).apply()

    /** 小组件行间距：compact / normal / loose。 */
    var widgetSpacing: String
        get() = sp.getString("widget_spacing", "normal") ?: "normal"
        set(value) = sp.edit().putString("widget_spacing", value).apply()

    fun all(): Map<String, String> = sp.all.mapValues { it.value.toString() }

    /**
     * 从备份恢复偏好。
     *
     * ⚠️ 不能一律 putString：`all()` 已经把 Int/Boolean 转成了字符串，
     * 如果这里再全部按 String 写回，后续 `getInt("appAlias")` / `getBoolean(...)` 会抛
     * ClassCastException —— 用户一导入备份，进设置页就崩。
     * 所以必须按已知 key 还原原始类型。
     */
    fun applyAll(values: Map<String, String>) {
        val intKeys = setOf("appAlias")
        val boolKeys = setOf(
            "onboarding_done", "reminders_enabled", "widget_show_count", "focus_pin_enabled",
            "auto_check_update"
        )
        // Long 与 Int 同理：all() 导出时已转字符串，按 String 写回会让 getLong 抛 ClassCastException
        val longKeys = setOf("last_auto_update_check_at")
        val editor = sp.edit().clear()
        values.forEach { (k, v) ->
            when (k) {
                in intKeys -> editor.putInt(k, v.toIntOrNull() ?: 0)
                in boolKeys -> editor.putBoolean(k, v.toBooleanStrictOrNull() ?: false)
                in longKeys -> editor.putLong(k, v.toLongOrNull() ?: 0L)
                else -> editor.putString(k, v)
            }
        }
        editor.apply()
    }
}
