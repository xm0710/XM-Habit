package com.xm.habit.ui

import android.graphics.Color.parseColor
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.DayMeasurement
import com.xm.habit.data.Habit
import com.xm.habit.data.Repository
import com.xm.habit.domain.CheckLogic
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(repo: Repository, onAddHabit: () -> Unit, onEditHabit: (String) -> Unit) {
    val version by repo.version.collectAsState()
    var anchor by remember { mutableStateOf(LocalDate.now()) }
    var quick by remember { mutableStateOf<Pair<Habit, String>?>(null) }

    val start = WeekUtils.weekStart(repo.prefs.weekStart)
    val dates = WeekUtils.dates(anchor, start)
    val from = dates.first().toString()
    val to = dates.last().toString()
    val habits = repo.habits(false)
    val checks = repo.checks(from = from, to = to).associateBy { it.habitId to it.date }
    val skips = repo.skips().map { it.habitId to it.date }.toSet()
    val noteDays = repo.notes().map { it.habitId to it.date }.toSet()
    val today = LocalDate.now().toString()

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // 顶部：7 个青绿圆点（原版页面指示器风格）
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(7) { i ->
                Box(
                    Modifier
                        .size(9.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (i == dates.indexOfFirst { it.toString() == today }.coerceAtLeast(0))
                                MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        )
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        // 周范围标题 + 翻周
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { anchor = anchor.minusWeeks(1) }) { Text("‹") }
            Column(Modifier.weight(1f)) {
                Text(
                    "This week · ${dates.first().monthValue}/${dates.first().dayOfMonth} – ${dates.last().monthValue}/${dates.last().dayOfMonth}",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            IconButton(onClick = { anchor = LocalDate.now() }) { Text("•") }
            IconButton(onClick = { anchor = anchor.plusWeeks(1) }) { Text("›") }
        }
        Spacer(Modifier.height(10.dp))

        // 周网格卡片：浅灰底 + 圆角（参考图风格）
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.habit), modifier = Modifier.width(104.dp), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                            dates.forEach { date ->
                                Text(
                                    WeekUtils.labels(start)[dates.indexOf(date)].take(3),
                                    modifier = Modifier.width(42.dp),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (date.toString() == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        habits.forEach { habit ->
                            val doneDays = weekDaysDone(repo, habit, from, to)
                            val editDesc = stringResource(R.string.edit_habit_desc)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                Row(Modifier.width(104.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text((habit.icon ?: "") + " " + habit.name.take(8), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                        Text("$doneDays/${habit.weeklyGoal}", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                                    }
                                    Box(
                                        Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onEditHabit(habit.id) }
                                            .semantics { contentDescription = editDesc },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("⚙", style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                                    }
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
                                        onClick = { repo.cycleCheck(habit.id, date.toString()) },
                                        onLongClick = { quick = habit to date.toString() }
                                    )
                                }
                            }
                        }
                        if (habits.isEmpty()) {
                            Text(stringResource(R.string.no_active_habits), modifier = Modifier.padding(vertical = 16.dp))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.tap_checkin_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        // 周复盘入口（参考图的 "How was your week?" 按钮）
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Text(
                stringResource(R.string.review_week_hint),
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(12.dp))
        Button(onClick = onAddHabit, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_habit)) }
        Spacer(Modifier.height(8.dp))
        val reached = habits.count { h -> weekDaysDone(repo, h, from, to) >= h.weeklyGoal }
        Text(
            stringResource(R.string.week_progress, reached, habits.size),
            style = MaterialTheme.typography.bodySmall
        )
        Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
    }

    quick?.let { (habit, date) ->
        QuickEditDialog(repo, habit, date, onDismiss = { quick = null })
    }
}

/** 单个打卡格子：alpha 渐变动画 + 超额边框 + 笔记角标。 */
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
    onLongClick: () -> Unit
) {
    val base = try { Color(parseColor(habit.color)) } catch (e: Exception) { MaterialTheme.colorScheme.primary }
    val targetAlpha = when {
        skipped -> 0f
        count > 0 -> CheckLogic.cellAlpha(count, habit.dailyTarget)
        isToday -> 0.16f
        else -> 0f
    }
    val alpha by androidx.compose.runtime.rememberUpdatedState(targetAlpha)
    val animatedAlpha = animateCellAlpha(alpha)
    val overTarget = habit.allowOvershoot && habit.dailyTarget > 0 && count > habit.dailyTarget
    val bg = when {
        skipped -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        count > 0 -> base.copy(alpha = animatedAlpha)
        isToday -> Color.Transparent
        else -> Color.Transparent
    }
    // 参考图风格：未完成=浅描边空心方块，今日=主色描边，完成=实心填充
    val borderColor = when {
        skipped -> MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        count > 0 -> Color.Transparent
        isToday -> base
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    }
    val label = when {
        skipped -> "–"
        count > 0 && habit.dailyTarget > 1 -> count.toString()
        count > 0 -> "✓"
        hasNote -> "•"
        else -> ""
    }
    Box(
        Modifier
            .padding(2.dp)
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
            .then(if (overTarget) Modifier.drawBehind { drawRect(base, style = Stroke(width = 3f)) } else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (count > 0 && !skipped) Color.White else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.digitStyle
        )
        if (hasNote && count == 0 && !skipped) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .align(Alignment.TopEnd)
            )
        }
    }
}

private fun weekDaysDone(repo: Repository, habit: Habit, from: String, to: String): Int =
    repo.checks(habit.id, from, to).count { c ->
        c.count > 0 && (habit.partialStreak || c.count >= habit.dailyTarget)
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
