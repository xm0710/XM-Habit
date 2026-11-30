package com.xm.habit.domain

import java.time.LocalDate

/**
 * 热力图数据纯逻辑（不依赖 Android，可 JVM 单元测试）。
 * 按「周 × 7 天」生成格子，颜色等级 0-4 表示当天完成度。
 */
object HeatmapData {

    /** 单个格子的含义。 */
    data class Cell(
        val date: LocalDate,
        val count: Int,
        val dailyTarget: Int,
        val level: Int,       // 0=空, 1..4=完成度递增
        val isFuture: Boolean
    )

    /**
     * 生成热力图格子。
     * @param weeks 周数（列数）
     * @param today 今天日期
     * @param counts 日期字符串 -> 当天打卡次数
     * @param skipped 休息日日期集合
     */
    fun build(
        weeks: Int,
        today: LocalDate,
        counts: Map<String, Int>,
        skipped: Set<String> = emptySet(),
        dailyTarget: Int = 1
    ): List<Cell> {
        val thisMonday = WeekUtilsLike.mondayOf(today)
        val start = thisMonday.minusWeeks((weeks - 1).toLong())
        val target = maxOf(1, dailyTarget)
        val cells = mutableListOf<Cell>()
        for (w in 0 until weeks) {
            for (d in 0..6) {
                val date = start.plusWeeks(w.toLong()).plusDays(d.toLong())
                val key = date.toString()
                val count = counts[key] ?: 0
                val future = date.isAfter(today)
                val level = when {
                    future -> 0
                    key in skipped -> 0
                    count <= 0 -> 0
                    else -> {
                        val ratio = count.toFloat() / target
                        when {
                            ratio >= 1.5f -> 4
                            ratio >= 1f -> 3
                            ratio >= 0.5f -> 2
                            else -> 1
                        }
                    }
                }
                cells += Cell(date, count, target, level, future)
            }
        }
        return cells
    }

    /** 每周累计次数（sum of count），用于「本周累计 N 次」。 */
    fun weeklyTotal(counts: Map<String, Int>, weekMonday: LocalDate): Int =
        (0..6).sumOf { d -> counts[weekMonday.plusDays(d.toLong()).toString()] ?: 0 }
}

/** 避免 domain 依赖 util 的轻量周计算（与 WeekUtils 口径一致：周一为起点）。 */
private object WeekUtilsLike {
    fun mondayOf(date: LocalDate): LocalDate {
        val delta = (date.dayOfWeek.value - 1 + 7) % 7
        return date.minusDays(delta.toLong())
    }
}
