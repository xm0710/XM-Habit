package com.xm.habit

import androidx.compose.ui.unit.dp
import com.xm.habit.ui.concentric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 设计变量 + 本轮 UI 改造的回归测试。 */
class DesignSystemTest {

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

    // ---------- 设计变量 ----------

    @Test
    fun `size scale only uses four steps`() {
        val d = src("ui/Dimens.kt")
        assertTrue("16dp 档", d.contains("val x0 = 16.dp"))
        assertTrue("24dp 档", d.contains("val x1 = 24.dp"))
        assertTrue("32dp 档", d.contains("val x2 = 32.dp"))
        assertTrue("40dp 档", d.contains("val x3 = 40.dp"))
        assertTrue("触控热区下限（Material 无障碍 48dp）", d.contains("touch = 48.dp"))
    }

    @Test
    fun `spacing is a multiple of four`() {
        val d = src("ui/Dimens.kt")
        val values = Regex("""val x\d+ = (\d+)\.dp""").findAll(d).map { it.groupValues[1].toInt() }.toList()
        assertTrue("至少定义了 6 个间距档位", values.size >= 6)
        values.forEach { assertTrue("间距 $it 不是 4 的倍数", it % 4 == 0) }
    }

    @Test
    fun `concentric radius follows outer minus padding`() {
        assertEquals(12.dp, concentric(16.dp, 4.dp))
        assertEquals(8.dp, concentric(16.dp, 8.dp))
        // 内边距大于外圆角时归零，不出现负半径
        assertEquals(0.dp, concentric(12.dp, 20.dp))
    }

    // ---------- 全局主题文字色 ----------

    @Test
    fun `every palette defines its own text colors`() {
        val theme = src("ui/Theme.kt")
        val palettes = theme.substringAfter("val PALETTES = listOf(").substringBefore("\nfun palette")
        assertEquals("3 套主题各自定义 onSurface", 3, Regex("onSurface = Color\\(").findAll(palettes).count())
        assertEquals("3 套主题各自定义次要文字色", 3, Regex("onSurfaceMuted = Color\\(").findAll(palettes).count())
        assertEquals("3 套主题各自定义最弱文字色", 3, Regex("onSurfaceFaint = Color\\(").findAll(palettes).count())
        assertTrue("应用主题使用主题文字色", theme.contains("onSurface = p.onSurface"))
        assertTrue("次要文字走 onSurfaceVariant", theme.contains("onSurfaceVariant = p.onSurfaceMuted"))
        assertFalse("不再硬编码浅色主题文字", theme.contains("onSurface = Color(0xFF1B2226)"))
    }

    @Test
    fun `every palette defines surfaceVariant so cards are not purple gray`() {
        val theme = src("ui/Theme.kt")
        val palettes = theme.substringAfter("val PALETTES = listOf(").substringBefore("\nfun palette")
        // 不定义的话 MaterialTheme 会回落默认紫灰，暖白主题上铺出一片薰衣草色
        assertEquals("3 套主题各自定义容器色", 3, Regex("surfaceVariant = Color\\(").findAll(palettes).count())
        assertTrue("colorScheme 接上容器色", theme.contains("surfaceVariant = p.surfaceVariant"))
    }

    @Test
    fun `text colors go through the Tone layer instead of ad hoc alpha`() {
        val d = src("ui/Dimens.kt")
        listOf("strong", "muted", "faint", "hairline", "track").forEach {
            assertTrue("缺少语义色 $it", d.contains("val $it: Color"))
        }
        listOf("ui/HomeScreen.kt", "ui/TodayScreen.kt", "ui/StatsScreen.kt", "ui/SettingsScreen.kt").forEach { path ->
            assertFalse("$path 里仍有手写 onSurface 透明度", src(path).contains("onSurface.copy(alpha"))
        }
    }

    @Test
    fun `small hit targets are wrapped up to the touch minimum`() {
        val dim = src("ui/Dimens.kt")
        assertTrue("声明触控下限", dim.contains("val minTouchTarget = Size.touch"))
        assertTrue("问号热区套到下限", src("ui/HelpTip.kt").contains(".size(minTouchTarget)"))
        assertFalse("网格里不再有 22dp 齿轮热区", src("ui/HomeScreen.kt").contains(".size(22.dp)"))
        assertTrue("热力图格子放大", src("ui/StatsScreen.kt").contains(".size(18.dp)"))
    }

    @Test
    fun `habit editor guards destructive and unsaved actions`() {
        val editor = src("ui/HabitEditorScreen.kt")
        assertTrue("删除前二次确认", editor.contains("confirmDelete"))
        assertTrue("确认弹窗文案", editor.contains("R.string.delete_confirm_desc"))
        assertTrue("有改动时关闭要拦截", editor.contains("confirmClose"))
        assertTrue("方向选择有选中态", editor.contains("if (selected) MaterialTheme.colorScheme.primary else Color.Transparent"))
        assertTrue("名称留空置错误态", editor.contains("isError = nameTouched && name.isBlank()"))
        assertTrue("色板自动换行不裁切", editor.contains("FlowRow("))
    }

    // ---------- 小组件 ----------

    @Test
    fun `widget week list scrolls through a collection and today is capped`() {
        val weekLayout = res("layout/widget_week.xml")
        val todayLayout = res("layout/widget_today.xml")
        assertTrue("顶栏存在", weekLayout.contains("android:id=\"@+id/top_bar\""))
        // ScrollView 不在 RemoteViews 的 @RemoteView 白名单，用它桌面会 inflate 失败
        assertFalse("周组件不得用 ScrollView", weekLayout.contains("<ScrollView"))
        assertFalse("今日组件不得用 ScrollView", todayLayout.contains("<ScrollView"))

        val kit = src("widget/WidgetKit.kt")
        assertTrue("顶栏点击统一在 WidgetKit", kit.contains("setOnClickPendingIntent(R.id.top_bar"))

        val week = src("widget/WeekWidgetProvider.kt")
        val today = src("widget/TodayWidgetProvider.kt")
        assertTrue("周组件顶栏是周进度点", week.contains("WidgetKit.paintDots("))
        assertTrue("今日组件用统一顶栏", today.contains("WidgetKit.topBar("))

        // 周组件要能滚 → 只能是 collection（ListView + RemoteViewsService），这是唯一官方机制
        assertTrue("周组件列表是 ListView", weekLayout.contains("<ListView"))
        assertTrue("周组件挂远程适配器", week.contains("setRemoteAdapter(R.id.habit_list"))
        val svc = src("widget/WeekWidgetService.kt")
        assertTrue("数据源实现 RemoteViewsFactory", svc.contains("RemoteViewsService.RemoteViewsFactory"))
        assertTrue("列表项复用一行布局", svc.contains("R.layout.widget_week_row"))

        // 今日组件不滚，按实测高度裁剪行数
        assertTrue("今日组件往列表容器里加行", today.contains("rv.addView(R.id.list_container, row)"))
        assertTrue("今日组件按可见高度裁剪行数", today.contains("WidgetKit.visibleRows("))
        assertTrue("拉伸组件后要重算行数", today.contains("onAppWidgetOptionsChanged"))
    }

    @Test
    fun `widget typography follows the shared spec`() {
        assertTrue("格内标记 12sp", res("layout/widget_cell.xml").contains("android:textSize=\"12sp\""))
        assertTrue("习惯名 12sp", res("layout/widget_row_anchor.xml").contains("android:textSize=\"12sp\""))
        assertTrue("星期标签 10sp", res("layout/widget_day_label.xml").contains("android:textSize=\"10sp\""))
        val kit = src("widget/WidgetKit.kt")
        assertTrue("格子字号 12sp", kit.contains("COMPLEX_UNIT_SP, 12f"))
        assertTrue("统一尺寸常量", kit.contains("const val CELL_DP = 22"))
    }

    // ---------- 今日页滑块 ----------

    @Test
    fun `slider is always visible without expanding`() {
        val today = src("ui/TodayScreen.kt")
        assertTrue("每行直接渲染滑块", today.contains("SlideToConfirm("))
        assertFalse("不再需要点击展开", today.contains("expandedId"))
        assertTrue("滑块有完成反馈状态", today.contains("confirming"))
        assertTrue("完成后有触感反馈", today.contains("HapticFeedbackType"))
        assertTrue("完成后展示已完成文案", today.contains("R.string.slide_done"))
        assertTrue("到底部才确认", today.contains("maxOffset * 0.9f"))
    }

    // ---------- 统计页箭头位置 ----------

    @Test
    fun `stats arrow sits on the right side of card`() {
        val stats = src("ui/StatsScreen.kt")
        val contentIdx = stats.indexOf(".weight(1f)")
        val arrowIdx = stats.indexOf("contentDescription = arrowDesc")
        assertTrue("内容区在左", contentIdx > 0)
        assertTrue("箭头在内容区之后（即右侧）", arrowIdx > contentIdx)
        assertTrue("箭头仍是独立热区", stats.contains(".clickable(onClick = onOpen)"))
    }

    // ---------- 设置页 ----------

    @Test
    fun `settings rows use design tokens and vector icons`() {
        val s = src("ui/SettingsScreen.kt")
        assertTrue("统一图标容器尺寸", s.contains(".size(Size.x2)"))
        assertTrue("同心圆角", s.contains("concentric(Radius.lg, Space.x1)"))
        assertTrue("使用矢量图标", s.contains("Icons.Filled.Palette") && s.contains("Icons.Filled.ChevronRight"))
        assertTrue("分隔线与文字左对齐", s.contains("Space.x1 + Space.x3 + Size.x2 + Space.x3"))
    }

    // ---------- 习惯图标与应用名 ----------

    @Test
    fun `habit editor offers many icons`() {
        val editor = src("ui/HabitEditorScreen.kt")
        val block = editor.substringAfter("private val ICONS = listOf(").substringBefore(")\n")
        val count = Regex("\"[^\"]*\"").findAll(block).count()
        assertTrue("图标数量应不少于 40（实际 $count）", count >= 40)
        listOf("🚴", "💊", "📵", "🧩").forEach {
            assertTrue("缺少新增图标 $it", block.contains(it))
        }
        assertTrue("图标用自动换行网格", editor.contains("FlowRow("))
    }

    @Test
    fun `app name supports presets and custom in app label`() {
        val m = File(moduleRoot, "src/main/AndroidManifest.xml").readText()
        assertEquals("8 个桌面名称别名", 8, Regex("<activity-alias").findAll(m).count())
        listOf("AliasXm", "AliasCheckin", "AliasMyHabit").forEach {
            assertTrue("缺少别名 $it", m.contains("com.xm.habit.$it"))
        }
        assertTrue("别名表与清单一致", src("ui/AppAlias.kt").contains("AliasMyHabit"))
        assertTrue("应用内可自定义名称", src("data/Prefs.kt").contains("appDisplayName"))
        assertTrue("设置页可编辑自定义名称", src("ui/SettingsScreen.kt").contains("appDisplayName"))
    }

    @Test
    fun `staggered lists reveal later additions`() {
        // 首播错峰结束后新增习惯/完成项必须立即显示，不能被旧计数永久挡住
        val home = src("ui/HomeScreen.kt")
        val today = src("ui/TodayScreen.kt")
        assertTrue("首页首播结束后同步列表条数", home.contains("LaunchedEffect(entered, habits.size)"))
        assertTrue("首页按同步后的条数判定可见", home.contains("visible = index < visibleRows"))
        assertTrue("今日页首播结束后同步列表条数", today.contains("LaunchedEffect(doneEntered, done.size)"))
        assertTrue("今日页按同步后的条数判定可见", today.contains("visible = index < visibleDone"))
        assertFalse("不允许用 rememberSaveable 缓存首播标记", home.contains("entered by rememberSaveable"))
    }
}
