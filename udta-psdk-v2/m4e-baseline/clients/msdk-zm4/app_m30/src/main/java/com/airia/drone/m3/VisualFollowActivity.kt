package com.airia.drone.m3

import android.content.res.ColorStateList
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.RemoteControllerKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightcontroller.RemoteControllerFlightMode
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.KeyManager

/** Explicit detection -> tap a live box -> confirmation -> aircraft-side tracking. */
class VisualFollowActivity:AppCompatActivity(){
    private val main=Handler(Looper.getMainLooper())
    @Volatile private var alive=false
    @Volatile private var operation=0L
    private var manualPhoto=false
    private var manualLimit=20.0
    private var manualNavigation=0
    private var externalTask=false
    private var manualDrawing=false
    private var region:List<String>?=null
    private var regionAt=0L
    private var regionCandidate=false
    private var drawStart:Pair<Float,Float>?=null
    private var drawEnd:Pair<Float,Float>?=null
    private var ready=false
    private val udtaAuthorization = UdtaTapAuthorization()
    private var udtaAuthorizing = false
    private var udtaHealthPending = false
    private var udtaAcceptedAt = 0L
    private var udtaLimit = 15
    private lateinit var udtaLimitButton: Button
    private var lastUdtaHealthAt = 0L
    private lateinit var udtaAuthorizeButton: Button
    private val udtaNative: Boolean get() = "udta_native_follow_v1" in caps
    private val udtaAvailable: Boolean get() = udtaNative || "udta_person_follow_v1" in caps
    private var udtaSelectPending = false
    private fun udtaPercent(klass: Int): Int = when (klass) {
        0 -> udtaLimit
        else -> getSharedPreferences("visual_follow", MODE_PRIVATE)
            .getInt(if (klass == 80) "udta_uav_stop_percent" else "udta_vehicle_stop_percent",
                if (klass == 80) 5 else 12)
    }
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
    private var personSearchSpeed=1.0
    private var reconDirection=""
    private var reconSubmitted=false
    private var reconActive=false
    private var caps:List<String> = emptyList()
    // 主页面点框进入: 检测就绪后自动对该目标发 FOLLOW_START(跟踪中点选即换目标)。
    private var autoEpoch=0L
    private var autoId=0L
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
        updateUdtaHealth()
        if((tracking||reconActive||manualPhoto) && SystemClock.elapsedRealtime()-lastPing>=1000){
            lastPing=SystemClock.elapsedRealtime()
            request(M3TrackProtocol.Verb.FOLLOW_PING){}
            if(manualPhoto)request(M3TrackProtocol.Verb.BOX_STAT){r->if(r is M3TrackProtocol.TrackResult.Ok&&r.fields.getOrNull(1) in listOf("SUCCESS","NOT_FOUND","FAILED","STOPPED","IDLE")){manualPhoto=false;tracking=false}}
        }
        if(SystemClock.elapsedRealtime()-lastPoll>=1000 && !pollPending){
            lastPoll=SystemClock.elapsedRealtime()
            if(!ready)checkCapabilities()
            pollPending=true
            request(M3TrackProtocol.Verb.FOLLOW_STAT){r->
                pollPending=false
                if(r is M3TrackProtocol.TrackResult.Ok){
                    val f=r.fields
                    if(f.size>=7){detecting=f[1]=="1";tracking=f[3]=="1"
                        selected=udtaAuthorization.current?.id ?: (f[4].toLongOrNull()?:0)
                        if(detecting && f[2]=="1" && !udtaAuthorizing)pending=false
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
        super.onCreate(state);externalTask=intent.getBooleanExtra("external_task",false);Log.i("VisualFollow","PERSON_FOLLOW_UI_V1 latest route/voice baseline");window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        manualLimit=intent.getDoubleExtra("task_limit",20.0)
        manualNavigation=intent.getIntExtra("task_navigation",0)
        movingPersonSearch=intent.getBooleanExtra("person_search_v2",false)
        personSearchLimit=intent.getDoubleExtra("person_search_limit",20.0)
        personSearchSpeed=intent.getDoubleExtra("person_search_speed",1.0)
        reconHeading=(if(movingPersonSearch)intent.getDoubleExtra("person_search_heading",-1.0) else intent.getIntExtra("voice_recon_heading",-1).toDouble()).takeIf{it.isFinite()&&it>=0&&it<360}
        reconDirection=intent.getStringExtra("voice_recon_direction").orEmpty()
        autoEpoch=intent.getLongExtra("follow_epoch",0L)
        autoId=intent.getLongExtra("follow_id",0L)
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val root=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        video=TrackCameraView(this).apply{fill=false;source(ComponentIndexType.LEFT_OR_MAIN)}
        root.addView(video,FrameLayout.LayoutParams(-1,-1));boxes=BoxOverlay();root.addView(boxes,FrameLayout.LayoutParams(-1,-1))
        val top=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setBackgroundColor(0xdd172638.toInt());gravity=Gravity.CENTER_VERTICAL}
        top.addView(text("中科语翼 · 视觉任务与手选目标"),LinearLayout.LayoutParams(0,dp(46),1f))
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
        udtaAuthorizeButton = button("授权 UDTA 平飞", "#087bb8") { confirmUdta() }
        udtaAuthorizeButton.visibility = View.GONE
        actions.addView(udtaAuthorizeButton, LinearLayout.LayoutParams(dp(158), dp(48)))
        udtaLimit = getSharedPreferences("visual_follow", MODE_PRIVATE)
            .getInt("udta_person_stop_percent", 15).coerceIn(1, 90)
        udtaLimitButton = button("停止框高 ${udtaLimit}%", "#355676") { editUdtaLimit() }
        udtaLimitButton.visibility = View.GONE
        actions.addView(udtaLimitButton, LinearLayout.LayoutParams(dp(135), dp(48)))
        actions.addView(button("停止跟踪 · 悬停","#cc3154"){
            udtaSelectPending = false
            udtaAuthorization.clear()
            udtaAcceptedAt = 0L
            udtaHealthPending = false
            udtaAuthorizing = false
            operation++;pollPending=false;reconActive=false;pending=false
            manualPhoto=false;request(M3TrackProtocol.Verb.BOX_STOP){}
            request(M3TrackProtocol.Verb.FOLLOW_STOP){r->message.text=if(r is M3TrackProtocol.TrackResult.Ok)"停止已提交，等待控制权交还确认" else resultText(r)}
        },LinearLayout.LayoutParams(dp(205),dp(48)))
        actions.addView(button("暂停并框选","#355676"){
            // Selection is vision-only; native rejects ROI_SET while any flight worker is active.
            operation++;pending=false;reconActive=false;tracking=false
            request(M3TrackProtocol.Verb.BOX_STOP){
                request(M3TrackProtocol.Verb.FOLLOW_STOP){
                    request(M3TrackProtocol.Verb.FOLLOW_DETECT){r->
                        if(r is M3TrackProtocol.TrackResult.Ok){manualDrawing=true;regionCandidate=false;message.text="拖动框选区域；等待跟踪框稳定后再确认接近。未开始飞行。"}
                        else message.text=resultText(r)
                    }
                }
            }
        },LinearLayout.LayoutParams(dp(150),dp(48)))
        actions.addView(button("确认接近","#087bb8"){confirmRegion()},LinearLayout.LayoutParams(dp(125),dp(48)))
        actions.addView(button("接近并俯拍","#355676"){confirmRegion(true)},LinearLayout.LayoutParams(dp(135),dp(48)))
        bottom.addView(actions)
        root.addView(bottom,FrameLayout.LayoutParams(-1,dp(82),Gravity.BOTTOM))
        settings=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(8),dp(12),dp(8));setBackgroundColor(0xee20324a.toInt());visibility=View.GONE}
        val prefs=getSharedPreferences("visual_follow",MODE_PRIVATE)
        val speedText=text("");speed=SeekBar(this).apply{max=18;progress=((if(externalTask)(intent.getDoubleExtra("task_speed",1.0)*10).toInt() else prefs.getInt("speed",10)).coerceAtMost(20)-2).coerceIn(0,18)}
        val goalText=text("");goal=SeekBar(this).apply{max=50;progress=((if(externalTask)(intent.getDoubleExtra("task_goal",.35)*100).toInt() else prefs.getInt("goal",35))-15).coerceIn(0,50)}
        fun changed(){speedText.text="水平速度上限：${"%.1f".format((speed.progress+2)/10f)} m/s";goalText.text="目标框高度达到画面 ${goal.progress+15}% 后悬停";prefs.edit().putInt("speed",speed.progress+2).putInt("goal",goal.progress+15).apply()}
        val seekListener=object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar?,p:Int,fromUser:Boolean){changed()};override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){}}
        speed.setOnSeekBarChangeListener(seekListener);goal.setOnSeekBarChangeListener(seekListener)
        settings.addView(button("应用当前速度","#355676"){request(M3TrackProtocol.Verb.TASK_SPEED,listOf(((speed.progress+2)/10f).toString())){r->message.text=if(r is M3TrackProtocol.TrackResult.Ok)"机载已确认速度更新" else resultText(r)}});
        settings.addView(speedText);settings.addView(speed);settings.addView(goalText);settings.addView(goal);settings.addView(text("框比例代表画面大小，不代表实际米数距离"));changed()
        // 方位搜人: 转向指定方位角→平视搜索→锁定第一个稳定人员自动跟踪;
        // 搜索与跟踪期间画面框出所有人, 点其他框即切换跟踪目标。
        val headingRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        val headingInput=EditText(this).apply{hint="方位角0~359";inputType=InputType.TYPE_CLASS_NUMBER;setTextColor(Color.WHITE);setHintTextColor(Color.GRAY);textSize=15f;setText(prefs.getInt("recon_heading",120).toString())}
        headingRow.addView(headingInput,LinearLayout.LayoutParams(0,dp(48),1f))
        headingRow.addView(button("方位搜人","#087bb8"){
            val h=headingInput.text.toString().trim().toIntOrNull()
            if(h==null||h<0||h>=360){message.text="请输入0~359的方位角";return@button}
            if(!ready){message.text="请先等待载荷能力核对完成";return@button}
            if("voice_recon_v1" !in caps){message.text="妙算尚未部署方位侦察版本";return@button}
            if(tracking||reconActive||pending){message.text="跟踪或搜索进行中，请先停止再发起方位搜人";return@button}
            prefs.edit().putInt("recon_heading",h).apply()
            reconHeading=h.toDouble();reconDirection="${h}°方位";movingPersonSearch=false;reconSubmitted=true
            startRecon()
        },LinearLayout.LayoutParams(dp(120),dp(48)))
        settings.addView(headingRow)
        root.addView(settings,FrameLayout.LayoutParams(dp(430),dp(300),Gravity.TOP or Gravity.RIGHT).apply{topMargin=dp(48)})
        setContentView(root);if(autoId!=0L)message.text="正在接管目标 #$autoId，等待检测就绪…";M3WidgetController.registerVisualListener(listener,true)
    }
    private fun checkCapabilities(){
        request(M3TrackProtocol.Verb.TRACK_CAPS){r->
            ready=r is M3TrackProtocol.TrackResult.Ok && "visual_follow_v1" in r.fields && "person_follow_v1" in r.fields
            caps=if(r is M3TrackProtocol.TrackResult.Ok)r.fields else emptyList()
            if(!ready)message.text="请先部署配套目标跟踪PSDK"
            if(ready&&!udtaNative&&reconHeading!=null&&!reconSubmitted){
                reconSubmitted=true
                if(r is M3TrackProtocol.TrackResult.Ok && (if(movingPersonSearch) "person_search_follow_v2" in r.fields else "voice_recon_v1" in r.fields && "voice_recon_sweep_v2" in r.fields && "voice_recon_bearing_v3" in r.fields))startRecon()
                else message.text="妙算尚未部署语音侦察版本，未转向或跟踪"
            }
            render()
        }
    }
    override fun onNewIntent(value:Intent){super.onNewIntent(value);setIntent(value);externalTask=value.getBooleanExtra("external_task",externalTask);if(externalTask){manualLimit=value.getDoubleExtra("task_limit",20.0);manualNavigation=value.getIntExtra("task_navigation",0);speed.progress=((value.getDoubleExtra("task_speed",1.0)*10).toInt()-2).coerceIn(0,18);goal.progress=((value.getDoubleExtra("task_goal",.35)*100).toInt()-15).coerceIn(0,50)}}
    override fun onResume(){super.onResume();alive=true;lifecycle++;pollPending=false;video.resume();main.post(ticker);checkCapabilities()}
    override fun onPause(){
        val stopUdta = udtaAvailable && (udtaAuthorizing || pending || tracking ||
            udtaAcceptedAt != 0L || udtaAuthorization.current != null || udtaSelectPending)
        udtaSelectPending = false
        udtaAuthorization.clear()
        udtaAuthorizing = false
        udtaHealthPending = false
        udtaAcceptedAt = 0L
        alive=false;lifecycle++;operation++;pollPending=false;dialog?.dismiss();dialog=null;main.removeCallbacksAndMessages(null)
        if (stopUdta) M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.FOLLOW_STOP) { _ -> }
        if(manualPhoto&&!externalTask)M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.BOX_STOP){_ -> }
        if(!externalTask&&(detecting||tracking||pending||reconActive))M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.FOLLOW_DETECT_STOP){_ -> }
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
        message.text="侦察：转向${reconDirection}，云台平视；沿用当前跟踪参数"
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
    private fun render(){
        udtaAuthorizeButton.visibility = if (udtaAvailable) View.VISIBLE else View.GONE
        udtaLimitButton.visibility = udtaAuthorizeButton.visibility
        if (udtaNative) udtaLimitButton.text = "停止比例"
        val selection = udtaAuthorization.current
        udtaLimitButton.isEnabled = !tracking && !pending && !udtaAuthorizing && !udtaSelectPending
        udtaAuthorizeButton.isEnabled = udtaAvailable && ready && detecting && !pending && !udtaAuthorizing &&
            !udtaSelectPending && !tracking && !reconActive && selection != null &&
            (!udtaNative || frame?.let { current ->
                current.nativeSelected == selection.id && frameAgeMs(current) in 0L..450L &&
                    current.boxes.any { it.id == selection.id && it.klass == selection.klass }
            } == true)
        detect.isEnabled=ready&&!pending;detect.text=if(pending)"处理中…" else if(detecting)"关闭检测" else "开启检测";goal.isEnabled=!tracking;speed.isEnabled=true;boxes.invalidate()}
    private fun fresh(f:VisualFrame)=SystemClock.elapsedRealtime()-received+f.age<=700
    /** 主页面点框进入后的自动接管: 等检测就绪且目标仍在画面, 再发 FOLLOW_START。
     *  机载 FOLLOW_START 不拒绝跟踪中的请求: 旧任务让位、新目标无缝续跟。 */
    private fun maybeAutoStart(f:VisualFrame){
        if(autoId==0L||!ready||!detecting||pending||!fresh(f))return
        if(f.epoch!=autoEpoch){autoId=0L;autoEpoch=0L;message.text="检测流已切换，请重新点选目标";return}
        val b=f.boxes.firstOrNull{it.id==autoId&&(udtaNative||it.klass==0)}?:return
        if(udtaNative && f.nativeSelected!=b.id)return
        autoId=0L;autoEpoch=0L
        if (udtaNative) {
            if (udtaAuthorization.select(f,b,udtaPercent(b.klass),frameAgeMs(f)) != null) {
                selected=b.id
                message.text="已锁定 ${VisualFollowProtocol.label(b.klass)} #${b.id}，请确认授权"
                render()
            }
            return
        }
        if (udtaAvailable) {
            selectUdta(f, b)
            return
        }
        operation++;pollPending=false;selected=b.id;pending=true;render()
        request(M3TrackProtocol.Verb.FOLLOW_START,listOf(f.epoch.toString(),b.id.toString(),"%.1f".format(java.util.Locale.US,(speed.progress+2)/10f),"%.2f".format(java.util.Locale.US,(goal.progress+15)/100f))){r->
            pending=false
            if(r is M3TrackProtocol.TrackResult.Ok){tracking=true;message.text="已接管目标 #${b.id}，等待飞机确认";render()}
            else{message.text=resultText(r);render()}
        }
    }
    private fun select(f:VisualFrame,b:VisualBox){
        if (udtaAvailable) {
            selectUdta(f, b)
            return
        }
        if(!fresh(f)||pending||!detecting){message.text="目标框已过期，请重新点击";return}
        dialog?.dismiss()
        dialog=AlertDialog.Builder(this).setTitle(if(tracking||reconActive)"切换跟踪到这个目标？" else "跟踪这个目标？").setMessage("${VisualFollowProtocol.label(b.klass)} #${b.id}\n"+if(tracking||reconActive)"立即切换到该目标继续跟踪，参数不变。" else "开始后水平接近，达到设定框比例悬停并继续居中。")
            .setNegativeButton("否",null).setPositiveButton("是"){_,_->
                val current=frame
                if(current==null||current.epoch!=f.epoch||!fresh(current)||current.boxes.none{it.id==b.id&&it.klass==b.klass}){message.text="该目标已离开或画面过期，请重新选择";return@setPositiveButton}
                operation++;pollPending=false;selected=b.id
                request(M3TrackProtocol.Verb.FOLLOW_START,listOf(f.epoch.toString(),b.id.toString(),"%.1f".format(java.util.Locale.US,(speed.progress+2)/10f),"%.2f".format(java.util.Locale.US,(goal.progress+15)/100f))){r->if(r is M3TrackProtocol.TrackResult.Ok){tracking=true;message.text="跟踪已提交，等待飞机确认";render()}else message.text=resultText(r)}
            }.create().also{it.show()}
    }
    private fun editUdtaLimit() {
        if (tracking || pending || udtaAuthorizing) return
        val prefs = getSharedPreferences("visual_follow", MODE_PRIVATE)
        val kinds = if (udtaNative) listOf(0, 2, 80) else listOf(0)
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val labels = mapOf(0 to "人员框高", 2 to "车辆框宽或高", 80 to "无人机框长边")
        val inputs = kinds.associateWith { klass ->
            form.addView(TextView(this).apply { text = labels.getValue(klass) })
            EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(udtaPercent(klass).toString())
                form.addView(this)
            }
        }
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this)
            .setTitle("停止比例（1–90%）")
            .setView(form)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val values = inputs.mapValues { it.value.text.toString().toIntOrNull() ?: 0 }
                if (values.values.any { it !in 1..90 }) {
                    message.text = "请输入 1 到 90"
                    return@setPositiveButton
                }
                udtaLimit = values.getValue(0)
                val edit = prefs.edit().putInt("udta_person_stop_percent", udtaLimit)
                values[2]?.let { edit.putInt("udta_vehicle_stop_percent", it) }
                values[80]?.let { edit.putInt("udta_uav_stop_percent", it) }
                edit.apply()
                udtaLimitButton.text = if (udtaNative) "停止比例" else "停止框高 ${udtaLimit}%"
                if (udtaNative && udtaAuthorization.current != null) {
                    request(M3TrackProtocol.Verb.FOLLOW_STOP) {}
                }
                udtaAuthorization.clear()
                selected = 0L
                message.text = "停止框高已更新，请重新点选"
                render()
            }.create().also { it.show() }
    }

    private fun selectUdta(frame: VisualFrame, target: VisualBox) {
        if (!ready || !detecting || pending || udtaSelectPending || tracking || reconActive || manualPhoto) {
            message.text = "请先结束当前任务，等待检测就绪"
            return
        }
        dialog?.dismiss()
        if (udtaNative && frame.nativeSelected != 0L) {
            message.text = "请先停止当前跟踪，再重新点选"
            return
        }
        if (target.klass == VisualFollowProtocol.UAV_REVIEW) {
            if (udtaNative) reviewUav(frame, target)
            return
        }
        val candidate = udtaAuthorization.select(frame, target, udtaPercent(target.klass), frameAgeMs(frame))
        if (candidate == null) {
            selected = 0L
            message.text = "目标框已过期，请重新点选"
        } else {
            selected = candidate.id
            if (udtaNative) {
                udtaSelectPending = true
                message.text = "正在锁定 ${VisualFollowProtocol.label(candidate.klass)} #${candidate.id}"
                request(M3TrackProtocol.Verb.UDTA_SELECT, listOf(candidate.epoch.toString(),
                    candidate.id.toString(), candidate.klass.toString())) { result ->
                    udtaSelectPending = false
                    if (result is M3TrackProtocol.TrackResult.Ok) {
                        message.text = "已锁定 #${candidate.id}，请确认授权"
                    } else {
                        udtaAuthorization.clear()
                        selected = 0L
                        message.text = resultText(result)
                    }
                    render()
                }
            } else {
                message.text = "已点选 #${candidate.id}，确认授权前保持当前飞行状态"
            }
        }
        render()
    }

    private fun reviewUav(source: VisualFrame, target: VisualBox) {
        val age = frameAgeMs(source)
        if (age !in 0L..500L) {
            message.text = "候选画面已更新，请重新点选"
            return
        }
        val token = operation
        val deadline = SystemClock.elapsedRealtime() + (8000L - age)
        val edge = 96
        val pixels = IntArray(edge * edge)
        val args = listOf(source.epoch.toString(), target.id.toString())
        fun current() = alive && operation == token && detecting && !tracking &&
            frame?.epoch == source.epoch && SystemClock.elapsedRealtime() < deadline
        fun finish(text: String) {
            udtaSelectPending = false
            message.text = text
            render()
        }
        fun showReview() {
            val preview = ImageView(this).apply {
                setImageBitmap(Bitmap.createBitmap(pixels, edge, edge, Bitmap.Config.ARGB_8888))
                scaleType = ImageView.ScaleType.FIT_CENTER
                minimumHeight = dp(192)
                contentDescription = "无人机候选的原始冻结画面"
            }
            var confirming = false
            dialog = AlertDialog.Builder(this)
                .setTitle("核对冻结画面")
                .setMessage("请核对橙框里的目标。确认后开始图像跟踪，自动平移需要另行授权。")
                .setView(preview)
                .setNegativeButton("取消", null)
                .setPositiveButton("确认为无人机") { _, _ ->
                    if (!current()) {
                        finish("冻结画面已过期，请重新点选")
                        return@setPositiveButton
                    }
                    confirming = true
                    request(M3TrackProtocol.Verb.UDTA_REVIEW_CONFIRM, args) { accepted ->
                        if (accepted is M3TrackProtocol.TrackResult.Ok && accepted.fields.firstOrNull() == args[1]) {
                            autoEpoch = source.epoch
                            autoId = target.id
                            finish("已确认候选，等待当前帧锁定")
                            frame?.let(::maybeAutoStart)
                        } else {
                            finish("候选复核已过期，请重新点选")
                        }
                    }
                }.create().also {
                    it.setOnDismissListener { if (!confirming && alive && operation == token) finish("已关闭候选复核") }
                    it.show()
                }
        }
        fun read(part: Int) {
            if (!current()) {
                finish("冻结画面已过期，请重新点选")
                return
            }
            request(M3TrackProtocol.Verb.UDTA_REVIEW, args + part.toString()) { reply ->
                val fields = (reply as? M3TrackProtocol.TrackResult.Ok)?.fields
                val hex = fields?.getOrNull(3)
                if (!current() || fields?.size != 4 || fields[0] != "UDTA_IMG" ||
                    fields[1] != args[1] || fields[2] != part.toString() || hex?.length != 2048) {
                    finish("冻结画面未取回，请重新点选")
                    return@request
                }
                for (i in 0 until 1024) {
                    val hi = hex[2*i].digitToIntOrNull(16)
                    val lo = hex[2*i+1].digitToIntOrNull(16)
                    if (hi == null || lo == null) {
                        finish("冻结画面数据无效，请重新点选")
                        return@request
                    }
                    val value = hi*16 + lo
                    pixels[part*1024+i] = Color.rgb((value shr 5)*255/7, ((value shr 2) and 7)*255/7, (value and 3)*255/3)
                }
                if (part < 8) read(part+1) else showReview()
            }
        }
        udtaSelectPending = true
        udtaAuthorization.clear()
        selected = 0L
        message.text = "正在取回候选对应的冻结画面…"
        render()
        read(0)
    }

    private fun frameAgeMs(frame: VisualFrame): Long =
        SystemClock.elapsedRealtime() - received + frame.age

    private fun udtaPilotHealthy(): Boolean = try {
        val manager = KeyManager.getInstance()
        val sticks = listOf(RemoteControllerKey.KeyStickLeftHorizontal,
            RemoteControllerKey.KeyStickLeftVertical, RemoteControllerKey.KeyStickRightHorizontal,
            RemoteControllerKey.KeyStickRightVertical)
        manager.getValue(KeyTools.createKey(FlightControllerKey.KeyConnection)) == true &&
            manager.getValue(KeyTools.createKey(FlightControllerKey.KeyIsFlying)) == true &&
            manager.getValue(KeyTools.createKey(FlightControllerKey.KeyGPSIsValid)) == true &&
            manager.getValue(KeyTools.createKey(FlightControllerKey.KeyIsHomeLocationSet)) == true &&
            manager.getValue(KeyTools.createKey(FlightControllerKey.KeyIsLowBatteryWarning)) == false &&
            manager.getValue(KeyTools.createKey(FlightControllerKey.KeyIsFailSafe)) == false &&
            manager.getValue(KeyTools.createKey(FlightControllerKey.KeyRemoteControllerFlightMode)) ==
                RemoteControllerFlightMode.P &&
            sticks.all { manager.getValue(KeyTools.createKey(it))?.let { value -> value in -35..35 } == true }
    } catch (_: RuntimeException) {
        false
    }

    private fun updateUdtaHealth() {
        val now = SystemClock.elapsedRealtime()
        val starting = udtaAuthorizing || (udtaAcceptedAt != 0L && now - udtaAcceptedAt <= 2800)
        if (!udtaAvailable || (!tracking && !starting) || udtaHealthPending ||
            now - lastUdtaHealthAt < 300) return
        lastUdtaHealthAt = now
        val healthy = udtaPilotHealthy()
        udtaHealthPending = true
        request(M3TrackProtocol.Verb.UDTA_HEALTH, listOf(if (healthy) "1" else "0")) {
            udtaHealthPending = false
        }
    }

    private fun confirmUdta() {
        val selection = udtaAuthorization.current ?: return
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this)
            .setTitle("授权 UDTA 平飞")
            .setMessage("目标 #${selection.id}，停止框比例 ${selection.stopPercent}%。飞手可随时停止或接管。")
            .setNegativeButton("取消", null)
            .setPositiveButton("授权") { _, _ ->
                val current = frame
                val age = current?.let(::frameAgeMs) ?: Long.MAX_VALUE
                if (!alive || !ready || !detecting || tracking || pending || reconActive || !udtaAvailable ||
                    !udtaPilotHealthy() ||
                    (udtaNative && current?.nativeSelected != selection.id) ||
                    udtaAuthorization.confirm(selection, current, udtaPercent(selection.klass), age) == null) {
                    message.text = "目标或状态已变化，请重新点选"
                    render()
                    return@setPositiveButton
                }
                operation++
                pollPending = false
                pending = true
                udtaAuthorizing = true
                render()
                val op = operation
                val session = lifecycle
                val expiresAt = SystemClock.elapsedRealtime() + (450L - age)
                M3WidgetController.sendTrackRequest(
                    M3TrackProtocol.Verb.UDTA_AUTHORIZE,
                    listOf(selection.epoch.toString(), selection.id.toString(),
                           selection.klass.toString(), selection.stopPercent.toString(), "1"),
                    { alive && operation == op && lifecycle == session &&
                        SystemClock.elapsedRealtime() <= expiresAt && udtaPilotHealthy() }
                ) { result ->
                    main.post {
                        if (alive && operation == op && lifecycle == session) {
                            udtaAuthorizing = false
                            pending = false
                            udtaAcceptedAt = if (result is M3TrackProtocol.TrackResult.Ok)
                                SystemClock.elapsedRealtime() else 0L
                            message.text = if (result is M3TrackProtocol.TrackResult.Ok)
                                "机载已受理授权，等待飞控确认" else resultText(result)
                            render()
                        }
                    }
                }
            }.create().also { it.show() }
    }

    private fun armRegion(viewW:Float,viewH:Float){
        val f=region?:run{message.text="等待机载区域跟踪画面元数据";return};val a=drawStart?:return;val b=drawEnd?:return
        if(SystemClock.elapsedRealtime()-regionAt+(f[3].toLongOrNull()?:9999)>400){message.text="画面过期，请重新框选";return}
        val iw=f[4].toFloatOrNull()?:return;val ih=f[5].toFloatOrNull()?:return
        val scale=minOf(viewW/iw,viewH/ih);val w=iw*scale;val h=ih*scale;val left=(viewW-w)/2;val top=(viewH-h)/2
        val x1=(minOf(a.first,b.first)-left)/w;val x2=(maxOf(a.first,b.first)-left)/w
        val y1=(minOf(a.second,b.second)-top)/h;val y2=(maxOf(a.second,b.second)-top)/h
        if(x1<0||y1<0||x2>1||y2>1||x2-x1<=0||y2-y1<=0){message.text="请在实际视频范围内框选";return}
        request(M3TrackProtocol.Verb.ROI_SET,listOf(f[1],f[2],((x1+x2)/2).toString(),((y1+y2)/2).toString(),(x2-x1).toString(),(y2-y1).toString())){r->
            if(r is M3TrackProtocol.TrackResult.Ok){manualDrawing=false;regionCandidate=true;message.text="已框选，等待黄色区域框稳定；确认接近前不会移动"}else message.text=resultText(r)
        }
    }
    private fun confirmRegion(photo:Boolean=false){
        val f=region?:return
        fun currentValid(v:List<String>)=regionCandidate&&v[6]=="1"&&(v[13].toIntOrNull()?:0)>=3&&(v[14].toLongOrNull()?:0)>=300&&SystemClock.elapsedRealtime()-regionAt+(v[3].toLongOrNull()?:9999)<=400
        if(!currentValid(f)){message.text="区域跟踪未稳定或已丢失，请重新框选";return}
        dialog?.dismiss();dialog=AlertDialog.Builder(this).setTitle(if(photo)"接近所选区域并俯拍？" else "接近手选区域？").setMessage("保持当前高度，总航程上限${manualLimit}米。"+if(photo)"目标居中、云台近垂直且停稳后拍照；丢失则停止。" else "达到框高比例后悬停并继续居中。")
            .setNegativeButton("取消",null).setPositiveButton("确认"){_,_->
                val now=region
                if(now==null||now[1]!=f[1]||now[7]!=f[7]||!currentValid(now)){message.text="确认期间目标已变化，请重新选择";return@setPositiveButton}
                val args=listOf(if(photo)"ROI_PHOTO" else "ROI_FOLLOW","0",((speed.progress+2)/10f).toString(),"0",manualLimit.toString(),"0",manualNavigation.toString(),((goal.progress+15)/100f).toString(),f[1],f[7])
                request(M3TrackProtocol.Verb.TASK_START,args){r->message.text=if(r is M3TrackProtocol.TrackResult.Ok){tracking=true;manualPhoto=photo;"机载已受理手选区域任务"}else resultText(r)}
            }.create().also{it.show()}
    }
    private fun onVisual(line:String){
        if(!alive)return
        if(line.startsWith("RFRAME,")){
            val fields=line.trim().split(',');if(fields.size!=15)return
            region=fields;regionAt=SystemClock.elapsedRealtime();boxes.invalidate();return
        }
        if(line.startsWith("TRK,BOX_EVT,")){message.text="拍摄任务："+line.trim().split(',').drop(2).joinToString(" · ");return}
        if(line.startsWith("VDET,")){val f=VisualFollowProtocol.parse(line)?:return
            if(frame?.epoch!=f.epoch){dialog?.dismiss();udtaAuthorization.clear();selected=0;render()}
            if(udtaNative && frame?.epoch==f.epoch && (frame?.nativeSelected ?: 0L)>0L &&
                f.nativeSelected==0L && !tracking) {
                dialog?.dismiss()
                udtaAuthorization.clear()
                autoId=0L
                selected=0L
                message.text="原目标长时间未确认，点击候选框重新确认"
            }
            frame=f;received=SystemClock.elapsedRealtime();render()
            maybeAutoStart(f);return}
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
            "UDTA_SEARCHING"->{tracking=true;selected=id;message.text="目标暂失，保持悬停并尝试重捕获"}
            "HOLD"->{tracking=true;selected=id;message.text="已达到设定画面比例：悬停并居中跟踪"}
            "COAST"->{tracking=true;message.text="目标暂时丢失：低速沿最后方向前进，最多3秒"}
            "STOPPED"->{udtaAuthorization.clear();udtaSelectPending=false;udtaAcceptedAt=0L;tracking=false;pending=false;reconActive=false;selected=0;message.text="跟踪已停止"}
            else->{udtaAuthorization.clear();udtaSelectPending=false;udtaAcceptedAt=0L;tracking=false;pending=false;reconActive=false;selected=0;message.text="跟踪结束：${error(stage)}"}
        };render()
    }
    private fun resultText(r:M3TrackProtocol.TrackResult)=when(r){is M3TrackProtocol.TrackResult.Error->error(r.code);else->"请求未确认，请检查MOP连接与飞机状态"}
    private fun error(code:String)=when(code){
        "target_lost"->when{
            udtaNative -> "目标丢失，跟飞已结束。请重新点选目标并授权"
            movingPersonSearch -> "人员画面过期或丢失，已停止跟随"
            else -> "目标丢失超过3秒，已结束跟踪并悬停"
        }
        "recon_search_limit","recon_search_timeout"->"搜索距离或时间已达上限，未确认人员，任务停止"
        "video_stale","video_not_ready"->"视频画面不可用，未继续前进"
        "navigation_invalid","position_invalid"->"融合定位无效，任务停止"
        "attitude_invalid"->"姿态数据无效，任务停止"
        "velocity_stale","velocity_invalid"->"速度遥测无效或过期，任务停止"
        "rtk_stale","rtk_solution_unusable"->"严格模式要求新鲜Float/Fix，任务停止"
        "roi_frame_stale","roi_stale"->"框选画面或跟踪框已过期，请重新框选"
        "roi_low_texture","roi_too_small"->"区域太小或纹理不足，请扩大框选区域"
        "roi_backend_unavailable"->"机载区域跟踪组件尚未安装"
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
        override fun onDraw(c:Canvas){super.onDraw(c);
            val rf=region
            if(rf!=null&&SystemClock.elapsedRealtime()-regionAt+(rf[3].toLongOrNull()?:9999)<=400){
                val rect=VideoRect.fit(width.toFloat(),height.toFloat(),rf[4].toIntOrNull()?:0,rf[5].toIntOrNull()?:0)
                if(rect!=null&&rf[6]=="1"&&regionCandidate){
                    val x=rf[8].toFloatOrNull()?:0f;val y=rf[9].toFloatOrNull()?:0f;val w=rf[10].toFloatOrNull()?:0f;val h=rf[11].toFloatOrNull()?:0f
                    val points=rect.box(VisualBox(rf[7].toLongOrNull()?:0,-2,x,y,w,h,90))
                    paint.color=Color.YELLOW;paint.style=Paint.Style.STROKE;c.drawRect(points[0],points[1],points[2],points[3],paint)
                }
            }
            if(manualDrawing&&drawStart!=null&&drawEnd!=null){paint.color=Color.YELLOW;paint.style=Paint.Style.STROKE;c.drawRect(minOf(drawStart!!.first,drawEnd!!.first),minOf(drawStart!!.second,drawEnd!!.second),maxOf(drawStart!!.first,drawEnd!!.first),maxOf(drawStart!!.second,drawEnd!!.second),paint)}
            if(regionCandidate)return
            val f=frame?:return;if(!fresh(f))return
            val rect=VideoRect.fit(width.toFloat(),height.toFloat(),f.width,f.height)?:return
            for(b in f.boxes){val r=rect.box(b);paint.color=when{b.id==selected->Color.YELLOW;b.klass==VisualFollowProtocol.UAV_REVIEW->0xffffa326.toInt();else->Color.CYAN};paint.style=Paint.Style.STROKE;c.drawRect(r[0],r[1],r[2],r[3],paint);paint.style=Paint.Style.FILL;c.drawText("${VisualFollowProtocol.label(b.klass)} #${b.id} ${b.confidence}%",r[0],maxOf(dp(20).toFloat(),r[1]-dp(4)),paint)}
        }
        override fun onTouchEvent(e:MotionEvent):Boolean{
            if(manualDrawing){
                if(e.action==MotionEvent.ACTION_DOWN){drawStart=e.x to e.y;drawEnd=drawStart}
                if(e.action==MotionEvent.ACTION_MOVE)drawEnd=e.x to e.y
                if(e.action==MotionEvent.ACTION_UP){drawEnd=e.x to e.y;armRegion(width.toFloat(),height.toFloat());performClick()}
                invalidate();return true
            }
            if(regionCandidate)return true
            if(e.action==MotionEvent.ACTION_UP){performClick();val f=frame?:return true;val rect=VideoRect.fit(width.toFloat(),height.toFloat(),f.width,f.height)?:return true;VisualFollowProtocol.hit(f,rect,e.x,e.y)?.let{select(f,it)}};return true}
        override fun performClick():Boolean{super.performClick();return true}
    }
}
