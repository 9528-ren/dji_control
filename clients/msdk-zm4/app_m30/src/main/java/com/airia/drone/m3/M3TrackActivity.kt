package com.airia.drone.m3

import androidx.appcompat.app.AppCompatActivity
import android.text.InputType
import android.text.InputFilter
import dji.v5.manager.datacenter.MediaDataCenter
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.key.ProductKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.product.ProductType
import dji.v5.manager.KeyManager
import android.view.ViewGroup
import android.text.TextUtils
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import com.airia.drone.m3.M3TrackProtocol.TrackResult
import com.airia.drone.m3.M3TrackProtocol.Verb
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Always visible planned/measured route. No flight is issued by a status poll or reconnect. */
class M3TrackActivity: AppCompatActivity(), M3WidgetController.TrackEventListener {
    private val main=Handler(Looper.getMainLooper())
    @Volatile private var disposed=false
    @Volatile private var operation=0L
    private var busy=false
    private var motionUnconfirmed=false
    private var stopConfirmed=false
    private var closeAfterCamera=false
    private var dialogsOpen=0
    private var caps=false
    private var capsPending=false
    private var statusPending=false
    private var tracePending=false
    private var lastStatus=0L
    private var status: M3TrackProtocol.TrackStatus?=null
    private var plan=emptyList<M3TrackProtocol.TrackPoint>()
    private var planName=""
    private var fingerprint=""
    private var dirty=false
    private var saved=emptyList<M3TrackProtocol.TrackItem>()
    private val live=TrackLiveModel()
    private lateinit var photos:RoutePhotoPanel
    private lateinit var fpv:TrackCameraView
    private lateinit var cameraSelect:Button
    private lateinit var speedInput:EditText
    private lateinit var upInput:EditText
    private lateinit var downInput:EditText
    private lateinit var rtkInput:EditText
    private lateinit var gpsInput:EditText
    private lateinit var settingsPanel:LinearLayout
    private lateinit var photoOverlay:LinearLayout
    private lateinit var videoPanel:FrameLayout
    private lateinit var plotPanel:FrameLayout
    private lateinit var metrics:TextView
    private var stopPending=false
    private var gimbalDiagnostics:RouteGimbalDiagnostics?=null
    private var photosExpanded=false
    private var cameras=emptyList<ComponentIndexType>()
    private var camera=ComponentIndexType.LEFT_OR_MAIN
    private lateinit var sketch:TrackSketchView
    private lateinit var connection:TextView
    private lateinit var summary:TextView
    private lateinit var message:TextView
    private lateinit var deviation:TextView
    private lateinit var rows:LinearLayout
    private lateinit var capture:Button
    private lateinit var clear:Button
    private lateinit var execute:Button
    private lateinit var save:Button
    private lateinit var open:Button
    private lateinit var returning:Button
    private val checks=ArrayList<CheckBox>()

    private fun dp(v:Int)=(v*resources.displayMetrics.density+0.5f).toInt()
    private fun label(text:String,size:Float=14f)=TextView(this).apply {this.text=text;textSize=size;setTextColor(Color.WHITE);setPadding(dp(8),dp(3),dp(8),dp(3))}
    private fun button(text:String,color:String,click:()->Unit)=Button(this).apply {this.text=text;textSize=14f;isAllCaps=false;setTextColor(Color.WHITE);backgroundTintList=ColorStateList.valueOf(Color.parseColor(color));setOnClickListener{click()}}
    private fun row()=LinearLayout(this).apply {orientation=LinearLayout.HORIZONTAL}
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        try {gimbalDiagnostics=RouteGimbalDiagnostics(applicationContext)} catch(e:Exception){Log.w("RouteGimbalDiag","diagnostics unavailable; route unaffected",e)}
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL;setPadding(dp(8),dp(5),dp(8),dp(5));setBackgroundColor(Color.rgb(10,25,45))}
        val title=row()
        title.addView(label("航点与航线",18f),LinearLayout.LayoutParams(0,dp(38),1f))
        title.addView(button("参数","#31557D"){settingsPanel.visibility=if(settingsPanel.visibility==View.VISIBLE)View.GONE else View.VISIBLE},LinearLayout.LayoutParams(dp(72),dp(38)))
        title.addView(button("航点/拍照标记","#31557D"){showPoints()},LinearLayout.LayoutParams(dp(142),dp(38)))
        title.addView(button("查看照片","#31557D"){showPhotos(true)},LinearLayout.LayoutParams(dp(105),dp(38)))
        title.addView(button("云台诊断","#31557D"){AlertDialog.Builder(this).setTitle("云台诊断（不拦截拍照）").setMessage(gimbalDiagnostics?.description() ?: "诊断尚未就绪").setPositiveButton("关闭",null).show()},LinearLayout.LayoutParams(dp(105),dp(38)))
        title.addView(button("关闭","#31557D"){requestClose()},LinearLayout.LayoutParams(dp(72),dp(38)))
        root.addView(title)
        connection=label("正在核对机载程序与定位…",13f);root.addView(connection)
        summary=label("记录后立即显示计划航线；照片区手动展开",12f);root.addView(summary)
        settingsPanel=row().apply{visibility=View.GONE}
        fun input(title:String,key:String,default:String):EditText {
            settingsPanel.addView(label(title,12f))
            val edit=EditText(this).apply {
                inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                filters=arrayOf(InputFilter.LengthFilter(6));setSingleLine();setTextColor(Color.WHITE);textSize=14f
                setText(getPreferences(MODE_PRIVATE).getString(key,default))
            }
            settingsPanel.addView(edit,LinearLayout.LayoutParams(0,dp(38),1f));return edit
        }
        speedInput=input("水平m/s","route_speed","1.0")
        upInput=input("上升","route_up","1.0");downInput=input("下降","route_down","0.5")
        rtkInput=input("RTK容差m","route_rtk_tol","0.3");gpsInput=input("GPS容差m","route_gps_tol","0.5")
        root.addView(settingsPanel)
        val stack=FrameLayout(this);val content=row()
        videoPanel=FrameLayout(this);fpv=TrackCameraView(this);videoPanel.addView(fpv,FrameLayout.LayoutParams(-1,-1))
        cameraSelect=button("云台相机实时图传","#284A6A"){chooseCamera()}
        videoPanel.addView(cameraSelect,FrameLayout.LayoutParams(-2,dp(34),Gravity.TOP or Gravity.START))
        val videoTools=row()
        val fit=button("完整画面","#284A6A"){};fit.setOnClickListener{fpv.fill=!fpv.fill;fit.text=if(fpv.fill)"完整画面" else "铺满画面"}
        videoTools.addView(fit);videoTools.addView(button("放大/分屏","#284A6A"){toggleLarge(false)})
        videoPanel.addView(videoTools,FrameLayout.LayoutParams(-2,dp(38),Gravity.BOTTOM or Gravity.END))
        content.addView(videoPanel,LinearLayout.LayoutParams(0,-1,0.45f))
        plotPanel=FrameLayout(this);sketch=TrackSketchView(this);sketch.onPointSelected={showPoints(it)}
        plotPanel.addView(sketch,FrameLayout.LayoutParams(-1,-1))
        val plotTools=row();plotTools.addView(button("显示全部","#284A6A"){sketch.fitAll()})
        plotTools.addView(button("放大/分屏","#284A6A"){toggleLarge(true)})
        plotPanel.addView(plotTools,FrameLayout.LayoutParams(-2,dp(38),Gravity.BOTTOM or Gravity.END))
        content.addView(plotPanel,LinearLayout.LayoutParams(0,-1,0.55f));stack.addView(content,FrameLayout.LayoutParams(-1,-1))
        rows=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        photos=RoutePhotoPanel(this,{maySyncPhotos()},{render()},{note(it)},{showDialog(it)})
        photoOverlay=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(Color.rgb(14,32,50));visibility=View.GONE}
        val photoTitle=row();photoTitle.addView(label("相机真实照片 · 结束或停止后读取",14f),LinearLayout.LayoutParams(0,dp(38),1f))
        photoTitle.addView(button("收起照片","#31557D"){showPhotos(false)},LinearLayout.LayoutParams(dp(110),dp(38)))
        photoOverlay.addView(photoTitle);photoOverlay.addView(photos.view,LinearLayout.LayoutParams(-1,0,1f))
        stack.addView(photoOverlay,FrameLayout.LayoutParams(-1,-1));root.addView(stack,LinearLayout.LayoutParams(-1,0,1f))
        metrics=label("目标航点：--",14f);root.addView(metrics)
        deviation=label("蓝线：计划航线；红线：实飞轨迹",12f);deviation.maxLines=1;root.addView(deviation)
        message=label("正在读取当前航点…",12f);message.maxLines=1;message.ellipsize=TextUtils.TruncateAt.END;root.addView(message)
        val actions=row()
        capture=button("记录航点","#008E9A"){capturePoint()};clear=button("清空当前点","#37668B"){confirmClear()}
        execute=button("执行航线","#155BC4"){
            val retry=retryPhotoIndex()
            if(retry==null)confirmExecute(1)
            else showDialog(AlertDialog.Builder(this).setTitle("P${retry}拍照流程未完成")
                .setMessage("可重试当前拍照步骤，或明确选择从P1重新执行。已确认拍照、仅回中失败的情况不会再次触发快门。")
                .setPositiveButton("重试P$retry"){_,_->confirmExecute(retry)}
                .setNeutralButton("从P1重跑"){_,_->confirmExecute(1)}.setNegativeButton("取消",null))
        };val stop=button("停止航线","#BD2240"){stop()}
        for(b in listOf(capture,clear,execute,stop))actions.addView(b,LinearLayout.LayoutParams(0,dp(46),1f));root.addView(actions)
        val tools=row();save=button("保存航线","#284A6A"){promptSave()};open=button("打开已保存","#284A6A"){listSaved()}
        returning=button("航迹返航","#68428C"){confirmReturn()};val refresh=button("刷新状态","#284A6A"){refresh()}
        for(b in listOf(save,open,returning,refresh))tools.addView(b,LinearLayout.LayoutParams(0,dp(42),1f));root.addView(tools)
        setContentView(root);setupLiveView();M3WidgetController.registerTrackListener(this,true);renderPlan();main.post(ticker)
    }
    private fun toggleLarge(plot:Boolean) {
        val both=videoPanel.visibility==View.VISIBLE && plotPanel.visibility==View.VISIBLE
        if(!both){videoPanel.visibility=View.VISIBLE;plotPanel.visibility=View.VISIBLE}
        else if(plot)videoPanel.visibility=View.GONE else plotPanel.visibility=View.GONE
    }
    private fun showPhotos(value:Boolean){photosExpanded=value;photoOverlay.visibility=if(value)View.VISIBLE else View.GONE;photos.setExpanded(value)}
    private fun showPoints(selected:Int=0) {
        (rows.parent as? ViewGroup)?.removeView(rows)
        val scroll=ScrollView(this);scroll.addView(rows)
        showDialog(AlertDialog.Builder(this).setTitle("航点与回放拍照标记 · 当前P${status?.curIdx ?: 0}").setView(scroll).setPositiveButton("关闭",null))
        if(selected>0)scroll.post{scroll.smoothScrollTo(0,rows.getChildAt((selected-1)*2)?.top ?: 0)}
    }
    private fun settings()=TrackMotionSettings.parse(listOf(speedInput,upInput,downInput,rtkInput,gpsInput).map{it.text.toString()})
    private fun remember(settings:TrackMotionSettings){
        val editor=getPreferences(MODE_PRIVATE).edit()
        listOf("route_speed","route_up","route_down","route_rtk_tol","route_gps_tol").zip(settings.wire()).forEach{editor.putString(it.first,it.second)}
        editor.apply()
    }
    private fun aircraftNumber():Int {
        val saved=getSharedPreferences("voice_pref",MODE_PRIVATE).getInt("voice_aircraft_number",0)
        if(saved in 1..3)return saved
        return try {if(KeyManager.getInstance().getValue(KeyTools.createKey(ProductKey.KeyProductType))==ProductType.DJI_MATRICE_400)3 else 0}catch(_:Throwable){0}
    }
    override fun onBackPressed(){requestClose()}
    private fun requestClose(){if(photos.isBusy){closeAfterCamera=true;photos.cancelSync();note("正在恢复相机图传，确认后关闭页面")}else finish()}
    override fun onResume(){super.onResume();if(::photos.isInitialized)photos.onResume();if(::fpv.isInitialized)fpv.resume()}
    override fun onPause(){if(::speedInput.isInitialized && ::gpsInput.isInitialized)settings()?.let{remember(it)};if(::fpv.isInitialized)fpv.pause();if(::photos.isInitialized)photos.onPause();super.onPause()}
    override fun onDestroy() {gimbalDiagnostics?.close();gimbalDiagnostics=null;disposed=true;if(::photos.isInitialized)photos.close();try{MediaDataCenter.getInstance().cameraStreamManager.removeAvailableCameraUpdatedListener(cameraListener)}catch(e:Throwable){};operation++;main.removeCallbacksAndMessages(null);M3WidgetController.registerTrackListener(this,false);if(::fpv.isInitialized)fpv.close();super.onDestroy()}
    private fun showDialog(builder:AlertDialog.Builder){
        if(disposed || isFinishing || isDestroyed)return
        val dialog=builder.create();dialogsOpen++
        dialog.setOnDismissListener{dialogsOpen=(dialogsOpen-1).coerceAtLeast(0)}
        dialog.show()
    }
    private fun linked()=M3WidgetController.isPayloadConnected()
    private fun moving()=status?.state in listOf("RUN","RETURN")
    private fun canEdit()=linked() && caps && !busy && !motionUnconfirmed && !moving() && !stopPending && (!::photos.isInitialized || !photos.isBusy)
    private fun maySyncPhotos()=camera!=ComponentIndexType.FPV && dialogsOpen==0 && !M3WidgetController.isVoiceMotionActive() && linked() && caps && !busy && !motionUnconfirmed && !moving() && !stopPending &&
        lastStatus>0 && SystemClock.elapsedRealtime()-lastStatus<5000
    private val cameraListener=object:ICameraStreamManager.AvailableCameraUpdatedListener {
        override fun onAvailableCameraUpdated(list:MutableList<ComponentIndexType>){main.post{
            if(disposed)return@post
            val payloads=list.filter{it !in listOf(ComponentIndexType.FPV,ComponentIndexType.VISION_ASSIST,ComponentIndexType.AGGREGATION,ComponentIndexType.UNKNOWN)}
            cameras=payloads.ifEmpty{list.filter{it==ComponentIndexType.FPV}}
            if(cameras.isNotEmpty())selectCamera(if(camera in cameras)camera else if(ComponentIndexType.LEFT_OR_MAIN in cameras)ComponentIndexType.LEFT_OR_MAIN else cameras.first())
            else cameraSelect.text="暂无可用云台相机"
        }}
        override fun onCameraStreamEnableUpdate(map:MutableMap<ComponentIndexType,Boolean>){}
    }
    private fun setupLiveView(){
        try{MediaDataCenter.getInstance().cameraStreamManager.addAvailableCameraUpdatedListener(cameraListener);selectCamera(camera)}
        catch(e:Throwable){cameraSelect.text="图传未就绪，等待相机连接"}
    }
    private fun selectCamera(index:ComponentIndexType){camera=index;fpv.source(index);if(index!=ComponentIndexType.FPV)photos.setCamera(index);cameraSelect.text=if(index==ComponentIndexType.FPV)"机身FPV · 尚无可用云台相机" else "云台图传 · ${index.name}"}
    private fun chooseCamera(){if(moving() || photos.isBusy)return;if(cameras.isNotEmpty())AlertDialog.Builder(this).setTitle("云台相机图传与照片来源").setItems(cameras.map{it.name}.toTypedArray()){_,i->selectCamera(cameras[i])}.let{showDialog(it)}}

    private fun note(text:String) {message.text=text;Log.i("M3TrackLive",text)}
    private fun error(r:TrackResult):String=when(r) {
        is TrackResult.Error -> when(r.code) {
            "telemetry" -> "位置、姿态或飞行数据不可用或已过期"
            "pos" -> "当前位置无效"
            "satellites","waypoint_satellites" -> "卫星数未满足准备命令的定位条件（至少10颗）"
            "notinair","landed" -> "飞机尚未在空中；先手动起飞并悬停"
            "busy" -> "已有飞行动作，请先停止"
            "height","height_reference" -> "高度数据不可用或与记录高度基准不一致"
            "rtk","rtkpoint","network_rtk" -> "机载端仍在执行旧版RTK门槛，请核对已部署版本"
            "stale_point" -> "航点已变化，请刷新后重新勾选"
            "toofar" -> "航点距离超过配置上限"
            "return_no_home" -> "未记录本次地面起飞点；不能用当前空中位置代替"
            "aircraft_id" -> "请在语音引擎长按菜单设置1/2/3号机"
            "control_release_unconfirmed","control_release_failed" -> "控制权交还未确认，请用遥控器接管并查看日志"
            "stop_pending" -> "停止尚未确认"
            "exists" -> "同名航迹已存在，请明确选择覆盖保存"
            else -> r.code
        }
        TrackResult.Timeout -> "送达或结果未确认，请刷新核对；不会自动重复动作"
        TrackResult.LinkDown -> "MOP未连接"
        TrackResult.Yielded -> "本次操作已撤销或让路"
        else -> "响应格式不符合预期"
    }
    private fun begin():Long {busy=true;operation++;render();return operation}
    private fun send(verb:Verb,args:List<String> = emptyList(),token:Long=operation,done:(TrackResult)->Unit) {
        M3WidgetController.sendTrackRequest(verb,args,{!disposed && token==operation}) {r -> main.post {if(!disposed && token==operation)done(r)} }
    }
    private fun finishOp(text:String) {busy=false;note(text);render()}
    private val ticker=object:Runnable {
        override fun run() {
            if(disposed)return
            if(!linked()) {caps=false;status=null;lastStatus=0;render()}
            else if(!caps)checkCaps()
            else {if(!busy)pollStatus();if(!busy)pollTrace();photos.tick(status,stopConfirmed);render()}
            main.postDelayed(this,650)
        }
    }
    private fun checkCaps() {
        if(capsPending)return
        capsPending=true
        M3WidgetController.sendTrackRequest(Verb.TRACK_CAPS) {r -> main.post {
            capsPending=false;if(disposed)return@post
            caps=r is TrackResult.Ok && r.fields.firstOrNull()=="5" && "gps_policy_prepare" in r.fields && "live_trace" in r.fields && "route_settings_v2" in r.fields && "ground_home_roles" in r.fields && "ground_home_absolute_v1" in r.fields && "track_stop" in r.fields && "photo_gimbal_v3" in r.fields && "photo_resume_v1" in r.fields
            if(caps) {note("机载版本核对通过；可设置速度，GPS条件与准备命令一致");readSession()}
            else note("请部署配套的航迹分屏、独立调速和地面起点返航机载程序；旧版不接收本页动作")
            render()
        } }
    }
    private fun pollStatus() {
        if(statusPending)return
        statusPending=true;val token=operation
        M3WidgetController.sendTrackRequest(Verb.STAT,emptyList(),{!disposed && operation==token}) {r -> main.post {
            statusPending=false;if(disposed || operation!=token)return@post
            if(r is TrackResult.Ok) {
                val st=M3TrackProtocol.parseStatus(r.fields)
                if(st?.nav!=null && st.upSpeed!=null && st.downSpeed!=null && st.rtkTolerance!=null && st.gpsTolerance!=null) {
                    gimbalDiagnostics?.route(st.state,st.curIdx,st.detail)
                    status=st;lastStatus=SystemClock.elapsedRealtime();motionUnconfirmed=false
                    if(!busy && st.state in listOf("RUN","RETURN") && st.name.isNotBlank() && st.name!="-" && st.name!=planName)readSession(name=st.name)
                    if(stopPending && st.state !in listOf("RUN","RETURN") && st.controlReleased){stopPending=false;stopConfirmed=true;note("航迹已停止，机载已确认交还控制权")}
                }
                else note("定位状态响应不完整，请核对机载版本")
            }
            render()
        } }
    }
    private fun pollTrace() {
        if(tracePending)return
        tracePending=true;val token=operation
        M3WidgetController.sendTrackRequest(Verb.TRACE,listOf(live.runId,live.points.size.toString(),"32"),{!disposed && operation==token}) {r -> main.post {
            tracePending=false;if(disposed || operation!=token)return@post
            if(r is TrackResult.TraceData) {
                if(!live.accept(r)) {live.clear();note("实飞轨迹分段不连续，重新读取；未拼接不同飞行数据")}
            } else if(r is TrackResult.Error && r.code=="trace_changed")live.clear()
            render()
        } }
    }
    private fun refresh() {if(!linked()){note("请先连接MOP");return};if(!caps)checkCaps() else {pollStatus();if(canEdit())readSession()}}
    private fun readSession(name:String?=null,token:Long=begin()) {
        val all=ArrayList<M3TrackProtocol.TrackPoint>();var expected=-1;var fp="";var selectedName="";var changed=false
        fun page(offset:Int) {
            send(if(name==null)Verb.SESSION else Verb.GET,if(name==null)listOf("$offset") else listOf(M3TrackProtocol.encodeName(name),"$offset","20"),token) {r ->
                if(r !is TrackResult.TrackDetail || r.total !in 0..200 ||
                    (expected>=0 && (r.total!=expected || r.fingerprint!=fp || r.name!=selectedName)) ||
                    r.points.withIndex().any{it.value.idx!=offset+it.index+1}) {finishOp("航点读取失败或数据已变化：${error(r)}");return@send}
                expected=r.total;fp=r.fingerprint;selectedName=r.name;changed=r.dirty;all.addAll(r.points)
                if(all.size<expected && r.points.isNotEmpty())page(all.size)
                else if(all.size==expected) {plan=all.toList();planName=selectedName;fingerprint=fp;dirty=changed;sketch.fitAll();renderPlan();finishOp("已读取${plan.size}个航点" )}
                else finishOp("航点响应不完整，请刷新")
            }
        }
        page(0)
    }
    private fun capturePoint() {
        if(!canEdit())return
        val token=begin()
        send(Verb.CAPTURE,token=token) {r ->
            val result=(r as? TrackResult.Ok)?.let{M3TrackProtocol.parseCapture(it.fields)}
            if(result?.point!=null && result.idx==plan.size+1) {
                plan=plan+result.point;fingerprint=result.fingerprint;dirty=true;sketch.fitAll();renderPlan()
                finishOp("已记录P${result.idx}，轨迹已更新；点击图中航点或“航点/拍照标记”勾选回放拍照")
            } else if(r is TrackResult.Ok)readSession(token=token)
            else finishOp("记录失败：${error(r)}")
        }
    }
    private fun mark(point:M3TrackProtocol.TrackPoint,value:Boolean) {
        if(!canEdit()){renderPlan();return}
        val token=begin()
        send(Verb.PHOTO_FLAG,listOf("${point.idx}","${point.timestampMs}",if(value)"1" else "0"),token) {r ->
            if(r is TrackResult.Ok && r.fields.getOrNull(0)=="${point.idx}" && r.fields.getOrNull(1)==if(value)"1" else "0") {
                plan=plan.map{if(it.idx==point.idx)it.copy(takePhoto=value) else it};fingerprint=r.fields.getOrNull(2) ?: "";dirty=true;renderPlan();finishOp("P${point.idx}回放拍照${if(value)"已标记" else "已取消"}；现场未拍照")
            } else {finishOp("拍照标记未确认：${error(r)}");readSession()}
        }
    }
    private fun confirmClear() {
        if(!canEdit())return
        AlertDialog.Builder(this).setTitle("清空当前航点？").setMessage("清空当前编辑点集；已保存的航线文件保留。")
            .setNegativeButton("取消",null).setPositiveButton("清空"){_,_->if(canEdit()){val token=begin();send(Verb.CLEAR,token=token){r->if(r is TrackResult.Ok){plan=emptyList();planName="";fingerprint="";dirty=false;renderPlan();finishOp("当前点集已清空")}else finishOp(error(r))}}}.let{showDialog(it)}
    }
    private fun defaultName()="航线_"+SimpleDateFormat("MMdd_HHmmss",Locale.US).format(Date())
    private fun promptSave() {
        if(!canEdit() || plan.isEmpty())return
        val input=EditText(this).apply{setSingleLine();setText(planName.ifEmpty{defaultName()})}
        AlertDialog.Builder(this).setTitle("保存航线").setView(input).setNegativeButton("取消",null).setPositiveButton("保存"){_,_->
            val name=input.text.toString().trim()
            if(!M3TrackProtocol.isValidName(name)){note("名称需在24字节内，不能含空格或路径符号");return@setPositiveButton}
            fun commit(force:Boolean){if(canEdit()){val token=begin();savePlan(name,force,token){finishOp("航线${name}已保存，含${plan.count{it.takePhoto}}个拍照点")}}}
            if(name==planName || saved.any{it.name==name})AlertDialog.Builder(this).setTitle("覆盖$name？").setMessage("将当前点和拍照标记写入同名航线。")
                .setNegativeButton("取消",null).setPositiveButton("覆盖保存"){_,_->commit(true)}.let{showDialog(it)}
            else commit(false)
        }.let{showDialog(it)}
    }
    private fun savePlan(name:String,force:Boolean,token:Long,done:()->Unit) {
        send(Verb.SAVE,listOf(M3TrackProtocol.encodeName(name))+(if(force)listOf("FORCE")else emptyList()),token) {r->
            if(r is TrackResult.Ok){planName=name;dirty=false;renderPlan();done()}
            else finishOp("保存未完成：${error(r)}")
        }
    }
    private fun listSaved() {
        if(!canEdit())return
        val token=begin();val list=ArrayList<M3TrackProtocol.TrackItem>();var total=-1
        fun page(){send(Verb.LIST,listOf("${list.size}","20"),token){r->
            if(r !is TrackResult.TrackList || r.total<0 || r.total>10000 || (total>=0 && total!=r.total)){finishOp("航线列表读取失败：${error(r)}");return@send}
            total=r.total;list.addAll(r.items)
            if(list.size<total && r.items.isNotEmpty())page()
            else if(list.size==total){saved=list;finishOp("已找到${list.size}条保存的航线")
                if(list.isNotEmpty())AlertDialog.Builder(this).setTitle("打开后立即显示轨迹")
                    .setItems(list.map{"${it.name} · ${it.pointCount}点"}.toTypedArray()){_,i->if(canEdit()){val t=begin();send(Verb.LOAD_SESSION,listOf(M3TrackProtocol.encodeName(list[i].name)),t){v->if(v is TrackResult.Ok)readSession(token=t)else finishOp(error(v))}}}.setNegativeButton("关闭",null).let{showDialog(it)}
            }else finishOp("航线列表不完整，请刷新")
        }}
        page()
    }
    private fun retryPhotoIndex():Int? {
        val st=status ?: return null
        val h=live.header ?: return null
        if(dirty || st.state!="ERR" || st.curIdx !in 1..plan.size || st.name!=planName ||
            h.runId!=st.runId || h.fingerprint!=fingerprint || !plan[st.curIdx-1].takePhoto)return null
        val recoverable=st.detail in listOf("camera_control","camera_reset","camera_reset_timeout","camera_aim","camera_aim_timeout","camera_telemetry") || st.detail.startsWith("camera_post_")
        return st.curIdx.takeIf{recoverable}
    }
    private fun confirmExecute(startIndex:Int) {
        if(!canEdit() || plan.isEmpty())return
        if(startIndex !in 1..plan.size || (startIndex>1 && retryPhotoIndex()!=startIndex))return
        val retryFingerprint=fingerprint
        val parameters=settings()
        if(parameters==null){note("水平0.3～3.0、升降0.2～3.0m/s；水平容差0.2～0.8m，请检查参数");settingsPanel.visibility=View.VISIBLE;return}
        listOf(speedInput,upInput,downInput,rtkInput,gpsInput).forEach{it.clearFocus()}
        (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.hideSoftInputFromWindow(speedInput.windowToken,0)
        val name=planName.ifEmpty{defaultName()};val needsSave=dirty || planName.isEmpty()
        val overwrite=planName==name || saved.any{it.name==name}
        AlertDialog.Builder(this).setTitle("${if(needsSave)"保存并" else ""}执行$name")
            .setMessage("水平 ${parameters.horizontal}、上升 ${parameters.up}、下降 ${parameters.down}m/s。\n水平到点：RTK ${parameters.rtkTolerance}m／GPS ${parameters.gpsTolerance}m；高度0.2m。\n按P${startIndex}→P${plan.size}顺序，先转头再前飞；标记点前下方45°拍照，拍后回中继续。\n允许GPS；当前飞机到P${startIndex}及后续航段都需无障碍。"+(if(needsSave && overwrite)"\n将覆盖同名航线。" else ""))
            .setNegativeButton("取消",null).setPositiveButton("确认执行"){_,_->
                if(!canEdit())return@setPositiveButton
                if(fingerprint!=retryFingerprint || (startIndex>1 && retryPhotoIndex()!=startIndex)){note("航线或任务状态已变化，请刷新后重试");return@setPositiveButton}
                remember(parameters)
                val token=begin()
                fun run(){stopConfirmed=false;motionUnconfirmed=true;send(Verb.EXEC_V2,listOf(M3TrackProtocol.encodeName(name),startIndex.toString())+parameters.wire(),token){r->
                    if(r is TrackResult.Ok){
                        if(!parameters.acknowledges(r.fields.drop(3))){stop();note("机载未逐项确认速度与容差，已请求航迹普通停止")}
                        else {lastStatus=0;finishOp("机载已确认全部速度和容差；到点减速、标记点悬停拍照")}

                    }
                    else {if(r is TrackResult.Error || r is TrackResult.Yielded)motionUnconfirmed=false;finishOp("执行未确认：${error(r)}")}
                }}
                if(needsSave)savePlan(name,overwrite,token){run()}else run()
            }.let{showDialog(it)}
    }
    private fun confirmReturn() {
        if(!canEdit() || status?.returnReady!=true)return
        val aircraft=aircraftNumber();val rise=TrackMotionSettings.returnHeight(aircraft)
        if(rise==null){note("请先回到语音页，长按引擎按钮设置本遥控器的1/2/3号机编号");return}
        val parameters=settings() ?: run{note("请检查速度和容差设置");settingsPanel.visibility=View.VISIBLE;return}
        AlertDialog.Builder(this).setTitle("${aircraft}号机 · 航迹返航")
            .setMessage("返航高度为本次地面起飞点以上${rise}米；当前已更高时保持当前高度，不先下降。然后转向起飞点，水平飞回上空并降落。\n上升速度${parameters.up}m/s；「机号＋安全」执行同一航迹返航，不改变原来的语音「返航」。")
            .setNegativeButton("取消",null).setPositiveButton("开始返航"){_,_->if(canEdit()){
                remember(parameters);val token=begin();stopConfirmed=false;motionUnconfirmed=true
                send(Verb.TRACK_RETURN,listOf(aircraft.toString())+parameters.wire(),token){r->
                    if(r is TrackResult.Ok && (r.fields.getOrNull(1)!=aircraft.toString() || r.fields.getOrNull(2)!=rise.toString() || r.fields.getOrNull(3)!="GROUND")){stop();note("返航机号或地面高度未确认，已请求停止")}
                    else{if(r is TrackResult.Error || r is TrackResult.Yielded)motionUnconfirmed=false;finishOp(if(r is TrackResult.Ok)"${aircraft}号机航迹返航已受理：目标离地${rise}米，当前更高则保持" else "返航未确认：${error(r)}")}
                }
            }}.let{showDialog(it)}
    }
    private fun stop() {
        operation++;busy=false;motionUnconfirmed=true;stopConfirmed=false;stopPending=true
        M3WidgetController.sendTrackRequest(Verb.TRACK_STOP){r->main.post{
            if(!disposed){
                if(r is TrackResult.Ok && r.fields.firstOrNull()=="IDLE"){stopPending=false;motionUnconfirmed=false;note("机载确认当前没有运行中的航迹任务")}
                else note(if(r is TrackResult.Ok)"停止请求已受理，等待机载确认交还控制权" else "停止未确认：${error(r)}；请用遥控器接管")
                pollStatus();render()
            }
        }}
        note("已撤销本页待执行操作，发送航迹普通停止；等待交还控制权")
        render()
    }
    override fun onTrackEvent(event:M3TrackProtocol.TrackEvent) {main.post {if(!disposed){photos.event(event);note("机载：${event.state} · P${event.idx}/${event.total} · ${phase(event.detail)}");pollStatus()}}}
    private fun phase(s:String)=when(s){
        "heading_gimbal"->"机头已转向，云台回中朝前"
        "photo_captured"->"已确认拍照，准备回中"
        "photo_recenter"->"拍照已完成，正在回中后继续"
        "camera_control"->"等待云台控制权超时，可重试当前拍照点"
        "camera_reset"->"云台回中指令被拒，可重试当前点"
        "camera_reset_timeout"->"云台回中未到位，可重试当前点"
        "camera_telemetry"->"云台角度反馈不可用，可重试当前点"
        "camera_aim"->"云台下俯指令被拒，可重试当前点"
        "camera_aim_timeout"->"云台下俯45°未到位，可重试当前点"
        "camera_post_control"->"照片已拍，回中等待控制权超时；重试只补回中"
        "camera_post_reset"->"照片已拍，回中指令被拒；重试只补回中"
        "camera_post_reset_timeout"->"照片已拍，回中未到位；重试只补回中"
        "acquiring"->"正在确认控制权"
        "control_acquire_unconfirmed"->"取得控制权尚未确认"
        "control_release_unconfirmed"->"交还控制权尚未确认，请接管"
        "control_release_failed"->"交还控制权失败，请接管"
        "control_internal"->"飞控内部任务正在控制，请用遥控接管"
        "return_timeout"->"返航超时，已请求交还控制权"
        "heading_timeout"->"机头转向未完成"
        "return_not_arrived"->"未进入起飞点到位范围，未降落"
        "landing_unconfirmed"->"尚未确认落地停桨"
        "return_no_home"->"未记录本次地面起飞点"
        "return_failed"->"返航未完成，请查看机载日志"
        "badsettings"->"速度或容差参数不合法"
        "IDLE"->"空闲";"RUN"->"执行中";"RETURN"->"返航中";"DONE"->"已完成";"ABORT"->"已停止";"ERR"->"执行异常";"LANDED"->"已落地";"camera_gimbal"->"云台朝向未确认";"camera_shutter"->"相机拒绝拍照，请检查模式和存储卡";"camera_status"->"拍照结果尚未确认";"camera_timeout"->"等待相机拍照超时";"height_reference"->"记录高度与当前高度基准不一致";"return_height"->"返航高度超限或高度不可用";"authority"->"飞行控制权已转移";"landing_rejected"->"飞控拒绝降落";"landing_timeout"->"等待降落超时";"landing_cancel_failed"->"取消降落未确认，请用遥控器接管";"interrupted"->"已中止，等待新指令";"flying"->"飞往航点";"photo_aim"->"云台前下方45°拍照";"photo_complete"->"拍照流程完成";"hover_at_end"->"航迹完成，末点悬停";"climb_30m"->"原地升高30米";"height_30m"->"调整到地面以上30米，当前更高则保持";"turn_to_home"->"机头转向地面起飞点";"level_to_home"->"保持高度飞回地面起飞点";"climb_10m"->"原地升高10米";"climb_20m"->"原地升高20米";"height_10m"->"调整到地面以上10米，当前更高则保持";"height_20m"->"调整到地面以上20米，当前更高则保持";"stopped_control_released"->"已停止并交还控制权";"landing"->"正在降落";"landing_confirmation"->"请在遥控器确认降落";"landed"->"已降落";"telemetry"->"位置或姿态数据不可用";else->s}
    private fun renderPlan() {
        rows.removeAllViews();checks.clear()
        if(plan.isEmpty())rows.addView(label("尚无航点\n记录后立即显示",15f))
        for(p in plan){val box=CheckBox(this).apply{setTextColor(Color.WHITE);textSize=13f;text="${if(status?.curIdx==p.idx && moving())"▶ " else ""}P${p.idx} · 高${"%.1f".format(p.relH)}m\n回放拍照";isChecked=p.takePhoto;setOnCheckedChangeListener{_,v->mark(p,v)}};checks.add(box);rows.addView(box)
            rows.addView(label("${"%.7f".format(p.lat)}, ${"%.7f".format(p.lon)}",10f))}
        render()
    }
    private fun render() {
        if(disposed || !::sketch.isInitialized)return
        if(closeAfterCamera && !photos.isBusy){finish();return}
        val fresh=lastStatus>0 && SystemClock.elapsedRealtime()-lastStatus<5000
        val nav=status?.nav
        val location=when { !linked()->"MOP未连接";!caps->"等待配套版本";!fresh->"定位状态尚未确认或更新超时";nav?.gpsReady!=true->"GPS定位未就绪（检查数据与卫星数）";status?.rtkSol==50 && nav.rtkFresh->"RTK固定解 · 定位可用";else->"GPS定位可用 · 允许执行" }
        connection.text=(if(linked())"MOP已连接 · " else "")+"$location · ${nav?.satellites ?: 0}颗星 · ${phase(status?.state ?: "--")} ${phase(status?.detail ?: "")}"
        connection.setTextColor(if(!linked())Color.rgb(255,120,140) else if(!fresh || nav?.gpsReady!=true)Color.rgb(255,210,95) else Color.rgb(85,225,165))
        val aircraft=aircraftNumber()
        returning.text=if(aircraft in 1..3)"航迹返航 · ${aircraft}号·离地${aircraft*10}m" else "航迹返航 · 待设置机号"
        summary.text="${planName.ifEmpty{"当前点集"}} · ${plan.size}点 · ${if(dirty)"待保存" else "已同步"} · 点击航点标记回放拍照 · ${if(aircraft in 1..3)"${aircraft}号机" else "机号未设置"}"
        val st=status
        metrics.text=if(!fresh || nav?.fresh!=true)"实时位置数据已过期／未收到，目标距离与速度暂不可用"
          else if(st?.targetValid==true){
            val target=if(st.state=="RETURN")"地面起飞点" else "P${st.curIdx}/${st.total}"
            val velocity=if(st.velocityFresh)"地速${"%.1f".format(st.groundSpeed)}m/s · 升降${"%+.1f".format(st.verticalSpeed)}m/s" else "实际速度：未收到有效数据"
            "目标$target · 水平剩余${"%.2f".format(st.targetDistance)}m · 高差${"%+.2f".format(st.heightError)}m · $velocity"
          }else "当前${phase(st?.state ?: "--")} · 已记录${plan.size}点 · 尚无执行目标"
        val returnOnly=live.header?.name=="航迹返航"
        sketch.points=if(returnOnly)emptyList() else plan;sketch.target=status?.curIdx ?: 0;sketch.aircraft=nav?.takeIf{fresh}
        sketch.home=st?.takeIf{it.targetValid && (it.state=="RETURN" || returnOnly)}?.let{it.targetLat to it.targetLon}
        sketch.showTrace=live.matches(fingerprint) || returnOnly;sketch.trace=live.points;sketch.invalidate()
        val h=live.header;val last=live.points.lastOrNull()
        deviation.text=when {h==null || h.runId=="-"->"蓝线：计划航线；红线：实飞轨迹；双指缩放，单指拖动"
            !live.matches(fingerprint)->"已缓存${live.points.size}/${h.total}个实飞点；当前显示的计划与该次实飞不一致，不叠加比较"
            else->{val d=last?.let{live.points.firstOrNull()?.let{start->TrackLiveModel.deviation(it,plan,start)}}
                "实飞 ${live.points.size}/${h.total}点"+(if(h.finished && live.points.size==h.total)" · 已结束" else " · 接收中")+(if(h.truncated)" · 采样达到上限" else "")+(d?.let{" · 当前航段横向偏差 ${"%.2f".format(it.first)}m · 距目标高度 ${"%.2f".format(it.second)}m"} ?: "")+" · 红线为实飞，采样空缺处不连线"}}
        val edit=canEdit();listOf(speedInput,upInput,downInput,rtkInput,gpsInput).forEach{it.isEnabled=edit};cameraSelect.isEnabled=!moving() && !photos.isBusy;capture.isEnabled=edit;clear.isEnabled=edit;save.isEnabled=edit && plan.isNotEmpty();open.isEnabled=edit
        // No cached RTK boolean gates either action. Native PREPARE/GPS policy is authoritative.
        execute.text=retryPhotoIndex()?.let{"重试P${it}拍照"} ?: "执行航线"
        execute.isEnabled=edit && plan.isNotEmpty();returning.isEnabled=edit && status?.returnReady==true && fresh
        checks.forEachIndexed{i,box->box.isEnabled=edit;plan.getOrNull(i)?.let{p->box.text="${if(status?.curIdx==p.idx && moving())"▶ " else ""}P${p.idx} · 高${"%.1f".format(p.relH)}m\n回放拍照"}}
    }
}
