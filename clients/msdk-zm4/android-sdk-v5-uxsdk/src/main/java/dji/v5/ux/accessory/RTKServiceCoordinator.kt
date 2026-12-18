package dji.v5.ux.accessory

import android.os.Handler
import android.os.Looper
import dji.rtk.CoordinateSystem
import dji.sdk.keyvalue.value.rtkbasestation.RTKReferenceStationSource
import dji.sdk.keyvalue.value.rtkbasestation.RTKServiceState
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.rtk.RTKCenter
import dji.v5.manager.aircraft.rtk.network.INetworkServiceInfoListener
import dji.v5.manager.interfaces.INetworkRTKManager
import dji.v5.utils.common.LogUtils
import java.util.concurrent.CopyOnWriteArrayList

/** Shared by the flight page and both settings pages. No network polling thread. */
object RTKServiceCoordinator {
    data class Status(val source:RTKReferenceStationSource,val text:String,val error:Boolean=false)
    private data class Request(val source:RTKReferenceStationSource,val coordinate:CoordinateSystem?,
        val force:Boolean,val stopOnly:Boolean,val valid:()->Boolean,val result:(Boolean,String)->Unit)
    private val main=Handler(Looper.getMainLooper())
    private val gate=RtkOperationGate()
    private val states=HashMap<RTKReferenceStationSource,RTKServiceState>()
    private val listeners=CopyOnWriteArrayList<(Status)->Unit>()
    private val observed=HashSet<RTKReferenceStationSource>()
    private var queued:Request?=null
    private var status=Status(RTKReferenceStationSource.UNKNOWN,"等待网络RTK状态")
    private var activeSource=RTKReferenceStationSource.UNKNOWN
    private fun post(f:()->Unit){if(Looper.myLooper()==Looper.getMainLooper())f()else main.post(f)}
    fun addStatusListener(listener:(Status)->Unit){listeners.addIfAbsent(listener);post{listener(status)}}
    fun removeStatusListener(listener:(Status)->Unit){listeners.remove(listener)}
    fun start(source:RTKReferenceStationSource,coordinate:CoordinateSystem?=null,force:Boolean=false,isCurrent:()->Boolean={true},
              result:(Boolean,String)->Unit={_,_->})=post{submit(Request(source,coordinate,force,false,isCurrent,result))}
    fun stop(source:RTKReferenceStationSource,result:(Boolean,String)->Unit={_,_->})=
        post{submit(Request(source,null,true,true,{true},result))}

    private fun manager(source:RTKReferenceStationSource):INetworkRTKManager?=when(source){
        RTKReferenceStationSource.NTRIP_NETWORK_SERVICE->RTKCenter.getInstance().cmccrtkManager
        RTKReferenceStationSource.QX_NETWORK_SERVICE->RTKCenter.getInstance().qxrtkManager
        RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE->RTKCenter.getInstance().customRTKManager
        else->null
    }
    fun isTransmitting(state:RTKServiceState?)=state?.name in setOf("TRANSMITTING","RTCM_NORMAL","RTCM_CONNECTED")
    fun recordServiceState(source:RTKReferenceStationSource,value:RTKServiceState)=post{
        states[source]=value
        if(!gate.busy && source==activeSource && (!status.error || isTransmitting(value)))emit(Status(source,"服务状态：${value.name}"))
    }
    fun clearServiceStates()=post{states.clear()}
    private fun observe(){
        for(source in listOf(RTKReferenceStationSource.NTRIP_NETWORK_SERVICE,
            RTKReferenceStationSource.QX_NETWORK_SERVICE,RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE)){
            if(source in observed)continue
            try{manager(source)?.addNetworkRTKServiceInfoListener(object:INetworkServiceInfoListener{
                override fun onServiceStateUpdate(value:RTKServiceState?)=post{
                    if(value!=null)recordServiceState(source,value)
                }
                override fun onErrorCodeUpdate(error:IDJIError?)=post{
                    if(error!=null && source==activeSource){states.remove(source);emit(Status(source,"网络RTK错误：${error.description()}",true))}
                }
            });observed.add(source)}catch(e:Exception){LogUtils.i("RTK_SERVICE_COORDINATOR_V1","listener pending for $source: ${e.message}")}
        }
    }
    private fun emit(value:Status){if(status==value)return;status=value;for(listener in listeners)listener(value)}
    private fun submit(request:Request){
        try{observe()}catch(e:Exception){request.result(false,e.message ?: "RTK模块未就绪");return}
        if(!request.valid()){request.result(false,"RTK设置已变化，本次请求撤销");return}
        if(gate.busy){
            // Background requests never interrupt a user's pending selection.
            if(request.force){queued?.result?.invoke(false,"已由新的RTK设置接替");queued=request}
            else request.result(true,"已有RTK连接操作，等待其完成")
            return
        }
        val m=try{manager(request.source)}catch(e:Exception){request.result(false,"RTK模块未就绪：${e.message}");return}
            ?: run{request.result(false,"当前服务源不是网络RTK");return}
        activeSource=request.source
        if(!request.force && isTransmitting(states[request.source])){emit(Status(request.source,"差分服务已连接，等待或保持定位固定解"));request.result(true,"差分服务已连接");return}
        val token=gate.begin() ?: return
        fun finish(ok:Boolean,text:String){
            if(!gate.finish(token))return
            emit(Status(request.source,text,!ok));request.result(ok,text)
            val next=queued;queued=null;if(next!=null)submit(next)
        }
        main.postDelayed({if(gate.accepts(token))finish(false,"网络RTK启停超时，稍后自动重试")},30_000)
        fun beginWith(coordinate:CoordinateSystem?){
            if(!gate.accepts(token))return
            if(!request.valid()){finish(false,"RTK设置已变化，本次请求撤销");return}
            if(coordinate!=null)try{RTKUtil.saveRTKCoordinateSystem(request.source,coordinate)}catch(e:Exception){finish(false,"保存RTK坐标系失败：${e.message}");return}
            if(request.source==RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE && !request.stopOnly){
                val custom=RTKUtil.getRtkCustomNetworkSetting()
                if(custom==null || custom.serverAddress.isNullOrBlank() || (custom.port ?: 0) !in 1..65535){finish(false,"请填写自定义RTK地址和端口");return}
                m.customNetworkRTKSettings=custom
            }
            emit(Status(request.source,if(request.stopOnly)"正在停止网络RTK" else "正在连接网络RTK · ${coordinate?.name ?: "自定义"}"))
            LogUtils.i("RTK_SERVICE_COORDINATOR_V1","source=${request.source} coordinate=$coordinate stopOnly=${request.stopOnly}")
            try{m.stopNetworkRTKService(object:CommonCallbacks.CompletionCallback{
                override fun onFailure(error:IDJIError)=post{finish(false,"停止旧RTK会话失败：${error.description()}")}
                override fun onSuccess()=post{
                    if(!gate.accepts(token))return@post
                    if(!request.valid()){finish(false,"RTK设置已变化，本次请求撤销");return@post}
                    states.remove(request.source)
                    if(request.stopOnly){finish(true,"网络RTK已停止");return@post}
                    try{m.startNetworkRTKService(coordinate,object:CommonCallbacks.CompletionCallback{
                        override fun onFailure(error:IDJIError)=post{finish(false,"网络RTK启动失败：${error.description()}")}
                        override fun onSuccess()=post{finish(true,"启动请求已受理，等待差分数据和定位固定解")}
                    })}catch(e:Exception){finish(false,"网络RTK启动异常：${e.message}")}
                }
            })}catch(e:Exception){finish(false,"网络RTK停止异常：${e.message}")}
        }
        if(request.stopOnly || request.source==RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE){beginWith(null);return}
        val saved=request.coordinate ?: RTKUtil.getNetRTKCoordinateSystem(request.source)
        if(saved==CoordinateSystem.WGS84 || saved==CoordinateSystem.CGCS2000){beginWith(saved);return}
        // Keep an existing service's coordinate before using the documented
        // app's first-use fallback. The choice is persisted and visible in settings.
        var resolved=false
        fun resolve(value:CoordinateSystem?){
            if(resolved || !gate.accepts(token))return
            resolved=true
            val fallback=if(request.source==RTKReferenceStationSource.NTRIP_NETWORK_SERVICE)CoordinateSystem.WGS84 else CoordinateSystem.CGCS2000
            val choice=if(value==CoordinateSystem.WGS84 || value==CoordinateSystem.CGCS2000)value else fallback
            beginWith(choice)
        }
        main.postDelayed({resolve(null)},2_000)
        try{m.getNetworkRTKCoordinateSystem(object:CommonCallbacks.CompletionCallbackWithParam<CoordinateSystem>{
            override fun onSuccess(value:CoordinateSystem?)=post{resolve(value)}
            override fun onFailure(error:IDJIError)=post{resolve(null)}
        })}catch(e:Exception){resolve(null)}
    }
}
