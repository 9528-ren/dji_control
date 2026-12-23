package com.airia.drone.m3

/** Owns a whole PTT phrase before numeric ASCEND or route dispatch can see it. */
internal object VoiceReconMatcher {
    val hints get()=listOf("侦察","侦查","北方","东方","南方","西方","东北方","东南方","西南方","西北方")+
        listOf("一","二","三").flatMap{n->listOf("北","东","南","西","东北","东南","西南","西北").flatMap{d->
            listOf("${n}号机侦察${d}方的人","${n}号机你去侦察一下${d}方的人")}}+bearingHints
    private val clockHints=listOf("北","东","南","西","东北","东南","西南","西北").flatMap{d->
        (1..12).map{hour->"${d}方${hour}点钟"}}
    val bearingHints=clockHints+listOf("北偏东33度","237度方向")
    data class Command(val aircraft:Int,val heading:Int,val direction:String)
    data class Result(val claimed:Boolean,val command:Command?=null,val error:String?=null)
    private val fallback=buildMap<Char,String>{
        fun add(key:String,chars:String){chars.forEach{put(it,key)}}
        add("zhen","侦偵真珍贞貞针針甄震振镇鎮")
        add("cha","察查茶插叉碴茬差")
        add("dong","东東冬懂董动動栋棟")
        add("nan","南楠男难難")
        add("xi","西希溪吸锡錫夕细細喜洗")
        add("bei","北备備背贝貝杯悲倍被辈輩")
        add("bai","百佰");add("dian","点點典电電店")
        add("zhong","钟鐘中");add("ban","半伴");add("du","度渡读讀")
        add("pian","偏篇");add("ling","零〇")
    }
    private fun words(raw:String)=VoiceToneMatcher.syllables(raw).map{token->
        if(token.length==1)fallback[token[0]]?:token else token
    }
    fun claims(raw:String):Boolean{
        val w=words(raw)
        return (0 until (w.size-1).coerceAtLeast(0)).any{w[it]=="zhen"&&w[it+1]=="cha"}
    }
    private fun number(word:String)=when(word){"1","yi","yao"->1;"2","er","liang"->2;"3","san"->3;else->null}
    private val numeric=setOf("0","1","2","3","4","5","6","7","8","9","ling","yi","yao","er","liang","san","si","wu","liu","qi","ba","jiu","shi")
    private val bearings=mapOf("bei" to (0 to "北"),"dong" to (90 to "东"),"nan" to (180 to "南"),"xi" to (270 to "西"),
        "dongbei" to (45 to "东北"),"dongnan" to (135 to "东南"),"xinan" to (225 to "西南"),"xibei" to (315 to "西北"))
    private val digits=mapOf("0" to 0,"ling" to 0,"1" to 1,"yi" to 1,"yao" to 1,
        "2" to 2,"er" to 2,"liang" to 2,"3" to 3,"san" to 3,"4" to 4,"si" to 4,
        "5" to 5,"wu" to 5,"6" to 6,"liu" to 6,"7" to 7,"qi" to 7,
        "8" to 8,"ba" to 8,"9" to 9,"jiu" to 9)
    private fun isNumeral(s:String)=s in digits||s=="shi"||s=="bai"
    private fun integer(w:List<String>):Int? {
        if(w.isEmpty()||w.size>7||w.any{!isNumeral(it)})return null
        if(w.all{it in digits})return w.joinToString(""){digits.getValue(it).toString()}.toIntOrNull()
        var sum=0;var digit:Int?=null;var lastUnit=1000
        for(t in w){
            if(t in digits){
                val d=digits.getValue(t)
                if(digit!=null&&digit!=0)return null
                digit=d
            }else{
                val unit=if(t=="bai")100 else 10
                if(unit>=lastUnit)return null
                sum+=(digit?:1)*unit;digit=null;lastUnit=unit
            }
        }
        return sum+(digit?:0)
    }
    private fun before(w:List<String>,end:Int):List<String>{
        var begin=end;while(begin>0&&isNumeral(w[begin-1]))begin--
        return w.subList(begin,end)
    }
    private data class Direction(val heading:Int,val label:String,val start:Int,val end:Int)
    private fun directions(w:List<String>):List<Direction>{
        val out=ArrayList<Direction>();var i=0
        while(i<w.size){
            val pair=w.getOrNull(i+1)?.let{bearings[w[i]+it]}
            if(pair!=null){out+=Direction(pair.first,pair.second,i,i+2);i+=2}
            else {bearings[w[i]]?.let{out+=Direction(it.first,it.second,i,i+1)};i++}
        };return out
    }
    fun parse(raw:String):Result{
        if(!claims(raw))return Result(false)
        if(VoiceToneMatcher.contains(raw,"不要","取消","不执行","别执行"))return Result(true,error="已取消，本句侦察未执行")
        val w=words(raw);val action=(0 until w.size-1).first{w[it]=="zhen"&&w[it+1]=="cha"}
        val prefix=w.take(action);val addresses=ArrayList<Int>()
        for(i in prefix.indices)if(prefix[i]=="hao"){
            val n=prefix.getOrNull(i-1)?.let(::number)
            if(n==null||(i>=2&&prefix[i-2] in numeric))return Result(true,error="侦察机号不明确，请只呼叫1/2/3号机中的一台")
            addresses+=n
        }
        val nums=prefix.filter{it in numeric}
        val target=if(addresses.isNotEmpty())addresses.distinct().singleOrNull() else nums.singleOrNull()?.let(::number)
        if(target==null||nums.any{number(it)!=target})return Result(true,error="请说清楚一个机号＋侦察＋方向")
        // Numbers AFTER reconnaissance belong to the bearing, never the aircraft address.
        val tail=ArrayList<String>();var i=action+2
        while(i<w.size){
            if(w[i] in setOf("yi","1") && w.getOrNull(i+1) in setOf("xia","ge")){i+=2;continue}
            tail+=w[i++];
        }
        val dirs=directions(tail)
        if(Regex("[-−负負]\\s*[0-9０-９一二三四五六七八九十]|[0-9０-９][.．][0-9０-９]").containsMatchIn(raw))
            return Result(true,error="侦察角度请使用0至359的非负整数")
        fun invalid()=Result(true,error="方向不明确，请说北方一点钟、北偏东33度或237度方向")
        val clocks=tail.indices.filter{tail[it]=="dian"}
        val angles=tail.indices.filter{tail[it]=="du"}
        if(clocks.isNotEmpty()){
            if(clocks.size!=1||angles.isNotEmpty()||dirs.size!=1)return invalid()
            val index=clocks.single();val hour=integer(before(tail,index))?:return invalid()
            if(hour !in 1..12||dirs.single().end>index-before(tail,index).size)return invalid()
            val half=tail.getOrNull(index+1)=="ban"
            // Do not silently treat unsupported minutes as an exact clock hour.
            val after=tail.drop(index+1).dropWhile{it=="zhong"||it=="ban"}
            if(after.any{isNumeral(it)||it=="dian"||it=="pian"})return invalid()
            val base=dirs.single()
            val heading=(base.heading+(hour%12)*30+if(half)15 else 0)%360
            return Result(true,Command(target,heading,"${base.label}${hour}点${if(half)"半" else ""}（${heading}°）"))
        }
        if(angles.isNotEmpty()){
            if(angles.size!=1)return invalid()
            val index=angles.single();val numeral=before(tail,index)
            val angle=integer(numeral)?:return invalid()
            if(tail.drop(index+1).any{isNumeral(it)||it=="pian"})return invalid()
            if(dirs.isEmpty()){
                if(angle !in 0..359||tail.any{it=="pian"})return invalid()
                return Result(true,Command(target,angle,"${angle}°"))
            }
            if(dirs.size!=2||angle !in 0..90)return invalid()
            val base=dirs[0];val toward=dirs[1]
            if(base.end!=toward.start-1||tail.getOrNull(base.end)!="pian"||
               toward.end!=index-numeral.size||base.heading%90!=0||toward.heading%90!=0)return invalid()
            val difference=(toward.heading-base.heading+540)%360-180
            if(kotlin.math.abs(difference)!=90)return invalid()
            val heading=(base.heading+if(difference>0)angle else -angle+360)%360
            return Result(true,Command(target,heading,"${base.label}偏${toward.label}${angle}度（${heading}°）"))
        }
        if(tail.any{isNumeral(it)||it=="pian"||it=="zhong"})return invalid()
        val direction=dirs.distinctBy{it.heading}.singleOrNull()?:return invalid()
        return Result(true,Command(target,direction.heading,direction.label))
    }
}
