package com.airia.drone.payload.view

import android.content.Context
import android.util.AttributeSet
import android.widget.RelativeLayout
import com.airia.drone.payload.view.data.PlShootPointInfo

abstract class PlShootPointItemBaseWidget : RelativeLayout {
    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    fun setData(shootPointInfo: PlShootPointInfo) {
        inflateItemView(shootPointInfo)
    }

    open fun getViewOffsetX() = 0

    open fun getViewOffsetY() = 0

    open fun getViewWidth() = 0

    open fun getViewHeight() = 0

    abstract fun inflateItemView(shootPointInfo: PlShootPointInfo)

    private fun init() {}
}
