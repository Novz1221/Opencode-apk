package com.novz1221.opencodeapk

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Lightweight canvas-based fluid animation (no Lottie / no heavy deps). */
class FluidLoadingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fluidPath = Path()
    private var phase = 0f
    private var animator: ValueAnimator? = null

    private data class Blob(
        val x: Float, val y: Float, val radius: Float,
        val offset: Float, val rgb: Int, val alpha: Int
    )

    private val blobs = listOf(
        Blob(0.28f, 0.28f, 0.26f, 0.0f, 0x4ADE80, 44),
        Blob(0.76f, 0.24f, 0.22f, 2.1f, 0x60A5FA, 40),
        Blob(0.64f, 0.72f, 0.30f, 4.2f, 0xA78BFA, 34),
        Blob(0.20f, 0.74f, 0.20f, 1.2f, 0xF472B6, 28)
    )

    private val motionEnabled: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        } else true

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (motionEnabled && visibility == VISIBLE) startAnim()
    }

    override fun onDetachedFromWindow() {
        stopAnim()
        super.onDetachedFromWindow()
    }

    override fun setVisibility(visibility: Int) {
        super.setVisibility(visibility)
        if (visibility == VISIBLE && motionEnabled) startAnim() else stopAnim()
    }

    private fun startAnim() {
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
            duration = 7200L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { a ->
                phase = a.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopAnim() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        canvas.drawColor(Color.rgb(0x10, 0x11, 0x14))

        val minDim = max(w, h)
        for (b in blobs) {
            val driftX = sin(phase + b.offset) * w * 0.05f
            val driftY = cos(phase * 0.8f + b.offset) * h * 0.05f
            drawFluidBlob(
                canvas,
                b.x * w + driftX,
                b.y * h + driftY,
                b.radius * minDim,
                phase + b.offset,
                Color.argb(b.alpha, (b.rgb shr 16) and 0xFF, (b.rgb shr 8) and 0xFF, b.rgb and 0xFF)
            )
        }

        drawWave(canvas, w, h)

        val cx = w / 2f
        val cy = h / 2f - Ui.dp(context, 68)
        val radius = Ui.dp(context, 30) + sin(phase * 2f) * 3f
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        ringPaint.strokeWidth = Ui.dp(context, 3.5f).toFloat()
        ringPaint.color = Color.argb(30, 0xFF, 0xFF, 0xFF)
        canvas.drawCircle(cx, cy, radius, ringPaint)

        val sweep = 110f + 45f * sin(phase * 1.5f).toFloat()
        ringPaint.shader = LinearGradient(
            cx - radius, cy - radius, cx + radius, cy + radius,
            Color.rgb(0x4A, 0xDE, 0x80), Color.rgb(0x60, 0xA5, 0xFA),
            Shader.TileMode.CLAMP
        )
        canvas.drawArc(rect, (phase * 57.3f) % 360f, sweep, false, ringPaint)
        val r2 = radius - Ui.dp(context, 10)
        val rect2 = RectF(cx - r2, cy - r2, cx + r2, cy + r2)
        ringPaint.strokeWidth = Ui.dp(context, 2.5f).toFloat()
        ringPaint.color = Color.argb(150, 0xA7, 0x8B, 0xFA)
        canvas.drawArc(rect2, 180f + (phase * -42f) % 360f, 75f, false, ringPaint)
        ringPaint.shader = null

        val dotR = Ui.dp(context, 5) + sin(phase * 3f) * 1.5f
        ringPaint.style = Paint.Style.FILL
        ringPaint.color = Color.rgb(0x4A, 0xDE, 0x80)
        canvas.drawCircle(cx, cy, dotR, ringPaint)
        ringPaint.style = Paint.Style.STROKE
    }

    private fun drawFluidBlob(
        canvas: Canvas, cx: Float, cy: Float, baseR: Float, t: Float, color: Int
    ) {
        val count = 10
        val pts = FloatArray(count * 2)
        for (i in 0 until count) {
            val a = (i * 2 * PI / count).toFloat()
            val wobble = 1f + 0.16f * sin(3 * a + t) + 0.09f * cos(5 * a - t * 1.4f)
            val r = baseR * wobble
            pts[i * 2] = cx + cos(a) * r
            pts[i * 2 + 1] = cy + sin(a) * r
        }
        fluidPath.reset()
        var mx = (pts[(count - 1) * 2] + pts[0]) / 2f
        var my = (pts[(count - 1) * 2 + 1] + pts[1]) / 2f
        fluidPath.moveTo(mx, my)
        for (i in 0 until count) {
            val nx = (pts[i * 2] + pts[((i + 1) % count) * 2]) / 2f
            val ny = (pts[i * 2 + 1] + pts[((i + 1) % count) * 2 + 1]) / 2f
            fluidPath.quadTo(pts[i * 2], pts[i * 2 + 1], nx, ny)
            mx = nx
            my = ny
        }
        fluidPath.close()
        blobPaint.color = color
        canvas.drawPath(fluidPath, blobPaint)
    }

    private fun drawWave(canvas: Canvas, w: Float, h: Float) {
        val amp = Ui.dp(context, 22).toFloat()
        val baseY = h - Ui.dp(context, 52)
        fluidPath.reset()
        fluidPath.moveTo(0f, h)
        fluidPath.lineTo(0f, baseY)
        val steps = 24
        for (i in 0..steps) {
            val x = w * i / steps
            val y = baseY + sin((x / max(w, 1f)) * 2.5f * PI.toFloat() + phase * 1.2f) * amp
            fluidPath.lineTo(x, y)
        }
        fluidPath.lineTo(w, h)
        fluidPath.close()
        wavePaint.shader = LinearGradient(
            0f, baseY - amp, 0f, h,
            Color.argb(28, 0x4A, 0xDE, 0x80),
            Color.argb(0, 0x10, 0x11, 0x14),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fluidPath, wavePaint)
        wavePaint.shader = null
    }
}
