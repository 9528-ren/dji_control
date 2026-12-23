package com.airia.drone.payload.view

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.graphics.Paint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import androidx.annotation.ColorInt
import com.airia.drone.payload.obs.data.ObsData
import com.airia.drone.payload.core.PlObsDataManager
import com.airia.drone.payload.util.DensityUtil
import kotlin.math.abs
import kotlin.math.round

class PlObsView(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val TAG = "PlObsView"
    // 是否绘制xy轴
    private val VIEW_DRAW_XY_AXIS = false
    // 是否绘制坐标
    private val VIEW_DRAW_COORDINATE = true
    // 显示前方N米，垂直距离[-N米，N米]范围内的障碍物信息
    private val FORWARD_DISTANCE_RANGE = 5
    private val VERTICAL_DISTANCE_RANGE = 10

    private val OBS_DOT_RADIUS = 5.0F
    private val OBS_TRIANGLE_SIZE = 6.0F

    private val mPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val mObsDataAdjustedList = ArrayList<ObsData>(PlObsDataManager.MAX_OBS_COUNT)
    private val mObsDataRawList = ArrayList<ObsData>(PlObsDataManager.MAX_OBS_COUNT)
    private val mRemovedIndexSet = HashSet<Int>()

    private var mDaoXianMaxH = Double.NaN
    private var mDaoXianMaxV = Double.NaN
    private var mObsMaxH = Double.NaN
    private var mObsMaxV = Double.NaN
    private var mSlope = Double.NaN

    init {
        mPaint.strokeWidth = DensityUtil.sp2px(context, 1.0F).toFloat()
        mPaint.textSize = DensityUtil.sp2px(context, 12.0F).toFloat()

        for (i in 0 until PlObsDataManager.MAX_OBS_COUNT) {
            mObsDataAdjustedList.add(ObsData.buildEmpty())
        }

        for (i in 0 until PlObsDataManager.MAX_OBS_COUNT) {
            mObsDataRawList.add(ObsData.buildEmpty())
        }
    }

    private var mLstUpdateTime = -1L

    fun setData(dataRaw: List<ObsData>, dataAdjusted: List<ObsData>, removedIndexSet: HashSet<Int>) {
        mRemovedIndexSet.clear()
        mRemovedIndexSet.addAll(removedIndexSet)

        var maxHOffset = 0.0
        var maxVOffset = 0.0

        mObsDataAdjustedList.forEachIndexed { _positon, _it ->
            val item = dataAdjusted[_positon]
            _it.update(item)
                
            if (item.valid()) {
                maxHOffset = maxOf(maxHOffset, item.getHOffset())
                if (abs(item.getVOffset()) > abs(maxVOffset)) {
                    maxVOffset = item.getVOffset()
                }
            }
        }
        mObsDataRawList.forEachIndexed { _positon, _it ->
            val item = dataRaw[_positon]
            _it.update(item)
        }

        if (maxHOffset > FORWARD_DISTANCE_RANGE || abs(maxVOffset) > VERTICAL_DISTANCE_RANGE) {
            //Log.i(TAG, "setData, warn(out of range), maxHOffset: $maxHOffset, maxVOffset: $maxVOffset")
        }
    }

    fun setControlPointData(daoXianMaxH: Double, daoXianMaxV: Double, obsMaxH: Double, obsMaxV: Double, slope: Double) {
        mDaoXianMaxH = daoXianMaxH
        mDaoXianMaxV = daoXianMaxV
        mObsMaxH = obsMaxH
        mObsMaxV = obsMaxV
        mSlope = slope

        // 限制view的刷新率不超过60fps
        val crtTime = System.currentTimeMillis()
        if (crtTime - mLstUpdateTime < (1000 / 30)) {
            return
        }
        mLstUpdateTime = crtTime

        invalidate()
    }

    fun reset() {
        mObsDataAdjustedList.forEach { it.reset() }
        mObsDataRawList.forEach { it.reset() }

        mDaoXianMaxH = Double.NaN
        mDaoXianMaxV = Double.NaN
        mObsMaxH = Double.NaN
        mObsMaxV = Double.NaN
        mSlope = Double.NaN
        mLstUpdateTime = -1L

        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val paddingX = DensityUtil.dp2px(context, 8.0F).toFloat()
        val paddingY = DensityUtil.dp2px(context, 18.0F).toFloat()
        val viewWidth = getWidth() - paddingX * 2
        val viewHeight = getHeight() - paddingY * 2
        if (viewWidth < 1 || viewHeight < 1) {
            return
        }
        val halfViewHeight = viewHeight / 2.0

        if (VIEW_DRAW_XY_AXIS) {
            mPaint.color = Color.WHITE
            mPaint.style = Paint.Style.FILL
            // 绘制x轴
            canvas.drawLine(paddingX, paddingY + halfViewHeight.toFloat(), viewWidth + paddingX, paddingY + halfViewHeight.toFloat(), mPaint)
            // 绘制刻度
            val KEDU_SIZE = DensityUtil.dp2px(context, 3.0F).toFloat()
            val textKeduMarginTop = DensityUtil.dp2px(context, 4.0F)
            for (i in 1 .. FORWARD_DISTANCE_RANGE) {
                val startX = (paddingX + viewWidth / FORWARD_DISTANCE_RANGE * i).toFloat()
                val startY = paddingY + halfViewHeight.toFloat()
                val endY = (startY + KEDU_SIZE).toFloat()

                canvas.drawLine(startX, startY, startX, endY, mPaint)
                val textWidth = mPaint.measureText(i.toString())
                val textHeight = mPaint.fontMetrics.bottom - mPaint.fontMetrics.top

                canvas.drawText(i.toString(), startX - textWidth / 2.0F, endY + textHeight / 2.0F + textKeduMarginTop, mPaint)
            }

            // 绘制y轴
            canvas.drawLine(paddingX, paddingY, paddingX, viewHeight + paddingY, mPaint)
            val yKeduStep = 5
            // 绘制刻度
            for (i in 0 until VERTICAL_DISTANCE_RANGE step yKeduStep) {
                val startX = paddingX
                val startY = (paddingY + halfViewHeight / VERTICAL_DISTANCE_RANGE * i).toFloat()
                val endX = (startX + KEDU_SIZE).toFloat()

                canvas.drawLine(startX, startY, endX, startY, mPaint)
                val des = (VERTICAL_DISTANCE_RANGE - i).toString()
                val textWidth = mPaint.measureText(des)
                val textHeight = mPaint.fontMetrics.bottom - mPaint.fontMetrics.top

                canvas.drawText(des, endX + textWidth / 2.0F + textKeduMarginTop, startY + textHeight / 2.0F, mPaint)
            }
            for (i in yKeduStep .. VERTICAL_DISTANCE_RANGE step yKeduStep) {
                val startX = paddingX
                val startY = (paddingY + halfViewHeight + halfViewHeight / VERTICAL_DISTANCE_RANGE * i).toFloat()
                val endX = (startX + KEDU_SIZE).toFloat()

                canvas.drawLine(startX, startY, endX, startY, mPaint)
                val des = (-i).toString()
                val textWidth = mPaint.measureText(des)
                val textHeight = mPaint.fontMetrics.bottom - mPaint.fontMetrics.top

                canvas.drawText(des, endX + textWidth / 2.0F + textKeduMarginTop, startY + textHeight / 2.0F, mPaint)
            }
        }

        // 绘制障碍物信息
        mPaint.style = Paint.Style.FILL
        mObsDataAdjustedList.filter { abs(it.getHOffset()) <= FORWARD_DISTANCE_RANGE && abs(it.getVOffset()) < VERTICAL_DISTANCE_RANGE }.forEachIndexed { index, it ->
            if (!it.valid()) {
                return@forEachIndexed
            }
            
            val hOffset = it.getHOffset()
            val vOffset = it.getVOffset()

            val x = (paddingX + hOffset / FORWARD_DISTANCE_RANGE * viewWidth).toFloat()
            val y = (paddingY + halfViewHeight - (vOffset / VERTICAL_DISTANCE_RANGE * halfViewHeight)).toFloat()

            val path = Path()
            when {
                vOffset > 0 -> {
                    path.moveTo(x, y - OBS_TRIANGLE_SIZE)
                    path.lineTo(x - OBS_TRIANGLE_SIZE, y + OBS_TRIANGLE_SIZE)
                    path.lineTo(x + OBS_TRIANGLE_SIZE, y + OBS_TRIANGLE_SIZE)
                    path.close()
                }
                vOffset < 0 -> {
                    path.moveTo(x, y + OBS_TRIANGLE_SIZE)
                    path.lineTo(x - OBS_TRIANGLE_SIZE, y - OBS_TRIANGLE_SIZE)
                    path.lineTo(x + OBS_TRIANGLE_SIZE, y - OBS_TRIANGLE_SIZE)
                    path.close()
                }
                // 等于0时，绘制圆圈而不是三角形
                else -> {
                    mPaint.color = when {
                        isDaoXianControlPoint(hOffset, vOffset) -> Color.rgb(0, 255, 0)
                        isObsControlPoint(hOffset, vOffset) -> Color.rgb(255, 165, 0)
                        index in mRemovedIndexSet -> Color.BLUE
                        else -> Color.WHITE
                    }
                    canvas.drawCircle(x, y, OBS_DOT_RADIUS, mPaint)
                }
            }
            if (vOffset != 0.0) {
                mPaint.color = when {
                    isDaoXianControlPoint(hOffset, vOffset) -> Color.rgb(0, 255, 0)
                    isObsControlPoint(hOffset, vOffset) -> Color.rgb(255, 165, 0)
                    index in mRemovedIndexSet -> Color.BLUE
                    else -> Color.WHITE
                }
                canvas.drawPath(path, mPaint)
            }
        }
        
        // 绘制调整后的障碍物连线
        drawObsDataLine(mObsDataAdjustedList, canvas, paddingX, paddingY, viewWidth, viewHeight, halfViewHeight,
            Color.RED, VIEW_DRAW_COORDINATE, Color.WHITE)
        // 绘制原始障碍物连线
        drawObsDataLine(mObsDataRawList, canvas, paddingX, paddingY, viewWidth, viewHeight, halfViewHeight,
            Color.argb(128, 0, 0, 255), false, Color.TRANSPARENT)

        if (!mSlope.isNaN()) {
            mPaint.style = Paint.Style.FILL
            mPaint.color = Color.WHITE
            mPaint.isFakeBoldText = true
            val slopeText = String.format("%.1f°", mSlope)
            val originX = paddingX + DensityUtil.dp2px(context, 4.0F).toFloat()
            val originY = paddingY + halfViewHeight.toFloat() - DensityUtil.dp2px(context, 4.0F).toFloat()
            canvas.drawText(slopeText, originX, originY, mPaint)
            mPaint.isFakeBoldText = false
        }
    }

    private fun drawObsDataLine(obsDataList: ArrayList<ObsData>, canvas: Canvas, paddingX: Float, paddingY: Float,
                                viewWidth: Float, viewHeight: Float, halfViewHeight: Double,
                                @ColorInt lineColor: Int,
                                drawCoordinate: Boolean, @ColorInt coordinateColor: Int) {
        val path = Path()
        var started = false
        var lastDisplayedHOffset = -Double.MAX_VALUE
        //val sb = StringBuilder()
        obsDataList.forEachIndexed { index, it ->
            if (it.valid()) {
                val hOffset = it.getHOffset()
                val vOffset = it.getVOffset()

                val x = (paddingX + hOffset / FORWARD_DISTANCE_RANGE * viewWidth).toFloat()
                val y = (paddingY + halfViewHeight - (vOffset / VERTICAL_DISTANCE_RANGE * halfViewHeight)).toFloat()

                // 第一个点 + 之后每间隔1米显示一个坐标
                val isFirstPoint = index == 0
                val isOneMeterApart = hOffset - lastDisplayedHOffset >= 1.0
                if (drawCoordinate && (isFirstPoint || isOneMeterApart)) {
                    lastDisplayedHOffset = hOffset
                    // 绘制坐标，形如：（1.23，-4.56），显示在点上方
                    val des = String.format("(%.2f, %.2f)", hOffset, vOffset)
                    val textWidth = mPaint.measureText(des)
                    val textGap = DensityUtil.dp2px(context, 4.0F).toFloat()
                    val textBaseline = y - OBS_TRIANGLE_SIZE - textGap - mPaint.fontMetrics.bottom
                    mPaint.style = Paint.Style.FILL
                    mPaint.color = coordinateColor
                    canvas.drawText(des, x - textWidth / 2.0F, textBaseline, mPaint)
                }

                if (!started) {
                    //path.moveTo(x, viewHeight.toFloat())
                    path.moveTo(x, y)
                    started = true
                } else {
                    path.lineTo(x, y)
                    //sb.append(String.format("%s, %s;", x, y))
                }
            } else {
                if (started) {
                    mPaint.style = Paint.Style.STROKE
                    mPaint.color = lineColor
                    canvas.drawPath(path, mPaint)
                    path.reset()
                    started = false
                }
            }
        }
        if (started) {
            mPaint.style = Paint.Style.STROKE
            mPaint.color = lineColor
            canvas.drawPath(path, mPaint)
            path.reset()
            started = false
        }
    }

    private fun isDaoXianControlPoint(h: Double, v: Double): Boolean {
        val epsilon = 0.001
        return !mDaoXianMaxH.isNaN() && abs(h - mDaoXianMaxH) < epsilon && abs(v - mDaoXianMaxV) < epsilon
    }

    private fun isObsControlPoint(h: Double, v: Double): Boolean {
        val epsilon = 0.001
        return !mObsMaxH.isNaN() && abs(h - mObsMaxH) < epsilon && abs(v - mObsMaxV) < epsilon
    }

}