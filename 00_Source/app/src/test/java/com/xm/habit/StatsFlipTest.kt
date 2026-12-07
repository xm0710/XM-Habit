package com.xm.habit

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 统计页「卡片翻面」功能的回归守卫。
 *
 * 用户需求原文（2026-12-07）：
 * 「统计的卡面添加卡片翻面：点击卡片沿竖轴3D旋转切换正反两面。切换到反面时，卡片布满全屏展示，
 *   统计详细数值，点击正面即可翻回正面，旋转过程隐藏背面镜像」。
 *
 * 本工程没有 androidTest / Robolectric / Compose UI Test，UI 观感只能靠用户装机确认，
 * 所以这里用「源码级断言」把**最容易在重构中悄悄失效**的几条硬性约束钉死：
 *  1. 卡面可点（点击触发翻面）；
 *  2. 沿**竖轴**（Y 轴）3D 旋转 0°↔180°，有透视；
 *  3. 反面**布满全屏**，且横向落位按旋转轴做了补偿；
 *  4. 反面任意处点击 → 翻回正面（系统返回键同效）；
 *  5. 旋转过程**不出现背面镜像**（正面只在 0~90° 显示 + 反面自身再转 180° 抵消）；
 *  6. 本轮记录为新的 alpha 版本。
 */
class StatsFlipTest {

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
    private fun strings() = File(moduleRoot, "src/main/res/values/strings.xml").readText()
    private fun gradle() = File(moduleRoot, "build.gradle.kts").readText()

    private val stats: String get() = src("ui/StatsScreen.kt")

    // ---------- 1. 卡面可点，点击即翻面 ----------

    @Test
    fun `stats bank card front is clickable and triggers the flip`() {
        assertTrue("卡面提供 onCard 回调", stats.contains("onCard: (() -> Unit)?"))
        assertTrue("卡面本身可点", stats.contains("Modifier.clickable(onClick = onCard)"))
        assertTrue("卡面有无障碍描述", stats.contains("R.string.stats_flip_open"))
        assertTrue("列表把卡面点击接到翻面事件", stats.contains("onFlip = { onFlip(habit) }"))
        assertTrue("翻面层由 flippedId 驱动", stats.contains("flippedId"))
    }

    @Test
    fun `flipped card is hidden in the list to avoid double exposure`() {
        assertTrue("正在翻面的那张在列表里先藏掉", stats.contains("if (flippedId == habit.id) 0f else 1f"))
        // alpha=0 不会退出语义树，读屏仍会念到这张看不见的卡 —— 必须显式清掉
        assertTrue("正在翻面的卡片移出语义树", stats.contains("Modifier.clearAndSetSemantics { }"))
    }

    @Test
    fun `flip layer swallows touches so the list cannot be mis-triggered`() {
        assertTrue("翻面层吃掉空白处触摸", stats.contains("indication = null"))
        assertTrue("拦截层不进语义树（不造无名可双击节点）", stats.contains(".clearAndSetSemantics { }"))
    }

    @Test
    fun `tapping a heatmap cell on the back also flips back`() {
        assertTrue("点格子也翻回正面", stats.contains("HeatmapCard(cells = cells, selectedDate = null, onCellClick = { onFlipBack() })"))
    }

    // ---------- 2. 沿竖轴 3D 旋转 ----------

    @Test
    fun `flip rotates 180 degrees around the vertical axis in 3d`() {
        assertTrue("容器沿 Y 轴转 180°", stats.contains("rotationY = progress.value * 180f"))
        assertTrue("旋转轴落在卡面自己的竖直中线上", stats.contains("TransformOrigin(axisX / width, axisY / height)"))
        assertTrue("有相机距离（透视厚度感）", stats.contains("cameraDistance = 4f * width"))
    }

    @Test
    fun `flip keeps the card front in its original position`() {
        assertTrue("上报卡面屏幕矩形", stats.contains("onGloballyPositioned { onRect(it.boundsInRoot()) }"))
        assertTrue("正面放回原坐标", stats.contains(".offset { IntOffset((o?.left ?: 0f).roundToInt(), (o?.top ?: 0f).roundToInt()) }"))
        assertTrue("正面保持原尺寸", stats.contains("(o?.width ?: 0f).toDp()"))
    }

    // ---------- 3. 反面布满全屏 ----------

    @Test
    fun `flip back fills the whole screen`() {
        assertTrue("反面面板存在", stats.contains("FlipBackPanel("))
        assertTrue("反面铺满", stats.contains(".fillMaxSize()"))
        assertTrue("反面按旋转轴做横向补偿", stats.contains("val backShiftX = (2f * axisX - width).roundToInt()"))
        assertTrue("补偿量确实用在落位上", stats.contains(".offset { IntOffset(backShiftX, 0) }"))
    }

    @Test
    fun `flip back shows the detailed numbers`() {
        assertTrue("累计次数", stats.contains("StatTile(stringResource(R.string.stats_total_checks)"))
        assertTrue("当前连胜", stats.contains("StatTile(stringResource(R.string.stats_current_streak)"))
        assertTrue("最高连胜", stats.contains("StatTile(stringResource(R.string.stats_longest_streak)"))
        assertTrue("标题", stats.contains("R.string.stats_flip_title"))
    }

    // ---------- 4. 点击翻回正面 ----------

    @Test
    fun `tapping the back flips back to the front`() {
        assertTrue("反面点击回调存在", stats.contains("onFlipBack: () -> Unit"))
        assertTrue("整片可点", stats.contains("{ onFlipBack() }"))
        assertTrue("系统返回键 = 翻回正面", stats.contains("BackHandler { flipBack() }"))
        assertTrue("有翻回提示", stats.contains("R.string.stats_flip_hint"))
        assertTrue("翻回回调类型是 Unit（不是协程 Job）", stats.contains("val flipBack: () -> Unit = {"))
    }

    // ---------- 5. 旋转过程隐藏背面镜像 ----------

    @Test
    fun `rotation never shows a mirrored back face`() {
        // 正面只在 0~90° 可见，过了 90° 必须换成反面，否则会露出镜像的背面
        assertTrue("跨过 90° 才换面", stats.contains("derivedStateOf { progress.value > 0.5f }"))
        assertTrue("正面分支只在未翻面时渲染", stats.contains("if (!showBack)"))
        // 反面自身再转 180°，抵消容器旋转带来的镜像
        assertTrue("反面自身转 180° 抵消镜像", stats.contains("graphicsLayer { rotationY = 180f }"))
        assertTrue("正面与反面不同时渲染", stats.contains("} else {"))
    }

    // ---------- 文案与动效常量 ----------

    @Test
    fun `flip strings exist`() {
        listOf("stats_flip_open", "stats_flip_back", "stats_flip_title", "stats_flip_hint").forEach { key ->
            assertTrue("strings.xml 缺少 $key", strings().contains("name=\"$key\""))
        }
    }

    @Test
    fun `flip duration is a named constant`() {
        assertTrue("翻面时长集中管理", src("ui/Anim.kt").contains("const val CARD_FLIP"))
        assertTrue("页面用的是这个常量", stats.contains("AppAnim.CARD_FLIP"))
    }

    // ---------- 6. 记录为新的 alpha 版本 ----------

    @Test
    fun `this round is recorded as an alpha version`() {
        assertTrue("versionName 是 alpha 版本", gradle().contains("versionName = \"1.24 alpha 1\""))
        assertTrue("versionCode 递增", gradle().contains("versionCode = 50"))
        // alpha 版本名必须能被版本解析器认出来
        assertTrue(
            "alpha 版本名可解析",
            com.xm.habit.domain.UpdateChecker.parseVersionCode("1.24 alpha 1") > 0
        )
    }
}
