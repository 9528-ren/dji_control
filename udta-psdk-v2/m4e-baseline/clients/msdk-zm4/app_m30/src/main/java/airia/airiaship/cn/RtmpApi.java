package airia.airiaship.cn;

import com.tencent.mars.xlog.Log;

public class RtmpApi {
    private static final RtmpApi instance = new RtmpApi();
    private static boolean isInit = false;

    private RtmpApi() {
    }

    public static RtmpApi getInstance() {
        return instance;
    }

    public void init() {
        if (!isInit) {
            initLib();
            InitRtmp();
            isInit = true;
            Log.i("RtmpApi", "init SUCCESS");
        }
    }

    public int connectRtmp(String url) {
        if (!isInit) {
            init();
        }
        return Connect(url);
    }

    public void release() {
        if (isInit) {
            FinalizeRtmp();
            isInit = false;
            Log.i("RtmpApi", "release SUCCESS");
        }
    }

    public void initLib() {
        System.loadLibrary("jnirtmpapi");
    }

    //程序开始初始化，只调用一次
    public native void InitRtmp();

    //程序退出前调用，只调用一次
    public native void FinalizeRtmp();

    //返回操作句柄，-1失败，大于等于0
    public native int Connect(String url);

    //开启音频调用
    public native void SetOnAudio(int handle);

    public native synchronized int SendData(int handle, byte[] buff, int size, int streamType, int Width, int iHeight, int framerate);

    public native void DisConnectRtmp(int handle);
}
