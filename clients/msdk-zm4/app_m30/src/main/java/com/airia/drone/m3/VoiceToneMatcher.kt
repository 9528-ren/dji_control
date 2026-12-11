package com.airia.drone.m3

import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/** Tone-insensitive TEXT matching after full-utterance ASR, never an acoustic KWS model. */
internal object VoiceToneMatcher {
    private val cache = ConcurrentHashMap<Char, String>()
    fun literalText(raw: String): String = Regex(
        "(yi|yao|er|liang|san|zhun|bei|chu|fa|fan|hang|hao|ji|qian|hou|shang|xia|yuan|dian|ting|zhi)[1-5](?![a-z0-9])",
        RegexOption.IGNORE_CASE
    ).replace(raw) { it.value.dropLast(1) }
    // Core words also work when Android ICU is unavailable. Different tones share a key.
    private val fallback: Map<Char, String> = buildMap {
        fun add(key: String, chars: String) { for (ch in chars) put(ch, key) }
        add("yi", "一衣医醫依宜仪儀姨移夷疑以已椅蚁蟻亿億义義意易亦益翼艺藝")
        add("yao", "幺妖腰邀摇搖遥遙姚尧堯咬窈要药藥耀")
        add("er", "二贰貳儿兒而尔爾耳饵餌洱")
        add("liang", "两兩俩倆凉涼良梁粮糧量亮辆輛晾谅諒")
        add("san", "三叁參伞傘散糁馓")
        add("zhun", "准準谆諄")
        add("bei", "备備背贝貝杯悲北倍被辈輩")
        add("chu", "出初除厨廚雏雛楚础礎储儲处處触觸")
        add("fa", "发發髮乏罚罰伐筏法砝")
        add("fan", "返帆翻番凡烦煩繁樊反饭飯范範贩販泛")
        add("hang", "航杭夯沆")
        add("hao", "号號好浩豪毫郝耗")
        add("ji", "机機鸡雞基几幾级級及即己纪紀记記计計技季际際")
        add("qian", "前千牵牽签簽钱錢潜潛浅淺遣欠倩歉")
        add("hou", "后後侯喉猴吼厚候")
        add("shang", "上商伤傷赏賞尚")
        add("xia", "下虾蝦霞峡峽侠俠夏厦廈吓嚇")
        add("yuan", "原元圆圓园園源缘緣远遠院愿願怨")
        add("dian", "点點典碘电電店甸垫墊颠顛")
        add("ting", "停听聽厅廳亭庭挺艇")
        add("zhi", "止只指纸紙之知支直值执執志至治制智置致")
        // Unsupported numbered addresses must be rejected as such, rather
        // than accidentally becoming an unaddressed broadcast formation.
        add("ling", "零〇")
        add("si", "四肆")
        add("wu", "五伍")
        add("liu", "六陆陸")
        add("qi", "七柒")
        add("ba", "八捌")
        add("jiu", "九玖")
        add("shi", "十拾")
    }

    private fun latin(raw: String): String = Normalizer.normalize(
        raw.lowercase().replace('ü','v').replace('ǖ','v').replace('ǘ','v')
            .replace('ǚ','v').replace('ǜ','v'), Normalizer.Form.NFD
    ).replace(Regex("\\p{M}+"), "").removeSuffix("1").removeSuffix("2")
        .removeSuffix("3").removeSuffix("4").removeSuffix("5")

    private fun tokens(raw: String): List<String> {
        val text = raw.map { if (it in '\uFF01'..'\uFF5E') (it.code-0xFEE0).toChar() else it }.joinToString("")
        val out = ArrayList<String>()
        var i=0
        while (i<text.length) {
            val ch=text[i]
            when {
                ch.code in 0x4E00..0x9FFF -> {
                    out.add(fallback[ch] ?: cache.getOrPut(ch) { VoiceCommandMatcher.toPinyinKey(ch.toString()) })
                    i++
                }
                ch.isLetter() || Character.getType(ch)==Character.NON_SPACING_MARK.toInt() -> {
                    val begin=i++
                    while (i<text.length && (text[i].code !in 0x4E00..0x9FFF) &&
                        (text[i].isLetter() || Character.getType(text[i])==Character.NON_SPACING_MARK.toInt())) i++
                    if (i<text.length && text[i] in '1'..'5' && (i+1==text.length ||
                        text[i+1].code in 0x4E00..0x9FFF || !text[i+1].isLetterOrDigit())) i++
                    out.add(latin(text.substring(begin,i)))
                }
                ch.isDigit() -> { out.add(ch.toString()); i++ }
                else -> { i++ }
            }
        }
        return out
    }

    internal fun syllables(raw: String): List<String> = tokens(raw)

    fun same(a: String, b: String): Boolean {
        val left=tokens(a)
        return left.isNotEmpty() && left==tokens(b)
    }

    fun contains(raw: String, vararg aliases: String): Boolean {
        val heard=tokens(raw)
        return aliases.any { alias ->
            val expected=tokens(alias)
            expected.isNotEmpty() && heard.size>=expected.size &&
                (0..heard.size-expected.size).any { start ->
                    expected.indices.all { heard[start+it]==expected[it] }
                }
        }
    }

    fun containsNumber(raw: String, number: Int): Boolean = tokens(raw).any {
        when(number) {
            1 -> it=="1" || it=="yi" || it=="yao"
            2 -> it=="2" || it=="er" || it=="liang"
            3 -> it=="3" || it=="san"
            else -> false
        }
    }
}
