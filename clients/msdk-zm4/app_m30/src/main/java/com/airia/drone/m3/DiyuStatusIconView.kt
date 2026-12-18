package com.airia.drone.m3

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.ceil
import kotlin.math.min

/** Small status symbols whose fill follows the displayed value. */
class DiyuStatusIconView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    enum class Symbol { SATELLITE, RADIO, BATTERY }
    var symbol = Symbol.SATELLITE
        set(value) { field = value; invalidate() }
    var value: Int? = null
        set(newValue) { field = newValue; invalidate() }
    var statusColor: Int = Color.WHITE
        set(value) { field = value; invalidate() }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.7f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = min(width, height) / 24f
        if (scale <= 0f) return
        val checkpoint = canvas.save()
        canvas.translate((width - 24f * scale) / 2f, (height - 24f * scale) / 2f)
        canvas.scale(scale, scale)
        ink.color = statusColor; ink.alpha = 255; ink.style = Paint.Style.STROKE
        when (symbol) {
            Symbol.SATELLITE -> {
                canvas.save(); canvas.rotate(-30f, 12f, 10f)
                canvas.drawRoundRect(RectF(8f, 6f, 15f, 13f), 1f, 1f, ink)
                canvas.drawRect(2.5f, 5f, 6f, 12f, ink); canvas.drawLine(6f, 9f, 8f, 9f, ink)
                canvas.drawRect(17f, 7f, 21f, 14f, ink); canvas.drawLine(15f, 10f, 17f, 10f, ink)
                canvas.restore()
                canvas.drawArc(RectF(7f, 12f, 17f, 22f), 15f, 150f, false, ink)
                canvas.drawArc(RectF(10f, 15f, 14f, 19f), 15f, 150f, false, ink)
            }
            Symbol.RADIO -> {
                val bars = value?.takeIf { it in 0..100 }?.let { ceil(it / 25.0).toInt() } ?: 0
                ink.style = Paint.Style.FILL
                for (index in 0..3) {
                    ink.alpha = if (index < bars) 255 else 65
                    val x = 3f + index * 5f
                    canvas.drawRoundRect(RectF(x, 18f - index * 4f, x + 3f, 22f), 0.8f, 0.8f, ink)
                }
            }
            Symbol.BATTERY -> {
                canvas.drawRoundRect(RectF(5f, 3f, 19f, 23f), 1f, 1f, ink)
                canvas.drawLine(9f, 1f, 15f, 1f, ink)
                val percentage = value?.takeIf { it in 0..100 }
                if (percentage != null && percentage > 0) {
                    ink.style = Paint.Style.FILL
                    canvas.drawRect(7.5f, 20.5f - 15f * percentage / 100f, 16.5f, 20.5f, ink)
                }
            }
        }
        canvas.restoreToCount(checkpoint)
    }
}
