package com.xm.habit.domain

import java.time.LocalTime

/**
 * 免打扰时段纯逻辑（不依赖 Android，可 JVM 单元测试）。
 * 规则：起止相同则无效（不静音）；跨午夜（如 22:00-07:00）正确判断。
 */
object QuietHours {

    fun parse(time: String?): LocalTime? = time?.let {
        val parts = it.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) null else LocalTime.of(h, m)
    }

    /** 当前时间是否落在免打扰时段内。 */
    fun isQuiet(now: LocalTime, start: String?, end: String?): Boolean {
        val s = parse(start) ?: return false
        val e = parse(end) ?: return false
        if (s == e) return false // 起止相同无效
        return if (s < e) {
            !now.isBefore(s) && now.isBefore(e)   // 同日内
        } else {
            !now.isBefore(s) || now.isBefore(e)   // 跨午夜
        }
    }
}
