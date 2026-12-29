package com.airia.drone.m3

/** Independent from command ACKs and TRK. A snapshot is usable only after END/count validation. */
internal class M3NetworkProtocol(val requestId: String) {
    data class Nic(val name: String, val up: Boolean, val running: Boolean,
                   val mtu: Int, val mac: String, val gateway: String,
                   val addresses: MutableList<String> = mutableListOf())
    private var expected: Int? = null
    private var rows = 0
    private val interfaces = linkedMapOf<String, Nic>()
    var completed = false; private set
    fun accept(line: String): String? {
        val f = line.trimEnd('\r', '\n').split(',')
        if (f.size < 3 || f[0] != "NET" || f[1] != requestId || completed) return null
        require(line.length <= 1024) { "网络响应过长" }
        when (f[2]) {
            "ERROR" -> throw IllegalArgumentException("载荷拒绝查询：${f.getOrNull(3) ?: "unknown"}")
            "BEGIN" -> {
                require(f.size == 5 && f[3] == "1" && expected == null) { "网络协议版本不匹配" }
                expected = f[4].toInt().also { require(it in 0..64) }
            }
            "IFACE" -> {
                require(expected != null && f.size == 9 && interfaces.size < expected!!)
                val name = decode(f[3]); require(name.isNotEmpty() && !interfaces.containsKey(name))
                require(f[4] in listOf("0", "1") && f[5] in listOf("0", "1"))
                interfaces[name] = Nic(name, f[4] == "1", f[5] == "1", f[6].toInt().also { require(it >= 0) },
                    decode(f[7]), decode(f[8]))
                rows++
            }
            "ADDR" -> {
                require(expected != null && f.size == 8 && rows < 320)
                val nic = interfaces[decode(f[3])] ?: error("网卡地址先于网卡信息")
                require(f[4] == "4" || f[4] == "6")
                val prefix = f[6].toInt(); require(prefix in 0..if (f[4] == "4") 32 else 128)
                val address = "IPv${f[4]}  ${decode(f[5])}/$prefix"
                nic.addresses.add(address + if (f[7].isEmpty()) "" else "  广播 ${decode(f[7])}")
                rows++
            }
            "END" -> {
                require(f.size == 4 && expected != null && interfaces.size == expected && f[3].toInt() == rows) {
                    "网络信息不完整，请刷新"
                }
                completed = true
                return if (interfaces.isEmpty()) "载荷没有可用网卡。" else interfaces.values.joinToString("\n\n") { nic ->
                    buildString {
                        append("${nic.name}  ${if (nic.up) "UP" else "DOWN"} / ${if (nic.running) "链路已连接" else "链路未连接"}\n")
                        if (nic.addresses.isEmpty()) append("未分配 IP\n") else append(nic.addresses.joinToString("\n") + "\n")
                        append("MAC  ${nic.mac.ifEmpty { "—" }}   MTU ${nic.mtu}")
                        if (nic.gateway.isNotEmpty()) append("\n默认网关  ${nic.gateway}")
                    }
                }
            }
            else -> error("未知网络响应")
        }
        return null
    }
    private fun decode(value: String): String {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            if (value[i] == '%') {
                require(i + 2 < value.length)
                out.write(value.substring(i + 1, i + 3).toInt(16)); i += 3
            } else { require(value[i].code in 32..126); out.write(value[i].code); i++ }
        }
        return out.toByteArray().toString(Charsets.UTF_8).map { if (it.isISOControl()) '?' else it }.joinToString("")
    }
}
