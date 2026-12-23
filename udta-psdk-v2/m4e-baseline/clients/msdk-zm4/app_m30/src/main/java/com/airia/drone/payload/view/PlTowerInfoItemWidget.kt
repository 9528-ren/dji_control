package com.airia.drone.payload.view

import android.util.AttributeSet
import android.content.Context
import android.view.View
import android.graphics.Paint
import android.graphics.Paint.Style
import android.graphics.Canvas
import android.graphics.Color
import android.view.View.MeasureSpec

import dji.v5.ux.core.util.DisplayUtil


class PlTowerInfoItemWidget: View {
    private val STROKE_WIDTH = DisplayUtil.dipToPx(context, 1.0F)
    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    fun getViewOffsetX(): Int {
        return width / 2
    }

    fun getViewOffsetY(): Int {
        return height / 2
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val size = DisplayUtil.dipToPx(context, PlTowerInfoWidget.TOWER_INFO_ITEM_SIZE).toInt()
        setMeasuredDimension(MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        
        val viewWidth = width
        val viewHeight = height

        val radius = viewWidth / 2.0F - STROKE_WIDTH / 2.0F
        canvas.drawCircle(viewWidth / 2.0F, viewHeight / 2.0F, radius, mPaint)
    }

    private fun init() {
        mPaint.style = Style.STROKE
        mPaint.strokeWidth = STROKE_WIDTH
        mPaint.color = Color.GREEN
    }
}