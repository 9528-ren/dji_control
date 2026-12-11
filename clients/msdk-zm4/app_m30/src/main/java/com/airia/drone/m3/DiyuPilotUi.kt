package com.airia.drone.m3

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import com.airia.drone.R

/** Presentation/navigation and network RTK lifecycle; audio and MOP stay in the Activity. */
internal class DiyuPilotUi(private val activity: AppCompatActivity, state: Bundle?) {
    private val root: FrameLayout = activity.findViewById(R.id.diyu_root)
    private val overlay: View = activity.findViewById(R.id.diyu_drawer_overlay)
    private val drawer: LinearLayout = activity.findViewById(R.id.diyu_drawer)
    private val title: TextView = activity.findViewById(R.id.diyu_drawer_title)
    private val sdkContent: View = activity.findViewById(R.id.diyu_settings_content)
    private val sections = listOf(
        Section("control", "快捷控制", 0, "控"),
        Section("track", "航点与轨迹", 0, "迹"),
        Section("follow", "人员跟踪", 0, "跟"),
        Section("flight", "飞行设置", dji.v5.ux.R.drawable.uxsdk_ic_setting_drone),
        Section("perception", "感知避障设置", dji.v5.ux.R.drawable.uxsdk_ic_setting_obstacl_avoidance),
        Section("remote", "遥控器设置", dji.v5.ux.R.drawable.uxsdk_ic_setting_rc),
        Section("hd", "图传设置", dji.v5.ux.R.drawable.uxsdk_ic_setting_hd),
        Section("battery", "智能电池信息", dji.v5.ux.R.drawable.uxsdk_ic_setting_plane_electricity),
        Section("gimbal", "云台设置", dji.v5.ux.R.drawable.uxsdk_ic_setting_camera),
        Section("rtk", "精准定位设置", dji.v5.ux.R.drawable.uxsdk_ic_setting_rtk),
        Section("general", "通用设置", dji.v5.ux.R.drawable.uxsdk_ic_setting_more),
        Section("voice", "语音与连接", 0, "语"),
        Section("log", "语音与指令记录", 0, "志")
    )
    private val navigation = linkedMapOf<String, View>()
    private var selected = state?.getString("diyu.section") ?: "control"
    private val map: DiyuMiniMap? = try {
        DiyuMiniMap(activity, activity.findViewById(R.id.diyu_map_container), state)
    } catch (error: Exception) {
        android.util.Log.e("ZhiyuanMap", "Map initialization failed", error)
        activity.findViewById<FrameLayout>(R.id.diyu_map_container).apply {
            removeAllViews()
            addView(TextView(activity).apply {
                text = "地图暂不可用，点击查看日志"; setTextColor(Color.WHITE)
                gravity = android.view.Gravity.CENTER
            }, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener { openSection("log") }
        }
        null
    }
    private val topBar = DiyuTopBar(activity, activity.findViewById(R.id.diyu_top_bar))
    private val rtk = DiyuNetworkRtkAutoStart(activity) { status -> topBar.onNetworkRtkStatus(status) }

    init {
        activity.supportActionBar?.hide()
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enterFullscreen()
        activity.findViewById<View>(R.id.diyu_more).setOnClickListener { toggleDrawer() }
        activity.findViewById<View>(R.id.diyu_drawer_close).setOnClickListener { closeDrawer() }
        activity.findViewById<View>(R.id.diyu_drawer_scrim).setOnClickListener { closeDrawer() }
        activity.findViewById<TextView>(R.id.tv_voice_result).setOnClickListener { openSection("log") }
        // Keep the original left-hand MOP badge; only the right-hand items are simplified.
        activity.findViewById<View>(R.id.diyu_rtk_signal).setOnClickListener { openSection("rtk") }
        activity.findViewById<View>(R.id.diyu_rc_signal).setOnClickListener { openSection("remote") }
        activity.findViewById<View>(R.id.diyu_aircraft_battery).setOnClickListener { openSection("battery") }
        val nav = activity.findViewById<LinearLayout>(R.id.diyu_settings_navigation)
        for (section in sections) {
            val item: View = if (section.icon != 0) ImageButton(activity).apply {
                setImageResource(section.icon)
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(12), dp(12), dp(12), dp(12))
            } else TextView(activity).apply {
                text = section.shortName
                textSize = 16f
                gravity = android.view.Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            item.contentDescription = section.title
            item.setOnClickListener { select(section.key) }
            nav.addView(item, LinearLayout.LayoutParams(dp(52), dp(44)))
            navigation[section.key] = item
        }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val width = (root.width * 0.64f).toInt().coerceAtMost(dp(680))
            if (width > 0 && drawer.layoutParams.width != width) {
                drawer.layoutParams = (drawer.layoutParams as FrameLayout.LayoutParams).apply { this.width = width }
            }
        }
        topBar.start()
        rtk.start()
        if (sections.none { it.key == selected }) selected = "control"
        // Keep the screen clear after launch; native settings are created only when opened.
        overlay.visibility = View.GONE
    }

    fun enterFullscreen() {
        @Suppress("DEPRECATION")
        activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    private fun toggleDrawer() {
        if (overlay.visibility == View.VISIBLE) closeDrawer() else openSection(selected)
    }

    fun openSection(key: String) {
        if (activity.supportFragmentManager.isStateSaved) return
        map?.setExpanded(false)
        overlay.visibility = View.VISIBLE
        select(key)
    }

    private fun select(key: String) {
        if (key == "track") {
            activity.startActivity(android.content.Intent(activity, M3TrackActivity::class.java))
            return
        }
        if (key == "follow") {
            activity.startActivity(android.content.Intent(activity, VisualFollowActivity::class.java))
            return
        }
        val section = sections.firstOrNull { it.key == key } ?: return
        val manager = activity.supportFragmentManager
        if (manager.isStateSaved) return
        selected = key
        title.text = section.title
        navigation.forEach { (name, view) ->
            view.setBackgroundColor(if (name == key) Color.parseColor("#365874") else Color.TRANSPARENT)
        }
        val appPanels = mapOf("control" to R.id.diyu_controls_panel,
            "voice" to R.id.diyu_voice_settings_panel, "log" to R.id.diyu_log_panel)
        appPanels.forEach { (name, id) -> activity.findViewById<View>(id).visibility =
            if (name == key) View.VISIBLE else View.GONE }
        val isSettings = key !in appPanels
        sdkContent.visibility = if (isSettings) View.VISIBLE else View.GONE
        val transaction = manager.beginTransaction()
        for (fragment in manager.fragments) {
            if (fragment.tag?.startsWith("diyu.settings.") == true) {
                transaction.hide(fragment).setMaxLifecycle(fragment, Lifecycle.State.STARTED)
            }
        }
        if (isSettings) {
            val tag = "diyu.settings.$key"
            val fragment = manager.findFragmentByTag(tag)
            if (fragment != null) transaction.show(fragment).setMaxLifecycle(fragment, Lifecycle.State.RESUMED)
            else transaction.add(R.id.diyu_settings_content, DiyuSettingsPageFragment.create(key), tag)
        }
        transaction.commitNow()
    }

    private fun closeDrawer() { overlay.visibility = View.GONE; enterFullscreen() }

    fun handleBack(): Boolean {
        if (overlay.visibility == View.VISIBLE) {
            val page = activity.supportFragmentManager.findFragmentByTag("diyu.settings.$selected")
                as? DiyuSettingsPageFragment
            if (page?.goBack() == true) return true
            closeDrawer()
            return true
        }
        if (map?.isExpanded == true) { map.setExpanded(false); return true }
        return false
    }

    fun onResume() { map?.onResume(); rtk.refresh(); enterFullscreen() }
    fun onPause() { map?.onPause() }
    fun onLowMemory() { map?.onLowMemory() }
    fun onSaveInstanceState(state: Bundle) { state.putString("diyu.section", selected); map?.onSaveInstanceState(state) }
    fun onDestroy() {
        rtk.close()
        topBar.close()
        map?.onDestroy()
    }

    private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).toInt()
    private data class Section(val key: String, val title: String, val icon: Int, val shortName: String = "")
}
