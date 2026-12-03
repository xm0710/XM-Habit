package com.xm.habit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 小组件第二轮改造的回归防护：
 * 1) 每一个格子/行都有自己的打卡动作，不再整块只能「打开 App」
 * 2) 格子用运行时圆角位图渲染，方形尺寸统一
 * 3) 组件声明尺寸与内容匹配
 */
class WidgetRedesignTest {

    private val moduleRoot: File
        get() {
            var dir: File = File(System.getProperty("user.dir") ?: ".")
            for (i in 0 until 4) {
                if (File(dir, "build.gradle.kts").exists() && File(dir, "src/main").exists()) return dir
                dir = dir.parentFile ?: break
            }
            return dir
        }

    private fun src(path: String) = File(moduleRoot, "src/main/java/com/xm/habit/$path").readText()
    private fun res(path: String) = File(moduleRoot, "src/main/res/$path").readText()

    @Test
    fun `week widget binds every cell to its own check in`() {
        val week = src("widget/WeekWidgetProvider.kt")
        val factory = src("widget/WeekWidgetService.kt")
        assertTrue("列表走 RemoteViewsService", week.contains("setRemoteAdapter(R.id.habit_list"))
        assertTrue(
            "每个格子填自己的习惯+日期",
            factory.contains("WidgetKit.fillInCell(rv, i, row.habitId, row.dates[i])")
        )
        assertTrue("按索引逐格绘制", factory.contains("WidgetKit.paintDay("))
        assertFalse("根布局不再整块绑打开 App", week.contains("setOnClickPendingIntent(R.id.widget_root"))
        assertTrue("顶栏是周进度点", week.contains("WidgetKit.paintDots("))
        // collection 里不能用 setOnClickPendingIntent，必须模板 + fillInIntent
        assertTrue("列表点击走模板", week.contains("setPendingIntentTemplate"))
        // 回归守卫：格子必须预置在行布局里靠 weight 均分。
        // 动态 addView 会丢 layout_weight，格子退回固定小方块，两侧一大片留白。
        assertTrue("格子来自预置行布局", factory.contains("R.layout.widget_week_row"))
        val row = res("layout/widget_week_row.xml")
        assertEquals("名称 + 7 个格子都靠 weight=1 均分", 8, Regex("android:layout_weight=\"1\"").findAll(row).count())
        assertTrue("7 个格子都在", row.contains("@+id/c7_root"))
    }

    @Test
    fun `week widget falls back to static rows on OriginOS`() {
        val kit = src("widget/WidgetKit.kt")
        assertTrue("VIVO/OriginOS 兼容判定", kit.contains("MANUFACTURER") && kit.contains("vivo"))
        val week = src("widget/WeekWidgetProvider.kt")
        assertTrue("静态降级分支存在", week.contains("R.id.week_static"))
        assertTrue(
            "collection 模式只关完整自检（布局自检在 build 内）",
            week.contains("checkInflate = false")
        )
        assertTrue(
            "静态模式可以做完整自检",
            week.contains("WidgetKit.update(context, manager, id, \"week\") { build(context, repo, id) }")
        )
        assertFalse(
            "禁止按厂商开关完整自检——collection 的 setRemoteAdapter 无法离屏 apply，" +
                "完整自检会把小米等正常设备的周组件误降级成灰字（beta3 事故）",
            week.contains("checkInflate = !WidgetKit.collectionBroken()")
        )
        assertTrue("静态模式行渲染走共享逻辑", week.contains("WeekRows.render"))
        val layout = res("layout/widget_week.xml")
        assertTrue("布局里有静态容器", layout.contains("@+id/week_static"))
        assertTrue("静态容器默认隐藏", Regex("@\\+id/week_static\"[\\s\\S]*?visibility=\"gone\"").find(layout) != null)
        assertTrue("行数据/渲染与 collection 共用一份（防口径漂移）",
            src("widget/WeekWidgetService.kt").contains("internal object WeekRows"))
    }

    @Test
    fun `every widget has a diagnostic initial layout`() {
        listOf(
            "widget_week_info.xml", "widget_today_info.xml", "widget_habit_info.xml",
            "widget_heatmap_info.xml", "widget_clock_info.xml"
        ).forEach { info ->
            assertTrue("$info 的 initialLayout 指向诊断布局", res("xml/$info").contains("@layout/widget_loading"))
        }
        val loading = res("layout/widget_loading.xml")
        assertTrue("诊断布局黑底（与近白卡片可区分）", loading.contains("#FF26262B"))
        assertTrue("诊断布局带文案", loading.contains("@string/widget_initial_loading"))
        assertTrue("文案已声明", res("values/strings.xml").contains("widget_initial_loading"))
    }

    @Test
    fun `today widget rows are tappable check ins`() {
        val today = src("widget/TodayWidgetProvider.kt")
        assertTrue("点格子即可打卡", today.contains("WidgetKit.checkIn(context, habit.id, today)"))
        assertTrue("行内只有右侧格子可点，不整行劫持", today.contains("WidgetKit.doneCell(") || today.contains("WidgetKit.emptyCell("))
        assertFalse("不再整块绑打开 App", today.contains("setOnClickPendingIntent(R.id.widget_root"))
    }

    @Test
    fun `no widget forces opening the app on tap`() {
        assertFalse("Habit 组件不再强制跳转", src("widget/HabitWidgetProvider.kt").contains("EXTRA_OPEN_APP"))
        assertFalse("Heatmap 组件不再强制跳转", src("widget/HeatmapWidgetProvider.kt").contains("EXTRA_OPEN_APP"))
    }

    @Test
    fun `check in receiver accepts an explicit date`() {
        val receiver = src("widget/CheckInReceiver.kt")
        assertTrue("声明 EXTRA_DATE", receiver.contains("EXTRA_DATE = \"date\""))
        assertTrue("按传入日期打卡", receiver.contains("intent.getStringExtra(EXTRA_DATE)"))
        assertTrue("读不到时回落今天", receiver.contains("?: LocalDate.now().toString()"))
    }

    @Test
    fun `cells are tinted drawables not bitmaps`() {
        val kit = src("widget/WidgetKit.kt")
        // 回归守卫：位图方案会让 RemoteViews 超过 Binder 1MB 上限（8×7 格 ≈1.3MB），
        // 表现为桌面「载入窗口小部件时出现问题」。格子只允许传颜色 int。
        // 受控例外：玻璃/磨砂背景整卡一张烘焙位图（GlassBackdrop 双封顶 ≤600KB），
        // 共两处；烘焙失败时 setImageViewResource 走静态 drawable 降级。
        assertEquals(
            "setImageViewBitmap 只允许玻璃+磨砂烘焙两处",
            2,
            Regex("setImageViewBitmap").findAll(kit).count()
        )
        assertTrue(
            "烘焙失败走静态 drawable 降级",
            Regex("""paintFrostedFallback[\s\S]*?setImageViewResource\(R\.id\.card_frosted""").find(kit) != null
        )
        assertFalse("不再需要位图缓存", kit.contains("LruCache"))
        assertFalse("不再画圆角位图", kit.contains("drawRoundRect"))
        assertTrue("用 drawable 染色", kit.contains("\"setColorFilter\""))
        assertTrue("隐藏用 INVISIBLE 保占位（GONE 会让网格塌陷）", kit.contains("View.INVISIBLE"))
        assertTrue("构建失败有兜底视图", kit.contains("fun fallback("))
    }

    @Test
    fun `every provider falls back instead of showing a broken widget`() {
        listOf(
            "widget/WeekWidgetProvider.kt",
            "widget/TodayWidgetProvider.kt",
            "widget/HabitWidgetProvider.kt",
            "widget/HeatmapWidgetProvider.kt",
            "widget/ClockWidgetProvider.kt"
        ).forEach { path ->
            val src = src(path)
            assertTrue("$path 构建失败要兜底", src.contains("WidgetKit.fallback"))
            assertTrue("$path 异常不该冒出去", src.contains("runCatching"))
        }
    }

    @Test
    fun `cell layout is a uniform square`() {
        val cell = res("layout/widget_cell.xml")
        assertTrue("宽度 30dp", cell.contains("android:layout_width=\"30dp\""))
        assertTrue("高度 30dp", cell.contains("android:layout_height=\"30dp\""))
        assertTrue("实心底图控件", cell.contains("@+id/cell_fill"))
        assertTrue("描边图层控件", cell.contains("@+id/cell_stroke"))
        assertTrue("标记文字控件", cell.contains("@+id/cell_mark"))
    }

    @Test
    fun `checkbox is no longer stretched into a bar`() {
        assertFalse("去掉 84px 强制宽度", src("widget/ClockWidgetProvider.kt").contains("\"setMinimumWidth\", 84"))
        assertFalse("Today 不再拉宽勾选框", src("widget/TodayWidgetProvider.kt").contains("setMinimumWidth"))
    }

    @Test
    fun `declared widget sizes match their content`() {
        val today = res("xml/widget_today_info.xml")
        val week = res("xml/widget_week_info.xml")
        assertTrue("Today 高度适配列表", today.contains("android:minHeight=\"150dp\""))
        assertTrue("Today 宽度容纳名称+计数+格子", today.contains("android:minWidth=\"250dp\""))
        // 桌面 4×7 网格：默认落在 4×2，用户拉高到 4×3 自然变 3 行
        assertTrue("Week 默认 4 格宽", week.contains("android:targetCellWidth=\"4\""))
        assertTrue("Week 默认目标 2 格高", week.contains("android:targetCellHeight=\"2\""))
        assertTrue("Week 允许自由缩放", week.contains("android:resizeMode=\"horizontal|vertical\""))
        // minWidth 必须是 4 格宽（4×70-30=250）。原来 300dp 是 5 格，在 4 列桌面上
        // 会被桌面强行压缩，反而更容易出现「拖不动」
        assertTrue("Week 宽度贴合 4 列桌面", week.contains("android:minWidth=\"250dp\""))
    }

    @Test
    fun `every widget declares an explicit resize floor`() {
        // 这是用户「4×2 / 4×3 拖不动」的直接原因：
        // 按 AOSP 规范，未声明 minResizeWidth/minResizeHeight 时，缩放下限
        // **直接取 minWidth/minHeight**，于是组件只能放大、永远缩不回去。
        // 这类问题 App 侧毫无报错，桌面只是不给拖，只能靠静态守卫拦住。
        listOf(
            "widget_week_info.xml",
            "widget_today_info.xml",
            "widget_habit_info.xml",
            "widget_heatmap_info.xml",
            "widget_clock_info.xml"
        ).forEach { name ->
            val xml = res("xml/$name")
            assertTrue("$name 必须声明 minResizeWidth", xml.contains("android:minResizeWidth="))
            assertTrue("$name 必须声明 minResizeHeight", xml.contains("android:minResizeHeight="))
            assertTrue("$name 必须允许纵向缩放", xml.contains("android:resizeMode=\"horizontal|vertical\""))

            val minW = num(xml, "minWidth")
            val minH = num(xml, "minHeight")
            val resizeW = num(xml, "minResizeWidth")
            val resizeH = num(xml, "minResizeHeight")
            assertTrue("$name 的缩放下限必须严格小于默认宽度", resizeW < minW)
            assertTrue("$name 的缩放下限必须严格小于默认高度", resizeH < minH)
            assertTrue("$name 默认宽度不得超出 4 列桌面（≤250dp）", minW <= 250)
        }
    }

    /** 从 provider info 里取某个 dp 属性的数值。 */
    private fun num(xml: String, attr: String): Int =
        Regex("android:$attr=\"(\\d+)dp\"").find(xml)?.groupValues?.get(1)?.toInt()
            ?: error("缺少 android:$attr")
}
