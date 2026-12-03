package com.xm.habit.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import com.xm.habit.util.WeekUtils
import java.time.LocalDate

/**
 * 本周组件：顶栏 7 个进度点 + 星期表头（固定）+ 可上下滚动的习惯列表。
 *
 * 三条关键约束（都是踩坑换来的，别轻易改）：
 *
 * 1. **默认走 ListView + [WeekWidgetService]**（可滚动）。RemoteViews 里能滚的只有
 *    collection 类；`ScrollView` 不在 `@RemoteView` 白名单，桌面进程 inflate 会抛
 *    InflateException 并显示「载入窗口小部件时出现问题」，而 App 侧完全无感 ——
 *    这是 v1.16.0 beta 4/5 加载失败的真因。
 *    ⚠️ VIVO OriginOS 桌面无法渲染 collection 组件（白板、点击无反应），见
 *    [WidgetKit.collectionBroken] —— 这类设备改走 week_static 静态渲染。
 *
 * 2. **7 个格子预置在 `widget_week_row.xml` 里靠 weight 均分**。动态 `addView` 会丢
 *    `layout_weight`，格子只能固定 22dp，两侧留一大片空白。
 *
 * 3. **列表点击走 fillInIntent**，不能用 `setOnClickPendingIntent`（item 复用会互相覆盖）。
 */
class WeekWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val repo = runCatching { RepoHolder.get(context) }.getOrNull()
        val msg = context.getString(R.string.widget_load_failed)
        ids.forEach { id ->
            if (repo == null) {
                manager.updateAppWidget(id, WidgetKit.fallback(context, msg))
            } else {
                refresh(context, manager, id, repo)
            }
        }
    }

    /** 拉伸组件只影响可见行数，ListView 自己处理，但顶栏要按新尺寸刷新一次。 */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle
    ) {
        val repo = runCatching { RepoHolder.get(context) }.getOrNull() ?: return
        refresh(context, manager, widgetId, repo)
    }

    /**
     * 周组件自检档位（v1.21 beta3 教训）：
     * - 静态模式（OriginOS）：没有 setRemoteAdapter，可以完整 apply 自检；
     * - collection 模式：完整 apply 在 App 侧**必抛** ActionException
     *   「ListView can't use method with RemoteViews: setRemoteViewsAdapterIntent」
     *   —— setRemoteAdapter 无法离屏 apply，这不是渲染问题，误开完整自检会把
     *   小米等正常设备上的周组件全部降级成灰字。布局合法性由 build() 里的
     *   [WidgetKit.checkLayout] 覆盖（ScrollView 这类非白名单 View 在那里就会炸）。
     */
    private fun refresh(context: Context, manager: AppWidgetManager, id: Int, repo: Repository) {
        if (WidgetKit.collectionBroken()) {
            WidgetKit.update(context, manager, id, "week") { build(context, repo, id) }
        } else {
            WidgetKit.update(context, manager, id, "week", checkInflate = false) {
                build(context, repo, id)
            }
        }
    }

    companion object {
        /**
         * 低于这个高度就收起星期表头。
         *
         * 算法：内边距 20 + 顶栏 26 + 表头 15 + 一行 44 ≈ 105dp。
         * 表头字体压到 9sp、行高 14dp 后省了 2dp，阈值同步下调，尽量在 2 格时也保住表头。
         * 收到表头后 20 + 26 + 44 = 90dp 刚好能放一行，所以缩放下限仍定在 90dp。
         */
        private const val MIN_WITH_HEADER_DP = 106

        fun build(context: Context, repo: Repository, widgetId: Int): RemoteViews {
            // 含 ListView 的布局不能完整 apply 自检（setRemoteAdapter 无法离屏 apply，
            // 必抛 ActionException），只验布局本身能否被 RemoteViews 接受 ——
            // ScrollView 这类非白名单 View 在这里就会炸
            WidgetKit.checkLayout(context, R.layout.widget_week)?.let { throw it }
            WidgetKit.checkLayout(context, R.layout.widget_week_row)?.let { throw it }

            val skin = WidgetKit.skin(repo)
            val rv = WidgetKit.shell(context, R.layout.widget_week, skin, widgetId)
            val start = WeekUtils.weekStart(repo.prefs.weekStart)
            val dates = WidgetData.weekDates(start)

            fillTopBar(context, rv, repo, skin, dates)

            // 星期表头（固定不滚，与列表行的格子同构所以天然对齐）
            val labels = WeekUtils.labels(start)
            val todayIndex = dates.indexOfFirst { it.toString() == LocalDate.now().toString() }
            WidgetKit.paintHead(rv, labels, todayIndex, skin)

            // 组件被压到 2 格（约 100dp）时，顶栏 26 + 表头 15 + 内边距 20 就要吃掉 61dp，
            // 表头留着会把列表区挤成空白 —— 那种状态下还不如收起来，让习惯至少露一行。
            // 这里用 GONE 是安全的：表头在纵向 LinearLayout 里独立成行，
            // 格子对齐发生在 ListView 内部（预置 weight），不受影响。
            val height = WidgetKit.heightDp(context, widgetId)
            if (height < MIN_WITH_HEADER_DP) {
                rv.setViewVisibility(R.id.head_row, View.GONE)
            }

            // 习惯列表：两条路径二选一 ——
            // ① 默认：ListView + RemoteViewsService，可滚动，fillInIntent 点击；
            // ② VIVO OriginOS（WidgetKit.collectionBroken）：桌面无法渲染 collection 组件
            //    （白板、点击无反应），改把行逐个 addView 进 week_static 静态容器，
            //    行数按组件高度算（visibleRows），行内点击直接挂 PendingIntent。
            val staticMode = WidgetKit.collectionBroken()
            if (staticMode) {
                rv.setViewVisibility(R.id.habit_list, View.GONE)
                rv.setViewVisibility(R.id.week_static, View.VISIBLE)
                rv.removeAllViews(R.id.week_static)
                val (rows, todayIdx) = WeekRows.build(repo)
                if (rows.isEmpty()) {
                    rv.addView(
                        R.id.week_static,
                        WidgetKit.emptyHint(context, skin, context.getString(R.string.widget_add_habit_hint))
                    )
                } else {
                    // 单行 ≈ 名称行 16 + 格子行 30 + 上下内边距 4 ≈ 52dp；
                    // 预留 61dp = 内边距 20 + 顶栏 26 + 表头 15（与 MIN_WITH_HEADER_DP 同口径）
                    val maxRows = WidgetKit.visibleRows(context, widgetId, reservedDp = 61, rowDp = 52, fallbackHeightDp = 150)
                    rows.take(maxRows).forEachIndexed { idx, row ->
                        if (idx > 0) rv.addView(R.id.week_static, WidgetKit.rowGap(context, skin))
                        rv.addView(R.id.week_static, WeekRows.render(context, row, skin, todayIdx, collection = false))
                    }
                }
                rv.setTextViewText(R.id.empty, context.getString(R.string.widget_add_habit_hint))
                rv.setTextColor(R.id.empty, skin.subtitle)
                return rv
            }
            val svc = Intent(context, WeekWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                // data 必须每个组件实例都不同，否则多个实例会共用同一个 adapter 串数据
                data = Uri.parse("xmhabit://week/$widgetId")
            }
            rv.setRemoteAdapter(R.id.habit_list, svc)
            rv.setEmptyView(R.id.habit_list, R.id.empty)
            rv.setPendingIntentTemplate(R.id.habit_list, WidgetKit.checkInTemplate(context))
            // 间距设置：直接改 ListView 的行间距（compact=0 / normal=3 / loose=7dp）
            rv.setInt(R.id.habit_list, "setDividerHeight", WidgetKit.rowGapPx(context, skin))
            rv.setTextViewText(R.id.empty, context.getString(R.string.widget_add_habit_hint))
            rv.setTextColor(R.id.empty, skin.subtitle)
            return rv
        }

        /**
         * 只含顶栏的版本，给打卡后的局部刷新用。
         *
         * 打卡后如果整块重建 RemoteViews，ListView 会滚回顶部 —— 点了第 5 行的格子
         * 结果列表跳回第一行，很难受。所以顶栏走 partiallyUpdateAppWidget，
         * 列表走 notifyAppWidgetViewDataChanged，滚动位置能保住。
         */
        fun buildTopBar(context: Context, repo: Repository): RemoteViews {
            val skin = WidgetKit.skin(repo)
            // 用 shell 而非裸 RemoteViews：卡片底/描边是按主题染的，
            // 打卡局部刷新若用裸布局，切主题后底色会停留在旧主题色。
            val rv = WidgetKit.shell(context, R.layout.widget_week, skin)
            val start = WeekUtils.weekStart(repo.prefs.weekStart)
            val dates = WidgetData.weekDates(start)
            fillTopBar(context, rv, repo, skin, dates)
            // 表头文字色同样按主题（今天那列用强调色），局部刷新时一起更新。
            val labels = WeekUtils.labels(start)
            val todayIndex = dates.indexOfFirst { it.toString() == LocalDate.now().toString() }
            WidgetKit.paintHead(rv, labels, todayIndex, skin)
            return rv
        }

        private fun fillTopBar(
            context: Context,
            rv: RemoteViews,
            repo: Repository,
            skin: WidgetSkin,
            dates: List<LocalDate>
        ) {
            val counts = WidgetData.weekCounts(repo, dates)
            val skips = WidgetData.weekSkips(repo, dates)
            val habits = repo.habits(false)

            // 7 个进度点：今天在周内的位置。尺寸分级（过去中/当天大/未来小），
            // 变色不变：从周一开始到今天全实心，颜色随主题强调色。
            val todayIdx = dates.indexOfFirst { it.toString() == LocalDate.now().toString() }
            val dots = BooleanArray(7) { i -> todayIdx >= 0 && i <= todayIdx }
            WidgetKit.paintDots(rv, dots, skin, todayIdx)

            val reached = habits.count {
                WidgetData.weekDoneDays(it, dates, counts, skips) >= it.weeklyGoal
            }
            rv.setTextViewText(
                R.id.subtitle,
                "${WidgetData.rangeText(dates)} · $reached/${habits.size}"
            )
            rv.setTextColor(R.id.subtitle, skin.subtitle)
            rv.setOnClickPendingIntent(R.id.top_bar, WidgetKit.openApp(context))
        }
    }
}
