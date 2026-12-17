package com.airia.drone.m3

import java.text.Normalizer
import java.util.Locale

/** Deterministic intent extraction, never generates flight-control samples with an LLM. */
internal object VoiceObjectSearchMatcher {
    data class Command(val aircraft:Int,val heading:Double,val targetClass:Int,val target:String,
                       val limit:Double=20.0,val speed:Double=0.3,val stop:Boolean=false)
    data class Result(val command:Command?=null,val error:String?=null)
    // Filled from the same checked-in COCO80 catalogue as the web selector.
    private val catalog = listOf(
        "person" to "人",
        "bicycle" to "自行车",
        "car" to "汽车",
        "motorcycle" to "摩托车",
        "airplane" to "飞机",
        "bus" to "公交车",
        "train" to "火车",
        "truck" to "卡车",
        "boat" to "船",
        "traffic light" to "红绿灯",
        "fire hydrant" to "消防栓",
        "stop sign" to "停车标志",
        "parking meter" to "停车计时器",
        "bench" to "长椅",
        "bird" to "鸟",
        "cat" to "猫",
        "dog" to "狗",
        "horse" to "马",
        "sheep" to "羊",
        "cow" to "牛",
        "elephant" to "大象",
        "bear" to "熊",
        "zebra" to "斑马",
        "giraffe" to "长颈鹿",
        "backpack" to "背包",
        "umbrella" to "雨伞",
        "handbag" to "手提包",
        "tie" to "领带",
        "suitcase" to "行李箱",
        "frisbee" to "飞盘",
        "skis" to "滑雪板",
        "snowboard" to "单板滑雪板",
        "sports ball" to "球",
        "kite" to "风筝",
        "baseball bat" to "棒球棒",
        "baseball glove" to "棒球手套",
        "skateboard" to "滑板",
        "surfboard" to "冲浪板",
        "tennis racket" to "网球拍",
        "bottle" to "瓶子",
        "wine glass" to "酒杯",
        "cup" to "杯子",
        "fork" to "叉子",
        "knife" to "刀",
        "spoon" to "勺子",
        "bowl" to "碗",
        "banana" to "香蕉",
        "apple" to "苹果",
        "sandwich" to "三明治",
        "orange" to "橙子",
        "broccoli" to "西兰花",
        "carrot" to "胡萝卜",
        "hot dog" to "热狗",
        "pizza" to "披萨",
        "donut" to "甜甜圈",
        "cake" to "蛋糕",
        "chair" to "椅子",
        "couch" to "沙发",
        "potted plant" to "盆栽",
        "bed" to "床",
        "dining table" to "餐桌",
        "toilet" to "马桶",
        "tv" to "电视",
        "laptop" to "笔记本电脑",
        "mouse" to "鼠标",
        "remote" to "遥控器",
        "keyboard" to "键盘",
        "cell phone" to "手机",
        "microwave" to "微波炉",
        "oven" to "烤箱",
        "toaster" to "烤面包机",
        "sink" to "水槽",
        "refrigerator" to "冰箱",
        "book" to "书",
        "clock" to "钟",
        "vase" to "花瓶",
        "scissors" to "剪刀",
        "teddy bear" to "泰迪熊",
        "hair drier" to "吹风机",
        "toothbrush" to "牙刷"
    )
    private val aliases=mapOf("箱子" to 28,"拉杆箱" to 28,"旅行箱" to 28,"行人" to 0,
        "人物" to 0,"小汽车" to 2,"轿车" to 2,"小车" to 2,"小狗" to 16,"小猫" to 15,
        "水瓶" to 39,"足球" to 32,"篮球" to 32)
    val hints get()=listOf("一号机器前往东偏南二十度拍摄箱子","三号机往西偏北十五度寻找行李箱",
        "二号机停止搜索")+catalog.map{it.second}
    private val compass=mapOf("北" to 0.0,"东北" to 45.0,"东" to 90.0,"东南" to 135.0,
        "南" to 180.0,"西南" to 225.0,"西" to 270.0,"西北" to 315.0)
    private fun normal(s:String)=Normalizer.normalize(s,Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT).replace(Regex("[\\s，。！？、,!?；;：:]"),"")
    private val numberText="[0-9.零〇一二两三四五六七八九十百点]+"
    private fun number(s:String):Double? {
        s.toDoubleOrNull()?.let{return it}
        val digits="零一二三四五六七八九";val parts=s.replace('〇','零').replace('两','二').split('点')
        val normalized=s.replace('〇','零').replace('两','二')
        if(normalized.isNotEmpty()&&normalized.all{it in digits})return normalized.map{digits.indexOf(it)}.joinToString("").toDouble()
        if(parts.size>2)return null
        var sum=0;var digit:Int?=null;var lastUnit=1000
        for(c in parts[0])when {c in digits->{if(digit!=null&&digit!=0)return null;digit=digits.indexOf(c)};c=='十'||c=='百'->{val unit=if(c=='十')10 else 100;if(unit>=lastUnit)return null;sum+=(digit?:1)*unit;digit=null;lastUnit=unit};else->return null}
        var value=(sum+(digit?:0)).toDouble()
        if(parts.size==2){if(parts[1].isEmpty()||parts[1].any{it !in digits})return null
            value+=("0."+parts[1].map{digits.indexOf(it)}.joinToString("")).toDouble()}
        return value
    }
    fun parse(raw:String):Result? {
        val s=normal(raw)
        val calls=Regex("(?:^|[^0-9一二两三四五六七八九十百])([一二两三四1-4])号(?:无人机|飞机|机器|机)?").findAll(s)
            .map{when(val n=it.groupValues[1]){"一"->1;"二","两"->2;"三"->3;"四"->4;else->n.toInt()}}.distinct().toList()
        fun fail(msg:String)=Result(error=msg)
        if(!Regex("拍摄|拍照|拍下|搜索|搜寻|寻找|探索|找").containsMatchIn(s))return null
        val addresses=Regex("([0-9一二两三四五六七八九十百]+)号").findAll(s).map{number(it.groupValues[1])}.toList()
        if(addresses.any{it==null||it%1!=0.0||it<1||it>4})return fail("目标机号须为1至4号，未执行")
        if(Regex("不要|别|不执行").containsMatchIn(s))return fail("否定口令未执行")
        if(Regex("停止|中止|取消").containsMatchIn(s)&&Regex("搜索|探索|搜寻").containsMatchIn(s))
            return if(calls.size==1)Result(Command(calls[0],0.0,28,"行李箱",stop=true))else fail("停止搜索请指定一架飞机")
        val action=Regex("拍摄|拍下|拍照|搜索|搜寻|寻找|探索|找到|找").find(s)?:return null
        val prefix=s.take(action.range.first)
        if(!Regex("[东西南北]|偏|°|度|航向|罗盘|方位角").containsMatchIn(prefix))return null
        if(calls.size!=1)return fail("方向搜索必须明确指定一架飞机")
        if(Regex("[-−负]$numberText").containsMatchIn(prefix))return fail("角度必须为非负数")
        if(Regex("°|度").findAll(prefix).count()>1)return fail("请只指定一个方向角")
        val offset=Regex("([东西南北])偏([东西南北])($numberText)(?:°|度)").find(prefix)
        val absolute=Regex("(?:航向|罗盘|方位角)($numberText)(?:°|度)").find(prefix)
        val heading:Double
        if(offset!=null){
            if(Regex("[东西南北偏°度]").containsMatchIn(prefix.replace(offset.value,"")))return fail("请只指定一个搜索方向")
            val base=compass.getValue(offset.groupValues[1]);val toward=compass.getValue(offset.groupValues[2])
            val delta=(toward-base+540)%360-180;val angle=number(offset.groupValues[3])?:return fail("角度无效")
            if(!angle.isFinite()||angle<0||angle>90||kotlin.math.abs(delta)!=90.0)return fail("偏角须为0至90度且方位相邻")
            heading=(base+(if(delta>0)angle else -angle)+360)%360
        }else if(absolute!=null){
            if(Regex("[东西南北偏°度]").containsMatchIn(prefix.replace(absolute.value,"")))return fail("请只指定一个搜索方向")
            heading=number(absolute.groupValues[1])?:return fail("角度无效")
            if(!heading.isFinite()||heading<0||heading>=360)return fail("罗盘角须为0至360度")
        }else{
            if(Regex("偏|°|度").containsMatchIn(prefix))return fail("方向角不明确，请说东偏南20度或航向110度")
            val dirs=Regex("东北|东南|西南|西北|东|南|西|北").findAll(prefix).toList()
            if(dirs.size!=1)return fail("请只指定一个方向")
            heading=compass.getValue(dirs.single().value)
        }
        val tail=s.drop(action.range.last+1).replace(Regex("^(?:一个|一只|一辆|一下)"),"")
        val candidates=catalog.flatMapIndexed{i,c->listOf(c.first to i,c.second to i)}+aliases.toList()
        val id=candidates.sortedByDescending{it.first.length}.firstOrNull{tail.startsWith(it.first)}?.second
            ?:return fail("目标不在当前COCO类别表内；箱子当前指行李箱")
        val limit=Regex("(?:上限|最多|不超过|范围|距离)([0-9.]+)米").find(s)?.groupValues?.get(1)?.toDoubleOrNull()?:20.0
        val speed=Regex("速度([0-9.]+)(?:米每秒|m/s)").find(s)?.groupValues?.get(1)?.toDoubleOrNull()?:0.3
        if(!limit.isFinite()||!speed.isFinite()||limit<5||limit>100||speed<0.2||speed>2)return fail("搜索距离须为5至100米，速度0.2至2米/秒")
        return Result(Command(calls.single(),heading,id,catalog[id].second,limit,speed))
    }
}
