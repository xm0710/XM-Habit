package com.xm.habit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.domain.CheckLogic
import com.xm.habit.domain.HeatmapData
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

private val HEAT_BG = Color(0xFF141C1F)
private val EMPTY_CELL = Color(0xFF2A373B)
private val SELECTED_BORDER = Color(0xFFFFFFFF)
private val HEAT_COLORS = listOf(
    Color(0xFF2A373B), Color(0xFF2E6B57), Color(0xFF3FA37B), Color(0xFF5FD3A0), Color(0xFF8FE8BE)
)
private const val HEAT_WEEKS = 5

@Composable
fun StatsScreen(repo: Repository) {
    val version by repo.version.collectAsState()
    val habits = repo.habits(false)
    var selectedId by remember { mutableStateOf<String?>(null) }
    val habit = habits.firstOrNull { it.id == selectedId } ?: habits.firstOrNull()
    var selectedCell by remember { mutableStateOf<HeatmapData.Cell?>(null) }

    val today = LocalDate.now()
    val monday = WeekUtils.dates(today, WeekUtils.WEEK_START).first()

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text(stringResource(R.string.shape_of_week), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth()) {
            habits.forEach { h ->
                Text(
                    h.icon ?: h.name.take(1),
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (h.id == habit?.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { selectedId = h.id; selectedCell = null }
                        .padding(10.dp),
                    color = if (h.id == habit?.id) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (habit == null) {
            Text(stringResource(R.string.stats_empty))
        } else {
            val countMap = repo.checks(habit.id).associate { it.date to it.count }
            val skipSet = repo.skips(habit.id).map { it.date }.toSet()
            val cells = remember(habit.id, countMap, skipSet) {
                HeatmapData.build(HEAT_WEEKS, today, countMap, skipSet, habit.dailyTarget)
            }
            val thisWeekTotal = HeatmapData.weeklyTotal(countMap, monday)
            val achievedWeeks = (0 until HEAT_WEEKS).count { w ->
                val weekStart = monday.minusWeeks((HEAT_WEEKS - 1 - w).toLong())
                val doneDays = (0..6).count { d ->
                    val c = countMap[weekStart.plusDays(d.toLong()).toString()] ?: 0
                    CheckLogic.dayCounts(c, habit.dailyTarget, habit.partialStreak)
                }
                if (habit.goalDirection == "atMost") doneDays <= habit.weeklyGoal else doneDays >= habit.weeklyGoal
            }
            val totalChecks = countMap.values.sum()

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("${habit.icon ?: ""} ${habit.name} · ${stringResource(R.string.weekly_goal)} ${habit.weeklyGoal}（${stringResource(if (habit.goalDirection == "atLeast") R.string.at_least else R.string.at_most)}）")
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.weekly_total, thisWeekTotal), style = MaterialTheme.typography.titleMedium)
                    Text("累计打卡 $totalChecks 次 · 近一个月达成 $achievedWeeks 周", style = MaterialTheme.typography.bodySmall)

                    Spacer(Modifier.height(12.dp))
                    val weekCap = maxOf(1, habit.dailyTarget * 7)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(EMPTY_CELL)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth((thisWeekTotal.toFloat() / weekCap).coerceIn(0f, 1f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(HEAT_COLORS[3])
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("$thisWeekTotal/$weekCap", style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.height(12.dp))

                    HeatmapCard(cells = cells, selectedDate = selectedCell?.date, onCellClick = { selectedCell = it })
                    selectedCell?.let { c ->
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.heatmap_cell_desc, c.date.toString(), c.count), style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.heatmap_legend_less), style = MaterialTheme.typography.labelSmall)
                        HEAT_COLORS.forEach { c ->
                            Box(
                                Modifier
                                    .padding(horizontal = 2.dp)
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(c)
                            )
                        }
                        Text(stringResource(R.string.heatmap_legend_more), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        val reviews = repo.reviews().take(8).reversed()
        if (reviews.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.mood_recent_weeks), style = MaterialTheme.typography.titleMedium)
            reviews.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(r.weekStartDate, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Box(
                        Modifier
                            .height(12.dp)
                            .fillMaxWidth((r.mood ?: 0) / 5f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
    }
}

/** 深色圆角卡片内的贡献矩阵：列为周、行为周一到周日，颜色深浅代表完成度。 */
@Composable
private fun HeatmapCard(
    cells: List<HeatmapData.Cell>,
    selectedDate: java.time.LocalDate?,
    onCellClick: (HeatmapData.Cell) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(HEAT_BG)
            .padding(12.dp)
    ) {
        Text(stringResource(R.string.heatmap_weeks), color = Color(0xFF9FB3AE), style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(8.dp))
        Column {
            for (row in 0 until 7) {
                Row {
                    for (col in 0 until HEAT_WEEKS) {
                        val cell = cells.getOrNull(col * 7 + row) ?: continue
                        val isSelected = selectedDate == cell.date
                        Box(
                            Modifier
                                .padding(end = 3.dp, bottom = 3.dp)
                                .size(12.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(HEAT_COLORS[cell.level])
                                .then(
                                    if (isSelected) Modifier.border(2.dp, SELECTED_BORDER, RoundedCornerShape(2.dp))
                                    else Modifier
                                )
                                .clickable { onCellClick(cell) }
                                .semantics { contentDescription = "${cell.date}：${cell.count} 次" }
                        )
                    }
                }
            }
        }
    }
}
