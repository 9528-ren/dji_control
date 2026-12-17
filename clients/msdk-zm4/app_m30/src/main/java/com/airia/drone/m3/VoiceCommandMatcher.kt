package com.airia.drone.m3

import android.util.Log
import com.airia.drone.m3.M3WidgetController.WidgetAction

/**
 * 语音文本 → 飞行指令 匹配器
 *
 * ==== 设计要点 ====
 *
 * 1. 归一化: 去除空白/标点/全角半角差异, 统一小写。ASR 输出常带标点与空格
 *    (如 "起飞。" / "起 飞"), 不归一化会大量漏匹配。
 *
 * 2. 最长别名优先: "RTK返航" 必须优先于 "返航" 匹配, 否则说 RTK返航 会执行成普通返航
 *    —— 这两个动作行为差别很大, 误匹配有实际后果。故先按别名长度降序排序再匹配。
 *
 * 3. 二次确认(当前仅对"飞往目标"生效): 起飞/降落/返航/RTK返航 按使用者要求已改为
 *    **喊出即执行**, 不再回问确认(见下方 highRisk 集合)。仅 FLY_TO_TARGET 仍保留
 *    "识别到后先回问一次, 用户说确认才执行"的保护, 因其目的地是 cfg 里写死的固定
 *    坐标、与当前场景无关, 误触发后果最难预料。
 *    自带确认词的写法("确认飞往目标")对受保护指令仍直接执行, 避免反复询问。
 *
 * 4. 多机模式先匹配机号，再匹配完整动作词。匹配本机或全体的指令继续走原有动作入口。
 *
 * ==== 拼音模糊匹配(方案A, 新增) ====
 *
 * 实测问题: 遥控器 Vosk 大模型把"上仰"听成"上扬"、"平台 上扬"(应为"云台 上仰")。
 * 关键观察是**声学层面是准的**(confidence 121.08, 音全对), 错在**选字**——
 * 中文同音字太多, 语言模型倾向选常用字("扬"比"仰"常用)。
 *
 * 既然音准, 那就绕开字面: 把识别文本和词表都转成拼音, 去声调后比较。
 * 这样"上扬"(shang yang) 与"上仰"(shang yang) 拼音完全相同 → 命中。
 *
 * 拼音来源双保险:
 *   - 首选 android.icu.text.Transliterator("Han-Latin"): Android 7.0(API24)+ 系统自带,
 *     覆盖全部汉字, 无需任何第三方库或拼音表。本 App minSdk=24, 遥控器为 API 30, 可用。
 *   - 兜底 内置小字表: 万一 ICU 不可用(getInstance 返回 null)或某字转换失败,
 *     用词表实际用到的几十个汉字的手写字表补上, 保证语音功能不因环境问题整体失效。
 *
 * 匹配分级(从严到宽, 命中即返回, 并在日志中记录命中级别):
 *   L1 字面完全包含  —— 最可靠, 原逻辑
 *   L2 拼音完全相同  —— 治同音字错(上扬→上仰), 覆盖绝大多数实测错误
 *   L3 拼音编辑距离1 —— 治轻微误听(少一个字/一个音近字), 仅对≥2字别名启用,
 *                      单字别名禁用(否则"上"会误命中"下"之外的各种单字指令)
 */
object VoiceCommandMatcher {

    private const val TAG = "VoiceCmdMatcher"

    enum class Aircraft(val number: Int, val prefixes: List<String>) {
        ONE(1, listOf("1号", "一号", "幺号", "1号机", "一号机", "幺号机")),
        TWO(2, listOf("2号", "二号", "两号", "2号机", "二号机", "两号机")),
        THREE(3, listOf("3号", "三号", "3号机", "三号机"));

        val label: String get() = prefixes.first()
    }

    private val aircraftPrefixes = Aircraft.values().flatMap { aircraft ->
        aircraft.prefixes.map { it to aircraft }
    }.sortedByDescending { it.first.length }
    private val numberedAircraft = Regex("[0-9零〇一二三四五六七八九十两]+[号號]")

    /** 词表: 每个动作对应多个口语别名。grammar 约束模式下这些词就是候选集 */
    private val table: List<Pair<WidgetAction, List<String>>> = listOf(
        WidgetAction.TAKEOFF       to listOf("起飞", "升空", "起飞吧", "takeoff"),
        WidgetAction.LANDING       to listOf("降落", "落地", "下降着陆", "landing"),
        WidgetAction.PITCH_UP      to listOf("上仰", "云台上仰", "抬头", "镜头上仰"),
        WidgetAction.PITCH_DOWN    to listOf("下俯", "云台下俯", "低头", "镜头下俯"),
        WidgetAction.RECENTER      to listOf("回中", "云台回中", "复位", "云台复位"),
        WidgetAction.FLY_TO_TARGET to listOf("飞往目标", "飞向目标", "去目标点", "飞往目标点"),
        WidgetAction.MOVE_FORWARD  to listOf("前进", "向前", "往前飞", "前飞"),
        WidgetAction.MOVE_BACKWARD to listOf("后退", "向后", "往后飞", "后飞"),
        WidgetAction.MOVE_LEFT     to listOf("左移", "向左", "往左飞", "左飞"),
        WidgetAction.MOVE_RIGHT    to listOf("右移", "向右", "往右飞", "右飞"),
        WidgetAction.GO_HOME       to listOf("返航", "回家", "飞回来", "返航吧"),
        WidgetAction.GO_HOME_RTK   to listOf("rtk返航", "RTK返航", "精准返航", "rtk回家")
    )

    /**
     * 只喂 ASR 热词/grammar、**不参与动作匹配**的补充词。
     *
     * "回原点/回到原点/返回原点" 的动作归属是 VoiceFlightMatcher 的
     * "原点" → VoiceFlightAction.FORM_ORIGIN(编队回原点), 绝不能进 [table]:
     * 一旦进表, 编队上下文不成立(VoiceFlightMatcher 未命中)时 matchForAircraft
     * 会把它落成 GO_HOME 返航, 属于飞行安全风险。故只加进 [allKeywords]/[grammarWords]
     * 让 ASR 能听清这几个词, 匹配路径完全交给 VoiceFlightMatcher。
     */
    private val extraHotwords = listOf("回原点", "回到原点", "返回原点",
        // 跟踪/侦察类只喂热词: 动作归属 VoiceReconMatcher(带方向)或 matchPage(裸"跟踪人"), 不进 table
        "跟踪", "追踪", "跟随", "跟踪人", "停止跟踪", "侦察", "侦查")

    /** 只做页面跳转的语音口令(不是飞行指令) */
    enum class PageCommand(val label: String) {
        OPEN_TRACK("跟踪界面")
    }

    /**
     * 页面口令别名表。
     *
     * 为什么不并进 [table]: [table] 的键是 [WidgetAction], 全部是飞控指令, 命中后
     * handleVoiceText 会走 dispatchAction 下发飞控通道; 而"打开跟踪界面"只应跳页面,
     * 绝不能下发 FOLLOW_START 或任何动作。故单独一张表, 由 [matchPage] 在**所有飞控/
     * 侦察/安全返航/航线口令之后**兜底匹配。
     * 别名同样会被 [allKeywords]/[grammarWords] 收录, 热词自动带上, 无需另写词表。
     */
    private val pageTable: List<Pair<PageCommand, List<String>>> = listOf(
        PageCommand.OPEN_TRACK to listOf("跟踪人", "跟踪人员", "打开跟踪")
    )

    /**
     * 语音触发时需要额外保护的高危动作(二次确认 + 高危总开关双重把关)。
     *
     * **TAKEOFF / LANDING / GO_HOME / GO_HOME_RTK 已按使用者要求全部移出本集合**:
     * 喊"起飞""降落""返航""RTK返航""回家"即刻执行, 不再追问"确认", 也不受界面上的
     * 高危开关拦截。代价是这些指令一旦识别错误就会直接驱动飞机, 没有第二次拦截机会
     * —— 这是使用者明确要求的行为。移出后 match() 对这四个动作直接返回 [Match.Execute]。
     *
     * 仍受保护的只剩 FLY_TO_TARGET(飞往目标): 它会飞向一个预先写死在 cfg 里的
     * 固定坐标, 目的地与当前场景无关, 误触发的后果最难预料。
     *
     * 注意: 本集合为空时 isHighRisk() 恒为 false, 界面上的"高危"开关将不再拦截任何
     * 语音指令; 保留该开关是为了 FLY_TO_TARGET 仍可用。
     */
    private val highRisk = setOf(
        WidgetAction.FLY_TO_TARGET
    )

    /** 供界面判断是否需要额外授权(如语音高危开关) */
    fun isHighRisk(action: WidgetAction): Boolean = action in highRisk

    private val confirmWords = listOf("确认", "确定", "是的", "对", "执行", "yes", "ok")
    private val cancelWords = listOf("取消", "不要", "算了", "停止", "no", "cancel")

    /** 找箱拍照关键词，支持字面及拼音模糊匹配。 */
    private val boxKeywords = listOf("箱子", "厢子", "拍箱", "找箱")
    private val boxStopKeywords = listOf("停止找箱", "停止拍箱", "取消找箱", "停止箱子", "别找了", "不找了")
    private val boxVoicePhrases = listOf("拍一下箱子", "拍箱子", "找箱子", "拍摄箱子", "查找箱子", "箱子")

    /** 所有别名(已按长度降序), 供 grammar 约束与最长匹配使用 */
    val allKeywords: List<String> by lazy {
        (table.flatMap { it.second } + pageTable.flatMap { it.second } + extraHotwords)
            .distinctBy { normalize(it) }
            .sortedByDescending { normalize(it).length }
    }

    /** 交给 Vosk grammar 的词表: 别名 + 确认/取消词 + 找箱短语 */
    val grammarWords: List<String> by lazy {
        (allKeywords + confirmWords + cancelWords + boxVoicePhrases).distinct()
    }

    val multiAircraftWords: List<String> by lazy {
        grammarWords + aircraftPrefixes.map { it.first }
    }

    private val actionsByAlias: Map<String, WidgetAction> by lazy {
        table.flatMap { (action, aliases) -> aliases.map { normalize(it) to action } }.toMap()
    }

    sealed class Match {
        /** 可直接执行。fuzzy=true 表示经拼音模糊匹配命中(非字面), 供界面提示与排障 */
        data class Execute(
            val action: WidgetAction,
            val raw: String,
            val fuzzy: Boolean = false,
            val matchedAlias: String? = null,
            val target: Aircraft? = null
        ) : Match()
        /** 高危指令, 需二次确认 */
        data class NeedConfirm(
            val action: WidgetAction,
            val raw: String,
            val fuzzy: Boolean = false,
            val matchedAlias: String? = null,
            val target: Aircraft? = null
        ) : Match()
        /** 用户确认/取消 */
        data class ConfirmWord(val confirmed: Boolean, val raw: String) : Match()
        data class OtherAircraft(val target: Aircraft) : Match()
        /** 找箱拍照与停止找箱结果 */
        data class BoxPhoto(val target: Aircraft?, val raw: String) : Match()
        data class BoxStop(val target: Aircraft?, val raw: String) : Match()
        /** 未匹配到任何指令 */
        data class None(val raw: String) : Match()
        /** 识别结果为空(没听到内容) */
        object Empty : Match()
    }

    /**
     * 匹配识别文本。
     * @param raw ASR 原始输出
     * @param pendingAction 当前等待确认的高危动作(无则为 null)
     */
    fun match(raw: String?, pendingAction: WidgetAction?): Match {
        val text = normalize(raw ?: "")
        if (text.isEmpty()) return Match.Empty
        if (numberedAircraft.containsMatchIn(text)) return Match.None(raw ?: "")

        // 先找指令: 命中且句内已含确认词 → 直接执行(避免"确认起飞"被反复追问)
        val hit = findAction(text)
        if (hit != null) {
            val hasConfirm = confirmWords.any { text.contains(normalize(it)) }
            val fuzzy = hit.level != Level.EXACT
            return if (hasConfirm || hit.action !in highRisk) {
                Match.Execute(hit.action, raw ?: "", fuzzy, hit.alias)
            } else {
                Match.NeedConfirm(hit.action, raw ?: "", fuzzy, hit.alias)
            }
        }

        // 没命中动作词时检查找箱关键词，支持自由口语。
        if (containsWord(text, boxStopKeywords)) return Match.BoxStop(null, raw ?: "")
        if (containsWord(text, boxKeywords)) return Match.BoxPhoto(null, raw ?: "")

        // 没命中指令时, 才把文本当作对上一条待确认指令的应答
        if (pendingAction != null) {
            if (containsWord(text, confirmWords)) return Match.ConfirmWord(true, raw ?: "")
            if (containsWord(text, cancelWords)) return Match.ConfirmWord(false, raw ?: "")
        }

        Log.i(TAG, "no match: '$raw' -> '$text' (pinyin='${toPinyinKey(text)}')")
        return Match.None(raw ?: "")
    }

    /** 只匹配整句动作。未设置本机编号时，只匹配不带机号的动作。 */
    fun matchForAircraft(raw: String, aircraft: Aircraft?, pending: Match.NeedConfirm?): Match {
        val text = normalize(raw)
        if (text.isEmpty()) return Match.Empty
        val address = aircraftPrefixes.firstOrNull { (prefix, _) -> text.startsWith(prefix) }
        val target = address?.second
        if (target != null && aircraft == null) return Match.None(raw)
        if (target != null && target != aircraft) return Match.OtherAircraft(target)

        val words = if (address == null) text else text.removePrefix(address.first)
        val action = actionsByAlias[words] ?: actionsByAlias.entries.firstOrNull {
            VoiceToneMatcher.same(words, it.key)
        }?.value
        if (action != null) {
            return if (isHighRisk(action)) Match.NeedConfirm(action, raw, target = target)
            else Match.Execute(action, raw, target = target)
        }

        // 多机模式下，剥掉机号前缀后再检查找箱关键词。
        if (containsWord(words, boxStopKeywords)) return Match.BoxStop(target, raw)
        if (containsWord(words, boxKeywords)) return Match.BoxPhoto(target, raw)

        // 一条带机号的待确认指令需要同一机号的确认，避免另一台收到裸“确认”后执行旧指令。
        if (pending != null && pending.target == target) {
            if (words in confirmWords) return Match.ConfirmWord(true, raw)
            if (words in cancelWords) return Match.ConfirmWord(false, raw)
        }
        return Match.None(raw)
    }

    /**
     * 只匹配"打开某界面"类口令, 命中返回页面, 未命中返回 null。
     *
     * **不下发任何飞控指令**。调用方必须把它放在所有飞控/航线/侦察/安全返航口令之后兜底,
     * 否则会抢走已有口令的匹配。
     */
    fun matchPage(raw: String?): PageCommand? {
        val text = normalize(raw ?: "")
        if (text.isEmpty()) return null
        for ((page, aliases) in pageTable) {
            if (aliases.any { text.contains(normalize(it)) }) return page
            // 同音字容错(如"跟踪人"被听成"跟宗人"), 与飞控词表同一套口径
            if (aliases.any { VoiceToneMatcher.contains(text, it) }) return page
        }
        return null
    }

    // ==================== 匹配核心 ====================

    private enum class Level { EXACT, PINYIN, PINYIN_NEAR }

    private data class Hit(val action: WidgetAction, val alias: String, val level: Level)

    /**
     * 全表别名(动作+别名)按归一化长度降序。
     *
     * 为什么不能只按每个动作内部排序: 原实现外层按 [table] 顺序遍历, GO_HOME 排在
     * GO_HOME_RTK 之前, 于是 "rtk返航" 会先被 GO_HOME 的 "返航" 命中 → 说 RTK返航
     * 实际下发普通返航。跨动作也必须最长优先, 才能保证 "RTK返航" 不被 "返航" 抢先。
     */
    private val aliasEntries: List<Pair<WidgetAction, String>> by lazy {
        table.flatMap { (action, aliases) -> aliases.map { action to it } }
            .sortedByDescending { normalize(it.second).length }
    }

    /**
     * 三级匹配。别名按长度降序遍历(跨动作), 保证 "RTK返航" 不会被 "返航" 抢先。
     */
    private fun findAction(text: String): Hit? {
        // 预先算出待匹配文本的拼音串(滑窗比较用), 避免在循环里重复转换
        val textPy = toPinyinList(text)

        var bestNear: Hit? = null
        for ((action, a) in aliasEntries) {
            val na = normalize(a)
            if (na.isEmpty()) continue

            // L1 字面完全包含(最可靠)
            if (text.contains(na)) return Hit(action, a, Level.EXACT)

            val aliasPy = toPinyinList(na)
            if (aliasPy.isEmpty()) continue

            // L2 拼音完全相同: 在文本拼音序列里找等长且逐字相等的窗口
            if (containsPinyinWindow(textPy, aliasPy, maxDistance = 0)) {
                return Hit(action, a, Level.PINYIN)
            }
            // L3 拼音编辑距离1: 仅对≥2字的别名启用。
            // 单字别名(如"对""是")启用会导致大量误命中, 危害大于收益。
            if (aliasPy.size >= 2 && bestNear == null &&
                containsPinyinWindow(textPy, aliasPy, maxDistance = 1)
            ) {
                bestNear = Hit(action, a, Level.PINYIN_NEAR)
                // 不立即返回: 继续找有没有更可靠的 L1/L2 命中
            }
        }
        if (bestNear != null) {
            Log.i(TAG, "fuzzy pinyin match: '${bestNear.alias}' level=NEAR")
        }
        return bestNear
    }

    /** 在 haystack 中滑窗找 needle: 窗口长度须相等, 允许最多 maxDistance 个字不同 */
    private fun containsPinyinWindow(
        haystack: List<String>,
        needle: List<String>,
        maxDistance: Int
    ): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        for (start in 0..haystack.size - needle.size) {
            var diff = 0
            for (i in needle.indices) {
                if (haystack[start + i] != needle[i]) {
                    diff++
                    if (diff > maxDistance) break
                }
            }
            if (diff <= maxDistance) return true
        }
        return false
    }

    /** 确认/取消词也走"字面或拼音"双通道, 避免"确认"被听成"确认"(同音异形)时漏判 */
    private fun containsWord(text: String, words: List<String>): Boolean {
        val textPy = toPinyinList(text)
        for (w in words) {
            val nw = normalize(w)
            if (nw.isEmpty()) continue
            if (text.contains(nw)) return true
            val wPy = toPinyinList(nw)
            if (wPy.isNotEmpty() && containsPinyinWindow(textPy, wPy, 0)) return true
        }
        return false
    }

    // ==================== 拼音转换 ====================

    /**
     * ICU 转换器(Han-Latin): "上仰" → "shàng yǎng"。
     * Android 7.0(API24)+ 系统自带, 本 App minSdk=24, 遥控器 API 30, 可直接使用。
     * 用 lazy 只求值一次; 若系统 ICU 无此规则则返回 null, 由 [toPinyinList] 走兜底字表。
     */
    private val icuTranslit: android.icu.text.Transliterator? by lazy {
        try {
            android.icu.text.Transliterator.getInstance("Han-Latin")
        } catch (e: Throwable) {
            Log.w(TAG, "ICU Transliterator unavailable: ${e.message}")
            null
        }
    }

    /**
     * 内置兜底字表: 只覆盖词表用到的汉字 + 常见误听同音字。
     * ICU 可用时不会用到它; 不可用时保证核心指令仍能匹配。
     * 值为**去声调**拼音, 与比较逻辑一致。
     */
    private val fallbackPinyin: Map<Char, String> = mapOf(
        '起' to "qi",   '飞' to "fei",  '升' to "sheng", '空' to "kong",
        '降' to "jiang", '落' to "luo",  '地' to "di",   '下' to "xia",
        '着' to "zhe",  '陆' to "lu",
        '上' to "shang", '仰' to "yang", '扬' to "yang", '羊' to "yang", '阳' to "yang",
        '俯' to "fu",   '付' to "fu",   '府' to "fu",   '负' to "fu",
        '抬' to "tai",  '头' to "tou",
        '镜' to "jing",
        '回' to "hui",  '中' to "zhong", '复' to "fu",  '位' to "wei",
        '云' to "yun",  '台' to "tai",  '平' to "ping",
        '往' to "wang", '目' to "mu",   '标' to "biao", '向' to "xiang",
        '去' to "qu",   '点' to "dian",
        '前' to "qian", '进' to "jin",
        '后' to "hou",  '退' to "tui",
        '左' to "zuo",  '移' to "yi",
        '右' to "you",
        '返' to "fan",  '航' to "hang", '家' to "jia",  '来' to "lai",
        '原' to "yuan", '园' to "yuan", '圆' to "yuan",
        '跟' to "gen",  '踪' to "zong", '打' to "da",   '开' to "kai",
        '精' to "jing", '准' to "zhun",
        '确' to "que",  '认' to "ren",  '定' to "ding", '是' to "shi",
        '对' to "dui",  '执' to "zhi",  '行' to "xing",
        '取' to "qu",   '消' to "xiao", '不' to "bu",   '要' to "yao",
        '算' to "suan", '了' to "le",   '停' to "ting", '止' to "zhi",
        '机' to "ji",   '号' to "hao",  '一' to "yi",   '二' to "er",
        '各' to "ge",   '无' to "wu",   '人' to "ren",  '仁' to "ren",
        '备' to "bei",  '背' to "bei",  '贝' to "bei",  '尊' to "zun",
        '全' to "quan", '体' to "ti",   '鸡' to "ji",   '基' to "ji",
        '级' to "ji",   '几' to "ji",   '浩' to "hao",  '好' to "hao"
    )

    /**
     * 把归一化文本转成"去声调拼音音节列表"。
     * - 汉字: ICU 优先, 失败则查兜底表, 再失败则用该字本身占位(不会静默丢字, 否则窗口长度错位)
     * - 字母/数字: 原样作为一个音节(处理 "rtk" 这类英文别名)
     */
    private fun toPinyinList(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<String>(text.length)

        // 优先整体走 ICU(能正确处理多音字的常见读法), 逐字切分
        val translit = icuTranslit
        if (translit != null) {
            try {
                val latin = translit.transliterate(text)
                // ICU 输出形如 "shàng yǎng"; 按非字母切分成音节
                val syllables = latin.split(Regex("[^\\p{L}\\p{M}]+"))
                    .filter { it.isNotBlank() }
                if (syllables.isNotEmpty()) {
                    for (s in syllables) out.add(stripTone(s).lowercase())
                    return out
                }
            } catch (e: Throwable) {
                Log.w(TAG, "ICU transliterate failed: ${e.message}")
            }
        }

        // 兜底: 逐字查表
        for (ch in text) {
            out.add(
                fallbackPinyin[ch] ?: when {
                    ch in 'a'..'z' || ch in '0'..'9' -> ch.toString()
                    else -> ch.toString()   // 未知汉字用原字占位, 保持音节数对齐
                }
            )
        }
        return out
    }

    /** 去掉拉丁字母上的声调标记(ICU 输出带声调): à→a, ǐ→i, ǖ→u */
    private fun stripTone(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            sb.append(
                when (ch) {
                    'ā','á','ǎ','à' -> 'a'
                    'ē','é','ě','è' -> 'e'
                    'ī','í','ǐ','ì' -> 'i'
                    'ō','ó','ǒ','ò' -> 'o'
                    'ū','ú','ǔ','ù' -> 'u'
                    'ǖ','ǘ','ǚ','ǜ' -> 'v'   // ü 统一映射到 v, 避免比较歧义
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /** 诊断用: 把文本转成拼音串(空格分隔) */
    fun toPinyinKey(text: String): String = toPinyinList(normalize(text)).joinToString(" ")

    // ==================== 归一化 ====================

    /**
     * 归一化: 去空白与标点、全角转半角、转小写、只保留中英文数字。
     * 手写实现而非依赖 ICU/Normalizer, 避免引入额外依赖。
     */
    fun normalize(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val c = when {
                // 全角 ASCII (！..～) → 半角
                ch in '\uFF01'..'\uFF5E' -> (ch.code - 0xFEE0).toChar()
                ch == '\u3000' -> ' '                       // 全角空格
                else -> ch
            }
            val lower = c.lowercaseChar()
            val keep = when {
                lower in 'a'..'z' -> true
                lower in '0'..'9' -> true
                c.code in 0x4E00..0x9FFF -> true            // CJK 基本区
                c.code in 0x3400..0x4DBF -> true            // CJK 扩展A
                else -> false                               // 标点/空白/其它一律丢弃
            }
            if (keep) sb.append(lower)
        }
        return sb.toString()
    }
}
