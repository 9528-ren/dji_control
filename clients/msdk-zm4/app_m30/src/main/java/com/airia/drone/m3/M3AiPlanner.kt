package com.airia.drone.m3

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.TrustManagerFactory

internal enum class M3AiStep(val label: String) {
    PREPARE("准备（载荷预设）"),
    ASCEND("上升（载荷预设高度）"),
    DEPART("出发（载荷预设目的地）"),
    FORM_FRONT("切换前后队形"),
    FORM_VERTICAL("切换上下队形"),
    FORM_ORIGIN("编队回原点"),
    RECENTER("云台回中"),
    PITCH_UP("云台上仰"),
    PITCH_DOWN("云台下俯"),
    STATUS("查询语音飞行状态")
}

internal class M3AiPlanner(
    private val activity: Activity,
    private val armDictation: () -> Boolean,
    private val target: () -> String,
    private val submit: (M3AiStep, (Boolean, String) -> Unit) -> Boolean,
) {
    private val settings = activity.getSharedPreferences("m3_ai_planner", Context.MODE_PRIVATE)
    private var token = ""
    private val provisionedAccess by lazy {
        runCatching { File(activity.filesDir, "m3_ai_access").readText(Charsets.US_ASCII).trim() }
            .getOrDefault("")
            .takeIf { it.length in 24..256 && it.all { ch -> ch in '!'..'~' } }
            .orEmpty()
    }
    private var endpoint = settings.getString("endpoint", "https://$SERVER_HOST") ?: "https://$SERVER_HOST"

    fun show(initialText: String = "") {
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (20 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding / 2, padding, 0)
        }
        val targetAtOpen = target()
        val phrase = EditText(activity).apply {
            hint = "先准备，再按预设上升，最后查询状态"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 6
            filters = arrayOf(InputFilter.LengthFilter(2000))
            setText(initialText)
        }
        val address = EditText(activity).apply {
            hint = "规划服务 HTTPS 地址"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(if (provisionedAccess.isNotEmpty()) "https://$SERVER_HOST" else endpoint)
        }
        val secret = EditText(activity).apply {
            hint = "大模型访问令牌"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(256))
            setText(token)
        }
        val status = TextView(activity)
        val generate = Button(activity).apply { text = "生成计划" }
        val next = Button(activity).apply { text = "确认下一步" }
        content.addView(phrase)
        if (provisionedAccess.isEmpty()) {
            content.addView(address)
            content.addView(secret)
        }
        listOf(generate, status, next).forEach { content.addView(it) }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("AI 任务规划 · $targetAtOpen")
            .setView(ScrollView(activity).apply { addView(content) })
            .setNegativeButton("关闭", null)
            .setNeutralButton("语音录入", null)
            .create()

        var steps = emptyList<M3AiStep>()
        var index = 0
        var generatedFrom = ""
        var confirming = false
        var waiting = false
        var blocked = false
        fun inputs() = listOf(phrase, address, secret).joinToString("\n") { it.text.toString() }
        fun render(message: String) {
            status.text = buildString {
                append(message)
                steps.forEachIndexed { position, step ->
                    append("\n${position + 1}. ${step.label}")
                    if (position < index) append("（已确认）")
                }
            }
            next.isEnabled = !confirming && !waiting && !blocked && index < steps.size
        }
        render("生成计划后逐步确认。飞行动作使用载荷预设。")

        generate.setOnClickListener {
            val text = phrase.text.toString().trim()
            val server = address.text.toString().trim()
            val access = secret.text.toString().trim()
            if (text.isEmpty()) {
                render("请输入任务口令。")
                return@setOnClickListener
            }
            generatedFrom = inputs()
            steps = emptyList()
            index = 0
            blocked = false
            generate.isEnabled = false
            render("正在生成计划…")
            Thread({
                val result = runCatching { requestPlan(server, access, text) }
                activity.runOnUiThread {
                    if (!dialog.isShowing || activity.isDestroyed) return@runOnUiThread
                    generate.isEnabled = true
                    if (generatedFrom != inputs()) {
                        render("口令或服务信息已更改，请重新生成。")
                        return@runOnUiThread
                    }
                    result.fold(onSuccess = { (plan, note) ->
                        endpoint = server
                        token = access
                        settings.edit().putString("endpoint", endpoint).apply()
                        steps = plan
                        render(note.ifEmpty { "核对步骤后逐项确认，留意载荷回执。" })
                    }, onFailure = {
                        render(when (it) {
                            is SSLHandshakeException -> "无法验证服务端证书，请检查 HTTPS 配置。"
                            is java.net.SocketTimeoutException -> "模型请求超时，请重试。"
                            is PlanRequestException -> it.message.orEmpty()
                            else -> "无法获取计划，请检查服务地址和网络。"
                        })
                    })
                }
            }, "m3-ai-planner").apply { isDaemon = true; start() }
        }

        next.setOnClickListener {
            if (generatedFrom != inputs() || target() != targetAtOpen) {
                steps = emptyList()
                render("口令、服务或本机目标已更改，请重新打开规划。")
                return@setOnClickListener
            }
            val step = steps.getOrNull(index) ?: return@setOnClickListener
            confirming = true
            next.isEnabled = false
            AlertDialog.Builder(activity)
                .setTitle("确认第 ${index + 1} 步")
                .setMessage("$targetAtOpen · ${step.label}\n请核对现场条件和上一步回执。")
                .setNegativeButton("取消", null)
                .setPositiveButton("提交") { _, _ ->
                    if (!dialog.isShowing || generatedFrom != inputs() || target() != targetAtOpen) {
                        steps = emptyList()
                        render("口令、服务或本机目标已更改，请重新打开规划。")
                    } else {
                        waiting = true
                        generate.isEnabled = false
                        render("本步已提交，等待载荷回执。")
                        val accepted = submit(step) { success, message ->
                            if (dialog.isShowing) {
                                waiting = false
                                generate.isEnabled = true
                                if (success) index++ else blocked = true
                                render(message)
                            }
                        }
                        if (!accepted) {
                            waiting = false
                            generate.isEnabled = true
                            render("本步未提交，请核对本机编号和载荷连接。")
                        }
                    }
                }
                .setOnDismissListener {
                    confirming = false
                    next.isEnabled = !waiting && !blocked && index < steps.size
                }
                .show()
        }

        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            if (armDictation()) {
                token = secret.text.toString().trim()
                endpoint = address.text.toString().trim()
                dialog.dismiss()
            }
        }
    }

    private fun requestPlan(server: String, access: String, phrase: String): Pair<List<M3AiStep>, String> {
        val base = try { URI(server) } catch (_: Exception) {
            throw PlanRequestException("请输入合法的 HTTPS 服务地址。")
        }
        if (base.scheme != "https" || base.host == null || base.rawUserInfo != null ||
            base.query != null || base.fragment != null || base.path.trim('/').isNotEmpty()) {
            throw PlanRequestException("请输入 HTTPS 服务根地址。")
        }
        val connection = base.resolve("/api/ai/plan").toURL().openConnection() as HttpsURLConnection
        try {
            if (base.host == SERVER_HOST) connection.sslSocketFactory = cloudTrust.socketFactory
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 7000
            connection.readTimeout = 45000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            val supplied = if (base.host == SERVER_HOST && (base.port == -1 || base.port == 443) && access.isEmpty()) provisionedAccess else access
            if (supplied.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $supplied")
            // Reuse the shared action vocabulary and validate each step against the App enum.
            val body = JSONObject().put("text", phrase).put("surface", "web")
                .toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            val stream = if (code == 200) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val chars = CharArray(8193)
                var size = 0
                while (size < chars.size) {
                    val read = reader.read(chars, size, chars.size - size)
                    if (read < 0) break
                    size += read
                }
                if (size == chars.size) throw PlanRequestException("服务响应过长。")
                runCatching { JSONObject(String(chars, 0, size)) }.getOrNull()
            }
            if (code != 200) {
                throw PlanRequestException(response?.optString("detail").orEmpty()
                    .ifEmpty { "规划接口不可用（HTTP $code）。" })
            }
            val steps = response?.optJSONArray("steps")
                ?: throw PlanRequestException("服务返回的计划格式无效。")
            val note = response.opt("note") as? String
                ?: throw PlanRequestException("服务返回的计划格式无效。")
            if (steps.length() > 6) throw PlanRequestException("服务返回的步骤过多。")
            val plan = List(steps.length()) { index ->
                val action = steps.optString(index)
                if (action.startsWith("CH_")) {
                    throw PlanRequestException("航迹编排请在网页的任务编排面板中确认。")
                }
                M3AiStep.values().firstOrNull { it.name == action }
                    ?: throw PlanRequestException("服务返回了本机不支持的计划步骤。")
            }
            if (note.isNotBlank()) return emptyList<M3AiStep>() to note
            return plan to if (plan.isEmpty()) "没有可提交的阶段。" else ""
        } finally {
            connection.disconnect()
        }
    }

    private val cloudTrust by lazy {
        val cert = activity.assets.open("m3-ai-server.cer").use {
            CertificateFactory.getInstance("X.509").generateCertificate(it)
        }
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("m3-ai-server", cert)
        }
        val manager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        manager.init(store)
        SSLContext.getInstance("TLS").apply { init(null, manager.trustManagers, null) }
    }

    private class PlanRequestException(message: String) : Exception(message)

    companion object {
        private const val SERVER_HOST = "115.159.157.186"
    }
}
