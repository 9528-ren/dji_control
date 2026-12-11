package com.airia.drone.ui.fragment.settings

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.airia.drone.R
import com.airia.drone.core.AiriaDroneController
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.RemoteControllerKey
import dji.sdk.keyvalue.value.common.MultiControlChannel
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.set

/**
 * @author wangyan
 */
class RemoteSettingsFragment : BaseFragment() {
    private var mRemoteSettingView: View? = null
    private var mTvStickMode: TextView? = null
    private var mTvRcCalibration: TextView? = null
    private var mTvRcLinking: TextView? = null
    private var mTvCustomButton: TextView? = null
    private var mStickModeSettingsFragment: BaseFragment? = null
    private var mCustomButtonSettingsFragment: BaseFragment? = null
    private var mChannelSpinner: Spinner? = null
    private var mChannelAdapter: SettingsSpinnerAdapter? = null
    private var mIsChannelClicked = false
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mRemoteSettingView = inflater.inflate(R.layout.fragment_settings_remote, container, false)
        refreshViewAccordingRcConnect()
        initSelectChannel()
        initStickMode()
        initRcCalibration()
        initRcLinking()
        initCustomButton()
        return mRemoteSettingView
    }

    override fun onResume() {
        super.onResume()
        refreshViewAccordingRcConnect()
    }


    private fun refreshViewAccordingRcConnect() {
        RemoteControllerKey.KeyConnection.create().get({
            post {
                if (it == true) {
                    mRemoteSettingView?.findViewById<View>(R.id.ly_remote_set)?.visibility =
                        View.VISIBLE
                } else {
                    mRemoteSettingView?.findViewById<View>(R.id.ly_remote_set)?.visibility =
                        View.GONE
                }
            }
        }) {
            post {
                mRemoteSettingView?.findViewById<View>(R.id.ly_remote_set)?.visibility =
                    View.GONE
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initSelectChannel() {
        mChannelSpinner = mRemoteSettingView?.findViewById(R.id.spinner_channel)
        mChannelAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_rc_channel), mChannelSpinner
        )
        mChannelAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mChannelSpinner?.adapter = mChannelAdapter
        mChannelSpinner?.setOnTouchListener { _, _ ->
            mIsChannelClicked = true
            false
        }
        RemoteControllerKey.KeyMultiControlChannel.create().get({
            Log.i(Companion.TAG, "KeyMultiControlChannel get success: $it")
            mChannelSpinner?.setSelection(if (it == MultiControlChannel.CHANNEL_A) 0 else 1)
        }) {
            Log.i(Companion.TAG, "KeyMultiControlChannel get fail: $it")
        }
        mChannelSpinner?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                adapterView: AdapterView<*>?, view: View?,
                position: Int, l: Long
            ) {
                if (!mIsChannelClicked) {
                    return
                }
                mIsChannelClicked = false
                val channel =
                    if (position == 0) MultiControlChannel.CHANNEL_A else MultiControlChannel.CHANNEL_B
                RemoteControllerKey.KeyMultiControlChannel.create().set(channel) {
                    Log.i(
                        Companion.TAG,
                        "KeyMultiControlChannel set: ${(if (position == 0) "CHANNEL_A" else "CHANNEL_B")} ; error :$it"
                    )
                    post { mChannelSpinner?.setSelection(if (position == 0) 1 else 0) }
                }
            }

            override fun onNothingSelected(adapterView: AdapterView<*>?) {}
        }
    }

    private fun initStickMode() {
        mStickModeSettingsFragment = StickModeSettingsFragment()
        mTvStickMode = mRemoteSettingView?.findViewById(R.id.control_stick_mode)
        mTvStickMode?.setOnClickListener {
            if (checkMainParent()&&mainParent.mIsSettingsPanelOpen) {
                mainParent.mSettingsName.text = "摇杆模式"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mStickModeSettingsFragment)
            }
        }
    }

    private fun initCustomButton() {
        mCustomButtonSettingsFragment = CustomButtonSettingsFragment()
        mTvCustomButton = mRemoteSettingView?.findViewById(R.id.remote_custom_button)
        mTvCustomButton?.setOnClickListener {
            if (checkMainParent()&&mainParent.mIsSettingsPanelOpen) {
                mainParent.mSettingsName.text = "遥控器自定义按键"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mCustomButtonSettingsFragment!!);
            }
        }
    }

    /**
     * 遥控器校准
     */
    private fun initRcCalibration() {
        mTvRcCalibration = mRemoteSettingView?.findViewById(R.id.remote_calibration)
        mTvRcCalibration?.setOnClickListener(View.OnClickListener {
            if (AiriaDroneController.isAircraftConnect()) {
                AlertDialog.Builder(requireContext(), R.style.myDialogTheme)
                    .setMessage("请先关闭飞机电源，然后进行遥控器校准。")
                    .setNegativeButton("确认", null).show()
            }
        })
    }


    /**
     * 遥控器对频
     */
    private fun initRcLinking() {
        mTvRcLinking = mRemoteSettingView?.findViewById(R.id.remote_controller_linking)
        mTvRcLinking?.setOnClickListener {
            AlertDialog.Builder(requireContext(), R.style.myDialogTheme)
                .setTitle("提示")
                .setMessage("确认要进行对频吗？")
                .setPositiveButton("确认") { _, _ ->
//                    if (AiriaAircraft.getRc() != null && AiriaAircraft.getRc().isConnected()) {
//                    } else {
                    ToastUtils.setResultToToast("对频失败")
//                    }
                }
                .setNegativeButton("取消", null).show()
        }
    }

    companion object {
        private const val TAG = "Patrol@RemoteSettingsFragment"
    }
}