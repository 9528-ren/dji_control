package com.airia.drone.payload.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.view.View
import android.content.res.TypedArray
import com.airia.drone.R

class PlStatusItemColorWidget : View {
    companion object {
        private val TAG = "PlStatusItemColorWidget"

        val STATUS_NONE = -1
        val STATUS_UNKNOWN = 0
        val STATUS_OK = 1
        val STATUS_WARNING = 2
        val STATUS_ERROR = 3
    }

    private lateinit var mPaint: Paint
    private var mStatusArray = arrayOf(STATUS_NONE, STATUS_NONE)

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet) : super(context, attrs) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet, defStyleAttr: Int) : super(context, attrs, defStyleAttr) {
        init()
    }

    fun setStatus(status: Int) {
        mStatusArray[0] = status

        postInvalidate()
    }

    fun setStatus(status1: Int, status2: Int) {
        mStatusArray[0] = status1
        mStatusArray[1] = status2

        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val width = getWidth()
        val height = getHeight()
        if (width <= 0 || height <= 0) {
            return
        }

        val status1 = mStatusArray[0]
        val status2 = mStatusArray[1]

        val status1Valid = (status1 != STATUS_NONE)
        val status2Valid = (status2 != STATUS_NONE)

        var count = if (status1Valid) 1 else 0
        count += if (status2Valid) 1 else 0

        if (count == 0) {
            return
        }

        if (status1Valid) {
            mPaint.color = context.getResources().getColor(getStatusColor(status1))
            canvas!!.drawRect(0f, 0f, width.toFloat() / count, height.toFloat(), mPaint)
        }

        if (status2Valid) {
            mPaint.color = context.getResources().getColor(getStatusColor(status2))
            canvas!!.drawRect(width.toFloat() / count, 0f, width.toFloat(), height.toFloat(), mPaint)
        }
    }

    private fun getStatusColor(status: Int): Int {
        return when (status) {
            STATUS_OK -> android.R.color.holo_green_dark
            STATUS_WARNING -> android.R.color.holo_orange_dark
            STATUS_ERROR -> android.R.color.holo_red_dark
            else -> android.R.color.darker_gray
        }
    }

    private fun init() {
        mPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        mPaint.style = Paint.Style.FILL
    }
}