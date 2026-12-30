package com.sawan.cutiee

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hardware-accelerated, fully transparent animated grumpy-cute fluffy grey-white cat overlay.
 * - Renders ONLY the cat mascot (pink bow, golden bell, fluffy grey-white fur) with ZERO cards,
 *   backgrounds, halos, rings, borders, shadows, or text labels.
 * - Uses native Canvas + ValueAnimator (runs ONLY while attached to WindowManager; 0 CPU in sleep).
 * - Supports entrance spring, blinking, eye tracking, tail swish, bell jiggle, breathing,
 *   ear twitch, grumpy alert reaction, sleep fade-out, and TTS syllable/word-boundary lip-sync.
 */
class FloatingCatView(context: Context) : View(context) {

    enum class CatMood {
        WAKE,
        LISTENING,
        SPEAKING,
        GRUMPY_ALERT,
        SLEEPING
    }

    private var mood: CatMood = CatMood.LISTENING
    private var frameAnimator: ValueAnimator? = null
    private var entranceAnimator: ValueAnimator? = null
    private var sleepAnimator: ValueAnimator? = null

    private var animTimeSec = 0f
    private var lastFrameMs = 0L

    // Real-time TTS lip-sync target driven by HindiVoiceEngine onRangeStart callbacks
    private var targetMouthOpen = 0f
    private var smoothedMouthOpen = 0f
    private var lastSpeechPulseMs = 0L

    // Entrance & sleep transition properties
    private var viewScale = 1f
    private var shakeOffsetX = 0f

    // Reusable drawing primitives (zero per-frame allocations for battery efficiency)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val reusablePath = Path()
    private val reusableRect = RectF()

    // Cached shaders keyed to canvas size
    private var cachedWidth = 0
    private var cachedHeight = 0
    private var headShader: Shader? = null
    private var bodyShader: Shader? = null
    private var bowShader: Shader? = null
    private var bellShader: Shader? = null

    // Colors (cat mascot palette only — no backdrop/card colors)
    private val neonPink = Color.parseColor("#FF4FA3")
    private val softPink = Color.parseColor("#FF9ACD")
    private val furGrey = Color.parseColor("#B7BCC8")
    private val furDark = Color.parseColor("#6F7486")
    private val furWhite = Color.parseColor("#F5F3F7")
    private val eyeDark = Color.parseColor("#201827")
    private val browDark = Color.parseColor("#352C40")
    private val mouthInterior = Color.parseColor("#4F1734")
    private val bellDark = Color.parseColor("#704A06")

    init {
        setBackgroundColor(Color.TRANSPARENT)
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setMood(newMood: CatMood) {
        if (mood == newMood) return
        mood = newMood
        if (newMood != CatMood.SPEAKING) {
            targetMouthOpen = 0f
        }
        invalidate()
    }

    /**
     * Driven directly by HindiVoiceEngine.onRangeStart (word boundaries) + active speech state
     * so mouth movement tracks actual spoken Hindi TTS cadence.
     */
    fun pulseMouthFromTts(intensity: Float) {
        targetMouthOpen = intensity.coerceIn(0f, 1f)
        lastSpeechPulseMs = SystemClock.uptimeMillis()
    }

    fun playEntranceAnimation() {
        sleepAnimator?.cancel()
        entranceAnimator?.cancel()
        viewScale = 0.25f
        alpha = 0f

        entranceAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 360L
            interpolator = OvershootInterpolator(1.45f)
            addUpdateListener { anim ->
                val p = anim.animatedValue as Float
                viewScale = 0.25f + 0.75f * p
                alpha = p.coerceIn(0f, 1f)
                invalidate()
            }
            start()
        }
    }

    fun playSleepAndDismiss(onFinished: () -> Unit) {
        entranceAnimator?.cancel()
        sleepAnimator?.cancel()
        mood = CatMood.SLEEPING
        targetMouthOpen = 0f

        sleepAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 950L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val p = anim.animatedValue as Float
                // Close eyes briefly, then gently shrink and fade out cleanly
                if (p > 0.35f) {
                    val outP = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    viewScale = 1f - 0.65f * outP
                    alpha = 1f - outP
                } else {
                    viewScale = 1f - 0.04f * (p / 0.35f)
                    alpha = 1f
                }
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onFinished()
                }
            })
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startFrameLoop()
    }

    override fun onDetachedFromWindow() {
        stopAllAnimators()
        super.onDetachedFromWindow()
    }

    private fun startFrameLoop() {
        if (frameAnimator?.isRunning == true) return
        lastFrameMs = SystemClock.uptimeMillis()
        frameAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = SystemClock.uptimeMillis()
                val dt = ((now - lastFrameMs).coerceIn(0L, 64L)) / 1000f
                lastFrameMs = now
                animTimeSec += dt

                // Smooth TTS lip-sync decay between word boundaries
                if (mood == CatMood.SPEAKING) {
                    val msSincePulse = now - lastSpeechPulseMs
                    val carrier = if (msSincePulse < 260L) {
                        targetMouthOpen
                    } else {
                        // Gentle syllable envelope fallback while TTS keeps speaking between word events
                        (0.28f + 0.52f * kotlin.math.abs(sin(animTimeSec * 12.5f)))
                    }
                    smoothedMouthOpen += (carrier - smoothedMouthOpen) * 0.42f
                } else {
                    smoothedMouthOpen += (0f - smoothedMouthOpen) * 0.35f
                }

                // Grumpy alert head shake on blocked financial request
                shakeOffsetX = if (mood == CatMood.GRUMPY_ALERT) {
                    sin(animTimeSec * 28f) * 5f
                } else {
                    0f
                }

                invalidate()
            }
            start()
        }
    }

    private fun stopAllAnimators() {
        frameAnimator?.cancel()
        frameAnimator = null
        entranceAnimator?.cancel()
        entranceAnimator = null
        sleepAnimator?.cancel()
        sleepAnimator = null
    }

    private fun ensureShaders(w: Int, h: Int) {
        if (w == cachedWidth && h == cachedHeight && headShader != null) return
        cachedWidth = w
        cachedHeight = h
        val cx = w / 2f
        val cy = h / 2f
        val s = minOf(w, h) / 228f

        headShader = RadialGradient(
            cx, cy - 22f * s, 82f * s,
            intArrayOf(Color.parseColor("#E1E4EC"), furGrey, Color.parseColor("#818799")),
            floatArrayOf(0f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        bodyShader = RadialGradient(
            cx, cy + 56f * s, 68f * s,
            intArrayOf(Color.parseColor("#D5D9E3"), Color.parseColor("#9FA5B4"), Color.parseColor("#767D8F")),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        bowShader = LinearGradient(
            cx - 60f * s, cy - 78f * s, cx - 22f * s, cy - 48f * s,
            Color.parseColor("#FF78BA"), Color.parseColor("#E32682"),
            Shader.TileMode.CLAMP
        )
        bellShader = RadialGradient(
            cx - 4f * s, cy + 44f * s, 14f * s,
            intArrayOf(Color.parseColor("#FFF0BC"), Color.parseColor("#FFD166"), Color.parseColor("#C28710")),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        ensureShaders(w, h)
        // Slight padding around the cat so ears, tail, and entrance overshoot never clip
        val s = minOf(w, h) / 228f
        val cx = w / 2f + shakeOffsetX * s
        val cy = h / 2f + 2f * s

        val breatheY = sin(animTimeSec * 2.1f) * 2.6f * s
        val tailAngle = if (mood == CatMood.SLEEPING) 0f else sin(animTimeSec * 3.0f) * 10f
        val bellAngle = when (mood) {
            CatMood.WAKE -> sin(animTimeSec * 14f) * 14f
            CatMood.SPEAKING -> sin(animTimeSec * 8f) * 6f
            CatMood.SLEEPING -> 0f
            else -> sin(animTimeSec * 2.2f) * 3f
        }

        // Periodic blinking every ~3.8s
        val blinkCycle = animTimeSec % 3.8f
        val isBlinking = mood != CatMood.SLEEPING && blinkCycle > 3.62f

        // Smooth subtle eye movement while listening/speaking/awake
        val gazeX = when (mood) {
            CatMood.SPEAKING -> sin(animTimeSec * 1.4f) * 3.5f * s
            CatMood.LISTENING -> cos(animTimeSec * 0.9f) * 2.4f * s
            else -> 0f
        }
        val gazeY = if (mood == CatMood.SPEAKING) sin(animTimeSec * 2.0f) * 1.5f * s else 0f

        canvas.save()
        // Pure transparent canvas — NO card, NO halo, NO ring, NO aura, NO shadow
        canvas.scale(viewScale, viewScale, w / 2f, h / 2f)

        // Tail swish
        canvas.save()
        canvas.rotate(tailAngle, cx + 38f * s, cy + 56f * s)
        reusablePath.reset()
        reusablePath.moveTo(cx + 36f * s, cy + 58f * s)
        reusablePath.cubicTo(
            cx + 88f * s, cy + 54f * s,
            cx + 96f * s, cy + 4f * s,
            cx + 72f * s, cy - 8f * s
        )
        strokePaint.color = Color.parseColor("#9DA3B2")
        strokePaint.strokeWidth = 20f * s
        canvas.drawPath(reusablePath, strokePaint)
        strokePaint.color = Color.argb(130, 245, 243, 247)
        strokePaint.strokeWidth = 6f * s
        canvas.drawPath(reusablePath, strokePaint)
        canvas.restore()

        val headCy = cy - 16f * s + breatheY

        // Fluffy body
        paint.shader = bodyShader
        reusableRect.set(cx - 54f * s, cy + 16f * s + breatheY * 0.4f, cx + 54f * s, cy + 86f * s)
        canvas.drawOval(reusableRect, paint)
        paint.shader = null

        // White chest ruff
        paint.color = furWhite
        reusableRect.set(cx - 32f * s, cy + 28f * s + breatheY * 0.4f, cx + 32f * s, cy + 78f * s)
        canvas.drawOval(reusableRect, paint)

        // Left ear (twitches on wake)
        val earTwitch = if (mood == CatMood.WAKE || (animTimeSec % 5.2f > 5.0f)) -7f else 0f
        canvas.save()
        canvas.rotate(earTwitch, cx - 44f * s, headCy - 36f * s)
        drawEar(canvas, cx - 58f * s, headCy - 18f * s, cx - 68f * s, headCy - 74f * s, cx - 18f * s, headCy - 46f * s, s)
        canvas.restore()

        // Right ear
        drawEar(canvas, cx + 58f * s, headCy - 18f * s, cx + 68f * s, headCy - 74f * s, cx + 18f * s, headCy - 46f * s, s)

        // Fluffy cheek tufts
        paint.color = Color.parseColor("#D8DBE4")
        canvas.drawCircle(cx - 64f * s, headCy + 10f * s, 14f * s, paint)
        canvas.drawCircle(cx + 64f * s, headCy + 10f * s, 14f * s, paint)

        // Fluffy grey-white head
        paint.shader = headShader
        reusableRect.set(cx - 68f * s, headCy - 52f * s, cx + 68f * s, headCy + 48f * s)
        canvas.drawOval(reusableRect, paint)
        paint.shader = null

        // White lower muzzle fluff
        paint.color = furWhite
        reusableRect.set(cx - 50f * s, headCy - 6f * s, cx + 50f * s, headCy + 44f * s)
        canvas.drawOval(reusableRect, paint)

        // Forehead tabby stripes
        strokePaint.color = furDark
        strokePaint.strokeWidth = 4.6f * s
        canvas.drawLine(cx, headCy - 49f * s, cx, headCy - 31f * s, strokePaint)
        canvas.drawLine(cx - 16f * s, headCy - 46f * s, cx - 11f * s, headCy - 32f * s, strokePaint)
        canvas.drawLine(cx + 16f * s, headCy - 46f * s, cx + 11f * s, headCy - 32f * s, strokePaint)

        // Signature pink bow on left ear
        canvas.save()
        canvas.translate(cx - 42f * s, headCy - 48f * s)
        canvas.rotate(-18f)
        paint.shader = bowShader
        reusableRect.set(-28f * s, -12f * s, -2f * s, 12f * s)
        canvas.drawOval(reusableRect, paint)
        reusableRect.set(2f * s, -12f * s, 28f * s, 12f * s)
        canvas.drawOval(reusableRect, paint)
        paint.shader = null
        paint.color = Color.parseColor("#FFA1CE")
        canvas.drawCircle(0f, 0f, 7.2f * s, paint)
        canvas.restore()

        // Soft rosy cheeks
        paint.color = Color.argb(if (mood == CatMood.SLEEPING) 48 else 82, 255, 106, 176)
        reusableRect.set(cx - 52f * s, headCy + 10f * s, cx - 28f * s, headCy + 22f * s)
        canvas.drawOval(reusableRect, paint)
        reusableRect.set(cx + 28f * s, headCy + 10f * s, cx + 52f * s, headCy + 22f * s)
        canvas.drawOval(reusableRect, paint)

        // Eyes & grumpy brows
        val leftEyeX = cx - 28f * s
        val rightEyeX = cx + 28f * s
        val eyeY = headCy - 3f * s

        if (mood == CatMood.SLEEPING || isBlinking) {
            strokePaint.color = eyeDark
            strokePaint.strokeWidth = 4.2f * s
            reusableRect.set(leftEyeX - 13f * s, eyeY - 4f * s, leftEyeX + 13f * s, eyeY + 8f * s)
            canvas.drawArc(reusableRect, 15f, 150f, false, strokePaint)
            reusableRect.set(rightEyeX - 13f * s, eyeY - 4f * s, rightEyeX + 13f * s, eyeY + 8f * s)
            canvas.drawArc(reusableRect, 15f, 150f, false, strokePaint)
        } else {
            paint.color = eyeDark
            canvas.drawCircle(leftEyeX + gazeX * 0.45f, eyeY + gazeY * 0.45f, 13f * s, paint)
            canvas.drawCircle(rightEyeX + gazeX * 0.45f, eyeY + gazeY * 0.45f, 13f * s, paint)

            // Pink lower eye reflections
            paint.color = Color.argb(165, 255, 115, 182)
            canvas.drawCircle(leftEyeX + gazeX + 4f * s, eyeY + gazeY + 4f * s, 3.0f * s, paint)
            canvas.drawCircle(rightEyeX + gazeX + 4f * s, eyeY + gazeY + 4f * s, 3.0f * s, paint)

            // White catchlights tracking gaze
            paint.color = Color.WHITE
            canvas.drawCircle(leftEyeX + gazeX - 4.5f * s, eyeY + gazeY - 4.5f * s, 4.6f * s, paint)
            canvas.drawCircle(rightEyeX + gazeX - 4.5f * s, eyeY + gazeY - 4.5f * s, 4.6f * s, paint)

            // Signature grumpy-cute furrowed eyebrows (deeper when grumpy alert)
            val browDrop = if (mood == CatMood.GRUMPY_ALERT) 5f * s else 0f
            strokePaint.color = browDark
            strokePaint.strokeWidth = 5.2f * s
            canvas.drawLine(leftEyeX - 18f * s, eyeY - 19f * s, leftEyeX + 15f * s, eyeY - 10f * s + browDrop, strokePaint)
            canvas.drawLine(rightEyeX + 18f * s, eyeY - 19f * s, rightEyeX - 15f * s, eyeY - 10f * s + browDrop, strokePaint)
        }

        // Little pink triangle nose
        reusablePath.reset()
        reusablePath.moveTo(cx - 7.5f * s, headCy + 10f * s)
        reusablePath.lineTo(cx + 7.5f * s, headCy + 10f * s)
        reusablePath.lineTo(cx, headCy + 19f * s)
        reusablePath.close()
        paint.color = neonPink
        canvas.drawPath(reusablePath, paint)

        // Mouth synced with Hindi female TTS or grumpy pout
        if (smoothedMouthOpen > 0.08f) {
            val mh = (4f + 13f * smoothedMouthOpen) * s
            paint.color = mouthInterior
            reusableRect.set(cx - 10f * s, headCy + 21f * s, cx + 10f * s, headCy + 21f * s + mh)
            canvas.drawOval(reusableRect, paint)
            // Tiny pink tongue hint when speaking loudly
            if (smoothedMouthOpen > 0.45f) {
                paint.color = softPink
                reusableRect.set(cx - 5f * s, headCy + 21f * s + mh * 0.55f, cx + 5f * s, headCy + 21f * s + mh * 0.92f)
                canvas.drawOval(reusableRect, paint)
            }
        } else {
            strokePaint.color = browDark
            strokePaint.strokeWidth = 3.2f * s
            canvas.drawLine(cx, headCy + 19f * s, cx - 10f * s, headCy + 27f * s, strokePaint)
            canvas.drawLine(cx, headCy + 19f * s, cx + 10f * s, headCy + 27f * s, strokePaint)
        }

        // Whiskers
        strokePaint.color = Color.parseColor("#696275")
        strokePaint.strokeWidth = 2.2f * s
        canvas.drawLine(cx - 46f * s, headCy + 12f * s, cx - 78f * s, headCy + 7f * s, strokePaint)
        canvas.drawLine(cx - 46f * s, headCy + 21f * s, cx - 76f * s, headCy + 25f * s, strokePaint)
        canvas.drawLine(cx + 46f * s, headCy + 12f * s, cx + 78f * s, headCy + 7f * s, strokePaint)
        canvas.drawLine(cx + 46f * s, headCy + 21f * s, cx + 76f * s, headCy + 25f * s, strokePaint)

        // Pink collar
        paint.color = neonPink
        reusableRect.set(cx - 38f * s, headCy + 42f * s, cx + 38f * s, headCy + 54f * s)
        canvas.drawRoundRect(reusableRect, 6f * s, 6f * s, paint)

        // Golden bell with jiggle animation
        canvas.save()
        canvas.rotate(bellAngle, cx, headCy + 50f * s)
        paint.shader = bellShader
        canvas.drawCircle(cx, headCy + 60f * s, 11.5f * s, paint)
        paint.shader = null
        paint.color = bellDark
        canvas.drawCircle(cx, headCy + 62f * s, 2.5f * s, paint)
        strokePaint.color = bellDark
        strokePaint.strokeWidth = 2.2f * s
        canvas.drawLine(cx, headCy + 62f * s, cx, headCy + 70f * s, strokePaint)
        canvas.restore()

        canvas.restore()
    }

    private fun drawEar(
        canvas: Canvas,
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        x3: Float, y3: Float,
        s: Float
    ) {
        reusablePath.reset()
        reusablePath.moveTo(x1, y1)
        reusablePath.lineTo(x2, y2)
        reusablePath.lineTo(x3, y3)
        reusablePath.close()
        paint.color = Color.parseColor("#9EA4B3")
        paint.style = Paint.Style.FILL
        canvas.drawPath(reusablePath, paint)

        reusablePath.reset()
        reusablePath.moveTo(x1 + (x3 - x1) * 0.22f, y1 - 6f * s)
        reusablePath.lineTo(x2 + (x1 - x2) * 0.28f + (x3 - x2) * 0.14f, y2 + 16f * s)
        reusablePath.lineTo(x3 - (x3 - x1) * 0.2f, y3 + 4f * s)
        reusablePath.close()
        paint.color = Color.argb(175, 255, 161, 205)
        canvas.drawPath(reusablePath, paint)
    }
}
