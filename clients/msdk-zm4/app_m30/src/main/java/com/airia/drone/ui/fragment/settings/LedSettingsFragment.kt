package com.airia.drone.ui.fragment.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import com.airia.drone.R
import com.airia.drone.ui.fragment.BaseFragment

/**
 * @author wangyan
 */
class LedSettingsFragment : BaseFragment() {
    private var mLedSettingView: View? = null
    private var mFrameArmSwitch: Switch? = null
    private var mStatusSwitch: Switch? = null
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mLedSettingView = inflater.inflate(R.layout.fragment_settings_led, container, false)
        initLeds()
        return mLedSettingView
    }

    private fun initLeds() {
        mFrameArmSwitch = mLedSettingView?.findViewById(R.id.switch_arm_light)
        mStatusSwitch = mLedSettingView?.findViewById(R.id.switch_status_light)
    }

    companion object {
        private const val TAG = "Patrol@LedSettingsFragment"
    }
}