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
        get() = when (val v = sp.getString("widget_bg", "solid")) {
            // v1.22 alpha 3：材质收成 3 种（纯色 / 磨砂玻璃 / 壁纸玻璃）。
            // 被删掉的 "blur" 与 "solid" 在 WidgetKit 里走的是同一段「染主题色」代码
            // （RemoteViews 拿不到真模糊的壁纸），渲染出来几乎没差别，
            // 摆两个按钮等于让用户选了个寂寞。老用户存过的 blur 一律按纯色处理。
            null, "blur" -> "solid"
            else -> v
        }
        set(value) = sp.edit().putString("widget_bg", value).apply()

    /** 小组件字号：small / normal / large。 */
    var widgetFont: String
        get() = sp.getString("widget_font", "normal") ?: "normal"
        set(value) = sp.edit().putString("widget_font", value).apply()

    /** 小组件行间距：compact / normal / loose。 */
    var widgetSpacing: String
        get() = sp.getString("widget_spacing", "normal") ?: "normal"
        set(value) = sp.edit().putString("widget_spacing", value).apply()

    /**
     * 更新下载源（用户主动选择，切换只影响下一次下载）：
     * github = GitHub 直链（应用内下载） / mirror = gh-proxy 镜像（应用内下载） /
     * browser = 浏览器拉取（跳系统浏览器，App 不接管进度）。
     */
    var updateSource: String
        get() = sp.getString("update_source", "github") ?: "github"
        set(value) = sp.edit().putString("update_source", value).apply()

    /**
     * 开发者通道**密码已验证过**（持久化，一次即可，之后不再询问）。
     *
     * 它只回答「这个人知道密码」，**不代表正在接收 alpha**——收不收看 [devChannel] 那个开关。
     * 分成两个字段是必要的：如果拿一个字段兼管两件事，用户把 alpha 开关关掉就等于
     * 撤销验证，下次再想开又得重新输密码。
     *
     * 键名沿用 `dev_alpha_channel`：旧版本只有「已激活」一个状态，读到 true 就是验证过，
     * 这样升级上来的开发者不会被要求重新输入密码。新键 `dev_verified` 优先。
     */
    var devVerified: Boolean
        get() = sp.getBoolean("dev_verified", sp.getBoolean("dev_alpha_channel", false))
        set(value) = sp.edit().putBoolean("dev_verified", value).apply()

    /**
     * 开发者通道开关：`alpha` = 接收 Alpha 自测包（开），`beta` = 只收正式版与 Beta（关）。
     *
     * 只有验证过密码才看得见这个开关，所以它本身就是「是否开启开发者通道」的答案。
     * 未验证时恒为 `beta`，此时 [pickBest] 也不看 alpha，双保险。
     */
    var devChannel: String
        get() = sp.getString("dev_channel", "beta") ?: "beta"
        set(value) = sp.edit().putString("dev_channel", value).apply()

    // ---- 「待安装」包的持久化状态机（无包 → 下载中 → 待安装 → 已安装/失效）----

    /** 已下载并校验通过的版本 tag；空 = 无待安装包。 */
    var pendingTag: String
        get() = sp.getString("pending_tag", "") ?: ""
        set(value) = sp.edit().putString("pending_tag", value).apply()

    /** 待安装包的 SHA-256（下载完成时算好落库；历史版本无 hash 时为空，只验大小）。 */
    var pendingSha: String
        get() = sp.getString("pending_sha", "") ?: ""
        set(value) = sp.edit().putString("pending_sha", value).apply()

    /** 待安装包的期望大小：复核时文件 length 对不上 = 失效。 */
    var pendingSize: Long
        get() = sp.getLong("pending_size", 0L)
        set(value) = sp.edit().putLong("pending_size", value).apply()

    /** 待安装包路径（filesDir/update/）。 */
    var pendingPath: String
        get() = sp.getString("pending_path", "") ?: ""
        set(value) = sp.edit().putString("pending_path", value).apply()

    /** 清空待安装状态（包失效 / 已安装 / 被新版本取代）。 */
    fun clearPending() {
        pendingTag = ""; pendingSha = ""; pendingSize = 0L; pendingPath = ""
    }

    // ---- 「更新公告」缓存：挂在更新管理面板最下面，离线也能看 ----

    /** 公告对应的版本 tag；空 = 还没同步过。 */
    var updateNotesTag: String
        get() = sp.getString("update_notes_tag", "") ?: ""
        set(value) = sp.edit().putString("update_notes_tag", value).apply()

    /** 最新 Release 的公告正文（原始 body，展示时用 UpdateChecker.displayNotes 清洗）。 */
    var updateNotes: String
        get() = sp.getString("update_notes", "") ?: ""
        set(value) = sp.edit().putString("update_notes", value).apply()

    /** 保存一次公告（tag + 正文一起写，避免新旧错配）。 */
    fun saveUpdateNotes(tag: String, notes: String) {
        updateNotesTag = tag
        updateNotes = notes
    }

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
        val longKeys = setOf("last_auto_update_check_at", "pending_size")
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
