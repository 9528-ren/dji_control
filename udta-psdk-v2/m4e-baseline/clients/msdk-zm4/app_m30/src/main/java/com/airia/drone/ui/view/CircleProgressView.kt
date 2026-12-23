package com.airia.drone.ui.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.airia.drone.R

class CircleProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var progress = 0
    private var maxProgress = 100
    private var progressColor = Color.parseColor("#F59230")
    private var bgColor = Color.parseColor("#EEEEEE")
    private var strokeWidth = 5f
    private var centerIcon: Bitmap? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    init {
        attrs?.let {
            val typedArray = context.obtainStyledAttributes(it, R.styleable.CircleProgressView)
            progressColor =
                typedArray.getColor(R.styleable.CircleProgressView_progressColor, progressColor)
            bgColor = typedArray.getColor(R.styleable.CircleProgressView_bgColor, bgColor)
            strokeWidth =
                typedArray.getDimension(R.styleable.CircleProgressView_strokeWidth, strokeWidth)
            typedArray.recycle()
        }

        bgPaint.strokeWidth = strokeWidth
        bgPaint.color = bgColor
        progressPaint.strokeWidth = strokeWidth
        progressPaint.color = progressColor
    }

    fun setProgress(progress: Int) {
        this.progress = progress.coerceIn(0, maxProgress)
        invalidate()
    }

    fun setProgressColor(color: Int) {
        this.progressColor = color
        progressPaint.color = color
        invalidate()
    }

    fun setCenterIcon(iconRes: Int) {
        centerIcon = BitmapFactory.decodeResource(resources, iconRes)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val width = width.toFloat()
        val height = height.toFloat()
        val centerX = width / 2
        val centerY = height / 2
        val radius = (Math.min(width, height) - strokeWidth) / 2

        // Draw background circle
        canvas.drawCircle(centerX, centerY, radius, bgPaint)

        // Draw progress arc
        if (progress > 0) {
            val sweepAngle = (progress.toFloat() / maxProgress) * 360
            val rect = RectF(
                centerX - radius,
                centerY - radius,
                centerX + radius,
                centerY + radius
            )
            canvas.drawArc(rect, -90f, sweepAngle, false, progressPaint)
        }

        // Draw center icon
        centerIcon?.let {
            val iconSize = radius * 0.8f
            val left = centerX - iconSize / 2
            val top = centerY - iconSize / 2
            val srcRect = Rect(0, 0, it.width, it.height)
            val dstRect = RectF(left, top, left + iconSize, top + iconSize)
            canvas.drawBitmap(it, srcRect, dstRect, null)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = Math.min(
            MeasureSpec.getSize(widthMeasureSpec),
            MeasureSpec.getSize(heightMeasureSpec)
        )
        setMeasuredDimension(size, size)
    }
}