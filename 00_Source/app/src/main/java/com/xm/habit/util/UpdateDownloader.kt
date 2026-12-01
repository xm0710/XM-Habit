package com.xm.habit.util

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.core.content.getSystemService
import com.xm.habit.domain.UpdateChecker
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 线上更新：检查 GitHub Releases + 用系统 DownloadManager 静默下载 APK，完成后弹安装界面。
 * 注意：Android 普通应用无法真正静默安装，下载完成后会弹系统安装确认——这是安全机制。
 */
object UpdateDownloader {

    private val executor = Executors.newSingleThreadExecutor()

    /**
     * 检查更新。repo 为空则回调 null（未配置）。
     * @param onResult 回调 Release（检测到更新）或 null（无更新/未配置/失败）
     */
    fun check(context: Context, repo: String, localCode: Int, onResult: (UpdateChecker.Release?) -> Unit) {
        if (repo.isBlank()) { onResult(null); return }
        executor.execute {
            val release = try {
                val url = URL(UpdateChecker.apiUrl(repo))
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "XMHabit-UpdateChecker")
                val code = conn.responseCode
                val json = if (code == 200) {
                    BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                } else ""
                conn.disconnect()

                if (code == 200 && json.isNotBlank()) {
                    // 用列表接口挑最高版本，才能覆盖 beta（预发布）版本
                    val r = UpdateChecker.pickBest(json)
                    if (r != null && UpdateChecker.hasUpdate(r.versionCode, localCode) && r.apkUrl.isNotBlank()) r else null
                } else null
            } catch (e: Exception) {
                null
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { onResult(release) }
        }
    }

    /** 用系统下载器静默下载 APK 到公共下载目录，完成后系统通知栏可点安装。 */
    fun download(context: Context, release: UpdateChecker.Release) {
        val dm = context.getSystemService<DownloadManager>() ?: run {
            Toast.makeText(context, "下载服务不可用", Toast.LENGTH_SHORT).show()
            return
        }
        val request = DownloadManager.Request(Uri.parse(release.apkUrl)).apply {
            setTitle("XM Habit ${release.tagName}")
            setDescription("正在下载新版本")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "xmhabit-${release.tagName}.apk")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) setRequiresCharging(false)
        }
        try {
            dm.enqueue(request)
            Toast.makeText(context, "已开始下载，完成后点击通知安装", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, "下载失败：${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
