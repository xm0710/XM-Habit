package com.xm.habit.ui

import android.content.Intent
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.xm.habit.R
import com.xm.habit.data.ImportExport
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import com.xm.habit.widget.ReminderScheduler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File

data class Incoming(val deepLink: String? = null, val fileUri: Uri? = null)

/** 自动检查更新的最小间隔：6 小时。手动「检查更新」不受限。 */
private const val AUTO_UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

/** 更新弹窗状态的 Saver：跨 Activity 重建保留（自动检查已节流，丢窗不会再提醒）。 */
private val updatePromptSaver = Saver<com.xm.habit.domain.UpdateChecker.Release?, List<String>>(
    save = { r -> r?.let { listOf(it.tagName, it.versionCode.toString(), it.apkUrl, it.notes) } ?: emptyList() },
    restore = {
        if (it.isEmpty()) null
        else com.xm.habit.domain.UpdateChecker.Release(it[0], it[1].toIntOrNull() ?: 0, it[2], it[3])
    }
)

class MainActivity : AppCompatActivity() {
    /**
     * 深链/分享进来的 intent 必须是可观察状态。
     * launchMode=singleTop 下 Activity 已在前台时系统会走 onNewIntent，
     * 原来只在 onCreate 里读一次 intent.data，导致通知/小组件/文件分享全部失效。
     */
    private val incoming = mutableStateOf(Incoming())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = RepoHolder.get(this)
        val language = repo.prefs.language
        AppCompatDelegate.setApplicationLocales(
            if (language == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(language)
        )
        ReminderScheduler.reschedule(this)
        incoming.value = intent.toIncoming()
        setContent {
            XMHabitTheme(repo) {
                AppRoot(
                    repo = repo,
                    deepLink = incoming.value.deepLink,
                    fileUri = incoming.value.fileUri,
                    onConsumed = { incoming.value = Incoming() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming.value = intent.toIncoming()
    }

    private fun Intent.toIncoming(): Incoming {
        val uri = data ?: return Incoming()
        return if (uri.scheme == "content") Incoming(fileUri = uri) else Incoming(deepLink = uri.toString())
    }
}

@Composable
fun AppRoot(
    repo: Repository,
    deepLink: String?,
    fileUri: Uri? = null,
    onConsumed: () -> Unit = {}
) {
    val prefs = repo.prefs
    val context = LocalContext.current

    // 必须是 Compose 状态：SharedPreferences 写入不会触发重组，
    // 原来用 `if (!prefs.onboardingDone)` 做分支，点「完成」后界面卡在引导页，杀进程才行。
    var onboarded by remember { mutableStateOf(prefs.onboardingDone) }
    if (!onboarded) {
        OnboardingScreen(repo, onDone = { onboarded = true })
        return
    }

    // rememberSaveable：旋转屏幕/进程回收后保住当前页和编辑器草稿
    var tab by rememberSaveable {
        mutableStateOf(if (prefs.startTab in listOf("week", "today", "stats", "settings")) prefs.startTab else "week")
    }
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var notesOpen by rememberSaveable { mutableStateOf(false) }

    /** 设置二级页（主题/关于等）打开中：二级页是全屏内容，底栏收起，返回设置列表时恢复。 */
    var settingsSubOpen by rememberSaveable { mutableStateOf(false) }

    /** 自动检测到的待提醒新版本：非空时弹更新预览窗。 */
    var updatePrompt by rememberSaveable(
        stateSaver = updatePromptSaver,
        key = "update_prompt"
    ) { mutableStateOf<com.xm.habit.domain.UpdateChecker.Release?>(null) }


    /** 本次进程是否已发起过自动检测：旋转/重建不重复查。 */
    var updateChecked by rememberSaveable { mutableStateOf(false) }

    /*
     * 逐层返回：子页（编辑器 / 笔记 / 设置二级页 / 统计详情）先由各自页内的
     * BackHandler 处理；这里只兜底「非本周 tab → 回到本周」，本周页再按返回才退出 App。
     * 注意顺序：本处理器在内部页之前注册，优先级更低。
     */
    BackHandler(enabled = editorOpen || notesOpen || tab != "week") {
        when {
            editorOpen -> editorOpen = false
            notesOpen -> notesOpen = false
            tab != "week" -> tab = "week"
        }
    }

    LaunchedEffect(deepLink) {
        when {
            deepLink?.contains("habit/") == true -> {
                editorId = deepLink.substringAfter("habit/").substringBefore("?").ifEmpty { "new" }
                editorOpen = true
            }
            deepLink?.contains("settings/widget-assign/") == true -> {
                // 小组件分配：打开设置页（小组件入口在其中）
                tab = "settings"
            }
        }
        if (deepLink != null) onConsumed()
    }

    // 文件分享导入：content:// JSON / ZIP / CSV
    LaunchedEffect(fileUri) {
        if (fileUri == null) return@LaunchedEffect
        // 全量读文件 + 清库重写，必须挪到 IO 线程
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val name = fileUri.toString()
                val data = if (name.contains(".json", true)) {
                    ImportExport.importJson(context, fileUri)
                } else {
                    ImportExport.importCsvZip(context, fileUri)
                }
                repo.replaceAll(data)
                data.habits.size
            }
        }
        val msg = result.fold(
            onSuccess = { context.getString(R.string.imported_habits, it) },
            onFailure = { context.getString(R.string.import_failed, it.message ?: "") }
        )
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        // 消费掉这次 intent。否则旋转/切语言重建时 onCreate 用同一个 intent 重填 incoming，
        // LaunchedEffect 再次执行同一份备份，把导入之后新增的打卡全部覆盖回去。
        onConsumed()
    }

    LaunchedEffect(Unit) {
        // 启动时自动检查更新（可在设置里关）。挂起在 IO 上，不卡启动。
        // rememberSaveable 标记：旋转/深链唤醒重建不重复发起网络请求；
        // 进程被杀后标记重置，冷启动再查一次是符合预期的。
        if (updateChecked || !prefs.autoCheckUpdate) return@LaunchedEffect
        updateChecked = true
        // 节流：两次自动检查至少间隔 6 小时。之前每次冷启动都查，
        // 有新版时一天到晚弹提醒、跳安装授权页。手动检查不受此限制。
        val now = System.currentTimeMillis()
        if (now - prefs.lastAutoUpdateCheckAt < AUTO_UPDATE_CHECK_INTERVAL_MS) return@LaunchedEffect
        prefs.lastAutoUpdateCheckAt = now
        @Suppress("DEPRECATION")
        val versionName = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        }.getOrDefault("")
        val localCode = com.xm.habit.domain.UpdateChecker.parseVersionCode(versionName)
        val release = com.xm.habit.util.UpdateDownloader.check(
            com.xm.habit.domain.UpdateChecker.REPO, localCode
        )
        // notifiedVersion 防止每次启动都弹同一个版本；用户「忽略」或「更新」后都记录
        if (release != null && release.tagName != prefs.notifiedVersion) {
            updatePrompt = release
        }
    }

    // ---- 下载完成时人在后台（小退）：回来后补弹安装提示 ----
    // 后台时 OEM 拦「后台弹窗」，系统确认框弹不出来，只能靠通知把用户引回来，
    // 前台 ON_RESUME 再补应用内提示。App 全程在前台下载时 readyPromptPending 不会置位。
    var showInstallReady by rememberSaveable { mutableStateOf(false) }
    val dlState by com.xm.habit.util.UpdateDownloader.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                com.xm.habit.util.UpdateDownloader.readyPromptPending
            ) {
                com.xm.habit.util.UpdateDownloader.consumeReadyPrompt()
                showInstallReady = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    // 安装包已在别处装掉/状态转失败时，别让旋转后的提示弹窗静默消失还占着标记
    LaunchedEffect(dlState) {
        if (dlState is com.xm.habit.util.UpdateDownloader.DownloadState.Failed) showInstallReady = false
    }

    // ---- 安装权限引导弹窗：先解释再跳系统设置，不搞"静默跳页" ----
    var installPermPrompt by rememberSaveable { mutableStateOf(false) }
    val tryInstall: (File) -> Unit = { file ->
        com.xm.habit.util.UpdateDownloader.installWithPermissionCheck(context, file) {
            installPermPrompt = true
        }
    }

    if (installPermPrompt) {
        AlertDialog(
            onDismissRequest = { installPermPrompt = false },
            title = { Text(stringResource(R.string.update_perm_title)) },
            text = { Text(stringResource(R.string.update_perm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    installPermPrompt = false
                    context.startActivity(
                        android.content.Intent(
                            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            android.net.Uri.parse("package:${context.packageName}")
                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Text(stringResource(R.string.update_perm_go)) }
            },
            dismissButton = {
                TextButton(onClick = { installPermPrompt = false }) { Text(stringResource(R.string.update_later)) }
            }
        )
    }

    if (showInstallReady && dlState is com.xm.habit.util.UpdateDownloader.DownloadState.Done) {
        val ready = dlState as com.xm.habit.util.UpdateDownloader.DownloadState.Done
        AlertDialog(
            onDismissRequest = {
                showInstallReady = false
                com.xm.habit.util.UpdateDownloader.consumeReadyPrompt()
            },
            title = { Text(stringResource(R.string.update_ready_title)) },
            text = { Text(stringResource(R.string.update_done_installed)) },
            confirmButton = {
                TextButton(onClick = {
                    showInstallReady = false
                    tryInstall(ready.file)
                }) { Text(stringResource(R.string.update_install_now)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showInstallReady = false
                    com.xm.habit.util.UpdateDownloader.consumeReadyPrompt()
                }) { Text(stringResource(R.string.update_later)) }
            }
        )
    }

    updatePrompt?.let { r ->
        // 订阅下载状态：在弹窗里直接看进度/失败，不用跳去设置页
        val dl by com.xm.habit.util.UpdateDownloader.state.collectAsState()
        AlertDialog(
            onDismissRequest = { if (dl !is com.xm.habit.util.UpdateDownloader.DownloadState.Progress) {
                prefs.notifiedVersion = r.tagName; updatePrompt = null
            } },
            title = { Text(stringResource(R.string.update_new_version_title, r.tagName)) },
            text = {
                Column {
                    when (val d = dl) {
                        is com.xm.habit.util.UpdateDownloader.DownloadState.Progress -> {
                            LinearProgressIndicator(
                                progress = { d.percent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (d.total > 0) stringResource(R.string.update_downloading, d.percent)
                                else stringResource(R.string.update_download_prepare),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        is com.xm.habit.util.UpdateDownloader.DownloadState.Failed -> {
                            Text(
                                stringResource(R.string.update_failed, d.message),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.update_browser_fallback),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        else -> {
                            if (r.notes.isNotBlank()) {
                                Text(stringResource(R.string.update_notes_title), style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    r.notes.take(500).trim(),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 10
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.update_bg_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                // 失败态给两条出路：换镜像重试 / 浏览器拉取（校园网弱网两套抗抖机制互补）。
                // release 为空（安装期错误等）时维持原有「立即更新」。
                val failed = dl as? com.xm.habit.util.UpdateDownloader.DownloadState.Failed
                val failedRelease = failed?.release
                if (failedRelease != null) {
                    Row {
                        TextButton(
                            onClick = {
                                prefs.notifiedVersion = r.tagName
                                com.xm.habit.util.UpdateDownloader.download(context, failedRelease, preferMirror = true)
                                updatePrompt = null
                            }
                        ) { Text(stringResource(R.string.update_retry_mirror)) }
                        TextButton(
                            onClick = {
                                prefs.notifiedVersion = r.tagName
                                if (com.xm.habit.util.UpdateDownloader.openInBrowser(context, failedRelease)) {
                                    updatePrompt = null
                                }
                            }
                        ) { Text(stringResource(R.string.update_browser_pull)) }
                    }
                } else {
                    val downloading = dl is com.xm.habit.util.UpdateDownloader.DownloadState.Progress
                    TextButton(
                        onClick = {
                            prefs.notifiedVersion = r.tagName
                            com.xm.habit.util.UpdateDownloader.download(context, r)
                            updatePrompt = null
                        },
                        enabled = !downloading
                    ) {
                        Text(
                            stringResource(
                                if (downloading) R.string.update_download_prepare
                                else R.string.update_install_now
                            )
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    prefs.notifiedVersion = r.tagName
                    updatePrompt = null
                }) { Text(stringResource(R.string.update_later)) }
            }
        )
    }

    Scaffold(
        bottomBar = {
            // 设置二级页（主题、关于、更新管理等）打开时收起底栏：
            // 二级页有自己的返回栏，底部再压一条浮动胶囊既挡内容又暗示「还能切 tab」。
            if (!settingsSubOpen) XMBottomBar(current = tab, onSelect = { tab = it })
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                "today" -> TodayScreen(repo, onAddHabit = { editorId = "new"; editorOpen = true })
                "stats" -> StatsScreen(repo)
                "settings" -> SettingsScreen(
                    repo,
                    onEditHabit = { id -> editorId = id ?: "new"; editorOpen = true },
                    onOpenNotes = { notesOpen = true },
                    onSubPageChange = { settingsSubOpen = it }
                )
                else -> HomeScreen(
                    repo,
                    onAddHabit = { editorId = "new"; editorOpen = true },
                    onEditHabit = { id -> editorId = id; editorOpen = true }
                )
            }
        }
    }

    if (editorOpen) {
        HabitEditorScreen(
            repo = repo,
            habitId = if (editorId == "new") null else editorId,
            onDone = { editorOpen = false }
        )
    }
    if (notesOpen) {
        NotesScreen(repo, onBack = { notesOpen = false })
    }
}

private data class NavItem(val key: String, val labelRes: Int, val icon: ImageVector)

/**
 * 底部导航：浮动胶囊栏 + 滑动指示器。
 *
 * 早先是「每个 tab 自己画圆底」：切换时圆底硬生生出现/消失、图标和文字瞬间变色，
 * 完全没有过渡，观感就是闪一下。现在改成：
 *
 * 1. 全场只有一个实心圆，用弹簧动画在四个 tab 之间平移（滑动指示器）
 * 2. 图标 tint / 文字颜色走 animateColorAsState 渐变
 * 3. 选中图标 1.0、未选中 0.86，让"选中"有落点
 *
 * 指示器是绝对定位的，所以它和图标必须共用同一个 36dp 槽位、同一个 top 偏移，
 * 否则圆和图标会错开 —— 这是这类滑动指示器最容易翻车的地方。
 */
@Composable
private fun XMBottomBar(current: String, onSelect: (String) -> Unit) {
    val items = listOf(
        NavItem("week", R.string.tab_week, Icons.Filled.GridView),
        NavItem("today", R.string.tab_today, Icons.Filled.Today),
        NavItem("stats", R.string.tab_stats, Icons.Filled.Insights),
        NavItem("settings", R.string.tab_settings, Icons.Filled.Settings)
    )
    val index = items.indexOfFirst { it.key == current }.coerceAtLeast(0)
    val barHeight = 72.dp
    val inset = Space.x1
    val slot = Size.x2 + Space.x1   // 36dp：指示器和图标共用的槽位
    val slotTop = Space.x2 + 2.dp   // 10dp：槽位相对栏顶的偏移，两边必须一致

    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = Space.x4, vertical = Space.x2)
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
                .shadow(12.dp, RoundedCornerShape(Radius.pill), clip = false)
                .clip(RoundedCornerShape(Radius.pill))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            val itemWidth = (maxWidth - inset * 2) / items.size

            // 弹簧而不是 tween：tab 间距大，线性动画会显得生硬
            val indicatorX by animateDpAsState(
                targetValue = inset + itemWidth * index + (itemWidth - slot) / 2,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "navIndicatorX"
            )

            Box(
                Modifier
                    .offset(x = indicatorX, y = slotTop)
                    .size(slot)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )

            Row(
                Modifier.fillMaxSize().padding(horizontal = inset),
                verticalAlignment = Alignment.Top
            ) {
                items.forEachIndexed { i, item ->
                    val selected = i == index
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(220),
                        label = "navIconTint"
                    )
                    val labelColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(220),
                        label = "navLabelColor"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1f else 0.86f,
                        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
                        label = "navIconScale"
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(Radius.pill))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(item.key) }
                            .padding(top = slotTop),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.size(slot), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(Size.x1).scale(iconScale)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            stringResource(item.labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = labelColor
                        )
                    }
                }
            }
        }
    }
}
