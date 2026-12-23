package com.airia.drone.m3

/** Stream-coordinate data only. No Android/SDK dependency; covered by JVM tests. */
internal data class VisualBox(val id:Long,val klass:Int,val x:Float,val y:Float,val w:Float,val h:Float,val confidence:Int)
internal data class VisualFrame(val epoch:Long,val frame:Long,val age:Long,val width:Int,val height:Int,val boxes:List<VisualBox>,val nativeSelected:Long?=null)
internal data class VideoRect(val left:Float,val top:Float,val width:Float,val height:Float) {
    fun box(b:VisualBox)=floatArrayOf(left+(b.x-b.w/2)*width,top+(b.y-b.h/2)*height,left+(b.x+b.w/2)*width,top+(b.y+b.h/2)*height)
    companion object {
        fun fit(viewWidth:Float,viewHeight:Float,imageWidth:Int,imageHeight:Int):VideoRect? {
            if(!viewWidth.isFinite()||!viewHeight.isFinite()||viewWidth<=0||viewHeight<=0||imageWidth<=0||imageHeight<=0)return null
            val scale=minOf(viewWidth/imageWidth,viewHeight/imageHeight)
            val w=imageWidth*scale;val h=imageHeight*scale
            return VideoRect((viewWidth-w)/2,(viewHeight-h)/2,w,h)
        }
    }
}
internal object VisualFollowProtocol {
    const val UAV_REVIEW = 81
    fun parse(line:String):VisualFrame?=try {
        val f=line.trim().split(',')
        if(f.size<7||f[0]!="VDET")null else {
            val epoch=f[1].toLong();val frame=f[2].toLong();val age=f[3].toLong();val w=f[4].toInt();val h=f[5].toInt();val n=f[6].toInt()
            if(epoch<=0||frame<0||age !in 0..1000||w !in 1..4096||h !in 1..2160||n !in 0..32||f.size !in (7+n*7)..(8+n*7))null else {
                val ids=HashSet<Long>();val boxes=ArrayList<VisualBox>()
                for(i in 0 until n){
                    val a=7+i*7;val id=f[a].toLong();val klass=f[a+1].toInt();val values=(2..5).map{f[a+it].toInt()};val conf=f[a+6].toInt()
                    require(id>0&&ids.add(id)&&klass in 0..UAV_REVIEW&&(klass!=UAV_REVIEW||f.size==8+n*7)&&values.all{it in 0..10000}&&values[2]>0&&values[3]>0&&conf in 0..100)
                    boxes+=VisualBox(id,klass,values[0]/10000f,values[1]/10000f,values[2]/10000f,values[3]/10000f,conf)
                }
                val nativeSelected=if(f.size==8+n*7)f.last().toLong() else null
                require(nativeSelected==null||nativeSelected>=0L)
                VisualFrame(epoch,frame,age,w,h,boxes,nativeSelected)
            }
        }
    }catch(_:RuntimeException){null}
    fun hit(frame:VisualFrame,rect:VideoRect,x:Float,y:Float):VisualBox? = frame.boxes.filter{
        val b=rect.box(it);x>=b[0]&&x<=b[2]&&y>=b[1]&&y<=b[3]
    }.minByOrNull{it.w*it.h}
    val labels="person,bicycle,car,motorcycle,airplane,bus,train,truck,boat,traffic light,fire hydrant,stop sign,parking meter,bench,bird,cat,dog,horse,sheep,cow,elephant,bear,zebra,giraffe,backpack,umbrella,handbag,tie,suitcase,frisbee,skis,snowboard,sports ball,kite,baseball bat,baseball glove,skateboard,surfboard,tennis racket,bottle,wine glass,cup,fork,knife,spoon,bowl,banana,apple,sandwich,orange,broccoli,carrot,hot dog,pizza,donut,cake,chair,couch,potted plant,bed,dining table,toilet,tv,laptop,mouse,remote,keyboard,cell phone,microwave,oven,toaster,sink,refrigerator,book,clock,vase,scissors,teddy bear,hair drier,toothbrush".split(',')
    fun label(klass:Int)=mapOf(0 to "人",1 to "自行车",2 to "汽车",3 to "摩托车",5 to "公交车",7 to "卡车",14 to "鸟",15 to "猫",16 to "狗",80 to "无人机",UAV_REVIEW to "待复核无人机")[klass]?:labels.getOrElse(klass){"目标"}
}
