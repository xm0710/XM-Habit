package com.xm.habit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 阶段 4 其余页面测试：统计去洞察、复盘三问、设置 9 项、笔记页、编辑器校验。
 */
class OtherPagesTest {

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

    @Test
    fun `stats has no mood insight or share button`() {
        val stats = src("ui/StatsScreen.kt")
        assertFalse("统计不应有分享海报", stats.contains("share", ignoreCase = true))
        // 精确检测真实 Pro 付费提示，避免 "Pro" 误匹配 LinearProgressIndicator 的 "Progress"
        assertFalse("统计不应有 Pro 付费提示", stats.contains("part of Pro", ignoreCase = true))
        assertFalse("统计不应有 paywall 回调", stats.contains("onPaywall"))
        assertFalse("统计不应有心情洞察文字", stats.contains("insight", ignoreCase = true))
        assertTrue("统计保留心情趋势", stats.contains("mood_recent_weeks"))
    }

    @Test
    fun `review screen is gone but backup stays compatible`() {
        // 用户明确要求去掉复盘功能，UI 文件已删除；但没有 UI 入口能写入 weekly_reviews，
        // 所以数据层与备份字段必须保留，历史备份才能正常导入。
        assertFalse(
            "复盘页不应还在源码里（没有任何入口能进）",
            java.io.File(moduleRoot, "src/main/java/com/xm/habit/ui/ReviewScreen.kt").exists()
        )
        val repo = src("data/Repository.kt")
        assertTrue("保留表读取以兼容历史备份", repo.contains("fun reviews()"))
        assertTrue("保留写入以便导入历史复盘", repo.contains("fun saveReview("))
        val backup = src("data/ImportExport.kt")
        assertTrue("备份格式仍含 reviews", backup.contains("\"reviews\""))
    }

    @Test
    fun `settings has nine entries and no removed features`() {
        val settings = src("ui/SettingsScreen.kt")
        assertTrue(settings.contains("SUB_HABITS"))
        assertTrue(settings.contains("SUB_THEMES"))
        assertTrue(settings.contains("SUB_WEEKSTART"))
        assertTrue(settings.contains("SUB_LANGUAGE"))
        assertTrue(settings.contains("SUB_REMINDERS"))
        assertTrue(settings.contains("SUB_DATA"))
        assertTrue(settings.contains("SUB_WIDGETS"))
        assertTrue(settings.contains("SUB_NOTES"))
        assertTrue(settings.contains("SUB_ABOUT"))
        assertFalse("无应用锁入口", settings.contains("AppLock"))
        assertFalse("无付费入口", settings.contains("Paywall", ignoreCase = true))
        assertFalse("无自动备份入口", settings.contains("auto.?backup", ignoreCase = true))
    }

    @Test
    fun `habit editor validates name and clamps numbers`() {
        val editor = src("ui/HabitEditorScreen.kt")
        assertTrue("名称非空校验", editor.contains("name.isBlank()"))
        assertTrue("周目标钳制 1-7", editor.contains("coerceIn(1, 7)"))
        assertTrue("每日目标钳制 1-20", editor.contains("coerceIn(1, 20)"))
        assertTrue("复制功能", editor.contains("R.string.duplicate"))
        assertTrue("归档功能", editor.contains("R.string.archive"))
        assertTrue("永久删除", editor.contains("R.string.delete_permanently"))
    }

    @Test
    fun `notes screen exists and is wired`() {
        assertTrue(File(moduleRoot, "src/main/java/com/xm/habit/ui/NotesScreen.kt").exists())
        val main = src("ui/MainActivity.kt")
        assertTrue("MainActivity 应接入笔记页", main.contains("NotesScreen"))
        assertTrue(main.contains("notesOpen"))
    }

    @Test
    fun `onboarding has no forced habit creation and can be skipped`() {
        val onboarding = src("ui/OnboardingScreen.kt")
        assertTrue("欢迎", onboarding.contains("R.string.onboarding_title"))
        assertTrue("提醒步骤保留", onboarding.contains("R.string.gentle_nudge"))
        assertFalse("不应强制创建首个习惯", onboarding.contains("R.string.your_first_habit"))
        assertFalse("不应在引导里创建习惯", onboarding.contains("createHabit"))
        assertTrue("欢迎页可跳过", onboarding.contains("R.string.skip"))
        assertTrue("引导结束标记", onboarding.contains("onboardingDone = true"))
    }
}
