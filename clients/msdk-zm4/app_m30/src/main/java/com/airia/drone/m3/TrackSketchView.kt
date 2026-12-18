package com.airia.drone.m3

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import kotlin.math.*

/** Always visible north-up local coordinates. Both lines use actual coordinates in metres. */
class TrackSketchView @JvmOverloads constructor(context: Context,attrs: AttributeSet?=null):View(context,attrs) {
    var points: List<M3TrackProtocol.TrackPoint> = emptyList()
    var trace: List<M3TrackProtocol.TracePoint> = emptyList()
    var aircraft: M3TrackProtocol.Navigation? = null
    var target=0
    var showTrace=true
    var home:Pair<Double,Double>?=null
    var onPointSelected:((Int)->Unit)?=null
    private var zoom=1f
    private var panX=0f
    private var panY=0f
    private var lastX=0f
    private var lastY=0f
    private var downX=0f
    private var downY=0f
    private var moved=false
    private var fixedBounds:DoubleArray?=null
    private var currentBounds:DoubleArray?=null
    private var drawnPoints=emptyList<Pair<Int,PointF>>()
    private val pinch=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScaleBegin(detector:ScaleGestureDetector):Boolean{freezeBounds();moved=true;return true}
        override fun onScale(detector:ScaleGestureDetector):Boolean{
            val previous=zoom;zoom=(zoom*detector.scaleFactor).coerceIn(0.5f,30f)
            val factor=zoom/previous
            panX=detector.focusX-width/2f-(detector.focusX-width/2f-panX)*factor
            val centerY=height/2f+2*resources.displayMetrics.density
            panY=detector.focusY-centerY-(detector.focusY-centerY-panY)*factor
            invalidate();return true
        }
    })
    private fun freezeBounds(){if(fixedBounds==null)fixedBounds=currentBounds?.copyOf()}
    fun fitAll(){zoom=1f;panX=0f;panY=0f;fixedBounds=null;invalidate()}
    override fun onTouchEvent(event:MotionEvent):Boolean{
        pinch.onTouchEvent(event)
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{lastX=event.x;lastY=event.y;downX=event.x;downY=event.y;moved=false;parent?.requestDisallowInterceptTouchEvent(true)}
            MotionEvent.ACTION_MOVE->{if(event.pointerCount==1 && !pinch.isInProgress){
                if(hypot(event.x-downX,event.y-downY)>10*resources.displayMetrics.density)moved=true
                if(moved){freezeBounds();panX+=event.x-lastX;panY+=event.y-lastY;invalidate()}
                lastX=event.x;lastY=event.y
            }}
            MotionEvent.ACTION_UP->{if(!moved){
                val point=drawnPoints.minByOrNull{hypot(it.second.x-event.x,it.second.y-event.y)}
                if(point!=null && hypot(point.second.x-event.x,point.second.y-event.y)<24*resources.displayMetrics.density)onPointSelected?.invoke(point.first)
                performClick()
            };parent?.requestDisallowInterceptTouchEvent(false)}
            MotionEvent.ACTION_CANCEL->parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG)
    private val cyan=Color.rgb(45,197,255)
    private val actualRed=Color.rgb(255,65,72)
    private val gold=Color.rgb(255,204,60)
    override fun onDraw(c:Canvas) {
        super.onDraw(c);drawnPoints=emptyList();c.drawColor(Color.rgb(16,33,55))
        val density=resources.displayMetrics.density
        fun text(s:String,x:Float,y:Float,color:Int=Color.LTGRAY) {
            pen.style=Paint.Style.FILL;pen.color=color;pen.textSize=12*density;c.drawText(s,x,y,pen)
        }
        text("北 ↑  蓝：计划  红：实飞  金框：拍照",12*density,22*density)
        val originLat=points.firstOrNull()?.lat ?: trace.firstOrNull()?.lat ?: aircraft?.takeIf { it.gpsReady }?.lat
        val originLon=points.firstOrNull()?.lon ?: trace.firstOrNull()?.lon ?: aircraft?.takeIf { it.gpsReady }?.lon
        if (originLat==null || originLon==null) {text("尚无航点 · 点击下方“记录航点”",16*density,height/2f);return}
        fun xy(lat:Double,lon:Double)=TrackLiveModel.offset(lat,lon,originLat,originLon)
        val planned=points.map { xy(it.lat,it.lon) }
        val actual=if(showTrace) trace.map { xy(it.lat,it.lon) } else emptyList()
        val plane=aircraft?.takeIf { it.fresh && M3TrackProtocol.validCoordinates(it.lat,it.lon) }?.let { xy(it.lat,it.lon) }
        val groundHome=home?.let{xy(it.first,it.second)}
        val all=planned+actual+listOfNotNull(plane,groundHome)
        if(all.isEmpty())return
        val dynamic=doubleArrayOf(all.minOf{it.first},all.maxOf{it.first},all.minOf{it.second},all.maxOf{it.second})
        currentBounds=dynamic
        val bounds=fixedBounds ?: dynamic
        val left=bounds[0];val right=bounds[1];val down=bounds[2];val up=bounds[3]
        val margin=42*density;val top=46*density
        val scale=min((width-2*margin).coerceAtLeast(1f)/max(right-left,2.0),
            (height-top-margin).coerceAtLeast(1f)/max(up-down,2.0))
        fun screen(p:Pair<Double,Double>)=PointF((width/2+(p.first-(left+right)/2)*scale*zoom+panX).toFloat(),
            ((height+top-margin)/2-(p.second-(up+down)/2)*scale*zoom+panY).toFloat())
        pen.color=Color.rgb(36,57,78);pen.strokeWidth=density
        for(i in 1..4){c.drawLine(width*i/5f,top,width*i/5f,height-margin,pen);c.drawLine(margin,top+(height-top-margin)*i/5f,width-margin,top+(height-top-margin)*i/5f,pen)}
        val plan=planned.map(::screen);drawnPoints=plan.mapIndexed{i,p->points[i].idx to p};pen.color=cyan;pen.strokeWidth=3*density
        for(i in 1 until plan.size)c.drawLine(plan[i-1].x,plan[i-1].y,plan[i].x,plan[i].y,pen)
        // Dashed approach from execution start to P1 is planned, never an actual-track substitute.
        if(showTrace && actual.isNotEmpty() && plan.isNotEmpty()) {
            pen.pathEffect=DashPathEffect(floatArrayOf(5*density,5*density),0f)
            val a=screen(actual.first());c.drawLine(a.x,a.y,plan.first().x,plan.first().y,pen);pen.pathEffect=null
        }
        if(showTrace) {
            pen.strokeWidth=2.5f*density
            for(i in 1 until actual.size) if(TrackLiveModel.joins(trace[i-1],trace[i])) {
                pen.color=actualRed
                val a=screen(actual[i-1]);val b=screen(actual[i]);c.drawLine(a.x,a.y,b.x,b.y,pen)
            }
        }
        for((i,p) in plan.withIndex()) {
            val v=points[i];pen.style=Paint.Style.FILL;pen.color=if(v.takePhoto)gold else cyan
            c.drawCircle(p.x,p.y,5*density,pen)
            if(v.takePhoto || v.idx==target) {
                pen.style=Paint.Style.STROKE;pen.strokeWidth=2*density
                if(v.takePhoto)c.drawRect(p.x-9*density,p.y-9*density,p.x+9*density,p.y+9*density,pen)
                else c.drawCircle(p.x,p.y,9*density,pen)
                pen.style=Paint.Style.FILL
            }
            text("P${v.idx}"+(if(v.takePhoto)" 拍" else ""),p.x+8*density,p.y-9*density,if(v.takePhoto)gold else cyan)
        }
        plane?.let {
            val p=screen(it);pen.color=Color.WHITE;pen.style=Paint.Style.FILL
            c.save();c.rotate((aircraft?.yaw ?: 0.0).toFloat(),p.x,p.y)
            val path=Path();path.moveTo(p.x,p.y-10*density);path.lineTo(p.x-6*density,p.y+7*density);path.lineTo(p.x,p.y+3*density);path.lineTo(p.x+6*density,p.y+7*density);path.close();c.drawPath(path,pen);c.restore()
        }
        groundHome?.let{val p=screen(it);pen.color=gold;pen.style=Paint.Style.STROKE;pen.strokeWidth=2*density
            c.drawCircle(p.x,p.y,10*density,pen);text("H 起飞点",p.x+12*density,p.y-10*density,gold)}
        val metres=20*density/(scale*zoom)
        text("比例尺 ${"%.1f".format(metres)} m  ━━",12*density,height-12*density)
    }
}
