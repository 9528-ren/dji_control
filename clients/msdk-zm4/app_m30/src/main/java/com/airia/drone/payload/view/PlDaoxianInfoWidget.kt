package com.airia.drone.payload.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.payload.data.PlRespDaoxianInfo
import com.fczw.aipatrol.autopilot.FczwWideCameraFovAngle
import com.tencent.mars.xlog.Log
import dji.v5.utils.common.DisplayUtil

class PlDaoxianInfoWidget : View {
    companion object {
        const val TAG = "PlDaoxianInfoWidget"
    }

    private val mLineData: MutableList<PlRespDaoxianInfo.PlRespDaoxianItemInfo> = mutableListOf()
    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    // 1.42,0.99,-3.39,
    // 5.35,0.89,-3.59,
    // 1.47,-0.55,-3.49,
    // 4.22,-0.62,-3.58
    fun setData(data: List<PlRespDaoxianInfo.PlRespDaoxianItemInfo>?) {
        val dataEmptyBefore: Boolean
        val dataEmptyNow = (data == null || data.size < 1)

        synchronized(mLineData) {
            dataEmptyBefore = mLineData.isEmpty()
            mLineData.clear()

            if (!dataEmptyNow) {
                mLineData.addAll(data!!)
            }
        }

        val noNeed2Draw = (dataEmptyBefore && dataEmptyNow);
        if (!noNeed2Draw) {
            postInvalidate()
        }
    }

    fun reset() {
        synchronized(mLineData) {
            mLineData.clear()
        }

        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val viewWidth = width
        val viewHeight = height

        Log.i(TAG, "onDraw view: %s, %s", viewWidth, viewHeight)
        if (viewWidth < 1 || viewHeight < 1) {
            return
        }

        val realViewWidth = (height * 4.0 / 3.0).toInt()
        val realViewHeight = height
        Log.i(TAG, "realView: %s, %s", realViewWidth, realViewHeight)

        // 计算X方向的偏移量（画面居中）
        val xOffset = (viewWidth - realViewWidth) / 2f

        val pitchAngleW = FczwWideCameraFovAngle.M_3_SERIAL.getPitchFovAngle()
        val yawAngleW = FczwWideCameraFovAngle.M_3_SERIAL.getYawFovAngle()

        val crtGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch

        val endOutput = FloatArray(2)
        val startOutput = FloatArray(2)

        // 创建数据快照，避免并发修改异常
        val snapshot = synchronized(mLineData) {
            mLineData.toList()
        }

        snapshot.forEach { lineItem ->
            val nearOffsetX = lineItem.nearOffsetX
            val nearOffsetY = lineItem.nearOffsetY
            val nearOffsetZ = lineItem.nearOffsetZ

            val remoteOffsetX = lineItem.remoteOffsetX
            val remoteOffsetY = lineItem.remoteOffsetY
            val remoteOffsetZ = lineItem.remoteOffsetZ

            // 只绘制下方导线
            if (nearOffsetZ < 0 || remoteOffsetZ < 0) {
                return@forEach
            }
            // 只绘制前方导线
            if (nearOffsetX < 0 || remoteOffsetX < 0) {
                return@forEach
            }

            // 计算起点坐标
            realXy2ViewXy(
                startOutput,
                nearOffsetX,
                nearOffsetY,
                nearOffsetZ,
                crtGimbalPitch,
                realViewWidth,
                realViewHeight,
                yawAngleW,
                pitchAngleW
            )
            val startX = startOutput[0] + xOffset
            val startY = startOutput[1]

            // 计算终点坐标
            realXy2ViewXy(
                endOutput,
                remoteOffsetX,
                remoteOffsetY,
                remoteOffsetZ,
                crtGimbalPitch,
                realViewWidth,
                realViewHeight,
                yawAngleW,
                pitchAngleW
            )
            val endX = endOutput[0] + xOffset
            val endY = endOutput[1]

            Log.i(TAG, "line item: %s, %s, %s, %s", startX, startY, endX, endY)

//            // 检查坐标是否在视图范围内
//            val startOutOfBounds =
//                startX > viewWidth || startY > viewHeight || startX < 0 || startY < 0
//            val endOutOfBounds = endX > viewWidth || endY > viewHeight || endX < 0 || endY < 0
//
//            // 仅在两个点都超出边界时才不绘制
//            if (startOutOfBounds && endOutOfBounds) {
//                return@forEach
//            }

            canvas.drawLine(startX, startY, endX, endY, mPaint)
        }
    }

    private fun realXy2ViewXy(
        output: FloatArray,
        realOffsetX: Double,
        realOffsetY: Double,
        realOffsetZ: Double,
        crtGimbalPitch: Double,
        viewWidth: Int,
        viewHeight: Int,
        yawAngleW: Double,
        pitchAngleW: Double
    ) {
        // 计算xOffset
        val yawDiff = Math.toDegrees(Math.atan2(realOffsetY, realOffsetX))
        val xOffset = yawDiff / yawAngleW * viewWidth

        // 计算yOffset
        val vAngle2Tower = Math.toDegrees(Math.atan2(-realOffsetZ, realOffsetX))
        val vAngleDiff = vAngle2Tower - crtGimbalPitch
        val yOffset = vAngleDiff / pitchAngleW * viewHeight

        val cx = viewWidth / 2.0 + xOffset
        val cy = viewHeight / 2.0 - yOffset

        output[0] = cx.toFloat()
        output[1] = cy.toFloat()
    }

    private fun init() {
        mPaint.color = Color.WHITE
        mPaint.strokeWidth = DisplayUtil.dip2px(getContext(), 2.0F).toFloat()
    }
}
