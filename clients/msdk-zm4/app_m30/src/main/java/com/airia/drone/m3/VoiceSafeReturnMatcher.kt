package com.airia.drone.m3

/** A complete numbered safety phrase owns the input before numeric ASCEND. */
internal object VoiceSafeReturnMatcher {
    val hints=listOf("一","二","三").flatMap{listOf("${it}号机安全","${it}号机安全返航")}+listOf("安全")
    data class Result(val claimed:Boolean,val aircraft:Int?=null,val error:String?=null)
    private fun words(raw:String)=VoiceToneMatcher.syllables(raw).map { word ->
        when {word.length==1 && word[0] in "安按俺岸案暗庵鞍胺"->"an"
              word.length==1 && word[0] in "全权權泉拳铨銓痊"->"quan"
              else->word}
    }
    private fun action(w:List<String>)=(0 until (w.size-1).coerceAtLeast(0)).firstOrNull{w[it]=="an"&&w[it+1]=="quan"}
    fun claims(raw:String)=action(words(raw))!=null
    private fun number(w:String)=when(w){"1","yi","yao"->1;"2","er","liang"->2;"3","san"->3;else->null}
    private val numeric=setOf("0","1","2","3","4","5","6","7","8","9","ling","yi","yao","er","liang","san","si","wu","liu","qi","ba","jiu","shi")
    fun parse(raw:String):Result {
        val w=words(raw);val at=action(w)?:return Result(false)
        if(VoiceToneMatcher.contains(raw,"不要","取消","别执行","不执行"))return Result(true,error="已取消，本句安全返航未执行")
        val prefix=w.take(at);val targets=ArrayList<Int>()
        for(i in prefix.indices)if(prefix[i]=="hao"){
            val n=prefix.getOrNull(i-1)?.let(::number)
            if(n==null||(i>=2&&prefix[i-2] in numeric))return Result(true,error="请只呼叫1／2／3号机中的一台安全返航")
            targets+=n
        }
        val nums=prefix.filter{it in numeric}
        val target=if(targets.isNotEmpty())targets.distinct().singleOrNull() else nums.singleOrNull()?.let(::number)
        if(target==null||nums.any{number(it)!=target})return Result(true,error="请说清楚一个机号＋安全")
        return Result(true,target)
    }
}
