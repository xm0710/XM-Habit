package com.xm.habit.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.xm.habit.R
import com.xm.habit.data.ImportExport
import com.xm.habit.data.Repository

private const val SUB_HABITS = "manage_habits"
private const val SUB_THEMES = "themes"
private const val SUB_WEEKSTART = "week_start"
private const val SUB_LANGUAGE = "language"
private const val SUB_REMINDERS = "reminders"
private const val SUB_DATA = "data"
private const val SUB_WIDGETS = "widgets"
private const val SUB_ABOUT = "about"
private const val SUB_NOTES = "notes"
private const val SUB_UPDATE = "update"
private const val SUB_APPNAME = "appname"

/** 项目主页：设置 → 关于里提供「去 Star」和「分享」两个入口，纯 Intent 打开/分享，不引入联网代码。 */
private const val GITHUB_URL = "https://github.com/xm0710/XM-Habit"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repo: Repository,
    onEditHabit: (String?) -> Unit,
    onOpenNotes: () -> Unit,
    onSubPageChange: (Boolean) -> Unit = {},
    /** 一次性事件：更新弹窗点「立即更新」后直达更新管理二级页 */
    openUpdate: Boolean = false,
    onConsumeOpenUpdate: () -> Unit = {}
) {
    val version by repo.version.collectAsState()
    val context = LocalContext.current
    // rememberSaveable：切语言会触发 Activity 重建，普通 remember 会丢掉二级页位置
    var sub by rememberSaveable { mutableStateOf<String?>(null) }

    // 二级页先返回上一级（逐层返回）
    BackHandler(enabled = sub != null) { sub = null }

    // 弹窗引路：打开更新管理二级页，立刻消费掉事件。
    // 不消费的话，用户在二级页里返回、切走 tab 再切回来，会被这个残留信号强行再推进一次。
    LaunchedEffect(openUpdate) {
        if (openUpdate) {
            sub = SUB_UPDATE
            onConsumeOpenUpdate()
        }
    }

    // 二级页开关上报给 AppRoot：二级页收起底部导航栏，返回设置列表时恢复
    LaunchedEffect(sub) { onSubPageChange(sub != null) }

    val entries = listOf(
        SUB_HABITS to R.string.manage_habits,
        SUB_THEMES to R.string.themes,
        SUB_WEEKSTART to R.string.week_start,
        SUB_LANGUAGE to R.string.language,
        SUB_REMINDERS to R.string.reminders,
        SUB_DATA to R.string.data,
        SUB_WIDGETS to R.string.widgets,
        SUB_NOTES to R.string.notes,
        SUB_UPDATE to R.string.check_update,
        SUB_APPNAME to R.string.app_name_label,
        SUB_ABOUT to R.string.about
    )

    /*
     * 设置列表 ⇄ 二级页补转场（用户反馈「设置没有进入二级动画」）。
     *
     * 和主 tab / 统计详情同一套空间语义：二级页自右整屏推入，返回时整屏退出，
     * 列表页只在原地让位。旧实现是 `if (sub != null) { ...; return }` 直接换页面，
     * 点进去"啪"一下就变了，层级感全靠底栏突然消失来提示。
     *
     * AnimatedContent 的 key 用 sub（String），不要传内容数据：
     * 传对象的话任何数据变化都会被当成"换了一页"，转场反复重播。
     *
     * 注意「笔记」不是设置内的二级页，它是 App 层的全屏页（NotesScreen）。
     * 所以点击时直接把 SUB_NOTES 分流出去，绝不让它进 sub——
     * 否则 AnimatedContent 会先渲染一帧空的笔记页、再被置回 null，闪一下白。
     */
    val subWidth = LocalContext.current.resources.displayMetrics.widthPixels
    val motion = LocalMotion.current
    AnimatedContent(
        targetState = sub,
        transitionSpec = {
            val opening = targetState != null
            val enter = if (motion.reduced) {
                fadeIn(animationSpec = tween(AppAnim.REDUCED))
            } else if (opening) {
                slideInHorizontally(initialOffsetX = { subWidth }) +
                    fadeIn(animationSpec = tween(AppAnim.PAGE))
            } else {
                fadeIn(animationSpec = tween(AppAnim.PAGE))
            }
            val exit = if (motion.reduced) {
                fadeOut(animationSpec = tween(AppAnim.REDUCED))
            } else if (opening) {
                fadeOut(animationSpec = tween(AppAnim.PAGE))
            } else {
                slideOutHorizontally(targetOffsetX = { subWidth }) +
                    fadeOut(animationSpec = tween(AppAnim.PAGE))
            }
            (enter togetherWith exit) using null
        },
        label = "settingsSub"
    ) { current ->
        if (current != null) {
            val titleRes = entries.firstOrNull { it.first == current }?.second ?: R.string.settings
            Scaffold(
                topBar = {
                    CenterAlignedTopAppBar(
                        title = { Text(stringResource(titleRes)) },
                        navigationIcon = { IconButton(onClick = { sub = null }) { Text("←") } }
                    )
                }
            ) { padding ->
                Column(Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState())) {
                    when (current) {
                        SUB_HABITS -> ManageHabits(repo, onEditHabit)
                        SUB_THEMES -> Themes(repo)
                        SUB_WEEKSTART -> WeekStart()
                        SUB_LANGUAGE -> Language(repo)
                        SUB_REMINDERS -> Reminders(repo)
                        SUB_DATA -> DataPanel(repo)
                        SUB_WIDGETS -> Widgets(repo)
                        SUB_UPDATE -> UpdatePanel(repo)
                        SUB_APPNAME -> AppNamePanel(repo)
                        SUB_ABOUT -> About(repo)
                    }
                }
            }
        } else {
            SettingsListColumn(
                repo = repo,
                entries = entries,
                versionText = appVersionName(),
                // 笔记是 App 层全屏页，不进 sub（见上方注释），这里直接分流
                onOpen = { key -> if (key == SUB_NOTES) onOpenNotes() else sub = key }
            )
        }
    }
}

/**
 * 设置列表（一级页）。
 *
 * 从 [SettingsScreen] 里抽出来是为了能塞进 AnimatedContent 的分支里：
 * 转场需要「列表」和「二级页」是两个可独立组合的 siblings，
 * 内联成 if/return 的话动画根本挂不上。
 *
 * 图标 / 右侧值预览都按 [entries] 的 key 查，缺省回落 Settings 图标与空值。
 */
@Composable
private fun SettingsListColumn(
    repo: Repository,
    entries: List<Pair<String, Int>>,
    versionText: String,
    onOpen: (String) -> Unit
) {
    val context = LocalContext.current
    // 订阅 version：习惯数量、主题名变化后这里要立即重算
    val version by repo.version.collectAsState()
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screenH, vertical = Space.x3)
    ) {
        Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(Space.x4))

        val groups = listOf(
            listOf(SUB_THEMES, SUB_APPNAME, SUB_LANGUAGE, SUB_WEEKSTART, SUB_REMINDERS, SUB_WIDGETS, SUB_NOTES),
            listOf(SUB_HABITS, SUB_DATA, SUB_UPDATE),
            listOf(SUB_ABOUT)
        )
        val icons = mapOf(
            SUB_THEMES to Icons.Filled.Palette,
            SUB_APPNAME to Icons.Filled.Badge,
            SUB_LANGUAGE to Icons.Filled.Translate,
            SUB_WEEKSTART to Icons.Filled.CalendarMonth,
            SUB_REMINDERS to Icons.Filled.Notifications,
            SUB_WIDGETS to Icons.Filled.Widgets,
            SUB_NOTES to Icons.Filled.EditNote,
            SUB_HABITS to Icons.Filled.Checklist,
            SUB_DATA to Icons.Filled.SyncAlt,
            SUB_UPDATE to Icons.Filled.SystemUpdateAlt,
            SUB_ABOUT to Icons.Filled.Favorite
        )

        // 右侧值预览：让每行都有信息量，而不是空着一条箭头。
        // 涉及数字的文案走带占位符的字符串，避免英文/其他语言下露出中文量词。
        val values = mapOf(
            SUB_THEMES to stringResource(palette(currentThemeName(repo)).labelRes),
            SUB_APPNAME to AppAlias.label(context, repo.prefs.appAlias),
            SUB_LANGUAGE to languageLabel(repo.prefs.language),
            SUB_WEEKSTART to stringResource(R.string.monday),
            SUB_WIDGETS to stringResource(R.string.widgets_count, 5),
            // remember(version) 里读一次：既拿到最新数量，也注册快照依赖（归档后回到设置页立即更新）
            SUB_HABITS to stringResource(R.string.habits_count, remember(version) { repo.habits(true).size })
        )

        groups.forEach { group ->
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(Radius.lg),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Column(Modifier.padding(Space.x1)) {
                    group.forEachIndexed { idx, key ->
                        val labelRes = entries.first { it.first == key }.second
                        SettingsRow(
                            icon = icons[key] ?: Icons.Filled.Settings,
                            label = stringResource(labelRes),
                            value = values[key],
                            onClick = { onOpen(key) }
                        )
                        if (idx < group.lastIndex) {
                            // 分隔线与文字左边缘对齐：4(卡片内边距) + 12(行内边距) + 32(图标) + 12(间距)
                            Box(
                                Modifier
                                    .padding(start = Space.x1 + Space.x3 + Size.x2 + Space.x3)
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Tone.hairline)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(Space.x2))
        }

        Spacer(Modifier.height(Space.x2))
        Text(
            stringResource(R.string.about_version, versionText),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = Tone.muted
        )
    }
}

/** 设置行：32dp 图标容器（同心圆角）+ 标题 + 右侧值 + 箭头。 */
@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String?,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(concentric(Radius.lg, Space.x1)))
            .clickable(onClick = onClick)
            .padding(horizontal = Space.x3, vertical = Space.x2 + Space.x1),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(Size.x2)
                .clip(RoundedCornerShape(concentric(Radius.lg, Space.x1)))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Size.x0)
            )
        }
        Spacer(Modifier.width(Space.x3))
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (!value.isNullOrBlank()) {
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = Tone.muted,
                maxLines = 1
            )
            Spacer(Modifier.width(Space.x1))
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = Tone.muted,
            modifier = Modifier.size(Size.x1)
        )
    }
}

/** 读取当前安装包的 versionName，供设置页底部与「关于」使用。 */
@Composable
private fun appVersionName(): String {
    val context = LocalContext.current
    return remember {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }
}

/**
 * 语言名。
 *
 * 只保留真的有资源的选项：`values-en` 从未存在（选 English 实际回落到中文），
 * `values-de` 只有 4 条。列表里出现选不动的语言，比不提供多语言更糟。
 * 旧版本存过的 en/de 统一按中文处理。
 */
private fun normalizedLanguage(code: String): String = if (code == "system") "system" else "zh"

@Composable
private fun languageLabel(code: String): String = when (normalizedLanguage(code)) {
    "system" -> stringResource(R.string.system_default)
    else -> stringResource(R.string.chinese)
}

@Composable
private fun Language(repo: Repository) {
    val current = normalizedLanguage(repo.prefs.language)
    SettingCard {
        SettingRow(
            icon = Icons.Filled.Translate,
            label = stringResource(R.string.language)
        ) {
            RowSelectGroup(
                options = listOf(
                    "zh" to stringResource(R.string.chinese),
                    "system" to stringResource(R.string.system_default)
                ),
                current = current
            ) { code ->
                repo.prefs.language = code
                AppCompatDelegate.setApplicationLocales(
                    if (code == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(code)
                )
                repo.changed()
            }
        }
    }
    Spacer(Modifier.height(Space.x2))
    Text(stringResource(R.string.language_note), style = MaterialTheme.typography.bodySmall, color = Tone.muted)
}

/**
 * 设置二级页的统一样式层（参考用户提供的浮层卡片风格）：
 * 每行 = 左侧「图标 + 标签」，右侧操作控件（单选组 / 开关 / 按钮 / 值）。
 * 各二级页只负责业务逻辑，视觉全部走这里。
 */

/** 浮层卡片容器：圆角实底，行与行之间用细分隔线区隔。 */
@Composable
private fun SettingCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), content = content)
    }
}

/** 统一行：左图标 + 标签，右操作控件。 */
@Composable
private fun SettingRow(
    icon: ImageVector?,
    label: String,
    right: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        right()
    }
}

/** 行内单选组（参考图：语言 / 启动模式那种「右对齐圆形单选 + 标签」）。 */
@Composable
private fun RowSelectGroup(
    options: List<Pair<String, String>>,
    current: String,
    onPick: (String) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        options.forEach { (key, label) ->
            Row(
                Modifier.clickable { onPick(key) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = current == key, onClick = { onPick(key) })
                Text(label, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** 标签在上、单选组在下的选项块：选项较多或窄屏时用（小组件外观三组）。 */
@Composable
private fun SettingChoiceBlock(
    label: String,
    options: List<Pair<String, String>>,
    current: String,
    onPick: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
        RowSelectGroup(options, current, onPick)
    }
}

@Composable
private fun RowLabel(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)

@Composable
private fun ManageHabits(repo: Repository, onEditHabit: (String?) -> Unit) {
    val version by repo.version.collectAsState()
    val habits = remember(version) { repo.habits(true) }
    SettingCard {
        Button(onClick = { onEditHabit(null) }, Modifier.fillMaxWidth().padding(vertical = 4.dp).pressScale()) { Text(stringResource(R.string.add_habit)) }
        habits.forEach { h ->
            SettingRow(icon = Icons.Filled.Checklist, label = "${h.icon ?: ""} ${h.name}${if (h.archivedAt != null) "（${stringResource(R.string.archive)}）" else ""}") {
                TextButton(onClick = { onEditHabit(h.id) }) { Text(stringResource(R.string.edit_habit)) }
                TextButton(onClick = { repo.archiveHabit(h.id, h.archivedAt == null) }) {
                    Text(stringResource(if (h.archivedAt == null) R.string.archive else R.string.restore))
                }
            }
        }
        if (habits.isEmpty()) {
            Text(stringResource(R.string.no_active_habits), style = MaterialTheme.typography.bodySmall, color = Tone.muted)
        }
    }
}

@Composable
private fun Themes(repo: Repository) {
    // 读取订阅后的主题名：切换后本列表与全局配色都会立即重组
    val current = currentThemeName(repo)

    // 分类 = 容器，主题 = 元素（A={x,y,z}）：点分类标题展开/收起该分类下的颜色。
    // 默认展开 —— 收起会把当前选中的主题藏起来，用户找不到自己选了什么。
    // rememberSaveable：旋转屏幕后展开状态不回弹。
    var expandedList by rememberSaveable {
        mutableStateOf(THEME_CATEGORIES.map { true })
    }

    THEME_CATEGORIES.forEachIndexed { ci, category ->
        val open = expandedList.getOrElse(ci) { true }
        // 箭头随展开/收起旋转 180°，给一个可见的反馈
        val arrowAngle by animateFloatAsState(
            targetValue = if (open) 180f else 0f,
            label = "themeCategoryArrow$ci"
        )

        // 分类标题行：整行可点，切换展开/收起
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                    // 写入也做防御：若未来增删分类而进程恢复出旧长度的 saved state，
                    // 直接 it[ci] 会越界崩潰；与读取侧的 getOrElse 保持同构。
                    expandedList = List(THEME_CATEGORIES.size) { i ->
                        if (i == ci) !open else expandedList.getOrElse(i) { true }
                    }
                }
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(category.labelRes),
                style = MaterialTheme.typography.titleSmall,
                color = Tone.muted,
                modifier = Modifier.weight(1f)
            )
            // 分类收起时这里藏了全部主题，标题行必须有选中指示，
            // 否则用户不知道自己选的是哪个。
            if (category.palettes.any { it.name == current }) {
                Text("✓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = Tone.muted,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(arrowAngle)
            )
        }

        // 展开/收起动画：垂直展开 + 淡入淡出，避免生硬的瞬间出现/消失。
        // 外层固定 4dp 底边距：收起瞬间列表高度归零，不给底部留间距会视觉跳一下。
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.padding(bottom = 4.dp),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column {
                category.palettes.forEach { p ->
                    val selected = current == p.name
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.surface
                            )
                            .then(
                                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                else Modifier.border(1.dp, Tone.hairline, RoundedCornerShape(12.dp))
                            )
                            .clickable { repo.prefs.theme = p.name; repo.changed() }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 色板方块：选中的加粗描边
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(p.primary)
                                .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp)) else Modifier)
                        )
                        Spacer(Modifier.width(12.dp))
                        RowLabel(stringResource(p.labelRes), Modifier.weight(1f))
                        if (selected) Text("✓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.theme_applied_hint), style = MaterialTheme.typography.bodySmall, color = Tone.muted)
}

@Composable
private fun WeekStart() {
    SettingCard {
        SettingRow(icon = Icons.Filled.CalendarMonth, label = stringResource(R.string.week_start_fixed)) {
            Text("✓", color = MaterialTheme.colorScheme.primary)
        }
        SettingRow(icon = null, label = stringResource(R.string.monday)) {
            Text("✓", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Reminders(repo: Repository) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(repo.prefs.remindersEnabled) }

    // targetSdk 35（Android 13+）：POST_NOTIFICATIONS 是运行时权限。
    // 以前从未请求过，闹钟照常触发但 notify() 被系统静默丢弃，提醒等于没开。
    val hasPermission = if (Build.VERSION.SDK_INT >= 33) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            // 旧版本已打开提醒但没权限的用户，点提示授权后必须立刻落库+重排，
            // 否则还得再点一次「保存」才生效，很容易被当成没用。
            enabled = true
            repo.prefs.remindersEnabled = true
            com.xm.habit.widget.ReminderScheduler.reschedule(context)
            repo.changed()
        } else {
            Toast.makeText(context, R.string.notification_permission_denied, Toast.LENGTH_LONG).show()
        }
    }

    SettingCard {
        SettingRow(icon = Icons.Filled.Notifications, label = stringResource(R.string.daily_reminders)) {
            Switch(
                checked = enabled,
                onCheckedChange = { want ->
                    if (want && !hasPermission && Build.VERSION.SDK_INT >= 33) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        enabled = want
                        // 即时落库：用户点开关的心理预期是马上生效，等「保存」会被当成没用
                        repo.prefs.remindersEnabled = want
                        com.xm.habit.widget.ReminderScheduler.reschedule(context)
                        repo.changed()
                    }
                }
            )
        }
        if (!hasPermission) {
            Text(
                stringResource(R.string.notification_permission_required),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
    var quietStart by remember { mutableStateOf(repo.prefs.quietStart) }
    var quietEnd by remember { mutableStateOf(repo.prefs.quietEnd) }
    OutlinedTextField(value = quietStart, onValueChange = { quietStart = it }, label = { Text(stringResource(R.string.quiet_from)) }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = quietEnd, onValueChange = { quietEnd = it }, label = { Text(stringResource(R.string.quiet_until)) }, modifier = Modifier.fillMaxWidth())
    Button(onClick = {
        repo.prefs.remindersEnabled = enabled
        repo.prefs.quietStart = quietStart
        repo.prefs.quietEnd = quietEnd
        com.xm.habit.widget.ReminderScheduler.reschedule(context)
        repo.changed()
    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }

    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.per_habit_reminders), style = MaterialTheme.typography.titleMedium)
    repo.habits(false).forEach { habit ->
        var time by remember(habit.id) { mutableStateOf(habit.reminderTime ?: "") }
        OutlinedTextField(value = time, onValueChange = { time = it }, label = { Text(habit.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { repo.saveHabit(habit.copy(reminderTime = time.ifBlank { null })) }) { Text(stringResource(R.string.save) + " ${habit.name}") }
    }
}

@Composable
private fun DataPanel(repo: Repository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val jsonExported = stringResource(R.string.json_exported)
    val csvExported = stringResource(R.string.csv_exported)
    val importedMsg = stringResource(R.string.imported_habits)
    val importFailed = stringResource(R.string.import_failed)
    val exportFailed = stringResource(R.string.export_failed)

    // 导出/导入是全量查库 + 序列化 + 文件读写，绝不能跑在 UI 线程，
    // 几千行数据就足以让界面卡死甚至 ANR。
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ImportExport.exportJson(context, uri, repo.exportData()) }.isSuccess
            }
            Toast.makeText(context, if (ok) jsonExported else exportFailed.format(""), Toast.LENGTH_SHORT).show()
        }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ImportExport.exportCsvZip(context, uri, repo.exportData()) }.isSuccess
            }
            Toast.makeText(context, if (ok) csvExported else exportFailed.format(""), Toast.LENGTH_SHORT).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = uri.toString()
                    val data = if (name.contains(".json", true)) {
                        ImportExport.importJson(context, uri)
                    } else {
                        ImportExport.importCsvZip(context, uri)
                    }
                    repo.replaceAll(data)
                    data.habits.size
                }
            }
            val msg = result.fold(
                onSuccess = { importedMsg.format(it) },
                onFailure = { importFailed.format(it.message ?: "") }
            )
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
    var confirmClear by remember { mutableStateOf(false) }

    Text(
        stringResource(R.string.backup_not_included),
        style = MaterialTheme.typography.labelSmall,
        color = Tone.muted
    )
    Spacer(Modifier.height(Space.x1))
    SettingCard {
        Button(onClick = { exportJson.launch("xmhabit-export.json") }, Modifier.fillMaxWidth().pressScale()) { Text(stringResource(R.string.export_json)) }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { exportCsv.launch("xmhabit-export.zip") }, Modifier.fillMaxWidth().pressScale()) { Text(stringResource(R.string.export_csv_zip)) }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { importLauncher.launch(arrayOf("application/json", "application/zip", "text/csv", "*/*")) }, Modifier.fillMaxWidth().pressScale()) { Text(stringResource(R.string.import_backup)) }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = { confirmClear = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.delete_all_data)) }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.delete_everything)) },
            text = { Text(stringResource(R.string.delete_everything_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    // 清 7 张表 + 事务写，和导入一样不能压在主线程
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            repo.replaceAll(com.xm.habit.data.BackupData())
                        }
                        confirmClear = false
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun Widgets(repo: Repository) {
    var showCount by remember { mutableStateOf(repo.prefs.showCountOnWidget) }
    var bg by remember { mutableStateOf(repo.prefs.widgetBg) }
    var font by remember { mutableStateOf(repo.prefs.widgetFont) }
    var spacing by remember { mutableStateOf(repo.prefs.widgetSpacing) }
    var dirty by remember { mutableStateOf(false) }

    SettingCard {
        SettingRow(icon = Icons.Filled.Widgets, label = stringResource(R.string.show_count_widgets)) {
            Switch(checked = showCount, onCheckedChange = { showCount = it; dirty = true })
        }
        // 三个选项组较宽，窄屏放不下「行右」布局：标签在上、选项在下一行。
        // v1.22 alpha 3：材质从 4 个收成 3 个——「高斯模糊」和「纯色」底层是同一段
        // setColorFilter 染色（RemoteViews 拿不到真模糊壁纸），肉眼几乎分不出来，
        // 用户看到「3 种材质 4 个按钮」正是这个原因。
        SettingChoiceBlock(stringResource(R.string.widget_bg_style), listOf(
            "solid" to stringResource(R.string.widget_bg_solid),
            "frosted" to stringResource(R.string.widget_bg_frosted),
            "glass" to stringResource(R.string.widget_bg_glass)
        ), bg) { bg = it; dirty = true }
        if (bg == "glass") {
            Spacer(Modifier.height(6.dp))
            // 这条说明是全应用最长的一段文字（80+ 字），走 Markdown 渲染：
            // 原文是一整块，读起来窒息；用列表拆成「取图 → 烘焙 → 重烘」三步。
            MarkdownText(
                stringResource(R.string.widget_glass_hint),
                bodyStyle = MaterialTheme.typography.bodySmall,
                bodyColor = Tone.muted
            )
        }
        SettingChoiceBlock(stringResource(R.string.widget_font_size), listOf(
            "small" to stringResource(R.string.font_small),
            "normal" to stringResource(R.string.font_normal),
            "large" to stringResource(R.string.font_large)
        ), font) { font = it; dirty = true }
        SettingChoiceBlock(stringResource(R.string.widget_spacing), listOf(
            "compact" to stringResource(R.string.spacing_compact),
            "normal" to stringResource(R.string.spacing_normal),
            "loose" to stringResource(R.string.spacing_loose)
        ), spacing) { spacing = it; dirty = true }
    }

    Spacer(Modifier.height(10.dp))
    Text(
        stringResource(R.string.widget_appearance_hint),
        style = MaterialTheme.typography.bodySmall,
        color = Tone.muted
    )
    Spacer(Modifier.height(10.dp))
    Button(
        onClick = {
            repo.prefs.showCountOnWidget = showCount
            repo.prefs.widgetBg = bg
            repo.prefs.widgetFont = font
            repo.prefs.widgetSpacing = spacing
            repo.changed()   // 立即刷新全部桌面小组件
            dirty = false
        },
        modifier = Modifier.fillMaxWidth(),
        enabled = dirty
    ) { Text(stringResource(R.string.save)) }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.widget_theme_hint), style = MaterialTheme.typography.bodySmall)
}


@Composable
private fun UpdatePanel(repo: Repository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<com.xm.habit.domain.UpdateChecker.Release?>(null) }
    var autoCheck by remember { mutableStateOf(repo.prefs.autoCheckUpdate) }
    // 下载源三选一（github/mirror/browser）：收成一行按钮，点开再选；切换只影响下一次下载
    var source by remember { mutableStateOf(repo.prefs.updateSource) }
    var srcOpen by remember { mutableStateOf(false) }
    val srcOptions = listOf(
        "github" to stringResource(R.string.update_src_github),
        "mirror" to stringResource(R.string.update_src_mirror),
        "browser" to stringResource(R.string.update_src_browser)
    )
    val srcLabel = srcOptions.firstOrNull { it.first == source }?.second ?: source
    val dl by com.xm.habit.util.UpdateDownloader.state.collectAsState()
    // 「更新公告」缓存：先进面板先读缓存（离线可看），静默刷新成功后原地更新
    var announcement by remember {
        mutableStateOf(repo.prefs.updateNotesTag to repo.prefs.updateNotes)
    }

    // 浏览器下载的包落在系统 Downloads，Android 13+ 读不到别的应用的非媒体文件，
    // 所以不自动扫描，用 SAF 让用户选（零权限，全版本可用）；选中的包同样走校验链路
    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            com.xm.habit.util.UpdateDownloader.installFromPickedUri(context, uri, found)
        }
    }

    // 进面板复核待安装状态：持久化的 pending 恢复成 Ready（或失效清掉）；
    // 顺带静默刷新「更新公告」缓存（只拉 Release 正文，不弹窗不触发下载）
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.xm.habit.util.UpdateDownloader.refreshPending(context, repo.prefs)
            runCatching {
                @Suppress("DEPRECATION")
                val vn = context.packageManager
                    .getPackageInfo(context.packageName, 0).versionName ?: ""
                com.xm.habit.util.UpdateDownloader.check(
                    com.xm.habit.domain.UpdateChecker.REPO,
                    com.xm.habit.domain.UpdateChecker.parseVersionCode(vn),
                    repo.prefs,
                    devAlpha = repo.prefs.devAlphaChannel,
                    localTag = vn
                )
            }.getOrNull()?.let { r ->
                if (r.notes.isNotBlank()) announcement = r.tagName to r.notes
            }
        }
    }

    @Suppress("DEPRECATION")
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        }.getOrDefault("")
    }

    // 按选中源派发：browser 跳浏览器；github/mirror 应用内下载
    val dispatch: (com.xm.habit.domain.UpdateChecker.Release) -> Unit = { r ->
        com.xm.habit.util.UpdateDownloader.download(context, r, source)
    }

    Text(stringResource(R.string.update_manager), style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(10.dp))

    SettingCard {
        // ---- App 本体：条目行 + 检查更新 ----
        // 「检查更新」= 检查 + 按所选源执行：有新版且本地无完整包 → 直接按源派发；
        // 待安装的同版本包已就绪 → 不重复下载，状态区直接显示「立即安装」。
        SettingRow(icon = Icons.Filled.SystemUpdateAlt, label = stringResource(R.string.update_app_body)) {
            TextButton(
                onClick = {
                    checking = true
                    result = null
                    found = null
                    scope.launch {
                        val localCode = com.xm.habit.domain.UpdateChecker.parseVersionCode(versionName)
                        // 开发者通道激活后，同一个按钮直接查 alpha 自测包（用户要求「直接更新」）
                        val dev = repo.prefs.devAlphaChannel && repo.prefs.devChannel == "alpha"
                        val r = com.xm.habit.util.UpdateDownloader.check(
                            com.xm.habit.domain.UpdateChecker.REPO,
                            localCode,
                            repo.prefs,
                            devAlpha = dev,
                            localTag = versionName
                        )
                        checking = false
                        if (r == null) {
                            result = context.getString(
                                if (dev) R.string.dev_alpha_none else R.string.update_already_latest
                            )
                            return@launch
                        }
                        found = r
                        val ready = com.xm.habit.util.UpdateDownloader.state.value
                            as? com.xm.habit.util.UpdateDownloader.DownloadState.Ready
                        if (ready?.tag != r.tagName) dispatch(r)
                    }
                },
                enabled = !checking && !com.xm.habit.util.UpdateDownloader.isDownloading()
            ) {
                Text(stringResource(if (checking) R.string.update_checking else R.string.check_update_now))
            }
        }
        Text(
            stringResource(R.string.update_current_version, versionName),
            style = MaterialTheme.typography.bodySmall,
            color = Tone.muted
        )

        // ---- 下载状态机视图：下载中 / 待安装 / 失败 ----
        when (val d = dl) {
            is com.xm.habit.util.UpdateDownloader.DownloadState.Progress -> {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (d.total > 0) stringResource(R.string.update_downloading_state, d.percent)
                        else stringResource(R.string.update_download_prepare),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (d.speedBps > 0) {
                        Text(
                            formatSpeed(d.speedBps),
                            style = MaterialTheme.typography.bodySmall,
                            color = Tone.muted
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    // 关闭按钮只取消下载，不删已完成的包
                    IconButton(onClick = { com.xm.habit.util.UpdateDownloader.cancel() }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.update_cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { d.percent / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            is com.xm.habit.util.UpdateDownloader.DownloadState.Ready -> {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.update_ready_state, d.tag),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    // 安装 = 复制到缓存目录 → FileProvider → 系统包安装器；
                    // App 不做自己的确认框，强确认交给系统弹窗
                    TextButton(
                        onClick = { com.xm.habit.util.UpdateDownloader.install(context, d.file) }
                    ) { Text(stringResource(R.string.update_install_now)) }
                }
            }
            is com.xm.habit.util.UpdateDownloader.DownloadState.Failed -> {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.update_failed, d.message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Row {
                    // 重试入口：用当前选中的源再来一次
                    if (found != null) {
                        TextButton(
                            onClick = { dispatch(found!!) },
                            enabled = !com.xm.habit.util.UpdateDownloader.isDownloading()
                        ) { Text(stringResource(R.string.update_retry)) }
                    }
                    TextButton(
                        onClick = {
                            pickApk.launch(
                                arrayOf("application/vnd.android.package-archive", "application/octet-stream")
                            )
                        }
                    ) { Text(stringResource(R.string.update_pick_apk)) }
                }
            }
            else -> {}
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

        // ---- 更新内容预告 ----
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(stringResource(R.string.update_preview_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            when {
                found != null -> {
                    val r = found!!
                    // 文案按包的性质走：alpha 明确标出来，避免用户以为是常规版本装错了
                    val foundRes =
                        if (com.xm.habit.domain.UpdateChecker.alphaSeq(r.tagName) >= 0)
                            R.string.dev_alpha_found else R.string.update_found
                    Text(
                        stringResource(foundRes, r.tagName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (r.notes.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            r.notes.take(800).trim(),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 10
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { dispatch(r) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !com.xm.habit.util.UpdateDownloader.isDownloading()
                    ) { Text(stringResource(R.string.update_download)) }
                }
                result != null -> {
                    Text(result!!, style = MaterialTheme.typography.bodySmall, color = Tone.muted)
                }
                else -> {
                    Text(
                        stringResource(R.string.update_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = Tone.muted
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

        // ---- 下载源：收成一行按钮，点开展开选择；切换只影响下一次下载 ----
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { srcOpen = !srcOpen }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.update_source),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    srcLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(6.dp))
                val arrow by animateFloatAsState(if (srcOpen) 180f else 0f, label = "srcArrow")
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = arrow }
                )
            }
            AnimatedVisibility(
                srcOpen,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(Modifier.padding(top = 4.dp)) {
                    srcOptions.forEach { (key, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    source = key
                                    repo.prefs.updateSource = key
                                    srcOpen = false
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = source == key,
                                onClick = {
                                    source = key
                                    repo.prefs.updateSource = key
                                    srcOpen = false
                                }
                            )
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.update_source_hint),
                style = MaterialTheme.typography.labelSmall,
                color = Tone.muted,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        // ---- 自动检测开关 ----
        SettingRow(icon = null, label = stringResource(R.string.auto_check_update)) {
            Switch(checked = autoCheck, onCheckedChange = {
                autoCheck = it
                repo.prefs.autoCheckUpdate = it
            })
        }
    }

    // ---- 开发者测试通道（密码激活，仅验证一次）----
    DevChannelCard(repo)

    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.update_repo_locked), style = MaterialTheme.typography.labelSmall, color = Tone.muted)
    Text(stringResource(R.string.update_repo_locked_hint), style = MaterialTheme.typography.labelSmall, color = Tone.muted)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.update_install_note), style = MaterialTheme.typography.labelSmall, color = Tone.muted)

    Spacer(Modifier.height(14.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
    Spacer(Modifier.height(8.dp))
    // ---- 更新公告：面板最底部，固定展示最新 Release 的说明文本（用户规格：
    //      内容默认按 Release 正文来，离线读缓存；本次检查到的结果优先展示）----
    Text(stringResource(R.string.update_announcement_title), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    val aTag = found?.tagName ?: announcement.first
    val aNotes = found?.notes?.takeIf { it.isNotBlank() } ?: announcement.second
    if (aTag.isNotBlank()) {
        Text(
            stringResource(R.string.update_announcement_tag, aTag),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(4.dp))
    }
    // 与弹窗同一口径：只展示用户公告/更新内容，剔掉自动版本对比与 SHA 行；
    // 走 Markdown 渲染，标题、分组、列表都有版式
    val announcementBody = com.xm.habit.domain.UpdateChecker.dialogNotes(aNotes)
    if (announcementBody.isBlank()) {
        Text(
            stringResource(R.string.update_announcement_empty),
            style = MaterialTheme.typography.bodySmall,
            color = Tone.muted
        )
    } else {
        MarkdownText(announcementBody, blockSpacing = 6.dp)
    }
}
/** 下载速度格式化：B/s → KB/s → MB/s。 */
private fun formatSpeed(bps: Long): String = when {
    bps >= 1024 * 1024 -> String.format("%.1f MB/s", bps / 1024f / 1024f)
    bps >= 1024 -> String.format("%.1f KB/s", bps / 1024f)
    bps > 0 -> "$bps B/s"
    else -> ""
}

/**
 * 开发者通道密码。
 *
 * ⚠️ 只能硬编码：没有服务端就没有安全的本地校验方案，反编译 APK 即可看到。
 * 这个通道不是安全边界，只是防止普通用户误入自测通道的软门槛——
 * 真正的隔离来自 alpha 版本本身的解析优先级（永远低于 beta / 正式版）。
 */
private const val DEV_CHANNEL_PASSWORD = "1222"

/** 开发者通道里可选的两种收包序列（顺序即菜单顺序，beta 在前 = 更保守）。 */
private val DEV_CHANNELS = listOf("beta", "alpha")

@Composable
private fun devChannelLabel(key: String): String = stringResource(
    if (key == "alpha") R.string.dev_channel_alpha else R.string.dev_channel_beta
)

/**
 * 开发者测试通道。
 *
 * 交互（v1.23 alpha 2 起，用户改的）：未验证 → 右侧「激活」按钮 → 输密码；
 * 验证通过后**不再显示任何激活状态**，原来的「激活」位置直接换成一个通道下拉菜单，
 * 菜单里只有 Beta / Alpha 两项，点选即生效并持久化，之后不再输密码。
 * 早前是「激活后卡片里摊开一块二选一单选组」，用户觉得占地方，改成下拉。
 */
@Composable
private fun DevChannelCard(repo: Repository) {
    var devOn by remember { mutableStateOf(repo.prefs.devAlphaChannel) }
    // 通道选择与「是否验证过」分开：验证只是开权限，收哪种版本由用户显式选，默认 beta
    var channel by remember { mutableStateOf(repo.prefs.devChannel) }
    var menuOpen by remember { mutableStateOf(false) }
    var pwdOpen by remember { mutableStateOf(false) }
    var pwd by remember { mutableStateOf("") }
    var pwdError by remember { mutableStateOf(false) }

    Spacer(Modifier.height(14.dp))
    SettingCard {
        SettingRow(icon = Icons.Filled.BugReport, label = stringResource(R.string.dev_channel_title)) {
            if (devOn) {
                Box {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { menuOpen = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            devChannelLabel(channel),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(2.dp))
                        val arrow by animateFloatAsState(
                            if (menuOpen) 180f else 0f,
                            label = "devArrow"
                        )
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = arrow }
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DEV_CHANNELS.forEach { key ->
                            DropdownMenuItem(
                                text = { Text(devChannelLabel(key)) },
                                trailingIcon = if (channel == key) {
                                    {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    channel = key
                                    repo.prefs.devChannel = key
                                    menuOpen = false
                                }
                            )
                        }
                    }
                }
            } else {
                TextButton(onClick = {
                    pwd = ""
                    pwdError = false
                    pwdOpen = true
                }) { Text(stringResource(R.string.dev_channel_activate)) }
            }
        }
        MarkdownText(
            stringResource(R.string.dev_channel_desc),
            bodyStyle = MaterialTheme.typography.bodySmall,
            bodyColor = Tone.muted
        )
        if (devOn) {
            Text(
                stringResource(
                    if (channel == "alpha") R.string.dev_channel_alpha_hint
                    else R.string.dev_channel_beta_hint
                ),
                style = MaterialTheme.typography.labelSmall,
                color = Tone.muted,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }

    if (pwdOpen) {
        AlertDialog(
            onDismissRequest = { pwdOpen = false },
            title = { Text(stringResource(R.string.dev_password_title)) },
            text = {
                OutlinedTextField(
                    value = pwd,
                    onValueChange = { pwd = it; pwdError = false },
                    label = { Text(stringResource(R.string.dev_password_label)) },
                    singleLine = true,
                    isError = pwdError,
                    supportingText = if (pwdError) {
                        { Text(stringResource(R.string.dev_password_error)) }
                    } else null,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pwd.trim() == DEV_CHANNEL_PASSWORD) {
                        repo.prefs.devAlphaChannel = true
                        devOn = true
                        pwdOpen = false
                    } else {
                        pwdError = true
                    }
                }) { Text(stringResource(R.string.dev_password_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pwdOpen = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun AppNamePanel(repo: Repository) {
    val context = LocalContext.current

    // —— 应用内自定义名称：随改随生效，升级版本也保留 ——
    var custom by remember { mutableStateOf(repo.prefs.appDisplayName) }
    Text(stringResource(R.string.app_display_name_label), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(Space.x2))
    OutlinedTextField(
        value = custom,
        onValueChange = { custom = it },
        placeholder = { Text(stringResource(R.string.app_display_name_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(Space.x2))
    Button(
        onClick = { repo.prefs.appDisplayName = custom; repo.changed() },
        modifier = Modifier.fillMaxWidth()
    ) { Text(stringResource(R.string.save)) }

    Spacer(Modifier.height(Space.x2))
    Text(
        stringResource(R.string.app_launcher_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Spacer(Modifier.height(Space.x4))
    Text(stringResource(R.string.app_name_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(Space.x2))

    var current by remember { mutableStateOf(repo.prefs.appAlias) }
    AppAlias.ENTRIES.forEachIndexed { index, entry ->
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    repo.prefs.appAlias = index
                    AppAlias.apply(context, index)
                    current = index
                    repo.changed()
                }
                .padding(vertical = Space.x3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(entry.labelRes),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = if (current == index) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
            if (current == index) {
                Text("✓", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun About(repo: Repository) {
    val context = LocalContext.current
    val custom = repo.prefs.appDisplayName
    Text(
        custom.ifBlank { stringResource(R.string.app_name) },
        style = MaterialTheme.typography.headlineSmall
    )
    Spacer(Modifier.height(Space.x2))
    // 关于页的说明也是"给人读的文字"，统一走 Markdown：以后想加粗/分点不用再改代码
    MarkdownText(
        stringResource(R.string.about_desc),
        bodyStyle = MaterialTheme.typography.bodyLarge
    )
    Spacer(Modifier.height(Space.x2))
    Text(stringResource(R.string.about_local), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(4.dp))
    // MiSans 授权要求：嵌入使用须在软件内注明字体来源
    Text(stringResource(R.string.about_font), style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)

    Spacer(Modifier.height(Space.x3))

    // GitHub 项目入口：去 Star / 分享链接。
    // 纯 Intent 动作（浏览器打开 + 系统分享面板），App 自身不发起任何网络请求。
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.project_repo_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.project_repo_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                GITHUB_URL,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
                    }.onFailure {
                        Toast.makeText(context, R.string.no_browser, Toast.LENGTH_LONG).show()
                    }
                }
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
                        }.onFailure {
                            Toast.makeText(context, R.string.no_browser, Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.star_on_github)) }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, GITHUB_URL)
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, null)) }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.share_link)) }
            }
        }
    }
}
