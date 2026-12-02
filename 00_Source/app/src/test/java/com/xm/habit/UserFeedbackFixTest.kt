package com.xm.habit

import com.xm.habit.domain.HeatmapData
import com.xm.habit.util.WeekUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 用户反馈修复测试：覆盖覆盖升级、颜色/图标选中反馈、每周累计次数、问号提示、引导简化、热力图统计页。
 */
class UserFeedbackFixTest {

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
    private fun strings() = File(moduleRoot, "src/main/res/values/strings.xml").readText()

    // ---------- 修复1：覆盖升级 ----------

    @Test
    fun `applicationId reverted so new build overwrites old install`() {
        val gradle = File(moduleRoot, "build.gradle.kts").readText()
        assertTrue(gradle.contains("applicationId = \"app.sevengrid.clone\""))
        assertTrue("release 必须用 debug 签名覆盖旧包", gradle.contains("signingConfig = signingConfigs.getByName(\"debug\")"))
    }

    // ---------- 修复2：颜色/图标选中反馈 ----------

    @Test
    fun `color and icon selections show visible selected state`() {
        val editor = src("ui/HabitEditorScreen.kt")
        assertTrue("颜色选中边框", editor.contains("Modifier.border(3.dp"))
        assertTrue("颜色选中勾选", editor.contains("Text(\"✓\""))
        assertTrue("图标选中边框", editor.contains("Modifier.border(2.dp"))
        assertTrue("选中态走 selectable 语义（读屏会念出已选中）", editor.contains("selectable(selected = selected, role = Role.RadioButton)"))
        assertTrue("色板读屏文案走字符串资源", editor.contains("R.string.swatch_color"))
        assertTrue("图标读屏文案走字符串资源", editor.contains("R.string.swatch_icon"))
    }

    // ---------- 修复3：每周累计次数 ----------

    @Test
    fun `weekly total counts all check-ins not just days`() {
        val monday = LocalDate.of(2026, 11, 30) // 周一
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)
        val counts = mapOf(
            "2026-11-30" to 3, // 周一 3 次
            "2026-12-01" to 2, // 周二 2 次
            "2026-12-06" to 1  // 周日 1 次
        )
        assertEquals(6, HeatmapData.weeklyTotal(counts, monday))
    }

    @Test
    fun `weekly total ignores other weeks`() {
        val monday = LocalDate.of(2026, 11, 30)
        val counts = mapOf("2026-11-29" to 99, "2026-12-07" to 99, "2026-12-02" to 4)
        assertEquals(4, HeatmapData.weeklyTotal(counts, monday))
    }

    @Test
    fun `stats screen shows weekly total string`() {
        val stats = src("ui/StatsScreen.kt")
        assertTrue(stats.contains("weekly_total"))
        assertTrue(stats.contains("HeatmapData.weeklyTotal"))
    }

    // ---------- 修复4：问号提示 ----------

    @Test
    fun `help tip component exists and editor uses it for every field`() {
        assertTrue(File(moduleRoot, "src/main/java/com/xm/habit/ui/HelpTip.kt").exists())
        val editor = src("ui/HabitEditorScreen.kt")
        assertTrue("追踪时长说明", editor.contains("R.string.help_track_duration"))
        // 文本字段的说明已收进框内 placeholder（用户反馈：游离的 ? 图标不美观）
        assertTrue("计量单位说明进框", editor.contains("R.string.unit_placeholder"))
        assertTrue("提醒时间说明进框", editor.contains("R.string.reminder_placeholder"))
        assertTrue("情境提示说明进框", editor.contains("R.string.cue_placeholder"))
        assertTrue("身份宣言说明进框", editor.contains("R.string.identity_placeholder"))
        assertTrue("休息日说明进框", editor.contains("R.string.rest_days_placeholder"))
        assertTrue("每日目标说明", editor.contains("R.string.help_daily_target"))
        assertTrue("周目标说明", editor.contains("R.string.help_weekly_goal"))
        assertTrue("部分完成说明", editor.contains("R.string.help_partial"))
        assertTrue("允许超额说明", editor.contains("R.string.help_overshoot"))
        // 文本字段区不应再有游离的 ? 提示（SwitchRow 右侧的仍保留）
        assertFalse("计量单位旁不得再有游离 HelpTip", editor.contains("HelpTip(stringResource(R.string.help_measure_unit))"))
    }

    @Test
    fun `help explanations exist in strings`() {
        val s = strings()
        assertTrue(s.contains("help_track_duration"))
        assertTrue(s.contains("开启后，长按格子可以记录"))
        assertTrue(s.contains("help_direction"))
    }

    // ---------- 修复5：引导简化 ----------

    @Test
    fun `onboarding does not block on habit creation`() {
        val onboarding = src("ui/OnboardingScreen.kt")
        assertFalse(onboarding.contains("createHabit"))
        assertTrue(onboarding.contains("R.string.skip"))
    }

    // ---------- 修复6：热力图统计页 ----------

    @Test
    fun `heatmap cells have correct levels and ordering`() {
        val today = LocalDate.of(2026, 12, 6) // 周日
        val monday = WeekUtils.dates(today, WeekUtils.WEEK_START).first()
        val counts = mapOf(
            today.toString() to 8,                       // 今天 target=4, ratio=2 -> level 4
            today.minusDays(1).toString() to 4,          // ratio=1 -> level 3
            today.minusDays(2).toString() to 2,          // ratio=0.5 -> level 2
            today.minusDays(3).toString() to 1           // ratio=0.25 -> level 1
        )
        val cells = HeatmapData.build(4, today, counts, emptySet(), 4)
        assertEquals(28, cells.size) // 4 周 × 7 天
        val todayCell = cells.first { it.date == today }
        assertEquals(4, todayCell.level)
        assertEquals(8, todayCell.count)
        assertFalse(todayCell.isFuture)
    }

    @Test
    fun `future days and skipped days have zero level`() {
        val today = LocalDate.of(2026, 12, 3)
        val future = today.plusDays(2).toString()
        val skipped = today.minusDays(1).toString()
        val counts = mapOf(future to 5, skipped to 5)
        val cells = HeatmapData.build(2, today, counts, setOf(skipped), 1)
        assertTrue(cells.first { it.date.toString() == future }.isFuture)
        assertEquals(0, cells.first { it.date.toString() == future }.level)
        assertEquals(0, cells.first { it.date.toString() == skipped }.level)
    }

    @Test
    fun `stats screen heatmap follows the active theme and is clickable`() {
        val stats = src("ui/StatsScreen.kt")
        assertFalse("不再写死深色卡底色", stats.contains("HEAT_BG"))
        assertFalse("不再写死绿色阶", stats.contains("HEAT_COLORS"))
        assertTrue("色阶由主题派生", stats.contains("heatScale()"))
        assertTrue("一个月范围（5 周）", stats.contains("HEAT_WEEKS = 5"))
        assertTrue("格子可点击", stats.contains("onCellClick"))
        assertTrue("使用热力图数据", stats.contains("HeatmapData.build"))
        assertFalse("去掉粗糙进度条列表", stats.contains("LinearProgressIndicator"))
    }

    @Test
    fun `heatmap selected cell changes color`() {
        val stats = src("ui/StatsScreen.kt")
        assertTrue("选中描边用主题主色", stats.contains("Modifier.border(2.dp, MaterialTheme.colorScheme.primary"))
        assertTrue("选中态传给热力图", stats.contains("selectedDate = selectedCell?.date"))
        assertTrue("按日期判断选中", stats.contains("selectedDate == cell.date"))
    }

    @Test
    fun `stats content grouped in one card per habit`() {
        val stats = src("ui/StatsScreen.kt")
        assertTrue("每个习惯一张卡", stats.contains("HabitBankCard("))
        assertTrue("卡片渐变底", stats.contains("Brush.linearGradient"))
        assertTrue("左侧箭头进详情", stats.contains("R.string.stats_open_detail"))
        assertTrue("热力图仍在详情内", stats.contains("HeatmapCard(cells = cells"))
    }

    @Test
    fun `help tip uses popup so it does not squeeze sibling text`() {
        val help = src("ui/HelpTip.kt")
        assertTrue("用 Popup 悬浮", help.contains("Popup("))
        assertFalse("不应 fillMaxWidth 挤压同行", help.contains("fillMaxWidth"))
    }

    @Test
    fun `review tab removed from navigation`() {
        val main = src("ui/MainActivity.kt")
        assertFalse("导航不含 review", main.contains("\"review\" to"))
        assertFalse("路由不含 ReviewScreen", main.contains("ReviewScreen(repo)"))
    }

    @Test
    fun `clock widget binds click only to its own rows`() {
        val clock = src("widget/ClockWidgetProvider.kt")
        assertTrue("每行单独绑打卡", clock.contains("row.setOnClickPendingIntent(R.id.row, click)"))
        assertFalse("不再整块绑定", clock.contains("setOnClickPendingIntent(R.id.widget_root"))
        assertTrue("顶栏打开 App", clock.contains("WidgetKit.openApp("))
    }
}
