package com.xm.habit.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue

/** 打卡颜色渐变：150ms 柔和过渡。 */
object AppAnim {
    const val CHECK_DURATION_MS = 150
    const val DIALOG_DURATION_MS = 200

    val checkTween = tween<Float>(durationMillis = CHECK_DURATION_MS)
    val dialogFadeIn: EnterTransition = fadeIn(animationSpec = tween(DIALOG_DURATION_MS))
    val dialogFadeOut: ExitTransition = fadeOut(animationSpec = tween(DIALOG_DURATION_MS))
}

/** 用 spring 动画平滑逼近目标 alpha，用于格子着色。 */
@Composable
fun animateCellAlpha(target: Float): Float =
    animateFloatAsState(
        targetValue = target,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "cellAlpha"
    ).value
