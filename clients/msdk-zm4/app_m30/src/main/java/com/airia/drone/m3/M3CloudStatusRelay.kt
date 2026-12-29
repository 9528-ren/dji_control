package com.airia.drone.m3

import android.content.Context
import android.content.Intent
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.manager.KeyManager
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

internal class M3CloudStatusRelay private constructor(
    context: Context,
    private val request: Request,
    private val aircraft: Int,
    private val gimbalKey: ByteArray?
) {
    private val appContext=context.applicationContext
    private val client = OkHttpClient.Builder().apply {
        val certificate = context.assets.open("m3-ai-server.cer").use {
            CertificateFactory.getInstance("X.509").generateCertificate(it)
        }
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("m3-relay", certificate)
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(store)
        val trust = factory.trustManagers.filterIsInstance<X509TrustManager>().single()
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        sslSocketFactory(tls.socketFactory, trust)
        pingInterval(20, TimeUnit.SECONDS)
    }.build()

    private class Link(val prefix: String) {
        @Volatile var socket: WebSocket? = null
        @Volatile var ready = false
        var windowStartMs = 0L
        var queriesInWindow = 0
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastConnection = SystemClock.elapsedRealtime()
    private var nextAttemptMs = 0L
    private var retryMs = 2_000L
    @Volatile private var link: Link? = null
    private val observer: (String) -> Unit = ::forwardStatus
    private val acceptedGimbalNonces = LinkedHashMap<String, Long>()
    private val tick = object : Runnable {
        override fun run() {
            if (!M3WidgetController.isPayloadConnected()) {
                disconnect()
                nextAttemptMs = 0L
                retryMs = 2_000L
            } else if (link == null && SystemClock.elapsedRealtime() >= nextAttemptMs) {
                connect()
            }
            handler.postDelayed(this, 1_000L)
        }
    }

    fun start() {
        M3WidgetController.cloudStatusObserver = observer
        handler.post(tick)
    }

    fun stop() {
        handler.removeCallbacks(tick)
        if (M3WidgetController.cloudStatusObserver === observer) {
            M3WidgetController.cloudStatusObserver = null
        }
        disconnect()
        client.dispatcher.executorService.shutdown()
    }

    private fun connect() {
        val current = Link("TRK,cloud-${++lastConnection}-")
        link = current
        current.socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                handler.post {
                    if (link === current && M3WidgetController.isPayloadConnected()) {
                        current.ready = true
                        retryMs = 2_000L
                        Log.i(TAG, "Public status relay connected")
                    } else {
                        webSocket.cancel()
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (link !== current || !current.ready || text.length > 1536) return
                val now = SystemClock.elapsedRealtime()
                if (now - current.windowStartMs >= 1_000L) {
                    current.windowStartMs = now
                    current.queriesInWindow = 0
                }
                for (raw in text.lineSequence()) {
                    val query = raw.trim()
                    if (query.startsWith("CG1,")) {
                        if (current.queriesInWindow >= 12) break
                        current.queriesInWindow++
                        handleGimbal(current, query)
                        continue
                    }
                    if (query.startsWith("RF1,")) {
                        handleAuthorizedCommand(current, query)
                        continue
                    }
                    if (aircraft in 2..4 && query in gimbalControls) {
                        if (current.queriesInWindow >= 12) break
                        current.queriesInWindow++
                        val action = when (query) {
                            "PITCH_UP" -> M3WidgetController.WidgetAction.PITCH_UP
                            "PITCH_DOWN" -> M3WidgetController.WidgetAction.PITCH_DOWN
                            else -> M3WidgetController.WidgetAction.RECENTER
                        }
                        M3WidgetController.sendCloudGimbal(action, {
                            link === current && current.ready
                        }) { accepted ->
                            if (link === current && current.ready) {
                                current.socket?.send(if (accepted) "OK\n" else "ERROR:gimbal_unconfirmed\n")
                            }
                        }
                        continue
                    }
                    val status = query == "VIS,STAT" || query == "MAP,STAT"
                    val track = trackQuery.matchEntire(query)
                    // Slots 2-4 use the existing authenticated relay protocol.
                    // Aircraft 1 continues to require its signed command envelope.
                    val fleetCommand = aircraft in 2..4 &&
                        (query in flightControls ||
                            authorizedTrack.matches(query))
                    if (!status && track == null && !fleetCommand) continue
                    if (current.queriesInWindow >= 12) break
                    current.queriesInWindow++
                    val command = if (query.startsWith("TRK,"))
                        current.prefix + query.removePrefix("TRK,") else query
                    sendTaskAware(current,query,command){link===current&&current.ready}
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
                retry(current, "closed ($code)")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                retry(current, response?.code?.toString() ?: t.javaClass.simpleName)
            }
        })
    }

    private fun handleGimbal(current: Link, line: String) {
        val key = gimbalKey ?: return
        val fields = gimbalPacket.matchEntire(line)?.groupValues ?: return
        val (_, sentAt, nonce, command, signature) = fields
        val issuedMs = sentAt.toLong()
        val nowMs = System.currentTimeMillis()
        if (issuedMs !in (nowMs - GIMBAL_MAX_AGE_MS)..(nowMs + GIMBAL_FUTURE_MS)) return
        val signer = Mac.getInstance("HmacSHA256")
        signer.init(SecretKeySpec(key, "HmacSHA256"))
        val expected = signer.doFinal("m3:gimbal:v1,$aircraft,$sentAt,$nonce,$command".toByteArray(Charsets.UTF_8))
        if (!MessageDigest.isEqual(expected, decodeHex(signature))) return
        val nowElapsed = SystemClock.elapsedRealtime()
        synchronized(acceptedGimbalNonces) {
            acceptedGimbalNonces.entries.removeAll { it.value <= nowElapsed }
            if (nonce in acceptedGimbalNonces || acceptedGimbalNonces.size >= 16) return
            acceptedGimbalNonces[nonce] = nowElapsed + GIMBAL_MAX_AGE_MS + GIMBAL_FUTURE_MS
        }

        val action = when (command) {
            "PITCH_UP" -> M3WidgetController.WidgetAction.PITCH_UP
            "PITCH_DOWN" -> M3WidgetController.WidgetAction.PITCH_DOWN
            else -> M3WidgetController.WidgetAction.RECENTER
        }
        M3WidgetController.sendCloudGimbal(action, {
            val time = System.currentTimeMillis()
            link === current && current.ready && time <= issuedMs + GIMBAL_MAX_AGE_MS
        }) { acknowledged ->
            if (link === current && current.ready) {
                val result = if (acknowledged) "OK" else "UNCONFIRMED"
                current.socket?.send("CG1_ACK,$nonce,$result\n")
            }
        }
    }

    private fun handleAuthorizedCommand(current: Link, line: String) {
        val (_, sentAt, nonce, encoded) = relayCommand.matchEntire(line)?.groupValues ?: return
        val issued = sentAt.toLong()
        val now = System.currentTimeMillis()
        if (issued !in (now - CONTROL_MAX_AGE_MS)..(now + CONTROL_FUTURE_MS)) return
        val command = try {
            String(Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.US_ASCII)
        } catch (error: IllegalArgumentException) {
            return
        }
        if (command.length > 512 || !command.all { it in ' '..'~' }) return
        val request = when {
            command in flightControls -> "${current.prefix}ack-$nonce,WIDGET_LATEST,$command"
            authorizedTrack.matches(command) -> current.prefix + command.removePrefix("TRK,")
            else -> return
        }
        sendTaskAware(current,command,request){link===current&&current.ready&&System.currentTimeMillis()<=issued+CONTROL_MAX_AGE_MS}
    }

    private fun sendTaskAware(current:Link,original:String,forwarded:String,valid:()->Boolean){
        val verb=original.split(',').getOrNull(2)
        if(verb!="TASK_START"){
            if(verb in listOf("BOX_STOP","FOLLOW_STOP","FOLLOW_DETECT_STOP","ABORT","TRACK_STOP") || original in flightControls)cancelPendingVisualStart()
            M3WidgetController.sendCloudStatusQuery(forwarded,valid);return
        }
        val ticket=visualStarts.begin()
        fun currentRequest()=valid()&&ticket()
        val rid=original.split(',').getOrNull(1)?:return
        handler.post{
            if(!currentRequest())return@post
            try{
                val key=KeyTools.createKey(CameraKey.KeyCameraVideoStreamSource,ComponentIndexType.LEFT_OR_MAIN)
                KeyManager.getInstance().setValue(key,CameraVideoStreamSourceType.WIDE_CAMERA,object:CommonCallbacks.CompletionCallback{
                    override fun onSuccess(){handler.post{
                        if(!currentRequest()){if(valid())current.socket?.send("TRK,$rid,ERROR:camera_source_unconfirmed\n");return@post}
                        try{appContext.startActivity(Intent(appContext,VisualFollowActivity::class.java).putExtra("external_task",true).putExtra("task_speed",original.split(',').getOrNull(5)?.toDoubleOrNull()?:1.0).putExtra("task_limit",original.split(',').getOrNull(7)?.toDoubleOrNull()?:20.0).putExtra("task_navigation",original.split(',').getOrNull(9)?.toIntOrNull()?:0).putExtra("task_goal",original.split(',').getOrNull(10)?.toDoubleOrNull()?:.35).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))}catch(e:Exception){Log.w(TAG,"Tracking UI launch: ${e.javaClass.simpleName}")}
                        M3WidgetController.sendCloudStatusQuery(forwarded,::currentRequest)
                    }}
                    override fun onFailure(e:IDJIError){if(valid())current.socket?.send("TRK,$rid,ERROR:camera_source_unconfirmed\n")}
                })
            }catch(e:Exception){if(valid())current.socket?.send("TRK,$rid,ERROR:camera_source_unconfirmed\n")}
        }
    }

    private fun forwardStatus(line: String) {
        val current = link ?: return
        if (!current.ready || !M3WidgetController.isPayloadConnected()) return
        val outbound = when {
            line.startsWith(current.prefix + "ack-") -> {
                val fields = line.removePrefix(current.prefix + "ack-").split(',', limit = 3)
                if (fields.size < 2) return
                val result = if (fields[1] == "OK") "OK" else "REJECTED"
                "CF1_ACK,${fields[0]},$result"
            }
            line.startsWith(current.prefix) -> "TRK," + line.removePrefix(current.prefix)
            line == "HB" || line.startsWith("RTK,") || line.startsWith("FLT,") ||
                line.startsWith("POS,") || line.startsWith("RTKABS,") || line.startsWith("ALTMSL,") || line.startsWith("VIS,OK,STAT,") ||
                line.startsWith("MAP,OK,STAT,") || line.startsWith("TRK,VOICE_EVT,") || line.startsWith("TRK,BOX_EVT,") ||
                line.startsWith("TRK,TASK_EVT,") || line.startsWith("TRK,EVT,") || line.startsWith("TRK,FOLLOW_EVT,") || line.startsWith("VDET,") || line.startsWith("RFRAME,") -> line
            else -> return
        }
        current.socket?.send(outbound + "\n")
    }

    private fun retry(current: Link, cause: String) {
        handler.post {
            if (link === current) {
                disconnect()
                nextAttemptMs = SystemClock.elapsedRealtime() + retryMs
                retryMs = (retryMs * 2).coerceAtMost(60_000L)
                Log.w(TAG, "Public status relay disconnected: $cause")
            }
        }
    }

    private fun disconnect() {
        val current = link ?: return
        link = null
        current.socket?.cancel()
    }

    companion object {
        private val visualStarts=VisualTaskStartGate{SystemClock.elapsedRealtime()}
        fun cancelPendingVisualStart(){visualStarts.cancel()}
        private const val TAG = "M3CloudStatusRelay"
        private const val CONTROL_MAX_AGE_MS = 8_000L
        private const val CONTROL_FUTURE_MS = 3_000L
        private val relayCommand = Regex("RF1,([0-9]{13}),([a-f0-9]{32}),([A-Za-z0-9_-]{1,683})")
        private val flightControls = setOf(
            "TAKEOFF", "LANDING", "FLY_TO_TARGET", "MOVE_FORWARD", "MOVE_BACKWARD",
            "MOVE_LEFT", "MOVE_RIGHT", "GO_HOME", "GO_HOME_RTK"
        )
        private val gimbalControls = setOf("PITCH_UP", "PITCH_DOWN", "RECENTER")
        private val authorizedTrack = Regex(
            "TRK,[0-9]{1,9},(?:STAT|ABORT|TRACK_STOP|TRACK_RETURN|BOX_STOP|BOX_GO|BEGIN|CLEAR|CAPTURE|" +
                "FOLLOW_DETECT|FOLLOW_DETECT_STOP|FOLLOW_STOP|" +
                "(?:LOAD_SESSION|SAVE|DEL|GET|PUT|PTP|PTE|PUT_RTK|PTP_RTK|PTE_RTK|EXEC|EXEC_RTK|EXEC_V2|PHOTO_FLAG|BOX_START|BOX_START_V2|BOX_START_V3|TASK_START|TASK_SPEED|ROI_SET|VOICE_LATEST|" +
                "FOLLOW_RECON|FOLLOW_RECON_V2|FOLLOW_START),[ -~]+)"
        )
        private const val GIMBAL_MAX_AGE_MS = 12_000L
        private const val GIMBAL_FUTURE_MS = 3_000L
        private val gimbalPacket = Regex(
            "CG1,([0-9]{13}),([a-f0-9]{32}),(PITCH_UP|PITCH_DOWN|RECENTER),([a-f0-9]{64})"
        )
        private val gimbalKeyFormat = Regex("[a-f0-9]{64}")

        private fun decodeHex(value: String): ByteArray =
            ByteArray(value.length / 2) { index ->
                val start = index * 2
                value.substring(start, start + 2).toInt(16).toByte()
            }

        private val trackQuery = Regex(
            "TRK,[0-9]{1,9},(?:VOICE_LATEST,STATUS|HELLO|RTK|STAT|BOX_STAT|TRACK_CAPS|FOLLOW_STAT|FOLLOW_PING|LIST,[0-9]{1,8},(?:[1-9]|1[0-9]|20))"
        )

        fun configuredAircraft(context: Context): Int? = runCatching {
            val file = File(context.filesDir, "m3_cloud_relay.json")
            if (!file.isFile) return@runCatching null
            JSONObject(file.readText()).getInt("drone").takeIf { it in 1..4 }
        }.getOrNull()

        fun create(context: Context): M3CloudStatusRelay? {
            val file = File(context.filesDir, "m3_cloud_relay.json")
            if (!file.isFile) return null
            return try {
                val config = JSONObject(file.readText())
                val drone = config.getInt("drone")
                val token = config.getString("token")
                require(drone in 1..99 && token.matches(Regex("[0-9a-fA-F]{32}")))
                val deviceKey = config.getString("deviceKey")
                require(deviceKey.matches(gimbalKeyFormat))
                val url = HttpUrl.Builder().scheme("https").host(config.optString("host", "115.159.157.186"))
                    .addPathSegment("ws")
                    .addQueryParameter("port", "8770")
                    .addQueryParameter("role", "app")
                    .addQueryParameter("drone", drone.toString())
                    .addQueryParameter("token", token)
                    .build()
                val gimbalKey = config.optString("gimbalKey").takeIf(gimbalKeyFormat::matches)?.let(::decodeHex)
                val request = Request.Builder().url(url).header("X-M3-Device-Key", deviceKey).build()
                M3CloudStatusRelay(context, request, drone, gimbalKey)
            } catch (error: Exception) {
                Log.e(TAG, "Public status relay configuration failed: " + error.javaClass.simpleName)
                null
            }
        }
    }
}
