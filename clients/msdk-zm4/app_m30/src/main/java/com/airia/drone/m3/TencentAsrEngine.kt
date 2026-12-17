package com.airia.drone.m3

import android.content.Context
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * 腾讯云实时语音识别引擎(在线)。
 *
 * 与网页端同一套签名服务: GET https://<服务器>/api/asr/sign 返回已签名的
 * wss 地址(SecretKey 只存服务器, 不下发设备)。每句话新建一条 wss 连接,
 * 整句 PCM 按 40ms 分片发送, 发完送 {"type":"end"}, 等 final=1 的结果。
 *
 * 识别文本交给引擎无关的 [VoiceCommandMatcher], 与离线引擎共用口令匹配。
 * 需要遥控器有外网; 无网时 loadModel 失败, 可切回离线引擎。
 */
class TencentAsrEngine(private val context: Context) : AsrEngine {

    override val engineName = "腾讯ASR"
    override val modelPath: String? = SIGN_BASE
    override val modelDesc = "腾讯云实时识别(在线, 16k_zh)"

    private val trustAll = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }
    private val sslContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(trustAll), SecureRandom())
    }
    private val http = OkHttpClient.Builder()
        .sslSocketFactory(sslContext.socketFactory, trustAll)
        .hostnameVerifier { _, _ -> true }   // 服务器为自签证书(与网页同一台)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile private var ready = false
    @Volatile private var recognizing = false

    override fun isModelReady() = ready

    /** 在线引擎无本地模型: 探一次签名服务确认网络与配置可用。 */
    override fun loadModel(grammarWords: List<String>?): Boolean {
        return try {
            fetchSignUrl() != null
        } catch (e: Throwable) {
            Log.w(TAG, "tencent sign probe failed: ${e.message}")
            false
        }.also { ready = it }
    }

    private fun fetchSignUrl(): String? {
        // 与网页端同一套热词(箱子/跟踪/侦察等), 由签名服务转给腾讯云; 仅提升识别率, 不改变匹配路径
        val hotwords = java.net.URLEncoder.encode(
            "准备|10,上升|10,抬升|10,出发|10,查询|10,状态|10,前队形|10,竖队形|10,回原点|10,停止|10,中止|10," +
                "一号机|10,二号机|10,三号机|10,前后编队|10,上下编队|10,箱子|10,拍箱子|10,找箱子|10," +
                "跟踪|10,追踪|10,跟随|10,跟踪人|10,侦察|10,停止跟踪|10", "UTF-8")
        val req = Request.Builder()
            .url("$SIGN_BASE/api/asr/sign?engine_model_type=16k_zh&voice_format=1&needvad=1&filter_punc=1&hotword_list=$hotwords")
            .get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val url = JSONObject(body).optString("ws_url", "")
            return if (url.startsWith("wss://")) url else null
        }
    }

    private val holdRecognizing = java.util.concurrent.atomic.AtomicBoolean(false)
    private var holdThread: Thread? = null

    /** 按住说话: 录整句, 松手(stop)后送腾讯, 结果经 cb.onResult 回调。 */
    override fun start(grammarWords: List<String>, cb: AsrEngine.Callback) {
        if (!holdRecognizing.compareAndSet(false, true)) {
            cb.onError("正在识别中, 请勿重复触发")
            return
        }
        recognizing = true
        holdThread = Thread {
            var recorder: android.media.AudioRecord? = null
            val pcm = ArrayList<Short>()
            try {
                val minBuf = android.media.AudioRecord.getMinBufferSize(
                    16000, android.media.AudioFormat.CHANNEL_IN_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT)
                recorder = android.media.AudioRecord(
                    android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000, android.media.AudioFormat.CHANNEL_IN_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT, minBuf * 4)
                if (recorder.state != android.media.AudioRecord.STATE_INITIALIZED)
                    throw IllegalStateException("麦克风初始化失败")
                recorder.startRecording()
                val buf = ShortArray(320)
                while (holdRecognizing.get()) {
                    val n = recorder.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    var peak = 0
                    for (i in 0 until n) {
                        val a = if (buf[i] < 0) -buf[i].toInt() else buf[i].toInt()
                        if (a > peak) peak = a
                        pcm.add(buf[i])
                    }
                    cb.onLevel((peak / 32768f).coerceIn(0f, 1f))
                }
                val arr = ShortArray(pcm.size) { pcm[it] }
                val text = decodeUtterance(arr, grammarWords)
                cb.onResult(text)
            } catch (e: Throwable) {
                cb.onError(e.message ?: "腾讯识别失败")
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                recognizing = false
            }
        }.apply { isDaemon = true; name = "tencent-hold-record"; start() }
    }

    override fun decodeUtterance(pcm: ShortArray, grammarWords: List<String>): String {
        if (pcm.isEmpty()) return ""
        recognizing = true
        try {
            val url = fetchSignUrl() ?: throw IllegalStateException("签名服务不可用(检查外网)")
            val latch = CountDownLatch(1)
            val sb = StringBuilder()
            var error: String? = null
            val ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    Thread {
                        try {
                            val bytes = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                            for (s in pcm) bytes.putShort(s)
                            val data = bytes.array()
                            val chunk = 1280  // 40ms @16k 16bit
                            var off = 0
                            while (off < data.size) {
                                val n = minOf(chunk, data.size - off)
                                if (!webSocket.send(data.toByteString(off, n))) break
                                off += n
                                Thread.sleep(20)
                            }
                            webSocket.send("{\"type\":\"end\"}")
                        } catch (e: Throwable) {
                            error = e.message
                            latch.countDown()
                        }
                    }.apply { isDaemon = true; name = "tencent-asr-send"; start() }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    Log.i(TAG, "asr raw: ${text.take(300)}")
                    try {
                        val j = JSONObject(text)
                        if (j.optInt("code", -1) != 0) {
                            error = j.optString("message", "asr error")
                            latch.countDown()
                            webSocket.close(1000, null)
                            return
                        }
                        // 与网页同口径: slice_type 0=开始(无文本) 1=中间(实时) 2=稳态(取文本)。
                        // final=1 只是流结束标记, 不带文本, 不能等它。
                        if (j.optInt("final", 0) == 1) {
                            latch.countDown()
                            webSocket.close(1000, null)
                            return
                        }
                        val r = j.optJSONObject("result") ?: return
                        val slice = r.optString("voice_text_str", "")
                        when (r.optInt("slice_type", -1)) {
                            2 -> {
                                if (slice.isNotEmpty()) sb.append(slice)
                                latch.countDown()
                                webSocket.close(1000, null)
                            }
                            1 -> { /* 中间结果, 等稳态 */ }
                        }
                    } catch (e: Throwable) {
                        error = e.message
                        latch.countDown()
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    error = t.message
                    latch.countDown()
                }
            })
            val ok = latch.await(15, TimeUnit.SECONDS)
            ws.cancel()
            if (!ok) throw IllegalStateException("识别超时")
            error?.let { throw IllegalStateException(it) }
            return sb.toString().trim()
        } finally {
            recognizing = false
        }
    }

    override fun stop() {
        holdRecognizing.set(false)
    }
    override fun isRecognizing() = recognizing
    override fun release() {
        ready = false
        holdRecognizing.set(false)
        holdThread = null
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }

    companion object {
        private const val TAG = "TencentAsrEngine"
        /** 签名服务与网页同一台服务器(自签证书, 已 trust-all)。 */
        private const val SIGN_BASE = "https://115.159.157.186"
    }
}
