package com.xm.habit.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * 动效语言（v1.21 起）。
 *
 * 依据：apple-design（WWDC 2018《Designing Fluid Interfaces》17 原则）+ impeccable animate/native。
 * 落地到 Compose 的现实边界：本工程无第三方弹簧库，Compose `spring` 天然从当前值起步、
 * 可被新目标打断，满足「可中断 / 从当前值起步」；但 Compose spring **不能注入初速度**，
 * 「速度交接」用两种方式逼近：
 *  - 通用交互：松手时把末段速度换算成「弹簧刚度微调」，让快甩更快落位（`velocitySpec`）；
 *  - 需要真正速度的滑动确认（TodayScreen）：用 `Animatable.animateTo(initialVelocity=)`。
 *
 * 所有时长/弹簧集中在此，禁止在页面里写死数字。
 */
object AppAnim {
    // 兼容旧守卫测试的历史 token（新代码用下方语义化常量）
    const val CHECK_DURATION_MS = 150
    const val DIALOG_DURATION_MS = 200

    // ---- 时长（ms）----
    const val INSTANT = 100          // 即时反馈上限：按下缩放
    const val PRESS = 100            // 按下回弹
    const val CHECK_PATH = 250       // 对勾路径绘制
    const val CHECK_TINT = 300       // 打卡行背景色过渡
    const val COUNT = 400            // 数字滚动
    const val PROGRESS = 500         // 进度条
    const val PAGE = 280             // 页面/面板转场
    const val CARD_FLIP = 520        // 统计卡 3D 翻面（0° ↔ 180°，要有厚度感就不能太快）
    const val ROW = 300              // 列表项进入
    const val STAGGER = 40           // 错峰步进
    const val CHART_GROW = 800       // 柱状图首次生长
    const val REDUCED = 150          // 降级淡入淡出

    const val MAX_STAGGER_ITEMS = 8  // 错峰最多累加 8 项

    // ---- 弹簧 ----
    /** 页面/列表/位移：临界阻尼，无回弹。 */
    val page = spring<Float>(dampingRatio = 1.0f, stiffness = 400f)
    /** 卡片按下：轻微回弹。 */
    val card = spring<Float>(dampingRatio = 0.8f, stiffness = 400f)
    /** 按钮按下：轻微回弹、更硬。 */
    val button = spring<Float>(dampingRatio = 0.8f, stiffness = 700f)
    /** 打卡成功：明显弹跳。 */
    val check = spring<Float>(dampingRatio = 0.6f, stiffness = 400f)
    /** TAB 指示器：接近临界、微弹，约 280ms。 */
    val tab = spring<Float>(dampingRatio = 0.85f, stiffness = 400f)

    val fastOutSlowIn = FastOutSlowInEasing

    // ---- 转场 ----
    /** 位移量：整屏宽（用户拍板「保持方向改整屏滑动」），方向语义不变。 */
    fun enterHorizontal(width: Int, forward: Boolean): EnterTransition =
        slideInHorizontally(initialOffsetX = { if (forward) width else -width }) +
            fadeIn(animationSpec = tween(PAGE, easing = fastOutSlowIn))

    fun exitHorizontal(width: Int, forward: Boolean): ExitTransition =
        slideOutHorizontally(targetOffsetX = { if (forward) -width else width }) +
            fadeOut(animationSpec = tween(PAGE, easing = fastOutSlowIn))

    fun enterVerticalUp(): EnterTransition =
        slideInVertically(initialOffsetY = { 16.dp.value.toInt() }) +
            fadeIn(animationSpec = tween(ROW, easing = fastOutSlowIn))

    /** 降级：只淡入淡出，零位移（系统「移除动画」）。 */
    val fadeOnlyIn: EnterTransition = fadeIn(animationSpec = tween(REDUCED))
    val fadeOnlyOut: ExitTransition = fadeOut(animationSpec = tween(REDUCED))
}

/**
 * 柱状 / 进度条的生长进度（0 → target）。
 *
 * 用户要求「只要是有柱状图的地方，都要带上柱状图生长的微动画」——所以做成公用件：
 *  - 首次进入组合：从 0 长到目标值，[AppAnim.CHART_GROW] 800ms，多根条按 [index] 错峰 40ms（封顶 8 项）；
 *  - 之后数据变化：只在两个目标值之间平滑过渡，**不重播**生长（否则每打一次卡都"重新长一遍"，很吵）；
 *  - 「系统移除动画」：退化成 [AppAnim.REDUCED] 的即时过渡。
 *
 * 实现要点：`grown` 只翻一次车（false→true），目标值再变也不回 0。
 */
@Composable
fun barGrowProgress(target: Float, index: Int = 0): Float {
    var grown by remember { mutableStateOf(false) }
    val reduced = LocalMotion.current.reduced
    LaunchedEffect(Unit) {
        if (!reduced) kotlinx.coroutines.delay(staggerDelayMs(index, reduced).toLong())
        grown = true
    }
    val effective = if (grown) target.coerceIn(0f, 1f) else 0f
    return animateFloatAsState(
        targetValue = effective,
        animationSpec = if (reduced) tween(AppAnim.REDUCED)
        else tween(AppAnim.CHART_GROW, easing = AppAnim.fastOutSlowIn),
        label = "barGrow"
    ).value
}

/**
 * 系统「移除动画 / 动画时长缩放」状态；Compose 动画自己不读它，必须显式传。
 */
@Stable
data class MotionPrefs(val reduced: Boolean, val durationScale: Float) {
    /** 把时长换算成系统缩放后的值（系统设为 0 时直接最小帧）。 */
    fun ms(base: Int): Int = if (reduced) AppAnim.REDUCED else (base * durationScale).toInt().coerceAtLeast(1)
}

val LocalMotion = staticCompositionLocalOf { MotionPrefs(false, 1f) }

/** 读系统 ANIMATOR_DURATION_SCALE；0 = 用户开了「移除动画」。 */
fun readMotionPrefs(context: Context): MotionPrefs = runCatching {
    val scale = Settings.Global.getFloat(
        context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    )
    MotionPrefs(reduced = scale == 0f, durationScale = scale.coerceIn(0f, 2f))
}.getOrDefault(MotionPrefs(false, 1f))

/** 按当前 MotionPrefs 选择弹簧：移除动画时改成瞬时（用极硬弹簧近似）。 */
@Composable
fun motionSpring(base: androidx.compose.animation.core.SpringSpec<Float>) =
    if (LocalMotion.current.reduced) spring<Float>(dampingRatio = 1f, stiffness = 2000f) else base

/**
 * 滚动联动进度 0→1：0～120dp 区间内由滚动偏移直接映射，全程不用 animate（零延迟）。
 * 用 derivedStateOf 保证只有跨阈值才重组。
 */
@Composable
fun scrollLinkProgress(scrollState: androidx.compose.foundation.ScrollState): Float {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thresholdPx = with(density) { 120.dp.toPx() }
    val derived = remember(scrollState) {
        androidx.compose.runtime.derivedStateOf {
            (scrollState.value.toFloat() / thresholdPx).coerceIn(0f, 1f)
        }
    }
    return derived.value
}

/**
 *列表首次进入错峰：第 index 项延迟 min(index, 8)*40ms，之后不再累加。
 * 只在首次进入生效（调用方用 rememberSaveable 标记「已播过」），返回页面不重播。
 */
@Composable
fun staggerDelayMs(index: Int): Int = staggerDelayMs(index, LocalMotion.current.reduced)

/** 纯函数版：供 LaunchedEffect 等非 Composable 上下文调用。 */
fun staggerDelayMs(index: Int, reduced: Boolean): Int =
    if (reduced) 0 else minOf(index, AppAnim.MAX_STAGGER_ITEMS) * AppAnim.STAGGER

/** 按下缩放 0.96，松手回弹；手指移出热区立刻恢复。 */
fun Modifier.pressScale(
    enabled: Boolean = true,
    scale: Float = 0.96f,
    interactionSource: MutableInteractionSource? = null
): Modifier = composed {
    if (!enabled) this@composed
    else {
        val source = interactionSource ?: remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val target = if (pressed) scale else 1f
        val animated by animateFloatAsState(
            targetValue = target,
            animationSpec = if (LocalMotion.current.reduced)
                spring(dampingRatio = 1f, stiffness = 2000f)
            else AppAnim.button,
            label = "pressScale"
        )
        this@composed.graphicsLayer {
            scaleX = animated
            scaleY = animated
        }
    }
}

/**
 * 速度采样：把一串 (位置, 时间) 压成单次甩动速度（px/s）。
 * 供需要速度交接的组件（TodayScreen 滑动确认、底部面板）在松手时调用。
 */
@Stable
class VelocityTracker {
    private var lastX = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var vx = 0f
    private var vy = 0f

    fun add(x: Float, y: Float, t: Long) {
        if (lastT != 0L && t > lastT) {
            val dt = (t - lastT).coerceAtLeast(1L)
            vx = (x - lastX) * 1000f / dt
            vy = (y - lastY) * 1000f / dt
        }
        lastX = x; lastY = y; lastT = t
    }

    fun velocityX() = vx
    fun velocityY() = vy
    fun reset() { lastT = 0L; vx = 0f; vy = 0f }
}

/** 保留：格子 alpha 动画改走 animateCellAlphaWithMotion（带 reduced motion 分支）。 */
@Composable
fun animateCellAlpha(target: Float): Float = animateCellAlphaWithMotion(target)

@Composable
fun animateCellAlphaWithMotion(target: Float): Float = animateFloatAsState(
    targetValue = target,
    animationSpec = if (LocalMotion.current.reduced) spring(1f, 2000f) else AppAnim.card,
    label = "cellAlpha"
).value

/**
 * 对勾路径进度 0→1（250ms 逐步画出，reduced motion 下 150ms 淡入）。
 * 用 animateFloatAsState 而非固定时长动画：中途 target 反转会从当前值平滑回退（可中断）。
 */
@Composable
fun checkMarkProgress(visible: Boolean): Float = animateFloatAsState(
    targetValue = if (visible) 1f else 0f,
    animationSpec = if (LocalMotion.current.reduced)
        tween(AppAnim.REDUCED, easing = FastOutSlowInEasing)
    else tween(AppAnim.CHECK_PATH, easing = FastOutSlowInEasing),
    label = "checkPath"
).value
