package com.xm.habit.domain

/**
 * 本周聚焦置顶纯逻辑（不依赖 Android，可 JVM 单元测试）。
 * 上周复盘的"下周聚焦"文本中提到的习惯，在 Today 清单里排到最前。
 */
object FocusPin {

    /** 返回按聚焦置顶排序后的习惯名列表（置顶的在前，保持原有相对顺序）。 */
    fun sortByFocus(names: List<String>, focusText: String?, enabled: Boolean): List<String> {
        if (!enabled || focusText.isNullOrBlank()) return names
        return names.sortedByDescending { name ->
            focusText.contains(name, ignoreCase = true)
        }
    }
}
