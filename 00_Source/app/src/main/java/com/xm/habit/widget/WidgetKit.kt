package com.xm.habit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import com.xm.habit.R
import com.xm.habit.data.Repository
import com.xm.habit.ui.MainActivity
import com.xm.habit.ui.Palette
import com.xm.habit.ui.palette
import androidx.compose.ui.graphics.toArgb
import java.time.LocalDate

/**
 * 组件渲染原语。五个组件都只用这里的东西拼，不再各写一套。
 *
 * 三条硬约束（每一条都是踩过坑换来的）：
 *
 * 1. **只用 @RemoteView 白名单里的 View。** 官方支持的是 FrameLayout / LinearLayout /
 *    RelativeLayout / GridLayout / GridView / ListView / StackView / ViewFlipper /
 *    AdapterViewFlipper，以及 ImageView / TextView / Button 等基础控件。
 *    **ScrollView、View、Space 都不在内** —— 它们没有 `@RemoteView` 注解，
 *    RemoteViews 的 LayoutInflater filter 会拒绝，桌面进程抛 InflateException，
 *    用户看到的就是「载入窗口小部件时出现问题」。App 侧完全无感，这是
 *    v1.16.0 beta 4/5 本周与今日组件反复加载失败的真因（当时误判成位图超限）。
 *
 * 2. **不传位图。** RemoteViews 走 Binder（事务上限 1MB），一格一张 78×78 ARGB
 *    就是 24KB，8×7 的网格直接超限。圆角全部靠静态 drawable + `setColorFilter` 染色。
 *    唯一例外：玻璃背景（glass 模式）整卡一张烘焙位图（≤480px ≈ 550KB），
 *    由 GlassBackdrop 控制尺寸上限，见其头注释。
 *
 * 3. **隐藏用 INVISIBLE 不用 GONE。** GONE 在 LinearLayout 里不占位，
 *    格子会塌陷，网格与表头立刻错位。
 */
object WidgetKit {

    private const val TAG = "XMHabitWidget"

    /**
     * 自检失败时把异常摘要带到组件上，用户截个图就能定位。
     * 正式版收紧时改成 false，只留日志。
     */
    private const val SHOW_DIAGNOSTICS = true

    // ---------- 尺寸（与布局 XML 一一对应，改一处必须同时改另一处） ----------
    const val CELL_DP = 22
    const val CELL_GAP_DP = 4

    fun skin(repo: Repository): WidgetSkin {
        val p = palette(repo.prefs.theme)
        val fontScale = when (repo.prefs.widgetFont) {
            "small" -> 0.85f
            "large" -> 1.2f
            else -> 1f
        }
        val spacingScale = when (repo.prefs.widgetSpacing) {
            "compact" -> 0f
            "loose" -> 7f
            else -> 3f
        }
        return WidgetSkin.of(
            p,
            bgMode = repo.prefs.widgetBg,
            fontScale = fontScale,
            spacingScale = spacingScale
        )
    }

    fun argb(color: androidx.compose.ui.graphics.Color): Int = color.toArgb()

    // ---------- 外壳 ----------

    /** 玻璃模式的白边：1dp 描边染白（豆包定义 0.8~1.5px @ 40~70% 取 60%）。 */
    private const val GLASS_RIM = 0x99FFFFFF.toInt()

    /**
     * 建一个组件视图并按用户选择的背景模式染卡片底色与描边。
     *
     * @param widgetId 玻璃模式按它取组件尺寸烘焙壁纸背景；拿不到 id 传 -1。
     */
    fun shell(ctx: Context, layout: Int, skin: WidgetSkin, widgetId: Int = -1): RemoteViews =
        RemoteViews(ctx.packageName, layout).apply {
            when (skin.bgMode) {
                "glass" -> {
                    // 玻璃 = 壁纸烘焙位图（含蒙层/噪点/折射/色散/圆角 alpha）。
                    // 读不到壁纸等失败时退回磨砂 drawable，不白屏。
                    val bmp = GlassBackdrop.backdrop(ctx, widgetId)
                    if (bmp == null) {
                        paintFrostedFallback(this)
                    } else {
                        setViewVisibility(R.id.card_bg, View.INVISIBLE)
                        setViewVisibility(R.id.card_frosted, View.VISIBLE)
                        setImageViewBitmap(R.id.card_frosted, bmp)
                        // 白边在真实分辨率上以描边层绘制，比烘焙进位图更锐
                        setColorLayer(this, R.id.card_stroke, GLASS_RIM)
                    }
                }
                "frosted" -> {
                    // 磨砂走烘焙位图：纹理+蒙版+噪点+圆角 alpha 全烘进一张图。
                    // 为什么不用 drawable 平铺层：①bitmap 平铺不被圆角裁剪（「布料溢出」），
                    // ②曾用 ClipImageView 自定义 View 裁剪，但小米/VIVO 桌面都创建不了
                    // 自定义类（@RemoteView 注解不保证 OEM 桌面买账）→ 组件整体加载失败。
                    // 烘焙失败（低内存等）才退回静态 drawable，观感略糙但能用。
                    val bmp = GlassBackdrop.frost(ctx, widgetId)
                    if (bmp == null) {
                        paintFrostedFallback(this)
                    } else {
                        setViewVisibility(R.id.card_bg, View.INVISIBLE)
                        setViewVisibility(R.id.card_frosted, View.VISIBLE)
                        setImageViewBitmap(R.id.card_frosted, bmp)
                        setColorLayer(this, R.id.card_stroke, null)
                    }
                }
                else -> {
                    // solid / blur 都染主题色。显式切图，防止从 frosted 切回时
                    // 布局默认 src 与运行时状态不一致。
                    setViewVisibility(R.id.card_frosted, View.INVISIBLE)
                    setViewVisibility(R.id.card_bg, View.VISIBLE)
                    setImageViewResource(
                        R.id.card_bg,
                        if (skin.bgMode == "blur") R.drawable.widget_card_blur else R.drawable.widget_card_fill
                    )
                    setInt(R.id.card_bg, "setColorFilter", skin.card)
                    setColorLayer(this, R.id.card_stroke, skin.cardStroke)
                }
            }
        }

    /**
     * 磨砂/玻璃烘焙失败时的静态降级：走独立 ImageView（不染色）。SRC_IN 染色会把
     * 所有层颜色换成主题色，白噪点/高光就全失效；且 card_bg 上残留的旧 filter
     * 会在视图复用时污染磨砂 drawable —— 两个 ImageView 物理隔离。
     */
    private fun paintFrostedFallback(rv: RemoteViews) {
        rv.setViewVisibility(R.id.card_bg, View.INVISIBLE)
        rv.setViewVisibility(R.id.card_frosted, View.VISIBLE)
        rv.setImageViewResource(R.id.card_frosted, R.drawable.widget_card_frosted)
        setColorLayer(rv, R.id.card_stroke, null)
    }


    /**
     * 写一段受「字号设置」控制的文本。
     *
     * fontScale = 1 时不动字号（保留布局 XML 的原值）；非 1 时用运行时字号覆盖，
     * setTextViewTextSize 是 API 28+ 的方法，低版本设备静默忽略保留默认。
     */
    fun textWithScale(
        rv: RemoteViews,
        viewId: Int,
        text: String,
        color: Int,
        baseSp: Float,
        skin: WidgetSkin
    ) {
        rv.setTextViewText(viewId, text)
        rv.setTextColor(viewId, color)
        if (skin.fontScale != 1f) {
            runCatching {
                rv.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, baseSp * skin.fontScale)
            }
        }
    }

    /** 行间距（dp）：由 spacing 设置直接给出，compact=0 / normal=3 / loose=7。 */
    fun rowGapPx(ctx: Context, skin: WidgetSkin): Int =
        (skin.spacingScale * ctx.resources.displayMetrics.density).toInt()

    /** 顶栏：左标题、右副标题，整条点击进 App。 */
    fun topBar(
        rv: RemoteViews,
        ctx: Context,
        skin: WidgetSkin,
        title: String,
        subtitle: String,
        click: PendingIntent? = null
    ) {
        textWithScale(rv, R.id.title, title, skin.title, 12f, skin)
        textWithScale(rv, R.id.subtitle, subtitle, skin.subtitle, 11f, skin)
        rv.setOnClickPendingIntent(R.id.top_bar, click ?: openApp(ctx))
    }

    /**
     * 给某个 ImageView 的圆角 drawable 染色；null 表示隐藏但保留占位。
     *
     * 做成普通函数而不是 RemoteViews 的扩展函数，是因为「预置 7 格」的行布局
     * 需要外部按 id 逐个上色，而 object 内的成员扩展函数外部调不到。
     */
    fun setColorLayer(rv: RemoteViews, viewId: Int, color: Int?) {
        if (color == null) {
            rv.setViewVisibility(viewId, View.INVISIBLE)
            return
        }
        rv.setViewVisibility(viewId, View.VISIBLE)
        // setColorFilter(int) 只对 ImageView 生效；圆角形状由 drawable 保留
        rv.setInt(viewId, "setColorFilter", color)
    }

    // ---------- 预置网格：7 个格子写在行布局里，靠 weight 均分 ----------

    /**
     * 7 个格子的控件 id，顺序 = 周一..周日。
     *
     * 为什么要预置而不是动态 addView：RemoteViews 添加子视图时会重建 LayoutParams，
     * `layout_weight`（存在 LinearLayout.LayoutParams 里）会丢失，
     * 格子会全挤成 0 宽或固定宽 —— 这就是上一版格子只有 22dp、两侧大片留白的原因。
     */
    private val CELL_ROOT = intArrayOf(
        R.id.c1_root, R.id.c2_root, R.id.c3_root, R.id.c4_root,
        R.id.c5_root, R.id.c6_root, R.id.c7_root
    )
    private val CELL_FILL = intArrayOf(
        R.id.c1_fill, R.id.c2_fill, R.id.c3_fill, R.id.c4_fill,
        R.id.c5_fill, R.id.c6_fill, R.id.c7_fill
    )

    /**
     * 完成格专用图层，每格一个，与 CELL_FILL 完全叠合。
     *
     * 为什么要多一层：`setImageViewResource` 换图后，ImageView 会把缓存的 mColorFilter
     * 重新应用到新 drawable 上（见 ImageView.setImageDrawable）。所以「用 colorFilter 染浅灰底」
     * 和「用切图显示彩色底」不能共用同一个 ImageView，否则两套颜色会互相污染。
     */
    private val DONE_FILL = intArrayOf(
        R.id.c1_done, R.id.c2_done, R.id.c3_done, R.id.c4_done,
        R.id.c5_done, R.id.c6_done, R.id.c7_done
    )

    /**
     * 偏好色板（与 HabitEditorScreen 的 COLORS 一一对应）及其预置圆角实心图。
     *
     * 完成格直接切图，**不走 setColorFilter** —— 之前用 colorFilter 染白色 shape，
     * 在部分设备上根本不生效，用户看到的就是「打卡和没打卡一个颜色」。
     */
    private val TILE_COLORS = intArrayOf(
        0xFF1DC7B7.toInt(), 0xFFE07A5F.toInt(), 0xFF3D81F6.toInt(), 0xFF7C5CFC.toInt(),
        0xFF4E7A4E.toInt(), 0xFFD4A373.toInt(), 0xFFE45C8E.toInt(), 0xFF607D8B.toInt()
    )
    private val TILE_RES = intArrayOf(
        R.drawable.widget_tile_1, R.drawable.widget_tile_2, R.drawable.widget_tile_3,
        R.drawable.widget_tile_4, R.drawable.widget_tile_5, R.drawable.widget_tile_6,
        R.drawable.widget_tile_7, R.drawable.widget_tile_8
    )

    /** 找最接近的色板图。习惯色本来就取自这 8 个，正常情况下是精确命中。 */
    fun tileFor(habitColor: Int): Int {
        var best = 0
        var bestDist = Long.MAX_VALUE
        TILE_COLORS.forEachIndexed { i, c ->
            val dr = (Color.red(c) - Color.red(habitColor)).toLong()
            val dg = (Color.green(c) - Color.green(habitColor)).toLong()
            val db = (Color.blue(c) - Color.blue(habitColor)).toLong()
            val d = dr * dr + dg * dg + db * db
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return TILE_RES[best]
    }

    /** 深色底配白勾，浅色底配黑勾 —— 不再固定用主题的 widgetCheck。 */
    fun markOn(habitColor: Int): Int {
        val lum = (0.299 * Color.red(habitColor) +
            0.587 * Color.green(habitColor) +
            0.114 * Color.blue(habitColor)) / 255.0
        return if (lum > 0.62) Color.BLACK else Color.WHITE
    }
    private val CELL_STROKE = intArrayOf(
        R.id.c1_stroke, R.id.c2_stroke, R.id.c3_stroke, R.id.c4_stroke,
        R.id.c5_stroke, R.id.c6_stroke, R.id.c7_stroke
    )
    private val CELL_MARK = intArrayOf(
        R.id.c1_mark, R.id.c2_mark, R.id.c3_mark, R.id.c4_mark,
        R.id.c5_mark, R.id.c6_mark, R.id.c7_mark
    )
    private val HEAD_LABEL = intArrayOf(
        R.id.h1, R.id.h2, R.id.h3, R.id.h4, R.id.h5, R.id.h6, R.id.h7
    )
    private val DOT = intArrayOf(
        R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6, R.id.d7
    )

    /** 给第 index 格（0 = 周一）写标记并上色。 */
    fun paintCell(
        rv: RemoteViews,
        index: Int,
        mark: String,
        markColor: Int,
        fill: Int?,
        stroke: Int?
    ) {
        val i = index.coerceIn(0, 6)
        rv.setTextViewText(CELL_MARK[i], mark)
        rv.setTextColor(CELL_MARK[i], markColor)
        setColorLayer(rv, CELL_FILL[i], fill)
        setColorLayer(rv, CELL_STROKE[i], stroke)
    }

    /**
     * 按状态直接画一格。配色口径：
     * - 跳过：无底色 + 中性描边 + 短横
     * - 未完成：浅底色，**只有今天才加主色描边**（空格靠底色区分，不靠描边堆满天）
     * - 已完成：习惯色实心 + 前景勾（多量时显示次数）
     */
    fun paintDay(
        rv: RemoteViews,
        index: Int,
        skin: WidgetSkin,
        habitColor: Int,
        count: Int,
        skipped: Boolean,
        isToday: Boolean,
        showCount: Boolean
    ) {
        val i = index.coerceIn(0, 6)
        when {
            skipped -> {
                setColorLayer(rv, DONE_FILL[i], null)
                paintCell(rv, i, "–", skin.cellMarkOff, null, skin.cellStroke)
            }
            count <= 0 -> {
                setColorLayer(rv, DONE_FILL[i], null)
                paintCell(
                    rv, i, "", skin.cellMarkOff, skin.cellFill,
                    if (isToday) skin.accent else null
                )
            }
            else -> {
                // 完成格：直接切色板实心图，完全不经过 colorFilter
                rv.setViewVisibility(DONE_FILL[i], View.VISIBLE)
                rv.setImageViewResource(DONE_FILL[i], tileFor(habitColor))
                setColorLayer(rv, CELL_FILL[i], null)
                setColorLayer(rv, CELL_STROKE[i], null)
                rv.setTextViewText(
                    CELL_MARK[i],
                    if (count > 1 && showCount) count.toString() else "✓"
                )
                rv.setTextColor(CELL_MARK[i], markOn(habitColor))
            }
        }
    }

    /** 给第 index 格绑定点击（整格可点，不打开 App）。 */
    fun clickCell(rv: RemoteViews, index: Int, pi: PendingIntent) {
        rv.setOnClickPendingIntent(CELL_ROOT[index.coerceIn(0, 6)], pi)
    }

    /** 星期表头，与格子行同构所以天然对齐；今天用主色突出。 */
    /** 星期表头，与格子行同构所以天然对齐；今天用主色突出。
     *  字号 10sp：缩小到 9sp 时 7 列在窄屏上挤成一团，用户反馈「都看着变小了」。 */
    fun paintHead(rv: RemoteViews, labels: List<String>, todayIndex: Int, skin: WidgetSkin) {
        for (i in 0..6) {
            textWithScale(
                rv, HEAD_LABEL[i],
                labels.getOrElse(i) { "" }.take(2),
                if (i == todayIndex) skin.accent else skin.subtitle,
                10f, skin
            )
        }
    }

    /**
     * 周进度点：7 个点对应周一到周日，这天有任意打卡就实心。
     *
     * 尺寸分级（变色逻辑不变）：过去的日期中号、当天大号、未过小号。
     * 改尺寸走 setViewLayoutWidth/Height（API 31+），低版本静默保留布局 XML 的 7dp。
     */
    fun paintDots(rv: RemoteViews, done: BooleanArray, skin: WidgetSkin, todayIndex: Int = -1) {
        for (i in 0..6) {
            val filled = done.getOrElse(i) { false }
            // 「本周还没到」= 今天之后的那几天。三层视觉：
            //   已打卡   → 实心 accent 色
            //   已过去没打卡 → 空心细描边（cellStroke 20%，低调，表示"错过了"）
            //   还没到   → 空心粗描边（upcomingDot 55%，7dp 同尺寸）
            // 用户反馈 4dp + 1.5dp 描边 + 30% 灰「基本看不见」——4dp 直径扣掉两边描边
            // 只剩 1dp 内径，等于一个小糊点，光调颜色救不回来，必须尺寸和描边一起放开。
            val upcoming = todayIndex >= 0 && i > todayIndex
            rv.setImageViewResource(
                DOT[i],
                when {
                    filled -> R.drawable.widget_dot_filled
                    upcoming -> R.drawable.widget_dot_outline_future
                    else -> R.drawable.widget_dot_outline
                }
            )
            rv.setInt(
                DOT[i],
                "setColorFilter",
                when {
                    filled -> skin.accent
                    upcoming -> skin.upcomingDot
                    else -> skin.cellStroke
                }
            )
            // 未到的点从 4dp 提到 7dp：和已过去的一致，靠"描边粗细 + 浓度"分层，
            // 不靠大小 —— 4dp 在桌面远景下再怎么加深也只是个噪点。
            // 原来还分「今天 10 / 已过去 7 / 未到 4」三档，现在只剩两档。
            val dp = if (i == todayIndex) 10f else 7f
            runCatching {
                rv.setViewLayoutWidth(DOT[i], dp, TypedValue.COMPLEX_UNIT_DIP)
                rv.setViewLayoutHeight(DOT[i], dp, TypedValue.COMPLEX_UNIT_DIP)
            }
        }
    }

    // ---------- 格子 ----------

    /**
     * 一个打卡格子。
     *
     * @param fill 实心底色（完成 = 习惯色）；null 表示不填充
     * @param stroke 描边色（未完成 = 中性描边，今天 = 主色）；null 表示无描边
     */
    fun cell(
        ctx: Context,
        skin: WidgetSkin,
        mark: String,
        markColor: Int,
        fill: Int?,
        stroke: Int?,
        click: PendingIntent? = null
    ): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_cell).apply {
        // 默认隐藏完成层，避免复用时残留上一轮的彩色格
        setViewVisibility(R.id.cell_done, View.INVISIBLE)
        setTextViewText(R.id.cell_mark, mark)
        setTextColor(R.id.cell_mark, markColor)
        setTextViewTextSize(R.id.cell_mark, TypedValue.COMPLEX_UNIT_SP, 12f)
        setColorLayer(this, R.id.cell_fill, fill)
        setColorLayer(this, R.id.cell_stroke, stroke)
        if (click != null) setOnClickPendingIntent(R.id.cell_root, click)
    }

    /**
     * 未完成格：浅底色撑出实体感，只有「今天」才加主色描边。
     * 早先给每个空格都描边，结果浅色主题下白底 + 淡边几乎看不见，还显得脏。
     */
    fun emptyCell(ctx: Context, skin: WidgetSkin, isToday: Boolean, click: PendingIntent? = null): RemoteViews =
        cell(ctx, skin, "", skin.cellMarkOff, skin.cellFill, if (isToday) skin.accent else null, click)

    /** 完成格：切到对应色板的实心圆角图，并按底色亮度选黑/白勾。 */
    fun doneCell(
        ctx: Context,
        skin: WidgetSkin,
        habitColor: Int,
        mark: String = "✓",
        click: PendingIntent? = null
    ): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_cell).apply {
        setViewVisibility(R.id.cell_done, View.VISIBLE)
        setImageViewResource(R.id.cell_done, tileFor(habitColor))
        setColorLayer(this, R.id.cell_fill, null)
        setColorLayer(this, R.id.cell_stroke, null)
        setTextViewText(R.id.cell_mark, mark)
        setTextColor(R.id.cell_mark, markOn(habitColor))
        if (click != null) setOnClickPendingIntent(R.id.cell_root, click)
    }

    fun skippedCell(ctx: Context, skin: WidgetSkin, click: PendingIntent? = null): RemoteViews =
        cell(ctx, skin, "–", skin.cellMarkOff, null, skin.cellStroke, click)

    /** 热力图小格。 */
    fun heatCell(ctx: Context, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_heat_cell).apply {
            setColorLayer(this, R.id.heat_bg, color)
        }

    /** 表头星期标签，宽度与格子严格一致。 */
    fun dayLabel(ctx: Context, text: String, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_day_label).apply {
            setTextViewText(R.id.text, text)
            setTextColor(R.id.text, color)
        }

    fun countText(ctx: Context, text: String, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_count).apply {
            setTextViewText(R.id.count, text)
            setTextColor(R.id.count, color)
        }

    fun spacer(ctx: Context): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_spacer)

    /** 行首：名称占满剩余宽度（weight=1），后续格子自然靠右。字号随设置缩放。 */
    fun rowAnchor(ctx: Context, name: String, sizeSp: Float, color: Int, skin: WidgetSkin? = null): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_row_anchor).apply {
            setTextViewText(R.id.name, name)
            setTextColor(R.id.name, color)
            setTextViewTextSize(R.id.name, TypedValue.COMPLEX_UNIT_SP, sizeSp * (skin?.fontScale ?: 1f))
        }

    fun textBlock(ctx: Context, text: String, sizeSp: Float, color: Int, skin: WidgetSkin? = null): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_text).apply {
            setTextViewText(R.id.text, text)
            setTextColor(R.id.text, color)
            setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, sizeSp * (skin?.fontScale ?: 1f))
        }

    /**
     * 行间空隙：高度由「间距设置」运行时指定。
     * setViewLayoutHeight 是 API 31+ 的方法，低版本抛异常，
     * 捕获后保留布局 XML 里的 3dp 默认值。
     */
    fun rowGap(ctx: Context, skin: WidgetSkin): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_row_gap).apply {
            runCatching {
                setViewLayoutHeight(R.id.row_gap, skin.spacingScale, TypedValue.COMPLEX_UNIT_DIP)
            }
        }

    fun divider(ctx: Context, skin: WidgetSkin): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_divider).apply {
            setInt(R.id.divider, "setBackgroundColor", skin.divider)
        }

    /** 空状态：居中一行说明，别让用户面对一块空白。 */
    fun emptyHint(ctx: Context, skin: WidgetSkin, text: String): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_empty).apply {
            setTextViewText(R.id.empty_text, text)
            setTextColor(R.id.empty_text, skin.subtitle)
        }

    /** 单习惯组件的「今日打卡」大按钮。 */
    fun todayBar(
        ctx: Context,
        skin: WidgetSkin,
        text: String,
        textColor: Int,
        fill: Int,
        click: PendingIntent
    ): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_today_bar).apply {
        setColorLayer(this, R.id.bar_bg, fill)
        setTextViewText(R.id.bar_text, text)
        setTextColor(R.id.bar_text, textColor)
        setOnClickPendingIntent(R.id.today_bar, click)
    }

    // ---------- 点击动作 ----------

    /**
     * collection（ListView）里的格子点击：往模板 Intent 里塞习惯和日期。
     *
     * ListView 的 item 会被复用，直接 `setOnClickPendingIntent` 会因为 view id 重复
     * 而互相覆盖，必须由 [checkInTemplate] 提供模板、每个 item 只填差异部分。
     */
    fun fillInCell(rv: RemoteViews, index: Int, habitId: String, date: String) {
        val fillIn = Intent().apply {
            putExtra(CheckInReceiver.EXTRA_HABIT_ID, habitId)
            putExtra(CheckInReceiver.EXTRA_DATE, date)
        }
        rv.setOnClickFillInIntent(CELL_ROOT[index.coerceIn(0, 6)], fillIn)
    }

    /**
     * ListView 的点击模板。
     *
     * **必须 FLAG_MUTABLE**：宿主需要把每个 item 的 fillInIntent 合并进模板，
     * immutable 的 PendingIntent 收不到 fillIn，点了完全没反应。
     * 安全性由 CheckInReceiver 的 `exported="false"` 保证 —— 外部应用无法伪造这个广播。
     */
    fun checkInTemplate(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx,
        0x7701,
        Intent(ctx, CheckInReceiver::class.java).apply {
            action = CheckInReceiver.ACTION_CHECK_IN
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
    )

    fun checkIn(ctx: Context, habitId: String, date: String = LocalDate.now().toString()): PendingIntent {
        val intent = Intent(ctx, CheckInReceiver::class.java).apply {
            action = CheckInReceiver.ACTION_CHECK_IN
            putExtra(CheckInReceiver.EXTRA_HABIT_ID, habitId)
            putExtra(CheckInReceiver.EXTRA_DATE, date)
        }
        return PendingIntent.getBroadcast(
            ctx,
            31 * habitId.hashCode() + date.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx,
        7,
        Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** 习惯色，解析失败回落到主题主色。 */
    fun habitTint(hex: String, skin: WidgetSkin): Int = try {
        Color.parseColor(hex)
    } catch (e: Exception) {
        skin.accent
    }

    // ---------- 合法性自检、降级、写入 ----------

    /**
     * 在 App 进程里真的 inflate 一次，返回异常（成功则 null）。
     *
     * 这是唯一能在自家进程里发现「只有桌面才报错」的问题的手段：
     * 非白名单 View（ScrollView / View / Space）会让宿主进程抛 InflateException，
     * App 侧毫无感知，用户只能看到一个系统错误块。
     */
    fun check(ctx: Context, rv: RemoteViews): Throwable? =
        runCatching { rv.apply(ctx, FrameLayout(ctx)) }.exceptionOrNull()

    /**
     * collection（ListView + RemoteViewsService）组件的兼容降级判定。
     *
     * VIVO OriginOS 桌面无法渲染第三方 collection 组件：实机（OriginOS 6）表现为
     * 整个组件白板、点击无反应——桌面 apply 失败时不挂任何 PendingIntent；而纯静态
     * RemoteViews 组件（今日/时钟/单习惯）正常。小米/澎湃无此问题。
     * 这类设备上周组件改走静态渲染（布局里的 week_static 容器，见 WeekWidgetProvider）。
     */
    fun collectionBroken(): Boolean {
        val m = android.os.Build.MANUFACTURER ?: return false
        return m.contains("vivo", true) || m.contains("iqoo", true)
    }

    /**
     * 只验证「布局本身」能被 RemoteViews 接受，不带任何 action。
     *
     * 给含 collection（ListView）的组件用：完整 [check] 会执行 setRemoteAdapter，
     * 在自检阶段就去 bindService 建连接，纯属浪费。而布局合法性（ScrollView 这类
     * 非白名单 View）已经能在这个裸 apply 里被测出来。
     */
    fun checkLayout(ctx: Context, layoutId: Int): Throwable? =
        runCatching {
            RemoteViews(ctx.packageName, layoutId).apply(ctx, FrameLayout(ctx))
        }.exceptionOrNull()

    /**
     * 统一更新入口：构建 → inflate 自检 → 三级降级 → 写入桌面。
     *
     * 自检三档（互斥，优先级从上到下）：
     * - checkLayoutId 非空：只验布局合法性（[checkLayout]，不带任何 action）。
     *   含 collection（ListView + setRemoteAdapter）的组件必须用这档——完整 apply
     *   在 App 侧必抛 ActionException「ListView can't use method with RemoteViews」，
     *   那不是渲染问题，是 setRemoteAdapter 本身无法离屏 apply（v1.21 beta3
     *   误伤小米的真凶：小米周组件全部降级成灰字）。
     * - checkInflate=true：完整 apply 自检（静态 RemoteViews 用）。
     * - 都不给：跳过自检。
     *
     * 降级链：业务布局 → 纯文字布局（widget_text）→ 系统布局（android.R.layout）。
     * 任何一级出问题都不会把「载入窗口小部件时出现问题」留给用户。
     */
    fun update(
        ctx: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        tag: String,
        checkInflate: Boolean = true,
        checkLayoutId: Int? = null,
        build: () -> RemoteViews
    ) {
        val rv = runCatching(build).fold(
            onSuccess = { candidate ->
                val err = when {
                    checkLayoutId != null -> checkLayout(ctx, checkLayoutId)
                    checkInflate -> check(ctx, candidate)
                    else -> null
                }
                if (err == null) {
                    candidate
                } else {
                    Log.e(TAG, "$tag 自检失败，桌面本会显示加载错误", err)
                    degrade(ctx, tag, err)
                }
            },
            onFailure = { err ->
                Log.e(TAG, "$tag 构建抛异常", err)
                degrade(ctx, tag, err)
            }
        )
        runCatching { manager.updateAppWidget(widgetId, rv) }
            .onFailure { Log.e(TAG, "$tag updateAppWidget 失败", it) }
    }

    /** 降级：先试纯文字布局，再退到系统布局。 */
    private fun degrade(ctx: Context, tag: String, err: Throwable): RemoteViews {
        val text = buildString {
            append(ctx.getString(R.string.widget_load_failed))
            if (SHOW_DIAGNOSTICS) append("\n").append(brief(err))
        }
        val plainRv = plain(ctx, text)
        val plainErr = check(ctx, plainRv)
        if (plainErr == null) return plainRv
        Log.e(TAG, "$tag 纯文字兜底也失败，退到系统布局", plainErr)
        return system(ctx, text)
    }

    private fun brief(err: Throwable): String =
        (err.javaClass.simpleName + ": " + (err.message ?: "")).take(120)

    private fun plain(ctx: Context, message: String): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_text).apply {
            setTextViewText(R.id.text, message)
            setTextColor(R.id.text, 0xFF8A8A8A.toInt())
            setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, 12f)
            setOnClickPendingIntent(R.id.text, openApp(ctx))
        }

    /** 终极兜底：系统自带布局，任何 ROM 都能 inflate。 */
    private fun system(ctx: Context, message: String): RemoteViews =
        RemoteViews(ctx.packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, message)
            setOnClickPendingIntent(android.R.id.text1, openApp(ctx))
        }

    /** 构建失败时的兜底视图（简单场景直接用）。 */
    fun fallback(ctx: Context, message: String): RemoteViews = plain(ctx, message)

    // ---------- 尺寸适配 ----------

    /**
     * 组件高度能放下几行。不能滚动，就得自己裁剪。
     *
     * @param reservedDp       内边距 + 顶栏 + 表头总共占掉的高度
     * @param rowDp            单行高度（格子 22dp + 行间 4dp）
     * @param fallbackHeightDp 拿不到 options 时用的高度（取 info.xml 的 minHeight）
     */
    /**
     * 组件当前可用高度（dp）。
     *
     * 桌面还没算过尺寸时（刚创建、部分 ROM 首次 onUpdate）options 里取不到值，
     * 这时退回 [fallback]，绝不能返回 0 —— 否则所有「按高度裁剪」的判断都会当成极小尺寸。
     */
    fun heightDp(ctx: Context, widgetId: Int, fallback: Int = 150): Int =
        runCatching {
            AppWidgetManager.getInstance(ctx)
                .getAppWidgetOptions(widgetId)
                .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        }.getOrDefault(0).let { if (it > 0) it else fallback }

    fun visibleRows(
        ctx: Context,
        widgetId: Int,
        reservedDp: Int,
        rowDp: Int,
        fallbackHeightDp: Int
    ): Int {
        val height = heightDp(ctx, widgetId, fallbackHeightDp)
        return ((height - reservedDp) / rowDp).coerceIn(1, 12)
    }
}
