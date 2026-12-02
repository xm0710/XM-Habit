package com.xm.habit.widget

import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 组件取数层。
 *
 * 之前五个 provider 各自 `repo.habits(false)` / `repo.checks(...)` / `repo.skips()`，
 * 连"这周算完成几天"都有两套算法（本周组件看 partialStreak，单习惯组件只看 count>0），
 * 同一个习惯在不同组件里进度对不上。这里统一成一次性查询 + 统一判定。
 */
object WidgetData {

    fun weekDates(start: DayOfWeek = WeekUtils.WEEK_START): List<LocalDate> =
        WeekUtils.dates(LocalDate.now(), start)

    /** 11/30 – 12/6 */
    fun rangeText(dates: List<LocalDate>): String =
        "${dates.first().monthValue}/${dates.first().dayOfMonth} – ${dates.last().monthValue}/${dates.last().dayOfMonth}"

    /** 一次查出整周的计数，key = habitId to date */
    fun weekCounts(repo: Repository, dates: List<LocalDate>): Map<Pair<String, String>, Int> =
        repo.checks(from = dates.first().toString(), to = dates.last().toString())
            .associate { (it.habitId to it.date) to it.count }

    fun weekSkips(repo: Repository, dates: List<LocalDate>): Set<Pair<String, String>> {
        val from = dates.first().toString()
        val to = dates.last().toString()
        return repo.skips()
            .filter { it.date in from..to }
            .map { it.habitId to it.date }
            .toSet()
    }

    fun todayCounts(repo: Repository): Map<String, Int> =
        repo.checks().filter { it.date == LocalDate.now().toString() }
            .associate { it.habitId to it.count }

    fun todaySkips(repo: Repository): Set<String> =
        repo.skips().filter { it.date == LocalDate.now().toString() }
            .map { it.habitId }.toSet()

    /**
     * 某习惯本周算完成几天。与 App 内「本周」页完全一致：
     * 计数 > 0 即算，除非这个习惯关掉了「部分完成也算」。
     */
    fun weekDoneDays(
        habit: com.xm.habit.data.Habit,
        dates: List<LocalDate>,
        counts: Map<Pair<String, String>, Int>,
        skips: Set<Pair<String, String>>
    ): Int = dates.count { d ->
        val key = habit.id to d.toString()
        val c = counts[key] ?: 0
        key !in skips && c > 0 && (habit.partialStreak || c >= habit.dailyTarget)
    }
}
