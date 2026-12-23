package com.airia.drone.m3

import java.text.Normalizer
import java.util.Locale

/** Shares the exact bearing/aircraft extraction used by directional object search. */
internal object VoicePersonSearchMatcher {
    private val action=Regex("跟踪|追踪|跟随|侦察|侦查")
    private val address=Regex("[0-9一二两三四五六七八九十百]+号(?:无人机|飞机|机器|机)?")
    private val params=Regex("(?:上限|最多|不超过|范围|距离)[0-9.]+米|速度[0-9.]+(?:米每秒|m/s)")
    fun parse(raw:String):VoiceObjectSearchMatcher.Result? {
        val s=Normalizer.normalize(raw,Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(Regex("[\\s，。！？、,!?；;：:]"),"")
        if(!action.containsMatchIn(s))return null
        if(Regex("停止|中止|取消|关闭").containsMatchIn(s))return VoiceObjectSearchMatcher.parse(s.replace(action,"搜索").replace("关闭","停止"))
        val calls=address.findAll(s).map{it.value}.toList();val body=s.replace(address,"")
        if(!Regex("[东西南北偏°度]|航向|罗盘").containsMatchIn(body.replace("速度","")))return null
        fun fail(message:String)=VoiceObjectSearchMatcher.Result(error=message)
        if(Regex("拍摄|拍照|录像|穿|衣|旁边|左边|右边").containsMatchIn(body))return fail("本口令只支持定向搜索并跟随居中稳定人员；拍摄或指定身份需单独下达")
        if(!Regex("人员|人物|行人|人|person|目标").containsMatchIn(body)&&!Regex("侦察|侦查").containsMatchIn(body))return fail("该跟踪接口只支持人员，请明确说跟踪人")
        val suffix=params.findAll(s).joinToString(""){it.value}
        var cleaned=body.replace(params,"").replace(action,"").replace(Regex("寻找|搜索|搜寻|探索|找到|找|人员|人物|行人|person|目标|人"),"")
        val clock=Regex("(东北|东南|西南|西北|东|南|西|北)方?(十二|十一|[一二两三四五六七八九十]|[0-9]+)点(?:钟)?(半)?").find(cleaned)?.takeIf{
            cleaned.getOrNull(it.range.first-1)!='偏'&&!Regex("^[0-9零〇一二两三四五六七八九十百]+(?:°|度)").containsMatchIn(cleaned.drop(it.range.last+1))}
        if(clock!=null){
            val hour=clock.groupValues[2].toIntOrNull()?:listOf("零","一","二","三","四","五","六","七","八","九","十","十一","十二").indexOf(clock.groupValues[2].replace("两","二"))
            if(hour !in 1..12)return fail("钟点须在1至12之间")
            val base=mapOf("北" to 0,"东北" to 45,"东" to 90,"东南" to 135,"南" to 180,"西南" to 225,"西" to 270,"西北" to 315).getValue(clock.groupValues[1])
            val angle=(base+(hour%12)*30+(if(clock.groupValues[3].isNotEmpty())15 else 0))%360
            cleaned=cleaned.replace(clock.value,"航向${angle}度")
        }
        if(cleaned.contains("点钟"))return fail("钟点方向不明确，请改说罗盘航向或东偏南20度")
        if(!Regex("[东西南北]|航向|罗盘|方位角").containsMatchIn(cleaned))cleaned=cleaned.replaceFirst(Regex("([0-9.零〇一二两三四五六七八九十百点]+)(?:°|度)"),"航向$1度")
        return VoiceObjectSearchMatcher.parse(calls.joinToString("和")+cleaned+"搜索人"+suffix)
    }
    val hints=listOf("一号机东偏南二十度跟踪人","三号机往西偏北十五度跟踪人员","二号机停止跟踪")
}
