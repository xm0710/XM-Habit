package com.xm.habit.domain

import java.time.LocalDate

/**
 * 连胜统计（纯逻辑，不依赖 Android，可 JVM 单元测试）。
 *
 * 口径与 CheckLogic.dayCounts 一致：当天 count > 0 且（达到每日目标 或 允许部分完成）。
 * 今天尚未打卡时，当前连胜从昨天往前数，避免「今天还没做」把连胜显示成 0。
 */
object StreakStats {

    data class Result(val current: Int, val longest: Int)

    fun compute(
        countsByDate: Map<String, Int>,
        today: LocalDate,
        dailyTarget: Int,
        partialStreak: Boolean
    ): Result {
        val target = maxOf(1, dailyTarget)
        fun counted(date: LocalDate): Boolean {
            val c = countsByDate[date.toString()] ?: 0
            return CheckLogic.dayCounts(c, target, partialStreak)
        }

        // 最高连胜：把所有达标日按日期排序，数连续区间
        val countedDates = countsByDate.keys
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { counted(it) }
            .sorted()

        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        for (date in countedDates) {
            val prev = previous
            run = if (prev != null && prev.plusDays(1) == date) run + 1 else 1
            if (run > longest) longest = run
            previous = date
        }

        // 当前连胜：今天没打卡就从昨天开始，连续往前数
        var cursor = if (counted(today)) today else today.minusDays(1)
        var current = 0
        // 上限 10 年，防御异常数据造成死循环
        while (current < 3660 && counted(cursor)) {
            current++
            cursor = cursor.minusDays(1)
        }

        return Result(current = current, longest = longest)
    }
}
