package com.airia.drone.payload.view

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.graphics.Paint
import android.graphics.Canvas
import android.graphics.Color

class PlCircleView(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val mPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var mColor: Int = Color.RED

    init {
        mPaint.strokeWidth = 2.0F
    }

    fun setColor(color: Int) {
        mColor = color

        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val width = getWidth()
        val height = getHeight()

        mPaint.color = mColor
        mPaint.style = Paint.Style.FILL
        val radius = Math.min(width, height) / 2.0F
        canvas.drawCircle(width / 2.0F, height / 2.0F, radius, mPaint)

        mPaint.color = Color.DKGRAY
        mPaint.style = Paint.Style.STROKE
        canvas.drawCircle(width / 2.0F, height / 2.0F, radius - 2.0F, mPaint)
    }
}