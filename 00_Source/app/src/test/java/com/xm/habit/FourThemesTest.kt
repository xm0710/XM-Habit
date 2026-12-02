package com.xm.habit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 4 套风格主题 + 小组件原版视觉（圆角实心格 + 粗勾 + 进度点）测试。
 */
class FourThemesTest {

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
    fun `four themes with pink added`() {
        val theme = src("ui/Theme.kt")
        val block = theme.substringAfter("val PALETTES = listOf(").substringBefore("\nfun palette")
        assertEquals(4, Regex("name = \"").findAll(block).count())
        assertTrue("原版深墨", block.contains("name = \"aurora\""))
        assertTrue("暖白", block.contains("name = \"cream\""))
        assertTrue("自然绿", block.contains("name = \"moss\""))
        assertTrue("少女粉", block.contains("name = \"pink\""))
        assertTrue("少女粉标签", res("values/strings.xml").contains("name=\"theme_pink\""))
    }

    @Test
    fun `each theme has widget palette fields`() {
        val theme = src("ui/Theme.kt")
        assertTrue("卡片底色", theme.contains("widgetBg: Color"))
        assertTrue("完成格主色", theme.contains("widgetDone: Color"))
        assertTrue("完成格次色", theme.contains("widgetDoneAlt: Color"))
        assertTrue("勾色", theme.contains("widgetCheck: Color"))
        assertTrue("文字色", theme.contains("widgetText: Color"))
        assertTrue("进度点色", theme.contains("widgetMuted: Color"))
        assertTrue("未完成描边色", theme.contains("widgetEmpty: Color"))
    }

    @Test
    fun `rounded cell drawables exist`() {
        assertTrue(File(moduleRoot, "src/main/res/drawable/widget_cell_filled.xml").exists())
        assertTrue(File(moduleRoot, "src/main/res/drawable/widget_cell_outline.xml").exists())
        val filled = res("drawable/widget_cell_filled.xml")
        assertTrue("圆角与 App 内格子一致", filled.contains("radius=\"8dp\""))
        assertTrue("实心", filled.contains("<solid"))
        val outline = res("drawable/widget_cell_outline.xml")
        assertTrue("空心描边", outline.contains("<stroke"))
    }

    @Test
    fun `widget style helper applies original look`() {
        val style = src("widget/WidgetStyle.kt")
        assertTrue("实心背景着色", style.contains("setBackgroundColor"))
        assertTrue("完成用勾色", style.contains("checkColor"))
        assertTrue("跟随App主题", style.contains("palette(repo.prefs.theme)"))
        assertTrue("勾字加粗显示", style.contains("13f"))
    }

    @Test
    fun `all five widgets use themed rounded cells`() {
        listOf("WeekWidgetProvider", "TodayWidgetProvider", "HabitWidgetProvider", "HeatmapWidgetProvider", "ClockWidgetProvider")
            .forEach { name ->
                val code = src("widget/$name.kt")
                assertTrue("$name 应设主题背景", code.contains("widgetBg") || code.contains("setBackgroundColor"))
                assertTrue(
                    "$name 应使用统一格子样式",
                    code.contains("WidgetStyle.cell(") || code.contains("WidgetStyle.newCell")
                )
            }
    }

    @Test
    fun `week widget has top bar and scrollable list`() {
        val week = src("widget/WeekWidgetProvider.kt")
        assertTrue("顶栏绑定打开 App", week.contains("R.id.top_bar"))
        assertTrue("习惯列表可滚动容器", week.contains("R.id.list_container"))
        assertTrue("表头与列表分离", week.contains("R.id.head_row"))
    }

    @Test
    fun `no pro restriction in four themes`() {
        val theme = src("ui/Theme.kt")
        assertFalse(theme.contains("pro ="))
        assertFalse(theme.contains("Pro 解锁"))
    }

    @Test
    fun `version code never goes backwards`() {
        val gradle = File(moduleRoot, "build.gradle.kts").readText()
        val code = Regex("""versionCode = (\d+)""").find(gradle)?.groupValues?.get(1)?.toInt()
        assertTrue("versionCode 必须是数字", code != null)
        // 已发布的 beta4 是 13；只守"不回退"，不锁具体号，免得每版都改测试
        assertTrue("versionCode 不得低于已发布版本（13）", (code ?: 0) >= 13)
        assertTrue("未定稿前必须是 beta 命名", gradle.contains("beta"))
    }
}
