package com.xm.habit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.ui.MainActivity
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 时钟组件：时钟 + 今日未完成（最多 3 项）。6 种表盘，点击表盘切换样式/打开系统时钟，点击习惯直接打卡。 */
class ClockWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = runCatching { Repository(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            val rv = if (repo == null) {
                WidgetStyle.fallback(context, msg)
            } else {
                runCatching { build(context, repo, id) }.getOrElse { WidgetStyle.fallback(context, msg) }
            }
            manager.updateAppWidget(id, rv)
        }
    }

    companion object {
        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
        private val FACES = listOf("◷", "◴", "◵", "◶", "⌚", "🕐")

        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            val pkg = context.packageName
            val p = WidgetStyle.currentPalette(repo)
            val rv = RemoteViews(pkg, R.layout.widget_clock)
            rv.setInt(R.id.widget_root, "setBackgroundColor", WidgetStyle.argb(p.widgetBg))
            rv.removeAllViews(R.id.widget_root)

            val face = WidgetConfig.getClockFace(context, widgetId)
            val time = LocalTime.now().format(TIME_FMT)
            val clockText = "${FACES[face]}  $time"
            val clockView = WeekWidgetProvider.textRv(pkg, clockText, 26f, WidgetStyle.argb(p.widgetText))
            // 只给时钟那一行绑定切换表盘点击，避免影响下方习惯行（所有子视图都叫 R.id.text）
            val faceIntent = Intent(context, ClockWidgetProvider::class.java).apply {
                action = ACTION_CYCLE_FACE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            val facePi = PendingIntent.getBroadcast(
                context, widgetId * 10 + 3, faceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            clockView.setOnClickPendingIntent(R.id.text, facePi)
            rv.addView(R.id.widget_root, clockView)

            val today = LocalDate.now().toString()
            val checks = repo.checks().filter { it.date == today }.associateBy { it.habitId }
            val skips = repo.skips().filter { it.date == today }.map { it.habitId }.toSet()
            val habits = repo.habits(false).filter { it.id !in skips }
                .filter { (checks[it.id]?.count ?: 0) == 0 }.take(3)

            if (habits.isEmpty()) {
                rv.addView(R.id.widget_root, WeekWidgetProvider.textRv(pkg, context.getString(R.string.all_done_today), 12f, WidgetStyle.argb(p.widgetMuted)))
            }
            habits.forEach { h ->
                val row = RemoteViews(pkg, R.layout.widget_row)
                val label = WeekWidgetProvider.textRv(pkg, "${h.icon ?: "○"} ${h.name.take(12)}", 10f, WidgetStyle.argb(p.widgetText))
                row.addView(R.id.row, label)
                // 右侧：主色空心圆角方块（原版 Today 未完成样式）
                val box = WidgetStyle.newCell(pkg)
                WidgetStyle.styleCell(box, false, "", WidgetStyle.argb(p.primary), WidgetStyle.argb(p.primary))
                val cellPx = (26 * context.resources.displayMetrics.density).toInt()
                box.setInt(R.id.text, "setMinimumWidth", cellPx)
                box.setInt(R.id.text, "setMinimumHeight", cellPx)
                // 点击该行直接打卡
                val checkIntent = Intent(context, CheckInReceiver::class.java).apply {
                    action = CheckInReceiver.ACTION_CHECK_IN
                    putExtra(CheckInReceiver.EXTRA_HABIT_ID, h.id)
                }
                val checkPi = PendingIntent.getBroadcast(
                    context, (h.id + widgetId).hashCode(), checkIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                label.setOnClickPendingIntent(R.id.text, checkPi)
                box.setOnClickPendingIntent(R.id.text, checkPi)
                row.addView(R.id.row, box)
                rv.addView(R.id.widget_root, row)
            }

            // 整体底部点击打开 App（若未点具体行）
            val openPi = PendingIntent.getActivity(
                context, 99, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.widget_root, openPi)
            return rv
        }

        const val ACTION_CYCLE_FACE = "com.xm.habit.widget.CLOCK_CYCLE_FACE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_CYCLE_FACE) {
            val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
            if (widgetId >= 0) {
                WidgetConfig.cycleClockFace(context, widgetId)
                val repo = Repository(context)
                val manager = AppWidgetManager.getInstance(context)
                // 切换表盘同样要兜底，否则一次失败会让组件永久停在错误块
                val rv = runCatching { build(context, repo, widgetId) }
                    .getOrElse { WidgetStyle.fallback(context, context.getString(R.string.widget_load_failed)) }
                manager.updateAppWidget(widgetId, rv)
                return
            }
        }
        super.onReceive(context, intent)
    }
}
