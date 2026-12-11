package com.airia.drone.payload.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.annotation.ColorInt
import com.airia.drone.payload.obs.data.ObsData
import com.airia.drone.payload.util.DensityUtil
import com.tencent.mars.xlog.Log;

class PlObsOverviewView(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val TAG = "PlObsOverviewView"

    private val mPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var mObsDis = ObsData.DEF_VALUE

    init {
        mPaint.strokeWidth = DensityUtil.sp2px(context, 1.0F).toFloat()
        mPaint.textSize = DensityUtil.sp2px(context, 12.0F).toFloat()

        enable(false)
    }

    private var mLstUpdateTime = -1L

    fun setData(data: Double) {
        val crtTime = System.currentTimeMillis()
        if (crtTime - mLstUpdateTime < (1000 / 30)) {
            return
        }
        mLstUpdateTime = crtTime


        mObsDis = data

        postInvalidate()
    }

    fun enable(enable: Boolean) {
        Log.i(TAG, "enable: $enable")
        visibility = if (enable) View.VISIBLE else View.GONE
        if (!enable) {
            mObsDis = ObsData.DEF_VALUE
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (width < 1 || height < 1) {
            return
        }

        if (!ObsData.offsetValid(mObsDis)) {
            return
        }
        val color = mapObsDis2Color(mObsDis)
        if (color == Color.TRANSPARENT) {
            return
        }

        val colors = intArrayOf(Color.TRANSPARENT, color)

        val gradient =
                LinearGradient(
                        0f,
                        height.toFloat(), // start X, Y (bottom)
                        0f,
                        0f, // end X, Y (top)
                        colors,
                        null,
                        Shader.TileMode.CLAMP
                )

        mPaint.shader = gradient
        mPaint.style = Paint.Style.FILL

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), mPaint)
        mPaint.shader = null // Clear the shader after use
    }

    private @ColorInt fun mapObsDis2Color(obsDis: Double): Int {
        //Log.i(TAG, "mapObsDis2Color: $obsDis")
        // [3-5] -> red
        // [5-7] -> yellow
        val level = (Math.max(obsDis - 3.0, 0.0) / 2.0).toInt()
        
        return when (level) {
            0 -> Color.RED
            1 -> context.resources.getColor(android.R.color.holo_orange_dark)
            else -> Color.TRANSPARENT
        }
    }
}
