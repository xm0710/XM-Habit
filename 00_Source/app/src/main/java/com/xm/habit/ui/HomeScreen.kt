package com.xm.habit.ui

import android.graphics.Color.parseColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xm.habit.R
import com.xm.habit.data.Check
import com.xm.habit.data.DayMeasurement
import com.xm.habit.data.Habit
import com.xm.habit.data.Repository
import com.xm.habit.domain.CheckLogic
import com.xm.habit.util.WeekUtils
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 习惯名列宽度。
 *
 * 七格网格必须在一个屏宽内讲完一周——横向滚动会直接毁掉「一眼看全周」这个唯一价值。
 * 360dp 屏：可用 328dp − 76dp 名称列 = 252dp / 7 ≈ 36dp 一格，格子用 aspectRatio 撑成正方形。
 * 表头不放固定宽度，改用与格子完全相同的 weight，保证任何屏宽下都零错位。
 */
private val NAME_W = 76.dp

/**
 * 长按拖动排序的临时状态（v1.22 alpha 2）。
 *
 * 组合期只会读 [id] 与 [rows]，所以只有这两个用 mutableStateOf；
 * 行高、累计位移、拖拽起点都是手势内部状态，用普通字段即可，
 * 否则手指每移动一像素都会触发一次重组。
 */
private class HabitDragState {
    /** 正在被拖动的习惯 id（长按已触发且未松手） */
    var id by mutableStateOf<String?>(null)

    /** 当前显示顺序（习惯 id）。松手时整份写回 sort_order */
    var rows by mutableStateOf<List<String>>(emptyList())

    /** 按下那一刻的顺序：没真动过就不写库，避免白跑一次 changed() */
    var startRows: List<String> = emptyList()

    /**
     * 库里的完整成员表（与 [rows] 分开维护）。
     *
     * 收尾写库时用 `rows + allIds` 去重：万一拖拽期间列表成员变了，
     * rows 会缺人，只写 rows 会让缺席那条留着旧 sort_order，序号撞车、顺序漂移。
     */
    var allIds: List<String> = emptyList()

    /** 单行实际高度（px），由 onGloballyPositioned 实测，不写死 */
    var rowHeight: Float = 0f

    /** 手指累计位移（px）。换位后按行高回冲，避免误差累积 */
    var accum: Float = 0f
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(repo: Repository, onAddHabit: () -> Unit, onEditHabit: (String) -> Unit) {
    /*
     * 只声明不读取不会注册快照依赖（Kotlin 的 by 委托在使用处才 getValue），
     * 所以这里把 version 真的当作 remember 的 key 用，打卡后整页才会刷新。
     */
    val version by repo.version.collectAsState()
    // rememberSaveable 存字符串：LocalDate 没有内置 Saver，旋转屏幕后会跳回本周
    var anchorText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val anchor = runCatching { LocalDate.parse(anchorText) }.getOrDefault(LocalDate.now())
    var quick by remember { mutableStateOf<Pair<Habit, String>?>(null) }
    val haptic = LocalHapticFeedback.current
    // 长按排序的临时状态。只活在本轮组合里：松手写库后 version 回流，
    // 下面 ordered 会重新以库里的 sort_order 为准。
    val drag = remember { HabitDragState() }

    val start = WeekUtils.weekStart(repo.prefs.weekStart)
    val dates = WeekUtils.dates(anchor, start)
    val from = dates.first().toString()
    val to = dates.last().toString()
    val habits = remember(version) { repo.habits(false) }
    /*
     * 显示顺序以 drag.rows 为准（拖拽中实时换位）；库里的顺序每变一次就同步一次。
     * 拖拽进行中不同步——否则用户手指还在拖，列表被库里的旧顺序拽回去。
     */
    LaunchedEffect(habits) {
        drag.allIds = habits.map { it.id }
        if (drag.id == null) drag.rows = drag.allIds
    }
    val ordered = remember(habits, drag.rows) {
        val byId = habits.associateBy { it.id }
        // 先按拖拽顺序取，再用库里的列表补齐（新增习惯、排序残影都能兜住）
        val shown = drag.rows.mapNotNull { byId[it] }.distinctBy { it.id }
        shown + habits.filter { h -> shown.none { it.id == h.id } }
    }
    // TalkBack 用不了拖动，给它一条「上移 / 下移」的动作路径，落库逻辑与拖动共用
    val moveHabit: (String, Int) -> Unit = { id, delta ->
        val ids = ordered.map { it.id }.toMutableList()
        val from = ids.indexOf(id)
        if (from >= 0) {
            val to = (from + delta).coerceIn(0, ids.lastIndex)
            if (to != from) {
                ids.removeAt(from)
                ids.add(to, id)
                drag.rows = ids
                repo.reorderHabits(ids)
            }
        }
    }
    val checks = remember(version, from, to) { repo.checks(from = from, to = to).associateBy { it.habitId to it.date } }
    val skips = remember(version) { repo.skips().map { it.habitId to it.date }.toSet() }
    val noteDays = remember(version) { repo.notes().map { it.habitId to it.date }.toSet() }
    val today = LocalDate.now().toString()
    val isThisWeek = WeekUtils.dates(LocalDate.now(), start).first() == dates.first()
    // 卡顿修复：格子切换 tab 时新旧两页同时组合，weekDaysDone 原来对每个习惯
    // 都查一次数据库（组合期主线程 IO），N 个习惯 × 2 页 = 2N 次查询，掉帧明显。
    // 改用上面已加载的 checks 内存表算，零查询。
    val doneDaysByHabit = remember(version, from, to, checks) {
        habits.associate { h -> h.id to weekDaysDone(h, checks) }
    }
    val reached = habits.count { h -> (doneDaysByHabit[h.id] ?: 0) >= h.weeklyGoal }
    val daysWithCheck = dates.count { d ->
        habits.any { h -> (checks[h.id to d.toString()]?.count ?: 0) > 0 }
    }
    val weekTotalCount = habits.sumOf { h ->
        dates.sumOf { d -> checks[h.id to d.toString()]?.count ?: 0 }
    }

    val scroll = rememberScrollState()
    // 滚动联动：0～120dp 直接映射，标题 28→18sp、头部底色 0→1，全程不 animate
    val link = scrollLinkProgress(scroll)
    val headerSize = (28f - 10f * link).sp
    val headerAlpha = link
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = Space.screenH, vertical = Space.x3)
    ) {
        Text(
            stringResource(R.string.tab_week),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = headerSize,
                lineHeight = headerSize * 1.4f
            )
        )
        Spacer(Modifier.height(Space.x2))

        // 周范围 + 翻周。原先中间那个「•」按钮没有任何字义，改成历史周时出现的显式按钮。
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { anchorText = anchor.minusWeeks(1).toString() }) {
                Text("‹", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${dates.first().monthValue}/${dates.first().dayOfMonth} – ${dates.last().monthValue}/${dates.last().dayOfMonth}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    stringResource(if (isThisWeek) R.string.week_current_label else R.string.week_history_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = Tone.muted
                )
            }
            IconButton(onClick = { anchorText = anchor.plusWeeks(1).toString() }) {
                Text("›", style = MaterialTheme.typography.titleLarge)
            }
        }
        if (!isThisWeek) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { anchorText = LocalDate.now().toString() }) {
                    Text(stringResource(R.string.week_back_today), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Spacer(Modifier.height(Space.x2))

        WeekProgressCard(
            reached = reached,
            habitCount = habits.size,
            daysWithCheck = daysWithCheck,
            totalCount = weekTotalCount
        )
        Spacer(Modifier.height(Space.x4))

        // 表头：名称列占位 + 7 个与格子同权重的星期标签
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.habit),
                modifier = Modifier.width(NAME_W),
                style = MaterialTheme.typography.labelSmall,
                color = Tone.muted
            )
            dates.forEachIndexed { index, date ->
                Text(
                    WeekUtils.labels(start)[index].take(3),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (date.toString() == today) MaterialTheme.colorScheme.primary else Tone.muted
                )
            }
        }
        Spacer(Modifier.height(Space.x2))

        if (habits.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = Space.x6),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.no_active_habits), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(Space.x1))
                Text(
                    stringResource(R.string.no_active_habits_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tone.muted,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            // 列表首次进入错峰：每条延迟 40ms 依次淡入+上移 16dp，封顶 8 项；
            // entered 用 remember 保住，返回本页不重播。
            var entered by remember { mutableStateOf(false) }
            var visibleRows by remember { mutableStateOf(0) }
            val reducedMotion = LocalMotion.current.reduced
            LaunchedEffect(Unit) {
                // 只按首次进入时的条数错峰；期间列表变化由下方同步兜底。
                val initial = habits.size
                repeat(initial) { index ->
                    kotlinx.coroutines.delay(staggerDelayMs(index, reducedMotion).toLong().coerceAtLeast(8))
                    visibleRows = index + 1
                }
                entered = true
            }
            // 首播结束后新增习惯必须立刻跟上，否则会被旧计数永久挡住。
            LaunchedEffect(entered, habits.size) {
                if (entered) visibleRows = habits.size
            }
            ordered.forEachIndexed { index, habit ->
                // key 必须有：换位时如果只靠位置标识，正在拖动那一行的 pointerInput
                // 会被当成「新内容」销毁重建，手势当场断掉。
                key(habit.id) {
                    AnimatedVisibility(
                        visible = index < visibleRows,
                        enter = if (LocalMotion.current.reduced)
                            fadeIn(animationSpec = tween(AppAnim.REDUCED))
                        else fadeIn(animationSpec = tween(AppAnim.ROW, easing = AppAnim.fastOutSlowIn)) +
                            slideInVertically(
                                animationSpec = tween(AppAnim.ROW, easing = AppAnim.fastOutSlowIn),
                                initialOffsetY = { 48 }   // ≈16dp @xxhdpi，进入起点
                            )
                    ) {
                        HabitRow(
                            habit = habit,
                            dates = dates,
                            today = today,
                            checks = checks,
                            skips = skips,
                            noteDays = noteDays,
                            doneDays = doneDaysByHabit[habit.id] ?: 0,
                            dragging = drag.id == habit.id,
                            onEditHabit = { onEditHabit(habit.id) },
                            onCheck = { date -> repo.cycleCheck(habit.id, date) },
                            onLongPress = { date -> quick = habit to date },
                            onMoveUp = { moveHabit(habit.id, -1) },
                            onMoveDown = { moveHabit(habit.id, 1) },
                            rowModifier = Modifier.onGloballyPositioned {
                                drag.rowHeight = it.size.height.toFloat()
                            },
                            dragModifier = Modifier.pointerInput(habit.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        drag.id = habit.id
                                        drag.startRows = drag.rows
                                        drag.accum = 0f
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDrag = drag@{ change, amount ->
                                        if (drag.id != habit.id) return@drag
                                        val h = drag.rowHeight
                                        if (h <= 1f) return@drag
                                        change.consume()
                                        drag.accum += amount.y
                                        val from = drag.rows.indexOf(habit.id)
                                        if (from < 0) return@drag
                                        // 位移跨过半行就换位，换完按行高回冲
                                        val to = (from + (drag.accum / h).roundToInt()).coerceIn(0, drag.rows.lastIndex)
                                        if (to != from) {
                                            drag.rows = drag.rows.toMutableList().apply {
                                                removeAt(from)
                                                add(to, habit.id)
                                            }
                                            drag.accum -= (to - from) * h
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    },
                                    onDragEnd = {
                                        drag.id = null
                                        drag.accum = 0f
                                        // 去重后仍以拖出来的顺序为准，缺席的成员排在末尾
                                        val ids = (drag.rows + drag.allIds).distinct()
                                        if (ids != drag.allIds) repo.reorderHabits(ids)
                                    },
                                    onDragCancel = {
                                        drag.id = null
                                        drag.accum = 0f
                                        drag.rows = drag.startRows
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Space.x3))
        Text(stringResource(R.string.tap_checkin_hint), style = MaterialTheme.typography.labelSmall, color = Tone.muted)
        Spacer(Modifier.height(Space.x1))
        Text(stringResource(R.string.habit_reorder_hint), style = MaterialTheme.typography.labelSmall, color = Tone.muted)
        Spacer(Modifier.height(Space.x4))
        Button(
            onClick = onAddHabit,
            modifier = Modifier.fillMaxWidth().pressScale()
        ) { Text(stringResource(R.string.add_habit)) }
        Spacer(Modifier.height(Space.x3))
    }

    quick?.let { (habit, date) ->
        QuickEditDialog(repo, habit, date, onDismiss = { quick = null })
    }
}

/**
 * 一个习惯一行：名称列（可点进编辑）+ 7 个格子。
 *
 * 名称列本身就是编辑入口——原先那个 22dp 的「⚙」既低于触控下限又挤占列宽，
 * 现在整列 76dp × 行高都是热区，语义上也更符合「点名字改习惯」。
 *
 * v1.22 alpha 2 起名称列再叠一个长按拖动：长按整行进入排序，上下拖换顺序。
 * 格子那边已经有「长按编辑数值」，两个长按不冲突——热区不同、语义也不同。
 */
@Composable
private fun HabitRow(
    habit: Habit,
    dates: List<LocalDate>,
    today: String,
    checks: Map<Pair<String, String>, Check>,
    skips: Set<Pair<String, String>>,
    noteDays: Set<Pair<String, String>>,
    doneDays: Int,
    dragging: Boolean,
    onEditHabit: () -> Unit,
    onCheck: (String) -> Unit,
    onLongPress: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    rowModifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier
) {
    val editDesc = stringResource(R.string.edit_habit_desc)
    // 读屏文案必须带习惯名：光念「编辑习惯」，视障用户不知道改的是哪一条
    val nameDesc = "${habit.name}，$editDesc"
    val moveUp = stringResource(R.string.habit_move_up)
    val moveDown = stringResource(R.string.habit_move_down)
    Row(rowModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .width(NAME_W)
                .clip(RoundedCornerShape(Radius.sm))
                // 抓取态高亮：手指按住不动也知道「已经抓住了」
                .background(
                    if (dragging) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent,
                    RoundedCornerShape(Radius.sm)
                )
                .clickable(onClick = onEditHabit)
                // 手势放在 clickable 之后（更靠内容侧），长按拖动能先拿到事件；
                // 一旦开始拖动，clickable 会因超出行进阈值自行取消，不会误触编辑。
                .then(dragModifier)
                .semantics {
                    contentDescription = nameDesc
                    // 拖动没法用读屏完成，给它两个动作做等价入口
                    customActions = listOf(
                        CustomAccessibilityAction(moveUp) { onMoveUp(); true },
                        CustomAccessibilityAction(moveDown) { onMoveDown(); true }
                    )
                }
                .padding(vertical = Space.x1, horizontal = 2.dp)
        ) {
            Text("${habit.icon ?: ""}${habit.name.take(4)}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Text(
                "$doneDays/${habit.weeklyGoal}",
                style = MaterialTheme.typography.labelSmall,
                color = Tone.muted
            )
        }
        dates.forEach { date ->
            val key = habit.id to date.toString()
            CheckCell(
                habit = habit,
                date = date.toString(),
                count = checks[key]?.count ?: 0,
                skipped = key in skips,
                hasNote = key in noteDays,
                isToday = date.toString() == today,
                onClick = { onCheck(date.toString()) },
                onLongClick = { onLongPress(date.toString()) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** 本周进度卡：达标习惯数 + 达标比例进度条 + 打卡天数与总次数。 */
@Composable
private fun WeekProgressCard(reached: Int, habitCount: Int, daysWithCheck: Int, totalCount: Int) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.lg),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
    ) {
        Column(Modifier.fillMaxWidth().padding(Space.x3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.week_overview_title), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.week_habits_met, reached, habitCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(Space.x2))
            // 进度条 500ms FastOutSlowIn；数字 400ms 滚动（reduced motion 下都缩短）
            val progress by animateFloatAsState(
                targetValue = if (habitCount == 0) 0f else (reached.toFloat() / habitCount).coerceIn(0f, 1f),
                animationSpec = if (LocalMotion.current.reduced)
                    tween(AppAnim.REDUCED)
                else tween(AppAnim.PROGRESS, easing = AppAnim.fastOutSlowIn),
                label = "weekProgress"
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(Radius.xs))
                    .background(Tone.track)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress)
                        .height(8.dp)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Spacer(Modifier.height(Space.x2))
            val shownDays by animateFloatAsState(
                targetValue = daysWithCheck.toFloat(),
                animationSpec = if (LocalMotion.current.reduced) spring(1f, 2000f) else AppAnim.card,
                label = "weekDaysCount"
            )
            val shownTotal by animateFloatAsState(
                targetValue = totalCount.toFloat(),
                animationSpec = if (LocalMotion.current.reduced) spring(1f, 2000f) else AppAnim.card,
                label = "weekTotalCount"
            )
            Text(
                stringResource(R.string.week_days_checked, shownDays.roundToInt(), shownTotal.roundToInt()),
                style = MaterialTheme.typography.labelSmall,
                color = Tone.muted
            )
        }
    }
}

/**
 * 单个打卡格子。
 *
 * 正方形由 [Modifier.aspectRatio] 撑开，宽度完全跟随所在 Row 的权重，
 * 因此永远与表头对齐。读屏文案带习惯名与日期，避免 TalkBack 只念出一个「✓」。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CheckCell(
    habit: Habit,
    date: String,
    count: Int,
    skipped: Boolean,
    hasNote: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val base = try { Color(parseColor(habit.color)) } catch (e: Exception) { MaterialTheme.colorScheme.primary }
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val targetAlpha = when {
        skipped -> 0f
        count > 0 -> CheckLogic.cellAlpha(count, habit.dailyTarget)
        isToday -> 0.16f
        else -> 0f
    }
    val animatedAlpha = animateCellAlpha(targetAlpha)
    val overTarget = habit.allowOvershoot && habit.dailyTarget > 0 && count > habit.dailyTarget

    // 背景色过渡：300ms（用户规格），reduced motion 下缩短
    val targetBg = when {
        skipped -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        count > 0 -> base.copy(alpha = animatedAlpha)
        else -> Color.Transparent
    }
    val bg by animateColorAsState(
        targetValue = targetBg,
        animationSpec = if (LocalMotion.current.reduced)
            androidx.compose.animation.core.tween(AppAnim.REDUCED)
        else androidx.compose.animation.core.tween(AppAnim.CHECK_TINT, easing = AppAnim.fastOutSlowIn),
        label = "cellBg"
    )
    // 边框色同样过渡，避免打卡瞬间「边框硬跳」
    val targetBorder = when {
        skipped -> MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        count > 0 -> Color.Transparent
        isToday -> base
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    }
    val borderColor by animateColorAsState(targetValue = targetBorder, label = "cellBorder")

    // 对勾路径进度：count>0 才画；中途取消打卡会反向擦除（可中断）
    val showCheck = count > 0 && !skipped && habit.dailyTarget <= 1
    val checkProgress = checkMarkProgress(showCheck)
    // 数字变化用 spring 逼近（animation 期间数字滚动感），reduced motion 直接到位
    val shownCount by animateFloatAsState(
        targetValue = count.toFloat(),
        animationSpec = if (LocalMotion.current.reduced)
            spring(1f, 2000f) else AppAnim.card,
        label = "cellCount"
    )

    val label = when {
        skipped -> "–"
        count > 0 && habit.dailyTarget > 1 -> (shownCount.roundToInt()).toString()
        hasNote -> "•"
        else -> ""
    }
    val labelColor = when {
        skipped -> Tone.muted
        count <= 0 -> Tone.muted
        animatedAlpha >= 0.6f -> Color.White
        else -> Tone.strong
    }
    val desc = stringResource(R.string.check_cell_desc, habit.name, date, count)
    Box(
        modifier
            .aspectRatio(1f)
            // 按下缩放 0.96 + 触觉：点击即反馈（100ms 内），不等松手
            .pressScale(interactionSource = interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
                onLongClick = onLongClick
            )
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(2.dp)
                .clip(RoundedCornerShape(Radius.sm))
                .background(bg)
                .border(1.5.dp, borderColor, RoundedCornerShape(Radius.sm))
                .then(if (overTarget) Modifier.drawBehind { drawRect(base, style = Stroke(width = 3f)) } else Modifier),
            contentAlignment = Alignment.Center
        ) {
            if (showCheck || checkProgress > 0f) {
                // 对勾：PathMeasure 按进度绘出，250ms 逐步画出而非瞬间出现
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize(0.62f)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.18f, size.height * 0.52f)
                        lineTo(size.width * 0.42f, size.height * 0.76f)
                        lineTo(size.width * 0.84f, size.height * 0.22f)
                    }
                    val pm = PathMeasure().apply { setPath(path, false) }
                    val partial = Path().apply {
                        pm.getSegment(0f, pm.length * checkProgress, this, true)
                    }
                    drawPath(
                        path = partial,
                        color = labelColor,
                        style = Stroke(width = 2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                    )
                }
            } else if (label.isNotEmpty()) {
                Text(label, color = labelColor, style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFamily))
            }
            if (hasNote && count == 0 && !skipped) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(1.dp)
                        .width(4.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

/**
 * 从已加载的本周 checks 内存表算达标天数，不再查库。
 * 调用方传入的 checks 已按 (habitId, date) 索引且限定在本周区间。
 */
private fun weekDaysDone(
    habit: Habit,
    checks: Map<Pair<String, String>, com.xm.habit.data.Check>
): Int = checks.entries.count { (key, c) ->
    key.first == habit.id && c.count > 0 && (habit.partialStreak || c.count >= habit.dailyTarget)
}

@Composable
fun QuickEditDialog(repo: Repository, habit: Habit, date: String, onDismiss: () -> Unit) {
    var count by remember { mutableStateOf(repo.check(habit.id, date)?.count ?: 0) }
    var note by remember { mutableStateOf(repo.note(habit.id, date) ?: "") }
    var skipped by remember { mutableStateOf(repo.isSkipped(habit.id, date)) }
    val existing = repo.measurement(habit.id, date)
    var value by remember { mutableStateOf(existing?.value?.toString() ?: "") }
    var duration by remember { mutableStateOf(existing?.durationSeconds?.toString() ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${habit.icon ?: ""} ${habit.name} · $date") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.count), modifier = Modifier.weight(1f))
                    IconButton(onClick = { count = maxOf(0, count - 1) }) { Text("−") }
                    Text(count.toString(), style = MaterialTheme.digitStyle)
                    IconButton(onClick = { count += 1 }) { Text("+") }
                }
                if (habit.measureUnit != null || habit.trackDuration) {
                    if (habit.measureUnit != null) {
                        OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("${stringResource(R.string.count)} (${habit.measureUnit})") }, singleLine = true)
                    }
                    if (habit.trackDuration) {
                        OutlinedTextField(value = duration, onValueChange = { duration = it }, label = { Text(stringResource(R.string.duration_seconds)) }, singleLine = true)
                    }
                }
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text(stringResource(R.string.note)) }, maxLines = 3)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.rest_day_skip), modifier = Modifier.weight(1f))
                    Switch(checked = skipped, onCheckedChange = { skipped = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                repo.setCheck(habit.id, date, if (skipped) 0 else count)
                repo.saveNote(habit.id, date, note)
                val v = value.toDoubleOrNull()
                val d = duration.toIntOrNull()
                if (v != null || d != null) {
                    repo.saveMeasurement(DayMeasurement(habit.id, date, v, d))
                }
                repo.setSkip(habit.id, date, skipped)
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
