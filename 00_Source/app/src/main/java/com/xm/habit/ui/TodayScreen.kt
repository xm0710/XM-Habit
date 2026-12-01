package com.xm.habit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.Habit
import com.xm.habit.data.Repository
import com.xm.habit.domain.FocusPin
import com.xm.habit.util.WeekUtils
import java.time.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TodayScreen(repo: Repository, onAddHabit: () -> Unit) {
    // 读取 version 才算订阅，打卡后本页立即刷新
    val version by repo.version.collectAsState()
    val todayDate = LocalDate.now()
    val today = todayDate.toString()
    // 与「本周」页同一套周日期（周一为起点），修复两边圆点日期不同步
    val weekDates = remember(today) { WeekUtils.dates(todayDate, WeekUtils.WEEK_START) }

    val habits = remember(version, today) { repo.habits(false).filter { !repo.isSkipped(it.id, today) } }
    val checks = remember(version, today) { repo.checks().filter { it.date == today }.associateBy { it.habitId } }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var quick by remember { mutableStateOf<Pair<Habit, String>?>(null) }

    // 本周聚焦置顶：上周复盘的"下周聚焦"文本里出现的习惯名优先排在前面
    val openRaw = habits.filter { (checks[it.id]?.count ?: 0) == 0 }
    val thisMonday = weekDates.first()
    val lastWeekKey = thisMonday.minusWeeks(1).toString()
    val focusText = if (repo.prefs.focusPinEnabled) repo.review(lastWeekKey)?.nextWeekFocus.orEmpty() else ""
    val pinnedNames = FocusPin.sortByFocus(openRaw.map { it.name }, focusText, repo.prefs.focusPinEnabled)
    val open = pinnedNames.mapNotNull { name -> openRaw.firstOrNull { it.name == name } }
    val done = habits.filter { (checks[it.id]?.count ?: 0) > 0 }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.tab_today), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(2.dp))
        Text(
            "${todayDate.monthValue} 月 ${todayDate.dayOfMonth} 日 · ${WeekUtils.labels()[weekDates.indexOf(todayDate).coerceAtLeast(0)]}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
        )
        Spacer(Modifier.height(12.dp))

        // 本周日期条：与「本周」页完全同源，今天高亮
        WeekDayStrip(dates = weekDates, today = todayDate)
        Spacer(Modifier.height(14.dp))

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        ) {
            Column(Modifier.padding(12.dp)) {
                if (open.isEmpty()) {
                    Text(
                        stringResource(R.string.all_done_today),
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                open.forEach { habit ->
                    val count = checks[habit.id]?.count ?: 0
                    val expanded = expandedId == habit.id
                    HabitRow(
                        habit = habit,
                        count = count,
                        expanded = expanded,
                        onToggle = { expandedId = if (expanded) null else habit.id },
                        onLongPress = { quick = habit to today }
                    )
                    if (expanded) {
                        SlideToConfirm(
                            label = stringResource(R.string.slide_to_checkin),
                            confirmLabel = stringResource(R.string.slide_confirm_action),
                            a11yLabel = stringResource(R.string.slide_a11y),
                            tint = habitTint(habit.color),
                            onConfirm = {
                                repo.cycleCheck(habit.id, today)
                                expandedId = null
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }

        if (done.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.today_done), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            done.forEach { habit ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(habitTint(habit.color)),
                        contentAlignment = Alignment.Center
                    ) { Text("✓", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "${habit.icon ?: ""} ${habit.name}",
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                    Text(
                        "${checks[habit.id]?.count ?: 0}/${habit.dailyTarget}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Button(onClick = onAddHabit, Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_habit)) }
        Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
    }

    quick?.let { (habit, date) ->
        QuickEditDialog(repo, habit, date, onDismiss = { quick = null })
    }
}

/** 一行习惯：点一下展开滑动条，长按打开快捷编辑。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HabitRow(habit: Habit, count: Int, expanded: Boolean, onToggle: () -> Unit, onLongPress: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onToggle, onLongClick = onLongPress)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(habit.icon ?: "·", modifier = Modifier.width(24.dp), color = habitTint(habit.color))
        Text(habit.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        Text(
            "$count/${habit.dailyTarget}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .height(30.dp)
                .width(52.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(
                    if (expanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    else Color.Transparent
                )
                .border(
                    1.5.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = if (expanded) 0.9f else 0.45f),
                    RoundedCornerShape(15.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (expanded) "▾" else "滑动",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * 滑动验证式打卡：拖动滑块到右端松手才算完成。
 *
 * 交互参考验证码滑块——避免误触，也让「完成一件事」有一点仪式感。
 * 无障碍：滑块提供 customAction，读屏用户可直接触发确认。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SlideToConfirm(
    label: String,
    confirmLabel: String,
    a11yLabel: String,
    tint: Color,
    onConfirm: () -> Unit
) {
    val density = LocalDensity.current
    var target by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val knobSize = 44.dp
        val padding = 4.dp
        val maxOffset = with(density) {
            (maxWidth - knobSize - padding * 2).toPx().coerceAtLeast(1f)
        }
        val offset by animateFloatAsState(
            targetValue = target.coerceIn(0f, maxOffset),
            animationSpec = if (dragging) snap() else spring(dampingRatio = 0.55f, stiffness = 420f),
            label = "slide"
        )
        val progress = (offset / maxOffset).coerceIn(0f, 1f)

        Box(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(tint.copy(alpha = 0.10f))
                .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(26.dp))
                .pointerInput(maxOffset) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            if (target >= maxOffset * 0.9f) {
                                target = 0f
                                onConfirm()
                            } else {
                                target = 0f
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            target = 0f
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        target = (target + dragAmount).coerceIn(0f, maxOffset)
                    }
                }
                .semantics {
                    contentDescription = a11yLabel
                    customActions = listOf(
                        CustomAccessibilityAction(confirmLabel) {
                            onConfirm()
                            true
                        }
                    )
                }
        ) {
            // 提示文字随滑动淡出
            Text(
                if (progress > 0.6f) stringResource(R.string.slide_release) else label,
                modifier = Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 56.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = tint.copy(alpha = (1f - progress).coerceIn(0.15f, 1f))
            )
            // 滑块
            Box(
                Modifier
                    .padding(padding)
                    .size(knobSize)
                    .offset { IntOffset(offset.roundToInt(), 0) }
                    .clip(RoundedCornerShape(22.dp))
                    .background(tint),
                contentAlignment = Alignment.Center
            ) {
                Text("→", color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** 本周日期条（周一 → 周日），与「本周」页同源；今天实心高亮。 */
@Composable
private fun WeekDayStrip(dates: List<LocalDate>, today: LocalDate) {
    val labels = WeekUtils.labels()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        dates.forEachIndexed { index, date ->
            val isToday = date == today
            val isFuture = date.isAfter(today)
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isToday) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    labels.getOrNull(index)?.takeLast(1) ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFamily),
                    color = when {
                        isToday -> MaterialTheme.colorScheme.onPrimary
                        isFuture -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    }
                )
            }
        }
    }
}

/** 习惯颜色解析，异常回落到主题主色。 */
@Composable
private fun habitTint(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (e: Exception) {
    MaterialTheme.colorScheme.primary
}
