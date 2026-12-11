package com.airia.drone.payload.view

import android.content.Context
import android.os.Handler
import android.util.AttributeSet
import android.widget.FrameLayout
import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.payload.data.PlRespTowerInfo
import com.fczw.aipatrol.autopilot.FczwWideCameraFovAngle
import com.fczw.aipatrol.util.DegreeConvertUtil
import com.fczw.aipatrol.wp.WayPointKit
import dji.v5.common.utils.GpsUtils

class PlTowerInfoWidget : FrameLayout {
    companion object {
        const val TOWER_INFO_ITEM_SIZE = 40.0F

        const val TAG = "PlTowerInfoWidget"
    }

    private val mTowerInfoArray = ArrayList<DoubleArray>()

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        /* val width = 1440
        val height = 1080 */
        val width = 1600
        val height = 1200
        setMeasuredDimension(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(mRefreshRunnable)
    }

    fun setData(towerInfoArray: List<DoubleArray>?) {
        mTowerInfoArray.clear()
        if (towerInfoArray != null) {
            mTowerInfoArray.addAll(towerInfoArray)
        }

        notifyDataChanged()


        removeCallbacks(mRefreshRunnable)
        post(mRefreshRunnable)
    }

    fun reset() {
        mTowerInfoArray.clear()
        removeCallbacks(mRefreshRunnable)
        notifyDataChanged()
    }

    private fun notifyDataChanged() {
        removeAllViews()

        val viewWidth = width
        val viewHeight = height
        if (viewWidth == 0 || viewHeight == 0) {
            return
        }

        if (mTowerInfoArray.isEmpty()) {
            return
        }

        val pitchAngleW = FczwWideCameraFovAngle.M_3_SERIAL.getPitchFovAngle()
        val yawAngleW = FczwWideCameraFovAngle.M_3_SERIAL.getYawFovAngle()

        mTowerInfoArray.forEach { towerInfoItem ->
            if (!PlRespTowerInfo.towerItemInfoValid(towerInfoItem)) {
                return
            }

            val crtAlt = AiriaDroneStatus.getDroneStatus().getRelativeAltWithTakeOffAlt()
            if (crtAlt == null) {
                return
            }
            val crtLat = AiriaDroneStatus.getDroneStatus().latitude
            val crtLng = AiriaDroneStatus.getDroneStatus().longitude
            val crtHead = DegreeConvertUtil.toMinus180To0To180(AiriaDroneStatus.getDroneStatus().aircraftYaw + AiriaDroneStatus.getDroneStatus().gimbalYawRelative)
            val crtGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch

            val towerLat = towerInfoItem[0]
            val towerLng = towerInfoItem[1]
            val towerAbsAlt = towerInfoItem[2]

            // 计算xOffset
            val crt2TowerAngle = WayPointKit.getA(crtLat, crtLng, towerLat, towerLng)
            val yawDiff = DegreeConvertUtil.minusYawWithFuhao(crt2TowerAngle, crtHead)
            val xOffset = yawDiff / yawAngleW * viewWidth

            // 计算yOffset
            val altDiff = towerAbsAlt - crtAlt
            val dis = GpsUtils.distance(crtLat, crtLng, towerLat, towerLng);
            val vAngle2Tower = Math.toDegrees(Math.atan2(altDiff, dis))
            val vAngleDiff = vAngle2Tower - crtGimbalPitch
            val yOffset = vAngleDiff / pitchAngleW * viewHeight

            val cx = viewWidth / 2.0 + xOffset
            val cy = viewHeight / 2.0 - yOffset

            if (cx > viewWidth || cy > viewHeight || cx < 0 || cy < 0) {
                return
            }

            buildAndAddTowerInfoItemView(cx, cy)
        }
    }

    private fun buildAndAddTowerInfoItemView(cx: Double, cy: Double) {
        val towerInfoItemView = PlTowerInfoItemWidget1(context)
        val layoutParams =
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT) as
                        MarginLayoutParams
        layoutParams.leftMargin = (cx - towerInfoItemView.getViewOffsetX()).toInt()
        layoutParams.topMargin = (cy - towerInfoItemView.getViewOffsetY()).toInt()

        towerInfoItemView.layoutParams = layoutParams
        addView(towerInfoItemView)
    }

    private val mRefreshRunnable =
            object : Runnable {
                override fun run() {
                    notifyDataChanged()
                    postDelayed(this, 100)
                }
            }

    private fun init() {}
}
