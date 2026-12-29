package com.jarvis.app.ui.core

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class JarvisCoreView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class State {
        IDLE, LISTENING, THINKING, SPEAKING, ERROR
    }

    var state: State = State.IDLE
        set(value) {
            field = value
            invalidate()
        }

    var audioAmplitude: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private var rotationAngle = 0f
    private var pulsePhase = 0f

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rectF = RectF()

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 8000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            rotationAngle = it.animatedValue as Float
            pulsePhase += when (state) {
                State.IDLE -> 0.04f
                State.LISTENING -> 0.12f
                State.THINKING -> 0.18f
                State.SPEAKING -> 0.15f
                State.ERROR -> 0.10f
            }
            invalidate()
        }
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = min(width, height) / 2f * 0.88f

        val baseColor = when (state) {
            State.IDLE -> Color.parseColor("#00D2FF")
            State.LISTENING -> Color.parseColor("#00E5FF")
            State.THINKING -> Color.parseColor("#0088FF")
            State.SPEAKING -> Color.parseColor("#00E5A3")
            State.ERROR -> Color.parseColor("#FF4D5A")
        }

        val pulse = (sin(pulsePhase.toDouble()).toFloat() + 1f) / 2f
        val dynamicBoost = audioAmplitude * (maxR * 0.12f)

        // Outer ambient radial glow
        glowPaint.shader = RadialGradient(
            cx, cy, maxR * (0.95f + 0.08f * pulse) + dynamicBoost,
            intArrayOf(
                Color.argb(95, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)),
                Color.argb(20, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, maxR, glowPaint)

        // Outer segmented HUD ring
        val rOuter = maxR * 0.82f + dynamicBoost * 0.4f
        rectF.set(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter)
        ringPaint.color = baseColor
        ringPaint.alpha = 180
        ringPaint.strokeWidth = 4f
        for (i in 0 until 6) {
            val start = rotationAngle * (if (state == State.THINKING) 2.2f else 0.7f) + i * 60f
            canvas.drawArc(rectF, start, 38f, false, ringPaint)
        }

        // Middle counter-rotating ring
        val rMid = maxR * 0.65f + dynamicBoost * 0.25f
        rectF.set(cx - rMid, cy - rMid, cx + rMid, cy + rMid)
        ringPaint.alpha = 130
        ringPaint.strokeWidth = 7f
        for (i in 0 until 3) {
            val start = -rotationAngle * (if (state == State.THINKING) 3f else 1.2f) + i * 120f
            canvas.drawArc(rectF, start, 70f, false, ringPaint)
        }

        // Inner breathing energy ring
        val rInner = maxR * (0.46f + 0.04f * pulse) + dynamicBoost * 0.35f
        ringPaint.alpha = 240
        ringPaint.strokeWidth = 5f
        ringPaint.setShadowLayer(16f, 0f, 0f, baseColor)
        canvas.drawCircle(cx, cy, rInner, ringPaint)
        ringPaint.clearShadowLayer()

        // Orbital particles
        particlePaint.color = Color.WHITE
        for (i in 0 until 8) {
            val angle = Math.toRadians((rotationAngle * 1.5f + i * 45f).toDouble())
            val orbit = maxR * (0.72f + 0.03f * sin((pulsePhase + i).toDouble()).toFloat())
            val px = cx + (cos(angle) * orbit).toFloat()
            val py = cy + (sin(angle) * orbit).toFloat()
            particlePaint.alpha = (110 + (120 * pulse)).toInt().coerceIn(0, 255)
            canvas.drawCircle(px, py, 3.2f, particlePaint)
        }

        // Core center sphere
        val coreR = maxR * (0.28f + 0.03f * pulse) + dynamicBoost * 0.15f
        glowPaint.shader = RadialGradient(
            cx, cy, coreR,
            intArrayOf(Color.WHITE, baseColor, Color.argb(40, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreR, glowPaint)
    }
}
