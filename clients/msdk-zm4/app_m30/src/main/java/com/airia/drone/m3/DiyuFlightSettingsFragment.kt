package com.airia.drone.m3

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.airia.drone.R
import dji.v5.ux.core.ui.setting.ui.MenuFragment
import dji.v5.ux.core.ui.setting.fragment.SensorsMenuFragment

class DiyuFlightSettingsFragment : MenuFragment() {
    private var selectedTab = 0
    override fun getPreferencesTitle() = "飞行设置"
    override fun getLayoutId() = R.layout.diyu_settings_flight

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        val buttons = listOf(R.id.diyu_tab_control, R.id.diyu_tab_assist, R.id.diyu_tab_ar)
        val pages = listOf(R.id.diyu_flight_control, R.id.diyu_flight_assist, R.id.diyu_flight_ar)
        fun select(index: Int) {
            selectedTab = index
            pages.forEachIndexed { i, id -> view.findViewById<View>(id).visibility = if (index == i) View.VISIBLE else View.GONE }
            buttons.forEachIndexed { i, id ->
                view.findViewById<TextView>(id).apply {
                    setTextColor(if (index == i) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                    setBackgroundColor(if (index == i) android.graphics.Color.WHITE else android.graphics.Color.TRANSPARENT)
                }
            }
        }
        buttons.forEachIndexed { i, id -> view.findViewById<View>(id).setOnClickListener { select(i) } }
        select(state?.getInt("selected_tab") ?: 0)
        view.findViewById<View>(R.id.diyu_sensors).setOnClickListener {
            (parentFragment as? DiyuSettingsPageFragment)?.openPage(SensorsMenuFragment(), "传感器状态")
        }
    }
    override fun onSaveInstanceState(state: Bundle) {
        state.putInt("selected_tab", selectedTab)
        super.onSaveInstanceState(state)
    }
}
