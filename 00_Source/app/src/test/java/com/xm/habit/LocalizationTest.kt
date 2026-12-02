package com.xm.habit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 阶段 2 中文化测试：确认中文字符串资源齐备、UI 无硬编码英文文案、主题无 Pro 限制、默认中文。
 */
class LocalizationTest {

    private val moduleRoot: File
        get() {
            var dir: File = File(System.getProperty("user.dir") ?: ".")
            for (i in 0 until 4) {
                if (File(dir, "build.gradle.kts").exists() && File(dir, "src/main").exists()) return dir
                dir = dir.parentFile ?: break
            }
            return dir
        }

    private fun stringsXml(): String = File(moduleRoot, "src/main/res/values/strings.xml").readText()

    @Test
    fun `all required Chinese string keys exist`() {
        val xml = stringsXml()
        val required = listOf(
            "app_name", "tab_week", "tab_today", "tab_stats", "tab_review", "tab_settings",
            "add_habit", "no_active_habits", "tap_checkin_hint", "save", "cancel",
            "new_habit", "edit_habit", "weekly_goal", "at_least", "at_most", "daily_target_limit",
            "how_was_week", "went_well", "didnt_work", "focus_next_week", "save_reflection",
            "shape_of_week", "settings", "manage_habits", "themes", "week_start", "language",
            "reminders", "data", "widgets", "about", "notification_channel", "notification_title",
            "theme_category_minimal", "theme_oled", "theme_moss", "week_progress", "imported_habits"
        )
        required.forEach { key ->
            assertTrue("缺少字符串 key: $key", xml.contains("name=\"$key\""))
        }
    }

    @Test
    fun `app name and key labels are Chinese`() {
        val xml = stringsXml()
        assertTrue(xml.contains("<string name=\"app_name\">XM Habit</string>"))
        assertTrue(xml.contains("<string name=\"tab_week\">本周</string>"))
        assertTrue(xml.contains("<string name=\"went_well\">本周顺利的事</string>"))
        assertTrue(xml.contains("<string name=\"week_start_fixed\">周起始日固定为周一"))
    }

    @Test
    fun `no hardcoded English user-facing text in UI sources`() {
        val uiDir = File(moduleRoot, "src/main/java/com/xm/habit/ui")
        val forbiddenPhrases = listOf(
            "\"What went well?\"", "\"Add habit\"", "\"Save reflection\"", "\"New habit\"",
            "\"Settings\"", "\"Shape of your week\"", "\"All done for today.\"",
            "\"Daily reminders\"", "\"Import backup\"", "\"Delete all data\"",
            "\"Week start is fixed", "\"XM Habit is a calm"
        )
        uiDir.walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            forbiddenPhrases.forEach { phrase ->
                assertFalse("${file.name} 残留硬编码文案: $phrase", text.contains(phrase))
            }
        }
    }

    @Test
    fun `no pro flag remains in themes`() {
        val theme = File(moduleRoot, "src/main/java/com/xm/habit/ui/Theme.kt").readText()
        assertFalse("Palette 不应有 pro 字段", theme.contains("val pro"))
        assertFalse("主题不应有 Pro 限制", theme.contains("pro ="))
        // 3 套主题（暖白/自然绿/少女粉，归入极简分类），多行格式用 name = 计数
        val paletteBlock = theme.substringAfter("val PALETTES = listOf(").substringBefore("\nfun palette")
        assertEquals(3, Regex("name = \"").findAll(paletteBlock).count())
    }

    @Test
    fun `default language is Chinese`() {
        val prefs = File(moduleRoot, "src/main/java/com/xm/habit/data/Prefs.kt").readText()
        assertTrue("默认语言应为 zh", prefs.contains("sp.getString(\"language\", \"zh\")"))
    }

    @Test
    fun `language picker only offers languages that have real resources`() {
        val settings = File(moduleRoot, "src/main/java/com/xm/habit/ui/SettingsScreen.kt").readText()
        // 选 English 无 values-en 会回落中文、选 Deutsch 只有 4 条，都不该出现在选项里
        assertFalse("不应再提供 English 选项", settings.contains("R.string.english"))
        assertFalse("不应再提供 Deutsch 选项", settings.contains("R.string.german"))
        assertFalse("未完成翻译的语言目录应删除", File(moduleRoot, "src/main/res/values-de").exists())
        assertFalse("空的 values-zh 目录应删除", File(moduleRoot, "src/main/res/values-zh").exists())
        assertTrue("旧偏好里的 en/de 归一化为中文", settings.contains("normalizedLanguage"))
    }

    @Test
    fun `Chinese string resource set is valid XML structure`() {
        val xml = stringsXml()
        assertTrue(xml.trimStart().startsWith("<?xml"))
        assertTrue(xml.contains("<resources>"))
        assertTrue(xml.trimEnd().endsWith("</resources>"))
        // 格式化字符串占位符成对出现（%1$d / %1$s）
        val placeholders = Regex("%\\d+\\$[ds]").findAll(xml).count()
        assertTrue("应存在格式化占位符", placeholders > 0)
    }
}
