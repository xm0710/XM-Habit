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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.data.WeeklyReview
import com.xm.habit.util.WeekUtils
import java.time.LocalDate
import java.util.UUID

@Composable
fun ReviewScreen(repo: Repository) {
    val version by repo.version.collectAsState()
    var offset by remember { mutableStateOf(0L) }
    val start = WeekUtils.weekStart(repo.prefs.weekStart)
    val dates = WeekUtils.dates(LocalDate.now().minusWeeks(offset), start)
    val weekKey = WeekUtils.key(dates.first())
    val existing = repo.review(weekKey)

    var wentWell by remember(existing?.id) { mutableStateOf(existing?.wentWell ?: "") }
    var didntWork by remember(existing?.id) { mutableStateOf(existing?.didntWork ?: "") }
    var focus by remember(existing?.id) { mutableStateOf(existing?.nextWeekFocus ?: "") }
    var mood by remember(existing?.id) { mutableStateOf(existing?.mood ?: 3) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { offset++ }) { Text("‹") }
            Text("$weekKey · ${stringResource(R.string.two_minutes)}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { offset = (offset - 1).coerceAtMost(0) }) { Text("›") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = wentWell, onValueChange = { wentWell = it }, label = { Text(stringResource(R.string.went_well)) }, minLines = 3, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = didntWork, onValueChange = { didntWork = it }, label = { Text(stringResource(R.string.didnt_work)) }, minLines = 3, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = focus, onValueChange = { focus = it }, label = { Text(stringResource(R.string.focus_next_week)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.how_was_week))
        Row {
            (1..5).forEach { value ->
                Button(
                    onClick = { mood = value },
                    modifier = Modifier.padding(end = 4.dp)
                ) { Text(if (value == mood) "●" else "○") }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            repo.saveReview(
                WeeklyReview(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    weekStartDate = weekKey,
                    wentWell = wentWell.ifBlank { null },
                    didntWork = didntWork.ifBlank { null },
                    nextWeekFocus = focus.ifBlank { null },
                    mood = mood,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis()
                )
            )
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.save_reflection)) }

        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.past_reflections), style = MaterialTheme.typography.titleMedium)
        repo.reviews().forEach { r ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(r.weekStartDate, style = MaterialTheme.typography.labelMedium)
                r.wentWell?.let { Text(stringResource(R.string.label_well) + it, style = MaterialTheme.typography.bodySmall) }
                r.didntWork?.let { Text(stringResource(R.string.label_not) + it, style = MaterialTheme.typography.bodySmall) }
                r.nextWeekFocus?.let { Text(stringResource(R.string.label_focus) + it, style = MaterialTheme.typography.bodySmall) }
                TextButton(onClick = { repo.deleteReview(r.id) }) { Text(stringResource(R.string.delete)) }
            }
        }
        Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
    }
}
