package com.xm.habit

import org.junit.Assert.assertEquals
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
    fun `update downloads in-app with progress and installs via system installer`() {
        val dl = src("util/UpdateDownloader.kt")
        assertTrue("进度用进程级 StateFlow（退出页面不丢）", dl.contains("MutableStateFlow<DownloadState>"))
        assertTrue("下载跑在进程级协程作用域", dl.contains("SupervisorJob() + Dispatchers.IO"))
        assertTrue("流式下载带进度", dl.contains("DownloadState.Progress"))
        assertTrue("落盘到应用私有目录", dl.contains("filesDir"))
        // 安装走 FileProvider + 系统包安装器（ACTION_VIEW）：PackageInstaller Session
        // API 在部分 OEM（VIVO 等）上「无法拉起安装」，ACTION_VIEW 全 ROM 都认
        assertTrue("FileProvider 安装", dl.contains("FileProvider.getUriForFile"))
        assertTrue("系统包安装器 MIME", dl.contains("application/vnd.android.package-archive"))
        assertTrue("未知应用授权检查", dl.contains("canRequestPackageInstalls"))
        assertFalse("不再用 DownloadManager 甩下载链接", dl.contains("DownloadManager"))
        assertFalse("不再用 PackageInstaller Session", dl.contains("SessionParams"))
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
        val dialog = src("ui/UpdatePromptDialog.kt")
        assertTrue("弹窗带关闭按钮", dialog.contains("update_later"))
        assertTrue("弹窗带更新说明预览", dialog.contains("UpdateChecker.dialogNotes"))
        // 自动检查节流：不能每次冷启动都查，一天到晚弹提醒/跳安装授权（用户 2026-12-02 反馈）
        assertTrue("自动检查节流时间戳", prefs.contains("lastAutoUpdateCheckAt"))
        assertTrue("MainActivity 读节流时间戳", main.contains("prefs.lastAutoUpdateCheckAt"))
        assertTrue("节流间隔常量存在", main.contains("AUTO_UPDATE_CHECK_INTERVAL_MS"))
        // 下载源三选一（用户主动选，切换只影响下一次）
        val downloader = src("util/UpdateDownloader.kt")
        assertTrue("镜像前缀常量", downloader.contains("gh-proxy.com"))
        assertTrue("源参数分流（browser 跳浏览器）", downloader.contains("source == \"browser\""))
        // 待安装状态持久化：无包 → 下载中 → 待安装 → 已安装/失效
        assertTrue("待安装态落库", downloader.contains("pendingTag = release.tagName") && downloader.contains("pendingPath = out.absolutePath"))
        assertTrue("进面板复核待安装", downloader.contains("fun refreshPending"))
        assertTrue("失效不拉安装器", downloader.contains("update_invalid"))
        val prefsSrc = src("data/Prefs.kt")
        assertTrue("源选择持久化", prefsSrc.contains("update_source"))
        assertTrue("pending 持久化字段", prefsSrc.contains("pending_tag") && prefsSrc.contains("pending_size"))
        // 后台下载完成 Toast 看不见：保留一条轻量通知兑底
        assertTrue("后台完成发通知兑底", downloader.contains("notifyReady"))
        assertTrue("通知渠道创建", downloader.contains("CHANNEL_UPDATE"))
        // Application 类注册（前台跟踪的载体）
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertTrue("Application 类已注册", manifest.contains("android:name=\".XMHabitApp\""))
        assertTrue("XMHabitApp 存在", File(moduleRoot, "src/main/java/com/xm/habit/XMHabitApp.kt").exists())
    }

    @Test
    fun `download failure falls back with retry and local picker`() {
        val dl = src("util/UpdateDownloader.kt")
        // 新规格：失败只回退状态 + Toast，不自动换源；App 不做自己的确认框
        assertTrue("失败态只带消息", dl.contains("data class Failed(val message: String)"))
        assertFalse("不再自动换源", dl.contains("preferMirror"))
        assertTrue("失败 Toast 提示检查网络或源", dl.contains("update_toast_failed"))
        assertTrue("开始下载 Toast", dl.contains("update_toast_started"))
        assertTrue("浏览器拉取入口", dl.contains("ACTION_VIEW") && dl.contains("openInBrowser"))
        assertTrue("SAF 选包走校验链路", dl.contains("installFromPickedUri") && dl.contains("openInputStream"))
        assertTrue("大小+SHA-256 校验", dl.contains("sha256("))
        val panel = src("ui/SettingsScreen.kt")
        assertTrue("失败后保留重试入口", panel.contains("R.string.update_retry"))
        assertTrue("失败后有选包安装", panel.contains("update_pick_apk"))
        assertTrue("SAF 文件选择器", panel.contains("ActivityResultContracts.OpenDocument"))
        assertTrue("源三选一", panel.contains("update_src_github") && panel.contains("update_src_mirror") && panel.contains("update_src_browser"))
        val dialog = src("ui/UpdatePromptDialog.kt")
        assertTrue("弹窗只引路不代劳", dialog.contains("onGoManager"))
        assertFalse("弹窗不再代为下载", dialog.contains("UpdateDownloader.download"))
        assertFalse("不再有 App 自己的权限解释弹窗", dialog.contains("update_perm_title"))
        val strings = res("values/strings.xml")
        listOf(
            "update_toast_started", "update_toast_failed", "update_toast_ready", "update_toast_browser",
            "update_pick_apk", "update_pick_read_failed", "update_invalid",
            "update_src_github", "update_src_mirror", "update_src_browser", "update_source_hint"
        ).forEach { key ->
            assertTrue("缺字符串 $key", strings.contains("name=\"$key\""))
        }
    }

    @Test
    fun `update announcement pinned to bottom of manager shows release notes`() {
        // 更新公告：挂在更新管理最下面，文本默认按 Release 正文来（用户规格）
        val checker = src("domain/UpdateChecker.kt")
        assertTrue("公告清洗去 SHA-256 行", checker.contains("fun displayNotes"))
        val prefs = src("data/Prefs.kt")
        assertTrue("公告缓存落库", prefs.contains("update_notes_tag") && prefs.contains("update_notes"))
        assertTrue("tag 与正文一起写", prefs.contains("fun saveUpdateNotes"))
        val dl = src("util/UpdateDownloader.kt")
        assertTrue("检查时同步公告缓存", dl.contains("prefs.saveUpdateNotes"))
        val panel = src("ui/SettingsScreen.kt")
        assertTrue("公告区块存在", panel.contains("R.string.update_announcement_title"))
        // 「最下面」：公告区必须排在面板收尾说明之后
        val noteIdx = panel.indexOf("update_install_note")
        val annIdx = panel.indexOf("update_announcement_title")
        assertTrue("公告区位于安装说明之后", noteIdx in 0 until annIdx)
        // 进面板静默刷新缓存 + 手动检查结果优先展示
        assertTrue("静默刷新后原地更新", panel.contains("announcement = r.tagName to r.notes"))
        assertTrue("本次检查结果优先", panel.contains("found?.tagName ?: announcement.first"))
        val main = src("ui/MainActivity.kt")
        assertTrue("启动自动检查也落公告缓存", main.contains("localTag = versionName"))
        val strings = res("values/strings.xml")
        listOf("update_announcement_title", "update_announcement_tag", "update_announcement_empty")
            .forEach { key -> assertTrue("缺字符串 $key", strings.contains("name=\"$key\"")) }
    }

    @Test
    fun `installed or superseded apk files are cleaned up automatically`() {
        val dl = src("util/UpdateDownloader.kt")
        assertTrue("pending 版本不高于已装版本 = 已安装/被超越，自动清理", dl.contains("pendingCode <= localCode"))
        assertTrue("版本比对用 parseVersionCode（tag 与 versionName 同口径）", dl.contains("UpdateChecker.parseVersionCode(prefs.pendingTag)"))
        assertTrue("清扫孤儿安装包（往期版本、SAF 残留）", dl.contains("private fun sweep"))
        assertTrue("清扫安装流程的缓存临时副本", dl.contains("cacheDir, \"install\""))
        assertTrue("失效/损坏的 pending 文件也删掉不留残骸", dl.contains("f.delete()"))
        assertTrue("启动即触发后台清理", src("XMHabitApp.kt").contains("UpdateDownloader.cleanupAsync"))
        // 版本语义回归：同版本 beta 包与已装版本判定为「已安装」
        assertEquals(
            "v1.21-beta2 与已装 1.21 beta 2 同版本",
            com.xm.habit.domain.UpdateChecker.parseVersionCode("1.21 beta 2"),
            com.xm.habit.domain.UpdateChecker.parseVersionCode("v1.21-beta2")
        )
        assertTrue(
            "正式版高于同版本 beta",
            com.xm.habit.domain.UpdateChecker.parseVersionCode("v1.21") >
                com.xm.habit.domain.UpdateChecker.parseVersionCode("v1.21-beta2")
        )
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
            "update_toast_ready"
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
        assertTrue("玻璃失败降级磨砂", kit.contains("paintFrostedFallback"))
        assertTrue("玻璃白边描边", kit.contains("GLASS_RIM"))
        assertTrue("磨砂走烘焙位图", kit.contains("GlassBackdrop.frost"))
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("设置页有 glass 选项", settings.contains("\"glass\" to stringResource(R.string.widget_bg_glass)"))

        // OEM 兼容铁律：v1.20.0 的 ClipImageView 自定义 View 在小米/VIVO 桌面都无法
        // 创建（@RemoteView 注解不保证 OEM 桌面买账，反射失败 = 整组件 InflateException）。
        // 组件布局里禁止一切带包名的标签，圆角统一由烘焙 alpha / shape 裁剪。
        assertTrue("磨砂烘焙含纹理平铺", gb.contains("BitmapShader") && gb.contains("widget_frost_grain"))
        assertTrue("磨砂烘焙含白蒙层", gb.contains("0x99FFFFFF"))
        assertTrue("磨砂烘焙有独立缓存键", gb.contains("frost_"))
        listOf("widget_week", "widget_today", "widget_habit", "widget_heatmap", "widget_clock").forEach { name ->
            val layout = File(moduleRoot, "src/main/res/layout/$name.xml").readText()
            assertFalse(
                "$name 禁止自定义 View（OEM 桌面不支持）",
                Regex("""<[A-Za-z][A-Za-z0-9_]*\.""").find(layout) != null
            )
            assertTrue("$name 的 card_frosted 是系统 ImageView", Regex("""<ImageView\s*\n\s*android:id="@\+id/card_frosted"""").find(layout) != null)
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

    @Test
    fun `alpha2 background download keeps alive and auto installs`() {
        val dl = src("util/UpdateDownloader.kt")
        assertTrue("下载启动前台服务保活", dl.contains("UpdateDownloadService.start(appContext)"))
        assertTrue("下载完成自动拉起安装", dl.contains("val launched = launchInstaller(appContext, out)"))
        assertTrue("拉不起时通知兜底", dl.contains("if (!launched && !appInForeground)"))
        val svc = src("util/UpdateDownloadService.kt")
        assertTrue("服务常驻前台", svc.contains("startForeground(NOTIFY_ID"))
        assertTrue("START_STICKY 拉回", svc.contains("return START_STICKY"))
        assertTrue("进度映射到通知", svc.contains("nm.notify(NOTIFY_ID, buildNotification(state))"))
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertTrue("声明前台服务权限", manifest.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue("声明 dataSync 类型", manifest.contains("android:foregroundServiceType=\"dataSync\""))
    }

    @Test
    fun `update dialog shows announcement first and can be dismissed`() {
        val checker = src("domain/UpdateChecker.kt")
        assertTrue("弹窗公告提取", checker.contains("fun dialogNotes"))
        assertTrue("版本对比被剔除", checker.contains("fun stripVersionDiff"))
        val dialog = src("ui/UpdatePromptDialog.kt")
        assertTrue("顶部 info 图标", dialog.contains("Icons.Filled.Info"))
        assertTrue("版本徽标", dialog.contains("release.tagName"))
        assertTrue("可关闭（点外部）", dialog.contains("onDismissRequest = onDismiss"))
        assertTrue("稍后再说关闭", dialog.contains("R.string.update_later"))
        assertTrue("立即更新跳更新管理", dialog.contains("onGoManager"))
        // 「跳更新管理」必须真的落到二级页，只切 tab 等于让用户自己去翻
        val main = src("ui/MainActivity.kt")
        assertTrue("引路信号置位", main.contains("openUpdateManager = true"))
        assertTrue("消费后复位，不会反复强推", main.contains("onConsumeOpenUpdate = { openUpdateManager = false }"))
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("直达更新管理二级页", settings.contains("sub = SUB_UPDATE"))
        assertTrue("正文高度按屏高自适应", dialog.contains("heightIn(max = notesMaxH)"))
        // 用户特殊交代的公告置顶：head 段就是公告/本版说明，
        // 自动 diff 段被剔除，不能把「相对上一版本改了什么」展示给用户
        val shown = com.xm.habit.domain.UpdateChecker.dialogNotes(
            "# XM-Habit 更新公告\n## 🎉 终于成型\n今天开始坚持。\n---\n" +
                "## 相对 `v1.20` 改了什么\n- 自动生成的提交\n---\nAPK SHA-256: ${"a".repeat(64)}"
        )
        assertTrue("公告置顶", shown.startsWith("## 🎉 终于成型"))
        assertTrue("保留公告正文", shown.contains("今天开始坚持"))
        assertFalse("不显示版本对比", shown.contains("相对") || shown.contains("自动生成的提交"))
        assertFalse("不显示 SHA", shown.contains("SHA-256"))
    }

    @Test
    fun `alpha2 bottom bar slim and full screen slide keeps direction`() {
        val main = src("ui/MainActivity.kt")
        // alpha3 起再瘦一档到 48dp 下限，并彻底删掉指示器小横条（它和文字抢位置）
        assertTrue("底栏不低于 48dp", main.contains("heightIn(min = barMinHeight)"))
        assertTrue("底栏不再按压缩放", !main.substringAfter("private fun XMBottomBar").contains(".pressScale("))
        assertFalse("指示器小横条已删除", main.contains("navIndicatorX"))
        assertTrue("整屏转场关尺寸过渡", main.contains("spec using null"))
        val anim = src("ui/Anim.kt")
        assertTrue("前进从右整屏进入", anim.contains("if (forward) width else -width"))
        assertTrue("后退从左整屏进入", anim.contains("if (forward) -width else width"))
        val home = src("ui/HomeScreen.kt")
        assertTrue("周视图格子不再逐行查库", home.contains("doneDaysByHabit[habit.id] ?: 0"))
        assertFalse("旧 weekDaysDone(repo,...) 已移除", home.contains("weekDaysDone(repo, habit"))
    }

    @Test
    fun `alpha2 announcement renders as markdown`() {
        val md = src("ui/MarkdownText.kt")
        assertTrue("块级解析是纯函数", md.contains("fun parseMarkdown(markdown: String): List<MdBlock>"))
        assertTrue("行内样式解析", md.contains("fun inlineMarkdown(text: String): AnnotatedString"))
        assertTrue("有分隔线块", md.contains("data object Divider"))

        // 纯逻辑部分真的跑一遍，避免只做字符串断言
        val blocks = com.xm.habit.ui.parseMarkdown(
            "# 更新公告\n## 🎉 成型\n- 第一条\n  1. 缩进编号\n> 引用一句\n---\n**粗体**结尾"
        )
        assertEquals("七个块", 7, blocks.size)
        assertTrue("一级标题", blocks[0] is com.xm.habit.ui.MdBlock.Heading)
        assertEquals("标题层级", 1, (blocks[0] as com.xm.habit.ui.MdBlock.Heading).level)
        assertTrue("二级标题", blocks[1] is com.xm.habit.ui.MdBlock.Heading)
        assertEquals("二级层级", 2, (blocks[1] as com.xm.habit.ui.MdBlock.Heading).level)
        assertTrue("无序列表", blocks[2] is com.xm.habit.ui.MdBlock.Bullet)
        assertTrue("有序列表", blocks[3] is com.xm.habit.ui.MdBlock.Ordered)
        assertEquals("有序编号保留", "1.", (blocks[3] as com.xm.habit.ui.MdBlock.Ordered).marker)
        assertTrue("引用", blocks[4] is com.xm.habit.ui.MdBlock.Quote)
        assertTrue("分隔线", blocks[5] is com.xm.habit.ui.MdBlock.Divider)
        assertTrue("正文段落", blocks[6] is com.xm.habit.ui.MdBlock.Paragraph)

        val dialog = src("ui/UpdatePromptDialog.kt")
        assertTrue("弹窗公告走 Markdown", dialog.contains("MarkdownText("))
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("更新面板公告走 Markdown", settings.contains("MarkdownText(announcementBody"))
    }

    @Test
    fun `alpha2 long press habit reorders and persists`() {
        val home = src("ui/HomeScreen.kt")
        assertTrue("长按后识别拖动", home.contains("detectDragGesturesAfterLongPress"))
        assertTrue("行高实测，不写死", home.contains("drag.rowHeight = it.size.height.toFloat()"))
        assertTrue("换位阈值按半行判断", home.contains("(drag.accum / h).roundToInt()"))
        assertTrue("松手写回顺序", home.contains("repo.reorderHabits(ids)"))
        assertTrue("写库前补齐缺席成员", home.contains("(drag.rows + drag.allIds).distinct()"))
        assertTrue("取消则回滚", home.contains("drag.rows = drag.startRows"))
        assertTrue("换位用 key 保住手势", home.contains("key(habit.id)"))
        assertTrue("抓住态有高亮", home.contains("if (dragging) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)"))
        assertTrue("读屏可上移下移", home.contains("CustomAccessibilityAction"))
        assertTrue("读屏文案带习惯名", home.contains("val nameDesc = \"\${habit.name}，\$editDesc\""))

        val strings = res("values/strings.xml")
        assertTrue("排序提示文案", strings.contains("name=\"habit_reorder_hint\""))
        assertTrue("上移文案", strings.contains("name=\"habit_move_up\""))
        assertTrue("下移文案", strings.contains("name=\"habit_move_down\""))

        val repo = src("data/Repository.kt")
        assertTrue("列表按 sort_order 排", repo.contains("\"sort_order, created_at\""))
        assertTrue("排序逐条落库", repo.contains("put(\"sort_order\", index)"))
        assertTrue("排序后通知刷新", repo.contains("fun reorderHabits(ids: List<String>)"))
    }

    // ---------- v1.22 alpha 3 ----------

    @Test
    fun `alpha3 bottom bar slims down and drops the indicator bar`() {
        val main = src("ui/MainActivity.kt")
        assertFalse("小横条指示器已删除", main.contains("navIndicatorX"))
        assertFalse("不再引用指示器宽度", main.contains("indicatorWidth"))
        assertTrue("栏高以 48dp 为下限", main.contains("val barMinHeight = Size.touch"))
        assertTrue("不写死高度，字体放大也不裁切", main.contains("heightIn(min = barMinHeight)"))
        assertTrue("图标收到 18dp", main.contains("Modifier.size(18.dp)"))
        assertTrue("图标槽收到 26dp", main.contains("val slot = 26.dp"))
        assertTrue("热区恒为 48dp", main.contains("heightIn(min = Size.touch)"))
        assertTrue("标签降一档到 labelSmall", main.contains("MaterialTheme.typography.labelSmall"))
        assertTrue(
            "涟漪用主色 10%，不再默认近黑",
            main.contains("MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)")
        )
    }

    @Test
    fun `alpha3 fast tapping cannot invert the slide direction`() {
        val main = src("ui/MainActivity.kt")
        // 方向必须由 AnimatedContent 的真实出入状态现算
        assertTrue(
            "方向取自 initialState/targetState",
            main.contains("tabOrder.indexOf(initialState)") && main.contains("tabOrder.indexOf(targetState)")
        )
        assertFalse("旧的延迟基线已移除", main.contains("var lastTabIndex"))
        assertTrue("连点节流常量", main.contains("TAB_SWITCH_THROTTLE_MS"))
        assertTrue("节流真的生效", main.contains("now - lastTabSwitchAt >= TAB_SWITCH_THROTTLE_MS"))
    }

    @Test
    fun `alpha3 every bar grows with the shared animation`() {
        val anim = src("ui/Anim.kt")
        assertTrue("公用生长函数", anim.contains("fun barGrowProgress(target: Float, index: Int = 0): Float"))
        assertTrue("首次从 0 长起", anim.contains("val effective = if (grown) target.coerceIn(0f, 1f) else 0f"))
        assertTrue("错峰沿用统一口径", anim.contains("staggerDelayMs(index, reduced)"))

        val stats = src("ui/StatsScreen.kt")
        assertTrue("统计页走公用件", stats.contains("= barGrowProgress(target, index)"))
        assertTrue("情绪条有生长", stats.contains("grownProgress(((r.mood ?: 0) / 5f)"))

        val home = src("ui/HomeScreen.kt")
        assertTrue("本周进度条也走生长动画", home.contains("barGrowProgress("))
    }

    @Test
    fun `alpha3 stats and settings have sub page transitions`() {
        val stats = src("ui/StatsScreen.kt")
        assertTrue("统计页包了 AnimatedContent", stats.contains("label = \"statsSub\""))
        assertTrue("用 id 做动画键，不用 Habit 对象", stats.contains("targetState = openedId"))
        assertTrue("详情自右推入", stats.contains("slideInHorizontally(initialOffsetX = { subWidth })"))

        val settings = src("ui/SettingsScreen.kt")
        assertTrue("设置页包了 AnimatedContent", settings.contains("label = \"settingsSub\""))
        assertTrue("列表抽成独立 Composable", settings.contains("private fun SettingsListColumn("))
        assertFalse("旧的 if + return 直接替换已移除", settings.contains("if (sub != null) {\n        val titleRes"))
    }

    @Test
    fun `alpha3 widget materials collapse to three and future dots use gray stroke`() {
        val settings = src("ui/SettingsScreen.kt")
        val bgBlock = settings.substringAfter("widget_bg_style").substringBefore("), bg)")
        assertEquals("材质只剩 3 个按钮", 3, Regex("R.string.widget_bg_").findAll(bgBlock).count())
        assertFalse("高斯模糊按钮已移除", bgBlock.contains("widget_bg_blur"))

        val prefs = src("data/Prefs.kt")
        assertTrue("老 blur 配置归一为纯色", prefs.contains("null, \"blur\" -> \"solid\""))

        val skin = src("widget/WidgetSkin.kt")
        assertTrue("新增未来点描边色", skin.contains("val upcomingDot: Int"))
        assertTrue("灰色 = 中性色混合", skin.contains("upcomingDot = mix(bg, on, 0.55f)"))

        val kit = src("widget/WidgetKit.kt")
        assertTrue("未来日期走灰描边", kit.contains("upcoming -> skin.upcomingDot"))
        assertTrue("未来 = 今天之后", kit.contains("val upcoming = todayIndex >= 0 && i > todayIndex"))
    }

    @Test
    fun `alpha3 long text goes through markdown renderer`() {
        val notes = src("ui/NotesScreen.kt")
        assertTrue("笔记正文走 Markdown", notes.contains("MarkdownText("))

        val settings = src("ui/SettingsScreen.kt")
        assertTrue("关于说明走 Markdown", settings.contains("stringResource(R.string.about_desc)"))
        assertTrue("玻璃说明走 Markdown", settings.contains("stringResource(R.string.widget_glass_hint)"))

        val md = src("ui/MarkdownText.kt")
        assertTrue("可调正文字号", md.contains("bodyStyle: TextStyle"))
        assertTrue("可调正文颜色", md.contains("bodyColor: Color"))

        val strings = res("values/strings.xml")
        assertTrue("玻璃说明改成列表排版", strings.contains("widget_glass_hint\">- **取图**"))
    }

    @Test
    fun `alpha3 developer channel unlocks alpha with password once`() {
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("有开发者区块", settings.contains("private fun DevChannelCard(repo: Repository)"))
        assertTrue("密码为 1222", settings.contains("DEV_CHANNEL_PASSWORD = \"1222\""))
        assertTrue("密码输入用数字密码键盘", settings.contains("KeyboardType.NumberPassword"))
        assertTrue("验证通过即持久化", settings.contains("repo.prefs.devVerified = true"))
        assertTrue("检查更新带通道参数", settings.contains("allowAlpha = dev"))

        val prefs = src("data/Prefs.kt")
        assertTrue("验证状态持久化（仅验证一次）", prefs.contains("var devVerified: Boolean"))

        val dl = src("util/UpdateDownloader.kt")
        assertTrue("下载器支持 alpha 通道", dl.contains("allowAlpha: Boolean = false"))
        assertTrue("通道打开时才让 alpha 合流", dl.contains("UpdateChecker.pickBestAny(json)"))

        val main = src("ui/MainActivity.kt")
        assertTrue("启动自动检查也跟随通道", main.contains("allowAlpha = prefs.devVerified"))
    }

    // ---------- v1.22 beta 2 ----------

    @Test
    fun `beta2 future dots grow and thicken instead of only darkening`() {
        // 前两版都在只调颜色：20%（初版）→ 30%，用户两次反馈「基本看不见」。
        // 根因不是颜色，是 4dp 直径扣掉两侧 1.5dp 描边只剩 1dp 内径 = 一个糊点。
        // 这一版三管齐下：尺寸 4→7dp、描边 1.5→2.5dp（独立 drawable）、灰 30%→55%。
        val skin = src("widget/WidgetSkin.kt")
        assertTrue("未来点浓度提到 55%", skin.contains("upcomingDot = mix(bg, on, 0.55f)"))

        val future = res("drawable/widget_dot_outline_future.xml")
        assertTrue("未来点有专用粗描边", future.contains("android:width=\"2.0dp\""))

        // 「已过去但没打卡」是"错过"的语义，应该低调，不能被连坐加粗
        val plain = res("drawable/widget_dot_outline.xml")
        assertTrue("普通空心点保持细描边", plain.contains("android:width=\"1.5dp\""))
        assertFalse("普通空心点没被加粗", plain.contains("2.5dp"))

        val kit = src("widget/WidgetKit.kt")
        assertTrue("未来日期用粗描边图", kit.contains("upcoming -> R.drawable.widget_dot_outline_future"))
        assertTrue("未来点尺寸提到 7dp", kit.contains("val dp = if (i == todayIndex) 10f else 7f"))
        assertFalse("4dp 的糊点已消失", kit.contains("else -> 4f"))
    }

    // ---------- v1.23 alpha 1 ----------

    @Test
    fun `alpha1 widget head lifts up and sprouts a ghost`() {
        val layout = res("layout/widget_week.xml")
        // 表头整行上移：用 translationY 而不是缩行高 —— 行高一变，和下面格子的对齐就崩了
        assertTrue("表头整行上移 1.5dp", layout.contains("android:translationY=\"-1.5dp\""))

        // v1.23 alpha 2（按用户实景图与指定位置改）：造型是幽灵不是张口吃豆人，
        // 位置从周一格挪到顶栏、7 个进度点的右边，12dp。
        val topBar = layout.substringAfter("android:id=\"@+id/top_bar\"")
            .substringBefore("android:id=\"@+id/head_row\"")
        assertTrue("幽灵挂在顶栏", topBar.contains("android:id=\"@+id/ghost\""))
        assertTrue(
            "幽灵在 7 个点右边",
            topBar.indexOf("@+id/ghost") > topBar.indexOf("@+id/d7")
        )
        assertTrue("幽灵 14dp", Regex("""@\+id/ghost[\s\S]*?layout_width="14dp"""").containsMatchIn(topBar))

        // 周一那格回归普通 TextView：上一版用 FrameLayout 叠幽灵，7 列里只有它换了容器，
        // 用户看到「那一列整列都变小了」。结构重新与 h2..h7 完全同构。
        assertFalse("周一格不再被 FrameLayout 包裹", layout.contains("@+id/head_pacman"))

        val head = layout.substringAfter("android:id=\"@+id/head_row\"")
            .substringBefore("</LinearLayout>")
        assertTrue("7 列仍均分", Regex("android:layout_weight=\"1\"").findAll(head).count() == 7)
        assertTrue("表头字号抬到 10sp（7 个）", Regex("android:textSize=\"10sp\"").findAll(head).count() == 7)

        // 排版收紧：只动内边距，不动任何控件尺寸
        assertTrue("内容区上下留白收到 8dp", layout.contains("android:paddingTop=\"8dp\""))
        assertTrue("顶栏最小高收到 24dp", layout.contains("android:minHeight=\"24dp\""))

        val ghost = res("drawable/widget_pacman.xml")
        assertTrue("幽灵是橙黄", ghost.contains("#FFB852"))
        assertTrue("两只白眼", Regex("#FFFFFFFF").findAll(ghost).count() == 2)
        assertTrue("两只黑瞳", Regex("#FF1F1F1F").findAll(ghost).count() == 2)
        // 用户：眼睛应该朝左边看。左眼白圆心 x=8.6、右眼白 15.3；瞳孔圆心各偏左 0.7（7.9 / 14.6）
        assertTrue("瞳孔朝左", ghost.contains("M6.75,10.0") && ghost.contains("M13.45,10.0"))
        assertTrue("用 vector 而不是位图", ghost.contains("<vector"))

        // 圆点描边从 2.5 退到 2.0（用户：太粗，留点空白）
        val future = res("drawable/widget_dot_outline_future.xml")
        assertTrue("未来点描边 2.0dp", future.contains("android:width=\"2.0dp\""))
    }

    @Test
    fun `alpha1 release notes keep only three sections and hide the hash`() {
        // 公告只保留：版本号 + 更新效果 + 影响范围。自动 diff 段不再追加。
        // moduleRoot 是 00_Source/app，workflow 在仓库根，要上溯两级
        val wf = File(File(moduleRoot, "../.."), ".github/workflows/release-apk.yml").readText()
        assertFalse("不再追加版本对比段", wf.contains("## 相对"))
        assertTrue("SHA 写成单行 HTML 注释", wf.contains("printf '\\n<!-- APK SHA-256: %s -->\\n'"))

        // App 端过滤：行内出现 SHA-256 就整行剔除，所以单行注释连壳一起消失，
        // 不会留下 `<!--` / `-->` 两个残片。这里断言「按行过滤」这个形态没被改成子串替换。
        val checker = src("domain/UpdateChecker.kt")
        assertTrue("按行过滤而非只删影子串", checker.contains(".filterNot { SHA_LINE.containsMatchIn(it) }"))
    }

    @Test
    fun `alpha1 dev channel keeps beta and alpha preferences separate`() {
        val prefs = src("data/Prefs.kt")
        assertTrue("通道开关独立持久化", prefs.contains("var devChannel: String"))
        assertTrue("默认 beta", prefs.contains("sp.getString(\"dev_channel\", \"beta\")"))
        // 验证状态与开关必须分开：合成一个字段的话，关掉 alpha 就等于撤销验证
        assertTrue("验证状态独立持久化", prefs.contains("var devVerified: Boolean"))

        val settings = src("ui/SettingsScreen.kt")
        assertTrue("开关开 = alpha、关 = beta", settings.contains("repo.prefs.devChannel = if (on) \"alpha\" else \"beta\""))
        // 只判「验证过」会让开关关着的人也收到自测包
        assertTrue(
            "手动检查按开关取",
            settings.contains("repo.prefs.devVerified && repo.prefs.devChannel == \"alpha\"")
        )

        val main = src("ui/MainActivity.kt")
        assertTrue("启动检查同样按开关取", main.contains("prefs.devVerified && prefs.devChannel == \"alpha\""))
    }

    // ---------- v1.23 alpha 2 ----------

    @Test
    fun `alpha2 dev channel no longer occupies space with a dropdown`() {
        val settings = src("ui/SettingsScreen.kt")
        // 用户最新要求：验证完之后原位放一个**开关**（决定是否开启开发者通道），
        // 不再用下拉菜单摊两个选项。
        assertFalse("下拉菜单已移除", settings.contains("DropdownMenu(expanded = menuOpen"))
        assertFalse("不再有通道菜单常量", settings.contains("DEV_CHANNELS"))
        assertTrue("原位换成开关", Regex("""Switch\(\s*checked = alphaOn,""").containsMatchIn(settings))
        assertFalse("不再有「关闭 / 取消激活」按钮", settings.contains("R.string.dev_channel_reset"))
        assertFalse("不再摊开「接收版本」单选组", settings.contains("R.string.dev_channel_pick"))
        assertFalse("不再显示「已激活」文案", settings.contains("R.string.dev_channel_active"))
        // 开关只出现在验证通过之后；未验证仍是「激活」按钮
        val switchAt = settings.indexOf("checked = alphaOn")
        val activateAt = settings.indexOf("R.string.dev_channel_activate")
        assertTrue(
            "开关在验证分支内、激活按钮在未验证分支",
            switchAt > settings.indexOf("if (verified) {") && activateAt > switchAt
        )
    }

    // ---------- v1.24 ----------

    @Test
    fun `only alpha needs verification while beta and stable are open to everyone`() {
        // 用户定的策略：正式版 / beta 普通用户都能正常更新，只有 alpha 要验证；
        // 优先级 正式版 > beta > alpha。
        val checker = src("domain/UpdateChecker.kt")
        assertTrue("普通通道同时收正式版与 beta", checker.contains(".filter { alphaSeq(it.tagName) < 0 }"))
        assertTrue("三通道统一排序键", checker.contains("fun channelRank(tag: String): Long"))
        assertTrue(
            "同基线正式版 > beta > alpha 由档位保证",
            checker.contains("isAlpha -> 0") && checker.contains("else -> 99")
        )
        assertTrue("合流挑选", checker.contains("fun pickBestAny("))
        assertTrue("统一的新旧判据", checker.contains("fun isUpdateAvailable("))
        // 旧的「只看 alpha」入口必须消失，否则又是「开了通道收不到转正」的老坑
        assertFalse("不再有 pickBestAlpha", checker.contains("fun pickBestAlpha("))
        assertFalse("不再有 hasAlphaUpdate", checker.contains("fun hasAlphaUpdate("))

        val strings = res("values/strings.xml")
        assertTrue(
            "说明写清谁需要验证",
            strings.contains("dev_channel_desc\">普通用户默认接收 **正式版** 与 **Beta**")
        )
        assertTrue("开启提示写明优先级", strings.contains("dev_channel_on_hint\">已开启：正式版 &gt; Beta &gt; Alpha"))
        assertTrue("关闭提示", strings.contains("dev_channel_off_hint\">已关闭：只接收正式版与 Beta"))
    }
}
