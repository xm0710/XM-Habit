package com.xm.habit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 原版 UI 还原测试：字体资产与配色 token 均来自 SevenGrid 1.5.5 安装包提取。
 */
class OriginalUiTest {

    private val moduleRoot: File
        get() {
            var dir: File = File(System.getProperty("user.dir") ?: ".")
            for (i in 0 until 4) {
                if (File(dir, "build.gradle.kts").exists() && File(dir, "src/main").exists()) return dir
                dir = dir.parentFile ?: break
            }
            return dir
        }

    private fun res(path: String) = File(moduleRoot, "src/main/res/$path").readText()
    private fun src(path: String) = File(moduleRoot, "src/main/java/com/xm/habit/$path").readText()

    @Test
    fun `original fonts are imported`() {
        val fontDir = File(moduleRoot, "src/main/res/font")
        assertTrue("Inter 正文TTF应存在", File(fontDir, "inter_medium.ttf").exists())
        assertTrue("JetBrainsMono 数字TTF应存在", File(fontDir, "jetbrains_mono_regular.ttf").exists())
        assertTrue("Inter 字体约 335KB", File(fontDir, "inter_medium.ttf").length() > 300_000)
        assertTrue("Mono 字体约 113KB", File(fontDir, "jetbrains_mono_regular.ttf").length() > 100_000)
    }

    @Test
    fun `misans chinese fonts are imported`() {
        val fontDir = File(moduleRoot, "src/main/res/font")
        listOf("misans_regular.ttf", "misans_medium.ttf", "misans_demibold.ttf").forEach { name ->
            val f = File(fontDir, name)
            assertTrue("MiSans 字重 $name 应存在", f.exists())
            assertTrue("MiSans 字重 $name 应为子集体积（1.2~2.5MB）", f.length() in 1_200_000..2_500_000)
        }
    }

    @Test
    fun `theme uses original fonts and typography`() {
        val theme = src("ui/Theme.kt")
        // 中文主字体 MiSans（v1.21 起替换 Inter 作正文），Inter 保留为原版设计资产
        assertTrue("MiSans 字体族", theme.contains("R.font.misans_regular"))
        assertTrue("MiSans 三档字重", theme.contains("misans_demibold"))
        assertTrue("Inter 字体族保留", theme.contains("R.font.inter_medium"))
        assertTrue("JetBrainsMono 字体族", theme.contains("R.font.jetbrains_mono_regular"))
        assertTrue("数字等宽样式", theme.contains("digitStyle"))
        assertTrue("全局应用 Typography", theme.contains("typography = AppTypography"))
    }

    @Test
    fun `theme uses original color palette from app config`() {
        val theme = src("ui/Theme.kt")
        // 极光（深墨 + 青绿 #1DC7B7）已按用户要求移除，保留 3 套浅色风格
        assertFalse("极光主色已删除", theme.contains("0xFF1DC7B7"))
        assertFalse("极光底色已删除", theme.contains("0xFF10181D"))
        assertTrue("奶油背景 #FBF4E6", theme.contains("0xFFFBF4E6"))
        assertTrue("自然绿背景 #F3F6F0", theme.contains("0xFFF3F6F0"))
        assertTrue("少女粉背景 #FFF5F8", theme.contains("0xFFFFF5F8"))
    }

    @Test
    fun `config source confirms palette origin`() {
        val config = File(moduleRoot, "../../01_Analysis/app_config_pretty.json").readText()
        assertTrue("原包配置确认暖白背景", config.contains("#FBFAF7"))
        assertTrue("原包配置确认深色背景", config.contains("#0A0F12"))
        assertTrue("原包配置确认青绿主色", config.contains("#1DC7B7"))
        assertTrue("原包配置确认字体", config.contains("Inter-Medium.ttf"))
    }

    @Test
    fun `three themes remain and no pro restriction`() {
        val theme = src("ui/Theme.kt")
        val paletteBlock = theme.substringAfter("val PALETTES = listOf(").substringBefore("\nfun palette")
        assertEquals(3, Regex("name = \"").findAll(paletteBlock).count())
        assertFalse("无 Pro 限制", theme.contains("pro ="))
    }

    @Test
    fun `digit font applied to grid cells`() {
        val home = src("ui/HomeScreen.kt")
        assertTrue("格子数字用等宽字体", home.contains("style = MaterialTheme.digitStyle"))
    }

    @Test
    fun `version is declared in build config`() {
        val gradle = File(moduleRoot, "build.gradle.kts").readText()
        assertTrue("声明 versionCode", Regex("""versionCode = \d+""").containsMatchIn(gradle))
        assertTrue("声明 versionName", Regex("""versionName = ".+"""").containsMatchIn(gradle))
    }
}
