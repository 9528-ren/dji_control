package com.airia.drone.payload.view

import android.util.AttributeSet
import android.content.Context
import android.view.View
import android.view.View.MeasureSpec
import android.widget.ImageView.ScaleType
import androidx.appcompat.widget.AppCompatImageView
import com.airia.drone.R

import dji.v5.ux.core.util.DisplayUtil

class PlTowerInfoItemWidget1: AppCompatImageView {
    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    fun getViewOffsetX(): Int {
        return width / 2
    }

    fun getViewOffsetY(): Int {
        return height
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val size = DisplayUtil.dipToPx(context, PlTowerInfoWidget.TOWER_INFO_ITEM_SIZE).toInt()
        setMeasuredDimension(MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY))
    }

    private fun init() {
        setImageResource(R.drawable.icon_pl_tower_info_item_bg)
        setScaleType(ScaleType.CENTER_INSIDE)
    }
}