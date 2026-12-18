package com.airia.drone.m3

/** Only camera-generated media IDs are observations; an FPV frame is never a photo. */
internal class RoutePhotoSession {
    data class Observed(val index:Int,val lens:String,val point:Int?,val runId:String)
    var runId=""
        private set
    val observed=LinkedHashMap<Int,Observed>()
    private val seen=HashSet<String>()
    private var point=0
    private var validUntil=0L
    private var openedAt=0L
    var reviewPending=false
        private set
    fun baseline(index:Int,identity:String="") {seen.add("$index|$identity")}
    fun clear() {runId="";observed.clear();seen.clear();point=0;validUntil=0;reviewPending=false}
    fun event(e:M3TrackProtocol.TrackEvent,now:Long) {
        if(e.runId.isEmpty() || e.runId=="-")return
        if(e.state=="RUN" && e.detail in listOf("flying","heading_gimbal","photo_aim","photo_captured","photo_recenter","photo_complete")) {
            if(e.runId!=runId){runId=e.runId;observed.clear();point=0;reviewPending=false;validUntil=0}
            if(e.detail=="photo_aim"){point=e.idx;openedAt=now;validUntil=Long.MAX_VALUE}
            if(e.detail=="photo_captured")reviewPending=true
            if(e.detail=="photo_complete"){validUntil=now+2000;reviewPending=true}
        }
    }
    fun generated(index:Int,lens:String,now:Long,identity:String="") {
        if(!seen.add("$index|$identity") || runId.isEmpty())return
        observed[index]=Observed(index,lens,if(point>0 && now in openedAt..validUntil)point else null,runId)
        reviewPending=true
    }
    fun attempted() {reviewPending=false}
}
internal object RouteSpeed {
    const val MIN=0.3
    const val MAX=3.0
    fun parse(raw:String):Double? = raw.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in MIN..MAX }
    fun wire(value:Double)=java.lang.String.format(java.util.Locale.US,"%.3f",value)
}

/** Holds flight UI interlock until camera album exit is positively acknowledged. */
internal class PhotoAlbumGate {
    enum class Phase { IDLE,READING,DELETING,RESTORING,RESTORE_FAILED }
    var phase=Phase.IDLE
        private set
    private var epoch=0L
    val busy:Boolean get()=phase!=Phase.IDLE
    fun begin():Long? {if(busy)return null;phase=Phase.READING;return ++epoch}
    fun accepts(token:Long)=token==epoch && phase in listOf(Phase.READING,Phase.DELETING)
    fun beginDelete(token:Long):Boolean{if(token!=epoch || phase!=Phase.READING)return false;phase=Phase.DELETING;return true}
    fun endDelete(token:Long):Boolean{if(token!=epoch || phase!=Phase.DELETING)return false;phase=Phase.READING;return true}
    fun beginRestore():Long? {if(phase==Phase.RESTORING)return null;phase=Phase.RESTORING;return ++epoch}
    fun awaitingRestore(token:Long)=token==epoch && phase==Phase.RESTORING
    fun restoreFailed(token:Long):Boolean {if(!awaitingRestore(token))return false;phase=Phase.RESTORE_FAILED;return true}
    fun restored(token:Long):Boolean {
        if(token!=epoch || phase !in listOf(Phase.RESTORING,Phase.RESTORE_FAILED))return false
        phase=Phase.IDLE;return true
    }
}
internal object PhotoReviewPolicy {
    fun automatic(state:String?,stopConfirmed:Boolean,expanded:Boolean=false)=expanded &&
        (state in listOf("DONE","LANDED") || (state=="ABORT" && stopConfirmed))
}
