/**
 *
 * Created by 公众号：字节流动 on 2021/3/12.
 * https://github.com/githubhaohao/NDK_OpenGLES_3_0
 * 最新文章首发于公众号：字节流动，有疑问或者技术交流可以添加微信 Byte-Flow ,领取视频教程, 拉你进技术交流群
 *
 * */

package com.airia.drone.openGL;

import com.tencent.mars.xlog.Log;

public class MyNativeRender {
    public static final Object lock = new Object();
    public static PcGLRender ref = null;

    static {
        System.loadLibrary("native-render");
    }

    public MyNativeRender() {
    }

    public void onSurfaceCreated(PcGLRender ref) {
        synchronized (lock) {
            if (MyNativeRender.ref != null) {
                native_UnInit();
            }
            native_OnSurfaceCreated();
            MyNativeRender.ref = ref;
        }
    }


    public void onSurfaceChanged(PcGLRender ref,int width, int height) {
        synchronized (lock) {
            if (MyNativeRender.ref == ref) {
                native_OnSurfaceChanged(width, height);
            }
        }
    }

    public void onDrawFrame(PcGLRender ref) {
        synchronized (lock) {
            if (MyNativeRender.ref == ref) {
                try {
                    native_OnDrawFrame();
                } catch (Exception e) {
                    Log.e("MyNativeRender", "Error in onDrawFrame", e);
                }
            }
        }
    }

    public void unInit(PcGLRender ref) {
        synchronized (lock) {
            if (MyNativeRender.ref == ref) {
                native_UnInit();
            }
        }
    }

    public void updateTransformMatrix(PcGLRender ref, float rotateX, float rotateY, float scaleX, float scaleY) {
        synchronized (lock) {
            if (MyNativeRender.ref == ref) {
                native_UpdateTransformMatrix(rotateX, rotateY, scaleX, scaleY);
            }
        }
    }

    public void clear(PcGLRender ref) {
        synchronized (lock) {
            if (MyNativeRender.ref == ref) {
                native_clear();
            }
        }
    }

    public void setPointData(PcGLRender ref, float[] pointData, int pointDataLength, float[] bounds) {
        synchronized (lock) {
            if (MyNativeRender.ref == ref) {
                native_setPointData(pointData,pointDataLength,bounds[0],bounds[1],bounds[2],bounds[3],bounds[4],bounds[5]);
            }
        }
    }

    public void setPointOtherData(PcGLRender ref, float[] pointData, int pointDataLength) {
        synchronized (lock) {
            if (MyNativeRender.ref == ref) {
                native_setPointOtherData(pointData,pointDataLength);
            }
        }
    }


    public native void native_Init();

    private native void native_UnInit();

//    public native void native_SetParamsInt(int paramType, int value0, int value1);

//    public native void native_SetParamsFloat(int paramType, float value0, float value1);

    private native void native_UpdateTransformMatrix(float rotateX, float rotateY, float scaleX, float scaleY);

/*    public native void native_SetImageData(int format, int width, int height, byte[] bytes);

    public native void native_SetImageDataWithIndex(int index, int format, int width, int height, byte[] bytes);

    public native void native_SetAudioData(short[] audioData);*/

    private native void native_OnSurfaceCreated();

    private native void native_OnSurfaceChanged(int width, int height);

    private native void native_OnDrawFrame();
    private native void native_clear();
    private native void native_setPointData(float[] pointData, int pointDataLength,float minX,float minY,float minZ,float maxX,float maxY,float maxZ);
    private native void native_setPointOtherData(float[] pointData,int pointDataLength);
    private native void native_toPrincipalDirection();
}
