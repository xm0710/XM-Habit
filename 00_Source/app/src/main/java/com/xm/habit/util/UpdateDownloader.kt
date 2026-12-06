package com.xm.habit.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.xm.habit.data.Prefs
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
import java.security.MessageDigest

/**
 * 线上更新：检查 GitHub Releases + 用户主动选源下载 + 系统包安装器安装。
 *
 * 状态机（用户规格，唯一且持久化）：无包 → 下载中 → 待安装 → 已安装/失效。
 * - 「待安装」跨进程存活：落在 [Prefs] 的 pending* 字段，启动/进面板时复核。
 * - 源三选一（[Prefs.updateSource]）：github 直链 / mirror 镜像 / browser 浏览器拉取。
 *   切换只影响下一次下载；下载中切换不生效也不打断。
 * - 校验：下载完成验大小 + SHA-256（工作流发布时追加到 Release 正文，历史版本只验大小），
 *   不过判失效，绝不拉安装器。
 * - 安装：复制到缓存目录 → FileProvider content:// → ACTION_VIEW 系统包安装器。
 *   App 自己不做任何确认框，强确认交给系统弹窗——PackageInstaller Session API
 *   在部分 OEM（VIVO 等）上「无法拉起安装」的坑就此绕开，ACTION_VIEW 是
 *   所有 ROM 都认的老路径。
 * - 后台下载完成的兜底：Toast 看不见，发一条轻量通知把用户引回来（设置里可关通知）。
 */
object UpdateDownloader {

    sealed class DownloadState {
        /** 无包：没在下载，也没有待安装的包。 */
        object Idle : DownloadState()

        /**
         * 下载中，percent 0..100（total 未知时恒为 0，UI 显示"正在连接"），
         * speedBps 为实时速度（字节/秒）。
         */
        data class Progress(
            val percent: Int, val bytes: Long, val total: Long,
            val speedBps: Long = 0
        ) : DownloadState()

        /** 待安装：包已下载并通过校验（大小 + hash），等用户触发安装。 */
        data class Ready(val file: File, val tag: String) : DownloadState()

        /** 失败：状态回退，UI 保留重试入口。 */
        data class Failed(val message: String) : DownloadState()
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
     * 决定下载完成后的分流——前台 Toast 就够，后台 Toast 看不见，发通知兜底。
     */
    @Volatile
    var appInForeground: Boolean = false
        internal set

    /** 通知渠道：下载完成提醒。 */
    const val CHANNEL_UPDATE = "update"

    /** 镜像前缀：拼在 GitHub 直链前，服务器端加速，不依赖用户本地代理。 */
    private const val MIRROR_PREFIX = "https://gh-proxy.com/"

    /** 下载完成通知的固定 id：单文件场景，固定 id 让新通知直接覆盖旧的。 */
    private const val NOTIFY_ID = 2101

    fun isDownloading(): Boolean = _state.value is DownloadState.Progress

    /** APK 落盘目录（应用私有）。 */
    private fun updateDir(context: Context) =
        File(context.filesDir, "update").apply { mkdirs() }

    /**
     * 复核「待安装」状态：启动 / 进入更新管理时调用。
     * ① pending 版本 ≤ 当前已装版本 → **已安装或被超越**：包没有存在意义，
     *    自动删文件清状态（用户规格：更新完自动清理旧安装包）；
     * ② 文件还在且大小对得上 → 状态回到 Ready；
     * ③ 丢了/大小不对 → 判失效，清掉 pending，绝不拉安装器。
     * 同时顺手清扫下载目录里的孤儿安装包与安装缓存副本（见 [sweep]）。
     */
    fun refreshPending(context: Context, prefs: Prefs) {
        synchronized(startLock) {
            if (_state.value is DownloadState.Progress) return
            val appContext = context.applicationContext
            val path = prefs.pendingPath
            if (path.isBlank()) {
                sweep(appContext, null, alsoCache = true)
                return
            }
            val f = File(path)
            // 版本比对：pending 包已经不比手机上装的版本新 = 装过了或被新版本超越
            val pendingCode = UpdateChecker.parseVersionCode(prefs.pendingTag)
            val localCode = runCatching {
                UpdateChecker.parseVersionCode(
                    appContext.packageManager
                        .getPackageInfo(appContext.packageName, 0).versionName ?: ""
                )
            }.getOrDefault(-1)
            if (pendingCode > 0 && localCode > 0 && pendingCode <= localCode) {
                f.delete()
                prefs.clearPending()
                _state.value = DownloadState.Idle
                sweep(appContext, null, alsoCache = true)
                return
            }
            if (f.exists() && (prefs.pendingSize <= 0 || f.length() == prefs.pendingSize)) {
                _state.value = DownloadState.Ready(f, prefs.pendingTag)
                // Ready 保留期间不动缓存副本：系统安装器可能正要读它
                sweep(appContext, f, alsoCache = false)
            } else {
                // 失效：不拉安装器，状态回退，损坏文件一并删掉
                f.delete()
                prefs.clearPending()
                _state.value = DownloadState.Idle
                sweep(appContext, null, alsoCache = true)
            }
        }
    }

    /**
     * 自动清扫（用户规格：更新完自动清理往期或已安装的安装包）：
     * - 下载目录里除 keep 外的所有安装包：往期版本的 xmhabit-*.apk、SAF 选包残留；
     * - 上次安装流程拷到 cacheDir/install 的临时副本——仅在 alsoCache=true
     *   （当前没有任何待安装包）时才清：Ready 期间系统安装器可能正要读它。
     * keep = null 表示当前没有任何要保留的包，全清。
     */
    private fun sweep(context: Context, keep: File?, alsoCache: Boolean) {
        runCatching {
            updateDir(context).listFiles()?.forEach {
                if (keep == null || it.absolutePath != keep.absolutePath) it.delete()
            }
            if (alsoCache) File(File(context.cacheDir, "install").apply { mkdirs() }, "update.apk").delete()
        }
    }

    /**
     * 启动时异步清理（App.onCreate 调用）：装完更新回来打开 App，
     * 旧安装包就在后台静默扫掉了，不需要用户进更新管理面板。
     */
    fun cleanupAsync(context: Context) {
        val appContext = context.applicationContext
        scope.launch(Dispatchers.IO) { refreshPending(appContext, appPrefs(appContext)) }
    }

    /**
     * 用户主动取消：停协程、删半成品、状态回 Idle。
     * 只取消下载，不动已完成的包（Ready 状态由 Ready 判定，与 cancel 无关）。
     */
    fun cancel() {
        synchronized(startLock) {
            activeJob?.cancel()
            activeJob = null
            // 只抹「下载中」的状态：Ready 是已校验的成品，不该被取消按钮碰到
            if (_state.value is DownloadState.Progress) {
                _state.value = DownloadState.Idle
            }
        }
    }

    /**
     * 检查更新（挂起函数，调用方放在自己的 IO 上下文里）。
     * @param prefs 传了就把最新 Release 的公告正文落库（即使没有新版——
     *              更新管理面板底部的「更新公告」要一直能显示最新一版说明）
     * @param allowAlpha 开发者通道**开关**打开时为 true：alpha 也参与挑选。
     *                   关闭时普通逻辑，正式版 + beta 里取最新（alpha 永远排除）。
     * @param localTag 本机版本名（如 `1.22 alpha 2`），判断「是不是同一个包」与三通道排序
     * @return 检测到的新版本；null = 无更新 / 请求失败
     */
    suspend fun check(
        repo: String,
        localCode: Int,
        prefs: Prefs? = null,
        allowAlpha: Boolean = false,
        localTag: String = ""
    ): UpdateChecker.Release? =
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
                    // 用列表接口挑最高版本，才能覆盖 beta / alpha（预发布）版本。
                    // 开发者通道是「合流后取最高」，不是「只看 alpha」——否则 alpha 转正后
                    // 用户会卡在自测包上，收不到同基线的 beta / 正式版。
                    val r = if (allowAlpha) UpdateChecker.pickBestAny(json) else UpdateChecker.pickBest(json)
                    // 公告缓存与「是否有新版」无关：只要有 Release 就同步正文
                    if (r != null && prefs != null) prefs.saveUpdateNotes(r.tagName, r.notes)
                    // 两条通道共用同一判据：正式版 > beta > alpha，且绝不降级
                    if (r != null && r.apkUrl.isNotBlank() &&
                        UpdateChecker.isUpdateAvailable(r, localCode, localTag)
                    ) r else null
                } else null
            } catch (e: Exception) {
                null
            } finally {
                // 网络异常路径也必须断开，否则连接池里挂着半死连接
                runCatching { conn?.disconnect() }
            }
        }

    /**
     * 按用户选中的源执行更新动作（点「检查更新」发现新版后由 UI 调用）。
     *
     * - browser：跳系统浏览器，App 不接管进度不监听完成，轻提示后返回。
     * - github / mirror：应用内下载，进度条在更新管理面板。
     *
     * 重复调用保护：下载中直接忽略；同版本已 Ready 也忽略（防双击重复下载）。
     */
    fun download(context: Context, release: UpdateChecker.Release, source: String) {
        if (source == "browser") {
            openInBrowser(context, release)
            return
        }
        val appContext = context.applicationContext
        synchronized(startLock) {
            val cur = _state.value
            if (cur is DownloadState.Progress) return
            if (cur is DownloadState.Ready && cur.tag == release.tagName) return

            // 换版本下载：清掉旧的待安装状态与文件（新版本取代一切）
            val prefs = appPrefs(appContext)
            val oldPending = prefs.pendingPath
            if (oldPending.isNotBlank() && prefs.pendingTag != release.tagName) {
                File(oldPending).delete()
                prefs.clearPending()
                _state.value = DownloadState.Idle
            }

            // 在 launch 之前就置位：scope.launch 是异步调度的，
            // 若等协程体里再置位，快速双击会两次都读到 Idle。
            _state.value = DownloadState.Progress(0, 0, 0)
            // 前台服务保活：下载期间进程升到前台优先级，OEM 不易杀；
            // 服务内订阅 StateFlow 映射常驻进度通知，结束/失败时自行 stopSelf。
            UpdateDownloadService.start(appContext)
            activeJob = scope.launch {
                try {
                    toast(appContext, com.xm.habit.R.string.update_toast_started)

                    // 源只取用户选的这一个，失败就失败（回退 + 重试入口），不自动换源——
                    // 源是用户挑的，擅自换等于替用户做决定。
                    val url = when (source) {
                        "mirror" -> {
                            // 镜像只对 GitHub 直链有意义，其他域不拼前缀
                            if (release.apkUrl.contains("github.com")) MIRROR_PREFIX + release.apkUrl
                            else release.apkUrl
                        }
                        else -> release.apkUrl
                    }
                    if (release.apkUrl.isBlank()) {
                        fail(appContext, appContext.getString(com.xm.habit.R.string.update_failed_bad_url))
                        return@launch
                    }

                    val dir = updateDir(appContext)
                    // 清掉旧版本的安装包，下载目录不无限膨胀
                    dir.listFiles()?.forEach {
                        if (it.name != apkName(release.tagName)) it.delete()
                    }
                    val out = File(dir, apkName(release.tagName))

                    // ---- 本地已有同版本完整包：校验通过直接进「待安装」，不重复下载 ----
                    if (out.exists() && out.length() > 0) {
                        val remoteSize = headContentLength(url)
                        val sizeOk = remoteSize == null || remoteSize == out.length()
                        val shaOk = release.sha.isBlank() || sha256(out) == release.sha
                        if (sizeOk && shaOk) {
                            currentCoroutineContext().ensureActive()
                            markReady(appContext, out, release, toastRes = com.xm.habit.R.string.update_toast_ready)
                            return@launch
                        }
                        // 大小/hash 对不上 = 半成品或损坏的旧文件，删掉重下
                        out.delete()
                    }

                    try {
                        downloadTo(url, out, release)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        // 用户取消：删掉半成品，状态已由 cancel() 置回 Idle，不当成失败。
                        // 只有还是当前任务时才删：「取消→立刻重下」后新任务在写同一个文件，
                        // 旧协程迟到的删除会把新任务的半成品干掉
                        if (activeJob === currentCoroutineContext().job) out.delete()
                        throw e
                    }

                    // 身份校验：若期间用户取消并重新下载，新任务已接管状态，旧协程不得再写
                    val self = currentCoroutineContext().job
                    if (activeJob !== self) return@launch

                    // ---- 校验：大小 + SHA-256，不过判失效，不拉安装器 ----
                    if (!verify(out, release)) {
                        out.delete()
                        fail(appContext, appContext.getString(com.xm.habit.R.string.update_invalid))
                        return@launch
                    }
                    markReady(appContext, out, release, toastRes = com.xm.habit.R.string.update_toast_ready)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // 用户取消不算失败：状态已由 cancel() 置回 Idle，原样向上抛
                    throw e
                } catch (e: Exception) {
                    // 下载失败：Toast + 状态回退，重试入口在面板上
                    val self = currentCoroutineContext().job
                    if (activeJob === self) {
                        fail(appContext, appContext.getString(com.xm.habit.R.string.update_toast_failed))
                    }
                } finally {
                    // 只有还是当前任务时才清引用：否则「取消→立刻重新下载」后，
                    // 旧协程迟到的 finally 会把新任务的 job 抹掉，cancel 从此失效
                    val self = coroutineContext.job
                    if (activeJob === self) activeJob = null
                }
            }
        }
    }

    /** APK 文件名：版本 tag 唯一对应。 */
    private fun apkName(tag: String) = "xmhabit-$tag.apk"

    /** 轻量取 Prefs：Repository 不在这个层，直接开一份读同一个 SharedPreferences 文件。 */
    private fun appPrefs(context: Context): Prefs = Prefs(context)

    /** 置失败态 + Toast。 */
    private suspend fun fail(context: Context, msgResOrText: Any) {
        synchronized(startLock) {
            _state.value = DownloadState.Failed(msgResOrText.toString())
        }
        toast(context, 0, raw = msgResOrText.toString())
    }

    /**
     * 下载完成（或本地包复用）后的收尾：持久化待安装状态 → 自动拉起系统安装器。
     * 包在 NonCancellable 里：Ready 之后被取消的话，提示全被跳过，
     * 用户看到的就是"下完了却什么都没发生"。
     *
     * 自动安装（用户规格）：校验通过后不等用户回面板点按钮，直接调 [install]。
     * 时机选在这里是因为前台服务还活着——Android 10+ 禁止纯后台进程 startActivity，
     * 但前台服务的进程享有豁免，能合法拉起系统包安装器。服务会在状态离开
     * Progress 后自行退出，所以这一步必须赶在退出前（本函数处于 Ready 置位当刻）。
     * 安装器被 OEM 拦截/无授权时，install() 内部跳系统授权页；仍失败则发通知兜底。
     */
    private suspend fun markReady(
        appContext: Context, out: File, release: UpdateChecker.Release, toastRes: Int
    ) {
        withContext(NonCancellable) {
            val prefs = appPrefs(appContext)
            prefs.pendingTag = release.tagName
            prefs.pendingSha = release.sha
            prefs.pendingSize = out.length()
            prefs.pendingPath = out.absolutePath
            synchronized(startLock) {
                _state.value = DownloadState.Ready(out, release.tagName)
            }
            toast(appContext, toastRes)
            // 自动拉起安装：前台服务存活窗口内启动系统包安装器。
            // 必须等真实结果——旧写法 install() 内部再 launch 协程、同步 return true，
            // 后台失败时兜底通知永远走不到（审查 S1）。
            val launched = launchInstaller(appContext, out)
            // 拉不起来（OEM 拦截 / 无未知来源授权 / 进程已被判定后台）：通知兜底引回面板
            if (!launched && !appInForeground) notifyReady(appContext, release.tagName)
        }
    }

    /** 校验：大小（Content-Length 已知时必须一致）+ SHA-256（release 带了才验）。 */
    private fun verify(out: File, release: UpdateChecker.Release): Boolean {
        if (out.length() <= 0) return false
        if (release.sha.isNotBlank() && sha256(out) != release.sha) return false
        return true
    }

    /** SHA-256 十六进制小写。 */
    private fun sha256(file: File): String = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    /**
     * 单源下载：写入 out，进度带速度。
     * readTimeout 兼做停滞检测：12 秒没数据就断，算失败（用户可换源重试）。
     * total 未知时按 100KB 步进刷新状态，别让 UI 一直停在"正在连接"。
     */
    private suspend fun downloadTo(url: String, out: File, release: UpdateChecker.Release) {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            // 停滞检测：直链「活着但龟速」时 12 秒收不到数据就断
            conn.readTimeout = 12000
            conn.setRequestProperty("User-Agent", "XMHabit-Updater")
            val total = conn.contentLengthLong.let { if (it > 0) it else -1L }

            conn.inputStream.use { input ->
                out.outputStream().use { fos ->
                    val buf = ByteArray(8192)
                    var read = 0L
                    var lastPercent = -1
                    var lastReported = 0L
                    // 速度采样：用跨时间片的增量算，粒度足够且不频闪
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
                            speedBps = sampleBytes * 1000 / elapsed
                            sampleBytes = 0
                            sampleStart = now
                        }
                        if (total > 0) {
                            val percent = (read * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                _state.value = DownloadState.Progress(percent, read, total, speedBps)
                            }
                        } else if (read - lastReported >= 100_000) {
                            lastReported = read
                            _state.value = DownloadState.Progress(0, read, total, speedBps)
                        }
                    }
                    fos.flush()
                }
            }

            // 下载完成先验大小：不完整 = 失效（download() 里还会再整体验一次）
            if (total > 0 && out.length() != total) throw IllegalStateException("下载不完整")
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

    /** 主线程 Toast（短轻提示，不阻塞页面）。 */
    private suspend fun toast(context: Context, resId: Int, raw: String? = null) {
        withContext(Dispatchers.Main) {
            val text = raw ?: if (resId != 0) context.getString(resId) else ""
            if (text.isNotBlank()) Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    /** 下载完成通知：点击回 App（MainActivity），安装入口在更新管理面板。 */
    private fun notifyReady(context: Context, tag: String) {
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
            // 没通知权限就发不出通知：下次进面板时 Ready 状态兜底
            return
        }
        val intent = Intent(context, MainActivity::class.java)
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
     * 浏览器拉取：跳系统浏览器直接打开 APK 直链，App 不接管下载进度不监听完成。
     *
     * 为什么留这条通道：校园网这类「活着但抖」的网络下，应用内 HttpURLConnection
     * 一断就得整包重来；浏览器/系统下载器有断点续传和系统级重试，扛得住。
     * 下载完成后用户在浏览器/下载管理里点装，或回 App 用 SAF 选包走校验链路。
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
            runCatching {
                Toast.makeText(
                    appContext,
                    appContext.getString(com.xm.habit.R.string.update_toast_browser),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        return ok
    }

    /**
     * 安装用户从下载目录选中的 APK（SAF 文件选择器返回的 content:// Uri）。
     *
     * 浏览器下载的包落在系统 Downloads，Android 13+ 应用读不到别的应用的
     * 非媒体文件，所以不搞自动扫描，直接 SAF 让用户选——零权限、全版本可用。
     * 选中后先拷到私有目录做校验（release.sha 可用时验 hash），通过才标记待安装。
     */
    fun installFromPickedUri(context: Context, uri: Uri, release: UpdateChecker.Release?) {
        val appContext = context.applicationContext
        scope.launch(Dispatchers.IO) {
            val dst = File(updateDir(appContext), "picked-update.apk")
            val ok = runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    dst.outputStream().use { input.copyTo(it) }
                } != null && dst.length() > 0
            }.getOrDefault(false)
            if (!ok) {
                fail(appContext, appContext.getString(com.xm.habit.R.string.update_pick_read_failed))
                return@launch
            }
            // SAF 选来的包同样要走校验链路：hash 或大小对不上判失效
            val shaOk = release == null || release.sha.isBlank() || sha256(dst) == release.sha
            if (!shaOk) {
                dst.delete()
                fail(appContext, appContext.getString(com.xm.habit.R.string.update_invalid))
                return@launch
            }
            if (release != null) {
                markReady(appContext, dst, release, toastRes = com.xm.habit.R.string.update_toast_ready)
            } else {
                // 没有版本信息可比对：直接进安装（老路径，用户明确选了这个文件）
                install(appContext, dst)
            }
        }
    }

    /**
     * 安装「待安装」状态的包：复制到缓存目录 → FileProvider → 系统包安装器。
     *
     * 缺「安装未知应用」授权时不弹 App 自己的解释框（用户规格：App 不做确认框，
     * 强确认交给系统），静默跳系统授权页，回来再点一次即可。
     *
     * @return true = 已发起安装流程（系统确认框即将弹出）。
     */
    fun install(context: Context, file: File): Boolean {
        val appContext = context.applicationContext
        if (!file.exists()) {
            // install() 保持同步返回（调用方是点击回调）；失败置态走协程
            scope.launch { notifyInvalid(appContext) }
            return false
        }
        if (needsUnknownSourcesGrant(appContext)) {
            // 无「未知来源」授权：跳系统授权页。这也算一次成功的「拉起」——
            // 用户授权回来后仍需再点一次安装（系统限制，不能代用户授权）。
            return requestUnknownSources(appContext)
        }
        // UI 主动点「立即安装」：异步执行，不阻塞调用方
        scope.launch(Dispatchers.IO) { launchInstaller(appContext, file) }
        return true
    }

    /** 是否缺「安装未知应用」授权（Android 8.0+ 才有这个概念）。 */
    private fun needsUnknownSourcesGrant(appContext: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()

    /** 跳系统「安装未知应用」授权页，返回是否成功拉起。 */
    private fun requestUnknownSources(appContext: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { appContext.startActivity(intent); true }.getOrDefault(false)
    }

    /**
     * 真正拉起系统安装器（可等待结果）：复制到缓存 → FileProvider → ACTION_VIEW。
     *
     * 必须返回真实结果，不能像旧实现那样「发个协程就 return true」——
     * 下载完成自动安装时，调用方要靠这个结果决定是否补一条后台通知兜底。
     *
     * 挂起运行在 IO（复制文件），只在主线程做 startActivity。
     */
    private suspend fun launchInstaller(appContext: Context, file: File): Boolean {
        if (!file.exists()) {
            notifyInvalid(appContext)
            return false
        }
        if (needsUnknownSourcesGrant(appContext)) return requestUnknownSources(appContext)

        // 复制到缓存目录（用户规格）：安装器读缓存里的临时副本，
        // 私有目录里的原件保留，安装失败/取消都不破坏待安装状态
        val dst = File(File(appContext.cacheDir, "install").apply { mkdirs() }, "update.apk")
        val copied = withContext(Dispatchers.IO) {
            runCatching {
                file.inputStream().use { input -> dst.outputStream().use { input.copyTo(it) } }
                dst.length() > 0
            }.getOrDefault(false)
        }
        if (!copied) {
            notifyInvalid(appContext)
            return false
        }

        return withContext(Dispatchers.Main) {
            val uri = FileProvider.getUriForFile(
                appContext, "${appContext.packageName}.fileprovider", dst
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK
                )
            // 个别 ROM 只认老的安装 action，失败时退一步重试
            val launched = runCatching { appContext.startActivity(intent); true }
                .getOrElse {
                    runCatching {
                        appContext.startActivity(
                            Intent(Intent.ACTION_INSTALL_PACKAGE)
                                .setDataAndType(uri, "application/vnd.android.package-archive")
                                .addFlags(
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                        Intent.FLAG_ACTIVITY_NEW_TASK
                                )
                        )
                        true
                    }.getOrDefault(false)
                }
            if (!launched) notifyInvalid(appContext)
            launched
        }
    }

    /** 包失效提示：Toast 在后台看不见，但仍保留给前台场景。 */
    private suspend fun notifyInvalid(appContext: Context) {
        fail(appContext, appContext.getString(com.xm.habit.R.string.update_invalid))
    }
}
