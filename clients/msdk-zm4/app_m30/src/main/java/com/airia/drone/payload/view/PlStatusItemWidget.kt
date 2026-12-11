package com.airia.drone.payload.view

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import android.widget.LinearLayout
import com.airia.drone.R
import android.view.Gravity
import com.airia.drone.payload.util.DensityUtil

class PlStatusItemWidget: LinearLayout {
    companion object {
        private val TAG = "PlStatusItemWidget"
    }

    private lateinit var mCaptionView: TextView
    private lateinit var mColorView: PlStatusItemColorWidget

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr) {
        init()
    }

    private fun init() {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL

        mCaptionView = TextView(context)
        mCaptionView.setTextColor(Color.WHITE)
        mCaptionView.textSize = 14.0F
        val layoutParamsCaption = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        addView(mCaptionView, layoutParamsCaption)

        mColorView = PlStatusItemColorWidget(context)
        val layoutParamsColor = LayoutParams(DensityUtil.dp2px(context, 24.0F), DensityUtil.dp2px(context, 11.0F))
        layoutParamsColor.topMargin = DensityUtil.dp2px(context, 2.0F)
        addView(mColorView, layoutParamsColor)
    }

    fun setCaption(caption: String) {
        mCaptionView.text = caption
    }

    fun setStatus(status: Int) {
        mColorView.setStatus(status)
    }

    fun setStatus(status1: Int, status2: Int) {
        mColorView.setStatus(status1, status2)
    }
}