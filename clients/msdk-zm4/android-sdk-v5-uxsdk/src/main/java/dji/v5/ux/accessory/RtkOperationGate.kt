package dji.v5.ux.accessory

/** One in-flight service transition; tokens reject late stop/start callbacks. */
internal class RtkOperationGate {
    private var generation=0L
    private var active:Long?=null
    fun begin():Long? { if(active!=null)return null;return (++generation).also{active=it} }
    fun accepts(token:Long)=active==token
    fun finish(token:Long):Boolean {if(!accepts(token))return false;active=null;return true}
    val busy:Boolean get()=active!=null
}
