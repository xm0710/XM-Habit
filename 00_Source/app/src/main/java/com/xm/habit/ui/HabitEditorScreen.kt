package com.xm.habit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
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

    // 名称留空时把输入框置为错误态，而不是让保存按钮静默失效
    var nameTouched by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }

    // 草稿快照：用来判断「有没有没保存的改动」，关闭前据此拦截
    fun signature(): List<Any> = listOf(
        name, color, icon, weeklyGoal, direction, dailyTarget, partial, overshoot,
        unit, trackDuration, reminder, cue, identity, skipDays
    )
    val initialSignature = remember { signature() }
    val dirty = signature() != initialSignature

    fun requestClose() {
        if (dirty) confirmClose = true else onDone()
    }

    BackHandler(enabled = dirty) { confirmClose = true }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(if (existing == null) R.string.new_habit else R.string.edit_habit)) },
                navigationIcon = { IconButton(onClick = { requestClose() }) { Text("✕") } }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(horizontal = Space.screenH, vertical = Space.x3)
                .verticalScroll(rememberScrollState())
        ) {
            // ── 基本：名称 / 颜色 / 图标 ──
            SectionTitle(stringResource(R.string.section_basic))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; nameTouched = true },
                label = { Text(stringResource(R.string.name)) },
                isError = nameTouched && name.isBlank(),
                supportingText = if (nameTouched && name.isBlank()) {
                    { Text(stringResource(R.string.name_required)) }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(Space.x4))
            SectionTitle(stringResource(R.string.color))
            HelpTip(stringResource(R.string.help_color))
            // FlowRow：8 个 36dp 色块在 360dp 屏会超出，改自动换行而不是裁掉最后一个
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
                verticalArrangement = Arrangement.spacedBy(Space.x2)
            ) {
                COLORS.forEach { c ->
                    val selected = c == color
                    val desc = stringResource(R.string.swatch_color, c)
                    Box(
                        Modifier
                            .size(Size.x3)
                            .clip(RoundedCornerShape(Radius.sm))
                            .background(Color(android.graphics.Color.parseColor(c)))
                            .then(
                                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(Radius.sm))
                                else Modifier
                            )
                            .selectable(selected = selected, role = Role.RadioButton) { color = c }
                            .semantics { contentDescription = desc },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) Text("✓", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }

            Spacer(Modifier.height(Space.x4))
            SectionTitle(stringResource(R.string.icon))
            HelpTip(stringResource(R.string.help_icon))
            FlowRow(
                Modifier.fillMaxWidth(),
                maxItemsInEachRow = 8,
                horizontalArrangement = Arrangement.spacedBy(Space.x1),
                verticalArrangement = Arrangement.spacedBy(Space.x1)
            ) {
                ICONS.forEach { i ->
                    val selected = i == icon
                    val desc = if (i.isEmpty()) stringResource(R.string.swatch_icon_none)
                    else stringResource(R.string.swatch_icon, i)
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
                            .selectable(selected = selected, role = Role.RadioButton) { icon = i }
                            .semantics { contentDescription = desc },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            i.ifEmpty { "—" },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected) MaterialTheme.colorScheme.primary else Tone.strong
                        )
                    }
                }
            }

            // ── 目标：周目标 / 方向 / 每日目标 ──
            Spacer(Modifier.height(Space.x6))
            SectionTitle(stringResource(R.string.section_goal))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.weekly_goal), modifier = Modifier.weight(1f))
                HelpTip(stringResource(R.string.help_weekly_goal))
                IconButton(onClick = { weeklyGoal = (weeklyGoal - 1).coerceIn(1, 7) }) { Text("−") }
                Text(weeklyGoal.toString(), style = MaterialTheme.digitStyle)
                IconButton(onClick = { weeklyGoal = (weeklyGoal + 1).coerceIn(1, 7) }) { Text("+") }
            }
            Spacer(Modifier.height(Space.x2))

            // 方向：必须有选中态，否则用户看不出当前选的是「至少」还是「最多」
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.goal_direction), modifier = Modifier.weight(1f))
                HelpTip(stringResource(R.string.help_direction))
            }
            Spacer(Modifier.height(Space.x2))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.md))
                    .border(1.dp, Tone.hairline, RoundedCornerShape(Radius.md))
            ) {
                listOf(
                    "atLeast" to R.string.at_least,
                    "atMost" to R.string.at_most
                ).forEach { (value, labelRes) ->
                    val selected = direction == value
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(Radius.md))
                            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .selectable(selected = selected, role = Role.RadioButton) { direction = value }
                            .padding(vertical = Space.x3),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else Tone.muted
                        )
                    }
                }
            }

            Spacer(Modifier.height(Space.x3))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.daily_target_limit), modifier = Modifier.weight(1f))
                HelpTip(stringResource(R.string.help_daily_target))
                IconButton(onClick = { dailyTarget = (dailyTarget - 1).coerceIn(1, 20) }) { Text("−") }
                Text(dailyTarget.toString(), style = MaterialTheme.digitStyle)
                IconButton(onClick = { dailyTarget = (dailyTarget + 1).coerceIn(1, 20) }) { Text("+") }
            }

            // ── 进阶：默认收起，避免 18 个控件平铺把主流程埋掉 ──
            Spacer(Modifier.height(Space.x6))
            var advanced by remember { mutableStateOf(false) }
            TextButton(onClick = { advanced = !advanced }, Modifier.fillMaxWidth()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.advanced_options) + if (advanced) "  ▴" else "  ▾")
                    if (!advanced) {
                        Text(
                            stringResource(R.string.advanced_options_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = Tone.muted
                        )
                    }
                }
            }
            if (advanced) {
                // 统一间距：删掉 HelpTip 占位后各字段不能首尾相接
                Column(verticalArrangement = Arrangement.spacedBy(Space.x1)) {
                SwitchRow(stringResource(R.string.partial_days_count), stringResource(R.string.help_partial), partial) { partial = it }
                SwitchRow(stringResource(R.string.allow_overshoot), stringResource(R.string.help_overshoot), overshoot) { overshoot = it }
                // 字段统一布局：标题在框外，说明收进框内 placeholder，不再有游离的 ? 图标
                Text(stringResource(R.string.measure_unit), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = unit, onValueChange = { unit = it }, placeholder = { Text(stringResource(R.string.unit_placeholder)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SwitchRow(stringResource(R.string.track_duration), stringResource(R.string.help_track_duration), trackDuration) { trackDuration = it }
                Text(stringResource(R.string.daily_reminder), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = reminder, onValueChange = { reminder = it }, placeholder = { Text(stringResource(R.string.reminder_placeholder)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.cue_situation), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = cue, onValueChange = { cue = it }, placeholder = { Text(stringResource(R.string.cue_placeholder)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.identity_statement), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = identity, onValueChange = { identity = it }, placeholder = { Text(stringResource(R.string.identity_placeholder)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.rest_days), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = skipDays, onValueChange = { skipDays = it }, placeholder = { Text(stringResource(R.string.rest_days_placeholder)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }

            Spacer(Modifier.height(Space.x4))
            Button(
                onClick = {
                    nameTouched = true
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
                Modifier.fillMaxWidth().pressScale()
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
                // 永久删除不可撤销，必须二次确认
                TextButton(onClick = { confirmDelete = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.delete_permanently)) }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    existing?.let { repo.deleteHabit(it.id) }
                    confirmDelete = false
                    onDone()
                }) { Text(stringResource(R.string.delete_permanently)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text(stringResource(R.string.discard_changes)) },
            text = { Text(stringResource(R.string.discard_changes_desc)) },
            confirmButton = { TextButton(onClick = { onDone() }) { Text(stringResource(R.string.discard)) } },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(stringResource(R.string.keep_editing)) } }
        )
    }
}

/** 分组小标题：让 18 个控件分成看得懂的几段。 */
@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Tone.muted)
    Spacer(Modifier.height(Space.x1))
}

@Composable
private fun SwitchRow(label: String, help: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        HelpTip(help)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
