package com.airia.drone.m3

/** Snapshot identity, including camera/card, prevents reused file indexes deleting a new photo. */
internal data class PhotoIdentity(val source:String,val index:Int,val name:String,val size:Long,val date:String)
internal object PhotoDeletePlan {
    fun matches(requested:List<PhotoIdentity>,fresh:List<PhotoIdentity>):Boolean {
        if(requested.isEmpty() || requested.distinct().size!=requested.size || requested.map{it.source}.distinct().size!=1)return false
        val counts=fresh.groupingBy{it}.eachCount()
        return requested.all{it.name.isNotBlank() && counts[it]==1}
    }
}
