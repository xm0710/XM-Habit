package com.xm.habit.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.xm.habit.domain.UpdateChecker
import com.xm.habit.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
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
 * - 下载跑在进程级 [scope] 里：用户退出更新页面 / 小退到桌面都不会中断（协程不挂在 UI 生命周期上）。
 * - 进度用 [state]（StateFlow）暴露，UI 只是订阅者 —— 页面退出再回来，进度条自动接上。
 * - **直链失败或停滞自动切换镜像**（gh-proxy 前缀），下载行会提示「镜像加速中」。
 * - **下载前检查本地是否已有同版本安装包**（上次下完没装成）：大小对得上就直接复用，不重复下载。
 * - 下载完成的后续动作按前后台分流（[tryInstallOrNotify]）：
 *   前台 → 直接弹系统安装确认框；后台（小退）→ OEM 会拦「后台弹窗」，
 *   改发通知，用户点回 App 再弹确认框 + 应用内提示。
 * - Android 不允许普通应用完全静默安装（安全机制），所以「后台静默更新」的终点
 *   是系统确认框 —— 用户只需点一次「安装」。
 * - 首次安装需要「安装未知应用」授权：[installWithPermissionCheck] 供 UI 调用，
 *   缺权限时回调让界面弹解释弹窗，而不是静默跳系统设置页。
 */
object UpdateDownloader {

    sealed class DownloadState {
        /** 空闲：没在下载。 */
        object Idle : DownloadState()

        /**
         * 下载中，percent 0..100（total 未知时恒为 0，UI 显示"正在连接"），
         * speedBps 为实时速度（字节/秒），viaMirror = 当前正走镜像备选通道。
         */
        data class Progress(
            val percent: Int, val bytes: Long, val total: Long,
            val speedBps: Long = 0, val viaMirror: Boolean = false
        ) : DownloadState()

        /** 下载完成，file 为 APK 落盘路径。 */
        data class Done(val file: File, val tag: String) : DownloadState()

        /**
         * 失败。release 带回失败的版本信息：失败弹窗的「换镜像重试 / 浏览器拉取」
         * 都需要它（UI 层的 found 可能已随页面重建丢失，不能依赖）。
         */
        data class Failed(val message: String, val release: UpdateChecker.Release? = null) : DownloadState()
    }

    /** 进程级作用域：更新页面的生命周期绑不住下载，也不该绑。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state

    /** 串行化「启动下载 / 状态迁移」的判断与置位，杜绝快速双击并行下两份的竞态。 */
    private val startLock = Any()

    /** 当前下载任务：取消按钮用。 */
    private var activeJob: Job? = null

    /**
     * App 是否在前台：由 XMHabitApp 的 ActivityLifecycleCallbacks 维护。
     * 决定下载完成后的分流——前台直接弹系统安装框，后台发通知。
     */
    @Volatile
    var appInForeground: Boolean = false
        internal set

    /**
     * 「下载完成时人在后台」标记：后台发出去的通知要靠用户点回来，
     * 回到前台时若还没装，App 内再补一个安装提示小弹窗。
     */
    @Volatile
    var readyPromptPending: Boolean = false
        private set

    /** 用户处理完提示（装了/点了稍后）后由 UI 清除。 */
    fun consumeReadyPrompt() {
        readyPromptPending = false
    }

    /** 通知渠道：下载完成提醒。 */
    const val CHANNEL_UPDATE = "update"

    /** 通知/Intent 的安装动作：点通知回 App 后弹安装确认框。 */
    const val ACTION_INSTALL_UPDATE = "com.xm.habit.action.INSTALL_UPDATE"

    /** 镜像前缀：拼在 GitHub 直链前，服务器端加速，不依赖用户本地代理。 */
    private const val MIRROR_PREFIX = "https://gh-proxy.com/"

    /** 下载完成通知的固定 id：单文件场景，固定 id 让新通知直接覆盖旧的。 */
    private const val NOTIFY_ID = 2101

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
     * 应用内下载 APK（后台协程）。
     *
     * 重复调用保护：下载中直接忽略；**同版本已 Done 也忽略**（防双击重复弹安装框/通知），
     * 不同版本正常重下。重复调用保护之外，Done 的置位也走同一把锁保证原子迁移。
     *
     * 下载策略：直链优先；**失败或停滞自动换镜像重试**。
     * 停滞检测靠 readTimeout（12 秒收不到一个字节就断）——直链「活着但龟速」
     * 正是用户实际遇到的场景，只处理 IOException 会漏掉它。
     *
     * @param context 只用 applicationContext：这个引用会被进程级 scope 长期持有，
     *                传 Activity 会让它整个下载期间无法回收。
     * @param preferMirror 失败后「换镜像重试」用：镜像源排到直链前面。
     *                     应用内连直链带镜像都扛不住的网络，让浏览器/系统下载器
     *                     用它们的断点续传去拱（见 [openInBrowser]）。
     */
    fun download(context: Context, release: UpdateChecker.Release, preferMirror: Boolean = false) {
        val appContext = context.applicationContext
        synchronized(startLock) {
            val cur = _state.value
            if (cur is DownloadState.Progress) return
            if (cur is DownloadState.Done && cur.tag == release.tagName) return
            // keepFile 必须在置位 Progress 之前取：置位后 Done 就被覆盖了（复审 G2）
            val keepFile = (cur as? DownloadState.Done)?.file?.absolutePath
            // 在 launch 之前就置位：scope.launch 是异步调度的，
            // 若等协程体里再置位，快速双击会两次都读到 Idle。
            // 赋值也在锁内：否则「锁内置位 → 赋值前 cancel」会出现取消落空。
            _state.value = DownloadState.Progress(0, 0, 0)
            activeJob = scope.launch {
                try {
                    val dir = File(appContext.filesDir, "update").apply { mkdirs() }
                    // 清掉旧版本的安装包，下载目录不无限膨胀
                    dir.listFiles()?.forEach {
                        if (it.name != "xmhabit-${release.tagName}.apk" && it.absolutePath != keepFile) it.delete()
                    }
                    if (release.apkUrl.isBlank()) {
                        // Saver 恢复路径可能绕过 UpdateChecker 的空串过滤（复审 G9）
                        _state.value = DownloadState.Failed("下载地址无效，请重新检查更新", release)
                        return@launch
                    }
                    // 镜像只对 GitHub 直链有意义，其他域不拼前缀。
                    // preferMirror = 失败后「换镜像重试」：镜像排到最前面。
                    val sources = buildList {
                        if (preferMirror && release.apkUrl.contains("github.com")) add(MIRROR_PREFIX + release.apkUrl)
                        add(release.apkUrl)
                        if (!preferMirror && release.apkUrl.contains("github.com")) add(MIRROR_PREFIX + release.apkUrl)
                    }
                    val out = File(dir, "xmhabit-${release.tagName}.apk")

                    // ---- 本地已有同版本安装包（上次下完没装成）：校验大小后直接复用 ----
                    if (out.exists() && out.length() > 0) {
                        val remoteSize = sources.firstNotNullOfOrNull { headContentLength(it) }
                        if (remoteSize == null || remoteSize == out.length()) {
                            // 大小对得上（或两头都 HEAD 不出来——没网时下载也下不动，复用更合理）
                            currentCoroutineContext().ensureActive()
                            completeDownload(
                                appContext, out, release,
                                toastRes = com.xm.habit.R.string.update_reuse_toast
                            )
                            return@launch
                        }
                        // 大小不一致 = 上次的半成品/旧文件，删掉重下
                        out.delete()
                    }

                    var lastError: Exception? = null
                    var finished = false
                    for ((idx, url) in sources.withIndex()) {
                        try {
                            downloadTo(url, out, release, viaMirror = url != release.apkUrl)
                            finished = true
                            break
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            // 用户取消：删掉半成品，状态已由 cancel() 置回 Idle，不当成失败。
                            // 只有还是当前任务时才删：「取消→立刻重下」后新任务在写同一个文件，
                            // 旧协程迟到的删除会把新任务的半成品干掉（复审 S1）
                            if (activeJob === currentCoroutineContext().job) out.delete()
                            throw e
                        } catch (e: Exception) {
                            // 本源失败（含停滞超时）：删半成品换下一个源
                            lastError = e
                            if (activeJob === currentCoroutineContext().job) out.delete()
                        }
                    }

                    // 身份校验：若期间用户取消并重新下载，新任务已接管状态，旧协程不得再写
                    val self = currentCoroutineContext().job
                    if (activeJob !== self) return@launch
                    if (!finished) {
                        _state.value = DownloadState.Failed(lastError?.message ?: "下载失败", release)
                        return@launch
                    }
                    completeDownload(appContext, out, release, toastRes = com.xm.habit.R.string.update_done_installed)
                } finally {
                    // 只有还是当前任务时才清引用：否则「取消→立刻重新下载」后，
                    // 旧协程迟到的 finally 会把新任务的 job 抹掉，cancel 从此失效
                    val self = coroutineContext.job
                    if (activeJob === self) activeJob = null
                }
            }
        }
    }

    /**
     * 下载完成（或本地复用）后的收尾：置 Done、Toast、按前后台分流安装/通知。
     * 包在 NonCancellable 里：Done 之后被取消的话，Toast 和通知/安装引导全被跳过，
     * 用户看到的就是"下完了却什么都没发生"（复审 G4）。
     */
    private suspend fun completeDownload(
        appContext: Context, out: File, release: UpdateChecker.Release, toastRes: Int
    ) {
        withContext(NonCancellable) {
            synchronized(startLock) {
                _state.value = DownloadState.Done(out, release.tagName)
            }
            withContext(Dispatchers.Main) {
                Toast.makeText(appContext, appContext.getString(toastRes), Toast.LENGTH_SHORT).show()
            }
            tryInstallOrNotify(appContext, out, release)
        }
    }

    /**
     * 单源下载：写入 out，进度带 viaMirror 标注。
     * readTimeout 兼做停滞检测：12 秒没数据 → SocketTimeoutException → 上层换源。
     * total 未知时按 100KB 步进刷新状态（复审 G5），镜像切换提示也能显示出来。
     */
    private suspend fun downloadTo(
        url: String, out: File, release: UpdateChecker.Release, viaMirror: Boolean
    ) {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            // 停滞检测：直链「活着但龟速」时 12 秒收不到数据就断，换镜像
            conn.readTimeout = 12000
            conn.setRequestProperty("User-Agent", "XMHabit-Updater")
            val total = conn.contentLengthLong.let { if (it > 0) it else -1L }

            conn.inputStream.use { input ->
                out.outputStream().use { fos ->
                    val buf = ByteArray(8192)
                    var read = 0L
                    var lastPercent = -1
                    var lastReported = 0L
                    // 速度采样：用跨百分点间的增量算，粒度足够且不频闪
                    var sampleBytes = 0L
                    var sampleStart = System.currentTimeMillis()
                    var speedBps = 0L
                    while (true) {
                        // 阻塞读也要响应取消：否则 cancel 后协程会把文件下完
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        fos.write(buf, 0, n)
                        read += n
                        sampleBytes += n
                        val now = System.currentTimeMillis()
                        val elapsed = now - sampleStart
                        if (elapsed >= 400) {
                            // 太快时样本太短会抖，至少间隔 400ms 才刷新速度
                            speedBps = sampleBytes * 1000 / elapsed
                            sampleBytes = 0
                            sampleStart = now
                        }
                        if (total > 0) {
                            val percent = (read * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                _state.value = DownloadState.Progress(percent, read, total, speedBps, viaMirror)
                            }
                        } else if (read - lastReported >= 100_000) {
                            // 无 content-length：按字节步进刷新，别让 UI 一直停在"正在连接"
                            lastReported = read
                            _state.value = DownloadState.Progress(0, read, total, speedBps, viaMirror)
                        }
                    }
                    fos.flush()
                }
            }

            if (total > 0 && out.length() < total) throw IllegalStateException("下载不完整")
        } finally {
            // 网络异常路径也必须断开，否则连接池里挂着半死连接
            runCatching { conn?.disconnect() }
        }
    }

    /** HEAD 请求拿远程文件大小；失败返回 null（调用方决定降级策略）。 */
    private fun headContentLength(url: String): Long? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "HEAD"
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "XMHabit-Updater")
            conn.contentLengthLong.takeIf { it > 0 }
        } catch (e: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * 下载完成后的分流（核心：小退不打断、回来能装上）：
     * - 前台：直接走 [install]，系统确认框立即弹（后台弹窗限制不影响前台）。
     * - 后台（小退到桌面）：OEM（HyperOS 等）会拦后台拉起的系统确认框——
     *   这就是「下载完成却说请在弹出的窗口中确认安装但窗永远不来」的根因。
     *   改发通知引导用户点回 App；回来时 ON_RESUME 检测 [readyPromptPending]
     *   补弹应用内安装提示。
     */
    private fun tryInstallOrNotify(context: Context, file: File, release: UpdateChecker.Release) {
        if (appInForeground) {
            install(context, file)
        } else {
            readyPromptPending = true
            notifyReady(context, file, release.tagName)
        }
    }

    /** 下载完成通知：点击回 App（MainActivity），前台 ON_RESUME 弹安装提示。 */
    private fun notifyReady(context: Context, file: File, tag: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_UPDATE,
                    context.getString(com.xm.habit.R.string.update_notify_channel),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            // 没通知权限就发不出通知：用户回前台后 ON_RESUME 的提示兜底
            return
        }
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_INSTALL_UPDATE)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(
            context, NOTIFY_ID, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(com.xm.habit.R.string.update_notify_title))
            .setContentText(context.getString(com.xm.habit.R.string.update_notify_text, tag))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFY_ID, notification) }
    }

    /**
     * 浏览器拉取：跳系统浏览器直接打开 APK 直链。
     *
     * 为什么留这条通道：校园网这类「活着但抖」的网络下，应用内 HttpURLConnection
     * 一断就得整包重来；浏览器/系统下载器有断点续传和系统级重试，扛得住。
     * 下载完成后点浏览器通知即可装（浏览器身份发起，不受我们的权限链影响）；
     * 也可以回到 App 用 [installFromPickedUri] 选包安装。
     *
     * @return true = 已拉起浏览器。前台发起 ACTION_VIEW，不涉及「后台弹窗」限制。
     */
    fun openInBrowser(context: Context, release: UpdateChecker.Release): Boolean {
        if (release.apkUrl.isBlank()) return false
        val appContext = context.applicationContext
        val ok = runCatching {
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(release.apkUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
        if (ok) {
            Toast.makeText(
                appContext,
                appContext.getString(com.xm.habit.R.string.update_browser_hint),
                Toast.LENGTH_LONG
            ).show()
        }
        return ok
    }

    /**
     * 安装用户从下载目录选中的 APK（SAF 文件选择器返回的 content:// Uri）。
     *
     * 浏览器下载的包落在系统 Downloads，Android 13+ 应用读不到别的应用的
     * 非媒体文件，所以不搞自动扫描，直接 SAF 让用户选——零权限、全版本可用。
     * 选中的包先拷到 cache 再走统一安装链路 [installWithPermissionCheck]。
     *
     * @param onNeedPermission 缺「安装未知应用」授权时的 UI 回调（弹解释弹窗）。
     */
    fun installFromPickedUri(context: Context, uri: Uri, onNeedPermission: () -> Unit) {
        val appContext = context.applicationContext
        val canRequest = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()
        if (!canRequest) {
            onNeedPermission()
            return
        }
        scope.launch(Dispatchers.IO) {
            val dst = File(appContext.cacheDir, "picked-update.apk")
            val ok = runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    dst.outputStream().use { input.copyTo(it) }
                } != null && dst.length() > 0
            }.getOrDefault(false)
            if (ok) {
                install(appContext, dst)
            } else {
                _state.value = DownloadState.Failed(appContext.getString(com.xm.habit.R.string.update_pick_read_failed))
            }
        }
    }

    /**
     * UI 层的安装入口：缺「安装未知应用」授权时不静默跳设置页，
     * 而是回调 [onNeedPermission] 让界面先弹解释弹窗，用户点了「去授权」再跳。
     * 授权后（或已有权限）走 [install]。AppRoot 与 UpdatePanel 共用，避免两份实现漂移。
     */
    fun installWithPermissionCheck(context: Context, file: File, onNeedPermission: () -> Unit) {
        val appContext = context.applicationContext
        val canRequest = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()
        if (canRequest) {
            // 拷贝 APK 是几十 MB IO，必须离开主线程
            scope.launch(Dispatchers.IO) { install(appContext, file) }
        } else {
            onNeedPermission()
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
            val sender = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent("xmhabit.INSTALL_RESULT").setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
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
