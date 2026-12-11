package com.airia.drone.m3

import android.os.Bundle
import android.view.View
import com.airia.drone.R
import com.airia.drone.ui.fragment.settings.StickModeSettingsFragment
import com.airia.drone.ui.fragment.settings.CustomButtonSettingsFragment
import dji.v5.ux.core.ui.setting.ui.MenuFragment

class DiyuRemoteSettingsFragment : MenuFragment() {
    override fun getPreferencesTitle() = "遥控器设置"
    override fun getLayoutId() = R.layout.diyu_settings_remote
    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        view.findViewById<View>(R.id.diyu_stick_mode).setOnClickListener {
            (parentFragment as? DiyuSettingsPageFragment)?.openPage(StickModeSettingsFragment(), "摇杆模式")
        }
        view.findViewById<View>(R.id.diyu_custom_buttons).setOnClickListener {
            (parentFragment as? DiyuSettingsPageFragment)?.openPage(CustomButtonSettingsFragment(), "遥控器自定义按键")
        }
    }
}
