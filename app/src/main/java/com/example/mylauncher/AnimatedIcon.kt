package com.example.mylauncher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

class MailIconView(ctx: Context) : View(ctx) {
    private var progress = 0f

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.BLACK
    }

    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        color = Color.rgb(50, 205, 205)
    }

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.save()
        canvas.scale(w / 100f, h / 100f)

        // চিঠি খাম থেকে উপরে উঠবে (progress 0 থেকে 1)
        val top = 52f - 30f * progress
        val letter = RectF(30f, top, 70f, top + 34f)
        canvas.drawRoundRect(letter, 3f, 3f, fillPaint)
        canvas.drawRoundRect(letter, 3f, 3f, strokePaint)
        canvas.drawLine(40f, top + 12f, 60f, top + 12f, accentPaint)
        canvas.drawLine(40f, top + 22f, 60f, top + 22f, accentPaint)

        // খামের সামনের অংশ
        val flap = Path().apply {
            moveTo(14f, 40f)
            lineTo(50f, 64f)
            lineTo(86f, 40f)
        }
        canvas.drawPath(flap, strokePaint)

        val body = Path().apply {
            moveTo(14f, 40f)
            lineTo(14f, 86f)
            lineTo(86f, 86f)
            lineTo(86f, 40f)
        }
        canvas.drawPath(body, strokePaint)

        canvas.restore()
    }
}
