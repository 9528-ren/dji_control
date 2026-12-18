package com.airia.drone.m3

/** Exact parameters sent to and acknowledged by the aircraft, independent of voice. */
internal data class TrackMotionSettings(
    val horizontal:Double=1.0,val up:Double=1.0,val down:Double=0.5,
    val rtkTolerance:Double=0.3,val gpsTolerance:Double=0.5
) {
    fun valid()=horizontal.isFinite() && horizontal in 0.3..3.0 &&
        up.isFinite() && up in 0.2..3.0 && down.isFinite() && down in 0.2..3.0 &&
        rtkTolerance.isFinite() && rtkTolerance in 0.2..0.8 &&
        gpsTolerance.isFinite() && gpsTolerance in 0.2..0.8
    fun wire()=listOf(horizontal,up,down,rtkTolerance,gpsTolerance).map(RouteSpeed::wire)
    fun acknowledges(fields:List<String>)=fields.size==5 && fields==wire()
    companion object {
        fun parse(values:List<String>):TrackMotionSettings? {
            if(values.size!=5)return null
            val p=values.map { it.trim().toDoubleOrNull()?.takeIf(Double::isFinite) ?: return null }
            return TrackMotionSettings(p[0],p[1],p[2],p[3],p[4]).takeIf { it.valid() }
        }
        fun returnHeight(aircraft:Int):Int?=aircraft.takeIf { it in 1..3 }?.times(10)
    }
}
