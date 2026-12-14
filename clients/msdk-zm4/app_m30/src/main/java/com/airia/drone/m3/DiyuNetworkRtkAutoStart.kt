package com.airia.drone.m3

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dji.rtk.CoordinateSystem
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.key.RemoteControllerKey
import dji.sdk.keyvalue.value.remotecontroller.RCMode
import dji.sdk.keyvalue.value.rtkbasestation.RTKReferenceStationSource
import dji.sdk.keyvalue.value.rtkbasestation.RTKServiceState
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.KeyManager
import dji.v5.manager.aircraft.rtk.RTKCenter
import dji.v5.manager.aircraft.rtk.RTKSystemState
import dji.v5.manager.aircraft.rtk.RTKSystemStateListener
import dji.v5.manager.aircraft.rtk.network.INetworkServiceInfoListener
import dji.v5.manager.interfaces.INetworkRTKManager
import dji.v5.network.DJINetworkManager
import dji.v5.network.IDJINetworkStatusListener
import dji.v5.utils.common.NetworkUtils
import dji.v5.ux.accessory.RTKUtil

/** Restores the selected network RTK service using the same saved settings as the DJI RTK page. */
internal class DiyuNetworkRtkAutoStart(context: Context, private val render: (Status) -> Unit) {
    data class Status(val text: String, val description: String, val color: Int)

    private val handler = Handler(Looper.getMainLooper())
    private val preferences = preferences(context)
    private val center = RTKCenter.getInstance()
    private var active = false
    private var online = false
    private var wasConnected = false
    private var systemState: RTKSystemState? = null
    private var source = RTKReferenceStationSource.UNKNOWN
    private var serviceState = RTKServiceState.UNKNOWN
    private var lastStatus: Status? = null
    private var nextAttemptAt = 0L
    private var quietUntil = 0L
    private var retryDelay = 20_000L
    private var enableDeadline = 0L
    private var generation = 0L
    private val serviceStates = HashMap<RTKReferenceStationSource, RTKServiceState>()
    private var networkRegistered = false
    private val services = ArrayList<Pair<INetworkRTKManager, INetworkServiceInfoListener>>()

    private val networkListener = IDJINetworkStatusListener { available -> dispatch {
        updateNetwork(available)
        refresh()
    } }
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == ENABLED) dispatch { generation++; nextAttemptAt = 0L; refresh() }
    }
    private val systemListener = RTKSystemStateListener { state -> dispatch {
        systemState = state
        if (source != state.rtkReferenceStationSource) {
            source = state.rtkReferenceStationSource
            generation++
            serviceState = serviceStates[source] ?: RTKServiceState.UNKNOWN
            nextAttemptAt = 0L
            retryDelay = 20_000L
        }
        refresh()
    } }
    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            refresh()
            handler.postDelayed(this, 1_000L)
        }
    }

    fun start() {
        if (active) return
        active = true
        try {
            online = NetworkUtils.isNetworkAvailable()
            val keys = KeyManager.getInstance()
            keys.listen(KeyTools.createKey(FlightControllerKey.KeyConnection), this) { _, _ -> dispatch { refresh() } }
            keys.listen(KeyTools.createKey(FlightControllerKey.KeyAreMotorsOn), this) { _, _ -> dispatch { refresh() } }
            keys.listen(KeyTools.createKey(RemoteControllerKey.KeyRcMachineMode), this) { _, _ -> dispatch { refresh() } }
            center.addRTKSystemStateListener(systemListener)
            observe(center.customRTKManager, RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE)
            observe(center.qxrtkManager, RTKReferenceStationSource.QX_NETWORK_SERVICE)
            observe(center.cmccrtkManager, RTKReferenceStationSource.NTRIP_NETWORK_SERVICE)
            preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
            networkRegistered = true
            DJINetworkManager.getInstance().addNetworkStatusListener(networkListener)
            // Also handles launch with a network already connected; no network-change event is needed.
            handler.post(tick)
        } catch (error: Exception) {
            close()
            Log.e(TAG, "RTK initialization failed", error)
            render(Status("RTK --", "RTK状态暂不可用，请在精准定位设置中检查", GREY))
        }
    }

    private fun observe(manager: INetworkRTKManager, provider: RTKReferenceStationSource) {
        val listener = object : INetworkServiceInfoListener {
            override fun onServiceStateUpdate(state: RTKServiceState?) = dispatch {
                // Other providers must not mark the currently selected service as connected.
                if (state != null) serviceStates[provider] = state
                if (provider == source && state != null) {
                    serviceState = state
                    if (isTransportReady()) retryDelay = 20_000L
                    refresh()
                }
            }
            override fun onErrorCodeUpdate(code: IDJIError?) = dispatch {
                if (provider == source && code != null) {
                    serviceState = RTKServiceState.UNKNOWN
                    serviceStates[provider] = RTKServiceState.UNKNOWN
                    Log.w(TAG, "Network RTK error: $code")
                    refresh()
                }
            }
        }
        services.add(manager to listener)
        manager.addNetworkRTKServiceInfoListener(listener)
    }

    private fun updateNetwork(available: Boolean) {
        if (online == available) return
        online = available
        generation++
        // Discard a stale TRANSMITTING state when the internet connection is lost/restored.
        serviceState = RTKServiceState.UNKNOWN
        serviceStates.clear()
        if (available) { nextAttemptAt = 0L; retryDelay = 20_000L }
    }

    fun refresh() {
        if (!active) return
        try {
            updateNetwork(NetworkUtils.isNetworkAvailable())
            val keys = KeyManager.getInstance()
            val connected = keys.getValue(KeyTools.createKey(FlightControllerKey.KeyConnection)) == true
            if (!connected) {
                if (wasConnected) {
                    systemState = null
                    source = RTKReferenceStationSource.UNKNOWN
                    serviceState = RTKServiceState.UNKNOWN
                    serviceStates.clear()
                    generation++
                    nextAttemptAt = 0L
                    quietUntil = 0L
                }
                wasConnected = false
                show("RTK --", "飞行器未连接", GREY)
                return
            }
            wasConnected = true
            val state = systemState
            if (state == null) { show("RTK --", "等待飞行器RTK状态", GREY); return }
            val networkSource = isNetworkSource(source)
            val enabled = preferences.getBoolean(ENABLED, true)
            val now = SystemClock.elapsedRealtime()
            if (networkSource &&
                keys.getValue(KeyTools.createKey(RemoteControllerKey.KeyRcMachineMode)) == RCMode.CHANNEL_B) {
                show("RTK --", "B控不支持网络RTK连接", GREY)
                return
            }
            if (networkSource && !online) {
                show("RTK 离线", if (enabled) "网络不可用，恢复后自动重连" else "网络不可用", GREY)
                return
            }
            if (!state.isRTKEnabled) {
                show("RTK 关闭", "RTK模块未开启", GREY)
                if (networkSource && online && enabled && configured() &&
                    keys.getValue(KeyTools.createKey(RemoteControllerKey.KeyRcMachineMode)) != RCMode.CHANNEL_B &&
                    keys.getValue(KeyTools.createKey(FlightControllerKey.KeyAreMotorsOn)) == false &&
                    now >= enableDeadline) {
                    // Never switch the RTK module in flight or when motor state is unknown.
                    enableDeadline = now + 20_000L
                    center.setAircraftRTKModuleEnabled(true, object : CommonCallbacks.CompletionCallback {
                        override fun onSuccess() = dispatch { refresh() }
                        override fun onFailure(error: IDJIError) = dispatch {
                            Log.w(TAG, "RTK module enable failed: $error")
                        }
                    })
                }
                return
            }
            val ready = isTransportReady()
            when {
                state.rtkHealthy && (source == RTKReferenceStationSource.BASE_STATION || ready) ->
                    show("RTK 就绪", "飞行器RTK状态正常", GREEN)
                networkSource && !configured() -> show("RTK 待配置", "请先在精准定位中保存网络RTK配置", AMBER)
                networkSource && ready -> show("RTK 定位中", "差分服务已连接，等待飞行器RTK定位", AMBER)
                networkSource && !enabled -> show("RTK 未连接", "网络RTK自动连接已关闭，可在精准定位中手动连接", GREY)
                networkSource -> show("RTK 连接中", "等待网络RTK服务：${serviceState.name}", AMBER)
                else -> show("RTK 未就绪", "等待RTK差分定位", AMBER)
            }
            if (!enabled || !networkSource || !configured() || ready ||
                keys.getValue(KeyTools.createKey(RemoteControllerKey.KeyRcMachineMode)) == RCMode.CHANNEL_B ||
                now < nextAttemptAt || now < quietUntil) return
            // Reserve before calling the SDK: callbacks may run synchronously on some versions.
            quietUntil = now + 20_000L
            nextAttemptAt = now + retryDelay
            retryDelay = (retryDelay * 2L).coerceAtMost(60_000L)
            Log.i(TAG, "rtk.auto.start provider=${source.name}")
            startService()
        } catch (error: Exception) {
            // A temporarily unavailable SDK must not crash the flight/voice page.
            show("RTK --", "RTK状态暂不可用", GREY)
            if (lastErrorClass != error.javaClass.name) Log.w(TAG, "RTK unavailable", error)
            lastErrorClass = error.javaClass.name
        }
    }

    private var lastErrorClass = ""

    private fun startService() {
        val provider = source
        val token = ++generation
        val manager = when (provider) {
            RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE -> center.customRTKManager
            RTKReferenceStationSource.QX_NETWORK_SERVICE -> center.qxrtkManager
            RTKReferenceStationSource.NTRIP_NETWORK_SERVICE -> center.cmccrtkManager
            else -> return
        }
        val coordinate = if (provider == RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE) null
            else RTKUtil.getNetRTKCoordinateSystem(provider)
        if (provider == RTKReferenceStationSource.QX_NETWORK_SERVICE && coordinate == null) {
            // Reuse the service's own coordinate system instead of inventing a coordinate setting.
            manager.getNetworkRTKCoordinateSystem(object : CommonCallbacks.CompletionCallbackWithParam<CoordinateSystem> {
                override fun onSuccess(value: CoordinateSystem?) = dispatch {
                    if (value != null && validAttempt(token, provider)) reconnect(manager, provider, token, value)
                }
                override fun onFailure(error: IDJIError) = dispatch {
                    Log.w(TAG, "RTK coordinate query failed: $error")
                }
            })
        } else reconnect(manager, provider, token, coordinate)
    }

    private fun validAttempt(token: Long, provider: RTKReferenceStationSource): Boolean =
        active && generation == token && source == provider && online &&
            preferences.getBoolean(ENABLED, true) && systemState?.isRTKEnabled == true &&
            !isTransportReady() && NetworkUtils.isNetworkAvailable() &&
            KeyManager.getInstance().getValue(KeyTools.createKey(RemoteControllerKey.KeyRcMachineMode)) != RCMode.CHANNEL_B &&
            KeyManager.getInstance().getValue(KeyTools.createKey(FlightControllerKey.KeyConnection)) == true

    private fun reconnect(manager: INetworkRTKManager, provider: RTKReferenceStationSource,
                          token: Long, coordinate: CoordinateSystem?) {
        if (!validAttempt(token, provider)) return
        // Reset a failed session once per attempt, never a transmitting session on each timer tick.
        manager.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() = dispatch {
                if (validAttempt(token, provider)) {
                    if (provider == RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE) {
                        val settings = RTKUtil.getRtkCustomNetworkSetting() ?: return@dispatch
                        if (settings.serverAddress.isNullOrBlank() || (settings.port ?: 0) !in 1..65535) return@dispatch
                        manager.customNetworkRTKSettings = settings
                    }
                    manager.startNetworkRTKService(coordinate, object : CommonCallbacks.CompletionCallback {
                        override fun onSuccess() = dispatch {
                            // The actual service/aircraft callbacks, rather than this return, drive the indicator.
                            Log.i(TAG, "rtk.auto.request.accepted provider=${provider.name}")
                        }
                        override fun onFailure(error: IDJIError) = dispatch {
                            Log.w(TAG, "Network RTK start failed: $error")
                        }
                    })
                }
            }
            override fun onFailure(error: IDJIError) = dispatch {
                Log.w(TAG, "Network RTK reset failed: $error")
            }
        })
    }

    private fun configured(): Boolean = when (source) {
        RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE -> {
            val settings = RTKUtil.getRtkCustomNetworkSetting()
            settings != null && !settings.serverAddress.isNullOrBlank() &&
                (settings.port ?: 0) in 1..65535
        }
        RTKReferenceStationSource.NTRIP_NETWORK_SERVICE -> RTKUtil.getNetRTKCoordinateSystem(source) != null
        RTKReferenceStationSource.QX_NETWORK_SERVICE -> true // Existing activated DJI service/account.
        else -> false
    }

    private fun isTransportReady() = serviceState.name in setOf(
        "TRANSMITTING", "RTCM_CONNECTED", "RTCM_NORMAL", "RTCM_USER_HAS_ACTIVATE",
        "RTCM_USER_ACCOUNT_EXPIRES_SOON", "RTCM_USE_DEFAULT_MOUNT_POINT"
    )

    private fun show(text: String, description: String, color: Int) {
        val status = Status(text, description, color)
        if (lastStatus != status) { lastStatus = status; render(status) }
    }

    private fun dispatch(action: () -> Unit) {
        handler.post {
            if (active) try { action() }
            catch (error: Exception) {
                Log.w(TAG, "RTK callback unavailable", error)
                show("RTK --", "RTK状态暂不可用", GREY)
            }
        }
    }

    fun close() {
        active = false
        generation++
        handler.removeCallbacksAndMessages(null)
        preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        if (networkRegistered) {
            try { DJINetworkManager.getInstance().removeNetworkStatusListener(networkListener) }
            catch (error: Exception) { Log.w(TAG, "Network listener cleanup failed", error) }
            networkRegistered = false
        }
        try { center.removeRTKSystemStateListener(systemListener) }
        catch (error: Exception) { Log.w(TAG, "RTK listener cleanup failed", error) }
        services.forEach { (manager, listener) ->
            try { manager.removeNetworkRTKServiceInfoListener(listener) }
            catch (error: Exception) { Log.w(TAG, "RTK service listener cleanup failed", error) }
        }
        services.clear()
        try { KeyManager.getInstance().cancelListen(this) }
        catch (error: Exception) { Log.w(TAG, "RTK key listener cleanup failed", error) }
        // Keep the active service connected when closing/recreating the UI.
    }

    companion object {
        private const val TAG = "ZhongkeYuyiRTK"
        private const val ENABLED = "network_rtk_auto_start"
        private const val GREY = 0xFFB8C3CF.toInt()
        private const val AMBER = 0xFFFFCE63.toInt()
        private const val GREEN = 0xFF51D69C.toInt()
        private fun preferences(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences("diyu_flight_ui", Context.MODE_PRIVATE)
        fun isEnabled(context: Context) = preferences(context).getBoolean(ENABLED, true)
        fun setEnabled(context: Context, enabled: Boolean) {
            preferences(context).edit().putBoolean(ENABLED, enabled).apply()
        }
        private fun isNetworkSource(source: RTKReferenceStationSource) = source in setOf(
            RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE,
            RTKReferenceStationSource.QX_NETWORK_SERVICE,
            RTKReferenceStationSource.NTRIP_NETWORK_SERVICE
        )
    }
}
