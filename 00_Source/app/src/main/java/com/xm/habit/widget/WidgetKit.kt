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

    fun skin(repo: Repository): WidgetSkin = WidgetSkin.of(palette(repo.prefs.theme))

    fun argb(color: androidx.compose.ui.graphics.Color): Int = color.toArgb()

    // ---------- 外壳 ----------

    /** 建一个组件视图并染好卡片底色与描边。 */
    fun shell(ctx: Context, layout: Int, skin: WidgetSkin): RemoteViews =
        RemoteViews(ctx.packageName, layout).apply {
            setColorLayer(R.id.card_bg, skin.card)
            setColorLayer(R.id.card_stroke, skin.cardStroke)
        }

    /** 顶栏：左标题、右副标题，整条点击进 App。 */
    fun topBar(
        rv: RemoteViews,
        ctx: Context,
        skin: WidgetSkin,
        title: String,
        subtitle: String,
        click: PendingIntent? = null
    ) {
        rv.setTextViewText(R.id.title, title)
        rv.setTextColor(R.id.title, skin.title)
        rv.setTextViewText(R.id.subtitle, subtitle)
        rv.setTextColor(R.id.subtitle, skin.subtitle)
        rv.setOnClickPendingIntent(R.id.top_bar, click ?: openApp(ctx))
    }

    /** 给某个 ImageView 的圆角 drawable 染色；null 表示隐藏但保留占位。 */
    private fun RemoteViews.setColorLayer(viewId: Int, color: Int?) {
        if (color == null) {
            setViewVisibility(viewId, View.INVISIBLE)
            return
        }
        setViewVisibility(viewId, View.VISIBLE)
        // setColorFilter(int) 只对 ImageView 生效；圆角形状由 drawable 保留
        setInt(viewId, "setColorFilter", color)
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
        setTextViewText(R.id.cell_mark, mark)
        setTextColor(R.id.cell_mark, markColor)
        setTextViewTextSize(R.id.cell_mark, TypedValue.COMPLEX_UNIT_SP, 12f)
        setColorLayer(R.id.cell_fill, fill)
        setColorLayer(R.id.cell_stroke, stroke)
        if (click != null) setOnClickPendingIntent(R.id.cell_root, click)
    }

    /** 未完成格：极淡底 + 中性描边，浅色主题下也能看清轮廓。 */
    fun emptyCell(ctx: Context, skin: WidgetSkin, isToday: Boolean, click: PendingIntent? = null): RemoteViews =
        cell(ctx, skin, "", skin.cellMarkOff, skin.cellFill, if (isToday) skin.accent else skin.cellStroke, click)

    fun doneCell(ctx: Context, skin: WidgetSkin, tint: Int, mark: String = "✓", click: PendingIntent? = null): RemoteViews =
        cell(ctx, skin, mark, skin.cellMarkOn, tint, null, click)

    fun skippedCell(ctx: Context, skin: WidgetSkin, click: PendingIntent? = null): RemoteViews =
        cell(ctx, skin, "–", skin.cellMarkOff, null, skin.cellStroke, click)

    /** 热力图小格。 */
    fun heatCell(ctx: Context, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_heat_cell).apply {
            setColorLayer(R.id.heat_bg, color)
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

    /** 行首：名称占满剩余宽度（weight=1），后续格子自然靠右。 */
    fun rowAnchor(ctx: Context, name: String, sizeSp: Float, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_row_anchor).apply {
            setTextViewText(R.id.name, name)
            setTextColor(R.id.name, color)
            setTextViewTextSize(R.id.name, TypedValue.COMPLEX_UNIT_SP, sizeSp)
        }

    fun textBlock(ctx: Context, text: String, sizeSp: Float, color: Int): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.widget_text).apply {
            setTextViewText(R.id.text, text)
            setTextColor(R.id.text, color)
            setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, sizeSp)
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
        setColorLayer(R.id.bar_bg, fill)
        setTextViewText(R.id.bar_text, text)
        setTextColor(R.id.bar_text, textColor)
        setOnClickPendingIntent(R.id.today_bar, click)
    }

    // ---------- 点击动作 ----------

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
     * 统一更新入口：构建 → inflate 自检 → 三级降级 → 写入桌面。
     *
     * 降级链：业务布局 → 纯文字布局（widget_text）→ 系统布局（android.R.layout）。
     * 任何一级出问题都不会把「载入窗口小部件时出现问题」留给用户。
     */
    fun update(
        ctx: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        tag: String,
        build: () -> RemoteViews
    ) {
        val rv = runCatching(build).fold(
            onSuccess = { candidate ->
                val err = check(ctx, candidate)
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
    fun visibleRows(
        ctx: Context,
        widgetId: Int,
        reservedDp: Int,
        rowDp: Int,
        fallbackHeightDp: Int
    ): Int {
        val height = runCatching {
            AppWidgetManager.getInstance(ctx)
                .getAppWidgetOptions(widgetId)
                .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        }.getOrDefault(0).let { if (it > 0) it else fallbackHeightDp }
        return ((height - reservedDp) / rowDp).coerceIn(1, 12)
    }
}
