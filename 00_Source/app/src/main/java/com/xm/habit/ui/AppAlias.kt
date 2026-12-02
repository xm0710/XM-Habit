package com.xm.habit.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.xm.habit.R

/**
 * 桌面应用名称切换。
 *
 * Android 的启动器名称来自 manifest 的静态 label，运行时无法直接改字符串。
 * 因此预置若干 activity-alias（见 AndroidManifest），每个别名带不同 label，
 * 运行时只启用其中一个——切换时先启用目标、再禁用其余，避免图标整体消失。
 */
object AppAlias {

    data class Entry(val labelRes: Int, val className: String)

    val ENTRIES: List<Entry> = listOf(
        Entry(R.string.app_name, "com.xm.habit.AliasDefault"),
        Entry(R.string.app_alias_weekly, "com.xm.habit.AliasWeekly"),
        Entry(R.string.app_alias_habit, "com.xm.habit.AliasHabit"),
        Entry(R.string.app_alias_seven, "com.xm.habit.AliasSeven"),
        Entry(R.string.app_alias_myhabit, "com.xm.habit.AliasMyHabit"),
        Entry(R.string.app_alias_checkin, "com.xm.habit.AliasCheckin"),
        Entry(R.string.app_alias_xm, "com.xm.habit.AliasXm"),
        Entry(R.string.app_alias_en, "com.xm.habit.AliasHabitEn")
    )

    fun entry(index: Int): Entry = ENTRIES.getOrElse(index) { ENTRIES[0] }

    /** 当前选择对应的显示名。 */
    fun label(context: Context, index: Int): String = context.getString(entry(index).labelRes)

    /** 应用选择：先开目标，再关其余。 */
    fun apply(context: Context, index: Int) {
        val pkg = context.packageName
        val pm = context.packageManager
        val target = entry(index)
        setState(pm, pkg, target.className, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        ENTRIES.filter { it.className != target.className }.forEach {
            setState(pm, pkg, it.className, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        }
    }

    private fun setState(pm: PackageManager, pkg: String, cls: String, state: Int) {
        try {
            pm.setComponentEnabledSetting(
                ComponentName(pkg, cls),
                state,
                PackageManager.DONT_KILL_APP
            )
        } catch (e: Exception) {
            // 组件不存在（例如旧版本安装包）时忽略，不影响主流程
        }
    }
}
