package com.airia.drone.m3

/** Whole press-to-talk utterances only; route names always come from LIST. */
internal object RouteVoiceMatcher {
    data class Choice(val name: String? = null, val error: String? = null)
    private val flyChars = "飞飛非肥菲啡费費废廢肺沸匪翡绯緋斐吠"
    private fun words(raw: String) = VoiceToneMatcher.syllables(raw).map {
        if (it.length == 1 && it[0] in flyChars) "fei" else it
    }
    private fun number(word: String): Int? = when (word) {
        "1", "yi", "yao" -> 1
        "2", "er", "liang" -> 2
        "3", "san" -> 3
        else -> null
    }
    private fun numeric(word: String) = number(word) != null || word in listOf(
        "0", "4", "5", "6", "7", "8", "9", "ling", "si", "wu", "liu", "qi", "ba", "jiu", "shi")

    fun claims(raw: String): Boolean {
        if ("fei" !in words(raw)) return false
        // Preserve the pre-existing explicit takeoff/target commands. These
        // never use the standalone numbered ASCEND shortcut.
        val simple = VoiceCommandMatcher.normalize(raw)
            .replace(Regex("[123一二三两幺][号號](?:机|機)?"), "")
        return VoiceCommandMatcher.allKeywords.none { VoiceCommandMatcher.normalize(it) == simple }
    }

    fun aircraft(raw: String): Int? {
        val tokens = words(raw)
        val fly = tokens.indexOf("fei")
        if (fly < 0) return null
        val prefix = tokens.take(fly)
        val targets = ArrayList<Int>()
        for (index in prefix.indices) if (prefix[index] == "hao") {
            if (index == 0 || number(prefix[index-1]) == null ||
                (index >= 2 && numeric(prefix[index-2]))) return null
            targets += number(prefix[index-1])!!
        }
        if (targets.isNotEmpty()) return targets.distinct().singleOrNull()
        val numbers = prefix.filter(::numeric)
        return numbers.singleOrNull()?.let(::number)
    }

    fun choose(raw: String, names: List<String>, tokenize: (String) -> List<String> = ::words): Choice {
        val fly = words(raw).indexOf("fei")
        if (fly < 0) return Choice(error = "没有航线动作词")
        val flyChar = raw.indexOfFirst { it in flyChars }
        val suffix = if (flyChar >= 0) raw.substring(flyChar+1) else raw.split(Regex("(?i)fei[1-5]?"), limit=2).takeIf { it.size == 2 }?.last().orEmpty()
        val phrase = VoiceCommandMatcher.normalize(suffix)
        val unique = names.distinct().filter { it.isNotBlank() }
        val exact = unique.filter { val key=VoiceCommandMatcher.normalize(it); key.isNotEmpty() && phrase.contains(key) }
        fun longest(candidates: List<String>): List<String> = candidates.filter { small ->
            candidates.none { large -> large != small &&
                VoiceCommandMatcher.normalize(large).contains(VoiceCommandMatcher.normalize(small)) }
        }
        val literal = longest(exact)
        if (literal.size == 1) return Choice(name = literal.single())
        if (literal.size > 1) return Choice(error = "听到多条航线：${literal.joinToString()}，请只说一条")
        val heard = tokenize(raw).drop(fly+1)
        val fuzzy = unique.filter { name ->
            val expected = tokenize(name)
            expected.isNotEmpty() && heard.size >= expected.size &&
                (0..heard.size-expected.size).any { start -> expected.indices.all { heard[start+it] == expected[it] } }
        }
        return when (fuzzy.size) {
            1 -> Choice(name = fuzzy.single())
            0 -> Choice(error = "没有匹配到已保存航线，请说机号＋飞＋完整航线名")
            else -> Choice(error = "航线名称同音或不明确：${fuzzy.joinToString()}，请换一个清楚的名称")
        }
    }
}
