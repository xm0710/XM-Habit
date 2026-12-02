package com.xm.habit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 组件布局的合法性守卫。
 *
 * 背景（这是本项目踩过最贵的一个坑）：
 * v1.16.0 beta 4 与 beta 5 的「本周」「今日」两个组件在桌面上一直显示
 * 「载入窗口小部件时出现问题」，前两轮都把原因误判成位图超过 Binder 1MB 上限，
 * 结果改了两遍位图方案，问题照旧。
 *
 * 真因是这两个布局里套了 `ScrollView`。RemoteViews 的 LayoutInflater 用
 * `@RemoteViews.RemoteView` 注解做白名单过滤，只放行官方文档列出的那些布局类：
 *
 *   FrameLayout / LinearLayout / RelativeLayout / GridLayout / GridView /
 *   ListView / StackView / ViewFlipper / AdapterViewFlipper
 *
 * `ScrollView`、`View`、`Space` 都不带这个注解。桌面进程 inflate 时抛
 * InflateException，而 App 进程完全无感 —— 所以这类错误只能靠静态检查兜住。
 */
class WidgetLayoutGuardTest {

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

    /** 官方文档列出的、可安全用于 RemoteViews 的类（不带包名的短名）。 */
    private val allowed = setOf(
        // 布局
        "FrameLayout", "LinearLayout", "RelativeLayout", "GridLayout",
        "GridView", "ListView", "StackView", "ViewFlipper", "AdapterViewFlipper",
        // 控件
        "AnalogClock", "Button", "Chronometer", "ImageButton", "ImageView",
        "ProgressBar", "TextClock", "TextView",
        // API 31 起支持
        "CheckBox", "RadioButton", "RadioGroup", "Switch"
    )

    /** 明确会炸的，单独列出来，失败信息能直接指出该删什么。 */
    private val forbidden = listOf("ScrollView", "HorizontalScrollView", "View", "Space", "include", "merge")

    private fun widgetLayouts(): List<File> {
        val dir = File(moduleRoot, "src/main/res/layout")
        return dir.listFiles { f -> f.name.startsWith("widget_") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            ?: emptyList()
    }

    /** 去掉注释，否则注释里提到的标签名会被误判。 */
    private fun stripComments(xml: String): String =
        Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL).replace(xml, "")

    /** 布局里出现的所有元素名（不含 ?xml 声明）。 */
    private fun tags(xml: String): List<String> =
        Regex("<([A-Za-z][A-Za-z0-9_.]*)")
            .findAll(stripComments(xml))
            .map { it.groupValues[1] }
            .toList()

    /** 括号配对算最大嵌套深度。 */
    private fun maxDepth(xml: String): Int {
        var depth = 0
        var deepest = 0
        Regex("<(/?)([A-Za-z][A-Za-z0-9_.]*)([^>]*)>").findAll(stripComments(xml)).forEach { m ->
            val closing = m.groupValues[1] == "/"
            val tail = m.groupValues[3].trimEnd()
            val selfClosing = tail.endsWith("/")
            when {
                closing -> depth = (depth - 1).coerceAtLeast(0)
                selfClosing -> deepest = maxOf(deepest, depth + 1)
                else -> {
                    depth++
                    deepest = maxOf(deepest, depth)
                }
            }
        }
        return deepest
    }

    @Test
    fun `widget layouts exist and are scanned`() {
        val files = widgetLayouts()
        assertTrue("应该能找到 widget_*.xml 布局", files.size >= 10)
    }

    @Test
    fun `every widget layout only uses RemoteViews supported views`() {
        val violations = mutableListOf<String>()
        widgetLayouts().forEach { file ->
            tags(file.readText()).forEach { tag ->
                val simple = tag.substringAfterLast('.')
                // 带包名的只可能是自定义 View 或 androidx 控件，RemoteViews 一律不支持
                val isCustom = tag.contains('.')
                if (isCustom || simple !in allowed) {
                    violations += "${file.name}: <$tag>"
                }
            }
        }
        assertTrue(
            "RemoteViews 只认带 @RemoteView 注解的类，下列用法会让桌面进程 inflate 失败，\n" +
                "用户看到的是系统提示「载入窗口小部件时出现问题」而 App 侧毫无异常：\n" +
                violations.joinToString("\n"),
            violations.isEmpty()
        )
    }

    @Test
    fun `scroll view is banned because it breaks widget inflation`() {
        val offenders = widgetLayouts().filter { file ->
            val clean = stripComments(file.readText())
            forbidden.any { Regex("<$it[\\s/>]").containsMatchIn(clean) }
        }.map { it.name }
        assertTrue(
            "这些组件布局用了 ScrollView / View / Space / include，桌面会加载失败：" +
                offenders.joinToString("、") +
                "。组件不能滚动，请改成按可见高度裁剪行数（WidgetKit.visibleRows）",
            offenders.isEmpty()
        )
    }

    @Test
    fun `widget layout nesting stays under the RemoteViews limit`() {
        // RemoteViews.MAX_NESTED_VIEWS = 10，addView 的嵌套深度超过会被拒绝
        val tooDeep = widgetLayouts().filter { maxDepth(it.readText()) > 10 }.map { it.name }
        assertTrue("嵌套超过 10 层会触发 MAX_NESTED_VIEWS 限制：" + tooDeep.joinToString("、"), tooDeep.isEmpty())
    }

    @Test
    fun `every widget provider self checks before writing to the host`() {
        listOf("Week", "Today", "Habit", "Heatmap", "Clock").forEach { name ->
            val code = src("widget/${name}WidgetProvider.kt")
            assertTrue("$name 必须走 WidgetKit.update 统一入口（内含 inflate 自检与降级）", code.contains("WidgetKit.update("))
        }
    }

    @Test
    fun `widget kit really inflates a remote views before trusting it`() {
        val kit = src("widget/WidgetKit.kt")
        assertTrue("必须在 App 进程内真的 inflate 一次", kit.contains("rv.apply(ctx, FrameLayout(ctx))"))
        assertTrue("自检失败要降级", kit.contains("degrade("))
        assertTrue("最差的兜底是系统布局，任何 ROM 都能 inflate", kit.contains("android.R.layout.simple_list_item_1"))
    }

    @Test
    fun `widget kit still avoids bitmaps`() {
        val kit = src("widget/WidgetKit.kt")
        // 回归守卫：位图会让 RemoteViews 超过 Binder 的 1MB 事务上限
        assertFalse("不得传位图", kit.contains("setImageViewBitmap"))
        assertFalse("不得运行时画位图", kit.contains("drawRoundRect"))
        assertTrue("圆角靠静态 drawable 染色", kit.contains("\"setColorFilter\""))
        assertTrue("隐藏用 INVISIBLE，GONE 会让格子塌陷", kit.contains("View.INVISIBLE"))
        assertFalse("不得用 GONE", kit.contains("View.GONE"))
    }
}
