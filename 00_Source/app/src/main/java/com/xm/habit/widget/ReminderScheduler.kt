package com.xm.habit.widget

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import com.xm.habit.R
import com.xm.habit.ui.MainActivity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

object ReminderScheduler {
    const val CHANNEL_ID = "sevengrid_reminders"

    fun reschedule(context: Context) {
        val repo = RepoHolder.get(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val active = repo.habits(false).filter { !it.reminderTime.isNullOrBlank() }
        active.forEach { habit ->
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                putExtra("habitId", habit.id)
                putExtra("title", habit.name)
                putExtra("body", context.getString(com.xm.habit.R.string.notification_body))
            }
            val pi = PendingIntent.getBroadcast(
                context, habit.id.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(pi)
            if (!repo.prefs.remindersEnabled) return@forEach
            val parts = habit.reminderTime!!.split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: 9
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
            // 免打扰时段内不提醒
            if (com.xm.habit.domain.QuietHours.isQuiet(
                    LocalTime.of(hour, minute), repo.prefs.quietStart, repo.prefs.quietEnd
                )) return@forEach
            var time = LocalDateTime.of(LocalDate.now(), LocalTime.of(hour, minute))
            if (time.isBefore(LocalDateTime.now())) time = time.plusDays(1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setInexactRepeating(AlarmManager.RTC_WAKEUP, time.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), AlarmManager.INTERVAL_DAY, pi)
            } else {
                @Suppress("DEPRECATION")
                alarmManager.setRepeating(AlarmManager.RTC_WAKEUP, time.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), 86_400_000L, pi)
            }
        }
    }
}

class ReminderReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(ReminderScheduler.CHANNEL_ID, context.getString(com.xm.habit.R.string.notification_channel), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(intent.getStringExtra("title") ?: context.getString(com.xm.habit.R.string.notification_title))
            .setContentText(intent.getStringExtra("body") ?: context.getString(com.xm.habit.R.string.notification_body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        manager.notify((intent.getStringExtra("habitId") ?: "sg").hashCode(), notification)
    }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.reschedule(context)
        WidgetUpdater.update(context)
    }
}
