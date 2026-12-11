package com.airia.drone.ui.view.base

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.SeekBar
import android.widget.SeekBar.OnSeekBarChangeListener
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.airia.drone.R
import com.airia.drone.ui.view.base.util.ViewUtil
import java.text.NumberFormat

class StepAdjustProgressWidget : ConstraintLayout {
    private lateinit var mStepAdjustProgressTitle: TextView
    private lateinit var mStepAdjustProgressPlus: View
    private lateinit var mStepAdjustProgressMinus: View
    private lateinit var mStepAdjustProgressData: TextView
    private lateinit var mStepAdjustProgressSb: SeekBar

    private constructor(context: Context): super(context)

    constructor(context: Context, attrs: AttributeSet): super(context, attrs) {
        init(attrs)
    }

    constructor(context: Context, attrs: AttributeSet, defStyleAttr: Int): super(context, attrs, defStyleAttr) {
        init(attrs)
    }

    fun getData(): Float {
        return mStepAdjustProgressData.text.toString().toFloat()
    }

    private fun init(attrs: AttributeSet) {
        val view = View.inflate(context, R.layout.step_adjust_progress_layout, this)
        mStepAdjustProgressTitle = view.findViewById(R.id.step_adjust_progress_title)
        mStepAdjustProgressData = view.findViewById(R.id.step_adjust_progress_data)
        mStepAdjustProgressPlus = view.findViewById(R.id.step_adjust_progress_plus)
        mStepAdjustProgressMinus = view.findViewById(R.id.step_adjust_progress_minus)
        mStepAdjustProgressSb = view.findViewById(R.id.step_adjust_progress_sb)

        var title: String? = null
        var minProgress: Float = 0F
        var maxProgress: Float = 0F
        var step = 1F
        var data: Float = minProgress
        var accuracy = 0
        var darkMode = false
        if (attrs != null) {
            val array = context.obtainStyledAttributes(attrs, R.styleable.StepAdjustProgressWidget)
            title = array.getString(R.styleable.StepAdjustProgressWidget_stepAdjustProgressTitle)
            minProgress = array.getFloat(R.styleable.StepAdjustProgressWidget_stepAdjustProgressMin, 0F)
            maxProgress = array.getFloat(R.styleable.StepAdjustProgressWidget_stepAdjustProgressMax, 0F)
            step = array.getFloat(R.styleable.StepAdjustProgressWidget_stepAdjustProgressStep, 1F)
            data = array.getFloat(R.styleable.StepAdjustProgressWidget_stepAdjustProgressData, minProgress)
            accuracy = array.getInteger(R.styleable.StepAdjustProgressWidget_stepAdjustProgressAccuracy, 0)
            darkMode = array.getBoolean(R.styleable.StepAdjustProgressWidget_darkMode, false)

            array.recycle()
        }

        mStepAdjustProgressTitle.setTextColor(resources.getColor(if (darkMode) R.color.white else R.color.black))
        mStepAdjustProgressData.setTextColor(resources.getColor(if (darkMode) R.color.white else R.color.black))

        mStepAdjustProgressTitle.setText(ViewUtil.nullToEmpty(title))

        mStepAdjustProgressSb.setOnSeekBarChangeListener(object : OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val data = progress * step + minProgress

                val format = NumberFormat.getInstance()
                format.setMaximumFractionDigits(accuracy)
                mStepAdjustProgressData.setText(format.format(data))
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        if (minProgress + step < maxProgress) {
            val power = Math.pow(10.0, accuracy.toDouble())
            // setMin需要 O 及以上，所以使用默认min：0
            //mStepAdjustProgressSb.setMin((minProgress * Math.pow(10.0, accuracy.toDouble())).toInt())
            val offset = (maxProgress * power).toInt() - (minProgress * power).toInt()
            val temp = (step * power).toInt()
            var max = offset / temp
            if (offset % temp != 0) {
                max++
            }
            mStepAdjustProgressSb.setMax(max)
            val temp1 = ((data - minProgress) * power).toInt()
            var progress = temp1 / temp
            if (temp1 % temp != 0) {
                progress++
            }
            mStepAdjustProgressSb.setProgress(progress)
        }

        mStepAdjustProgressMinus.setOnClickListener {
            mStepAdjustProgressSb.setProgress(mStepAdjustProgressSb.progress - 1)
        }
        mStepAdjustProgressPlus.setOnClickListener {
            mStepAdjustProgressSb.setProgress(mStepAdjustProgressSb.progress + 1)
        }
    }
}