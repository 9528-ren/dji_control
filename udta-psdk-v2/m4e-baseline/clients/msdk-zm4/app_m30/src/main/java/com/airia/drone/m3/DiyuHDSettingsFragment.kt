package com.airia.drone.m3

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.airia.drone.R
import com.airia.drone.data.AiriaDroneStatus
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.lte.LTEManager
import dji.v5.manager.aircraft.lte.LTELinkType
import dji.v5.ux.core.ui.setting.fragment.HDMenuFragment
import dji.v5.ux.core.ui.setting.ui.MenuFragment

class DiyuHDSettingsFragment : HDMenuFragment() {
    override fun getLayoutId() = R.layout.diyu_settings_hd
    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        view.findViewById<View>(R.id.diyu_lte).setOnClickListener {
            (parentFragment as? DiyuSettingsPageFragment)?.openPage(DiyuLteSettingsFragment(), "增强图传配置")
        }
    }
}

class DiyuLteSettingsFragment : MenuFragment() {
    private val handler = Handler(Looper.getMainLooper())
    private var target: Boolean? = null
    private var deadline = 0L
    private val refresh = object : Runnable {
        override fun run() { if (view != null && isResumed) { readBack(); handler.postDelayed(this, 700) } }
    }
    override fun getPreferencesTitle() = "增强图传配置"
    override fun getLayoutId() = R.layout.diyu_settings_lte
    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        view.findViewById<Switch>(R.id.diyu_lte_enable).setOnCheckedChangeListener { button, enabled ->
            if (!button.isPressed || target != null) return@setOnCheckedChangeListener
            target = enabled; deadline = SystemClock.elapsedRealtime() + 6000
            button.isEnabled = false
            LTEManager.getInstance().setLTEEnhancedTransmissionType(
                if (enabled) LTELinkType.OCU_SYNC_LTE else LTELinkType.OCU_SYNC,
                object : CommonCallbacks.CompletionCallback {
                    override fun onSuccess() { if (isAdded) activity?.runOnUiThread { readBack() } }
                    override fun onFailure(error: IDJIError) {
                        if (isAdded) activity?.runOnUiThread {
                            target = null; readBack()
                            Toast.makeText(context, "设置失败：${error.description()}", Toast.LENGTH_LONG).show()
                        }
                    }
                })
        }
        readBack()
    }
    private fun readBack() {
        val root = view ?: return
        val status = AiriaDroneStatus.getDroneStatus()
        val link = status.lteLinkInfo
        val actual = link?.lteLinkType == LTELinkType.OCU_SYNC_LTE
        if (target == actual || SystemClock.elapsedRealtime() > deadline) target = null
        root.findViewById<Switch>(R.id.diyu_lte_enable).apply {
            isChecked = actual
            isEnabled = link != null && target == null
        }
        root.findViewById<TextView>(R.id.diyu_lte_status).text =
            "飞机端：${status.aircrafDongleStateInfo ?: "未连接"}\n" +
            "遥控器端：${status.rcDongleStateInfo ?: "未连接"}\n" +
            "链路：${link?.lteLinkType ?: "不可用"}\n" +
            "认证：${if (status.lteAuthenticationInfo?.isLTEAuthenticated == true) "已认证" else "未认证"}"
    }
    override fun onResume() { super.onResume(); handler.removeCallbacks(refresh); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    override fun onDestroyView() { handler.removeCallbacks(refresh); target = null; super.onDestroyView() }
}
