package com.airia.drone.m3

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import com.airia.drone.R
import dji.sdk.keyvalue.key.AirLinkKey
import dji.sdk.keyvalue.key.BatteryKey
import dji.sdk.keyvalue.key.DJIKeyInfo
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution
import dji.v5.manager.KeyManager
import dji.v5.manager.aircraft.rtk.RTKCenter
import dji.v5.manager.aircraft.rtk.RTKLocationInfoListener
import dji.v5.manager.aircraft.rtk.RTKSystemState
import dji.v5.manager.aircraft.rtk.RTKSystemStateListener

/** Read-only presentation. MOP state and network RTK connection logic have separate owners. */
internal class DiyuTopBar(private val context: Context, private val root: View) {
    private val connection = root.findViewById(R.id.diyu_aircraft_connection) as TextView
    private val satelliteValue = root.findViewById(R.id.diyu_satellite_count) as TextView
    private val satelliteState = root.findViewById(R.id.diyu_rtk_state) as TextView
    private val rcValue = root.findViewById(R.id.diyu_rc_value) as TextView
    private val batteryValue = root.findViewById(R.id.diyu_battery_percent) as TextView
    private val batteryVoltage = root.findViewById(R.id.diyu_battery_voltage) as TextView
    private val satelliteIcon = root.findViewById(R.id.diyu_satellite_icon) as DiyuStatusIconView
    private val rcIcon = root.findViewById(R.id.diyu_rc_icon) as DiyuStatusIconView
    private val batteryIcon = root.findViewById(R.id.diyu_battery_icon) as DiyuStatusIconView
    private val handler = Handler(Looper.getMainLooper())
    private var active = false
    private var receiverRegistered = false
    private var refreshPending = false
    private var rtkState: RTKSystemState? = null
    private var positioning: RTKPositioningSolution? = null
    private var pendingPositioning: RTKPositioningSolution? = null
    private var pendingPositioningSinceMs = 0L
    private var pendingPositioningCount = 0
    private var lastValidPositioningAtMs = 0L
    private var networkStatus: DiyuNetworkRtkAutoStart.Status? = null
    private var controllerPercent: Int? = null
    private var controllerVoltage: Int? = null
    private var reportedError = false

    private val systemListener = RTKSystemStateListener { state -> handler.post {
        if (active) { rtkState = state; requestRefresh() }
    } }
    private val locationListener = RTKLocationInfoListener { info -> handler.post {
        if (active) {
            observePositioning(info.rtkLocation?.positioningSolution)
            requestRefresh()
        }
    } }
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (active && intent != null) updateControllerBattery(intent)
        }
    }
    private val renderTask = Runnable { refreshPending = false; if (active) render() }
    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            requestRefresh()
            handler.postDelayed(this, 1000L)
        }
    }

    init {
        satelliteIcon.symbol = DiyuStatusIconView.Symbol.SATELLITE
        rcIcon.symbol = DiyuStatusIconView.Symbol.RADIO
        batteryIcon.symbol = DiyuStatusIconView.Symbol.BATTERY
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> layoutConnection() }
    }

    private fun layoutConnection() {
        val density = context.resources.displayMetrics.density
        val gap = (8f * density).toInt()
        val left = root.findViewById<View>(R.id.layout_mop_status).right + gap
        val right = root.findViewById<View>(R.id.diyu_right_status).left - gap
        val available = (right - left).coerceAtLeast(0)
        val width = (180f * density).toInt().coerceAtMost(available)
        val position = ((root.width - width) / 2).coerceIn(left, (right - width).coerceAtLeast(left))
        val params = connection.layoutParams as FrameLayout.LayoutParams
        if (params.width != width || params.leftMargin != position || params.gravity != (Gravity.TOP or Gravity.LEFT)) {
            params.width = width; params.leftMargin = position; params.gravity = Gravity.TOP or Gravity.LEFT
            connection.layoutParams = params
        }
    }

    fun onNetworkRtkStatus(status: DiyuNetworkRtkAutoStart.Status) {
        networkStatus = status
        requestRefresh()
    }

    fun start() {
        if (active) return
        active = true
        watch(FlightControllerKey.KeyConnection)
        watch(FlightControllerKey.KeyGPSSatelliteCount)
        watch(AirLinkKey.KeyUpLinkQualityRaw)
        watch(BatteryKey.KeyNumberOfConnectedBatteries, ComponentIndexType.AGGREGATION)
        for (index in arrayOf(ComponentIndexType.LEFT_OR_MAIN, ComponentIndexType.RIGHT)) {
            watch(BatteryKey.KeyConnection, index)
            watch(BatteryKey.KeyChargeRemainingInPercent, index)
            watch(BatteryKey.KeyVoltage, index)
        }
        try {
            RTKCenter.getInstance().addRTKSystemStateListener(systemListener)
            RTKCenter.getInstance().addRTKLocationInfoListener(locationListener)
        } catch (error: Exception) { report(error) }
        try {
            val sticky = context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            receiverRegistered = true
            if (sticky != null) updateControllerBattery(sticky)
        } catch (error: Exception) { report(error) }
        render()
        handler.post(tick)
    }

    private fun <T> watch(info: DJIKeyInfo<T>, index: ComponentIndexType? = null) {
        try {
            val key = if (index == null) KeyTools.createKey(info) else KeyTools.createKey(info, index)
            KeyManager.getInstance().listen(key, this) { _, _ -> requestRefresh() }
        } catch (error: Exception) { report(error) }
    }

    private fun <T> value(info: DJIKeyInfo<T>, index: ComponentIndexType? = null): T? = try {
        val key = if (index == null) KeyTools.createKey(info) else KeyTools.createKey(info, index)
        KeyManager.getInstance().getValue(key)
    } catch (error: Exception) { report(error); null }

    private fun updateControllerBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        controllerPercent = if (level >= 0 && scale > 0 && level <= scale) level * 100 / scale else null
        controllerVoltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1).takeIf { it > 0 }
        requestRefresh()
    }

    private fun requestRefresh() {
        handler.post {
            if (active && !refreshPending) {
                refreshPending = true
                handler.postDelayed(renderTask, 50L)
            }
        }
    }

    private fun render() {
        if (!active) return
        val connected = value(FlightControllerKey.KeyConnection) == true
        connection.text = if (connected) "飞行器已连接" else "飞行器未连接"
        connection.setTextColor(if (connected) GREEN else WHITE)
        if (!connected) {
            rtkState = null
            positioning = null
            pendingPositioning = null
            pendingPositioningCount = 0
            pendingPositioningSinceMs = 0L
            lastValidPositioningAtMs = 0L
        }
        renderSatellite(connected)
        val signal = if (connected) value(AirLinkKey.KeyUpLinkQualityRaw)?.takeIf { it in 0..100 } else null
        rcValue.text = DiyuStatusText.rc(connected, signal)
        val radioColor = if (!connected) RED else if (signal == null) GREY else WHITE
        rcValue.setTextColor(radioColor); rcIcon.statusColor = radioColor; rcIcon.value = signal
        root.findViewById<View>(R.id.diyu_rc_signal).contentDescription =
            if (signal != null) "遥控链路信号强度 $signal%" else "遥控链路未连接或信号未知"
        renderBattery(connected)
    }

    /** Ignore one or two transient SDK solution values; accept a change after
     * three consecutive callbacks spanning at least 1.5 seconds. This only
     * stabilizes the indicator; flight/task gates continue using live data.
     */
    private fun observePositioning(next: RTKPositioningSolution?) {
        if (next == null || next == RTKPositioningSolution.UNKNOWN) return
        val now = SystemClock.elapsedRealtime()
        lastValidPositioningAtMs = now
        if (next == positioning) {
            pendingPositioning = null
            pendingPositioningCount = 0
            pendingPositioningSinceMs = 0L
            return
        }
        if (next != pendingPositioning) {
            pendingPositioning = next
            pendingPositioningCount = 1
            pendingPositioningSinceMs = now
            return
        }
        pendingPositioningCount++
        if (pendingPositioningCount >= 3 && now - pendingPositioningSinceMs >= RTK_SOLUTION_STABLE_MS) {
            positioning = next
            pendingPositioning = null
            pendingPositioningCount = 0
            pendingPositioningSinceMs = 0L
        }
    }

    private fun renderSatellite(connected: Boolean) {
        val state = rtkState
        val currentPositioning = positioning.takeIf {
            lastValidPositioningAtMs > 0L &&
                SystemClock.elapsedRealtime() - lastValidPositioningAtMs <= RTK_POSITION_MAX_AGE_MS
        }
        val receiverCounts = if (connected && state?.isRTKEnabled == true)
            state.satelliteInfo?.mobileStationReceiver1Info?.mapNotNull { receiver -> receiver.count?.takeIf { it >= 0 } }
        else null
        val count = if (!receiverCounts.isNullOrEmpty()) receiverCounts.sum()
            else if (connected) value(FlightControllerKey.KeyGPSSatelliteCount) else null
        satelliteValue.text = DiyuStatusText.satellites(connected, count)
        val fixed = connected && state?.isRTKEnabled == true && state.rtkHealthy &&
            currentPositioning == RTKPositioningSolution.FIXED_POINT
        val color = when { !connected -> RED; fixed -> GREEN; else -> AMBER }
        satelliteValue.setTextColor(color); satelliteIcon.statusColor = color
        satelliteState.text = when {
            !connected -> "RTK --"
            state?.isRTKEnabled == false -> "RTK 关闭"
            fixed -> "RTK FIX"
            currentPositioning == RTKPositioningSolution.FLOAT -> "RTK FLOAT"
            else -> networkStatus?.text ?: "RTK --"
        }
        satelliteState.setTextColor(color)
        root.findViewById<View>(R.id.diyu_rtk_signal).contentDescription =
            "卫星数 ${satelliteValue.text}，${satelliteState.text}。${networkStatus?.description.orEmpty()}"
    }

    private fun renderBattery(connected: Boolean) {
        var lowest: Int? = null
        if (!connected) {
            batteryValue.text = "RC ${DiyuStatusText.percent(controllerPercent)}"
            batteryVoltage.text = DiyuStatusText.volts(controllerVoltage)
            lowest = controllerPercent
            root.findViewById<View>(R.id.diyu_aircraft_battery).contentDescription =
                "飞行器未连接，当前显示遥控器电量 ${batteryValue.text}，电压 ${batteryVoltage.text}"
        } else {
            val main = ComponentIndexType.LEFT_OR_MAIN
            val right = ComponentIndexType.RIGHT
            val dual = (value(BatteryKey.KeyNumberOfConnectedBatteries, ComponentIndexType.AGGREGATION) ?: 0) >= 2
            val leftConnected = value(BatteryKey.KeyConnection, main) != false
            val rightConnected = value(BatteryKey.KeyConnection, right) != false
            val p1 = if (leftConnected) value(BatteryKey.KeyChargeRemainingInPercent, main)?.takeIf { it in 0..100 } else null
            val v1 = if (leftConnected) value(BatteryKey.KeyVoltage, main) else null
            if (dual) {
                val p2 = if (rightConnected) value(BatteryKey.KeyChargeRemainingInPercent, right)?.takeIf { it in 0..100 } else null
                val v2 = if (rightConnected) value(BatteryKey.KeyVoltage, right) else null
                batteryValue.text = "${DiyuStatusText.percent(p1)} / ${DiyuStatusText.percent(p2)}"
                batteryVoltage.text = "${DiyuStatusText.volts(v1)} / ${DiyuStatusText.volts(v2)}"
                lowest = listOfNotNull(p1, p2).minOrNull()
                root.findViewById<View>(R.id.diyu_aircraft_battery).contentDescription =
                    "飞行器左、右电池：${batteryValue.text}，${batteryVoltage.text}"
            } else {
                batteryValue.text = DiyuStatusText.percent(p1)
                batteryVoltage.text = DiyuStatusText.volts(v1)
                lowest = p1
                root.findViewById<View>(R.id.diyu_aircraft_battery).contentDescription =
                    "飞行器电池：${batteryValue.text}，${batteryVoltage.text}"
            }
        }
        batteryIcon.value = lowest
        batteryIcon.statusColor = if (lowest == null) GREY else WHITE
        batteryValue.setTextColor(if (lowest == null) GREY else WHITE)
        batteryVoltage.setTextColor(if (lowest == null) GREY else WHITE)
    }

    fun close() {
        if (!active) return
        active = false
        handler.removeCallbacksAndMessages(null); refreshPending = false
        if (receiverRegistered) {
            try { context.unregisterReceiver(batteryReceiver) } catch (error: Exception) { report(error) }
            receiverRegistered = false
        }
        try { RTKCenter.getInstance().removeRTKSystemStateListener(systemListener) } catch (error: Exception) { report(error) }
        try { RTKCenter.getInstance().removeRTKLocationInfoListener(locationListener) } catch (error: Exception) { report(error) }
        try { KeyManager.getInstance().cancelListen(this) } catch (error: Exception) { report(error) }
        rtkState = null; positioning = null
    }

    private fun report(error: Exception) {
        if (!reportedError) Log.w("YuyiTopBar", "Telemetry temporarily unavailable", error)
        reportedError = true
    }

    companion object {
        private const val WHITE = 0xFFF4F6F8.toInt()
        private const val GREY = 0xFF9DA8B4.toInt()
        private const val RED = 0xFFFF525E.toInt()
        private const val GREEN = 0xFF65DFB2.toInt()
        private const val AMBER = 0xFFF3CD75.toInt()
        private const val RTK_SOLUTION_STABLE_MS = 1500L
        private const val RTK_POSITION_MAX_AGE_MS = 3000L
    }
}
