package com.xm.habit

import android.app.Application
import android.os.Bundle
import com.xm.habit.util.UpdateDownloader

/**
 * 应用入口：维护全局前台状态（喂给 UpdateDownloader 做安装/通知分流；
 * 通知渠道在 notifyReady 里按需创建）。
 *
 * 前台状态喂给 [UpdateDownloader.appInForeground]：
 * 下载完成的后续动作按前后台分流——前台直接弹系统安装确认框；
 * 小退到桌面时 OEM 会拦「后台弹窗」，改发通知引导用户点回来。
 */
class XMHabitApp : Application() {

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        // 启动即复核待安装状态：pending 包版本不高于已装版本 = 装过了，
        // 旧安装包（含往期残留、安装缓存副本）自动清掉，不占存储
        UpdateDownloader.cleanupAsync(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) {
                startedActivities++
                if (startedActivities == 1) UpdateDownloader.appInForeground = true
            }

            override fun onActivityStopped(activity: android.app.Activity) {
                startedActivities--
                // 计数守底：异常时序下不至于把前台状态抹成永远 false
                if (startedActivities <= 0) UpdateDownloader.appInForeground = false
            }

            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
    }
}
