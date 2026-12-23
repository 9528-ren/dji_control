package com.airia.drone.ui.fragment.settings

import android.os.Bundle
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.airia.drone.R
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.v5.et.create
import dji.v5.et.set

/**
 * @author wangyan
 */
class DeviceNameSettingsFragment : BaseFragment() {
    private var mDeviceNameSettingView: View? = null
    private var mSave: TextView? = null
    private var mEtDeviceName: EditText? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mDeviceNameSettingView =
            inflater.inflate(R.layout.fragment_settings_devicename, container, false)
        initDeviceName()
        return mDeviceNameSettingView
    }

    private fun initDeviceName() {
        mEtDeviceName = mDeviceNameSettingView?.findViewById(R.id.et_device_name)
        mSave = mDeviceNameSettingView?.findViewById(R.id.saveName)
        mSave?.setOnClickListener(View.OnClickListener {
            if (TextUtils.isEmpty(mEtDeviceName?.text)) {
                ToastUtils.setResultToToast("请输入设备名称")
                return@OnClickListener
            }
            Log.i(Companion.TAG, "onClick mEtDeviceName :" + mEtDeviceName?.text)
            FlightControllerKey.KeyAircraftName.create().set(mEtDeviceName?.text.toString(), {
                Log.i(Companion.TAG, "KeyAircraftName setName success:$it")
            }) {
                Log.i(Companion.TAG, "KeyAircraftName setName fail:$it")
            }
        })
    }

    companion object {
        private const val TAG = "Patrol@DeviceNameSettingsFragment"
    }
}