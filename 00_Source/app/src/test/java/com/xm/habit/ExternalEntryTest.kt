package com.xm.habit

import com.xm.habit.domain.QuietHours
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalTime

/**
 * 阶段 6 外部入口测试：免打扰时段、深链、QS Tile、文件导入 intent、默认提醒关闭。
 */
class ExternalEntryTest {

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

    // ---------- 免打扰（纯逻辑） ----------

    @Test
    fun `quiet hours within same day`() {
        assertFalse(QuietHours.isQuiet(LocalTime.of(12, 0), "13:00", "18:00")) // 12 点在时段前
        assertTrue(QuietHours.isQuiet(LocalTime.of(15, 0), "13:00", "18:00"))  // 15 点在时段内
        assertFalse(QuietHours.isQuiet(LocalTime.of(19, 0), "13:00", "18:00")) // 19 点在时段后
        assertFalse(QuietHours.isQuiet(LocalTime.of(15, 0), "13:00", "15:00")) // 结束时刻不含
    }

    @Test
    fun `quiet hours crossing midnight`() {
        assertTrue(QuietHours.isQuiet(LocalTime.of(23, 30), "22:00", "07:00"))
        assertTrue(QuietHours.isQuiet(LocalTime.of(6, 0), "22:00", "07:00"))
        assertFalse(QuietHours.isQuiet(LocalTime.of(12, 0), "22:00", "07:00"))
    }

    @Test
    fun `quiet hours with same start and end is disabled`() {
        assertFalse(QuietHours.isQuiet(LocalTime.of(10, 0), "10:00", "10:00"))
    }

    @Test
    fun `invalid quiet time is ignored`() {
        assertFalse(QuietHours.isQuiet(LocalTime.of(10, 0), null, "12:00"))
        assertFalse(QuietHours.isQuiet(LocalTime.of(10, 0), "bad", "12:00"))
    }

    @Test
    fun `reminder scheduler applies quiet hours`() {
        assertTrue(src("widget/ReminderScheduler.kt").contains("QuietHours.isQuiet"))
    }

    // ---------- 深链 ----------

    @Test
    fun `deep links handled`() {
        val main = src("ui/MainActivity.kt")
        assertTrue("habit 深链", main.contains("habit/"))
        assertTrue("widget-assign 深链", main.contains("settings/widget-assign/"))
    }

    @Test
    fun `manifest declares xmhabit scheme and file intent`() {
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:scheme=\"xmhabit\""))
        assertTrue("应支持文件导入 intent", manifest.contains("android:mimeType=\"application/json\""))
        assertTrue(manifest.contains("android:scheme=\"content\""))
    }

    // ---------- QS Tile ----------

    @Test
    fun `QS tile checks in habits`() {
        val tile = src("widget/SevenGridTileService.kt")
        assertTrue("磁贴应打卡", tile.contains("cycleCheck"))
        assertTrue("磁贴应刷新组件", tile.contains("WidgetUpdater.update"))
    }

    // ---------- 文件导入 ----------

    @Test
    fun `file sharing intent is imported`() {
        val main = src("ui/MainActivity.kt")
        assertTrue("应处理 content Uri", main.contains("fileUri"))
        assertTrue("应导入 JSON", main.contains("ImportExport.importJson"))
        assertTrue("应导入 CSV", main.contains("ImportExport.importCsvZip"))
    }

    // ---------- 默认提醒关闭 ----------

    @Test
    fun `reminder default off in onboarding`() {
        val onboarding = src("ui/OnboardingScreen.kt")
        assertTrue("引导应说明默认关闭", onboarding.contains("默认提醒关闭"))
        assertFalse("引导完成不应开启总开关", onboarding.contains("repo.prefs.remindersEnabled = true"))
    }

    @Test
    fun `reminder master switch defaults false`() {
        val prefs = src("data/Prefs.kt")
        assertTrue(prefs.contains("sp.getBoolean(\"reminders_enabled\", false)"))
    }
}
