package com.airia.drone.m3

import android.os.Bundle
import android.view.View
import android.widget.Switch
import androidx.appcompat.app.AlertDialog
import com.airia.drone.R
import dji.v5.ux.core.ui.setting.fragment.CommonAboutFragment
import dji.v5.ux.core.ui.setting.fragment.LedMenuFragment
import dji.v5.ux.core.ui.setting.ui.MenuFragment

class DiyuGeneralSettingsFragment : MenuFragment() {
    override fun getPreferencesTitle() = "通用设置"
    override fun getLayoutId() = R.layout.diyu_settings_general
    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        val preferences = requireContext().getSharedPreferences("diyu_flight_ui", android.content.Context.MODE_PRIVATE)
        view.findViewById<View>(R.id.diyu_map_provider).setOnClickListener {
            AlertDialog.Builder(requireContext()).setTitle("地图选择")
                .setSingleChoiceItems(arrayOf("高德地图"), 0) { dialog, _ -> dialog.dismiss() }.show()
        }
        view.findViewById<Switch>(R.id.diyu_show_track).apply {
            isChecked = preferences.getBoolean("show_trajectory", true)
            setOnCheckedChangeListener { _, checked -> preferences.edit().putBoolean("show_trajectory", checked).apply() }
        }
        view.findViewById<View>(R.id.diyu_units).setOnClickListener {
            (parentFragment as? DiyuSettingsPageFragment)?.openPage(DiyuUnitsSettingsFragment(), "单位设置")
        }
        view.findViewById<View>(R.id.diyu_lights).setOnClickListener {
            (parentFragment as? DiyuSettingsPageFragment)?.openPage(LedMenuFragment(), "灯光设置")
        }
        view.findViewById<View>(R.id.diyu_about).setOnClickListener {
            (parentFragment as? DiyuSettingsPageFragment)?.openPage(DiyuAboutSettingsFragment(), "关于")
        }
    }
}

class DiyuUnitsSettingsFragment : MenuFragment() {
    override fun getPreferencesTitle() = "单位设置"
    override fun getLayoutId() = R.layout.diyu_settings_units
}

class DiyuAboutSettingsFragment : MenuFragment() {
    override fun getPreferencesTitle() = "关于"
    override fun getLayoutId() = R.layout.diyu_settings_about
    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        val context = requireContext()
        @Suppress("DEPRECATION")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "--"
        view.findViewById<android.widget.TextView>(R.id.diyu_app_version).text =
            "App：中科语翼  $version\n界面版本：20261123"
    }
}
