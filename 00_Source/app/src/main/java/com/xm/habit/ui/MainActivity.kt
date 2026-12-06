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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

/**
 * 底栏连点节流窗口（ms）。
 * 整屏滑动的页面转场是 280ms；120ms 内再点一次基本都是误触/连击，
 * 直接丢弃。留着不管的话，第二段转场会在第一段走了一半时插进来，
 * 用户看到的就是「刚滑到一半又往回折」的错乱感。
 */
private const val TAB_SWITCH_THROTTLE_MS = 120L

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
    /*
     * 页面转场方向（v1.22 alpha 3 重做）。
     *
     * 旧实现把方向存在 lastTabIndex 里、由 LaunchedEffect(tab) 延后更新：
     * 快速连点时两帧内 lastTabIndex 还是旧值，第二次点击的方向就判错了，
     * 于是出现「新页从右边进、旧页也从右边出」这种两张页同向滑的覆盖冲突。
     * 现在方向完全由 AnimatedContent 的 initialState / targetState 现算，
     * 永远描述真实发生的那一次切换，连点多少次都不会错。
     */
    val tabOrder = listOf("week", "today", "stats", "settings")
    // 连点节流：120ms 内的重复点击直接忽略（误触多半落在这个区间），
    // 避免一次滑动还没走完就叠上下一段，动画队列越积越乱。
    var lastTabSwitchAt by remember { mutableStateOf(0L) }
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var notesOpen by rememberSaveable { mutableStateOf(false) }

    /** 设置二级页（主题/关于等）打开中：二级页是全屏内容，底栏收起，返回设置列表时恢复。 */
    var settingsSubOpen by rememberSaveable { mutableStateOf(false) }

    /** 更新弹窗「立即更新」的一次性引路信号：直达「更新管理」二级页，被设置页消费后立即复位。 */
    var openUpdateManager by remember { mutableStateOf(false) }

    // 自动检查到的新版本：非空时弹预览窗。下载动作全部收拢在「更新管理」里
    // （用户主动选源 + 按源执行），弹窗只负责告知和引路。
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
            com.xm.habit.domain.UpdateChecker.REPO,
            localCode,
            prefs,
            // 通道开关与手动检查共用同一条判据：验证过 且 开关打开（devChannel == alpha）。
            // 只判「验证过」的话，用户开着权限却把开关关掉，仍会被推自测包。
            allowAlpha = prefs.devVerified && prefs.devChannel == "alpha",
            localTag = versionName
        )
        // notifiedVersion 防止每次启动都弹同一个版本；用户「忽略」或「更新」后都记录
        if (release != null && release.tagName != prefs.notifiedVersion) {
            updatePrompt = release
        }
    }

    updatePrompt?.let { r ->
        UpdatePromptDialog(
            release = r,
            onGoManager = {
                prefs.notifiedVersion = r.tagName
                updatePrompt = null
                // 下载源选择与执行都在更新管理面板：直接推到那个二级页，不让用户自己翻
                openUpdateManager = true
                tab = "settings"
            },
            onDismiss = {
                prefs.notifiedVersion = r.tagName
                updatePrompt = null
            }
        )
    }

    Scaffold(
        bottomBar = {
            // 设置二级页（主题、关于、更新管理等）打开时收起底栏：
            // 二级页有自己的返回栏，底部再压一条浮动胶囊既挡内容又暗示「还能切 tab」。
            if (!settingsSubOpen) XMBottomBar(
                current = tab,
                onSelect = { key ->
                    val now = android.os.SystemClock.uptimeMillis()
                    // 同一 tab 重复点不做任何事（省一次空转场），节流窗口内的快速连点也丢掉
                    if (key != tab && now - lastTabSwitchAt >= TAB_SWITCH_THROTTLE_MS) {
                        lastTabSwitchAt = now
                        tab = key
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val motion = LocalMotion.current
            val width = context.resources.displayMetrics.widthPixels
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    // 整屏滑动时关掉尺寸过渡：否则每帧都要测量两个全屏页，
                    // 叠加周视图 N 个格子重排 = 切页掉帧
                    val from = tabOrder.indexOf(initialState).coerceAtLeast(0)
                    val to = tabOrder.indexOf(targetState).coerceAtLeast(0)
                    val spec = if (motion.reduced) {
                        // 系统「移除动画」：只淡入淡出，零位移
                        fadeIn(animationSpec = tween(AppAnim.REDUCED)) togetherWith
                            fadeOut(animationSpec = tween(AppAnim.REDUCED))
                    } else {
                        // 前进：新页自右入、旧页向左出；后退：反之（空间一致）
                        AppAnim.enterHorizontal(width, forward = to >= from) togetherWith
                            AppAnim.exitHorizontal(width, forward = to >= from)
                    }
                    spec using null
                },
                label = "tabTransition"
            ) { currentTab ->
                when (currentTab) {
                    "today" -> TodayScreen(repo, onAddHabit = { editorId = "new"; editorOpen = true })
                    "stats" -> StatsScreen(repo)
                    "settings" -> SettingsScreen(
                        repo,
                        onEditHabit = { id -> editorId = id ?: "new"; editorOpen = true },
                        onOpenNotes = { notesOpen = true },
                        onSubPageChange = { settingsSubOpen = it },
                        openUpdate = openUpdateManager,
                        onConsumeOpenUpdate = { openUpdateManager = false }
                    )
                    else -> HomeScreen(
                        repo,
                        onAddHabit = { editorId = "new"; editorOpen = true },
                        onEditHabit = { id -> editorId = id; editorOpen = true }
                    )
                }
            }
        }
    }

    // 二级页：从右侧整屏滑入，关闭时向右滑出（空间一致：从哪来回收哪）
    val subWidth = LocalContext.current.resources.displayMetrics.widthPixels
    val subMotion = LocalMotion.current
    val subEnter = if (subMotion.reduced)
        fadeIn(animationSpec = tween(AppAnim.REDUCED))
    else slideInHorizontally(initialOffsetX = { subWidth }) +
        fadeIn(animationSpec = tween(AppAnim.PAGE, easing = AppAnim.fastOutSlowIn))
    val subExit = if (subMotion.reduced)
        fadeOut(animationSpec = tween(AppAnim.REDUCED))
    else slideOutHorizontally(targetOffsetX = { subWidth }) +
        fadeOut(animationSpec = tween(AppAnim.PAGE))

    AnimatedVisibility(visible = editorOpen, enter = subEnter, exit = subExit) {
        HabitEditorScreen(
            repo = repo,
            habitId = if (editorId == "new") null else editorId,
            onDone = { editorOpen = false }
        )
    }
    AnimatedVisibility(visible = notesOpen, enter = subEnter, exit = subExit) {
        NotesScreen(repo, onBack = { notesOpen = false })
    }
}

private data class NavItem(val key: String, val labelRes: Int, val icon: ImageVector)

/**
 * 底部导航：浮动胶囊栏。
 *
 * v1.22 alpha 3 按用户反馈重做：
 * 1. **删掉滑动小横条**。它压在文字上方、跟着弹簧平移，视觉上和标签抢位置，
 *    选中态交给「图标变色 + 轻微放大 + 文字变主色」已经足够；
 * 2. **整条瘦一圈**：栏高 56 → 48dp、图标 20 → 18dp、标签 labelMedium → labelSmall、
 *    图标槽 32 → 26dp，横向边距 16 → 20dp。原来那套在 6.x 寸屏上像一条面包；
 * 3. **按压不再发黑**：M3 默认 ripple 取 contentColor（onSurface = 近黑），
 *    在浅色主题下按下去就是一块墨。改成主色 10% 的淡色涟漪，反馈在但不脏。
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
    /*
     * 尺寸（v1.22 alpha 3 再瘦一档）：
     *
     * 栏高用 heightIn(min) 而不是固定 height。48dp 刚好是触控下限，
     * 但「图标槽 + 标签行高」在字体被系统放大到 1.3 倍时会超过 48dp，
     * 固定高度会直接把标签底部切掉（48 = 4 + 32 + 2 + 15 只剩 1dp 余量）。
     * 现在只保证"不低于 48dp"，内容多一点就自然撑开。
     *
     * 槽位 32 → 26dp、图标 20 → 18dp、标签 labelMedium → labelSmall，
     * 三项合起来才是"变小"的观感；只改其中一项用户是感知不到的。
     */
    val barMinHeight = Size.touch      // 48dp
    val inset = Space.x1
    val slot = 26.dp

    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = Space.x5, vertical = Space.x1)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = barMinHeight)
                .shadow(8.dp, RoundedCornerShape(Radius.pill), clip = false)
                .clip(RoundedCornerShape(Radius.pill))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            Row(
                // 不加垂直 padding：胶囊高度就交给下面每个 item 的 48dp 热区决定，
                // 这样"栏高 = 触控下限"是最省的写法，再加一圈 padding 就又胖回去了
                Modifier.fillMaxWidth().padding(horizontal = inset),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { i, item ->
                    val selected = i == index
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary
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
                        targetValue = if (selected) 1f else 0.92f,
                        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
                        label = "navIconScale"
                    )
                    val navInteraction = remember { MutableInteractionSource() }
                    val navLabel = stringResource(item.labelRes)
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = Size.touch)   // 热区恒 ≥48dp，不随字体缩放缩水
                            .clip(RoundedCornerShape(Radius.pill))
                            // 淡色涟漪：主色 10%，按下去是"回应"不是"一块墨"
                            .clickable(
                                interactionSource = navInteraction,
                                indication = androidx.compose.material3.ripple(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                )
                            ) { onSelect(item.key) }
                            .semantics { contentDescription = navLabel },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.size(slot), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(18.dp).scale(iconScale)
                            )
                        }
                        Text(
                            stringResource(item.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = labelColor
                        )
                    }
                }
            }
        }
    }
}
