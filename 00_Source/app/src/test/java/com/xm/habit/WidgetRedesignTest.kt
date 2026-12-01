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
        assertTrue("每个格子绑定自己的习惯+日期", week.contains("WidgetStyle.checkIn(context, habit.id, date.toString())"))
        assertTrue("格子用统一的 cell 构造", week.contains("WidgetStyle.cell("))
        assertFalse("根布局不再整块绑打开 App", week.contains("setOnClickPendingIntent(R.id.widget_root"))
        assertTrue("仅顶栏绑打开 App", week.contains("head.setOnClickPendingIntent(R.id.head, WidgetStyle.openApp(context))"))
    }

    @Test
    fun `today widget rows are tappable check ins`() {
        val today = src("widget/TodayWidgetProvider.kt")
        assertTrue("整行可点", today.contains("row.setOnClickPendingIntent("))
        assertTrue("点击是今日打卡", today.contains("WidgetStyle.checkIn(context, habit.id, today)"))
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
    fun `cells are rendered as rounded bitmaps`() {
        val style = src("widget/WidgetStyle.kt")
        assertTrue("运行时生成圆角位图", style.contains("drawRoundRect"))
        assertTrue("位图贴到 ImageView", style.contains("setImageViewBitmap"))
        assertTrue("位图按配色缓存", style.contains("LruCache"))
    }

    @Test
    fun `cell layout is a uniform square`() {
        val cell = res("layout/widget_cell.xml")
        assertTrue("宽度 26dp", cell.contains("android:layout_width=\"26dp\""))
        assertTrue("高度 26dp", cell.contains("android:layout_height=\"26dp\""))
        assertTrue("圆角底图控件", cell.contains("@+id/cell_bg"))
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
        assertTrue("Today 高度适配 5 行", today.contains("android:minHeight=\"170dp\""))
        assertTrue("Today 宽度适配格子列", today.contains("android:minWidth=\"250dp\""))
        assertTrue("Week 高度适配表头+4 行", week.contains("android:minHeight=\"175dp\""))
        assertTrue("Week 宽度容纳 7 格不挤压习惯名", week.contains("android:minWidth=\"300dp\""))
    }
}
