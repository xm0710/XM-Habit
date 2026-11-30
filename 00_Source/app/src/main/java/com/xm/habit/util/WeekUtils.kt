package com.xm.habit.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

object WeekUtils {
    /** 周起始日固定为周一（PRD 定稿：不做切换、不跟随系统地区）。 */
    val WEEK_START: DayOfWeek = DayOfWeek.MONDAY

    /** 兼容旧调用签名；参数被忽略，始终返回周一。 */
    fun weekStart(value: Int): DayOfWeek = WEEK_START

    fun key(date: LocalDate): String = date.toString()

    /** The seven dates of the week containing [base], starting at [start]. */
    fun dates(base: LocalDate, start: DayOfWeek): List<LocalDate> {
        val delta = (base.dayOfWeek.value - start.value + 7) % 7
        val first = base.minusDays(delta.toLong())
        return (0..6).map { first.plusDays(it.toLong()) }
    }

    fun weekKey(date: LocalDate, start: DayOfWeek): String = key(dates(date, start).first())

    /** 中文星期标签：周一 … 周日（与固定周一起点一致）。 */
    fun labels(start: DayOfWeek = WEEK_START, locale: Locale = Locale.CHINESE): List<String> =
        (0..6).map { d ->
            when (start.plus(d.toLong()).value) {
                1 -> "周一"; 2 -> "周二"; 3 -> "周三"; 4 -> "周四"
                5 -> "周五"; 6 -> "周六"; 7 -> "周日"
                else -> ""
            }
        }

    fun isInSkippedWeekdays(date: LocalDate, raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.split(',').mapNotNull { it.trim().toIntOrNull() }.contains(date.dayOfWeek.value)
    }
}
