package com.xm.habit.ui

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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.domain.FocusPin
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

@Composable
fun TodayScreen(repo: Repository, onAddHabit: () -> Unit) {
    val version by repo.version.collectAsState()
    val today = LocalDate.now().toString()
    val habits = repo.habits(false).filter { !repo.isSkipped(it.id, today) }
    val checks = repo.checks().filter { it.date == today }.associateBy { it.habitId }
    // 本周聚焦置顶：上周复盘的"下周聚焦"文本里出现的习惯名优先排在前面
    val openRaw = habits.filter { (checks[it.id]?.count ?: 0) == 0 }
    val thisMonday = WeekUtils.dates(LocalDate.now(), WeekUtils.WEEK_START).first()
    val lastWeekKey = thisMonday.minusWeeks(1).toString()
    val focusText = if (repo.prefs.focusPinEnabled) repo.review(lastWeekKey)?.nextWeekFocus.orEmpty() else ""
    val pinnedNames = FocusPin.sortByFocus(openRaw.map { it.name }, focusText, repo.prefs.focusPinEnabled)
    val open = pinnedNames.mapNotNull { name -> openRaw.firstOrNull { it.name == name } }
    val done = habits.filter { (checks[it.id]?.count ?: 0) > 0 }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
        // 顶部 7 个圆点（参考图风格）
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(7) { i ->
                Box(
                    Modifier.size(9.dp).clip(RoundedCornerShape(50))
                        .background(
                            if (i == 6) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        )
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        // 日期标题
        Text(
            "${today} · Week ${WeekUtils.dates(LocalDate.now(), WeekUtils.WEEK_START).first().let { (it.dayOfYear / 7) + 1 }}",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            stringResource(R.string.today_subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
        Spacer(Modifier.height(12.dp))

        // 未完成习惯卡片：浅底圆角 + 行 + 右侧圆角空心方块
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        ) {
            Column(Modifier.padding(12.dp)) {
                if (open.isEmpty()) {
                    Text(stringResource(R.string.all_done_today), modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
                }
                open.forEachIndexed { index, habit ->
                    if (index > 0) Spacer(Modifier.height(4.dp))
                    val count = checks[habit.id]?.count ?: 0
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { repo.cycleCheck(habit.id, today) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(habit.icon ?: "·", modifier = Modifier.width(22.dp), color = MaterialTheme.colorScheme.primary)
                        Text(habit.name.take(12), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("$count/${habit.dailyTarget}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                        Spacer(Modifier.width(12.dp))
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Transparent)
                                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        // 查看复盘入口
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Text(stringResource(R.string.review_week_hint), modifier = Modifier.fillMaxWidth().padding(14.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(12.dp))
        if (done.isNotEmpty()) {
            Text(stringResource(R.string.today_done), style = MaterialTheme.typography.titleSmall)
            done.forEach { habit ->
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✓ ${habit.icon ?: ""} ${habit.name}", modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onAddHabit, Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_habit)) }
        Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
    }
}
