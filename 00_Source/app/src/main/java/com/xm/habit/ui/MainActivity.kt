package com.xm.habit.ui

import android.content.Intent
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
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.xm.habit.R
import com.xm.habit.data.ImportExport
import com.xm.habit.data.Repository
import com.xm.habit.widget.ReminderScheduler

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository(this)
        val language = repo.prefs.language
        AppCompatDelegate.setApplicationLocales(
            if (language == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(language)
        )
        ReminderScheduler.reschedule(this)
        val deepLink = intent.data?.toString()
        val fileUri: Uri? = if (intent.data?.scheme == "content") intent.data else null
        setContent {
            XMHabitTheme(repo) {
                AppRoot(repo = repo, deepLink = if (fileUri != null) null else deepLink, fileUri = fileUri)
            }
        }
    }
}

@Composable
fun AppRoot(repo: Repository, deepLink: String?, fileUri: Uri? = null) {
    val prefs = repo.prefs
    val context = LocalContext.current

    if (!prefs.onboardingDone) {
        OnboardingScreen(repo, onDone = { prefs.onboardingDone = true })
        return
    }

    var tab by remember { mutableStateOf(if (prefs.startTab in listOf("week", "today", "stats", "settings")) prefs.startTab else "week") }
    var editorId by remember { mutableStateOf<String?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var notesOpen by remember { mutableStateOf(false) }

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
    }

    // 文件分享导入：content:// JSON / ZIP / CSV
    LaunchedEffect(fileUri) {
        if (fileUri == null) return@LaunchedEffect
        try {
            val name = fileUri.toString()
            val data = if (name.contains(".json", true)) {
                ImportExport.importJson(context, fileUri)
            } else {
                ImportExport.importCsvZip(context, fileUri)
            }
            repo.replaceAll(data)
            Toast.makeText(context, context.getString(R.string.imported_habits, data.habits.size), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.import_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        bottomBar = {
            XMBottomBar(current = tab, onSelect = { tab = it })
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                "today" -> TodayScreen(repo, onAddHabit = { editorId = "new"; editorOpen = true })
                "stats" -> StatsScreen(repo)
                "settings" -> SettingsScreen(
                    repo,
                    onEditHabit = { id -> editorId = id ?: "new"; editorOpen = true },
                    onOpenNotes = { notesOpen = true }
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
