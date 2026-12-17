package com.airia.drone.m3

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.KeyManager

/** Explicit detection -> tap a live box -> confirmation -> aircraft-side tracking. */
class VisualFollowActivity:AppCompatActivity(){
    private val main=Handler(Looper.getMainLooper())
    @Volatile private var alive=false
    @Volatile private var operation=0L
    private var ready=false
    private var detecting=false
    private var tracking=false
    private var pending=false
    private var selected=0L
    private var frame:VisualFrame?=null
    private var received=0L
    private var lastPoll=0L
    private var lastPing=0L
    private var pollPending=false
    private var lifecycle=0L
    private var reconHeading:Double?=null
    private var movingPersonSearch=false
    private var personSearchLimit=20.0
    private var personSearchSpeed=.3
    private var reconDirection=""
    private var reconSubmitted=false
    private var reconActive=false
    private var dialog:AlertDialog?=null
    private lateinit var video:TrackCameraView
    private lateinit var boxes:BoxOverlay
    private lateinit var message:TextView
    private lateinit var detect:Button
    private lateinit var goal:SeekBar
    private lateinit var speed:SeekBar
    private lateinit var settings:LinearLayout
    private val listener:(String)->Unit={line->onVisual(line)}
    private val ticker=object:Runnable{override fun run(){
        if(!alive)return
        boxes.invalidate()
        if((tracking||reconActive) && SystemClock.elapsedRealtime()-lastPing>=1000){
            lastPing=SystemClock.elapsedRealtime()
            request(M3TrackProtocol.Verb.FOLLOW_PING){}
        }
        if(SystemClock.elapsedRealtime()-lastPoll>=1000 && !pollPending){
            lastPoll=SystemClock.elapsedRealtime()
            if(!ready)checkCapabilities()
            pollPending=true
            request(M3TrackProtocol.Verb.FOLLOW_STAT){r->
                pollPending=false
                if(r is M3TrackProtocol.TrackResult.Ok){
                    val f=r.fields
                    if(f.size>=7){detecting=f[1]=="1";tracking=f[3]=="1";selected=f[4].toLongOrNull()?:0
                        if(detecting && f[2]=="1")pending=false
                        if(!detecting && f[5].isNotBlank())pending=false
                        if(f[2]=="0"&&f[5].isNotBlank())message.text="检测不可用：${error(f[5])}"
                        render()
                    }
                }
            }
        }
        main.postDelayed(this,200)
    }}
    private fun dp(v:Int)=(v*resources.displayMetrics.density+0.5f).toInt()
    private fun text(value:String)=TextView(this).apply{text=value;setTextColor(Color.WHITE);textSize=15f;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(10),dp(3),dp(10),dp(3))}
    private fun button(value:String,color:String,click:()->Unit)=Button(this).apply{text=value;isAllCaps=false;setTextColor(Color.WHITE);backgroundTintList=ColorStateList.valueOf(Color.parseColor(color));setOnClickListener{click()}}
    override fun onCreate(state:Bundle?){
        super.onCreate(state);Log.i("VisualFollow","PERSON_FOLLOW_UI_V1 latest route/voice baseline");window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        movingPersonSearch=intent.getBooleanExtra("person_search_v2",false)
        personSearchLimit=intent.getDoubleExtra("person_search_limit",20.0)
        personSearchSpeed=intent.getDoubleExtra("person_search_speed",.3)
        reconHeading=(if(movingPersonSearch)intent.getDoubleExtra("person_search_heading",-1.0) else intent.getIntExtra("voice_recon_heading",-1).toDouble()).takeIf{it.isFinite()&&it>=0&&it<360}
        reconDirection=intent.getStringExtra("voice_recon_direction").orEmpty()
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val root=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        video=TrackCameraView(this).apply{fill=false;source(ComponentIndexType.LEFT_OR_MAIN)}
        root.addView(video,FrameLayout.LayoutParams(-1,-1));boxes=BoxOverlay();root.addView(boxes,FrameLayout.LayoutParams(-1,-1))
        val top=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setBackgroundColor(0xdd172638.toInt());gravity=Gravity.CENTER_VERTICAL}
        top.addView(text("中科语翼 · 人员跟踪"),LinearLayout.LayoutParams(0,dp(46),1f))
        val options=button("参数","#355676"){settings.visibility=if(settings.visibility==View.VISIBLE)View.GONE else View.VISIBLE}
        top.addView(options,LinearLayout.LayoutParams(dp(85),dp(44)))
        top.addView(button("关闭","#526276"){finish()},LinearLayout.LayoutParams(dp(80),dp(44)))
        root.addView(top,FrameLayout.LayoutParams(-1,dp(46),Gravity.TOP))
        val bottom=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(0xdd172638.toInt())}
        message=text("连接后开启检测，点击目标框再确认跟踪")
        bottom.addView(message,LinearLayout.LayoutParams(-1,dp(34)))
        val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        detect=button("开启检测","#087bb8"){toggleDetection()}
        actions.addView(detect,LinearLayout.LayoutParams(dp(150),dp(48)))
        actions.addView(button("停止跟踪 · 悬停","#cc3154"){
            operation++;pollPending=false;reconActive=false;pending=false
            request(M3TrackProtocol.Verb.FOLLOW_STOP){r->message.text=if(r is M3TrackProtocol.TrackResult.Ok)"停止已提交，等待控制权交还确认" else resultText(r)}
        },LinearLayout.LayoutParams(dp(205),dp(48)))
        actions.addView(text("水平接近 · 保持高度 · 丢失最多3秒"),LinearLayout.LayoutParams(0,dp(48),1f));bottom.addView(actions)
        root.addView(bottom,FrameLayout.LayoutParams(-1,dp(82),Gravity.BOTTOM))
        settings=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(8),dp(12),dp(8));setBackgroundColor(0xee20324a.toInt());visibility=View.GONE}
        val prefs=getSharedPreferences("visual_follow",MODE_PRIVATE)
        val speedText=text("");speed=SeekBar(this).apply{max=18;progress=(prefs.getInt("speed",if(movingPersonSearch)5 else 10).coerceAtMost(if(movingPersonSearch)5 else 20)-2).coerceIn(0,18)}
        val goalText=text("");goal=SeekBar(this).apply{max=50;progress=(prefs.getInt("goal",35)-15).coerceIn(0,50)}
        fun changed(){speedText.text="水平速度上限：${"%.1f".format((speed.progress+2)/10f)} m/s";goalText.text="目标框高度达到画面 ${goal.progress+15}% 后悬停";prefs.edit().putInt("speed",speed.progress+2).putInt("goal",goal.progress+15).apply()}
        val seekListener=object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar?,p:Int,fromUser:Boolean){changed()};override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){}}
        speed.setOnSeekBarChangeListener(seekListener);goal.setOnSeekBarChangeListener(seekListener)
        settings.addView(speedText);settings.addView(speed);settings.addView(goalText);settings.addView(goal);settings.addView(text("框比例代表画面大小，不代表实际米数距离"));changed()
        root.addView(settings,FrameLayout.LayoutParams(dp(430),dp(220),Gravity.TOP or Gravity.RIGHT).apply{topMargin=dp(48)})
        setContentView(root);M3WidgetController.registerVisualListener(listener,true)
    }
    private fun checkCapabilities(){
        request(M3TrackProtocol.Verb.TRACK_CAPS){r->
            ready=r is M3TrackProtocol.TrackResult.Ok && "visual_follow_v1" in r.fields && "person_follow_v1" in r.fields
            if(!ready)message.text="请先部署配套目标跟踪PSDK"
            if(ready&&reconHeading!=null&&!reconSubmitted){
                reconSubmitted=true
                if(r is M3TrackProtocol.TrackResult.Ok && (if(movingPersonSearch) "person_search_follow_v2" in r.fields else "voice_recon_v1" in r.fields && "voice_recon_sweep_v2" in r.fields && "voice_recon_bearing_v3" in r.fields))startRecon()
                else message.text="妙算尚未部署语音侦察版本，未转向或跟踪"
            }
            render()
        }
    }
    override fun onResume(){super.onResume();alive=true;lifecycle++;pollPending=false;video.resume();main.post(ticker);checkCapabilities()}
    override fun onPause(){
        alive=false;lifecycle++;operation++;pollPending=false;dialog?.dismiss();dialog=null;main.removeCallbacksAndMessages(null)
        if(detecting||tracking||pending||reconActive)M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.FOLLOW_DETECT_STOP){_ -> }
        reconActive=false
        video.pause();super.onPause()
    }
    override fun onDestroy(){M3WidgetController.registerVisualListener(listener,false);video.close();super.onDestroy()}
    private fun request(verb:M3TrackProtocol.Verb,args:List<String> = emptyList(),cb:(M3TrackProtocol.TrackResult)->Unit){
        val token=operation;val session=lifecycle
        M3WidgetController.sendTrackRequest(verb,args,{alive&&operation==token&&lifecycle==session}){r->main.post{if(alive&&operation==token&&lifecycle==session)cb(r)}}
    }
    private fun toggleDetection(){
        if(!ready||pending)return
        if(detecting){operation++;pollPending=false;pending=true;request(M3TrackProtocol.Verb.FOLLOW_DETECT_STOP){r->pending=false;if(r !is M3TrackProtocol.TrackResult.Ok)message.text=resultText(r);render()};render();return}
        pending=true;render();message.text="正在切换广角并加载检测模型…"
        val token=operation
        val key=KeyTools.createKey(CameraKey.KeyCameraVideoStreamSource,ComponentIndexType.LEFT_OR_MAIN)
        try{KeyManager.getInstance().setValue(key,CameraVideoStreamSourceType.WIDE_CAMERA,object:CommonCallbacks.CompletionCallback{
            override fun onSuccess(){main.post{if(alive&&operation==token)request(M3TrackProtocol.Verb.FOLLOW_DETECT){r->if(r !is M3TrackProtocol.TrackResult.Ok){pending=false;message.text=resultText(r);render()}}}}
            override fun onFailure(e:IDJIError){main.post{if(alive&&operation==token){pending=false;message.text="无法确认广角图传：${e.description()}";render()}}}
        })}catch(e:Throwable){pending=false;message.text="相机切换失败：${e.message}";render()}
    }
    private fun startRecon(){
        val heading=reconHeading?:return
        pending=true;reconActive=true;render()
        message.text="语音侦察：转向${reconDirection}，云台平视；沿用当前跟踪参数"
        val token=operation;val session=lifecycle
        val key=KeyTools.createKey(CameraKey.KeyCameraVideoStreamSource,ComponentIndexType.LEFT_OR_MAIN)
        try{KeyManager.getInstance().setValue(key,CameraVideoStreamSourceType.WIDE_CAMERA,object:CommonCallbacks.CompletionCallback{
            override fun onSuccess(){main.post{
                if(!alive||operation!=token||lifecycle!=session)return@post
                val followArgs=listOf(heading.toString(),"%.1f".format(java.util.Locale.US,(speed.progress+2)/10f),
                    "%.2f".format(java.util.Locale.US,(goal.progress+15)/100f))
                val args=if(movingPersonSearch)listOf(heading.toString(),personSearchLimit.toString(),personSearchSpeed.toString(),followArgs[1],followArgs[2])else followArgs
                Log.i("VisualFollow","PERSON_SEARCH_V2 moving=$movingPersonSearch args=$args")
                request(if(movingPersonSearch)M3TrackProtocol.Verb.FOLLOW_RECON_V2 else M3TrackProtocol.Verb.FOLLOW_RECON,args){r->
                    if(r is M3TrackProtocol.TrackResult.Error||r===M3TrackProtocol.TrackResult.LinkDown){
                        pending=false;reconActive=false;message.text="侦察未执行：${resultText(r)}";render()
                    }else if(r !is M3TrackProtocol.TrackResult.Ok){if(movingPersonSearch){request(M3TrackProtocol.Verb.FOLLOW_STOP){};pending=false;reconActive=false;message.text="搜索受理回执超时，已请求停止，不自动重试"}else message.text="侦察回执未确认，正在核对机载状态"}
                }
            }}
            override fun onFailure(e:IDJIError){main.post{if(alive&&operation==token&&lifecycle==session){pending=false;reconActive=false;message.text="广角切换失败，侦察未执行：${e.description()}";render()}}}
        })}catch(e:Throwable){pending=false;reconActive=false;message.text="广角切换失败，侦察未执行：${e.message}";render()}
    }
    private fun render(){detect.isEnabled=ready&&!pending;detect.text=if(pending)"处理中…" else if(detecting)"关闭检测" else "开启检测";goal.isEnabled=!tracking;speed.isEnabled=!tracking;boxes.invalidate()}
    private fun fresh(f:VisualFrame)=SystemClock.elapsedRealtime()-received+f.age<=700
    private fun select(f:VisualFrame,b:VisualBox){
        if(!fresh(f)||pending||!detecting){message.text="目标框已过期，请重新点击";return}
        dialog?.dismiss()
        dialog=AlertDialog.Builder(this).setTitle("跟踪这个目标？").setMessage("${VisualFollowProtocol.label(b.klass)} #${b.id}\n开始后水平接近，达到设定框比例悬停并继续居中。")
            .setNegativeButton("否",null).setPositiveButton("是"){_,_->
                val current=frame
                if(current==null||current.epoch!=f.epoch||!fresh(current)||current.boxes.none{it.id==b.id&&it.klass==b.klass}){message.text="该目标已离开或画面过期，请重新选择";return@setPositiveButton}
                operation++;pollPending=false;selected=b.id
                request(M3TrackProtocol.Verb.FOLLOW_START,listOf(f.epoch.toString(),b.id.toString(),"%.1f".format(java.util.Locale.US,(speed.progress+2)/10f),"%.2f".format(java.util.Locale.US,(goal.progress+15)/100f))){r->if(r is M3TrackProtocol.TrackResult.Ok){tracking=true;message.text="跟踪已提交，等待飞机确认";render()}else message.text=resultText(r)}
            }.create().also{it.show()}
    }
    private fun onVisual(line:String){
        if(!alive)return
        if(line.startsWith("VDET,")){val f=VisualFollowProtocol.parse(line)?:return
            if(frame?.epoch!=f.epoch){dialog?.dismiss();selected=0}
            frame=f;received=SystemClock.elapsedRealtime();boxes.invalidate();return}
        val f=line.trim().split(',');val stage=f.getOrNull(2)?:return;val id=f.getOrNull(3)?.toLongOrNull()?:0
        val eventEpoch=f.getOrNull(4)?.toLongOrNull()
        if(!stage.startsWith("DETECT_")&&!stage.startsWith("RECON_")&&eventEpoch!=null&&eventEpoch!=0L&&frame?.epoch!=null&&eventEpoch!=frame?.epoch)return
        if(!stage.startsWith("DETECT_")&&id!=0L&&selected!=0L&&id!=selected)return
        when(stage){
            "DETECT_STARTING"->{pending=true;message.text="模型加载与图传启动中…"}
            "DETECT_READY"->{pending=false;detecting=true;message.text=if(reconActive)"正在${reconDirection}向搜索人物，连续稳定后自动锁定" else "检测已开启，点击目标框选择跟踪"}
            "DETECT_STOPPED"->{pending=false;detecting=false;tracking=false;reconActive=false;frame=null;selected=0;message.text="检测已关闭"}
            "DETECT_ERROR"->{pending=false;detecting=false;message.text="检测启动失败，请核对配套推理环境与模型"}
            "RECON_TURN"->{reconActive=true;pending=true;message.text="原地转向${reconDirection}，保持高度"}
            "RECON_AIM"->{reconActive=true;message.text="机头已转向，云台正在回到平视"}
            "RECON_VIDEO_WAIT"->{reconActive=true;message.text="等待新鲜广角画面，飞机保持悬停"}
            "RECON_ADVANCE"->{reconActive=true;message.text="沿${reconDirection}低速搜索人员，上限${personSearchLimit}米；发现候选人员先停稳确认"}
            "RECON_SEARCH"->{reconActive=true;message.text="平视搜索${reconDirection}向的人，10秒未找到后左右各30°搜索，最多30秒"}
            "RECON_SWEEP"->{reconActive=true;message.text="平视搜索：机头与云台在${reconDirection}左右各30°内转动，飞机保持原地"}
            "RECON_LOCKED"->{reconActive=false;pending=false;tracking=true;selected=id;message.text="已自动锁定人物 #$id，按当前参数开始跟踪"}
            "TRACKING"->{tracking=true;selected=id;message.text="正在跟踪 ${frame?.boxes?.firstOrNull{it.id==id}?.let{VisualFollowProtocol.label(it.klass)}?:"目标"} #$id"}
            "HOLD"->{tracking=true;selected=id;message.text="已达到设定画面比例：悬停并居中跟踪"}
            "COAST"->{tracking=true;message.text="目标暂时丢失：低速沿最后方向前进，最多3秒"}
            "STOPPED"->{tracking=false;pending=false;reconActive=false;selected=0;message.text="跟踪已停止"}
            else->{tracking=false;pending=false;reconActive=false;selected=0;message.text="跟踪结束：${error(stage)}"}
        };render()
    }
    private fun resultText(r:M3TrackProtocol.TrackResult)=when(r){is M3TrackProtocol.TrackResult.Error->error(r.code);else->"请求未确认，请检查MOP连接与飞机状态"}
    private fun error(code:String)=when(code){
        "target_lost"->if(movingPersonSearch)"人员画面过期或丢失，已停止跟随" else "目标丢失超过3秒，已结束跟踪并悬停"
        "recon_search_limit","recon_search_timeout"->"搜索距离或时间已达上限，未确认人员，任务停止"
        "video_stale","video_not_ready"->"视频画面不可用，未继续前进"
        "navigation_invalid"->"定位/速度遥测无效，需有效Float或FIX，任务停止"
        "follow_range_limit"->"超出本次人员跟踪100米活动范围，任务停止"
        "recon_camera_alignment"->"云台未对准搜索方向，未继续前进"
        "target_stale"->"目标已过期，请重新选择"
        "notinair"->"请起飞后再开始目标跟踪"
        "follow_not_ready","backend_or_engine","inference_unavailable"->"检测模型未就绪，请先运行妙算配套推理环境部署脚本"
        "authority","gimbal_authority"->"控制权已改变，请检查遥控接管或云台控制"
        "link_lost"->"控制链路超时，已结束跟踪"
        "telemetry","gimbal_telemetry"->"飞机或云台数据不可用"
        "busy"->"航线任务正在执行，请先停止航线再开启人员跟踪"
        "recon_not_found"->"30秒内未找到稳定人物，已结束搜索并悬停"
        "recon_heading_timeout"->"机头未完成转向，已结束侦察并悬停"
        "recon_detection_failed"->"广角检测启动失败，已结束侦察并悬停"
        "control_release_failed","control_release_unconfirmed"->"跟踪已结束，控制权交还未确认，请检查遥控状态"
        else->code
    }
    private inner class BoxOverlay:View(this@VisualFollowActivity){
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeWidth=dp(2).toFloat();textSize=dp(16).toFloat()}
        override fun onDraw(c:Canvas){super.onDraw(c);val f=frame?:return;if(!fresh(f))return
            val rect=VideoRect.fit(width.toFloat(),height.toFloat(),f.width,f.height)?:return
            for(b in f.boxes){val r=rect.box(b);paint.color=if(b.id==selected)Color.YELLOW else Color.CYAN;paint.style=Paint.Style.STROKE;c.drawRect(r[0],r[1],r[2],r[3],paint);paint.style=Paint.Style.FILL;c.drawText("${VisualFollowProtocol.label(b.klass)} #${b.id} ${b.confidence}%",r[0],maxOf(dp(20).toFloat(),r[1]-dp(4)),paint)}
        }
        override fun onTouchEvent(e:MotionEvent):Boolean{if(e.action==MotionEvent.ACTION_UP){performClick();val f=frame?:return true;val rect=VideoRect.fit(width.toFloat(),height.toFloat(),f.width,f.height)?:return true;VisualFollowProtocol.hit(f,rect,e.x,e.y)?.let{select(f,it)}};return true}
        override fun performClick():Boolean{super.performClick();return true}
    }
}
