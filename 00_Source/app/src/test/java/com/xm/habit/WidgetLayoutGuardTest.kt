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
        // 注意：不许自定义 View！@RemoteView 注解的 ClipImageView 在小米/VIVO
        // 桌面上都无法创建（反射失败 = 整组件 InflateException），已改烘焙位图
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
                // 带包名的（自定义 View 或 androidx 控件）RemoteViews 一律不支持：
                // v1.20.0 的 ClipImageView 实机验证过，小米/VIVO 桌面都拒绝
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
    fun `every widget provider recounts rows when resized`() {
        // 行数、字号都是按 OPTION_APPWIDGET_MIN_HEIGHT 算的。少写 onAppWidgetOptionsChanged，
        // 表现就是「用户把组件拉高了，里面还是原来那么几行」——而且完全不报错。
        listOf("Week", "Today", "Habit", "Heatmap", "Clock").forEach { name ->
            val code = src("widget/${name}WidgetProvider.kt")
            assertTrue("$name 必须在缩放后重算", code.contains("override fun onAppWidgetOptionsChanged("))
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
    fun `week header stays column aligned with the cell row`() {
        // 表头写在 widget_week.xml，格子写在 widget_week_row.xml —— 两处独立的
        // weight + marginEnd。任何一处单独改动都会让表头相对格子逐列偏移。
        val head = File(moduleRoot, "src/main/res/layout/widget_week.xml").readText()
        val row = File(moduleRoot, "src/main/res/layout/widget_week_row.xml").readText()

        val headLabels = Regex("@\\+id/h[1-7]\"").findAll(head).count()
        val cells = Regex("@\\+id/c[1-7]_root\"").findAll(row).count()
        assertTrue("表头应有 7 个标签，实际 $headLabels", headLabels == 7)
        assertTrue("格子应有 7 个，实际 $cells", cells == 7)

        val gap = "android:layout_marginEnd=\"3dp\""
        assertTrue("表头标签间距必须是 3dp", head.contains(gap))
        assertTrue("格子间距必须是 3dp（与表头一致）", row.contains(gap))
        assertTrue("表头标签要 weight 均分", Regex("android:layout_weight=\"1\"").findAll(head).count() >= 7)
    }

    @Test
    fun `collection row clicks go through template and fill in intent`() {
        // ListView 的 item 会复用，直接 setOnClickPendingIntent 会让 view id 互相覆盖，
        // 表现是「只有部分格子能点」或「点了打错的习惯」。
        val kit = src("widget/WidgetKit.kt")
        assertTrue("模板 PendingIntent 必须 FLAG_MUTABLE，否则收不到 fillIn", kit.contains("PendingIntent.FLAG_MUTABLE"))
        assertTrue("每格用 fillInIntent 传数据", kit.contains("setOnClickFillInIntent"))

        val week = src("widget/WeekWidgetProvider.kt")
        assertTrue("列表必须挂点击模板", week.contains("setPendingIntentTemplate"))

        val factory = src("widget/WeekWidgetService.kt")
        assertFalse("item 内不得直接绑 PendingIntent", factory.contains("rv.setOnClickPendingIntent("))
    }

    @Test
    fun `week list service is declared so the launcher can bind it`() {
        val manifest = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertTrue("必须声明 WeekWidgetService", manifest.contains("WeekWidgetService"))
        // 桌面进程自己 bindService，exported=false 会绑不上，列表直接空白
        assertTrue(
            "RemoteViewsService 必须 exported=true",
            Regex("WeekWidgetService[\\s\\S]{0,200}?android:exported=\"true\"").containsMatchIn(manifest)
        )
        // 安全性靠这个权限兜底（signature|privileged，只有系统应用持有）
        assertTrue("必须用 BIND_REMOTEVIEWS 保护", manifest.contains("android.permission.BIND_REMOTEVIEWS"))
    }

    @Test
    fun `done cells use pre-tinted drawables instead of color filters`() {
        // 用户机上 setColorFilter 染白色 shape 明显没生效，完成格和空格一个颜色、
        // 白勾压在浅灰底上看不见。现在完成格走「预置色板图 + setImageViewResource」。
        val kit = src("widget/WidgetKit.kt")
        assertTrue("完成格直接切色板图", kit.contains("setImageViewResource(DONE_FILL[i], tileFor(habitColor))"))
        assertTrue("8 个色板映射齐全", kit.contains("R.drawable.widget_tile_8"))
        assertTrue("按底色亮度选勾色", kit.contains("fun markOn("))
        (1..8).forEach {
            assertTrue("色板图 widget_tile_$it 必须存在", File(moduleRoot, "src/main/res/drawable/widget_tile_$it.xml").exists())
        }
        // 完成层必须和浅灰底分开两个 ImageView：setImageViewResource 会让 ImageView
        // 把缓存的 mColorFilter 重新套到新图上，共用一层会互相污染
        val row = File(moduleRoot, "src/main/res/layout/widget_week_row.xml").readText()
        assertTrue("每格有独立的完成图层", row.contains("@+id/c7_done"))
        assertTrue("完成图层与浅灰底分层", row.contains("@+id/c7_fill"))
    }

    @Test
    fun `week kit still avoids bitmaps`() {
        val kit = src("widget/WidgetKit.kt")
        // 回归守卫：位图会让 RemoteViews 超过 Binder 的 1MB 事务上限。
        // 受控例外：玻璃/磨砂背景整卡一张烘焙位图，尺寸由 GlassBackdrop 双封顶
        // （长边 480px、总像素 15 万 ≈ 600KB），且带缓存不重复烘焙。
        assertTrue(
            "setImageViewBitmap 只允许玻璃+磨砂烘焙两处",
            Regex("setImageViewBitmap").findAll(kit).count() == 2
        )
        assertTrue(
            "烘焙失败有静态 drawable 降级",
            Regex("""paintFrostedFallback[\s\S]*?setImageViewResource\(R\.id\.card_frosted, R\.drawable\.widget_card_frosted\)""").find(kit) != null
        )
        assertTrue("玻璃位图由 GlassBackdrop 控制尺寸", kit.contains("GlassBackdrop.backdrop"))
        assertTrue("磨砂位图由 GlassBackdrop.frost 烘焙", kit.contains("GlassBackdrop.frost"))
        assertFalse("不得运行时画位图", kit.contains("drawRoundRect"))
        assertTrue("圆角靠静态 drawable 染色", kit.contains("\"setColorFilter\""))
        assertTrue("隐藏用 INVISIBLE，GONE 会让格子塌陷", kit.contains("View.INVISIBLE"))
        assertFalse("不得用 GONE", kit.contains("View.GONE"))
    }

    @Test
    fun `week header and date stay small to leave room for habits`() {
        val week = File(moduleRoot, "src/main/res/layout/widget_week.xml").readText()
        // 用户要求：部件日期与周一/周二表头字体收小，垂直空间让给下面的习惯列表。
        assertTrue("日期范围 10sp", week.contains("android:textSize=\"10sp\""))
        // 表头 7 个 TextView 必须是 9sp、行高 14dp，且仍与格子同构（weight + marginEnd）
        // 截到习惯列表为止：表头里现在嵌了吃豆人（FrameLayout + 注释），
        // 用 "<!--" 当右边界会在第一条注释处截断，把 7 个星期标签全排除在外。
        val head = week.substringAfter("android:id=\"@+id/head_row\"").substringBefore("android:id=\"@+id/habit_list\"")
        assertTrue("星期表头 9sp（7 个）", Regex("android:textSize=\"9sp\"").findAll(head).count() == 7)
        assertTrue("表头行高 14dp（7 个）", Regex("android:layout_height=\"14dp\"").findAll(head).count() == 7)
        assertTrue("表头仍均分", head.contains("android:layout_weight=\"1\""))
        assertTrue("表头仍与格子对齐", head.contains("android:layout_marginEnd=\"3dp\""))
        // 习惯列表必须吃掉剩余高度
        assertTrue("习惯列表占满剩余空间", week.contains("android:layout_weight=\"1\""))
        // 阈值与表头行高同步下调
        val provider = src("widget/WeekWidgetProvider.kt")
        assertTrue("表头隐藏阈值已下调", provider.contains("MIN_WITH_HEADER_DP = 106"))
    }
}
