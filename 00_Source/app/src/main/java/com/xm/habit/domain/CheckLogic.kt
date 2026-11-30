package com.xm.habit.domain

/**
 * 打卡计数纯逻辑（不依赖 Android，可 JVM 单元测试）。
 *
 * PRD 规则：
 * - atLeast：点击逐次 +1 到每日目标封顶，再点一次归零（目标 8 → 点 8 次到 8，第 9 次回 0）
 * - atMost：逐次 +1 到上限再归零；允许超额时上限提高到 dailyTarget+3 与 9 的较大值
 * - 不允许超额时，超过每日目标的部分封顶（永远不会 > dailyTarget）
 * - 休息日仅视觉标记，不扣减周目标分母（仍按 7 天）
 */
object CheckLogic {

    /** 计算点击后的下一个计数值。 */
    fun nextCount(current: Int, dailyTarget: Int, goalDirection: String, allowOvershoot: Boolean): Int {
        val target = maxOf(1, dailyTarget)
        val cap = if (allowOvershoot) maxOf(target + 3, 9) else target
        return if (current >= cap) 0 else current + 1
    }

    /** 某天是否"计入"周目标达成判定。 */
    fun dayCounts(count: Int, dailyTarget: Int, partialStreak: Boolean): Boolean {
        if (count <= 0) return false
        return count >= maxOf(1, dailyTarget) || partialStreak
    }

    /**
     * 周目标是否达成。
     * @param dayCounts 该周 7 天每天的计数值（休息日照常传入，不扣减分母）
     */
    fun isWeekGoalMet(
        dayCounts: List<Int>,
        weeklyGoal: Int,
        dailyTarget: Int,
        goalDirection: String,
        partialStreak: Boolean
    ): Boolean {
        val counted = dayCounts.count { dayCounts(it, dailyTarget, partialStreak) }
        return if (goalDirection == "atMost") counted <= weeklyGoal else counted >= weeklyGoal
    }

    /** 格子颜色透明度：0.25 + 0.65 × (count / target)，封顶 1.0。 */
    fun cellAlpha(count: Int, dailyTarget: Int): Float {
        val target = maxOf(1, dailyTarget)
        return (0.25f + 0.65f * (count.toFloat() / target)).coerceAtMost(1f)
    }
}
