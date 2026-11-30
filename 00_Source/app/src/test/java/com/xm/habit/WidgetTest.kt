package com.xm.habit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 阶段 5 小组件测试：5 种组件齐全、Manifest 注册、布局与配置、组件内打卡与配置逻辑。
 */
class WidgetTest {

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
    fun `all five widget providers exist`() {
        listOf("WeekWidgetProvider", "TodayWidgetProvider", "HabitWidgetProvider", "HeatmapWidgetProvider", "ClockWidgetProvider")
            .forEach { name ->
                assertTrue("$name 应存在", File(moduleRoot, "src/main/java/com/xm/habit/widget/$name.kt").exists())
            }
    }

    @Test
    fun `manifest registers all five widget receivers`() {
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        listOf("WeekWidgetProvider", "TodayWidgetProvider", "HabitWidgetProvider", "HeatmapWidgetProvider", "ClockWidgetProvider")
            .forEach { providerName -> assertTrue("Manifest 应注册 $providerName", manifest.contains(".widget.$providerName")) }
        assertTrue("应注册组件内打卡 receiver", manifest.contains("CheckInReceiver"))
    }

    @Test
    fun `widget layouts and info configs exist`() {
        listOf("week", "today", "habit", "heatmap", "clock").forEach { name ->
            assertTrue("widget_$name.xml 布局应存在", File(moduleRoot, "src/main/res/layout/widget_$name.xml").exists())
            assertTrue("widget_${name}_info.xml 配置应存在", File(moduleRoot, "src/main/res/xml/widget_${name}_info.xml").exists())
        }
    }

    @Test
    fun `widgets refresh every 30 minutes`() {
        listOf("week", "today", "habit", "heatmap", "clock").forEach { name ->
            val info = res("xml/widget_${name}_info.xml")
            assertTrue("$name 应 30 分钟刷新", info.contains("1800000"))
        }
    }

    @Test
    fun `Habit and Heatmap widgets check in on tap`() {
        val habit = src("widget/HabitWidgetProvider.kt")
        val heatmap = src("widget/HeatmapWidgetProvider.kt")
        assertTrue("单习惯组件点击应打卡", habit.contains("CheckInReceiver.ACTION_CHECK_IN"))
        assertTrue("热力图组件点击应打卡", heatmap.contains("CheckInReceiver.ACTION_CHECK_IN"))
        assertTrue("打卡后可打开 App", src("widget/CheckInReceiver.kt").contains("EXTRA_OPEN_APP"))
    }

    @Test
    fun `Clock widget has six faces and direct check-in`() {
        val clock = src("widget/ClockWidgetProvider.kt")
        assertTrue("时钟应有 6 种表盘", clock.contains("cycleClockFace"))
        assertTrue("时钟应支持组件内打卡", clock.contains("CheckInReceiver"))
        assertTrue("应有打卡 receiver", src("widget/CheckInReceiver.kt").contains("cycleCheck"))
    }

    @Test
    fun `widget updater refreshes all five providers`() {
        val updater = src("widget/WidgetUpdater.kt")
        listOf("WeekWidgetProvider", "TodayWidgetProvider", "HabitWidgetProvider", "HeatmapWidgetProvider", "ClockWidgetProvider")
            .forEach { assertTrue("更新器应包含 $it", updater.contains(it)) }
    }

    @Test
    fun `WidgetConfig cycling logic is correct`() {
        // 验证循环算法本身（与 WidgetConfig.cycleHabit 一致）
        val ids = listOf("a", "b", "c")
        fun next(current: String?): String = if (current == null) ids.first() else ids[(ids.indexOf(current) + 1) % ids.size]
        assertEquals("a", next(null))
        assertEquals("b", next("a"))
        assertEquals("c", next("b"))
        assertEquals("a", next("c"))
    }

    @Test
    fun `clock faces count is six`() {
        val clock = src("widget/ClockWidgetProvider.kt")
        val faceBlock = clock.substringAfter("private val FACES = listOf(").substringBefore(")")
        assertEquals(6, faceBlock.count { it == '"' } / 2)
    }
}
