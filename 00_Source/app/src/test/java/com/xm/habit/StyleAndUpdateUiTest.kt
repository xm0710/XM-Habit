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
    fun `home screen uses reference style`() {
        val home = src("ui/HomeScreen.kt")
        assertTrue("顶部圆点", home.contains("repeat(7)") && home.contains("size(9.dp)"))
        assertTrue("周网格卡片", home.contains("RoundedCornerShape(16.dp)"))
        assertTrue("本周进度 0/5", home.contains("doneDays/") && home.contains("weeklyGoal"))
        assertTrue("圆角格子", home.contains("RoundedCornerShape(10.dp)"))
        assertTrue("参考图复盘入口", home.contains("review_week_hint"))
    }

    @Test
    fun `today screen uses reference style`() {
        val today = src("ui/TodayScreen.kt")
        assertTrue("顶部圆点", today.contains("repeat(7)"))
        assertTrue("卡片包裹", today.contains("RoundedCornerShape(16.dp)"))
        assertTrue("右侧圆角空心方块", today.contains("border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))"))
        assertTrue("进度显示", today.contains("dailyTarget"))
    }

    @Test
    fun `settings uses grouped cards`() {
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("分组卡片", settings.contains("val groups = listOf("))
        assertTrue("行分隔线", settings.contains("height(1.dp)"))
        assertTrue("左侧图标", settings.contains("val icons = mapOf("))
        assertTrue("右侧箭头", settings.contains("Text(\"›\""))
    }

    @Test
    fun `theme switching has visible feedback`() {
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("订阅version触发重组", settings.contains("val version by repo.version.collectAsState()"))
        assertTrue("选中高亮背景", settings.contains("primary.copy(alpha = 0.12f)"))
        assertTrue("选中边框", settings.contains("border(2.dp, MaterialTheme.colorScheme.primary"))
        assertTrue("选中勾", settings.contains("Text(\"✓\", color = MaterialTheme.colorScheme.primary"))
        assertTrue("生效提示", res("values/strings.xml").contains("theme_applied_hint"))
    }

    @Test
    fun `update feature is wired`() {
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertTrue("网络权限", manifest.contains("android.permission.INTERNET"))
        assertTrue("更新源配置", src("data/Prefs.kt").contains("updateRepo"))
        assertTrue("检查逻辑", src("domain/UpdateChecker.kt").contains("parseRelease"))
        assertTrue("下载逻辑", src("util/UpdateDownloader.kt").contains("DownloadManager"))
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
