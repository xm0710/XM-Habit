package com.xm.habit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text(stringResource(R.string.today), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.today_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Spacer(Modifier.height(12.dp))
        if (open.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.all_done_today), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
        open.forEach { habit ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((habit.icon ?: "") + " " + habit.name, modifier = Modifier.weight(1f))
                    Button(onClick = { repo.cycleCheck(habit.id, today) }) { Text(stringResource(R.string.check_in)) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.today_done), style = MaterialTheme.typography.titleMedium)
        done.forEach { habit ->
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("✓ ${habit.icon ?: ""} ${habit.name}", modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAddHabit, Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_habit)) }
        Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
    }
}
