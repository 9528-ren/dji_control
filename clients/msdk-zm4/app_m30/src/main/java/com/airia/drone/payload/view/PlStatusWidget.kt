package com.airia.drone.payload.view

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.airia.drone.R
import com.airia.drone.payload.core.PlManager
import com.airia.drone.payload.core.PlManager.PlConnectionCallback
import dji.v5.ux.core.util.DisplayUtil
import rtk.MaicroRtkApi
import rtk.RtkEventCallback
import com.airia.drone.application.App
import com.fczw.aipatrol.util.SharedPreferencesUtil

class PlStatusWidget: ConstraintLayout {
    companion object {
        private val TAG = "PlStatusWidget"
    }

    private lateinit var mPlStatusRtk: TextView
    private lateinit var mPlStatusTv: TextView

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr) {
        init()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSpec = MeasureSpec.makeMeasureSpec(DisplayUtil.dipToPx(context, 78.0F).toInt(), MeasureSpec.EXACTLY)
        super.onMeasure(widthSpec, heightMeasureSpec)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        PlManager.getInstance().registerConnectionCallbackSticky(mConnectionCallback, true)
        MaicroRtkApi.getInstance().registerRtkEventCallbackSticky(mRtkEventCallback, true)
    }

    override fun onDetachedFromWindow() {
        MaicroRtkApi.getInstance().registerRtkEventCallbackSticky(mRtkEventCallback, false)
        PlManager.getInstance().registerConnectionCallbackSticky(mConnectionCallback, false)
        super.onDetachedFromWindow()
    }

    private val mConnectionCallback = object : PlConnectionCallback {
        override fun onConnectChanged(connected: Boolean, error: String?) {
            mPlStatusTv.post { updatePlStatus(connected) }
        }
    }

    private val mRtkEventCallback = object : RtkEventCallback {
        override fun onRTKEventData(data: Int) {
            mPlStatusRtk.post { updateRtkStatus(data) }
        }
    }

    private fun updateRtkStatus(status: Int) {
        when (status) {
            MaicroRtkApi.MAICRO_RTK_EVENT_RTK_CONNECTED -> {
                mPlStatusRtk.setTextColor(Color.WHITE)
            }
            MaicroRtkApi.MAICRO_RTK_EVENT_RTK_CONNECTING,
            MaicroRtkApi.MAICRO_RTK_EVENT_RTK_NARROWING-> {
                mPlStatusRtk.setTextColor(context.resources.getColor(android.R.color.holo_orange_dark))
            }
            else -> {
                mPlStatusRtk.setTextColor(context.resources.getColor(android.R.color.holo_red_dark))
            }
        }
    }

    private fun updatePlStatus(connected: Boolean) {
        if (connected) {
            mPlStatusTv.text = "已连接"
            mPlStatusTv.setTextColor(Color.WHITE)
        } else {
            mPlStatusTv.text = "未连接" 
            mPlStatusTv.setTextColor(context.resources.getColor(android.R.color.holo_red_dark))
        }
    }

    private fun init() {
        val view = View.inflate(context, R.layout.pl_status_layout, this)
        mPlStatusRtk = view.findViewById(R.id.pl_status_rtk)
        mPlStatusTv = view.findViewById(R.id.pl_status_tv)

        updatePlStatus(false)
        updateRtkStatus(MaicroRtkApi.MAICRO_RTK_EVENT_RTK_DEVICE_OFFLINE)

        mPlStatusRtk.visibility = if (SharedPreferencesUtil.getPayloadProtocalMop()) View.VISIBLE else View.GONE
    }
}