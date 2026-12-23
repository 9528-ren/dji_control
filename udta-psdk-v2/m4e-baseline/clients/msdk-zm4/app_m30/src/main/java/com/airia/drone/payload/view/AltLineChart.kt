package com.airia.drone.payload.view

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.graphics.Paint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import kotlin.math.max
import kotlin.math.min

class AltLineChart(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val absoluteLinePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val relativeLinePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val absolutePointPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val relativePointPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val legendPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    
    private val absoluteAltitudeData: MutableList<Double> = mutableListOf()
    private val relativeAltitudeData: MutableList<Double> = mutableListOf()
    private val maxDataPoints: Int = 100
    
    private var minAltitude: Double = 0.0
    private var maxAltitude: Double = 100.0
    private var currentAbsoluteAltitude: Double = 0.0
    private var currentRelativeAltitude: Double = 0.0
    
    private val padding: Float = 40f
    private val gridLineColor: Int = Color.LTGRAY

    private val absoluteLineColor: Int = Color.DKGRAY
    private val absolutePointColor: Int = Color.RED

    private val relativeLineColor: Int = Color.DKGRAY
    private val relativePointColor: Int = Color.BLUE
    private val textColor: Int = Color.BLACK
    
    init {
        initializePaints()
    }
    
    private fun initializePaints() {
        absoluteLinePaint.apply {
            color = absoluteLineColor
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }
        
        relativeLinePaint.apply {
            color = relativeLineColor
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }
        
        gridPaint.apply {
            color = gridLineColor
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        
        textPaint.apply {
            color = textColor
            textSize = 20f
            textAlign = Paint.Align.LEFT
        }
        
        absolutePointPaint.apply {
            color = absolutePointColor
            style = Paint.Style.FILL
        }
        
        relativePointPaint.apply {
            color = relativePointColor
            style = Paint.Style.FILL
        }
        
        legendPaint.apply {
            color = textColor
            textSize = 16f
            textAlign = Paint.Align.LEFT
        }
    }
    
    fun addAltitudeData(absoluteAltitude: Double, relativeAltitude: Double) {
        currentAbsoluteAltitude = absoluteAltitude
        currentRelativeAltitude = relativeAltitude
        
        absoluteAltitudeData.add(absoluteAltitude)
        relativeAltitudeData.add(relativeAltitude)
        
        if (absoluteAltitudeData.size > maxDataPoints) {
            absoluteAltitudeData.removeAt(0)
            relativeAltitudeData.removeAt(0)
        }
        
        updateAltitudeRange()
        postInvalidate()
    }
    
    fun addAbsoluteAltitudeData(altitude: Double) {
        addAltitudeData(altitude, currentRelativeAltitude)
    }
    
    fun addRelativeAltitudeData(altitude: Double) {
        addAltitudeData(currentAbsoluteAltitude, altitude)
    }
    
    fun clearData() {
        absoluteAltitudeData.clear()
        relativeAltitudeData.clear()
        currentAbsoluteAltitude = 0.0
        currentRelativeAltitude = 0.0
        minAltitude = 0.0
        maxAltitude = 100.0
        postInvalidate()
    }
    
    fun setAltitudeRange(min: Double, max: Double) {
        minAltitude = min
        maxAltitude = max
        postInvalidate()
    }
    
    private fun updateAltitudeRange() {
        val allData = mutableListOf<Double>()
        allData.addAll(absoluteAltitudeData)
        allData.addAll(relativeAltitudeData)
        
        if (allData.isEmpty()) return
        
        val actualMin = allData.minOrNull() ?: 0.0
        val actualMax = allData.maxOrNull() ?: 100.0
        
        val range = actualMax - actualMin
        val padding = if (range < 0.1) 1.0 else range * 0.1
        
        minAltitude = max(0.0, actualMin - padding)
        maxAltitude = actualMax + padding
    }
    
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        
        if (width <= 0 || height <= 0) return
        
        drawGrid(canvas)
        drawAltitudeLines(canvas)
        drawCurrentAltitudeText(canvas)
        drawLegend(canvas)
    }
    
    private fun drawGrid(canvas: Canvas) {
        val chartWidth = width - 2 * padding
        val chartHeight = height - 2 * padding - 30f
        val gridLines = 5
        
        for (i in 0..gridLines) {
            val y = padding + (chartHeight * i / gridLines)
            
            canvas.drawLine(padding, y, width - padding, y, gridPaint)
            
            val altitudeValue = maxAltitude - (maxAltitude - minAltitude) * i / gridLines
            val text = String.format("%.1f", altitudeValue)
            canvas.drawText(text, 5f, y + 8f, textPaint)
        }
        
        for (i in 0..4) {
            val x = padding + (chartWidth * i / 4)
            canvas.drawLine(x, padding, x, padding + chartHeight, gridPaint)
        }
    }
    
    private fun drawAltitudeLines(canvas: Canvas) {
        val chartWidth = width - 2 * padding
        val chartHeight = height - 2 * padding - 30f
        
        drawAltitudeLine(canvas, absoluteAltitudeData, absoluteLinePaint, absolutePointPaint, chartWidth, chartHeight)
        drawAltitudeLine(canvas, relativeAltitudeData, relativeLinePaint, relativePointPaint, chartWidth, chartHeight)
    }
    
    private fun drawAltitudeLine(canvas: Canvas, data: List<Double>, linePaint: Paint, pointPaint: Paint, chartWidth: Float, chartHeight: Float) {
        if (data.size < 2) return
        
        val path = Path()
        
        data.forEachIndexed { index, altitude ->
            val x = padding + (chartWidth * index / (maxDataPoints - 1))
            val y = padding + chartHeight * (1 - (altitude - minAltitude) / (maxAltitude - minAltitude))
            
            if (index == 0) {
                path.moveTo(x.toFloat(), y.toFloat())
            } else {
                path.lineTo(x.toFloat(), y.toFloat())
            }
        }
        
        canvas.drawPath(path, linePaint)
        
        data.forEachIndexed { index, altitude ->
            val x = padding + (chartWidth * index / (maxDataPoints - 1))
            val y = padding + chartHeight * (1 - (altitude - minAltitude) / (maxAltitude - minAltitude))
            canvas.drawCircle(x.toFloat(), y.toFloat(), 3f, pointPaint)
        }
    }
    
    private fun drawCurrentAltitudeText(canvas: Canvas) {
        val absoluteText = "绝对高度: ${String.format("%.1f", currentAbsoluteAltitude)}m"
        val relativeText = "起飞海拔+相对高度: ${String.format("%.1f", currentRelativeAltitude)}m"
        
        canvas.drawText(absoluteText, padding, height - 25f, textPaint)
        canvas.drawText(relativeText, padding + 200f, height - 25f, textPaint)
    }
    
    private fun drawLegend(canvas: Canvas) {
        val legendY = padding - 15f
        val legendX = width - 400f
        
        canvas.drawText("图例:", legendX, legendY, legendPaint)
        
        canvas.drawLine(legendX + 40f, legendY - 5f, legendX + 70f, legendY - 5f, absoluteLinePaint)
        canvas.drawCircle(legendX + 55f, legendY - 5f, 3f, absolutePointPaint)
        canvas.drawText("绝对高度", legendX + 80f, legendY, legendPaint)
        
        canvas.drawLine(legendX + 140f, legendY - 5f, legendX + 170f, legendY - 5f, relativeLinePaint)
        canvas.drawCircle(legendX + 155f, legendY - 5f, 3f, relativePointPaint)
        canvas.drawText("起飞海拔+相对高度", legendX + 180f, legendY, legendPaint)
    }
}