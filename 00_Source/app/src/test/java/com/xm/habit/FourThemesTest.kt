package com.xm.habit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3 套风格主题（统一归入「极简」分类）+ 小组件原版视觉（圆角实心格 + 粗勾 + 进度点）测试。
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
    fun `three minimal themes with aurora removed`() {
        val theme = src("ui/Theme.kt")
        val block = theme.substringAfter("val PALETTES = listOf(").substringBefore("\nfun palette")
        assertEquals(3, Regex("name = \"").findAll(block).count())
        assertFalse("极光已删除", block.contains("name = \"aurora\""))
        assertTrue("暖白", block.contains("name = \"cream\""))
        assertTrue("自然绿", block.contains("name = \"moss\""))
        assertTrue("少女粉", block.contains("name = \"pink\""))
        assertTrue("少女粉标签", res("values/strings.xml").contains("name=\"theme_pink\""))
    }

    @Test
    fun `all three themes grouped under the minimal category`() {
        val theme = src("ui/Theme.kt")
        assertTrue("定义主题分类", theme.contains("data class ThemeCategory"))
        assertTrue("极简分类", theme.contains("ThemeCategory(R.string.theme_category_minimal, PALETTES)"))
        assertTrue("极简标签", res("values/strings.xml").contains("name=\"theme_category_minimal\""))
        assertFalse("极光字符串已删除", res("values/strings.xml").contains("name=\"theme_aurora\""))
        // 设置页按「可展开分类」展示：A={x,y,z}，点分类标题展开该分类下的颜色
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("按分类遍历", settings.contains("THEME_CATEGORIES.forEachIndexed"))
        assertTrue("分类标题可点击", settings.contains("stringResource(category.labelRes)"))
        assertTrue("展开收起走 AnimatedVisibility", settings.contains("AnimatedVisibility("))
        assertTrue("展开用垂直展开动画", settings.contains("expandVertically()"))
        assertTrue("收起用垂直收缩动画", settings.contains("shrinkVertically()"))
        assertTrue("箭头随展开旋转", settings.contains("animateFloatAsState"))
        assertTrue("展开状态旋转后不丢", settings.contains("rememberSaveable"))
        assertFalse("分类不应继续平铺展示", settings.contains("THEME_CATEGORIES.forEach {"))
    }

    @Test
    fun `about page offers star and share entries for the repo`() {
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("仓库链接", settings.contains("https://github.com/xm0710/XM-Habit"))
        assertTrue("去 Star 走浏览器打开", settings.contains("Intent.ACTION_VIEW"))
        assertTrue("分享走系统分享面板", settings.contains("Intent.ACTION_SEND"))
        val strings = res("values/strings.xml")
        listOf("project_repo_title", "project_repo_desc", "star_on_github", "share_link")
            .forEach { key -> assertTrue("缺少字符串 $key", strings.contains("name=\"$key\"")) }
        // 入口本身只做 Intent 跳转/分享，不得在 App 内发起网络请求
        assertFalse("不得新增 HTTP 客户端", settings.contains("HttpURLConnection") || settings.contains("OkHttp"))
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
        assertTrue("圆角 8dp（参考设计的大圆角）", filled.contains("radius=\"8dp\""))
        assertTrue("实心", filled.contains("<solid"))
        val outline = res("drawable/widget_cell_outline.xml")
        assertTrue("空心描边", outline.contains("<stroke"))
        assertTrue("卡片圆角底", File(moduleRoot, "src/main/res/drawable/widget_card_fill.xml").exists())
    }

    @Test
    fun `widget kit tints drawables from the active theme`() {
        val kit = src("widget/WidgetKit.kt")
        assertTrue("染色走 setColorFilter", kit.contains("\"setColorFilter\""))
        assertTrue("跟随 App 主题", kit.contains("palette(repo.prefs.theme)"))
        assertTrue("配色由 WidgetSkin 派生", kit.contains("WidgetSkin.of("))
        val skin = src("widget/WidgetSkin.kt")
        assertTrue("描边由底色与正文色混合得出", skin.contains("cellStroke = mix("))
        assertTrue("热力色阶 5 级", skin.contains("heat = intArrayOf("))
    }

    @Test
    fun `all five widgets use the shared shell and cells`() {
        listOf("WeekWidgetProvider", "TodayWidgetProvider", "HabitWidgetProvider", "HeatmapWidgetProvider", "ClockWidgetProvider")
            .forEach { name ->
                val code = src("widget/$name.kt")
                assertTrue("$name 应使用统一卡片外壳", code.contains("WidgetKit.shell("))
                assertTrue(
                    "$name 应使用统一格子/文字块",
                    code.contains("WidgetKit.cell(") ||
                        code.contains("WidgetKit.doneCell(") ||
                        code.contains("WidgetKit.emptyCell(") ||
                        code.contains("WidgetKit.heatCell(") ||
                        code.contains("WidgetKit.textBlock(") ||
                        code.contains("WidgetKit.emptyHint(") ||
                        // 本周组件是 collection：格子和表头走 paintDots / paintHead / paintDay
                        code.contains("WidgetKit.paintDots(") ||
                        code.contains("WidgetKit.paintHead(")
                )
            }
    }

    @Test
    fun `week widget has dot bar and pinned header`() {
        val week = src("widget/WeekWidgetProvider.kt")
        assertTrue("顶栏 7 个周进度点", week.contains("WidgetKit.paintDots("))
        assertTrue("表头由 WidgetKit 统一绘制", week.contains("WidgetKit.paintHead("))
        assertTrue("习惯列表走远程适配器", week.contains("setRemoteAdapter(R.id.habit_list"))
    }

    @Test
    fun `no pro restriction in themes`() {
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
        // 测试期 beta（v1.21 起允许不带补丁位）、alpha 自测通道（v1.22 起）、正式版 x.y.z
        assertTrue(
            "版本名必须是 x.y.z / x.y beta / x.y alpha N",
            Regex("""versionName = "\d+\.\d+(\.\d+)?( (beta|alpha)( \d+)?)?"""").containsMatchIn(gradle)
        )
    }
}
