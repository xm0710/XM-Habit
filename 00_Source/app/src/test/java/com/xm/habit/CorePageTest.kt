package com.xm.habit

import com.xm.habit.domain.FocusPin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 阶段 3 核心页面测试：聚焦置顶排序逻辑 + 格子动画/视觉接线检查。
 */
class CorePageTest {

    private val moduleRoot: File
        get() {
            var dir: File = File(System.getProperty("user.dir") ?: ".")
            for (i in 0 until 4) {
                if (File(dir, "build.gradle.kts").exists() && File(dir, "src/main").exists()) return dir
                dir = dir.parentFile ?: break
            }
            return dir
        }

    @Test
    fun `focus pin moves mentioned habit to top`() {
        val names = listOf("读书", "跑步", "冥想")
        val result = FocusPin.sortByFocus(names, "下周要多读书", true)
        assertEquals("读书", result.first())
        assertEquals(3, result.size)
    }

    @Test
    fun `focus pin disabled keeps original order`() {
        val names = listOf("读书", "跑步", "冥想")
        assertEquals(names, FocusPin.sortByFocus(names, "下周要多读书", false))
    }

    @Test
    fun `focus pin with blank text keeps original order`() {
        val names = listOf("读书", "跑步")
        assertEquals(names, FocusPin.sortByFocus(names, "", true))
        assertEquals(names, FocusPin.sortByFocus(names, null, true))
    }

    @Test
    fun `focus pin is case insensitive for latin names`() {
        val names = listOf("Read", "Run")
        assertEquals("Read", FocusPin.sortByFocus(names, "focus on READ", true).first())
    }

    @Test
    fun `home screen uses CheckLogic alpha and animated cell`() {
        val home = File(moduleRoot, "src/main/java/com/xm/habit/ui/HomeScreen.kt").readText()
        assertTrue("周网格应调用 CheckLogic.cellAlpha", home.contains("CheckLogic.cellAlpha"))
        assertTrue("格子应使用动画 alpha", home.contains("animateCellAlpha"))
        assertTrue("应有超额边框绘制", home.contains("overTarget"))
        assertTrue("应有笔记角标", home.contains("hasNote"))
    }

    @Test
    fun `animation constants defined`() {
        val anim = File(moduleRoot, "src/main/java/com/xm/habit/ui/Anim.kt").readText()
        assertTrue(anim.contains("CHECK_DURATION_MS = 150"))
        assertTrue(anim.contains("DIALOG_DURATION_MS = 200"))
    }

    @Test
    fun `today screen uses focus pin logic`() {
        val today = File(moduleRoot, "src/main/java/com/xm/habit/ui/TodayScreen.kt").readText()
        assertTrue("Today 页应调用 FocusPin", today.contains("FocusPin.sortByFocus"))
    }
}
