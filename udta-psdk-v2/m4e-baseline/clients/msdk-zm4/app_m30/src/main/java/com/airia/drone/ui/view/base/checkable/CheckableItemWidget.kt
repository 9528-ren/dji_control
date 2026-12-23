package com.airia.drone.ui.view.base.checkable

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.airia.drone.R
import com.airia.drone.ui.view.base.util.ViewUtil

class CheckableItemWidget : LinearLayout, CheckableItemInterface<String> {
    private lateinit var mCheckBtnToggle: CheckedImageButton
    private lateinit var mCheckBtnTitle: TextView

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

    fun setDarkMode(darkMode: Boolean) {
        mCheckBtnTitle.setTextColor(resources.getColor(if (darkMode) R.color.white else R.color.black))
    }

    fun hideTitle(hideTitle: Boolean) {
        mCheckBtnTitle.visibility = if (hideTitle) View.GONE else View.VISIBLE
    }

    fun setTitle(title: String?) {
        mCheckBtnTitle.text = ViewUtil.nullToEmpty(title)
    }

    fun setMultiChoice(multiChoice: Boolean) {
        if (multiChoice) {
            mCheckBtnToggle.setNormalImageId(R.drawable.check_normal)
            mCheckBtnToggle.setCheckedImageId(R.drawable.check_checked)
        } else {
            mCheckBtnToggle.setNormalImageId(R.drawable.radio_normal)
            mCheckBtnToggle.setCheckedImageId(R.drawable.radio_checked)
        }
    }

    fun check(check: Boolean) {
        mCheckBtnToggle.setChecked(check)
    }

    fun checked() = mCheckBtnToggle.isChecked()

    private fun init(attrs: AttributeSet?) {
        setOnClickListener {
            check(!checked())
        }
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL

        var title: String? = null
        var hideTitle = false
        var multiChoice = false
        var darkMode = false
        if (attrs != null) {
            val array = context.obtainStyledAttributes(attrs, R.styleable.CheckableItemWidget)
            title = array.getString(R.styleable.CheckableItemWidget_checkableItemTitle)
            hideTitle =
                array.getBoolean(R.styleable.CheckableItemWidget_checkableItemHideTitle, false)
            multiChoice =
                array.getBoolean(R.styleable.CheckableItemWidget_checkableItemMultiChoice, false)
            darkMode = array.getBoolean(R.styleable.CheckableItemWidget_darkMode, false)

            array.recycle()
        }

        val view = View.inflate(context, R.layout.check_radio_btn_layout, this)
        mCheckBtnToggle = view.findViewById(R.id.check_radio_btn_toggle)
        mCheckBtnTitle = view.findViewById(R.id.check_radio_btn_title)

        mCheckBtnToggle.isClickable = false
        setMultiChoice(multiChoice)

        check(false)
        hideTitle(hideTitle)
        setDarkMode(darkMode)
        setTitle(title)
    }

    override fun initStyle(itemStyle: CheckableItemStyle) {
        setMultiChoice(itemStyle.isMultiChoice)
        setDarkMode(itemStyle.isDarkMode)
    }

    override fun onCheckChanged(checkedNow: Boolean) {
        check(checkedNow)
    }

    override fun getCheckedData(): String {
        return mCheckBtnTitle.text.toString()
    }
}