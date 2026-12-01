package com.xm.habit.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xm.habit.data.Repository
import com.xm.habit.ui.MainActivity
import java.time.LocalDate

/**
 * 组件内直接打卡：接收 habitId + 可选 date，对该日期执行一次 cycleCheck，
 * 刷新所有组件；可选打开 App（仅标题区使用，格子和行不跳转）。
 */
class CheckInReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val habitId = intent.getStringExtra(EXTRA_HABIT_ID) ?: return
        val date = intent.getStringExtra(EXTRA_DATE) ?: LocalDate.now().toString()
        val repo = Repository(context)
        repo.cycleCheck(habitId, date)
        WidgetUpdater.update(context)
        if (intent.getBooleanExtra(EXTRA_OPEN_APP, false)) {
            val open = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            context.startActivity(open)
        }
    }

    companion object {
        const val EXTRA_HABIT_ID = "habit_id"
        const val EXTRA_DATE = "date"
        const val EXTRA_OPEN_APP = "open_app"
        const val ACTION_CHECK_IN = "com.xm.habit.widget.CHECK_IN"
    }
}
