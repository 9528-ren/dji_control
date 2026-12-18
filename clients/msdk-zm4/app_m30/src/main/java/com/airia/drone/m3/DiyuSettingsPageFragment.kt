package com.airia.drone.m3

import dji.v5.ux.accessory.RTKServiceCoordinator
import android.os.Bundle
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import dji.v5.ux.core.ui.setting.ui.MenuFragmentFactory

/** Public no-arg constructor and child FragmentManager make Android process restoration safe. */
class DiyuSettingsPageFragment : Fragment(), FragmentManager.OnBackStackChangedListener {
    private var networkStatus:TextView?=null
    private val networkListener:(RTKServiceCoordinator.Status)->Unit={value->
        activity?.runOnUiThread{
            networkStatus?.text=value.text
            childFragmentManager.findFragmentById(dji.v5.ux.R.id.fragment_content)?.view
                ?.findViewById<dji.v5.ux.accessory.RTKWidget>(dji.v5.ux.R.id.rtk_widget)
                ?.rtkTypeSwitchWidget?.refreshSavedCoordinate()
        }
    }
    private var header: TextView? = null
    private var childHeader: View? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        childFragmentManager.addOnBackStackChangedListener(this)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val context = requireContext()
        val density = resources.displayMetrics.density
        val layout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (arguments?.getString("section") == "rtk") {
            layout.addView(Switch(context).apply {
                text = "联网自动连接网络 RTK"
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding((16 * density).toInt(), 0, (16 * density).toInt(), 0)
                isChecked = DiyuNetworkRtkAutoStart.isEnabled(context)
                setOnCheckedChangeListener { _, checked ->
                    DiyuNetworkRtkAutoStart.setEnabled(context, checked)
                }
            }, LinearLayout.LayoutParams(-1, (48 * density).toInt()))
        }
        if(arguments?.getString("section")=="rtk"){
            networkStatus=TextView(context).apply{text="等待网络RTK状态";textSize=12f;setTextColor(Color.WHITE);setPadding((16*density).toInt(),0,(12*density).toInt(),0)}
            layout.addView(networkStatus,LinearLayout.LayoutParams(-1,-2))
            RTKServiceCoordinator.addStatusListener(networkListener)
        }
        header = TextView(context).apply {
            textSize = 15f; setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding((16 * density).toInt(), 0, (12 * density).toInt(), 0)
            setOnClickListener { goBack() }
        }
        childHeader = header
        layout.addView(header, LinearLayout.LayoutParams(-1, (40 * density).toInt()))
        val body = FrameLayout(context).apply { id = dji.v5.ux.R.id.fragment_content }
        layout.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        return layout
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        if (childFragmentManager.fragments.isEmpty()) {
            val key = arguments?.getString("section") ?: "flight"
            val page: Fragment = when (key) {
                "flight" -> DiyuFlightSettingsFragment()
                "perception" -> DiyuVisionSettingsFragment()
                "general" -> DiyuGeneralSettingsFragment()
                "remote" -> DiyuRemoteSettingsFragment()
                "hd" -> DiyuHDSettingsFragment()
                "battery" -> com.airia.drone.ui.fragment.settings.BatterySettingsFragment()
                else -> MenuFragmentFactory.getMenuFragment(when (key) {
                    "remote" -> MenuFragmentFactory.FRAGMENT_TAG_RC
                    "hd" -> MenuFragmentFactory.FRAGMENT_TAG_HD
                    "battery" -> MenuFragmentFactory.FRAGMENT_TAG_BATTERY
                    "gimbal" -> MenuFragmentFactory.FRAGMENT_TAG_GIMBAL
                    "rtk" -> MenuFragmentFactory.FRAGMENT_TAG_RTK
                    else -> throw IllegalArgumentException(key)
                })
            }
            openPage(page, key)
        }
        onBackStackChanged()
    }

    fun openPage(fragment: Fragment, title: String) {
        if (childFragmentManager.isStateSaved) return
        childFragmentManager.beginTransaction().replace(dji.v5.ux.R.id.fragment_content, fragment)
            .addToBackStack(title).commit()
    }

    fun goBack(): Boolean {
        if (childFragmentManager.isStateSaved || childFragmentManager.backStackEntryCount <= 1) return false
        childFragmentManager.popBackStackImmediate()
        return true
    }

    override fun onBackStackChanged() {
        val count = childFragmentManager.backStackEntryCount
        childHeader?.visibility = if (count > 1) View.VISIBLE else View.GONE
        if (count > 1) header?.text = "‹  " + childFragmentManager.getBackStackEntryAt(count - 1).name.orEmpty()
    }

    override fun onDestroyView() { RTKServiceCoordinator.removeStatusListener(networkListener);networkStatus=null;header = null; childHeader = null; super.onDestroyView() }
    override fun onDestroy() {
        childFragmentManager.removeOnBackStackChangedListener(this)
        super.onDestroy()
    }

    companion object {
        fun create(section: String) = DiyuSettingsPageFragment().apply {
            arguments = Bundle().apply { putString("section", section) }
        }
    }
}
