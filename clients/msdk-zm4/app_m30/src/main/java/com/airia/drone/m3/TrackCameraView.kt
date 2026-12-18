package com.airia.drone.m3

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.manager.datacenter.MediaDataCenter
import dji.v5.manager.interfaces.ICameraStreamManager

/** Route-only video surface; no changes to the shared UXSDK/voice flight view. */
internal class TrackCameraView(context:Context):TextureView(context),TextureView.SurfaceTextureListener {
    private var output:Surface?=null
    private var camera=ComponentIndexType.LEFT_OR_MAIN
    private var active=false
    var fill=true
        set(value){field=value;bind()}
    init {surfaceTextureListener=this}
    fun source(value:ComponentIndexType){camera=value;bind()}
    fun resume(){active=true;bind()}
    fun pause(){active=false;unbind()}
    fun close(){pause();output?.release();output=null}
    private fun unbind(){output?.let{try{MediaDataCenter.getInstance().cameraStreamManager.removeCameraStreamSurface(it)}catch(_:Throwable){}}}
    private fun bind(){
        unbind()
        if(!active || width<=0 || height<=0)return
        output?.let{try{MediaDataCenter.getInstance().cameraStreamManager.putCameraStreamSurface(camera,it,width,height,
            if(fill)ICameraStreamManager.ScaleType.CENTER_CROP else ICameraStreamManager.ScaleType.CENTER_INSIDE)}catch(_:Throwable){}}
    }
    override fun onSurfaceTextureAvailable(texture:SurfaceTexture,w:Int,h:Int){output=Surface(texture);bind()}
    override fun onSurfaceTextureSizeChanged(texture:SurfaceTexture,w:Int,h:Int){bind()}
    override fun onSurfaceTextureDestroyed(texture:SurfaceTexture):Boolean{unbind();output?.release();output=null;return true}
    override fun onSurfaceTextureUpdated(texture:SurfaceTexture){}
}
