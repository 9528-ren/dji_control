package com.airia.drone.m3

internal enum class VoiceFlightAction(
    val label: String, val completed: String,
    val completedStage: String = "COMPLETE", val isFormation: Boolean = false
) {
    PREPARE("准备", "准备完成，停在起飞点上方约1米", "PREPARED"),
    ASCEND("升高", "本机已升高1米，等待出发", "READY"),
    DEPART("出发", "已完成斜升和向前平飞10米并悬停"),
    FORM_FRONT("前后", "前后变阵分段到位", isFormation = true),
    FORM_VERTICAL("上下", "上下变阵分段到位", isFormation = true),
    FORM_ORIGIN("原点", "已回到本轮出发完成后的原点", isFormation = true),
    STOP("停止", "旧动作已撤销，飞控已受理原地悬停请求", "HELD")
}

internal data class VoiceFlightUtterance(
    val action: VoiceFlightAction,
    val target: VoiceCommandMatcher.Aircraft? = null,
    val corrected: Boolean = false
)

internal data class VoiceFlightParse(
    val script: VoiceFlightUtterance? = null,
    val returnHome: Boolean = false,
    val target: VoiceCommandMatcher.Aircraft? = null,
    val rejection: String? = null
)

/** One full-utterance parser for BOTH recording modes. No streaming numeric KWS. */
internal object VoiceFlightMatcher {
    private val commands = listOf(
        "准备" to VoiceFlightAction.PREPARE,
        "出发" to VoiceFlightAction.DEPART,
        "前后" to VoiceFlightAction.FORM_FRONT,
        "上下" to VoiceFlightAction.FORM_VERTICAL,
        "原点" to VoiceFlightAction.FORM_ORIGIN
    )
    val hints: List<String> = (commands.map { it.first } + listOf(
        "各无人机准备", "前后1字型编队", "上下一字型编队", "回到原点", "停止", "返航"
    ) + VoiceCommandMatcher.Aircraft.values().flatMap { it.prefixes }).distinct()

    private fun aircraft(s: String) = when (s) {
        "1", "yi", "yao" -> VoiceCommandMatcher.Aircraft.ONE
        "2", "er", "liang" -> VoiceCommandMatcher.Aircraft.TWO
        "3", "san" -> VoiceCommandMatcher.Aircraft.THREE
        else -> null
    }
    private val numberTokens = setOf("0","1","2","3","4","5","6","7","8","9",
        "ling","yi","yao","er","liang","san","si","wu","liu","qi","ba","jiu","shi")

    fun parse(raw: String): VoiceFlightParse {
        val words = VoiceToneMatcher.syllables(raw)
        val addressed = linkedSetOf<VoiceCommandMatcher.Aircraft>()
        val consumed = hashSetOf<Int>()
        var invalidAddress = false
        for (i in 0 until (words.size - 1).coerceAtLeast(0)) {
            if (words[i+1] != "hao" || words[i] !in numberTokens) continue
            val target = aircraft(words[i])
            if (target == null || (i > 0 && words[i-1] in numberTokens)) invalidAddress = true
            else addressed += target
            consumed += i; consumed += i+1
            if (words.getOrNull(i+2) == "ji") consumed += i+2
        }
        val target = addressed.singleOrNull()
        // Invalid/multiple addresses must not suppress an emergency STOP.
        if (VoiceToneMatcher.contains(raw, "停止")) {
            return VoiceFlightParse(script = VoiceFlightUtterance(
                VoiceFlightAction.STOP, if (invalidAddress || addressed.size > 1) null else target
            ))
        }
        if (invalidAddress || addressed.size > 1)
            return VoiceFlightParse(rejection = "一句只呼叫一个有效机号；本句未执行")
        if (VoiceToneMatcher.contains(raw, "不要", "取消", "不执行", "别执行"))
            return VoiceFlightParse(rejection = "已取消，本句未执行")

        val hits = commands.filter { VoiceToneMatcher.contains(raw, it.first) }
        val text = VoiceCommandMatcher.normalize(VoiceToneMatcher.literalText(raw))
        val rtkReturn = "rtk" in text || "精准" in text || "精準" in text
        val fullReturn = VoiceToneMatcher.contains(raw, "返航", "回家", "飞回来")
        if (hits.size > 1 || (hits.isNotEmpty() && fullReturn))
            return VoiceFlightParse(rejection = "同句包含多个动作；请分开说，本句未执行")
        if (hits.size == 1) {
            // Complete words precede the old fan/hang fallback. In particular
            // 返回原点 means FORM_ORIGIN, never GO_HOME.
            return VoiceFlightParse(script = VoiceFlightUtterance(hits.single().second, target))
        }
        if (!rtkReturn && (fullReturn || VoiceToneMatcher.contains(raw, "fan", "hang")))
            return VoiceFlightParse(returnHome = true, target = target)

        // Preserve complete addressed commands: 1号降落 is not an ascent.
        val ordinary = VoiceCommandMatcher.matchForAircraft(raw, target, null)
        if (ordinary is VoiceCommandMatcher.Match.Execute ||
            ordinary is VoiceCommandMatcher.Match.NeedConfirm) return VoiceFlightParse()
        if (target != null) {
            val remaining = words.filterIndexed { index, _ -> index !in consumed }
            val polite = listOf("", "请", "现在", "请执行", "呼叫")
            if (polite.any { VoiceToneMatcher.syllables(it) == remaining })
                return VoiceFlightParse(script = VoiceFlightUtterance(VoiceFlightAction.ASCEND, target))
        }
        return VoiceFlightParse()
    }

    fun match(raw: String): VoiceFlightUtterance? = parse(raw).script
    fun isReturnHome(raw: String): Boolean = parse(raw).returnHome
}
