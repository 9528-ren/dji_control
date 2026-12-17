package com.airia.drone.m3

import com.airia.drone.m3.M3TrackProtocol.TrackResult
import com.airia.drone.m3.M3TrackProtocol.Verb
import java.util.concurrent.atomic.AtomicLong

/** LIST is read on demand. A failed route phrase never falls through to ASCEND. */
internal class VoiceRouteClient(
    private val send: (Verb, List<String>, () -> Boolean, (TrackResult) -> Unit) -> Unit,
    private val connected: () -> Boolean,
    private val parameters: () -> TrackMotionSettings?,
    private val beforeExecute: () -> Boolean,
    private val report: (String) -> Unit
) {
    private val generation = AtomicLong()
    fun cancel() { generation.incrementAndGet() }
    fun returnHome(target:Int,localAircraft:Int) {
        val token=generation.incrementAndGet()
        if(localAircraft !in 1..3){report("请先长按引擎按钮设置本机编号");return}
        if(target!=localAircraft){report("本句呼叫${target}号机，本机保持当前状态");return}
        if(!connected()){report("MOP未连接，安全返航未发送");return}
        val settings=parameters()?.takeIf{it.valid()}?:run{report("航线参数无效，请检查速度与容差");return}
        val height=TrackMotionSettings.returnHeight(target)?:return
        val current={generation.get()==token&&connected()}
        send(Verb.TRACK_CAPS,emptyList(),current) caps@{caps->
            if(!current())return@caps
            if(caps !is TrackResult.Ok || "ground_home_absolute_v1" !in caps.fields){
                report("机载尚不支持本次地面高度返航，请先更新妙算程序；未发送动作");return@caps
            }
            if(!beforeExecute())return@caps
            report("${target}号机安全返航：地面起飞点以上${height}米（当前更高则保持），沿用航线速度设置")
            send(Verb.TRACK_RETURN,listOf(target.toString())+settings.wire(),current) accepted@{result->
                if(!current())return@accepted
                if(result is TrackResult.Ok){
                    if(result.fields.take(4)!=listOf("QUEUED",target.toString(),height.toString(),"GROUND")){
                        send(Verb.TRACK_STOP,emptyList(),current){report("返航机号或地面高度回执不一致，已请求普通停止")}
                    }else report("${target}号机安全返航已受理，返回本次地面起飞点后降落")
                }else report("安全返航未确认：${(result as? TrackResult.Error)?.code?:"请查看航线状态"}；不会自动重发或触发升高")
            }
        }
    }
    fun submit(raw: String, localAircraft: Int) {
        val token = generation.incrementAndGet()
        if (listOf("不要", "取消", "别执行", "不执行").any { raw.contains(it) }) { report("已取消，航线未发送"); return }
        val target = RouteVoiceMatcher.aircraft(raw)
        if (target == null) { report("航线机号不明确，请说1/2/3号机飞某条航线"); return }
        if (localAircraft !in 1..3) { report("请先长按引擎按钮设置本机编号"); return }
        if (target != localAircraft) { report("本句呼叫${target}号机，本机保持当前状态"); return }
        if (!connected()) { report("MOP未连接，航线未发送"); return }
        val settings = parameters()
        if (settings == null || !settings.valid()) { report("航线参数无效，请在航线页检查速度和容差"); return }
        val current = { generation.get() == token && connected() }
        fun request(verb: Verb, args: List<String> = emptyList(), reply: (TrackResult) -> Unit) {
            if (current()) send(verb, args, current) { if (current()) reply(it) }
        }
        request(Verb.TRACK_CAPS) caps@{ result ->
            if (result !is TrackResult.Ok || result.fields.firstOrNull() != "5" ||
                "route_settings_v2" !in result.fields || "photo_gimbal_v3" !in result.fields) {
                report("机载航线接口未核对通过，未发送飞行动作"); return@caps
            }
            val items = ArrayList<M3TrackProtocol.TrackItem>()
            var expected = -1
            fun page() {
                request(Verb.LIST, listOf(items.size.toString(), "20")) list@{ result ->
                    if (result !is TrackResult.TrackList || result.total !in 0..10000 ||
                        (expected >= 0 && expected != result.total) ||
                        (result.items.isEmpty() && items.size < result.total)) {
                        report("已保存航线列表读取失败，请重连或刷新航线页"); return@list
                    }
                    expected = result.total; items.addAll(result.items)
                    if (items.size > expected || items.distinctBy { it.name }.size != items.size) {
                        report("航线列表已变化，请重新说完整口令"); return@list
                    }
                    if (items.size < expected) { page(); return@list }
                    val choice = RouteVoiceMatcher.choose(raw, items.map { it.name })
                    val name = choice.name ?: run { report(choice.error ?: "航线名称不明确"); return@list }
                    if (items.single { it.name == name }.pointCount < 2) {
                        report("$name 少于2个航点，未执行"); return@list
                    }
                    if (!current() || !beforeExecute()) return@list
                    report("${target}号机执行「$name」，从P1开始")
                    request(Verb.EXEC_V2, listOf(M3TrackProtocol.encodeName(name), "1") + settings.wire()) execute@{ accepted ->
                        if (accepted is TrackResult.Ok) {
                            if (!settings.acknowledges(accepted.fields.drop(3))) {
                                request(Verb.TRACK_STOP) { report("机载参数回执不一致，已请求普通停止") }
                            } else report("机载已受理「$name」；按已保存拍照标记执行")
                        } else {
                            val reason = (accepted as? TrackResult.Error)?.code ?: "送达未确认，请查看航线状态"
                            report("航线未确认：$reason；不会自动重发，也不会触发升高")
                        }
                    }
                }
            }
            page()
        }
    }

    /** 非AI"拍箱子/找箱子"=执行已保存「箱子」固定航迹; 管线与submit一致, 仅选名改用箱子专用匹配。
     *  与网页 chooseBoxRoute 同口径: 字面含箱类字优先, 否则同音模糊; 多条/零条报错, 不猜测执行。 */
    fun submitBox(raw: String, target: Int, localAircraft: Int) {
        val token = generation.incrementAndGet()
        if (listOf("不要", "取消", "别执行", "不执行").any { raw.contains(it) }) { report("已取消，航线未发送"); return }
        if (target !in 1..3) { report("航线机号不明确，请说1/2/3号机拍箱子"); return }
        if (localAircraft !in 1..3) { report("请先长按引擎按钮设置本机编号"); return }
        if (target != localAircraft) { report("本句呼叫${target}号机，本机保持当前状态"); return }
        if (!connected()) { report("MOP未连接，航线未发送"); return }
        val settings = parameters()
        if (settings == null || !settings.valid()) { report("航线参数无效，请在航线页检查速度和容差"); return }
        val current = { generation.get() == token && connected() }
        fun request(verb: Verb, args: List<String> = emptyList(), reply: (TrackResult) -> Unit) {
            if (current()) send(verb, args, current) { if (current()) reply(it) }
        }
        request(Verb.TRACK_CAPS) caps@{ result ->
            if (result !is TrackResult.Ok || result.fields.firstOrNull() != "5" ||
                "route_settings_v2" !in result.fields || "photo_gimbal_v3" !in result.fields) {
                report("机载航线接口未核对通过，未发送飞行动作"); return@caps
            }
            val items = ArrayList<M3TrackProtocol.TrackItem>()
            var expected = -1
            fun page() {
                request(Verb.LIST, listOf(items.size.toString(), "20")) list@{ result ->
                    if (result !is TrackResult.TrackList || result.total !in 0..10000 ||
                        (expected >= 0 && expected != result.total) ||
                        (result.items.isEmpty() && items.size < result.total)) {
                        report("已保存航线列表读取失败，请重连或刷新航线页"); return@list
                    }
                    expected = result.total; items.addAll(result.items)
                    if (items.size > expected || items.distinctBy { it.name }.size != items.size) {
                        report("航线列表已变化，请重新说完整口令"); return@list
                    }
                    if (items.size < expected) { page(); return@list }
                    val choice = chooseBoxRoute(items.map { it.name })
                    val name = choice.name ?: run { report(choice.error ?: "航线名称不明确"); return@list }
                    if (items.single { it.name == name }.pointCount < 2) {
                        report("$name 少于2个航点，未执行"); return@list
                    }
                    if (!current() || !beforeExecute()) return@list
                    report("${target}号机执行「$name」，从P1开始")
                    request(Verb.EXEC_V2, listOf(M3TrackProtocol.encodeName(name), "1") + settings.wire()) execute@{ accepted ->
                        if (accepted is TrackResult.Ok) {
                            if (!settings.acknowledges(accepted.fields.drop(3))) {
                                request(Verb.TRACK_STOP) { report("机载参数回执不一致，已请求普通停止") }
                            } else report("机载已受理「$name」；按已保存拍照标记执行")
                        } else {
                            val reason = (accepted as? TrackResult.Error)?.code ?: "送达未确认，请查看航线状态"
                            report("航线未确认：$reason；不会自动重发，也不会触发升高")
                        }
                    }
                }
            }
            page()
        }
    }

    private data class BoxChoice(val name: String?, val error: String?)
    private fun chooseBoxRoute(names: List<String>): BoxChoice {
        val unique = names.filter { it.isNotBlank() }.distinct()
        val literal = unique.filter { n -> n.any { it in "箱厢缃湘镶驤" } }
        if (literal.size == 1) return BoxChoice(literal[0], null)
        if (literal.size > 1) return BoxChoice(null, "听到多条箱子航线：${literal.joinToString("、")}，请只保留一条")
        val fuzzy = unique.filter { n -> n.any { it in "香乡相向象项巷" } }
        if (fuzzy.size == 1) return BoxChoice(fuzzy[0], null)
        if (fuzzy.size > 1) return BoxChoice(null, "箱子航线不明确：${fuzzy.joinToString("、")}，请换一个清楚的名称")
        return BoxChoice(null, "没有已保存的箱子航线，请先在航线页采点并保存名为「箱子」的航迹")
    }
}
