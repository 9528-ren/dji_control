package com.airia.drone.payload.view

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import com.airia.drone.R
import com.airia.drone.payload.view.PlStatusItemWidget
import android.view.Gravity
import com.airia.drone.payload.util.DensityUtil
import com.airia.drone.payload.core.PlHeartbeatController
import com.airia.drone.payload.data.PlRespDeviceInfo
import rtk.MaicroRtkApi
import rtk.RtkEventCallback
import com.fczw.aipatrol.util.SharedPreferencesUtil
import com.airia.drone.payload.core.PlManager
import com.airia.drone.payload.core.PlManager.PlConnectionCallback
import android.view.View

class PlStatusWidget1: LinearLayout {
    companion object {
        private val TAG = "PlStatusWidget1"
    }

    private lateinit var mItemPl: PlStatusItemWidget
    private lateinit var mItemAlgorithm: PlStatusItemWidget
    private var mItemRtk: PlStatusItemWidget? = null

    private var mPlEverSuccess = false
    private var mPlConsecutiveFailCount = 0
    private var mAlgConsecutiveEmptyCount = 0
    private var mPlDisconnected = false

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr) {
        init()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mPlEverSuccess = false
        mPlConsecutiveFailCount = 0
        mAlgConsecutiveEmptyCount = 0
        mPlDisconnected = false
        PlManager.getInstance().registerConnectionCallbackSticky(mConnectionCallback, true)
        PlManager.getInstance().getHeartbeatController().registerPlCodeStatusCallbackSticky(mPlCodeStatusCallback, true)
        MaicroRtkApi.getInstance().registerRtkEventCallbackSticky(mRtkEventCallback, true)
    }

    override fun onDetachedFromWindow() {
        MaicroRtkApi.getInstance().registerRtkEventCallbackSticky(mRtkEventCallback, false)
        PlManager.getInstance().getHeartbeatController().registerPlCodeStatusCallbackSticky(mPlCodeStatusCallback, false)
        PlManager.getInstance().registerConnectionCallbackSticky(mConnectionCallback, false)
        super.onDetachedFromWindow()
    }

    private val mConnectionCallback = object : PlConnectionCallback {
        override fun onConnectChanged(connected: Boolean, error: String?) {
            mItemPl.post {
                mPlDisconnected = !connected
                if (!connected) {
                    mPlEverSuccess = false
                    mPlConsecutiveFailCount = 0
                    mAlgConsecutiveEmptyCount = 0
                    mItemPl.setStatus(PlStatusItemColorWidget.STATUS_ERROR)
                    mItemAlgorithm.setStatus(PlStatusItemColorWidget.STATUS_ERROR)
                } else {
                    mItemPl.setStatus(PlStatusItemColorWidget.STATUS_UNKNOWN)
                    mItemAlgorithm.setStatus(PlStatusItemColorWidget.STATUS_UNKNOWN)
                }
            }
        }
    }

    private val mPlCodeStatusCallback = object : PlHeartbeatController.PlCodeStatusCallback {
        override fun onPlCodeStatusChanged(plCodeOk: Boolean, algorithmOk: Boolean, versionConsistent: Boolean, plRespDeviceInfo: PlRespDeviceInfo?) {
            if (mPlDisconnected) return
            mItemPl.post { updatePlStatus(plCodeOk) }
            mItemAlgorithm.post { updateAlgorithmStatus(plCodeOk, algorithmOk) }
        }
    }

    private val mRtkEventCallback = object : RtkEventCallback {
        override fun onRTKEventData(data: Int) {
            mItemRtk?.post { updateRtkStatus(data) }
        }
    }

    private fun updateRtkStatus(status: Int) {
        when (status) {
            MaicroRtkApi.MAICRO_RTK_EVENT_RTK_CONNECTED -> {
                mItemRtk?.setStatus(PlStatusItemColorWidget.STATUS_OK)
            }
            MaicroRtkApi.MAICRO_RTK_EVENT_RTK_CONNECTING,
            MaicroRtkApi.MAICRO_RTK_EVENT_RTK_NARROWING-> {
                mItemRtk?.setStatus(PlStatusItemColorWidget.STATUS_WARNING)
            }
            else -> {
                mItemRtk?.setStatus(PlStatusItemColorWidget.STATUS_ERROR)
            }
        }
    }

    private fun updateAlgorithmStatus(plCodeOk: Boolean, algorithmOk: Boolean) {
        val status: Int
        if (plCodeOk && algorithmOk) {
            mAlgConsecutiveEmptyCount = 0
            status = PlStatusItemColorWidget.STATUS_OK
        } else if (plCodeOk && !algorithmOk) {
            mAlgConsecutiveEmptyCount++
            if (mAlgConsecutiveEmptyCount == 1) {
                status = PlStatusItemColorWidget.STATUS_WARNING
            } else {
                status = PlStatusItemColorWidget.STATUS_ERROR
            }
        } else {
            mAlgConsecutiveEmptyCount = 0
            status = PlStatusItemColorWidget.STATUS_ERROR
        }
        mItemAlgorithm.setStatus(status)
    }

    private fun updatePlStatus(plCodeOk: Boolean) {
        val status: Int
        if (plCodeOk) {
            mPlConsecutiveFailCount = 0
            mPlEverSuccess = true
            status = PlStatusItemColorWidget.STATUS_OK
        } else {
            mPlConsecutiveFailCount++
            if (!mPlEverSuccess) {
                status = PlStatusItemColorWidget.STATUS_ERROR
            } else if (mPlConsecutiveFailCount == 1) {
                status = PlStatusItemColorWidget.STATUS_WARNING
            } else {
                status = PlStatusItemColorWidget.STATUS_ERROR
            }
        }
        mItemPl.setStatus(status)
    }

    private fun init() {
        setBackgroundResource(R.drawable.uxsdk_background_black_rectangle)
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val paddingStart = DensityUtil.dp2px(context, 6.0F)
        val paddingTop = DensityUtil.dp2px(context, 3.0F)
        setPadding(paddingStart, paddingTop, paddingStart, paddingTop)

        mItemPl = PlStatusItemWidget(context)
        mItemPl.setCaption("盒子")
        mItemPl.setStatus(PlStatusItemColorWidget.STATUS_UNKNOWN)
        val lpPl = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        addView(mItemPl, lpPl)

        /* if (SharedPreferencesUtil.getPayloadProtocalMop()) {
            mItemRtk = PlStatusItemWidget(context)
            mItemRtk!!.setCaption("RTK")
            mItemRtk!!.setStatus(PlStatusItemColorWidget.STATUS_UNKNOWN)
            val lpRtk = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            lpRtk.marginStart = DensityUtil.dp2px(context, 10.0F)
            addView(mItemRtk, lpRtk)
        } */

        mItemAlgorithm = PlStatusItemWidget(context)
        mItemAlgorithm.setCaption("算法")
        mItemAlgorithm.setStatus(PlStatusItemColorWidget.STATUS_UNKNOWN)
        val lpAlgorithm = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        lpAlgorithm.marginStart = DensityUtil.dp2px(context, 10.0F)
        addView(mItemAlgorithm, lpAlgorithm)

        setOnClickListener(object : View.OnClickListener {
            private var count = 0
            private var lastClickTime = 0L

            override fun onClick(v: View) {
                val currentTime = System.currentTimeMillis()
                if (currentTime - lastClickTime < 600) {
                    count++
                    if (count > 2) {
                        count = 0

                        mInternalFuncActiveCallback?.onInternalFuncActive()
                    }
                } else {
                    count = 1
                }
                lastClickTime = currentTime
            }
        })
    }

    private var mInternalFuncActiveCallback: InternalFuncActiveCallback? = null

    fun setInternalFuncActiveCallback(callback: InternalFuncActiveCallback?) {
        mInternalFuncActiveCallback = callback
    }

    interface InternalFuncActiveCallback {
        fun onInternalFuncActive()
    }
}

