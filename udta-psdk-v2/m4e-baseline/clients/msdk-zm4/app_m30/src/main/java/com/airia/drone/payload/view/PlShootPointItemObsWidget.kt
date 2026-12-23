package com.airia.drone.payload.view

import android.content.Context
import android.os.Handler
import android.util.AttributeSet
import android.view.ViewGroup
import android.widget.ImageView
import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.payload.view.data.PlShootPointInfo
import com.fczw.aipatrol.autopilot.FczwWideCameraFovAngle
import com.fczw.aipatrol.util.DegreeConvertUtil
import com.fczw.aipatrol.wp.WayPointKit
import dji.v5.common.utils.GpsUtils
import com.airia.drone.R
import android.graphics.Color
import android.widget.RelativeLayout
import android.widget.TextView
import dji.v5.utils.common.DisplayUtil

class PlShootPointItemObsWidget : PlShootPointItemBaseWidget {
    companion object {
        const val TAG = "PlShootPointItemObsWidget"
        const val ICON_WIDTH = 159.0F
        const val ICON_HEIGHT = 455.0F

        const val DIRECTION_RIGHT = 0
        const val DIRECTION_LEFT = 1
        const val DIRECTION_UP = 2
        const val DIRECTION_DOWN = 3
    }

    private val mViewWidth = DisplayUtil.dip2px(context, ICON_WIDTH)
    private val mViewHeight = DisplayUtil.dip2px(context, ICON_HEIGHT)

    private lateinit var mIcon: ImageView
    private lateinit var mName: TextView
    
    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    fun getLayoutParam(viewWidth: Int, viewHeight: Int, direction: Int): MarginLayoutParams {
        val layoutParams =
                            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT) as
                                    MarginLayoutParams
        if (direction < DIRECTION_UP) {
            if (direction == DIRECTION_LEFT) {
                setScaleX(-1.0F)
                layoutParams.leftMargin = 0
            } else {
                layoutParams.leftMargin = (viewWidth - getViewWidth()).toInt()
            }
            layoutParams.topMargin = (viewHeight / 2.0 - getViewHeight() / 2.0).toInt()
        } else {
            if (direction == DIRECTION_UP) {
                setRotationWithPivot(-90.0F)
                layoutParams.topMargin = getViewWidth().toInt()
                layoutParams.leftMargin = (viewWidth / 2.0 - getViewHeight() / 2.0F).toInt()
            } else {
                setRotationWithPivot(90.0F)
                layoutParams.topMargin = (viewHeight - getViewWidth()).toInt()
                layoutParams.leftMargin = (viewWidth / 2.0 + getViewHeight() / 2.0F).toInt()
            }
        }


        if (direction < DIRECTION_UP) {
            if (direction == DIRECTION_LEFT) {
                mName.scaleX = -1.0F
            }
        } else {
            if (direction == DIRECTION_UP) {
                mName.rotation = 90.0F
            } else {
                mName.rotation = -90.0F
            }
        }
        return layoutParams
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(mViewWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(mViewHeight, MeasureSpec.EXACTLY))
    }

    override fun inflateItemView(shootPointInfo: PlShootPointInfo) {
        mIcon.setImageResource(R.drawable.ic_shoot_point_obs)
    }

    override fun getViewWidth() = mViewWidth

    override fun getViewHeight() = mViewHeight

    private fun init() {
        mIcon = ImageView(context)
        mIcon.scaleType = ImageView.ScaleType.FIT_CENTER

        val iconLayoutParam = ViewGroup.LayoutParams(mViewWidth, mViewHeight)
        addView(mIcon, iconLayoutParam)

        mName = TextView(context)
        mName.textSize = 16.0F
        mName.setTextColor(Color.WHITE)
        mName.text = "障碍物"

        val nameLayoutParam = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        nameLayoutParam.addRule(CENTER_VERTICAL)
        (nameLayoutParam as MarginLayoutParams).leftMargin = DisplayUtil.dip2px(context, 10.0F);
        addView(mName, nameLayoutParam)
    }

    private fun setRotationWithPivot(degrees: Float) {
        pivotX = 0.0F
        pivotY = 0.0F
        rotation = degrees
    }
}
