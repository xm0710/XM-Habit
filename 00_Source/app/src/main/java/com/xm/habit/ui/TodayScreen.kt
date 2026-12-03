package com.xm.habit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    // 与「本周」页同一套周日期（周一为起点）
    val weekDates = remember(today) { WeekUtils.dates(todayDate, WeekUtils.WEEK_START) }

    val habits = remember(version, today) { repo.habits(false).filter { !repo.isSkipped(it.id, today) } }
    val checks = remember(version, today) { repo.checks().filter { it.date == today }.associateBy { it.habitId } }
    var quick by remember { mutableStateOf<Pair<Habit, String>?>(null) }

    // 本周聚焦置顶：上周复盘的"下周聚焦"文本里出现的习惯名优先排在前面
    val openRaw = habits.filter { (checks[it.id]?.count ?: 0) == 0 }
    val thisMonday = weekDates.first()
    val lastWeekKey = thisMonday.minusWeeks(1).toString()
    val focusText = if (repo.prefs.focusPinEnabled) repo.review(lastWeekKey)?.nextWeekFocus.orEmpty() else ""
    val pinnedNames = FocusPin.sortByFocus(openRaw.map { it.name }, focusText, repo.prefs.focusPinEnabled)
    val open = pinnedNames.mapNotNull { name -> openRaw.firstOrNull { it.name == name } }
    val done = habits.filter { (checks[it.id]?.count ?: 0) > 0 }

    val scroll = rememberScrollState()
    val link = scrollLinkProgress(scroll)   // 0～120dp 直接映射，零延迟
    val headerSize = (28f - 10f * link).sp
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = Space.screenH, vertical = Space.x3)
    ) {
        Text(
            stringResource(R.string.tab_today),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = headerSize,
                lineHeight = headerSize * 1.4f
            )
        )
        Spacer(Modifier.height(Space.x1))
        Text(
            "${todayDate.monthValue} 月 ${todayDate.dayOfMonth} 日 · ${WeekUtils.labels()[weekDates.indexOf(todayDate).coerceAtLeast(0)]}",
            style = MaterialTheme.typography.bodySmall,
            color = Tone.muted
        )
        Spacer(Modifier.height(Space.x3))

        // 本周日期条：与「本周」页完全同源，今天高亮
        WeekDayStrip(dates = weekDates, today = todayDate)
        Spacer(Modifier.height(Space.x4))

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(Radius.lg),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        ) {
            Column(Modifier.padding(Space.x4)) {
                if (open.isEmpty()) {
                    Text(
                        stringResource(R.string.all_done_today),
                        modifier = Modifier.padding(vertical = Space.x2),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                open.forEachIndexed { index, habit ->
                    // 增删动画：打卡后从待办区收起（300ms），不是凭空消失；
                    // reduced motion 下退化为纯淡出
                    val enter = if (LocalMotion.current.reduced)
                        fadeIn(animationSpec = tween(AppAnim.REDUCED))
                    else fadeIn(animationSpec = tween(AppAnim.ROW, easing = AppAnim.fastOutSlowIn)) +
                        expandVertically(animationSpec = tween(AppAnim.ROW, easing = AppAnim.fastOutSlowIn))
                    val exit = if (LocalMotion.current.reduced)
                        fadeOut(animationSpec = tween(AppAnim.REDUCED))
                    else fadeOut(animationSpec = tween(AppAnim.ROW)) +
                        shrinkVertically(animationSpec = tween(AppAnim.ROW))
                    AnimatedVisibility(visible = true, enter = enter, exit = exit) {
                        Column {
                            if (index > 0) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(Tone.hairline)
                                )
                            }
                            HabitBlock(
                                habit = habit,
                                count = checks[habit.id]?.count ?: 0,
                                onLongPress = { quick = habit to today },
                                onConfirm = { repo.cycleCheck(habit.id, today) }
                            )
                        }
                    }
                }
            }
        }

        if (done.isNotEmpty()) {
            Spacer(Modifier.height(Space.x4))
            Text(stringResource(R.string.today_done), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Space.x2))
            // 已完成列表同样错峰进入（首次，返回不重播）
            var doneEntered by remember { mutableStateOf(false) }
            var visibleDone by remember { mutableStateOf(0) }
            val doneReduced = LocalMotion.current.reduced
            LaunchedEffect(Unit) {
                // 只按首次进入时的条数错峰；期间列表变化由下方同步兜底。
                val initial = done.size
                repeat(initial) { i ->
                    kotlinx.coroutines.delay(staggerDelayMs(i, doneReduced).toLong().coerceAtLeast(8))
                    visibleDone = i + 1
                }
                doneEntered = true
            }
            // 首播结束后新打卡完成项必须立刻跟上，否则会被旧计数永久挡住。
            LaunchedEffect(doneEntered, done.size) {
                if (doneEntered) visibleDone = done.size
            }
            done.forEachIndexed { index, habit ->
                AnimatedVisibility(
                    visible = index < visibleDone,
                    enter = if (doneReduced) fadeIn(animationSpec = tween(AppAnim.REDUCED))
                    else fadeIn(animationSpec = tween(AppAnim.ROW, easing = AppAnim.fastOutSlowIn)) +
                        androidx.compose.animation.slideInVertically(
                            animationSpec = tween(AppAnim.ROW, easing = AppAnim.fastOutSlowIn),
                            initialOffsetY = { 48 }
                        )
                ) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = Space.x1),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(Size.x1)
                            .clip(RoundedCornerShape(Radius.xs))
                            .background(habitTint(habit.color)),
                        contentAlignment = Alignment.Center
                    ) { Text("✓", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    Spacer(Modifier.width(Space.x2))
                    Text(
                        "${habit.icon ?: ""} ${habit.name}",
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "${checks[habit.id]?.count ?: 0}/${habit.dailyTarget}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Tone.muted
                    )
                }
                }
            }
        }

        Spacer(Modifier.height(Space.x4))
        Button(
            onClick = onAddHabit,
            modifier = Modifier.fillMaxWidth().pressScale()
        ) { Text(stringResource(R.string.add_habit)) }
        Spacer(Modifier.height(Space.x2))
    }

    quick?.let { (habit, date) ->
        QuickEditDialog(repo, habit, date, onDismiss = { quick = null })
    }
}

/**
 * 一个待完成习惯：名称行 + 常驻滑块。
 * 不再需要「先点按钮展开」，滑块直接可见；长按名称行仍可打开快捷编辑。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HabitBlock(
    habit: Habit,
    count: Int,
    onLongPress: () -> Unit,
    onConfirm: () -> Unit
) {
    val nameInteraction = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxWidth().padding(vertical = Space.x3)) {
        Row(
            Modifier
                .fillMaxWidth()
                // 原先 onClick 是空的：点名称毫无反应，快捷编辑只能靠长按这个无提示的手势。
                // 现在点击与长按都打开同一个面板，行为可被点按发现；pressScale 给即时反馈。
                .pressScale(interactionSource = nameInteraction)
                .combinedClickable(
                    interactionSource = nameInteraction,
                    indication = androidx.compose.material3.ripple(),
                    onClick = onLongPress, onLongClick = onLongPress
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(habit.icon ?: "·", modifier = Modifier.width(Size.x1), color = habitTint(habit.color))
            Spacer(Modifier.width(Space.x2))
            Text(
                habit.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
            Text(
                "$count/${habit.dailyTarget}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(Space.x2))
        SlideToConfirm(
            label = stringResource(R.string.slide_to_checkin),
            confirmLabel = stringResource(R.string.slide_confirm_action),
            a11yLabel = stringResource(R.string.slide_a11y),
            doneText = stringResource(R.string.slide_done),
            tint = habitTint(habit.color),
            onConfirm = onConfirm
        )
    }
}

/**
 * 滑动验证式打卡（常驻）。
 *
 * 拖到右端 90% 松手才生效；生效后先给 620ms 的完成反馈（轨道填充、对勾、触感振动），
 * 再把结果写库并移动到「已完成」，让反馈看得见。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SlideToConfirm(
    label: String,
    confirmLabel: String,
    a11yLabel: String,
    doneText: String,
    tint: Color,
    onConfirm: () -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var target by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    val knobSize = Size.x3 + Space.x1 // 44dp：与触控热区一致
    val motion = LocalMotion.current
    val velocity = remember { com.xm.habit.ui.VelocityTracker() }

    LaunchedEffect(confirming) {
        if (confirming) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            // 完成反馈时长跟随系统动画缩放；reduced motion 下缩到 150ms。
            // NonCancellable 保住 onConfirm：切 tab / 重组不会让这次打卡无声丢失。
            val feedbackMs = motion.ms(AppAnim.CHECK_PATH + AppAnim.CHECK_TINT)
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                kotlinx.coroutines.delay(feedbackMs.toLong())
                onConfirm()
            }
            confirming = false
            target = 0f
            velocity.reset()
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val padding = Space.x1
        val maxOffset = with(density) {
            (maxWidth - knobSize - padding * 2).toPx().coerceAtLeast(1f)
        }
        val offset by animateFloatAsState(
            targetValue = if (confirming) maxOffset else target.coerceIn(0f, maxOffset),
            animationSpec = if (dragging) snap() else spring(dampingRatio = 0.55f, stiffness = 420f),
            label = "slide"
        )
        val progress = (offset / maxOffset).coerceIn(0f, 1f)
        val trackColor by animateColorAsState(
            targetValue = if (confirming) tint.copy(alpha = 0.22f) else tint.copy(alpha = 0.10f),
            label = "track"
        )

        Box(
            Modifier
                .fillMaxWidth()
                .height(knobSize + padding * 2)
                .clip(RoundedCornerShape(Radius.pill))
                .background(trackColor)
                .border(1.dp, tint.copy(alpha = if (confirming) 0.9f else 0.4f), RoundedCornerShape(Radius.pill))
                .pointerInput(maxOffset) {
                    detectHorizontalDragGestures(
                        onDragStart = { if (!confirming) { dragging = true; velocity.reset() } },
                        onDragEnd = {
                            dragging = false
                            if (!confirming) {
                                // 动量投影：current + v * 0.15，投影过半即提交（快甩也能过）
                                val projected = target + velocity.velocityX() * 0.15f
                                if (projected >= maxOffset * 0.9f || target >= maxOffset * 0.9f) {
                                    confirming = true
                                } else {
                                    target = 0f
                                }
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            target = 0f
                            velocity.reset()
                        }
                    ) { change, dragAmount ->
                        if (!confirming) {
                            change.consume()
                            target = (target + dragAmount).coerceIn(0f, maxOffset)
                            velocity.add(target, 0f, change.uptimeMillis)
                        }
                    }
                }
                .semantics {
                    contentDescription = a11yLabel
                    customActions = listOf(
                        CustomAccessibilityAction(confirmLabel) {
                            confirming = true
                            true
                        }
                    )
                }
        ) {
            // 已滑过的区域填充一层底色，视觉上「填满即完成」
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .height(knobSize + padding * 2)
                    .background(tint.copy(alpha = if (confirming) 0.30f else 0.18f))
            )

            Text(
                when {
                    confirming -> "$doneText ✓"
                    progress > 0.6f -> stringResource(R.string.slide_release)
                    else -> label
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center)
                    .padding(horizontal = knobSize + Space.x2),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = if (confirming) tint else tint.copy(alpha = (1f - progress * 0.85f).coerceIn(0.3f, 1f))
            )

            Box(
                Modifier
                    .padding(padding)
                    .size(knobSize)
                    .offset { IntOffset(offset.roundToInt(), 0) }
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(if (confirming) tint else tint.copy(alpha = if (dragging) 1f else 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (confirming) "✓" else "→",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

/** 本周日期条（周一 → 周日），与「本周」页同源；今天实心高亮。 */
@Composable
private fun WeekDayStrip(dates: List<LocalDate>, today: LocalDate) {
    val labels = WeekUtils.labels()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.x1)) {
        dates.forEachIndexed { index, date ->
            val isToday = date == today
            val isFuture = date.isAfter(today)
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(
                        if (isToday) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                    .padding(vertical = Space.x2),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    labels.getOrNull(index)?.takeLast(1) ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFamily),
                    color = when {
                        isToday -> MaterialTheme.colorScheme.onPrimary
                        isFuture -> Tone.faint
                        else -> Tone.strong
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
