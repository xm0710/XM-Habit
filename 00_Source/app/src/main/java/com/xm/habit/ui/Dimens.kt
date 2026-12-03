package com.xm.habit.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 设计变量（Design Tokens）。
 *
 * 规范：
 * 1. 尺寸只用少量档位：16 / 24 / 32 / 40，同类图标与头像共用容器尺寸；
 * 2. 间距一律取 4 的倍数，同级元素等距；
 * 3. 圆角同心：内圆角 = max(0, 外圆角 - 内边距)；
 * 4. 同级元素共用一条左对齐线，行内图标对齐文字首行的垂直中心。
 *
 * 偏离规范的旧值统一归到最近档位，新代码一律引用这里的常量。
 */
object Size {
    /** 16dp：小图标、角标、细线容器 */
    val x0 = 16.dp

    /** 24dp：行内图标、标准图标容器 */
    val x1 = 24.dp

    /** 32dp：强调图标、色块、小方块 */
    val x2 = 32.dp

    /** 40dp：头像、主按钮、可点热区下限 */
    val x3 = 40.dp

    /** 触控热区最小边长：Material 无障碍下限 48dp。 */
    val touch = 48.dp

    /** 卡片圆角 20dp / 按钮圆角 14dp（apple-design 统一层级）。 */
    val cardRadius = 20.dp
    val buttonRadius = 14.dp
}

object Space {
    val none = 0.dp
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x8 = 32.dp
    val x10 = 40.dp

    /** 屏幕左右安全边距 */
    val screenH = 16.dp
}

object Radius {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp

    /** 胶囊：取足够大的值即可 */
    val pill = 999.dp
}

/**
 * 语义文字色与线条色。
 *
 * 规范：文字只用三档，**不要在调用点再手写 alpha**——
 * 之前 `onSurface.copy(alpha = 0.35~0.6f)` 散落 23 处，导致每套主题的对比度各说各话。
 *
 * - [strong]  正文、标题：用 onSurface
 * - [muted]   说明、副标题、单位：用 onSurfaceVariant（每套主题都配到 ≥4.5:1）
 * - [faint]   极次要（禁用态、未来日期）：仅在 muted 不够收敛时使用
 * - [hairline] 分隔线、描边
 * - [track]   进度条/滑轨底色
 */
object Tone {
    val strong: Color
        @Composable get() = MaterialTheme.colorScheme.onSurface

    val muted: Color
        @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

    /** 极次要（禁用态、未来日期、辅助说明）：每套主题单独配，保证 ≥4.5:1 */
    val faint: Color
        @Composable get() = LocalPalette.current.onSurfaceFaint

    val hairline: Color
        @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    val track: Color
        @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
}

/** 同心圆角：内圆角 = max(0, 外圆角 - 内边距)。嵌套卡片必须用它算内层。 */
fun concentric(outer: Dp, padding: Dp): Dp = (outer - padding).coerceAtLeast(0.dp)

/** 触控目标：给小于 40dp 的可点元素套一层，保证热区不小于 [Size.touch]。 */
val minTouchTarget = Size.touch
