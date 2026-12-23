package com.airia.drone.m3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.CoordinateConverter
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.Polyline
import com.amap.api.maps.model.PolylineOptions
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.KeyTools
import dji.v5.manager.KeyManager

/** Reuses the project's AMap dependency/key; coordinate conversion is applied to all GPS points. */
internal class DiyuMiniMap(private val context: Context, private val host: FrameLayout, state: Bundle?) {
    private val handler = Handler(Looper.getMainLooper())
    private var resumed = false
    private var destroyed = false
    private var firstFix = true
    private var errorReported = false
    private var aircraft: Marker? = null
    private var home: Marker? = null
    private var path: Polyline? = null
    private val track = ArrayList<LatLng>()
    private val preferences = context.getSharedPreferences("diyu_flight_ui", Context.MODE_PRIVATE)
    private val mapView = TextureMapView(context)
    private val map: AMap
    private val caption = TextView(context)
    private val expand = TextView(context)
    var isExpanded = false
        private set
    private val tick = object : Runnable {
        override fun run() {
            if (!resumed || destroyed) return
            try {
                update()
            } catch (error: Exception) {
                caption.text = "地图 · 等待定位数据"
                if (!errorReported) android.util.Log.w("ZhiyuanMap", "Map status unavailable", error)
                errorReported = true
            }
            handler.postDelayed(this, 700L)
        }
    }

    init {
        mapView.onCreate(state?.getBundle("diyu.map"))
        host.addView(mapView, FrameLayout.LayoutParams(-1, -1))
        map = mapView.map
        map.uiSettings.isZoomControlsEnabled = false
        map.uiSettings.isMyLocationButtonEnabled = false
        map.uiSettings.isCompassEnabled = false
        map.uiSettings.setAllGesturesEnabled(false)
        map.mapType = AMap.MAP_TYPE_NORMAL
        caption.apply {
            text = "地图 · 飞行器未连接"; textSize = 11f; setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#C51B2430")); setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        host.addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        expand.apply {
            text = "⤢"; textSize = 24f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#C51B2430")); contentDescription = "放大或缩小地图"
            setOnClickListener { setExpanded(!isExpanded) }
        }
        host.addView(expand, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.BOTTOM or Gravity.END))
        map.setOnMapClickListener { if (!isExpanded) setExpanded(true) }
    }

    private fun update() {
        val keys = KeyManager.getInstance()
        val connected = keys.getValue(KeyTools.createKey(FlightControllerKey.KeyConnection)) == true
        if (!connected) {
            aircraft?.remove(); aircraft = null
            home?.remove(); home = null
            path?.remove(); path = null
            track.clear(); firstFix = true
            caption.text = "地图 · 飞行器未连接"
            return
        }
        val position = keys.getValue(KeyTools.createKey(FlightControllerKey.KeyAircraftLocation))
        val latitude = position?.latitude ?: Double.NaN
        val longitude = position?.longitude ?: Double.NaN
        if (!valid(latitude, longitude)) {
            aircraft?.isVisible = false
            caption.text = "地图 · 等待有效定位"
            return
        }
        val point = convert(latitude, longitude)
        val heading = keys.getValue(KeyTools.createKey(FlightControllerKey.KeyCompassHeading)) ?: 0.0
        if (aircraft == null) aircraft = map.addMarker(MarkerOptions().position(point).anchor(.5f, .5f)
            .setFlat(true).icon(BitmapDescriptorFactory.fromBitmap(markerBitmap(false))))
        aircraft?.apply { this.position = point; rotateAngle = -heading.toFloat(); isVisible = true }
        val homePosition = keys.getValue(KeyTools.createKey(FlightControllerKey.KeyHomeLocation))
        val homeLatitude = homePosition?.latitude ?: Double.NaN
        val homeLongitude = homePosition?.longitude ?: Double.NaN
        if (valid(homeLatitude, homeLongitude)) {
            val homePoint = convert(homeLatitude, homeLongitude)
            if (home == null) home = map.addMarker(MarkerOptions().position(homePoint)
                .anchor(.5f, .5f).icon(BitmapDescriptorFactory.fromBitmap(markerBitmap(true))))
            home?.position = homePoint
        } else { home?.remove(); home = null }
        if (preferences.getBoolean("show_trajectory", true)) {
            val last = track.lastOrNull()
            if (last == null || kotlin.math.abs(last.latitude - point.latitude) + kotlin.math.abs(last.longitude - point.longitude) > 0.00001) {
                track.add(point)
                if (track.size > 1500) track.removeAt(0)
            }
            if (track.size > 1) {
                if (path == null) path = map.addPolyline(PolylineOptions().addAll(track).width(4f).color(Color.CYAN))
                else path?.points = track.toList()
            }
        } else { path?.remove(); path = null; track.clear() }
        if (firstFix) { map.moveCamera(CameraUpdateFactory.newLatLngZoom(point, 17f)); firstFix = false }
        caption.text = "高德地图 · ${if (isExpanded) "可拖动缩放" else "点击放大"}"
    }

    fun setExpanded(expanded: Boolean) {
        isExpanded = expanded
        val params = host.layoutParams as FrameLayout.LayoutParams
        params.width = if (expanded) FrameLayout.LayoutParams.MATCH_PARENT else dp(220)
        params.height = if (expanded) FrameLayout.LayoutParams.MATCH_PARENT else dp(140)
        params.topMargin = if (expanded) dp(50) else 0
        params.leftMargin = if (expanded) dp(8) else dp(12)
        params.rightMargin = if (expanded) dp(8) else 0
        params.bottomMargin = dp(58)
        params.gravity = Gravity.BOTTOM or Gravity.START
        host.layoutParams = params
        map.uiSettings.setAllGesturesEnabled(expanded)
        expand.text = if (expanded) "⤡" else "⤢"
    }

    private fun valid(latitude: Double, longitude: Double) = latitude.isFinite() && longitude.isFinite() &&
        latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
        !(kotlin.math.abs(latitude) < 0.0000001 && kotlin.math.abs(longitude) < 0.0000001)

    private fun convert(latitude: Double, longitude: Double): LatLng = CoordinateConverter(context)
        .from(CoordinateConverter.CoordType.GPS).coord(LatLng(latitude, longitude)).convert()

    private fun markerBitmap(isHome: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(dp(26), dp(26), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (isHome) Color.rgb(67, 220, 150) else Color.WHITE }
        val size = bitmap.width.toFloat()
        if (isHome) {
            canvas.drawCircle(size / 2, size / 2, size * .43f, paint)
            paint.color = Color.BLACK; paint.textSize = size * .55f; paint.textAlign = Paint.Align.CENTER
            canvas.drawText("H", size / 2, size * .7f, paint)
        } else {
            val arrow = Path().apply { moveTo(size / 2, 0f); lineTo(size * .9f, size); lineTo(size / 2, size * .72f); lineTo(size * .1f, size); close() }
            canvas.drawPath(arrow, paint)
        }
        return bitmap
    }

    fun onResume() {
        if (destroyed) return
        mapView.onResume()
        val keys = KeyManager.getInstance()
        keys.cancelListen(this)
        keys.listen(KeyTools.createKey(FlightControllerKey.KeyConnection), this) { _, _ -> }
        keys.listen(KeyTools.createKey(FlightControllerKey.KeyAircraftLocation), this) { _, _ -> }
        keys.listen(KeyTools.createKey(FlightControllerKey.KeyHomeLocation), this) { _, _ -> }
        keys.listen(KeyTools.createKey(FlightControllerKey.KeyCompassHeading), this) { _, _ -> }
        resumed = true
        handler.removeCallbacks(tick); handler.post(tick)
    }
    fun onPause() {
        resumed = false; handler.removeCallbacks(tick)
        KeyManager.getInstance().cancelListen(this)
        if (!destroyed) mapView.onPause()
    }
    fun onSaveInstanceState(state: Bundle) { val mapState = Bundle(); mapView.onSaveInstanceState(mapState); state.putBundle("diyu.map", mapState) }
    fun onLowMemory() { if (!destroyed) mapView.onLowMemory() }
    fun onDestroy() {
        resumed = false; handler.removeCallbacks(tick)
        KeyManager.getInstance().cancelListen(this)
        if (!destroyed) { destroyed = true; mapView.onDestroy() }
    }
    private fun dp(value: Int) = (context.resources.displayMetrics.density * value).toInt()
}
