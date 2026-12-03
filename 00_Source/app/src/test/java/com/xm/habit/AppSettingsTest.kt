package com.xm.habit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 本轮四项需求的行为保护：
 * 1) 本周页每个习惯都有快捷编辑入口
 * 2) 更新源锁定，用户不可填写
 * 3) 桌面应用名可通过预置别名切换
 * 4) 未定稿版本统一走 beta 命名
 */
class AppSettingsTest {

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
    private fun manifest() = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
    private fun gradle() = File(moduleRoot, "build.gradle.kts").readText()

    @Test
    fun `home screen offers a per habit edit entry`() {
        val home = src("ui/HomeScreen.kt")
        assertTrue("点击名称列回调该习惯", home.contains("onEditHabit(habit.id)"))
        assertTrue("有编辑入口文案", home.contains("R.string.edit_habit_desc"))
        assertTrue("名称列即编辑入口（整列热区）", home.contains("width(NAME_W)"))
        assertFalse("不再有 22dp 的齿轮小热区", home.contains(".size(22.dp)"))
        assertTrue("MainActivity 接上编辑路由", src("ui/MainActivity.kt").contains("onEditHabit = { id ->"))
    }

    @Test
    fun `update repository is locked`() {
        val checker = src("domain/UpdateChecker.kt")
        val settings = src("ui/SettingsScreen.kt")
        assertTrue("内置仓库常量", checker.contains("const val REPO = \"xm0710/XM-Habit\""))
        assertTrue("检查更新使用内置仓库", settings.contains("UpdateChecker.REPO"))
        assertFalse("不再有可编辑输入框状态", settings.contains("repoText"))
        assertFalse("不再写回用户填写的地址", settings.contains("repo.prefs.updateRepo ="))
        assertTrue("展示锁定说明", settings.contains("R.string.update_repo_locked"))
    }

    @Test
    fun `desktop name switches through prebuilt aliases`() {
        val m = manifest()
        assertEquals("应有 8 个桌面别名", 8, Regex("<activity-alias").findAll(m).count())
        listOf("AliasDefault", "AliasWeekly", "AliasHabit", "AliasSeven", "AliasMyHabit", "AliasCheckin", "AliasXm", "AliasHabitEn").forEach {
            assertTrue("缺少别名 $it", m.contains("com.xm.habit.$it"))
        }
        assertTrue("默认别名启用", m.contains("android:enabled=\"true\""))
        assertTrue("其余别名默认关闭", Regex("android:enabled=\"false\"").findAll(m).count() >= 7)

        val alias = src("ui/AppAlias.kt")
        assertTrue("切换时启用目标", alias.contains("COMPONENT_ENABLED_STATE_ENABLED"))
        assertTrue("切换时禁用其余", alias.contains("COMPONENT_ENABLED_STATE_DISABLED"))
        assertTrue("不重启进程", alias.contains("DONT_KILL_APP"))
        assertTrue("持久化选择", src("data/Prefs.kt").contains("appAlias"))
        assertTrue("设置页入口", src("ui/SettingsScreen.kt").contains("AppNamePanel"))
    }

    @Test
    fun `unreleased builds use beta naming`() {
        val g = gradle()
        // 不锁具体编号（每版都会变），只守规则：测试期 beta（v1.21 起用户拍板不带补丁位
        // 与序号，如 1.21 beta）/ alpha 自测通道（v1.22 起，如 1.22 alpha 1），
        // 用户拍板后允许 x.y.z 正式版——除此之外的命名一律不许
        assertTrue(
            "版本号必须是 x.y.z / x.y beta / x.y alpha N 形式",
            Regex("""versionName = "\d+\.\d+(\.\d+)?( (beta|alpha)( \d+)?)?"""").containsMatchIn(g)
        )
        assertTrue(
            "versionCode 必须是数字",
            Regex("""versionCode = \d+""").containsMatchIn(g)
        )
        // 正式版必须排在同版本 beta 之后
        assertEquals(1150001, com.xm.habit.domain.UpdateChecker.parseVersionCode("v1.15.0-beta1"))
        assertEquals(1150099, com.xm.habit.domain.UpdateChecker.parseVersionCode("v1.15.0"))
        // 1.21 beta（无补丁位）：补丁位按 0 处理，仍高于旧版、低于其正式版
        assertEquals(1210001, com.xm.habit.domain.UpdateChecker.parseVersionCode("v1.21-beta"))
        assertEquals(1210099, com.xm.habit.domain.UpdateChecker.parseVersionCode("v1.21"))
    }
}
