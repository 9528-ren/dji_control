package com.airia.drone.ui.view.base

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.airia.drone.R
import dji.v5.utils.common.DisplayUtil
import dji.v5.ux.core.extension.textColor
import dji.v5.ux.core.extension.textColorStateList

class StepAdjustTextWidget : LinearLayout {
    private var mContentView: TextView? = null

    private var mStartValue: Float = 0F
    private var mValueFormat: String = "%d"
    private var mMinValue: Float = Integer.MIN_VALUE.toFloat()
    private var mMaxValue: Float = Integer.MAX_VALUE.toFloat()

    private var mCallback: DataChangedCallback<Float>? = null

    private constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet) : super(context, attrs) {
        init(attrs)
    }

    constructor(context: Context, attrs: AttributeSet, defStyleAttr: Int) : super(
        context,
        attrs,
        defStyleAttr
    ) {
        init(attrs)
    }

    fun setDataChangedCallback(callback: DataChangedCallback<Float>) {
        mCallback = callback
    }

    fun setMinLimit(min: Float) {
        mMinValue = min
    }

    fun setMaxLimit(min: Float) {
        mMaxValue = min
    }

    fun setData(value: Float, format: String = "%.0f") {
        mStartValue = value
        mValueFormat = format
        updateContent(0F)
    }

    fun getData(): Float? {
        return mContentView?.tag?.toString()?.toFloat()
    }

    fun setAdjustOption(
        negativeOption: FloatArray?,
        positiveOption: FloatArray?,
        callback: Option2DesCallback? = null
    ) {
        removeAllViews()

        negativeOption?.forEach {
            addOptionItem(
                it,
                if (callback == null) String.format("%.0f", it) else callback!!.parse(it)
            )
        }

        addTextItem()

        positiveOption?.forEach {
            addOptionItem(
                it,
                if (callback == null) String.format("%.0f", it) else callback!!.parse(it)
            )
        }
    }

    private fun init(attrs: AttributeSet) {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL

        val array = context.obtainStyledAttributes(attrs, R.styleable.CheckableTextView)
        val darkMode = array.getBoolean(R.styleable.CheckableTextView_darkMode, false)

        array.recycle()

        //setDarkMode(darkMode)
    }

    interface Option2DesCallback {
        fun parse(raw: Float): String
    }

    private fun addTextItem() {
        mContentView = TextView(context)
        mContentView!!.setBackgroundResource(R.drawable.step_adjust_option_bg_normal)
        mContentView!!.gravity = Gravity.CENTER
        mContentView!!.textSize = 18F
        mContentView!!.textColor = Color.parseColor("#409DFE")
        updateContent(0F)

        val param =
            MarginLayoutParams(DisplayUtil.dip2px(context, 100f), DisplayUtil.dip2px(context, 40f))
        addMargin(param)
        addView(mContentView, param)
    }

    private fun updateContent(offset: Float) {
        mContentView?.apply {
            val tagBefore = tag
            if (tagBefore == null) {
                val tagNow = proLimit(mStartValue)
                tag = tagNow
                text = String.format(mValueFormat, tagNow)
            } else {
                val tagNow = proLimit(tagBefore.toString().toFloat() + offset)
                tag = tagNow
                val textBefore = text.toString()
                val textNow = String.format(mValueFormat, tagNow)
                text = textNow

                if (!textNow.equals(textBefore)) {
                    notifyDataChanged(tagNow)
                }
            }
        }
    }

    private fun addOptionItem(value: Float, des: String) {
        if (!TextUtils.isEmpty(des)) {
            val item = TextView(context)
            item.gravity = Gravity.CENTER
            item.setBackgroundResource(R.drawable.step_adjust_option_bg)
            item.setText(des)
            item.textSize = 18F
            item.textColorStateList = resources.getColorStateList(R.color.step_adjust_option_text)
            item.setOnClickListener {
                updateContent(value)
            }

            val param = MarginLayoutParams(
                DisplayUtil.dip2px(context, 52f),
                DisplayUtil.dip2px(context, 40f)
            )
            addMargin(param)
            addView(item, param)
        }
    }

    private fun addMargin(param: MarginLayoutParams) {
        if (childCount > 0) {
            param.leftMargin = DisplayUtil.dip2px(context, 8F)
        }
    }

    private fun proLimit(raw: Float): Float {
        if (raw > mMaxValue) {
            return mMaxValue
        }
        if (raw < mMinValue) {
            return mMinValue
        }
        return raw
    }

    private fun notifyDataChanged(raw: Float) {
        mCallback?.onDataChanged(raw)
    }
}