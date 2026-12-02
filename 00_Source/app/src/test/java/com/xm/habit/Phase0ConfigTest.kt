package com.xm.habit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 阶段 0 配置验证测试：确认品牌切换与废弃模块删除已正确落盘。
 * 这是真实的构建配置回归测试——防止后续改动意外回退包名、应用名或重新引入付费/锁模块。
 */
class Phase0ConfigTest {

    private val moduleRoot: File
        get() {
            // Gradle 单元测试工作目录为模块根 (app/)，向上兜底查找
            var dir: File = File(System.getProperty("user.dir") ?: ".")
            for (i in 0 until 4) {
                if (File(dir, "build.gradle.kts").exists() && File(dir, "src/main").exists()) return dir
                dir = dir.parentFile ?: break
            }
            return dir
        }

    private fun read(path: String): String = File(moduleRoot, path).readText()

    @Test
    fun `build config uses original applicationId for in-place upgrade`() {
        val gradle = read("build.gradle.kts")
        assertTrue("namespace 保持 com.xm.habit", gradle.contains("namespace = \"com.xm.habit\""))
        // 为覆盖旧版安装，applicationId 改回原版；源码包名不变
        assertTrue("applicationId 应为 app.sevengrid.clone", gradle.contains("applicationId = \"app.sevengrid.clone\""))
        assertTrue("声明 versionCode", Regex("""versionCode = \d+""").containsMatchIn(gradle))
        assertTrue("声明 versionName", Regex("""versionName = ".+"""").containsMatchIn(gradle))
        assertTrue("release 应使用 debug 签名以覆盖旧包", gradle.contains("signingConfig = signingConfigs.getByName(\"debug\")"))
    }

    @Test
    fun `manifest uses xmhabit deep link scheme and has no biometric permission`() {
        val manifest = read("src/main/AndroidManifest.xml")
        assertTrue("深链 scheme 应为 xmhabit", manifest.contains("android:scheme=\"xmhabit\""))
        assertFalse("不应残留旧 scheme", manifest.contains("sevengrid\""))
        assertFalse("应移除生物识别权限", manifest.contains("USE_BIOMETRIC"))
    }

    @Test
    fun `app name is XM Habit in Chinese strings`() {
        val strings = read("src/main/res/values/strings.xml")
        assertTrue("应用名应为 XM Habit", strings.contains("XM Habit"))
        assertFalse("不应残留 SevenGrid 应用名", strings.contains("<string name=\"app_name\">SevenGrid"))
    }

    @Test
    fun `paywall and lock screen source files are removed`() {
        assertFalse("PaywallScreen.kt 应已删除", File(moduleRoot, "src/main/java/com/xm/habit/ui/PaywallScreen.kt").exists())
        assertFalse("LockScreen.kt 应已删除", File(moduleRoot, "src/main/java/com/xm/habit/ui/LockScreen.kt").exists())
        assertTrue("包名目录应存在", File(moduleRoot, "src/main/java/com/xm/habit/ui/MainActivity.kt").exists())
    }

    @Test
    fun `no source file references paywall or lock module`() {
        val src = File(moduleRoot, "src/main/java")
        val forbidden = listOf("paywall", "PaywallScreen", "LockScreen", "USE_BIOMETRIC")
        src.walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            forbidden.forEach { token ->
                assertFalse("${file.name} 不应引用 $token", text.contains(token, ignoreCase = false))
            }
        }
    }

    @Test
    fun `release uses debug signing so it can overwrite the old install`() {
        val gradle = read("build.gradle.kts")
        assertTrue("release 应使用 debug 签名配置", gradle.contains("signingConfig = signingConfigs.getByName(\"debug\")"))
        assertTrue("应用身份由 applicationId 决定，已改回原版", gradle.contains("applicationId = \"app.sevengrid.clone\""))
    }
}
