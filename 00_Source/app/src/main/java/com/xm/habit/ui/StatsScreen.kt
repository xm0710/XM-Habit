package com.xm.habit.ui

import android.graphics.Color.parseColor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.Habit
import com.xm.habit.data.Repository
import com.xm.habit.domain.CheckLogic
import com.xm.habit.domain.HeatmapData
import com.xm.habit.domain.StreakStats
import com.xm.habit.util.WeekUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val HEAT_WEEKS = 5

/**
 * 热力图色阶：由当前主题的 surfaceVariant → primary 插值生成。
 *
 * 原来这里把底色和 5 档绿写死在代码里，只有深墨主题成立；
 * 暖白/苔绿/少女粉进详情页都会撞出一块深色卡，等于 4 套主题里有 3 套破相。
 */
@Composable
private fun heatScale(): List<Color> {
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    return listOf(
        empty,
        lerp(empty, accent, 0.30f),
        lerp(empty, accent, 0.55f),
        lerp(empty, accent, 0.80f),
        accent
    )
}

/**
 * 柱状条生长进度：实现已提到 [barGrowProgress]（公用件，周视图进度条也用它）。
 * 这里保留转发只是为了让调用点读起来更短，语义完全一致。
 */
@Composable
private fun grownProgress(target: Float, index: Int = 0): Float = barGrowProgress(target, index)

/** 单个习惯的全部统计（卡片正面与详情页共用，避免两处口径不一致）。 */
private data class HabitFacts(
    val totalChecks: Int,
    val streak: StreakStats.Result,
    val thisWeekTotal: Int,
    val monthMetWeeks: Int,
    val noteCount: Int,
    val countMap: Map<String, Int>
)

private fun factsOf(repo: Repository, habit: Habit, today: LocalDate, monday: LocalDate): HabitFacts {
    val countMap = repo.checks(habit.id).associate { it.date to it.count }
    val streak = StreakStats.compute(countMap, today, habit.dailyTarget, habit.partialStreak)
    val monthMet = (0 until HEAT_WEEKS).count { w ->
        val weekStart = monday.minusWeeks((HEAT_WEEKS - 1 - w).toLong())
        val doneDays = (0..6).count { d ->
            val c = countMap[weekStart.plusDays(d.toLong()).toString()] ?: 0
            CheckLogic.dayCounts(c, habit.dailyTarget, habit.partialStreak)
        }
        if (habit.goalDirection == "atMost") doneDays <= habit.weeklyGoal else doneDays >= habit.weeklyGoal
    }
    return HabitFacts(
        totalChecks = countMap.values.sum(),
        streak = streak,
        thisWeekTotal = HeatmapData.weeklyTotal(countMap, monday),
        monthMetWeeks = monthMet,
        noteCount = repo.notes(habit.id).size,
        countMap = countMap
    )
}

@Composable
fun StatsScreen(repo: Repository) {
    // 读取 version 才算订阅，数据变更后列表立即刷新
    val version by repo.version.collectAsState()
    val habits = remember(version) { repo.habits(false) }
    var openedId by remember { mutableStateOf<String?>(null) }
    val opened = habits.firstOrNull { it.id == openedId }

    // 详情页先返回列表（逐层返回）
    BackHandler(enabled = opened != null) { openedId = null }

    val today = LocalDate.now()
    val monday = WeekUtils.dates(today, WeekUtils.WEEK_START).first()

    /*
     * 列表 ⇄ 详情补转场（用户反馈「统计没有进入二级动画」）。
     *
     * 语义做成和主 tab 一致的空间关系：详情从右侧整屏推进，返回时右侧整屏退出，
     * 列表只在原地让位——「从哪来、回哪去」，不玩淡入淡出那种没有方向感的切页。
     * targetState 用 openedId 而不是 Habit 对象：Habit 是 data class，打卡后
     * 对象内容变化会让 AnimatedContent 误以为换了一页，重新播一次转场。
     */
    val subWidth = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics.widthPixels
    val motion = LocalMotion.current
    AnimatedContent(
        targetState = openedId,
        transitionSpec = {
            val opening = targetState != null
            val enter = if (motion.reduced) {
                fadeIn(animationSpec = tween(AppAnim.REDUCED))
            } else if (opening) {
                slideInHorizontally(initialOffsetX = { subWidth }) +
                    fadeIn(animationSpec = tween(AppAnim.PAGE))
            } else {
                fadeIn(animationSpec = tween(AppAnim.PAGE))
            }
            val exit = if (motion.reduced) {
                fadeOut(animationSpec = tween(AppAnim.REDUCED))
            } else if (opening) {
                fadeOut(animationSpec = tween(AppAnim.PAGE))
            } else {
                slideOutHorizontally(targetOffsetX = { subWidth }) +
                    fadeOut(animationSpec = tween(AppAnim.PAGE))
            }
            (enter togetherWith exit) using null
        },
        label = "statsSub"
    ) { id ->
        val habit = habits.firstOrNull { it.id == id }
        if (habit != null) {
            HabitDetail(
                repo = repo,
                habit = habit,
                today = today,
                monday = monday,
                onBack = { openedId = null }
            )
        } else {
            StatsList(
                repo = repo,
                habits = habits,
                today = today,
                monday = monday,
                onOpen = { openedId = it.id }
            )
        }
    }
}

/** 列表：每个习惯一张「银行卡」——正面放最关键的信息，左侧箭头进详情。 */
@Composable
private fun StatsList(
    repo: Repository,
    habits: List<Habit>,
    today: LocalDate,
    monday: LocalDate,
    onOpen: (Habit) -> Unit
) {
    /*
     * 数据算一次就够：转场期间新旧两页会同时组合，factsOf 是「每个习惯查一遍打卡」，
     * 不加 remember 的话这 280ms 里列表要查两遍库（N 个习惯 × 2），
     * 正是之前周视图切页掉帧的同一类问题。
     *
     * habits 本身来自 remember(version)，版本一变就是新实例，天然充当失效信号。
     */
    val facts = remember(habits, today, monday) {
        habits.associate { it.id to factsOf(repo, it, today, monday) }
    }
    val grandTotal = facts.values.sumOf { it.totalChecks }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(stringResource(R.string.tab_stats), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(Space.x1))
        if (habits.isEmpty()) {
            Text(
                stringResource(R.string.stats_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = Tone.muted
            )
        } else {
            Text(
                stringResource(R.string.stats_overview, habits.size, grandTotal),
                style = MaterialTheme.typography.bodySmall,
                color = Tone.muted
            )
        }
        Spacer(Modifier.height(Space.x3))

        habits.forEach { habit ->
            val f = facts[habit.id] ?: return@forEach
            HabitBankCard(habit = habit, facts = f, onOpen = { onOpen(habit) })
            Spacer(Modifier.height(Space.x3))
        }

        // 同上：给心情回顾也加 remember，避免转场/滚动时反复查库
        val reviews = remember(habits) { repo.reviews().take(8).reversed() }
        if (reviews.isNotEmpty()) {
            Spacer(Modifier.height(Space.x2))
            Text(stringResource(R.string.mood_recent_weeks), style = MaterialTheme.typography.titleMedium)
            reviews.forEachIndexed { idx, r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.weekStartDate, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Box(
                        Modifier
                            .width(120.dp)
                            .height(12.dp)
                            .clip(RoundedCornerShape(Radius.sm))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        // 首次生长 800ms + 错峰 40ms；数据更新只过渡不重播
                        val moodProgress = grownProgress(((r.mood ?: 0) / 5f).coerceIn(0f, 1f), idx)
                        Box(
                            Modifier
                                .fillMaxWidth(moodProgress)
                                .height(12.dp)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 0.dp, bottomEnd = 0.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.x4))
    }
}

/**
 * 银行卡式卡片。
 *
 * 左侧 44dp 是独立的箭头按钮（带无障碍标签），点击进入详情；
 * 右侧正面：习惯名 + 累计次数 + 当前连胜 + 最高连胜 + 每周目标。
 */
@Composable
private fun HabitBankCard(habit: Habit, facts: HabitFacts, onOpen: () -> Unit) {
    val seed = habitTint(habit.color)
    // 浅色习惯色先压暗，保证白字可读
    val base = if (seed.luminance() > 0.62f) lerp(seed, Color.Black, 0.28f) else seed
    val deep = lerp(base, Color.Black, 0.52f)
    val arrowDesc = stringResource(R.string.stats_open_detail)

    Box(
        Modifier
            .fillMaxWidth()
            .height(152.dp)
            .clip(RoundedCornerShape(Radius.xl))
            .background(Brush.linearGradient(listOf(base, deep)))
            // 整张卡都能点：原来只有右侧 40dp 竖条可点，点卡面毫无反应
            .clickable(onClick = onOpen),
    ) {
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = Space.x4, end = Space.x2, top = Space.x3, bottom = Space.x3)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("XM · HABIT", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.weight(1f))
                    Text(habit.icon ?: "•", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(Space.x1))
                Text(
                    habit.name,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(Space.x2))

                // 中部：两个大数字（等宽字体，银行卡卡号观感）
                Row(verticalAlignment = Alignment.Bottom) {
                    BigNumber(facts.totalChecks.toString(), stringResource(R.string.stats_total_checks))
                    Spacer(Modifier.width(Space.x6))
                    BigNumber(facts.streak.current.toString(), stringResource(R.string.stats_current_streak))
                }
                Spacer(Modifier.weight(1f))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.stats_longest_streak) + " " + facts.streak.longest,
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(R.string.stats_per_week, habit.weeklyGoal),
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            // 右侧：进入详情的箭头按钮（热区取满卡片高度）
            Box(
                Modifier
                    .width(Size.x3)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable(onClick = onOpen)
                    .semantics { contentDescription = arrowDesc },
                contentAlignment = Alignment.Center
            ) {
                Text("›", color = Color.White, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
private fun BigNumber(value: String, label: String) {
    Column {
        Text(value, color = Color.White, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFamily))
        Text(label, color = Color.White.copy(alpha = 0.68f), style = MaterialTheme.typography.labelSmall)
    }
}

/** 详情页：热力图 + 全部信息。 */
@Composable
private fun HabitDetail(
    repo: Repository,
    habit: Habit,
    today: LocalDate,
    monday: LocalDate,
    onBack: () -> Unit
) {
    val version by repo.version.collectAsState()
    val facts = remember(habit.id, version) { factsOf(repo, habit, today, monday) }
    val skipSet = remember(habit.id, version) { repo.skips(habit.id).map { it.date }.toSet() }
    val cells = remember(habit.id, facts.countMap, skipSet) {
        HeatmapData.build(HEAT_WEEKS, today, facts.countMap, skipSet, habit.dailyTarget)
    }
    var selectedCell by remember { mutableStateOf<HeatmapData.Cell?>(null) }
    val tint = habitTint(habit.color)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.stats_back), color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(6.dp))

        Text(
            "${habit.icon ?: ""} ${habit.name}",
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            stringResource(R.string.stats_detail_head, stringResource(R.string.tab_stats)),
            style = MaterialTheme.typography.labelSmall,
            color = Tone.muted
        )
        Spacer(Modifier.height(Space.x3))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(stringResource(R.string.stats_total_checks), facts.totalChecks.toString(), tint, Modifier.weight(1f))
            StatTile(stringResource(R.string.stats_current_streak), facts.streak.current.toString(), tint, Modifier.weight(1f))
            StatTile(stringResource(R.string.stats_longest_streak), facts.streak.longest.toString(), tint, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        val weekCap = maxOf(1, habit.dailyTarget * 7)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .padding(Space.x3)
        ) {
            Text(stringResource(R.string.weekly_total, facts.thisWeekTotal), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Tone.track)
            ) {
                val weekProgress = grownProgress((facts.thisWeekTotal.toFloat() / weekCap).coerceIn(0f, 1f))
                Box(
                    Modifier
                        .fillMaxWidth(weekProgress)
                        .height(6.dp)
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 0.dp, bottomEnd = 0.dp))
                        .background(tint)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.stats_month_met, facts.monthMetWeeks) + " · " +
                    stringResource(R.string.stats_notes_count, facts.noteCount),
                style = MaterialTheme.typography.labelSmall,
                color = Tone.muted
            )
        }
        Spacer(Modifier.height(14.dp))

        HeatmapCard(cells = cells, selectedDate = selectedCell?.date, onCellClick = { selectedCell = it })
        selectedCell?.let { c ->
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.heatmap_cell_desc, c.date.toString(), c.count), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.heatmap_legend_less), style = MaterialTheme.typography.labelSmall, color = Tone.muted)
            heatScale().forEach { c ->
                Box(
                    Modifier
                        .padding(horizontal = 2.dp)
                        .size(10.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(c)
                )
            }
            Text(stringResource(R.string.heatmap_legend_more), style = MaterialTheme.typography.labelSmall, color = Tone.muted)
        }

        Spacer(Modifier.height(16.dp))
        InfoRow(
            stringResource(R.string.weekly_goal),
            "${habit.weeklyGoal} · " + stringResource(if (habit.goalDirection == "atLeast") R.string.at_least else R.string.at_most)
        )
        InfoRow(stringResource(R.string.daily_target_limit), habit.dailyTarget.toString())
        InfoRow(
            stringResource(R.string.stats_month_met_label),
            stringResource(R.string.stats_weeks_value, facts.monthMetWeeks)
        )
        InfoRow(
            stringResource(R.string.stats_created_at, "").trim(),
            Instant.ofEpochMilli(habit.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        )
        Spacer(Modifier.height(Space.x4))
    }
}

@Composable
private fun StatTile(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(Radius.lg))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(vertical = Space.x3),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFamily), color = tint)
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = Tone.muted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = Tone.muted
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** 习惯颜色解析，异常时回落到主题主色。 */
@Composable
private fun habitTint(hex: String): Color = try {
    Color(parseColor(hex))
} catch (e: Exception) {
    MaterialTheme.colorScheme.primary
}

/**
 * 主题内的贡献矩阵：列为周、行为周一到周日，颜色深浅代表完成度。
 *
 * 底色与色阶全部来自当前主题，所以四套配色下都不会撞出色块。
 * 格子从 14dp 提到 18dp——14dp 的点击目标连手指肚都盖不住。
 */
@Composable
private fun HeatmapCard(
    cells: List<HeatmapData.Cell>,
    selectedDate: java.time.LocalDate?,
    onCellClick: (HeatmapData.Cell) -> Unit
) {
    val scale = heatScale()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.lg))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, Tone.hairline, RoundedCornerShape(Radius.lg))
            .padding(Space.x3)
    ) {
        Text(stringResource(R.string.heatmap_weeks), color = Tone.muted, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(Space.x2))
        Column {
            for (row in 0 until 7) {
                Row {
                    for (col in 0 until HEAT_WEEKS) {
                        val cell = cells.getOrNull(col * 7 + row) ?: continue
                        val isSelected = selectedDate == cell.date
                        Box(
                            Modifier
                                .padding(end = 4.dp, bottom = 4.dp)
                                .size(18.dp)
                                .clip(RoundedCornerShape(Radius.xs))
                                .background(scale[cell.level])
                                .then(
                                    if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(Radius.xs))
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
