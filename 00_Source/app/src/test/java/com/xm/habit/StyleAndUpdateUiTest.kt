package com.xm.habit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 参考图风格改造 + 主题切换反馈 + 更新功能接线验证。 */
class StyleAndUpdateUiTest {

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

    @Test
    fun `home screen shows explicit week progress instead of dots`() {
        val home = src("ui/HomeScreen.kt")
        assertTrue("显式进度卡", home.contains("WeekProgressCard("))
        assertTrue("达标习惯数文案", home.contains("R.string.week_habits_met"))
        assertTrue("打卡天数与次数文案", home.contains("R.string.week_days_checked"))
        assertTrue("网格用圆角令牌", home.contains("RoundedCornerShape(Radius.sm)"))
        assertTrue("格子按权重撑成正方形", home.contains("aspectRatio(1f)"))
        assertTrue("表头与格子共用权重", home.contains("Modifier.weight(1f)"))
        assertFalse("七天必须一屏装完，不允许横向滚动", home.contains("horizontalScroll"))
        assertTrue("每个习惯本周进度", home.contains("doneDays/") && home.contains("weeklyGoal"))
        assertFalse("隐晦的 7 个圆点已移除", home.contains("repeat(7)"))
        assertFalse("复盘入口已移除", home.contains("review_week_hint"))
    }

    @Test
    fun `today screen shows synced week strip and slide to confirm`() {
        val today = src("ui/TodayScreen.kt")
        assertTrue("日期条与本周页同源", today.contains("WeekUtils.dates(todayDate, WeekUtils.WEEK_START)"))
        assertTrue("日期条组件", today.contains("WeekDayStrip("))
        assertTrue("滑动验证式打卡", today.contains("SlideToConfirm("))
        assertTrue("横向拖动手势", today.contains("detectHorizontalDragGestures"))
        assertTrue("卡片包裹", today.contains("RoundedCornerShape(Radius.lg)"))
        assertFalse("不再写死第 7 个点为今天", today.contains("if (i == 6)"))
    }

    @Test
    fun `settings uses grouped cards`() {
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("分组卡片", settings.contains("val groups = listOf("))
        assertTrue("行分隔线", settings.contains("height(1.dp)"))
        assertTrue("左侧图标", settings.contains("val icons = mapOf("))
        assertTrue("右侧箭头", settings.contains("Icons.Filled.ChevronRight"))
    }

    @Test
    fun `theme switching has visible feedback and applies immediately`() {
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("主题页读取订阅后的主题名", settings.contains("val current = currentThemeName(repo)"))
        assertTrue("选中高亮背景", settings.contains("primary.copy(alpha = 0.12f)"))
        assertTrue("选中边框", settings.contains("border(2.dp, MaterialTheme.colorScheme.primary"))
        assertTrue("选中勾", settings.contains("Text(\"✓\", color = MaterialTheme.colorScheme.primary"))
        assertTrue("生效提示", res("values/strings.xml").contains("theme_applied_hint"))

        // 根因回归：主题包装必须真的读取订阅值，否则改主题不重组、要重启才生效
        val theme = src("ui/Theme.kt")
        assertTrue("主题名订阅版本", theme.contains("fun currentThemeName(repo: Repository)"))
        assertTrue("版本被实际读取", theme.contains("remember(version) { repo.prefs.theme }"))
        assertTrue("XMHabitTheme 使用订阅值", theme.contains("palette(currentThemeName(repo))"))
        assertFalse("不再直接读未订阅的 prefs.theme", theme.contains("palette(prefs.theme)"))
    }

    @Test
    fun `update feature is wired`() {
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertTrue("网络权限", manifest.contains("android.permission.INTERNET"))
        assertTrue("更新源配置", src("data/Prefs.kt").contains("updateRepo"))
        assertTrue("检查逻辑", src("domain/UpdateChecker.kt").contains("parseRelease"))
        // 应用内更新：PackageInstaller 直接装，不再把用户推向浏览器/下载目录
        val downloader = src("util/UpdateDownloader.kt")
        assertTrue("应用内安装走 PackageInstaller", downloader.contains("PackageInstaller"))
        assertTrue("安装前检查未知应用授权", downloader.contains("canRequestPackageInstalls"))
        assertFalse("不得再用系统下载器甩链接", downloader.contains("DownloadManager"))
        assertTrue("清单声明安装权限", manifest.contains("REQUEST_INSTALL_PACKAGES"))
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("设置页入口", settings.contains("SUB_UPDATE"))
        assertTrue("更新面板", settings.contains("UpdatePanel(repo)"))
    }

    @Test
    fun `update strings exist`() {
        val s = res("values/strings.xml")
        assertTrue(s.contains("name=\"check_update\""))
        assertTrue(s.contains("name=\"update_download\""))
        assertTrue(s.contains("name=\"update_install_note\""))
    }

    @Test
    fun `no github token or secret hardcoded`() {
        val files = listOf("domain/UpdateChecker.kt", "util/UpdateDownloader.kt", "ui/SettingsScreen.kt")
        files.forEach { path ->
            val text = src(path)
            assertFalse("不应硬编码 token", text.contains("token ", ignoreCase = true) && text.contains("ghp_"))
        }
    }
}
