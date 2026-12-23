package com.airia.drone.payload.view

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.payload.view.data.PlShootPointInfo
import com.airia.drone.payload.view.PlShootPointItemBaseWidget
import com.fczw.aipatrol.autopilot.FczwWideCameraFovAngle
import com.fczw.aipatrol.util.DegreeConvertUtil
import com.fczw.aipatrol.wp.WayPointKit
import dji.v5.common.utils.GpsUtils
import com.tencent.mars.xlog.Log

class PlShootPointWidget : FrameLayout {
    companion object {
        const val TAG = "PlShootPointWidget"
        private const val VIEW_WIDTH = 1600
        private const val VIEW_HEIGHT = 1200
    }

    private var mScreenRatioDegree: Float? = null

    init {
        mScreenRatioDegree = Math.toDegrees(Math.atan2(VIEW_HEIGHT.toDouble(), VIEW_WIDTH.toDouble())).toFloat()
    }

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    fun setData(plShootPointInfoList: List<PlShootPointInfo>?) {
        removeAllViews()

        if (plShootPointInfoList == null) {
            return;
        }
        
        var towerTopInfo = plShootPointInfoList!!.firstOrNull() {
            (it.type == PlShootPointInfo.TYPE_TOWER)
        }
        if (towerTopInfo == null) {
            return
        }

        plShootPointInfoList!!.forEach {
            if (it.type == PlShootPointInfo.TYPE_OBS) {
                val degree2ShootPoint = WayPointKit.getA(towerTopInfo.lat, towerTopInfo.lng, it.lat, it.lng)
                val offsetDegree2Crt = DegreeConvertUtil.minusYawWithFuhao(degree2ShootPoint, AiriaDroneStatus.getDroneStatus().aircraftYaw)

                val direction: Int
                val rightTopDegree = 90 - mScreenRatioDegree!!
                val rightBottomDegree = 90 + mScreenRatioDegree!!
                val leftTopDegree = -90 + mScreenRatioDegree!!
                val leftBottomDegree = -90 - mScreenRatioDegree!!


                if (offsetDegree2Crt > rightTopDegree && offsetDegree2Crt < rightBottomDegree) {
                    direction = PlShootPointItemObsWidget.DIRECTION_RIGHT
                } else if (offsetDegree2Crt > leftBottomDegree && offsetDegree2Crt < leftTopDegree) {
                    direction = PlShootPointItemObsWidget.DIRECTION_LEFT
                } else if (offsetDegree2Crt > leftTopDegree && offsetDegree2Crt < rightTopDegree) {
                    direction = PlShootPointItemObsWidget.DIRECTION_UP
                } else {
                    direction = PlShootPointItemObsWidget.DIRECTION_DOWN
                }

                val itemWidget = PlShootPointItemObsWidget(context)
                itemWidget.setData(it)
                itemWidget.layoutParams = itemWidget.getLayoutParam(VIEW_WIDTH, VIEW_HEIGHT, direction)
                addView(itemWidget)
            }
        }

    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(VIEW_WIDTH, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(VIEW_HEIGHT, MeasureSpec.EXACTLY))
    }

    private fun init() {}
}