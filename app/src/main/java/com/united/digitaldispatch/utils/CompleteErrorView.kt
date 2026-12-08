package com.united.digitaldispatch.utils

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

class CompleteErrorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFEBEE.toInt()
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE53935.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }

    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE53935.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 11f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val circleRect = RectF()
    private val crossPath = Path()

    private var progress = 0f
    private var animator: ValueAnimator? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val centerX = width / 2f
        val centerY = height / 2f

        val radius = minOf(width, height) * 0.32f

        // Soft red circle
        canvas.drawCircle(
            centerX,
            centerY,
            radius,
            circlePaint
        )

        // Circle border
        canvas.drawCircle(
            centerX,
            centerY,
            radius,
            borderPaint
        )

        // Animated cross
        val halfSize = radius * 0.38f

        crossPath.reset()

        crossPath.moveTo(
            centerX - halfSize,
            centerY - halfSize
        )

        crossPath.lineTo(
            centerX - halfSize + (2 * halfSize * progress),
            centerY - halfSize + (2 * halfSize * progress)
        )

        if (progress > 0.5f) {
            val secondProgress = (progress - 0.5f) * 2f

            crossPath.moveTo(
                centerX + halfSize,
                centerY - halfSize
            )

            crossPath.lineTo(
                centerX + halfSize - (2 * halfSize * secondProgress),
                centerY - halfSize + (2 * halfSize * secondProgress)
            )
        }

        canvas.drawPath(crossPath, crossPaint)
    }

    fun start(onAnimationEnd: (() -> Unit)? = null) {
        animator?.cancel()

        progress = 0f
        invalidate()

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 650L
            interpolator = DecelerateInterpolator()

            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }

            addListener(object :
                android.animation.AnimatorListenerAdapter() {

                override fun onAnimationEnd(animation: android.animation.Animator) {
                    onAnimationEnd?.invoke()
                }
            })

            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
