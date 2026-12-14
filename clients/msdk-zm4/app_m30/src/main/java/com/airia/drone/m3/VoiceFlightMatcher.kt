package com.airia.drone.m3

internal enum class VoiceFlightAction(val label: String, val completed: String) {
    PREPARE("准备", "停在起飞点上方约 1 m"),
    ASCEND("升高", "本机已升高 1 m，等待出发"),
    DEPART("出发", "已完成20米斜升及10米平飞并悬停")
}

internal data class VoiceFlightUtterance(
    val action: VoiceFlightAction,
    val target: VoiceCommandMatcher.Aircraft? = null,
    val corrected: Boolean = false
)

internal object VoiceFlightMatcher {
    private val prepare = listOf("各无人机准备", "全体无人机准备")
    private val depart = setOf("出发", "出发吧")
    private val aircraft = mapOf(
        '1' to VoiceCommandMatcher.Aircraft.ONE, '一' to VoiceCommandMatcher.Aircraft.ONE,
        '幺' to VoiceCommandMatcher.Aircraft.ONE, '2' to VoiceCommandMatcher.Aircraft.TWO,
        '二' to VoiceCommandMatcher.Aircraft.TWO, '两' to VoiceCommandMatcher.Aircraft.TWO,
        '3' to VoiceCommandMatcher.Aircraft.THREE, '三' to VoiceCommandMatcher.Aircraft.THREE
    )

    val hints: List<String> = (
        prepare + depart + listOf("准备", "出", "发") +
            aircraft.keys.flatMap { listOf(it.toString(), "${it}号机") }
        ).distinct()

    /**
     * 整句包含关键词即触发；一句只返回一个动作。
     * 同时命中时按 准备 → 1号机 → 2号机 → 3号机 → 出/发 的顺序选择。
     * 机号选择仍由页面按 target 与本机编号比较，广播口令的 target 为 null。
     */
    fun match(raw: String): VoiceFlightUtterance? {
        // 含返航音节时交给页面现有返航入口，不让机号或出发口令抢先。
        if (isReturnHome(raw)) return null
        val text = VoiceCommandMatcher.normalize(VoiceToneMatcher.literalText(raw))
        if ("准备" in text || "準備" in text || VoiceToneMatcher.contains(raw, "准备")) {
            return VoiceFlightUtterance(
                VoiceFlightAction.PREPARE, corrected = text !in prepare
            )
        }

        // Full ordinary commands such as 右移 must not become "1" because 移 is yi.
        // The existing literal 1/一/幺 rule keeps its original priority.
        val ordinary = VoiceCommandMatcher.matchForAircraft(raw, null, null)
        val allowNumberTone = ordinary !is VoiceCommandMatcher.Match.Execute &&
            ordinary !is VoiceCommandMatcher.Match.NeedConfirm
        for ((number, target) in aircraft) {
            if (number in text || (allowNumberTone && VoiceToneMatcher.containsNumber(raw, target.number))) {
                return VoiceFlightUtterance(
                    VoiceFlightAction.ASCEND, target,
                    corrected = text != "${number}号机"
                )
            }
        }
        if (text.any { it == '出' || it == '发' || it == '發' } || VoiceToneMatcher.contains(raw, "出", "发")) {
            return VoiceFlightUtterance(
                VoiceFlightAction.DEPART, corrected = text !in depart
            )
        }

        // 保留原来整句“准备”口令的近音纠错。
        if (prepare.any { text.length == it.length && soundsLike(text, it) }) {
            return VoiceFlightUtterance(VoiceFlightAction.PREPARE, corrected = true)
        }
        return null
    }

    fun isReturnHome(raw: String): Boolean {
        val normalized = VoiceCommandMatcher.normalize(raw)
        // Keep the distinct RTK return-home path in the ordinary command matcher.
        if ("rtk" in normalized || "精准" in normalized || "精準" in normalized) return false
        // 整句识别后，fan / hang 任意一个完整音节即可；复用已有去声调匹配。
        return VoiceToneMatcher.contains(raw, "返航", "回家", "飞回来", "fan", "hang")
    }

    private fun soundsLike(text: String, command: String): Boolean {
        val heard = VoiceCommandMatcher.toPinyinKey(text).split(' ')
        val expected = VoiceCommandMatcher.toPinyinKey(command).split(' ')
        if (heard.size != expected.size || heard.size != command.length) return false
        val different = heard.zip(expected).filter { (a, b) -> a != b }
        return different.size <= 1 && different.all { (a, b) -> fold(a) == fold(b) }
    }

    private fun fold(syllable: String): String {
        val initial = when {
            syllable.startsWith("zh") || syllable.startsWith("ch") ||
                syllable.startsWith("sh") -> syllable.removeRange(1, 2)
            syllable.startsWith("n") -> "l" + syllable.drop(1)
            else -> syllable
        }
        return if (initial.endsWith("ng")) initial.dropLast(1) else initial
    }
}
