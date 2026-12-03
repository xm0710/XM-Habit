package com.xm.habit.widget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.xm.habit.R
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

/**
 * 本周组件的滚动列表数据源。
 *
 * 为什么必须是这个结构：RemoteViews 里能滚的只有 collection 类
 * （ListView / GridView / StackView + RemoteViewsService）。`ScrollView` 不在
 * `@RemoteView` 白名单里，桌面进程 inflate 会抛 InflateException ——
 * 这是 v1.16.0 beta 4/5「载入窗口小部件时出现问题」的真因。
 *
 * ⚠️ VIVO OriginOS 桌面无法渲染 collection 组件（白板、点击无反应，见
 * [WidgetKit.collectionBroken]），这类设备上 [WeekWidgetProvider] 改走
 * [WeekRows.render] 的静态渲染路径，不再绑定本服务。
 *
 * 分工：
 * - [onDataSetChanged] 跑在 binder 线程，一次性把所有习惯和打卡查好缓存起来
 * - [getViewAt] 每次只拼一行，**不能再查库**（每行都会调一次）
 */
class WeekWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        WeekRowFactory(applicationContext)
}

internal class WeekRowFactory(private val ctx: Context) : RemoteViewsService.RemoteViewsFactory {

    private var rows: List<WeekRows.Row> = emptyList()
    private var skin: WidgetSkin? = null
    private var todayIndex = -1

    override fun onCreate() {
        // 首次由 onDataSetChanged 填数据，这里不做 I/O
    }

    /** binder 线程调用，可以放心查库。 */
    override fun onDataSetChanged() {
        val repo = runCatching { RepoHolder.get(ctx) }.getOrNull() ?: return
        skin = WidgetKit.skin(repo)
        val built = WeekRows.build(repo)
        rows = built.first
        todayIndex = built.second
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews {
        val row = rows.getOrNull(position)
            ?: return RemoteViews(ctx.packageName, R.layout.widget_empty)
        val s = skin ?: return RemoteViews(ctx.packageName, R.layout.widget_empty)
        return WeekRows.render(ctx, row, s, todayIndex, collection = true)
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = false

    override fun onDestroy() {
        rows = emptyList()
    }
}

/**
 * 周组件一行的数据组装与渲染。
 *
 * [WeekRowFactory]（ListView collection，fillInIntent 点击）与
 * [WeekWidgetProvider] 的静态降级（OriginOS 兼容，直接挂 PendingIntent 点击）
 * 共用同一套拼行逻辑，避免两处渲染口径漂移。
 */
internal object WeekRows {

    /** 一个习惯这一行需要的全部数据。 */
    internal class Row(
        val habitId: String,
        val name: String,
        val tint: Int,
        val doneDays: Int,
        val goal: Int,
        /** 7 天的计数，index 0 = 周一 */
        val counts: IntArray,
        /** 7 天的日期字符串，打卡时用 */
        val dates: Array<String>,
        val skipped: BooleanArray,
        val showCount: Boolean
    )

    /**
     * 拉全部习惯 + 本周数据 + 今天在周内的下标。
     * 主线程/ binder 线程都可调（内部只走 Repository 的同步查询）。
     */
    fun build(repo: Repository): Pair<List<Row>, Int> {
        val s = WidgetKit.skin(repo)
        val start = WeekUtils.weekStart(repo.prefs.weekStart)
        val dates = WidgetData.weekDates(start)
        val counts = WidgetData.weekCounts(repo, dates)
        val skips = WidgetData.weekSkips(repo, dates)
        val todayStr = LocalDate.now().toString()
        val todayIndex = dates.indexOfFirst { it.toString() == todayStr }
        val showCount = repo.prefs.showCountOnWidget

        val rows = repo.habits(false).map { habit ->
            Row(
                habitId = habit.id,
                name = (habit.icon ?: "") + habit.name,
                tint = WidgetKit.habitTint(habit.color, s),
                doneDays = WidgetData.weekDoneDays(habit, dates, counts, skips),
                goal = habit.weeklyGoal,
                counts = IntArray(7) { i -> counts[habit.id to dates[i].toString()] ?: 0 },
                dates = Array(7) { i -> dates[i].toString() },
                skipped = BooleanArray(7) { i -> (habit.id to dates[i].toString()) in skips },
                showCount = showCount
            )
        }
        return rows to todayIndex
    }

    /**
     * 拼一行。
     *
     * @param collection true = ListView 里用（点击走 fillInIntent，item 复用不能
     *   setOnClickPendingIntent）；false = 静态渲染（每格直接挂 PendingIntent）。
     */
    fun render(
        ctx: Context,
        row: Row,
        skin: WidgetSkin,
        todayIndex: Int,
        collection: Boolean
    ): RemoteViews {
        val rv = RemoteViews(ctx.packageName, R.layout.widget_week_row)
        WidgetKit.textWithScale(rv, R.id.name, row.name, skin.body, 12f, skin)
        WidgetKit.textWithScale(rv, R.id.count, "${row.doneDays}/${row.goal}", skin.subtitle, 11f, skin)
        for (i in 0..6) {
            WidgetKit.paintDay(
                rv = rv,
                index = i,
                skin = skin,
                habitColor = row.tint,
                count = row.counts[i],
                skipped = row.skipped[i],
                isToday = i == todayIndex,
                showCount = row.showCount
            )
            if (collection) {
                WidgetKit.fillInCell(rv, i, row.habitId, row.dates[i])
            } else {
                WidgetKit.clickCell(rv, i, WidgetKit.checkIn(ctx, row.habitId, row.dates[i]))
            }
        }
        return rv
    }
}
