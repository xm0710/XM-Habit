package com.xm.habit.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.xm.habit.data.Prefs
import com.xm.habit.domain.UpdateChecker
import com.xm.habit.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 更新下载的前台服务（用户规格：后台下载不能中断，尽量保活）。
 *
 * 为什么需要服务：下载协程原本挂在 [UpdateDownloader] 的进程级 scope 上，
 * Activity 退后台后进程随时可能被 OEM 杀掉，下载跟着断。前台服务把进程
 * 提到「前台优先级」并挂一条常驻进度通知，被杀概率大幅下降；START_STICKY
 * 让系统资源宽松时自动拉回。
 *
 * 服务本身不下载——真正的下载仍由 [UpdateDownloader] 的进程级协程执行，
 * 服务只做两件事：① 占住前台优先级；② 把 StateFlow 的进度映射到通知。
 * 这样 UI 与下载之间的契约（StateFlow）不变，切页/重建都不影响。
 */
class UpdateDownloadService : Service() {

    companion object {
        private const val CHANNEL = "update_download"
        private const val NOTIFY_ID = 2102

        fun start(context: Context) {
            val intent = Intent(context, UpdateDownloadService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, UpdateDownloadService::class.java)) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        startForeground(NOTIFY_ID, buildNotification(UpdateDownloader.state.value))
        observeJob?.cancel()
        observeJob = scope.launch {
            // 先恢复持久化状态，再开始订阅。旧顺序是「订阅 + 异步 refreshPending」：
            // START_STICKY 复活时进程内的 StateFlow 已是 Idle，collectLatest 立刻
            // 走 else 分支 stopSelf，refreshPending 还没跑完，Ready 永远设不上（审查 G5）。
            withContext(Dispatchers.IO) {
                UpdateDownloader.refreshPending(applicationContext, Prefs(applicationContext))
            }
            // 复活场景（下载协程已随进程消失）：状态不是 Progress 就没有可保活的任务，
            // 直接收工；真正下载中的正常启动会留在 Progress 上继续订阅。
            if (UpdateDownloader.state.value !is UpdateDownloader.DownloadState.Progress) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }
            UpdateDownloader.state.collectLatest { state ->
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                when (state) {
                    is UpdateDownloader.DownloadState.Progress -> {
                        nm.notify(NOTIFY_ID, buildNotification(state))
                    }
                    else -> {
                        // Ready 后 markReady 要复制 APK 到缓存再 startActivity；从后台
                        // 拉起需要前台服务豁免，给足 30 秒窗口（慢存储 + 国产 ROM 首启）
                        if (state is UpdateDownloader.DownloadState.Ready) {
                            kotlinx.coroutines.delay(30_000L)
                        }
                        nm.cancel(NOTIFY_ID)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        observeJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    getString(com.xm.habit.R.string.update_notify_channel),
                    NotificationManager.IMPORTANCE_LOW   // 常驻进度条：安静，不每次刷新都响
                ).apply { setSound(null, null); enableVibration(false) }
            )
        }
    }

    private fun buildNotification(state: UpdateDownloader.DownloadState): Notification {
        val text = when (state) {
            is UpdateDownloader.DownloadState.Progress ->
                if (state.total > 0) getString(com.xm.habit.R.string.update_downloading_state, state.percent)
                else getString(com.xm.habit.R.string.update_download_prepare)
            is UpdateDownloader.DownloadState.Ready ->
                getString(com.xm.habit.R.string.update_installing_state)
            else -> getString(com.xm.habit.R.string.update_download_prepare)
        }
        val intent = Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(
            this, 2103, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(com.xm.habit.R.string.update_notify_download_title))
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)          // 划不掉：保活期间明确告知用户正在下载
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (state is UpdateDownloader.DownloadState.Progress && state.total > 0) {
            builder.setProgress(100, state.percent, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }
}
