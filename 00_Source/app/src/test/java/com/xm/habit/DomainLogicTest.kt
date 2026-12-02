package com.xm.habit

import com.xm.habit.domain.BackupValidationException
import com.xm.habit.domain.BackupValidator
import com.xm.habit.domain.CheckLogic
import com.xm.habit.util.WeekUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 阶段 1 领域逻辑单元测试：固定周一、打卡计数、周目标判定、颜色透明度、备份校验。
 * 全部为纯 JVM 测试，不依赖 Android 运行时。
 */
class DomainLogicTest {

    // ---------- 固定周一起点 ----------

    @Test
    fun `weekStart always returns Monday regardless of stored value`() {
        assertEquals(DayOfWeek.MONDAY, WeekUtils.weekStart(6))   // 旧默认周六
        assertEquals(DayOfWeek.MONDAY, WeekUtils.weekStart(7))   // 周日
        assertEquals(DayOfWeek.MONDAY, WeekUtils.weekStart(1))
        assertEquals(DayOfWeek.MONDAY, WeekUtils.WEEK_START)
    }

    @Test
    fun `dates of a week start on Monday`() {
        // 2026-11-30 是周一
        val monday = LocalDate.of(2026, 11, 30)
        val dates = WeekUtils.dates(monday, WeekUtils.WEEK_START)
        assertEquals(7, dates.size)
        assertEquals(DayOfWeek.MONDAY, dates.first().dayOfWeek)
        assertEquals(DayOfWeek.SUNDAY, dates.last().dayOfWeek)
        // 周中某天也返回同一周（周一到周日）
        val wednesday = LocalDate.of(2026, 12, 2)
        val dates2 = WeekUtils.dates(wednesday, WeekUtils.WEEK_START)
        assertEquals(monday, dates2.first())
    }

    @Test
    fun `weekKey uses Monday of the week`() {
        val sunday = LocalDate.of(2026, 12, 6) // 该周周日
        assertEquals("2026-11-30", WeekUtils.weekKey(sunday, WeekUtils.WEEK_START))
    }

    @Test
    fun `labels are Chinese Monday to Sunday`() {
        assertEquals(
            listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日"),
            WeekUtils.labels()
        )
    }

    // ---------- 打卡计数 ----------

    @Test
    fun `atLeast tap increments one by one up to target then stops`() {
        val target = 8
        assertEquals(1, CheckLogic.nextCount(0, target, "atLeast", false))
        assertEquals(2, CheckLogic.nextCount(1, target, "atLeast", false))
        assertEquals(7, CheckLogic.nextCount(6, target, "atLeast", false))
        assertEquals(8, CheckLogic.nextCount(7, target, "atLeast", false))
        // 到顶即停：再点不会归零，避免误触把当天记录清零
        assertEquals(8, CheckLogic.nextCount(8, target, "atLeast", false))
    }

    @Test
    fun `atMost tap increments to cap then stops`() {
        assertEquals(1, CheckLogic.nextCount(0, 3, "atMost", false))
        assertEquals(3, CheckLogic.nextCount(2, 3, "atMost", false))
        assertEquals(3, CheckLogic.nextCount(3, 3, "atMost", false))
    }

    @Test
    fun `overshoot raises cap so count can exceed daily target`() {
        // allowOvershoot: cap = max(target+3, 9)
        assertEquals(9, CheckLogic.nextCount(8, 2, "atLeast", true)) // 8 -> 9 (cap=9)
        assertEquals(9, CheckLogic.nextCount(9, 2, "atLeast", true)) // 到顶保持，不归零
        // 不允许超额时封顶在 target
        assertEquals(2, CheckLogic.nextCount(2, 2, "atLeast", false))
    }

    @Test
    fun `tapping at cap never wipes an existing record`() {
        // 数据安全回归：任何一次点击都不能把已有计数变成 0
        listOf(0, 1, 5, 9, 20).forEach { current ->
            val next = CheckLogic.nextCount(current, 3, "atLeast", false)
            assertTrue("count=$current 点击后不应归零", next > 0)
        }
    }

    @Test
    fun `dailyTarget below one is clamped`() {
        assertEquals(1, CheckLogic.nextCount(0, 0, "atLeast", false))
    }

    // ---------- 周目标判定 ----------

    @Test
    fun `dayCounts respects partialStreak`() {
        assertTrue(CheckLogic.dayCounts(1, 2, partialStreak = true))   // 部分完成计入
        assertFalse(CheckLogic.dayCounts(1, 2, partialStreak = false)) // 部分完成不计入
        assertTrue(CheckLogic.dayCounts(2, 2, partialStreak = false))  // 完成总是计入
        assertFalse(CheckLogic.dayCounts(0, 2, partialStreak = true))
    }

    @Test
    fun `atLeast week goal met when enough days counted`() {
        val counts = listOf(1, 1, 1, 1, 1, 0, 0) // 5 天部分完成
        assertTrue(CheckLogic.isWeekGoalMet(counts, 5, 1, "atLeast", true))
        assertFalse(CheckLogic.isWeekGoalMet(counts, 6, 1, "atLeast", true))
    }

    @Test
    fun `atMost week goal met when not exceeding max days`() {
        val counts = listOf(1, 1, 0, 0, 0, 0, 0) // 2 天
        assertTrue(CheckLogic.isWeekGoalMet(counts, 3, 1, "atMost", true))
        assertFalse(CheckLogic.isWeekGoalMet(counts, 1, 1, "atMost", true))
    }

    @Test
    fun `rest days still counted in seven day denominator`() {
        // 休息日照常传入 count（不扣减分母），7 天里只有 5 天完成 → atLeast 5 达成
        val counts = listOf(1, 1, 1, 1, 1, 0, 0)
        assertTrue(CheckLogic.isWeekGoalMet(counts, 5, 1, "atLeast", true))
    }

    // ---------- 颜色透明度 ----------

    @Test
    fun `cellAlpha increases with completion and caps at one`() {
        assertEquals(0.25f, CheckLogic.cellAlpha(0, 4), 0.001f)
        assertEquals(0.9f, CheckLogic.cellAlpha(4, 4), 0.001f)
        assertEquals(1f, CheckLogic.cellAlpha(8, 4), 0.001f) // 超额封顶 1.0
    }

    // ---------- 备份校验 ----------

    @Test
    fun `valid json backup passes validation`() {
        val json = """{"version":1,"app":"xmhabit","exportedAt":"x","habits":[],"checks":[],"notes":[],"skips":[],"measurements":[],"reviews":[],"settings":{}}"""
        BackupValidator.validateJson(json) // 不抛异常即通过
    }

    @Test(expected = BackupValidationException::class)
    fun `blank backup is rejected`() {
        BackupValidator.validateJson("")
    }

    @Test(expected = BackupValidationException::class)
    fun `backup missing required key is rejected`() {
        BackupValidator.validateJson("""{"version":1,"habits":[]}""")
    }

    @Test(expected = BackupValidationException::class)
    fun `backup from other app is rejected`() {
        BackupValidator.validateJson("""{"version":1,"app":"otherapp","habits":[],"checks":[],"notes":[],"skips":[],"measurements":[],"reviews":[],"settings":{}}""")
    }

    @Test
    fun `legacy sevengrid backup without app field is accepted`() {
        BackupValidator.validateJson("""{"version":1,"habits":[],"checks":[],"notes":[],"skips":[],"measurements":[],"reviews":[],"settings":{}}""")
    }

    @Test(expected = BackupValidationException::class)
    fun `csv zip missing required file is rejected`() {
        BackupValidator.validateCsvEntries(listOf("habits.csv", "checks.csv"))
    }

    @Test
    fun `complete csv zip entries pass validation`() {
        BackupValidator.validateCsvEntries(listOf("habits.csv", "checks.csv", "notes.csv", "skips.csv", "measurements.csv", "reviews.csv", "settings.csv"))
    }
}
