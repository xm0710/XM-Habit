package com.xm.habit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 应用内更新 + 小组件外观自定义守卫。
 *
 * 背景：更新此前靠系统 DownloadManager 甩到公共下载目录，用户要自己去翻文件安装；
 * 小组件的背景/字号/间距完全写死在 XML 里。本轮两条链路同时改造，用静态断言锁住：
 * - 更新必须「应用内闭环」：下载 → PackageInstaller 安装；
 *   应用内两条源（直链/镜像）都扛不住时，才降级到浏览器拉取/选包安装（弱网存续传）。
 * - 外观四模式必须真的存在、真的被 shell 应用，防止做成摆设；
 *   玻璃模式（壁纸烘焙）的折射/色散/圆角裁剪是逐像素操作，靠静态断言锁住关键步骤。
 */
class InAppUpdateAndWidgetStyleTest {

    private val moduleRoot: File
        get() {
            var dir: File = File(System.getProperty("user.dir") ?: ".")
            for (i in 0 until 4) {
                if (File(dir, "build.gradle.kts").exists() && File(dir, "src/main").exists()) return dir
                dir = dir.parentFile ?: break
            }
            return dir
        }

    private fun src(path: String) = File(moduleRoot, "src/main/java/com/xm/habit/$path").readText()
    private fun res(path: String) = File(moduleRoot, "src/main/res/$path").readText()

    // ---------- 应用内更新 ----------

    @Test
    fun `update downloads in-app with progress and installs via package installer`() {
        val dl = src("util/UpdateDownloader.kt")
        assertTrue("进度用进程级 StateFlow（退出页面不丢）", dl.contains("MutableStateFlow<DownloadState>"))
        assertTrue("下载跑在进程级协程作用域", dl.contains("SupervisorJob() + Dispatchers.IO"))
        assertTrue("流式下载带进度", dl.contains("DownloadState.Progress"))
        assertTrue("落盘到应用私有目录", dl.contains("filesDir"))
        assertTrue("PackageInstaller 应用内安装", dl.contains("SessionParams"))
        assertTrue("未知应用授权检查", dl.contains("canRequestPackageInstalls"))
        assertFalse("不再用 DownloadManager 甩下载链接", dl.contains("DownloadManager"))
        val panel = src("ui/SettingsScreen.kt")
        assertTrue("更新页有进度条", panel.contains("LinearProgressIndicator"))
        assertTrue("更新页显示更新内容预告", panel.contains("update_preview_title"))
        // 图1样式：下载中行带实时速度与取消按钮
        assertTrue("下载速度格式化", panel.contains("formatSpeed"))
        assertTrue("下载可取消", panel.contains("UpdateDownloader.cancel()"))
        assertTrue("App 本体条目行", panel.contains("update_app_body"))
        assertTrue("进度状态带速度字段", src("util/UpdateDownloader.kt").contains("speedBps"))
    }

    @Test
    fun `auto check update can be turned off and dedupes prompts`() {
        val prefs = src("data/Prefs.kt")
        assertTrue("自动检测开关（默认开）", prefs.contains("auto_check_update\""))
        assertTrue("默认值为 true", Regex("getBoolean\\(\"auto_check_update\", true\\)").find(prefs) != null)
        // 备份还原时 Boolean 必须按原类型写回，否则一导入就 ClassCastException（审查报告 S1 回归防线）
        assertTrue("applyAll 还原 Boolean 类型", prefs.contains("\"auto_check_update\""))
        assertTrue("记录已提醒版本防重复弹窗", prefs.contains("notifiedVersion"))
        val main = src("ui/MainActivity.kt")
        assertTrue("启动时后台检查", main.contains("prefs.autoCheckUpdate"))
        assertTrue("弹窗带忽略按钮", main.contains("update_later"))
        assertTrue("弹窗带更新说明预览", main.contains("update_new_version_title"))
        // 自动检查节流：不能每次冷启动都查，一天到晚弹提醒/跳安装授权（用户 2026-12-02 反馈）
        assertTrue("自动检查节流时间戳", prefs.contains("lastAutoUpdateCheckAt"))
        assertTrue("MainActivity 读节流时间戳", main.contains("prefs.lastAutoUpdateCheckAt"))
        assertTrue("节流间隔常量存在", main.contains("AUTO_UPDATE_CHECK_INTERVAL_MS"))
        // 镜像备选：直链失败/停滞自动换 gh-proxy（用户实测直链龟速）
        val downloader = src("util/UpdateDownloader.kt")
        assertTrue("镜像前缀常量", downloader.contains("gh-proxy.com"))
        assertTrue("本地包复用（下载前查已有安装包）", downloader.contains("headContentLength") && downloader.contains("update_reuse_toast"))
        // 小退不打断 + 后台分流：前台直接装、后台发通知回前台补提示
        assertTrue("前后台分流 install/notify", downloader.contains("tryInstallOrNotify") && downloader.contains("notifyReady"))
        assertTrue("回前台补提示标记", downloader.contains("readyPromptPending"))
        assertTrue("AppRoot 恢复时补提示", main.contains("readyPromptPending"))
        assertTrue("通知渠道创建", downloader.contains("CHANNEL_UPDATE"))
        // Application 类注册（前台跟踪的载体）
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertTrue("Application 类已注册", manifest.contains("android:name=\".XMHabitApp\""))
        assertTrue("XMHabitApp 存在", File(moduleRoot, "src/main/java/com/xm/habit/XMHabitApp.kt").exists())
    }

    @Test
    fun `download failure offers mirror retry browser pull and local picker`() {
        val dl = src("util/UpdateDownloader.kt")
        assertTrue("失败态带回版本信息（UI 重试需要）", dl.contains("data class Failed(val message: String, val release"))
        assertTrue("镜像可优先重试", dl.contains("preferMirror"))
        assertTrue("浏览器拉取入口", dl.contains("ACTION_VIEW") && dl.contains("openInBrowser"))
        assertTrue("SAF 选包安装（零权限全版本）", dl.contains("installFromPickedUri") && dl.contains("openInputStream"))
        val panel = src("ui/SettingsScreen.kt")
        assertTrue("失败后有换镜像重试", panel.contains("update_retry_mirror"))
        assertTrue("失败后有浏览器拉取", panel.contains("update_browser_pull"))
        assertTrue("失败后有选包安装", panel.contains("update_pick_apk"))
        assertTrue("SAF 文件选择器", panel.contains("ActivityResultContracts.OpenDocument"))
        val main = src("ui/MainActivity.kt")
        assertTrue("自动弹窗失败态也有两条出路", main.contains("update_retry_mirror") && main.contains("update_browser_pull"))
        val strings = res("values/strings.xml")
        listOf(
            "update_retry_mirror", "update_browser_pull", "update_pick_apk",
            "update_pick_read_failed", "update_browser_hint", "update_browser_fallback"
        ).forEach { key ->
            assertTrue("缺字符串 $key", strings.contains("\"$key\""))
        }
    }

    @Test
    fun `settings sub pages hide the bottom bar`() {
        val main = src("ui/MainActivity.kt")
        assertTrue("底栏条件渲染（二级页收起）", main.contains("if (!settingsSubOpen)"))
        assertTrue("AppRoot 接收二级页状态", main.contains("onSubPageChange"))
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("SettingsScreen 上报二级页开关", settings.contains("onSubPageChange(sub != null)"))
        assertTrue("rememberSaveable 保重建状态", main.contains("var settingsSubOpen by rememberSaveable"))
    }

    // ---------- 小组件外观 ----------

    @Test
    fun `widget skin carries user style prefs`() {
        val prefs = src("data/Prefs.kt")
        listOf("widget_bg", "widget_font", "widget_spacing").forEach { key ->
            assertTrue("缺外观偏好 $key", prefs.contains("\"$key\""))
        }
        val skin = src("widget/WidgetSkin.kt")
        assertTrue("皮肤带背景模式", skin.contains("val bgMode: String"))
        assertTrue("皮肤带字号缩放", skin.contains("val fontScale: Float"))
        assertTrue("皮肤带行间距", skin.contains("val spacingScale: Float"))
        val kit = src("widget/WidgetKit.kt")
        assertTrue("skin() 从偏好读取外观", kit.contains("repo.prefs.widgetBg"))
        // frosted 走独立 ImageView（card_frosted，不染色隔离 colorFilter），blur 仍走染色层
        assertTrue("frosted 独立层隔离", kit.contains("R.id.card_frosted"))
        assertTrue("blur 仍由染色层承载", kit.contains("R.drawable.widget_card_blur"))
        val weekLayout = File(moduleRoot, "src/main/res/layout/widget_week.xml").readText()
        assertTrue("布局含磨砂专用层", weekLayout.contains("@+id/card_frosted") && weekLayout.contains("@drawable/widget_card_frosted"))
    }

    @Test
    fun `three background drawables exist and frosted is translucent`() {
        assertTrue("纯色底", File(moduleRoot, "src/main/res/drawable/widget_card_fill.xml").exists())
        val frosted = File(moduleRoot, "src/main/res/drawable/widget_card_frosted.xml")
        assertTrue("磨砂玻璃 drawable 存在", frosted.exists())
        val frostedText = frosted.readText()
        // v2 真实素材配方：光斑 + 白蒙版 + 喷砂粗颗粒 + 细噪双层 + 高光描边
        // （v1 手搓均匀噪点被用户否了——"像高斯模糊，只是单纯透明"）
        assertTrue("磨砂含白蒙版(60%)", frostedText.contains("#99FFFFFF"))
        assertTrue("磨砂含喷砂粗颗粒层", frostedText.contains("widget_frost_grain"))
        assertTrue("磨砂含细噪层", frostedText.contains("widget_noise"))
        assertTrue("磨砂含高光描边", frostedText.contains("#40FFFFFF"))
        assertTrue("喷砂纹理 PNG 资源存在", File(moduleRoot, "src/main/res/drawable-nodpi/widget_frost_grain.png").exists())
        assertTrue("细噪 PNG 资源存在", File(moduleRoot, "src/main/res/drawable-nodpi/widget_noise.png").exists())
        val blur = File(moduleRoot, "src/main/res/drawable/widget_card_blur.xml")
        assertTrue("高斯模糊 drawable 存在", blur.exists())
        assertTrue("模糊层是径向渐变光斑", blur.readText().contains("android:type=\"radial\""))
    }

    @Test
    fun `widget settings page exposes appearance choices`() {
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("背景三选一", settings.contains("widget_bg_solid"))
        assertTrue("字号三选一", settings.contains("widget_font_size"))
        assertTrue("行间距三选一", settings.contains("spacing_loose"))
        assertTrue("保存后刷新组件", settings.contains("widget_appearance_hint"))
        val strings = res("values/strings.xml")
        listOf(
            "widget_appearance", "widget_bg_frosted", "widget_bg_blur", "widget_bg_solid", "widget_bg_glass",
            "font_large", "spacing_loose", "auto_check_update", "update_downloading",
            "update_done_installed"
        ).forEach { key -> assertTrue("缺字符串 $key", strings.contains("name=\"$key\"")) }
    }

    // ---------- 玻璃背景 + 布料溢出 + 点点尺寸（v1.20.0） ----------

    @Test
    fun `glass backdrop bakes wallpaper with rounded clip and sized dots`() {
        val gb = src("widget/GlassBackdrop.kt")
        assertTrue("读壁纸", gb.contains("WallpaperManager") && gb.contains("getWallpaperId"))
        assertTrue("StackBlur 预模糊", gb.contains("stackBlur"))
        assertTrue("白蒙层 16%", gb.contains("MASK = 0.16f"))
        assertTrue("边缘折射", gb.contains("REFRACT"))
        assertTrue("RGB 色散（红外蓝内）", gb.contains("DISPERSION"))
        assertTrue("圆角 alpha 烘焙进位图", gb.contains("DST_IN"))
        assertTrue("缓存键含壁纸 id 与尺寸（换壁纸/改尺寸自动重烘焙）", gb.contains("w\${wallId}"))
        assertTrue("烘焙尺寸封顶防 Binder 超限", gb.contains("MAX_W"))
        assertTrue("失败返回 null 由 shell 降级", gb.contains("getOrNull"))
        val kit = src("widget/WidgetKit.kt")
        assertTrue("shell 支持 glass 模式", kit.contains("\"glass\""))
        assertTrue("玻璃失败降级磨砂", kit.contains("paintFrosted"))
        assertTrue("玻璃白边描边", kit.contains("GLASS_RIM"))
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("设置页有 glass 选项", settings.contains("\"glass\" to stringResource(R.string.widget_bg_glass)"))

        // 布料溢出根治：card_frosted 的 bitmap 平铺层不被 layer-list 圆角裁剪，
        // 换成带 outline 裁剪的 ClipImageView
        val clip = src("widget/ClipImageView.kt")
        assertTrue("RemoteView 注解（桌面进程可反射创建）", clip.contains("@RemoteViews.RemoteView"))
        assertTrue("outline 圆角裁剪", clip.contains("clipToOutline") && clip.contains("setRoundRect"))
        listOf("widget_week", "widget_today", "widget_habit", "widget_heatmap", "widget_clock").forEach { name ->
            val layout = File(moduleRoot, "src/main/res/layout/$name.xml").readText()
            assertTrue("$name 的 card_frosted 用 ClipImageView", layout.contains("com.xm.habit.widget.ClipImageView"))
        }

        // 星期点点尺寸分级：过去中号 / 当天大号 / 未来小号，变色逻辑不变
        assertTrue(
            "paintDots 支持 todayIndex",
            kit.contains("fun paintDots(rv: RemoteViews, done: BooleanArray, skin: WidgetSkin, todayIndex: Int")
        )
        assertTrue("运行时改点点尺寸（API 31+）", kit.contains("setViewLayoutWidth"))
        val week = src("widget/WeekWidgetProvider.kt")
        assertTrue("周组件传入今天位置", week.contains("paintDots(rv, dots, skin, todayIdx)"))
        val strings = res("values/strings.xml")
        listOf("widget_bg_glass", "widget_glass_hint").forEach { key ->
            assertTrue("缺字符串 $key", strings.contains("name=\"$key\""))
        }
    }

    @Test
    fun `row gap is wired into providers and week list divider`() {
        val week = src("widget/WeekWidgetProvider.kt")
        assertTrue("本周组件用 ListView 行间距", week.contains("setDividerHeight"))
        val today = src("widget/TodayWidgetProvider.kt")
        assertTrue("今日组件行间插空隙", today.contains("rowGap"))
        val clock = src("widget/ClockWidgetProvider.kt")
        assertTrue("时钟组件行间插空隙", clock.contains("rowGap"))
        val kit = src("widget/WidgetKit.kt")
        assertTrue("字号缩放经运行时字号应用", kit.contains("setTextViewTextSize"))
    }
}
