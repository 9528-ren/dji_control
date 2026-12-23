package com.fczw.aipatrol.data;

public class DJI_MSDK_BUG_LIST {

    /**
     *
     * 5.4.0出现一次，非必现。参见https://bugly.qq.com/v2/crash-reporting/crashes/9b3ac4abf1/556002?pid=1，
     * java.lang.ArrayIndexOutOfBoundsException
     *    src.length=4 srcPos=0 dst.length=73 dstPos=73 length=4
     *    java.lang.System.arraycopy(Native Method)
     *      dji.sdk.keyvalue.value.ByteStreamHelper.integerToBytes(ByteStreamHelper.java:4)
     *      dji.sdk.keyvalue.value.file.FileTaskRequest.toBytes(FileTaskRequest.java:7)
     *      dji.sdk.keyvalue.value.file.FileTaskRequest.toBytes(FileTaskRequest.java:9)
     *      dji.media.album.jni.JNIMediaTaskManager.fileTaskPushFront(JNIMediaTaskManager.java:1)
     *      dji.media.album.co_e.co_b(MediaTaskManager.java:2)
     *      dji.v5.manager.datacenter.media.MediaManager.co_p(MediaManager.java:18)
     *      dji.v5.manager.datacenter.media.MediaManager.co_a(MediaManager.java:144)
     *      dji.v5.manager.datacenter.media.MediaManager.access$lambda$9(Unknown Source:0)
     *      dji.v5.manager.datacenter.media.MediaManager$$Lambda$10.onValueChange(Unknown Source:6)
     *      dji.v5.common.utils.CallbackUtils.onValueChange(CallbackUtils.java:1)
     *      dji.v5.manager.KeyManager.co_a(KeyManager.java:1)
     *      dji.v5.manager.KeyManager.access$lambda$0(Unknown Source:0)
     *      dji.v5.manager.KeyManager$$Lambda$1.co_a(Unknown Source:2)
     *      dji.sdk.keyvalue.push.co_b.co_a(PushRecorder.java:60)
     *      dji.sdk.keyvalue.push.co_b.co_a(PushRecorder.java:50)
     *      dji.sdk.keyvalue.push.co_b.access$lambda$1(Unknown Source:0)
     *      dji.sdk.keyvalue.push.co_b$$Lambda$2.run(Unknown Source:8)
     *      android.os.Handler.handleCallback(Handler.java:883)
     *      android.os.Handler.dispatchMessage(Handler.java:100)
     */
    public static final boolean BUGLY_556002_FIXED = false;
}
