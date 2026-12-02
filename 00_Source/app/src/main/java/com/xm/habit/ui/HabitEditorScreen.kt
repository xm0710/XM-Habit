package com.xm.habit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.Habit
import com.xm.habit.data.Repository
import java.util.UUID

private val COLORS = listOf("#1DC7B7", "#E07A5F", "#3D81F6", "#7C5CFC", "#4E7A4E", "#D4A373", "#E45C8E", "#607D8B")

/** 图标库：分组覆盖常见习惯场景，第一项为「不选」。 */
private val ICONS = listOf(
    // 无
    "",
    // 健康作息
    "💧", "🥗", "🍎", "😴", "🦷", "🧴", "🛁",
    // 运动
    "🏃", "💪", "🚴", "🏊", "🧗", "🤸", "⚽", "🏸",
    // 心智
    "📖", "✍️", "🧘", "🎧", "🧠", "🎯", "🗒️", "🧩",
    // 生活
    "🌱", "🪴", "🧹", "🍳", "💊", "⏰", "☀️", "🌙",
    // 学习与工作
    "💻", "📚", "🎨", "🎹", "🗣️", "💡", "📝", "🔬",
    // 情绪与关系
    "❤️", "🙏", "😊", "👨‍👩‍👧", "🐾", "💰", "🚭", "📵"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HabitEditorScreen(repo: Repository, habitId: String?, onDone: () -> Unit) {
    val existing = if (habitId == null) null else repo.habit(habitId)
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var color by remember { mutableStateOf(existing?.color ?: COLORS.first()) }
    var icon by remember { mutableStateOf(existing?.icon ?: "") }
    var weeklyGoal by remember { mutableStateOf(existing?.weeklyGoal ?: 7) }
    var direction by remember { mutableStateOf(existing?.goalDirection ?: "atLeast") }
    var dailyTarget by remember { mutableStateOf(existing?.dailyTarget ?: 1) }
    var partial by remember { mutableStateOf(existing?.partialStreak ?: true) }
    var overshoot by remember { mutableStateOf(existing?.allowOvershoot ?: false) }
    var unit by remember { mutableStateOf(existing?.measureUnit ?: "") }
    var trackDuration by remember { mutableStateOf(existing?.trackDuration ?: false) }
    var reminder by remember { mutableStateOf(existing?.reminderTime ?: "") }
    var cue by remember { mutableStateOf(existing?.cue ?: "") }
    var identity by remember { mutableStateOf(existing?.identityStatement ?: "") }
    var skipDays by remember { mutableStateOf(existing?.skipWeekdays ?: "") }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(if (existing == null) R.string.new_habit else R.string.edit_habit)) },
                navigationIcon = { IconButton(onClick = onDone) { Text("✕") } }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            HelpTip(stringResource(R.string.help_name))
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.color), style = MaterialTheme.typography.labelLarge)
            HelpTip(stringResource(R.string.help_color))
            Row {
                COLORS.forEach { c ->
                    val selected = c == color
                    Box(
                        Modifier
                            .padding(end = 8.dp)
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(android.graphics.Color.parseColor(c)))
                            .then(
                                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp))
                                else Modifier
                            )
                            .clickable { color = c }
                            .semantics { contentDescription = if (selected) "已选中颜色" else "颜色 $c" },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) Text("✓", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.icon), style = MaterialTheme.typography.labelLarge)
            HelpTip(stringResource(R.string.help_icon))
            // 图标网格：8 列自动换行，超出可继续下滑
            FlowRow(
                Modifier.fillMaxWidth(),
                maxItemsInEachRow = 8,
                horizontalArrangement = Arrangement.spacedBy(Space.x1),
                verticalArrangement = Arrangement.spacedBy(Space.x1)
            ) {
                ICONS.forEach { i ->
                    val selected = i == icon
                    Box(
                        Modifier
                            .size(Size.x3)
                            .clip(RoundedCornerShape(Radius.md))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                else Color.Transparent
                            )
                            .then(
                                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(Radius.md))
                                else Modifier
                            )
                            .clickable { icon = i }
                            .semantics { contentDescription = if (selected) "已选中图标" else "图标 ${i.ifEmpty { "无" }}" },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            i.ifEmpty { "—" },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.weekly_goal), modifier = Modifier.weight(1f))
                HelpTip(stringResource(R.string.help_weekly_goal))
                IconButton(onClick = { weeklyGoal = (weeklyGoal - 1).coerceIn(1, 7) }) { Text("−") }
                Text(weeklyGoal.toString())
                IconButton(onClick = { weeklyGoal = (weeklyGoal + 1).coerceIn(1, 7) }) { Text("+") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.at_least))
                HelpTip(stringResource(R.string.help_direction))
            }
            Row {
                Button(onClick = { direction = "atLeast" }, modifier = Modifier.padding(end = 6.dp)) { Text(stringResource(R.string.at_least)) }
                Button(onClick = { direction = "atMost" }) { Text(stringResource(R.string.at_most)) }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.daily_target_limit), modifier = Modifier.weight(1f))
                HelpTip(stringResource(R.string.help_daily_target))
                IconButton(onClick = { dailyTarget = (dailyTarget - 1).coerceIn(1, 20) }) { Text("−") }
                Text(dailyTarget.toString())
                IconButton(onClick = { dailyTarget = (dailyTarget + 1).coerceIn(1, 20) }) { Text("+") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.partial_days_count), modifier = Modifier.weight(1f))
                HelpTip(stringResource(R.string.help_partial))
                Switch(checked = partial, onCheckedChange = { partial = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.allow_overshoot), modifier = Modifier.weight(1f))
                HelpTip(stringResource(R.string.help_overshoot))
                Switch(checked = overshoot, onCheckedChange = { overshoot = it })
            }
            OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text(stringResource(R.string.measure_unit)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            HelpTip(stringResource(R.string.help_measure_unit))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.track_duration), modifier = Modifier.weight(1f))
                HelpTip(stringResource(R.string.help_track_duration))
                Switch(checked = trackDuration, onCheckedChange = { trackDuration = it })
            }
            OutlinedTextField(value = reminder, onValueChange = { reminder = it }, label = { Text(stringResource(R.string.daily_reminder)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), modifier = Modifier.fillMaxWidth())
            HelpTip(stringResource(R.string.help_reminder))
            OutlinedTextField(value = cue, onValueChange = { cue = it }, label = { Text(stringResource(R.string.cue_situation)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            HelpTip(stringResource(R.string.help_cue))
            OutlinedTextField(value = identity, onValueChange = { identity = it }, label = { Text(stringResource(R.string.identity_statement)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            HelpTip(stringResource(R.string.help_identity))
            Text(stringResource(R.string.skip_weekdays_hint))
            HelpTip(stringResource(R.string.help_skip_weekdays))
            OutlinedTextField(value = skipDays, onValueChange = { skipDays = it }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    if (name.isBlank()) return@Button
                    val now = System.currentTimeMillis()
                    val h = Habit(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        name = name.trim(), color = color, icon = icon.ifEmpty { null },
                        weeklyGoal = weeklyGoal, goalDirection = direction, dailyTarget = dailyTarget,
                        partialStreak = partial, allowOvershoot = overshoot,
                        measureUnit = unit.ifBlank { null }, trackDuration = trackDuration,
                        reminderTime = reminder.ifBlank { null }, cue = cue.ifBlank { null },
                        identityStatement = identity.ifBlank { null },
                        skipWeekdays = skipDays.ifBlank { null },
                        sortOrder = existing?.sortOrder ?: (repo.habits().maxOfOrNull { it.sortOrder } ?: 0) + 1,
                        createdAt = existing?.createdAt ?: now, updatedAt = now,
                        archivedAt = existing?.archivedAt
                    )
                    repo.saveHabit(h)
                    onDone()
                },
                Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.save)) }

            if (existing != null) {
                TextButton(onClick = {
                    val now = System.currentTimeMillis()
                    repo.saveHabit(existing.copy(id = UUID.randomUUID().toString(), name = "$name（副本）", createdAt = now, updatedAt = now, sortOrder = existing.sortOrder + 1))
                    onDone()
                }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.duplicate)) }
                TextButton(onClick = { repo.archiveHabit(existing.id, existing.archivedAt == null); onDone() }, Modifier.fillMaxWidth()) {
                    Text(stringResource(if (existing.archivedAt == null) R.string.archive else R.string.restore))
                }
                TextButton(onClick = { repo.deleteHabit(existing.id); onDone() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.delete_permanently)) }
            }
        }
    }
}
