package com.airia.drone.payload.view

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.annotation.ColorInt
import com.airia.drone.R
import com.airia.drone.application.App


class ProgressDrawable :
    Drawable() {

    private var paintStroke: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = App.getInstance().applicationContext.getColor(R.color.color_80707070)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }


    private var paintFill: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    @ColorInt
    var baseColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidateSelf()
        }

    @ColorInt
    var progressColor = App.getInstance().applicationContext.getColor(R.color.zone_authorization)
        set(value) {
            field = value
            invalidateSelf()
        }

    var progress = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    var radius = App.getInstance().applicationContext.resources.getDimension(R.dimen.dp_5)
        set(value) {
            field = value
            invalidateSelf()
        }

    private val rect = RectF()


    override fun draw(canvas: Canvas) {

        //这是为了解决圆角变粗的问题
        val d = paintStroke.strokeWidth / 2
        val realRect = RectF(rect)
        realRect.inset(d, d)

        //画背景
        paintFill.color = baseColor
        canvas.drawRoundRect(realRect, radius, radius, paintFill)

        //画进度
        val width = (realRect.width() * progress).coerceIn(0f, realRect.width())
        val progressRec = RectF(realRect)
        progressRec.right = progressRec.left + width

        paintFill.color = progressColor
        canvas.drawRoundRect(progressRec, radius, radius, paintFill)


        //画边框
        canvas.drawRoundRect(realRect, radius, radius, paintStroke)
    }


    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        bounds?.let {
            rect.set(it)
        }
    }


    override fun getIntrinsicWidth(): Int {
        return bounds.width()
    }

    override fun getIntrinsicHeight(): Int {
        return bounds.height()
    }


    override fun setAlpha(alpha: Int) {
        paintStroke.alpha = alpha
        paintFill.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paintStroke.colorFilter = colorFilter
        paintFill.colorFilter = colorFilter
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
