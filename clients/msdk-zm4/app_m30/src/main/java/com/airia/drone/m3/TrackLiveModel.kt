package com.airia.drone.m3

import kotlin.math.*

/** Ordered measured samples, keyed by run and plan fingerprint. No interpolation. */
internal class TrackLiveModel {
    val points = ArrayList<M3TrackProtocol.TracePoint>()
    var header: M3TrackProtocol.TraceHeader? = null
        private set
    val runId: String get() = header?.runId ?: "-"
    fun clear() { points.clear();header=null }
    fun accept(page: M3TrackProtocol.TrackResult.TraceData): Boolean {
        val h=page.header
        if (h.offset<0 || h.count!=page.points.size || h.offset+h.count>h.total || h.total>36000) return false
        if (h.offset==0 && h.runId!=runId) clear()
        if (h.offset!=points.size || (header!=null && (h.runId!=runId || h.fingerprint!=header?.fingerprint))) return false
        var time=points.lastOrNull()?.elapsedMs ?: -1
        for ((i,p) in page.points.withIndex()) {
            if (p.sequence!=h.offset+i || p.elapsedMs<time || !M3TrackProtocol.validCoordinates(p.lat,p.lon)) return false
            time=p.elapsedMs
        }
        points.addAll(page.points);header=h;return true
    }
    fun matches(fingerprint: String): Boolean = fingerprint.isNotEmpty() && header?.fingerprint==fingerprint
    companion object {
        fun joins(a: M3TrackProtocol.TracePoint,b: M3TrackProtocol.TracePoint): Boolean =
            b.sequence==a.sequence+1 && b.elapsedMs-a.elapsedMs in 0..1500 &&
                a.phase.startsWith("return_")==b.phase.startsWith("return_")
        fun offset(lat: Double,lon: Double,originLat: Double,originLon: Double): Pair<Double,Double> =
            ((lon-originLon+540.0)%360.0-180.0)*Math.PI/180*6371000*cos(originLat*Math.PI/180) to
                (lat-originLat)*Math.PI/180*6371000
        fun deviation(p: M3TrackProtocol.TracePoint,plan: List<M3TrackProtocol.TrackPoint>,start: M3TrackProtocol.TracePoint): Pair<Double,Double>? {
            if (p.phase.startsWith("return_") || p.target !in 1..plan.size) return null
            val b=plan[p.target-1];val a=plan.getOrNull(p.target-2)
            val xy=offset(p.lat,p.lon,a?.lat ?: start.lat,a?.lon ?: start.lon)
            val target=offset(b.lat,b.lon,a?.lat ?: start.lat,a?.lon ?: start.lon)
            val norm=target.first*target.first+target.second*target.second
            val t=if(norm<1e-8) 1.0 else ((xy.first*target.first+xy.second*target.second)/norm).coerceIn(0.0,1.0)
            val horizontal=hypot(xy.first-t*target.first,xy.second-t*target.second)
            // Waypoints are flown sequentially to their recorded relative height.
            return horizontal to abs(p.relativeHeight-b.relH)
        }
    }
}
