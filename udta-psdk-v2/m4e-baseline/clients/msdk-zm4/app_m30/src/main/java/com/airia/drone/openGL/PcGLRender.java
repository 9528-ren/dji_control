package com.airia.drone.openGL;

import android.opengl.GLSurfaceView;
import java.util.Arrays;

import com.airia.drone.payload.core.DynamicFloatArray;
import com.airia.drone.payload.data.PlPointCloudInfo;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class PcGLRender implements GLSurfaceView.Renderer {
    private static final String TAG = "MyGLRender";
    private final GLSurfaceView mContainer;
    private MyNativeRender mNativeRender;

    /*private HandlerThread mRenderThread;
    private Handler mRenderHandler;*/

    public PcGLRender(GLSurfaceView container) {
        this.mContainer = container;
        mNativeRender = new  MyNativeRender();
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        /*mRenderHandler.post(() -> {
        });*/
        Log.i(TAG, "(%s)onSurfaceCreated", Thread.currentThread().getId());
        mNativeRender.onSurfaceCreated(this);
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        /*mRenderHandler.post(() -> {
        });*/
        Log.i(TAG, "(%s)onSurfaceChanged, w: %s, h: %s", Thread.currentThread().getId(), width, height);
        mNativeRender.onSurfaceChanged(this, width, height);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        //Log.i(TAG, "(%s)onDrawFrame", Thread.currentThread().getId());
        refreshPointData();
        mNativeRender.onDrawFrame(this);
    }

    public void init() {
        Log.i(TAG, "init");

        //mNativeRender.init();

        /*mRenderThread = new HandlerThread("render-thread");
        mRenderThread.start();
        mRenderHandler = new Handler(mRenderThread.getLooper());*/
    }

    public void unInit() {
        Log.i(TAG, "(%s)uninit", Thread.currentThread().getId());

        /*if (mRenderHandler != null) {
            mRenderHandler.removeCallbacksAndMessages(null);
            mRenderHandler = null;
        }
        if (mRenderThread!= null) {
            mRenderThread.quit();
            mRenderThread = null;
        }*/

        mContainer.queueEvent(() -> {
            mNativeRender.unInit(this);

            mPlPointCloudInfo.clear();
        });
    }

    public void updateTransformMatrix(float rotateX, float rotateY, float scaleX, float scaleY) {
        mContainer.queueEvent(() -> {
            mNativeRender.updateTransformMatrix(this, rotateX, rotateY, scaleX, scaleY);
        });
    }

    private PlPointCloudInfo mPlPointCloudInfo = PlPointCloudInfo.buildEmpty();
    private boolean needClear;

    public void clear() {
        mContainer.queueEvent(() -> {
            needClear = true;
        });

        mContainer.requestRender();
    }

    public void addPointCloudData(float[] xyz, float[] rgb) {
        mContainer.queueEvent(() -> {
            mPlPointCloudInfo.addSegment(xyz, rgb);
            //mContainer.requestRender();
        });
        mContainer.requestRender();
    }

    public void addPointCloudData(DynamicFloatArray xyz, DynamicFloatArray rgb) {
        Log.i(TAG, "add pc data: %s, %s", xyz.size(), rgb.size());
        mContainer.queueEvent(() -> {
            int size = mPlPointCloudInfo.addSegment(xyz, rgb);
            Log.i(TAG, "add pc data ac: %s, %s", size, size);
            //mContainer.requestRender();
        });
        mContainer.requestRender();
    }

    private String mPcFilePath;

    public void setPcFilePath(String path) {
        mPcFilePath = path;
    }

    // x,y,z
    private void refreshPointData() {
        try {
            if (mPcFilePath != null) {
                DynamicFloatArray data = new DynamicFloatArray();
                DynamicFloatArray dataColor = new DynamicFloatArray();
                PcFileUtil.readPointCloud(mPcFilePath, data, dataColor);
                //DynamicFloatArray data = PcFileUtil.readPointCloudWGS84(mContainer.getContext(), mPcFilePath/*, mBounds*/);
                //DynamicFloatArray dataColor = PcFileUtil.readPointCloudColor(mContainer.getContext(), mPcFilePath, 1);
                mPlPointCloudInfo.addSegment(data, dataColor);
                mPcFilePath = null;
            }
        } catch (Exception e) {
            Log.e(TAG, "(%s)refreshPointData, e: %s", Thread.currentThread().getId(), e);
            mPcFilePath = null;
        }

        if (needClear) {
           needClear = false;

           Log.i(TAG, "clear");
           mNativeRender.clear(this);
           return;
       }

        int xyzCount = mPlPointCloudInfo.getXyzCount();
        int rgbCount = mPlPointCloudInfo.getRgbCount();
        if (xyzCount > 0 && rgbCount > 0) {
            float[] pointData = mPlPointCloudInfo.getXyz();
            float[] pointOtherData = mPlPointCloudInfo.getRgb();
            float[] bounds = mPlPointCloudInfo.getBound();
            
            mNativeRender.setPointData(this, pointData, xyzCount, bounds);
            mNativeRender.setPointOtherData(this, pointOtherData, rgbCount);
            //mContainer.requestRender();  
            
            mPlPointCloudInfo.clear();
        }
    }
}
