package com.airia.drone.ui.view.base.set;

import android.content.Context
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.airia.drone.R
import com.airia.drone.ui.view.base.checkable.CheckedImageButton
import com.airia.drone.ui.view.base.checkable.OnCheckChangedListener
import com.airia.drone.ui.view.base.util.ViewUtil
import dji.v5.utils.common.DisplayUtil

class SettingCheckWidget : ConstraintLayout {
    private lateinit var mSetToggleIcon: ImageView
    private lateinit var mSetToggleTitle: TextView
    private lateinit var mSetToggleDes: TextView
    private lateinit var mSetToggleSw: CheckedImageButton

    private var mListener: OnCheckChangedListener? = null

    constructor(context: Context, attrs: AttributeSet): super(context, attrs) {
        init(attrs)
    }

    constructor(context: Context, attrs: AttributeSet, defStyleAttr: Int): super(context, attrs, defStyleAttr) {
        init(attrs)
    }

    fun setTitle(title: String?) {
        mSetToggleTitle.text = ViewUtil.nullToEmpty(title)
    }

    fun setDescription(description: String?) {
        if (TextUtils.isEmpty(description)) {
            mSetToggleDes.visibility = View.GONE
        } else {
            mSetToggleDes.text = ViewUtil.nullToEmpty(description)
            mSetToggleDes.visibility = View.VISIBLE
        }
    }

    fun check(check: Boolean) {
        mSetToggleSw.setChecked(check)
    }

    fun checked() = mSetToggleSw.isChecked()

    fun setIcon(icon: Drawable?) {
        if (icon == null) {
            mSetToggleIcon.visibility = GONE
        } else {
            mSetToggleIcon.setImageDrawable(icon)
            mSetToggleIcon.visibility = VISIBLE
        }
    }

    fun setOnCheckChangeListener(listener: OnCheckChangedListener?) {
        mListener = listener
    }

    private fun init(attrs: AttributeSet) {
        val view = View.inflate(getContext(), R.layout.setting_checked_layout, this)
        mSetToggleIcon = view.findViewById(R.id.setting_checked_icon)
        mSetToggleTitle = view.findViewById(R.id.setting_checked_title)
        mSetToggleDes = view.findViewById(R.id.setting_checked_des)
        mSetToggleSw = view.findViewById(R.id.setting_checked_sw)

        val array = getContext().obtainStyledAttributes(attrs, R.styleable.SettingCheckWidget)
        val title = array.getString(R.styleable.SettingCheckWidget_settingCheckTitle)
        val des = array.getString(R.styleable.SettingCheckWidget_settingCheckDes)
        val checked = array.getBoolean(R.styleable.SettingCheckWidget_settingChecked, false)
        val icon = array.getDrawable(R.styleable.SettingCheckWidget_settingCheckIcon)
        val style = array.getInt(R.styleable.SettingCheckWidget_settingCheckStyle, 0)
        val darkMode = array.getBoolean(R.styleable.SettingCheckWidget_darkMode, false);

        array.recycle()

        when (style) {
            0 -> {
                mSetToggleSw.setCheckedImageId(R.drawable.toggle_checked)
                mSetToggleSw.setNormalImageId(R.drawable.toggle_normal)
            }
            1 -> {
                mSetToggleSw.setCheckedImageId(R.drawable.check_normal)
                mSetToggleSw.setNormalImageId(R.drawable.check_checked)
                mSetToggleSw.setPadding(DisplayUtil.dipToPx(context, 8F).toInt())
            }
            2 -> {
                mSetToggleSw.setCheckedImageId(R.drawable.radio_normal)
                mSetToggleSw.setNormalImageId(R.drawable.radio_checked)
                mSetToggleSw.setPadding(DisplayUtil.dipToPx(context, 8F).toInt())
            }
        }
        mSetToggleSw.setOnClickListener { onClicked() }
        setOnClickListener { onClicked() }

        mSetToggleTitle.setTextColor(resources.getColor(if (darkMode) R.color.white else R.color.black))
        setTitle(title)
        setDescription(des)
        check(checked)
        setIcon(icon)
    }

    private fun onClicked() {
        var doneByUser = false
        if (mListener != null) {
            doneByUser = mListener!!.onCheckChanged(checked())
        }
        if (!doneByUser) {
            check(!checked())
        }
    }
}
