package com.xm.habit

import com.xm.habit.domain.StreakStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * 本轮板块改造的回归测试：
 * 本周（去复盘入口 + 显式进度）、统计（银行卡卡片 + 详情）、今日（日期同步 + 滑动打卡）。
 */
class SectionsReworkTest {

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

    // ---------- 连胜统计（纯逻辑） ----------

    @Test
    fun `current streak counts backwards and ignores unchecked today`() {
        val today = LocalDate.of(2026, 12, 1)
        val counts = mapOf(
            "2026-11-29" to 1,
            "2026-11-30" to 1
        )
        // 今天还没打卡：从昨天往前数，应为 2 而不是 0
        assertEquals(2, StreakStats.compute(counts, today, 1, true).current)
        // 今天也打卡：应为 3
        val withToday = counts + ("2026-12-01" to 1)
        assertEquals(3, StreakStats.compute(withToday, today, 1, true).current)
    }

    @Test
    fun `longest streak finds the best historical run`() {
        val today = LocalDate.of(2026, 12, 1)
        val counts = mapOf(
            "2026-11-01" to 1, "2026-11-02" to 1, "2026-11-03" to 1, "2026-11-04" to 1, // 4 连
            "2026-11-10" to 1, "2026-11-11" to 1, // 2 连
            "2026-11-30" to 1 // 昨天 1
        )
        val r = StreakStats.compute(counts, today, 1, true)
        assertEquals(4, r.longest)
        assertEquals(1, r.current)
    }

    @Test
    fun `streak respects daily target when partial is off`() {
        val today = LocalDate.of(2026, 12, 1)
        val counts = mapOf(
            "2026-11-29" to 1, // 未达目标 3
            "2026-11-30" to 3,
            "2026-12-01" to 3
        )
        // 允许部分完成：3 天都算
        assertEquals(3, StreakStats.compute(counts, today, 3, true).current)
        // 不允许部分完成：11-29 中断，只算 2 天
        assertEquals(2, StreakStats.compute(counts, today, 3, false).current)
    }

    @Test
    fun `streak is zero with no records`() {
        val r = StreakStats.compute(emptyMap(), LocalDate.of(2026, 12, 1), 1, true)
        assertEquals(0, r.current)
        assertEquals(0, r.longest)
    }

    // ---------- 本周：去复盘入口 + 显式进度 ----------

    @Test
    fun `review entry removed from week and today`() {
        assertFalse("本周页不再有复盘入口", src("ui/HomeScreen.kt").contains("review_week_hint"))
        assertFalse("今日页不再有复盘入口", src("ui/TodayScreen.kt").contains("review_week_hint"))
    }

    @Test
    fun `week page shows explicit numbers not dots`() {
        val home = src("ui/HomeScreen.kt")
        assertTrue("进度卡组件", home.contains("private fun WeekProgressCard("))
        assertTrue("达标习惯数", home.contains("week_habits_met"))
        assertTrue("打卡天数与总次数", home.contains("week_days_checked"))
        assertTrue("本周/历史周标识", home.contains("week_current_label"))
        assertFalse("不再用圆点表示", home.contains("repeat(7)"))
    }

    // ---------- 统计：银行卡卡片 + 详情 ----------

    @Test
    fun `stats card front carries key numbers`() {
        val stats = src("ui/StatsScreen.kt")
        assertTrue("累计次数", stats.contains("R.string.stats_total_checks"))
        assertTrue("当前连胜", stats.contains("R.string.stats_current_streak"))
        assertTrue("最高连胜", stats.contains("R.string.stats_longest_streak"))
        assertTrue("用连胜逻辑计算", stats.contains("StreakStats.compute"))
        assertTrue("银行卡卡头", stats.contains("\"XM · HABIT\""))
    }

    @Test
    fun `stats card arrow opens detail and can go back`() {
        val stats = src("ui/StatsScreen.kt")
        assertTrue("左侧箭头按钮", stats.contains("contentDescription = arrowDesc"))
        assertTrue("点击进详情", stats.contains("onOpen(habit)"))
        assertTrue("详情页分支", stats.contains("HabitDetail("))
        assertTrue("可返回列表", stats.contains("onBack = { openedId = null }"))
        assertTrue("详情含热力图与信息行", stats.contains("InfoRow("))
    }

    @Test
    fun `stats screen subscribes to data changes`() {
        val stats = src("ui/StatsScreen.kt")
        assertTrue("列表订阅版本", stats.contains("remember(version) { repo.habits(false) }"))
        assertTrue("详情订阅版本", stats.contains("remember(habit.id, version)"))
    }

    // ---------- 今日：日期同步 + 滑动打卡 ----------

    @Test
    fun `today day strip shares the same week source`() {
        val today = src("ui/TodayScreen.kt")
        assertTrue("用 WeekUtils 生成同一周", today.contains("WeekUtils.dates(todayDate, WeekUtils.WEEK_START)"))
        assertTrue("按索引取星期标签", today.contains("WeekUtils.labels()"))
        assertFalse("不再写死第 7 个点", today.contains("if (i == 6)"))
    }

    @Test
    fun `slide to confirm requires dragging to the end`() {
        val today = src("ui/TodayScreen.kt")
        assertTrue("拖动手势", today.contains("detectHorizontalDragGestures"))
        assertTrue("需要拖到 90% 才算完成", today.contains("maxOffset * 0.9f"))
        assertTrue("松手回弹", today.contains("spring("))
        assertTrue("拖动时跟手（snap）", today.contains("snap()"))
        assertTrue("确认后调用打卡", today.contains("repo.cycleCheck(habit.id, today)"))
    }

    @Test
    fun `slide to confirm is accessible`() {
        val today = src("ui/TodayScreen.kt")
        assertTrue("自定义无障碍动作", today.contains("CustomAccessibilityAction("))
        assertTrue("无障碍描述", today.contains("R.string.slide_a11y"))
    }

    @Test
    fun `new section strings exist`() {
        val s = res("values/strings.xml")
        listOf(
            "week_overview_title", "week_habits_met", "week_days_checked", "week_current_label",
            "slide_to_checkin", "slide_release", "slide_a11y", "slide_confirm_action",
            "stats_total_checks", "stats_current_streak", "stats_longest_streak",
            "stats_open_detail", "stats_back", "stats_overview", "stats_created_at",
            "stats_per_week", "stats_detail_head", "stats_month_met", "stats_notes_count"
        ).forEach { key ->
            assertTrue("缺字符串 $key", s.contains("name=\"$key\""))
        }
    }
}
