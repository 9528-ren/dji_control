package com.airia.drone.ui.fragment.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import com.airia.drone.R
import com.airia.drone.core.AiriaDroneController.isAircraftConnect
import com.airia.drone.ui.adapter.SettingsSpinnerAdapter
import com.airia.drone.ui.fragment.BaseFragment
import com.fczw.aipatrol.util.SharedPreferencesUtil
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.set

/**
 * @author wangyan
 */
class GeneralSettingsFragment : BaseFragment() {
    var mAboutSettingsFragment: BaseFragment? = null
    var mUnitSettingsFragment: BaseFragment? = null
    var mLedSettingsFragment: BaseFragment? = null
    var mDeviceNameSettingsFragment: BaseFragment? = null
    private var mGeneralSettingView: View? = null
    private var mMapSwitchSpinner: Spinner? = null
    private var mMapSwitchAdapter: SettingsSpinnerAdapter? = null
    private var mUnitSettings: TextView? = null
    private var mLedSettings: TextView? = null
    private var mLiveStreamSettings: TextView? = null
    private var mNameSettings: TextView? = null
    private var mTvName: TextView? = null
    private var mTvAbout: TextView? = null
    private var mEscBeepSwitch: Switch? = null
    private var mLiveStreamSwitch: Switch? = null
    private var mHeartbeatFrequencySwitch: Switch? = null
    private var mActivePushStreamSwitch: Switch? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mGeneralSettingView = inflater.inflate(R.layout.fragment_settings_general, container, false)
        initMapSwitch()
        initHDMap()
        initFlightTrajectory()
        initShowGPS()
        initUnitSettings()
        initLedSettings()
        initLiveStream()
        initEscBeep()
        initOther()
        initAbout()
        return mGeneralSettingView
    }

    private fun initMapSwitch() {
        mMapSwitchSpinner = mGeneralSettingView?.findViewById(R.id.spinner_map_switch)
        mMapSwitchAdapter = SettingsSpinnerAdapter(
            requireContext(), R.layout.settings_spinner_checked_text, resources
                .getStringArray(R.array.settings_list_map), mMapSwitchSpinner
        )
        mMapSwitchAdapter?.setDropDownViewResource(R.layout.settings_spinner_item_layout)
        mMapSwitchSpinner?.adapter = mMapSwitchAdapter
    }

    private fun initHDMap() {}
    private fun initFlightTrajectory() {}
    private fun initShowGPS() {}
    private fun initUnitSettings() {
        mUnitSettings = mGeneralSettingView?.findViewById(R.id.unit_set)
        mUnitSettingsFragment = UnitSettingsFragment()
        mUnitSettings?.setOnClickListener {
            if (mainParent.mIsSettingsPanelOpen) {
                mainParent.mSettingsName.text = "单位设置"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mUnitSettingsFragment)
            }
        }
    }

    private fun initLedSettings() {
        mLedSettings = mGeneralSettingView?.findViewById(R.id.led_set)
        mLedSettingsFragment = LedSettingsFragment()
        mLedSettings?.setOnClickListener {
            if (mainParent.mIsSettingsPanelOpen) {
                mainParent.mSettingsName.text = "灯光设置"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mLedSettingsFragment);
            }
        }
    }

    private fun initLiveStream() {
        mLiveStreamSettings = mGeneralSettingView?.findViewById(R.id.live_stream)
        mLiveStreamSettings?.setOnClickListener {
            if (mainParent.mIsSettingsPanelOpen && mainParent.mLiveStreamSettingsFragment != null) {
                mainParent.mSettingsName.text = "直播设置"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mainParent.mLiveStreamSettingsFragment);
            }
        }
        mLiveStreamSwitch = mGeneralSettingView?.findViewById(R.id.switch_live_stream)
        mLiveStreamSwitch?.isChecked = SharedPreferencesUtil.getSpEnableStream(context)
        mLiveStreamSwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, b ->
            if (!compoundButton.isPressed) {
                return@OnCheckedChangeListener
            }
            SharedPreferencesUtil.setSpEnableStream(context, b)
        })
        mHeartbeatFrequencySwitch =
            mGeneralSettingView?.findViewById(R.id.switch_heartbeat_frequency)
        mHeartbeatFrequencySwitch?.isChecked =
            SharedPreferencesUtil.getHeartbeatHighFrequency(context)
        mHeartbeatFrequencySwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, b ->
            if (!compoundButton.isPressed) {
                return@OnCheckedChangeListener
            }
            SharedPreferencesUtil.setHeartbeatHighFrequency(context, b)
        })

        mActivePushStreamSwitch = mGeneralSettingView?.findViewById(R.id.switch_active_push_stream)
        mActivePushStreamSwitch?.isChecked = SharedPreferencesUtil.getIsActivePushStream(context)
        mActivePushStreamSwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, b ->
            if (!compoundButton.isPressed) {
                return@OnCheckedChangeListener
            }
            SharedPreferencesUtil.setActivePushStream(context, b)
            post {
                if (b) {
                    mainParent.tv_live_stream.visibility = View.VISIBLE
                } else {
                    mainParent.tv_live_stream.visibility = View.GONE
                }
            }
        })
    }

    private fun initEscBeep() {
        mEscBeepSwitch = mGeneralSettingView?.findViewById(R.id.switch_esc_beep)
        if (isAircraftConnect()) {
            mGeneralSettingView?.findViewById<View>(R.id.ly_esc_beep)?.visibility = View.VISIBLE
            FlightControllerKey.KeyESCBeepEnabled.create().get({
                Log.i(Companion.TAG, "KeyESCBeepEnabled get onSuccess:$it")
                post { mEscBeepSwitch?.isChecked = it ?: false }
            }) {
                Log.i(Companion.TAG, "KeyESCBeepEnabled get onFailure:$it")
                post { mEscBeepSwitch?.isChecked = false }
            }
            mEscBeepSwitch?.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { compoundButton, b ->
                if (!compoundButton.isPressed) {
                    return@OnCheckedChangeListener
                }
                FlightControllerKey.KeyESCBeepEnabled.create().set(b, {
                    Log.i(Companion.TAG, "KeyESCBeepEnabled set onSuccess")
                }) {
                    Log.i(Companion.TAG, "KeyESCBeepEnabled set onFailure:$it")
                    post { mEscBeepSwitch?.isChecked = !b }
                }
            })
        } else {
            mGeneralSettingView?.findViewById<View>(R.id.ly_esc_beep)?.visibility = View.GONE
        }
    }

    private fun initOther() {
        mNameSettings = mGeneralSettingView?.findViewById(R.id.device_name)
        mTvName = mGeneralSettingView?.findViewById(R.id.device_name_msg)
        mDeviceNameSettingsFragment = DeviceNameSettingsFragment()
        mNameSettings?.setOnClickListener {
            if (mainParent.mIsSettingsPanelOpen) {
                mainParent.mSettingsName.text = "设备名称"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mDeviceNameSettingsFragment)
            }
        }
        if (isAircraftConnect()) {
            mTvName?.visibility = View.VISIBLE
            FlightControllerKey.KeyAircraftName.create().get({
                post { mTvName?.text = it }
            }) {
                mTvName?.visibility = View.GONE
            }
        }
    }

    private fun initAbout() {
        mTvAbout = mGeneralSettingView?.findViewById(R.id.about)
        mAboutSettingsFragment = AboutSettingsFragment()
        mTvAbout?.setOnClickListener {
            if (mainParent.mIsSettingsPanelOpen) {
                mainParent.mSettingsName.text = "关于"
                mainParent.mBtnBack.visibility = View.VISIBLE
                mainParent.showSettingFragment(mAboutSettingsFragment);
            }
        }
    }

    companion object {
        private const val TAG = "Patrol@GeneralSettingsFragment"
    }
}