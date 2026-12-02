package com.xm.habit.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import com.xm.habit.domain.UpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * 线上更新：检查 GitHub Releases + **应用内下载 + PackageInstaller 安装**。
 *
 * 设计要点：
 * - 下载跑在进程级 [scope] 里：用户退出更新页面 / 切走 App 都不会中断（协程不挂在 UI 生命周期上）。
 * - 进度用 [state]（StateFlow）暴露，UI 只是订阅者 —— 页面退出再回来，进度条自动接上。
 * - 下载完成自动调 [install]：PackageInstaller 弹出**系统安装确认框**。
 *   Android 不允许普通应用完全静默安装（安全机制），所以「后台静默更新」的终点
 *   是系统确认框 —— 用户只需点一次「安装」，不用再拉浏览器去下载目录翻文件。
 * - 首次安装需要「安装未知应用」授权，[install] 会检测并引导跳转系统设置页。
 */
object UpdateDownloader {

    sealed class DownloadState {
        /** 空闲：没在下载。 */
        object Idle : DownloadState()

        /** 下载中，percent 0..100，speedBps 为实时速度（字节/秒）。 */
        data class Progress(val percent: Int, val bytes: Long, val total: Long, val speedBps: Long = 0) : DownloadState()

        /** 下载完成，file 为 APK 落盘路径。 */
        data class Done(val file: File, val tag: String) : DownloadState()

        /** 失败。 */
        data class Failed(val message: String) : DownloadState()
    }

    /** 进程级作用域：更新页面的生命周期绑不住下载，也不该绑。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state

    /** 串行化「启动下载」的判断与置位，杜绝快速双击并行下两份的竞态。 */
    private val startLock = Any()

    /** 当前下载任务：取消按钮用。 */
    private var activeJob: Job? = null

    fun isDownloading(): Boolean = _state.value is DownloadState.Progress

    /**
     * 用户主动取消：停协程、删半成品、状态回 Idle。
     * 协程体里以 CancellationException 区分「取消」与「失败」，不弹错误。
     */
    fun cancel() {
        synchronized(startLock) {
            activeJob?.cancel()
            activeJob = null
            // 只抹「下载中」的状态：若已 Done 且正在走安装提交，
            // 系统确认框马上会弹，把状态抹成 Idle 反而让用户看到"无状态却有安装框"
            if (_state.value is DownloadState.Progress) {
                _state.value = DownloadState.Idle
            }
        }
    }

    /**
     * 检查更新（挂起函数，调用方放在自己的 IO 上下文里）。
     * @return 检测到的新版本；null = 无更新 / 请求失败
     */
    suspend fun check(repo: String, localCode: Int): UpdateChecker.Release? =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = URL(UpdateChecker.apiUrl(repo)).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "XMHabit-UpdateChecker")
                val code = conn.responseCode
                val json = if (code == 200) {
                    BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                } else ""

                if (code == 200 && json.isNotBlank()) {
                    // 用列表接口挑最高版本，才能覆盖 beta（预发布）版本
                    val r = UpdateChecker.pickBest(json)
                    if (r != null && UpdateChecker.hasUpdate(r.versionCode, localCode) && r.apkUrl.isNotBlank()) r else null
                } else null
            } catch (e: Exception) {
                null
            } finally {
                // 网络异常路径也必须断开，否则连接池里挂着半死连接
                runCatching { conn?.disconnect() }
            }
        }

    /**
     * 应用内下载 APK（后台协程）。重复调用直接忽略，避免同一条链接并行下两份。
     *
     * @param context 只用 applicationContext：这个引用会被进程级 scope 长期持有，
     *                传 Activity 会让它整个下载期间无法回收。
     */
    fun download(context: Context, release: UpdateChecker.Release) {
        val appContext = context.applicationContext
        synchronized(startLock) {
            if (_state.value is DownloadState.Progress) return
            // 在 launch 之前就置位：scope.launch 是异步调度的，
            // 若等协程体里再置位，快速双击会两次都读到 Idle。
            // 赋值也在锁内：否则「锁内置位 → 赋值前 cancel」会出现取消落空。
            _state.value = DownloadState.Progress(0, 0, 0)
            activeJob = scope.launch {
            val dir = File(appContext.filesDir, "update").apply { mkdirs() }
            // 清掉旧版本的安装包，下载目录不无限膨胀
            val keepFile = (_state.value as? DownloadState.Done)?.file?.absolutePath
            dir.listFiles()?.forEach {
                if (it.name != "xmhabit-${release.tagName}.apk" && it.absolutePath != keepFile) it.delete()
            }
            val out = File(dir, "xmhabit-${release.tagName}.apk")
            var conn: HttpURLConnection? = null
            try {
                conn = URL(release.apkUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.setRequestProperty("User-Agent", "XMHabit-Updater")
                val total = conn.contentLengthLong.let { if (it > 0) it else -1L }

                conn.inputStream.use { input ->
                    out.outputStream().use { fos ->
                        val buf = ByteArray(8192)
                        var read = 0L
                        var lastPercent = -1
                        // 速度采样：用跨百分点间的增量算，粒度足够且不频闪
                        var sampleBytes = 0L
                        var sampleStart = System.currentTimeMillis()
                        var speedBps = 0L
                        while (true) {
                            // 阻塞读也要响应取消：否则 cancel 后协程会把文件下完
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            fos.write(buf, 0, n)
                            read += n
                            sampleBytes += n
                            if (total > 0) {
                                val percent = (read * 100 / total).toInt()
                                if (percent != lastPercent) {
                                    val now = System.currentTimeMillis()
                                    val elapsed = now - sampleStart
                                    if (elapsed >= 400) {
                                        // 太快时样本太短会抖，至少间隔 400ms 才刷新速度
                                        speedBps = sampleBytes * 1000 / elapsed
                                        sampleBytes = 0
                                        sampleStart = now
                                    }
                                    lastPercent = percent
                                    _state.value = DownloadState.Progress(percent, read, total, speedBps)
                                }
                            }
                        }
                        fos.flush()
                    }
                }

                if (total > 0 && out.length() < total) throw IllegalStateException("下载不完整")

                ensureActive() // 取消瞬间不再覆盖为 Done
                _state.value = DownloadState.Done(out, release.tagName)
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, appContext.getString(com.xm.habit.R.string.update_done_installed), Toast.LENGTH_LONG).show()
                }
                // 下载完直接进安装流程；缺授权时 install 内部会跳系统设置页
                install(appContext, out)
            } catch (e: kotlinx.coroutines.CancellationException) {
                // 用户取消：删掉半成品，状态已由 cancel() 置回 Idle，不当成失败
                out.delete()
                throw e
            } catch (e: Exception) {
                // 只清下载阶段的半成品；安装阶段失败时 APK 已完整，保留给「重新安装」
                if (_state.value !is DownloadState.Done) out.delete()
                _state.value = DownloadState.Failed(e.message ?: "")
                } finally {
                    // 只有还是当前任务时才清引用：否则「取消→立刻重新下载」后，
                    // 旧协程迟到的 finally 会把新任务的 job 抹掉，cancel 从此失效
                    val self = coroutineContext.job
                    if (activeJob === self) activeJob = null
                    runCatching { conn?.disconnect() }
                }
            }
        }
    }

    /**
     * PackageInstaller 应用内安装。
     *
     * @return true = 已提交安装（系统确认框即将弹出）；
     *         false = 缺「安装未知应用」授权（已跳授权页），或提交失败。
     */
    fun install(context: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return false
        }
        if (!file.exists()) {
            // Done 引用的 APK 可能被新一轮下载的清理删掉：直接给可读提示而不是抛异常
            _state.value = DownloadState.Failed("安装包已被清理，请重新下载")
            return false
        }
        val installer = context.packageManager.packageInstaller
        val sessionId = try {
            installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        } catch (e: Exception) {
            _state.value = DownloadState.Failed(e.message ?: "无法创建安装会话")
            return false
        }
        val session = try {
            installer.openSession(sessionId)
        } catch (e: Exception) {
            _state.value = DownloadState.Failed(e.message ?: "无法打开安装会话")
            return false
        }
        var committed = false
        try {
            session.openWrite("xmhabit.apk", 0, -1).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // 结果广播没有接收方也无所谓：确认框照弹，用户取消就取消
            val sender = android.app.PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent("xmhabit.INSTALL_RESULT").setPackage(context.packageName),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE
            ).intentSender
            session.commit(sender)
            committed = true
        } catch (e: Exception) {
            // 提交失败必须 abandon 释放会话，否则一直占用 PackageInstaller（直到重启）
            runCatching { session.abandon() }
            _state.value = DownloadState.Failed(e.message ?: "安装失败")
        } finally {
            // close 只释放本地资源：commit 成功后由系统接管会话，abandon 才是取消
            runCatching { session.close() }
        }
        return committed
    }
}
