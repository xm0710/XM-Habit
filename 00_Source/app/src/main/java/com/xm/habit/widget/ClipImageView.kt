package com.xm.habit.widget

import android.content.Context
import android.graphics.Outline
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.RemoteViews

/**
 * 圆角裁剪 ImageView —— 修「小组件上布料多出来一块」。
 *
 * 根因：layer-list 里的 `<bitmap>` 平铺层（磨砂的粗颗粒/细噪）**不会被列表项的
 * 圆角 shape 裁剪**，纹理是方形的，从 20dp 圆角卡片外露出一截——用户看到的
 * 「布料多出来一块」。shape（蒙版/高光）自带 corners 没这个问题，bitmap 没有。
 *
 * 解法：outline 裁剪。给这个 ImageView 一个 20dp 圆角的 outline（与卡片 drawable
 * 的 corners 一致），clipToOutline = true 后自己的 src（含 bitmap 平铺层）会被
 * 圆角裁掉。API 21+ 全版本可用，不依赖 RemoteViews 的运行时方法。
 *
 * 为什么自定义 View 在 AppWidget 里合法：RemoteViews 的白名单检查针对的是
 * **没有 @RemoteView 注解**的类（ScrollView / View / Space 因此被拒，桌面进程
 * 抛 InflateException——v1.16.0 beta 4/5 加载失败的真因）。带上 @RemoteView
 * 注解 + (Context, AttributeSet) 构造器即可在桌面进程反射创建。
 */
@RemoteViews.RemoteView
class ClipImageView(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {

    /** 与 widget_card_frosted / widget_card_stroke 的 corners 保持一致：20dp。 */
    private val radiusPx = 20f * resources.displayMetrics.density

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                // 每次布局变化都会回调，读当前尺寸即可
                outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
            }
        }
    }
}
