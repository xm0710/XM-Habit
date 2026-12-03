package com.xm.habit.widget

import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 「玻璃（壁纸）」背景的烘焙管线 —— 静态版动态玻璃（方案 A，见 01_Analysis/glass-feasibility.md）。
 *
 * 管线（App 侧一次性执行，缓存到 filesDir）：
 *   读壁纸 → 按组件宽高比居中裁剪 → 降采样 → StackBlur 预模糊
 *   → 16% 白蒙层 → ±4% 极细噪点 → 边缘 SDF 折射 + RGB 色散 → 顶部高光 → 圆角 alpha → PNG
 *
 * 硬边界：RemoteViews 拿不到桌面滚动偏移（任何桌面都不向第三方提供该信号），
 * 所以壁纸不会跟着桌面横移——这是安装包层面的物理边界，不是实现取舍。
 * 最接近的近似就是这里的静态烘焙，加上两个重烘焙钩子：
 *   - 换壁纸：缓存键含壁纸 id，id 变了自动重烘焙
 *   - 调尺寸：缓存键含组件尺寸，onAppWidgetOptionsChanged 重新渲染时按新宽高比重裁
 *
 * 与 WidgetKit 头注释「不传位图」的关系：那条铁律针对的是网格小格
 * （几十张小图加起来超 Binder 1MB 事务上限）。玻璃/磨砂背景是唯一有意控制的例外——
 * 单张图烘焙尺寸封顶 [MAX_PIXELS]（≈600KB ARGB），事务安全余量充足。
 *
 * [frost] 磨砂烘焙：同一套尺寸/圆角管线，内容换成喷砂纹理 + 白蒙层 + 细噪，
 * 不读壁纸、无 ROM 限制。它的存在意义不止观感——v1.20.0 的 ClipImageView
 * 自定义 View 在小米/VIVO 桌面都无法创建（@RemoteView 注解并不能保证 OEM 桌面
 * 买账，反射失败 = 整个组件 InflateException），烘焙位图 + 系统 ImageView 是
 * 全桌面兼容的唯一解，同时根治 layer-list bitmap 不被圆角裁剪的「布料溢出」。
 *
 * 失败降级：读不到壁纸（ROM 限制/无壁纸）或任何一步异常都返回 null，
 * shell() 会退回静态 drawable，绝不白屏。
 */
object GlassBackdrop {

    /** 烘焙图最长边（px）。480×~300 ARGB ≈ 550KB，低于 Binder 1MB 上限。 */
    private const val MAX_W = 480

    /**
     * 烘焙图总像素上限（≈ 600KB ARGB）。防止方形/正组件拼出 480×480 = 921KB
     * 逼近 Binder 上限——RemoteViews 事务是全量序列化，必须留足余量。
     */
    private const val MAX_PIXELS = 150_000

    /** 白蒙层 16%（豆包定义 12%~20% 的基准值）。 */
    private const val MASK = 0.16f

    /** 预模糊盒式模糊半径（烘焙图上）。降采样后再放大，视觉半径 ≈ 定义的 1.5~3px。 */
    private const val BLUR_RADIUS = 2

    /** 折射/色散作用带（烘焙 px）：只在边缘、中心平整。 */
    private const val EDGE_BAND = 14f

    /** 边缘折射位移上限（烘焙 px，豆包定义 1.0~2.2px 按缩放折算）。 */
    private const val REFRACT = 1.8f

    /** RGB 色散幅度（烘焙 px，红向外 / 蓝向内，豆包定义 0.4~0.8px）。 */
    private const val DISPERSION = 0.7f

    /** 极细噪点幅度 ±5/255 ≈ 4%（豆包定义 3%~6%）。灰度噪点，不偏色。 */
    private const val NOISE = 5

    /** 顶部高光加亮峰值（0.5~1px 高光带在烘焙图上的柔和版）。 */
    private const val HIGHLIGHT = 38

    /** 圆角半径（dp），与卡片 drawable 的 corners 一致。 */
    private const val CORNER_DP = 20f

    /** 缓存保留数量（换壁纸/改尺寸会不断产生新文件）。 */
    private const val CACHE_KEEP = 10

    /** 拿不到组件尺寸时的兜底（≈ 4×3 桌面格）。 */
    private const val FALLBACK_W = 250
    private const val FALLBACK_H = 155

    /**
     * 取该组件的玻璃背景位图。命中缓存直接解码返回；未命中读壁纸烘焙。
     *
     * @param widgetId 组件 id；传 -1（局部刷新等拿不到 id 的场景）时复用最近一次
     *                 的烘焙结果——组件尺寸没变，背景不该变。
     */
    fun backdrop(context: Context, widgetId: Int): Bitmap? = runCatching {
        val wm = WallpaperManager.getInstance(context)
        val dir = File(context.filesDir, "glass").apply { mkdirs() }
        val wallId = wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
        val (wDp, hDp) = sizeDp(context, widgetId)
        val cache = File(dir, "w${wallId}_${wDp}x${hDp}.png")

        decode(cache)?.let { return@runCatching it }
        if (widgetId < 0) {
            // 局部刷新（打卡后顶栏更新）：组件尺寸未知，直接复用最近烘焙的玻璃图。
            // 只认本模式前缀：frost 与 glass 共目录，捡错了会张冠李戴。
            dir.listFiles { f -> f.name.startsWith("w") }?.maxByOrNull { it.lastModified() }
                ?.let { return@runCatching decode(it) }
        }

        // getWallpaper() 是隐藏 API，公开版是 getDrawable(which)（返回 BitmapDrawable）
        val drawable = wm.getDrawable(WallpaperManager.FLAG_SYSTEM)
            ?: return@runCatching null
        val wall = (drawable as? BitmapDrawable)?.bitmap
            ?: Bitmap.createBitmap(
                drawable.intrinsicWidth.coerceAtLeast(1),
                drawable.intrinsicHeight.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            ).also { canvas ->
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(Canvas(canvas))
            }
        val baked = bake(context, wall, wDp, hDp)
        save(cache, baked)
        prune(dir)
        baked
    }.getOrNull()

    /**
     * 取该组件的磨砂背景位图：喷砂纹理 + 白蒙层 + 细噪 + 圆角 alpha，不读壁纸。
     * 缓存键只有尺寸（纹理固定），与玻璃共用缓存目录、共用清理策略。
     */
    fun frost(context: Context, widgetId: Int): Bitmap? = runCatching {
        val dir = File(context.filesDir, "glass").apply { mkdirs() }
        val (wDp, hDp) = sizeDp(context, widgetId)
        val cache = File(dir, "frost_${wDp}x${hDp}.png")

        decode(cache)?.let { return@runCatching it }
        if (widgetId < 0) {
            // 局部刷新：组件尺寸未知，复用最近烘焙的磨砂图（只认本模式前缀）
            dir.listFiles { f -> f.name.startsWith("frost_") }?.maxByOrNull { it.lastModified() }
                ?.let { return@runCatching decode(it) }
        }
        val baked = bakeFrost(context, wDp, hDp)
        save(cache, baked)
        prune(dir)
        baked
    }.getOrNull()

    // ---------- 尺寸与缓存 ----------

    private fun sizeDp(context: Context, widgetId: Int): Pair<Int, Int> {
        if (widgetId >= 0) {
            val o = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            if (w > 0 && h > 0) return w to h
        }
        return FALLBACK_W to FALLBACK_H
    }

    /**
     * 按 dp 尺寸算烘焙图 px（长边 [MAX_W] + 总像素 [MAX_PIXELS] 双封顶）。
     * 玻璃与磨砂共用，保证缓存键一致、事务体积一致。
     */
    private fun bakeSize(wDp: Int, hDp: Int): Pair<Int, Int> {
        val aspect = wDp.toFloat() / hDp.coerceAtLeast(1)
        var bw = if (aspect >= 1f) MAX_W else (MAX_W * aspect).roundToInt()
        var bh = if (aspect >= 1f) (MAX_W / aspect).roundToInt() else MAX_W
        bw = bw.coerceAtLeast(80)
        bh = bh.coerceAtLeast(80)
        if (bw.toLong() * bh > MAX_PIXELS) {
            val k = sqrt(MAX_PIXELS.toFloat() / (bw.toLong() * bh))
            bw = (bw * k).roundToInt().coerceAtLeast(80)
            bh = (bh * k).roundToInt().coerceAtLeast(80)
        }
        return bw to bh
    }

    /** 圆角半径换算：dp → 当前烘焙图上的 px。 */
    private fun cornerPx(context: Context, wDp: Int, bw: Int): Float {
        val density = context.resources.displayMetrics.density
        val scale = bw / (wDp * density).coerceAtLeast(1f)
        return (CORNER_DP * density * scale).coerceIn(8f, 64f)
    }

    /** 圆角 alpha 烘进位图（DST_IN）：根治 layer-list bitmap 不被圆角裁剪的溢出。 */
    private fun applyCornerAlpha(bmp: Bitmap, corner: Float) {
        val mask = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        Canvas(mask).drawRoundRect(
            RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()), corner, corner,
            Paint().apply { isAntiAlias = true; color = Color.BLACK }
        )
        Canvas(bmp).drawBitmap(
            mask, 0f, 0f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
        )
        mask.recycle()
    }

    /**
     * 磨砂烘焙：纹理平铺（BitmapShader）→ 60% 白蒙层 → 细噪平铺 → 顶部高光 → 圆角 alpha。
     * 配方与旧 widget_card_frosted drawable 对齐（蒙版 70%→60% 是 v2 调过的浓度）。
     */
    private fun bakeFrost(context: Context, wDp: Int, hDp: Int): Bitmap {
        val (bw, bh) = bakeSize(wDp, hDp)
        val density = context.resources.displayMetrics.density
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // 喷砂粗颗粒 + 细噪底味，两张纹理平铺（shader REPEAT 免手写循环）
        fun tile(resId: Int) {
            val tex = BitmapFactory.decodeResource(context.resources, resId)
                ?: return
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(tex, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            canvas.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), paint)
        }
        tile(com.xm.habit.R.drawable.widget_frost_grain)
        // 白蒙层压在纹理上（old drawable 的 #B3FFFFFF → v2 的 60%）
        canvas.drawColor(0x99FFFFFF.toInt())
        tile(com.xm.habit.R.drawable.widget_noise)

        // 顶部高光带（old drawable 的 #3CFFFFFF 渐变）
        val hiBand = (bh * 0.25f).roundToInt().coerceAtLeast(1)
        val hiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, hiBand.toFloat(),
                0x3CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, bw.toFloat(), hiBand.toFloat(), hiPaint)

        applyCornerAlpha(bmp, cornerPx(context, wDp, bw))
        return bmp
    }

    private fun decode(f: File): Bitmap? =
        if (f.exists()) BitmapFactory.decodeFile(f.path) else null

    private fun save(f: File, bmp: Bitmap) {
        runCatching {
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** 缓存只留最新 [CACHE_KEEP] 份，防止换几次壁纸就把 filesDir 撑爆。 */
    private fun prune(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(CACHE_KEEP).forEach { it.delete() }
    }

    // ---------- 烘焙 ----------

    private fun bake(context: Context, wall: Bitmap, wDp: Int, hDp: Int): Bitmap {
        val (bw, bh) = bakeSize(wDp, hDp)
        // 烘焙图 px / 组件真实 px：dp→px 的换算都靠它折算
        val density = context.resources.displayMetrics.density
        val scale = bw / (wDp * density).coerceAtLeast(1f)
        val corner = cornerPx(context, wDp, bw)

        // ① 居中裁剪到组件宽高比 + 降采样
        val cropped = cropToAspect(wall, bw.toFloat() / bh)
        val scaled = Bitmap.createScaledBitmap(cropped, bw, bh, true)
        if (scaled !== cropped) cropped.recycle()
        // createScaledBitmap 对不可变源返回不可变位图，setPixels 要求可变，统一 copy
        val bmp = scaled.copy(Bitmap.Config.ARGB_8888, true)
        if (scaled !== bmp) scaled.recycle()

        // ② StackBlur 预模糊（三遍盒式模糊 ≈ 高斯）
        stackBlur(bmp, BLUR_RADIUS)

        val n = bw * bh
        val src = IntArray(n).also { bmp.getPixels(it, 0, bw, 0, 0, bw, bh) }
        val out = IntArray(n)
        val rnd = java.util.Random(20261203L)
        val hiBand = (2.5f * scale).roundToInt().coerceAtLeast(1)

        // ③④⑥ 蒙层 + 噪点 + 顶部高光：单遍像素循环
        var i = 0
        for (y in 0 until bh) {
            val hi = if (y < hiBand) (HIGHLIGHT * (1f - y / hiBand.toFloat())).roundToInt() else 0
            for (x in 0 until bw) {
                val c = src[i]
                var r = c ushr 16 and 0xFF
                var g = c ushr 8 and 0xFF
                var b = c and 0xFF
                // 16% 白蒙层
                r += ((255 - r) * MASK).roundToInt()
                g += ((255 - g) * MASK).roundToInt()
                b += ((255 - b) * MASK).roundToInt()
                // 极细灰度噪点
                val nz = rnd.nextInt(NOISE * 2 + 1) - NOISE
                r += nz; g += nz; b += nz
                // 顶部高光带
                if (hi > 0) { r += hi; g += hi; b += hi }
                src[i] = 0xFF000000.toInt() or
                    (r.coerceIn(0, 255) shl 16) or
                    (g.coerceIn(0, 255) shl 8) or
                    b.coerceIn(0, 255)
                i++
            }
        }

        // ⑤ 边缘 SDF 折射 + RGB 色散：SDF 距离场 = min(到四边距离)，只作用边缘带
        i = 0
        for (y in 0 until bh) {
            val dyF = min(y, bh - 1 - y)
            for (x in 0 until bw) {
                val dxF = min(x, bw - 1 - x)
                val d = min(dxF, dyF)
                if (d >= EDGE_BAND) {
                    out[i] = src[i]
                } else {
                    val t = 1f - d / EDGE_BAND
                    val off = t * t * REFRACT          // 平方衰减：边缘明显、中心平整
                    val horizontal = dxF <= dyF
                    val dir = if (horizontal) {
                        if (x * 2 < bw) -1f else 1f
                    } else {
                        if (y * 2 < bh) -1f else 1f
                    }
                    val limit = (if (horizontal) bw else bh) - 1
                    val base = if (horizontal) x else y
                    val rowBase = y * bw
                    fun ch(delta: Float, shift: Int): Int {
                        val p = (base + dir * delta).roundToInt().coerceIn(0, limit)
                        val idx = if (horizontal) rowBase + p else p * bw + x
                        return src[idx] ushr shift and 0xFF
                    }
                    // 红向外、蓝向内的边缘色散 + 主位移折射
                    val r = ch(off + DISPERSION, 16)
                    val g = ch(off, 8)
                    val b = ch(off - DISPERSION, 0)
                    out[i] = 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
                }
                i++
            }
        }
        bmp.setPixels(out, 0, bw, 0, 0, bw, bh)

        // ⑦ 圆角 alpha：DST_IN 烘焙进位图
        applyCornerAlpha(bmp, corner)
        return bmp
    }

    /** 居中裁剪到目标宽高比（不动原位图）。 */
    private fun cropToAspect(src: Bitmap, aspect: Float): Bitmap {
        val sw = src.width
        val sh = src.height
        val srcAspect = sw.toFloat() / sh
        val cw: Int
        val ch: Int
        if (srcAspect > aspect) {
            cw = (sh * aspect).roundToInt().coerceAtLeast(1)
            ch = sh
        } else {
            cw = sw
            ch = (sw / aspect).roundToInt().coerceAtLeast(1)
        }
        val x = (sw - cw) / 2
        val y = (sh - ch) / 2
        return Bitmap.createBitmap(src, x, y, cw, ch)
    }

    // ---------- StackBlur ----------

    /**
     * 三遍盒式模糊近似高斯。边缘用钳制采样，不产生黑边。
     * O(w·h·r) 的朴素实现，烘焙图 ≤480px 时全流程几十毫秒，只在烘焙时刻跑一次。
     */
    private fun stackBlur(bmp: Bitmap, radius: Int) {
        if (radius < 1) return
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) {
            boxPass(px, w, h, radius, horizontal = true)
            boxPass(px, w, h, radius, horizontal = false)
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    /** 单遍盒式模糊（滑动窗口累加）。只混 RGB，alpha 恒定 255（壁纸不透明）。 */
    private fun boxPass(px: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val tmp = IntArray(px.size)
        val len = if (horizontal) w else h
        val lines = if (horizontal) h else w
        for (line in 0 until lines) {
            var ar = 0; var ag = 0; var ab = 0
            for (i in -r..r) {
                val p = i.coerceIn(0, len - 1)
                val c = if (horizontal) px[line * w + p] else px[p * w + line]
                ar += c ushr 16 and 0xFF
                ag += c ushr 8 and 0xFF
                ab += c and 0xFF
            }
            for (p in 0 until len) {
                val idx = if (horizontal) line * w + p else p * w + line
                tmp[idx] = 0xFF000000.toInt() or
                    ((ar / (2 * r + 1)) shl 16) or
                    ((ag / (2 * r + 1)) shl 8) or
                    (ab / (2 * r + 1))
                val outC = if (horizontal) {
                    px[line * w + (p - r).coerceIn(0, len - 1)]
                } else {
                    px[(p - r).coerceIn(0, len - 1) * w + line]
                }
                val inC = if (horizontal) {
                    px[line * w + (p + r + 1).coerceIn(0, len - 1)]
                } else {
                    px[(p + r + 1).coerceIn(0, len - 1) * w + line]
                }
                ar += (inC ushr 16 and 0xFF) - (outC ushr 16 and 0xFF)
                ag += (inC ushr 8 and 0xFF) - (outC ushr 8 and 0xFF)
                ab += (inC and 0xFF) - (outC and 0xFF)
            }
        }
        System.arraycopy(tmp, 0, px, 0, px.size)
    }
}
