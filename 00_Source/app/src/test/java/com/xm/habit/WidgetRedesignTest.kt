package com.xm.habit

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
        assertTrue("每个格子绑定自己的习惯+日期", week.contains("WidgetKit.checkIn(context, habit.id, date.toString())"))
        assertTrue("完成格", week.contains("WidgetKit.doneCell("))
        assertTrue("未完成格", week.contains("WidgetKit.emptyCell("))
        assertFalse("根布局不再整块绑打开 App", week.contains("setOnClickPendingIntent(R.id.widget_root"))
        assertTrue("顶栏统一走 WidgetKit", week.contains("WidgetKit.topBar("))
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
        assertFalse("不得再用运行时位图", kit.contains("setImageViewBitmap"))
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
        assertTrue("宽度 22dp", cell.contains("android:layout_width=\"22dp\""))
        assertTrue("高度 22dp", cell.contains("android:layout_height=\"22dp\""))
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
        // 尺寸按新布局实测：14dp padding + 20dp 顶栏 + 行高 26dp
        assertTrue("Today 高度适配 5 行", today.contains("android:minHeight=\"180dp\""))
        assertTrue("Today 宽度容纳名称+计数+格子", today.contains("android:minWidth=\"260dp\""))
        assertTrue("Week 高度适配表头+4 行", week.contains("android:minHeight=\"190dp\""))
        assertTrue("Week 宽度容纳 7 格不挤压习惯名", week.contains("android:minWidth=\"300dp\""))
    }
}
