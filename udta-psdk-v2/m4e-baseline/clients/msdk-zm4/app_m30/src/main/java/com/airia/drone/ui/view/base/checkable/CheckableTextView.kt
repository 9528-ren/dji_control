package com.airia.drone.ui.view.base.checkable

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewParent
import androidx.appcompat.widget.AppCompatTextView
import com.airia.drone.R
import dji.v5.utils.common.DisplayUtil

class CheckableTextView : AppCompatTextView, CheckableItemInterface<String> {
    private var mChecked: Boolean = false
    private var mDarkMode: Boolean = false
    private var mOnCheckedChangeListener: OnCheckedChangeListener? = null
    private var mAutoClickEnabled: Boolean = true

    constructor(context: Context) : super(context) {
        init(null)
    }

    constructor(context: Context, attrs: AttributeSet) : super(context, attrs) {
        init(attrs)
    }

    constructor(context: Context, attrs: AttributeSet, defStyle: Int) : super(
        context,
        attrs,
        defStyle
    ) {
        init(attrs)
    }

    interface OnCheckedChangeListener {
        fun onCheckedChanged(view: CheckableTextView, isChecked: Boolean)
    }

    fun setOnCheckedChangeListener(listener: OnCheckedChangeListener?) {
        mOnCheckedChangeListener = listener
    }

    fun setDarkMode(darkMode: Boolean) {
        mDarkMode = darkMode
        setTextColor(resources.getColor(if (mDarkMode) R.color.white else R.color.black6))
    }

    fun check(check: Boolean) {
        mChecked = check
        if (check) {
            setBackgroundResource(R.drawable.checked_text_checked)
        } else {
            setBackgroundResource(if (mDarkMode) R.drawable.bg_radius_3dp_a8a8a8 else R.drawable.checked_text_dark_normal)
        }
    }

    fun checked() = mChecked

    fun setAutoClickEnabled(enabled: Boolean) {
        mAutoClickEnabled = enabled
        updateClickListener()
    }

    private fun isManagedByCheckableLayout(): Boolean {
        var parent: ViewParent? = parent
        while (parent != null) {
            if (parent is CheckableLayout) {
                return true
            }
            parent = parent.parent
        }
        return false
    }

    private fun updateClickListener() {
        val managedByLayout = isManagedByCheckableLayout()

        if (managedByLayout) {
            return
        }

        if (mAutoClickEnabled) {
            setOnClickListener {
                toggle()
            }
        } else {
            setOnClickListener(null)
        }
    }

    private fun init(attrs: AttributeSet?) {
        setSingleLine()
        gravity = Gravity.CENTER
        var paddingTop = DisplayUtil.dipToPx(context, 2F).toInt()
        var paddingBottom = paddingTop
        var paddingStart = paddingTop * 2
        var paddingEnd = paddingLeft

        minWidth = DisplayUtil.dipToPx(context, 74F).toInt()

        var darkMode = false
        var textSizeSp = 16f
        var check = false
        var autoClickEnabled = true
        if (attrs != null) {
            val array = context.obtainStyledAttributes(attrs, R.styleable.CheckableTextView, 0, 0)
            darkMode = array.getBoolean(R.styleable.CheckableTextView_darkMode, false)
            // 读取系统属性 android:textSize
            val textSizePx =
                array.getDimensionPixelSize(R.styleable.CheckableTextView_android_textSize, -1)
            if (textSizePx != -1) {
                textSizeSp = textSizePx.toFloat() / resources.displayMetrics.scaledDensity
            }
            check = array.getBoolean(R.styleable.CheckableTextView_check, false)
            autoClickEnabled = array.getBoolean(R.styleable.CheckableTextView_autoClickEnabled, true)
            paddingTop =
                array.getDimensionPixelSize(R.styleable.CheckableTextView_paddingTop, paddingTop)
            paddingStart =
                array.getDimensionPixelSize(
                    R.styleable.CheckableTextView_paddingStart,
                    paddingStart
                )
            paddingEnd =
                array.getDimensionPixelSize(R.styleable.CheckableTextView_paddingEnd, paddingEnd)
            paddingBottom =
                array.getDimensionPixelSize(
                    R.styleable.CheckableTextView_paddingBottom,
                    paddingBottom
                )
            minWidth = array.getDimensionPixelSize(R.styleable.CheckableTextView_minWidth, minWidth)
            array.recycle()
        }
        setTextSize(textSizeSp)
        setDarkMode(darkMode)
        check(check)
        setPadding(paddingStart, paddingTop, paddingEnd, paddingBottom)
        mAutoClickEnabled = autoClickEnabled

        post {
            updateClickListener()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateClickListener()
    }

    fun toggle() {
        mChecked = !mChecked
        check(mChecked)
        mOnCheckedChangeListener?.onCheckedChanged(this, mChecked)
    }

    fun setChecked(checked: Boolean, notifyListener: Boolean = true) {
        if (mChecked != checked) {
            mChecked = checked
            check(mChecked)
            if (notifyListener) {
                mOnCheckedChangeListener?.onCheckedChanged(this, mChecked)
            }
        }
    }

    /**
     * 动态设置文字大小
     * @param size 文字大小，单位为 sp
     */
    override fun setTextSize(size: Float) {
        super.setTextSize(size)
    }

    override fun initStyle(itemStyle: CheckableItemStyle) {
        setDarkMode(itemStyle.isDarkMode)
    }

    override fun onCheckChanged(checkedNow: Boolean) {
        check(checkedNow)
    }

    override fun getCheckedData(): String {
        return text.toString()
    }
}