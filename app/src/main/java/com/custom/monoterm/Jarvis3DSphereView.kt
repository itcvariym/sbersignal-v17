package com.custom.monoterm

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class Jarvis3DSphereView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs), Choreographer.FrameCallback {

    private data class Point3D(val x: Float, val y: Float, val z: Float)

    private val points = mutableListOf<Point3D>()
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private var angleY = 0f
    private var angleX = 0.25f
    private var velocityY = 0.014f
    private var pulsePhase = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false

    private var smoothScale = 1f
    private var smoothVoice = 0f
    private var smoothRingAlpha = 45f

    var voiceAmplitude = 0f
    var stateMode = 0

    init {
        val count = 280
        val goldenRatio = (1.0 + sqrt(5.0)) / 2.0
        for (i in 0 until count) {
            val theta = 2.0 * PI * i / goldenRatio
            val phi = acos(1.0 - 2.0 * (i + 0.5) / count)
            val x = (sin(phi) * cos(theta)).toFloat()
            val y = (sin(phi) * sin(theta)).toFloat()
            val z = cos(phi).toFloat()
            points.add(Point3D(x, y, z))
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(this)
        super.onDetachedFromWindow()
    }

    override fun doFrame(frameTimeNanos: Long) {
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastTouchX
                val dy = event.y - lastTouchY
                if (abs(dx) > 6f || abs(dy) > 6f) {
                    isDragging = true
                    angleY += dx * 0.012f
                    angleX = (angleX + dy * 0.012f).coerceIn(-1.2f, 1.2f)
                    velocityY = dx * 0.004f
                    lastTouchX = event.x
                    lastTouchY = event.y
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!isDragging) performClick()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val baseRadius = minOf(width, height) * 0.34f

        val targetSpeed = when (stateMode) {
            3 -> 0.065f
            2 -> 0.038f
            1 -> 0.024f
            else -> 0.012f
        }
        velocityY += (targetSpeed - velocityY) * 0.06f
        angleY += velocityY
        pulsePhase += if (stateMode == 3) 0.14f else 0.07f

        smoothVoice += (voiceAmplitude.coerceIn(0f, 12f) - smoothVoice) * 0.15f

        val targetScale = when (stateMode) {
            3 -> 0.92f + sin(pulsePhase * 2f) * 0.08f
            2 -> 1.04f + abs(sin(pulsePhase * 2.4f)) * 0.18f
            1 -> 1.0f + (smoothVoice / 32f)
            else -> 1.0f + sin(pulsePhase) * 0.035f
        }
        smoothScale += (targetScale - smoothScale) * 0.14f

        val targetAlpha = if (stateMode > 0) 125f else 48f
        smoothRingAlpha += (targetAlpha - smoothRingAlpha) * 0.1f

        val cosY = cos(angleY)
        val sinY = sin(angleY)
        val cosX = cos(angleX)
        val sinX = sin(angleX)

        glowPaint.alpha = if (stateMode == 2) 22 else if (stateMode == 1) 16 else 8
        canvas.drawCircle(cx, cy, baseRadius * smoothScale * 0.85f, glowPaint)

        ringPaint.alpha = smoothRingAlpha.toInt()
        canvas.drawCircle(cx, cy, baseRadius * smoothScale * 1.18f, ringPaint)
        ringPaint.alpha = (smoothRingAlpha * 0.45f).toInt()
        canvas.drawCircle(cx, cy, baseRadius * 1.35f, ringPaint)

        for (p in points) {
            val x1 = p.x * cosY - p.z * sinY
            val z1 = p.z * cosY + p.x * sinY
            val y2 = p.y * cosX - z1 * sinX
            val z2 = z1 * cosX + p.y * sinX

            val wave = when (stateMode) {
                2 -> 1f + sin(p.y * 5.5f + pulsePhase * 3.2f) * 0.11f
                1 -> 1f + sin(p.x * 4f + pulsePhase * 2f) * (smoothVoice / 110f)
                else -> 1f
            }

            val r = baseRadius * smoothScale * wave
            val perspective = 2.6f / (2.6f - z2)
            val screenX = cx + x1 * r * perspective
            val screenY = cy + y2 * r * perspective

            val depthNorm = ((z2 + 1f) / 2f).coerceIn(0f, 1f)
            dotPaint.alpha = (depthNorm * 220 + 35).toInt()
            val dotSize = (1.3f + depthNorm * 2.1f) * (if (stateMode == 2) 1.12f else 1f)
            canvas.drawCircle(screenX, screenY, dotSize, dotPaint)
        }
    }
}
