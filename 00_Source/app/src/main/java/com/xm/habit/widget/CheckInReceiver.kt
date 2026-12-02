package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import java.time.LocalDate

/**
 * 组件内的写操作入口。
 *
 * - 打卡：接收 habitId + 可选 date，对该日期执行一次 cycleCheck，刷新所有组件
 * - 切换习惯：单习惯 / 热力图组件的「⇄」用，循环到下一个习惯
 *
 * 保持 exported="false"：只能由组件自己的 PendingIntent 触发，外部应用无法写入。
 */
class CheckInReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_CYCLE_HABIT) {
            cycleHabit(context, intent)
            return
        }
        checkIn(context, intent)
    }

    private fun checkIn(context: Context, intent: Intent) {
        val habitId = intent.getStringExtra(EXTRA_HABIT_ID) ?: return
        val date = intent.getStringExtra(EXTRA_DATE) ?: LocalDate.now().toString()
        runCatching {
            RepoHolder.get(context).cycleCheck(habitId, date)
            WidgetUpdater.update(context)
            if (intent.getBooleanExtra(EXTRA_OPEN_APP, false)) {
                val open = Intent(context, com.xm.habit.ui.MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                context.startActivity(open)
            }
        }
    }

    private fun cycleHabit(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, -1)
        if (widgetId < 0) return
        runCatching {
            val repo = RepoHolder.get(context)
            val ids = repo.habits(false).map { it.id }
            WidgetConfig.cycleHabit(context, widgetId, ids)
            WidgetUpdater.update(context)
        }
    }

    companion object {
        const val EXTRA_HABIT_ID = "habit_id"
        const val EXTRA_DATE = "date"
        const val EXTRA_OPEN_APP = "open_app"
        const val EXTRA_WIDGET_ID = "widget_id"
        const val ACTION_CHECK_IN = "com.xm.habit.widget.CHECK_IN"
        const val ACTION_CYCLE_HABIT = "com.xm.habit.widget.CYCLE_HABIT"
    }
}
