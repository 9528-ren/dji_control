//package com.airia.drone.core;
//
//import android.graphics.Bitmap;
//
//import com.fczw.aipatrol.data.Result;
//import com.fczw.authchecklib.CheckClient;
//import com.tencent.mars.xlog.Log;
//
//import java.nio.ByteBuffer;
//import java.util.List;
//import java.util.concurrent.atomic.AtomicBoolean;
//
//import cn.maicro.project.BBoxVector_CO;
//import cn.maicro.project.CorrectObject;
//
//public class AiriaRectifyUtil {
//    public final static AiriaRectifyUtil INSTANCE = new AiriaRectifyUtil();
//    private boolean isRectifyInitSucceed = false;
//
//    public boolean isUseNpu() {
//        return useNpu;
//    }
//
//    private boolean useNpu = true;
//    private BBoxVector_CO bBoxVector;
//    private long[] mAddress = {0xdeadbeaf};
//    private long startTime = 0;
//
//    private ByteBuffer argbbuffer;
//    private int bufferlength;
//
//    private AtomicBoolean doing = new AtomicBoolean(false);
//    //    private AtomicBoolean initing = new AtomicBoolean(false);
//    private AtomicBoolean isReleasing = new AtomicBoolean(false);
//
//    private String modeName;
//
//    private byte[] bitmap2ARGB(Bitmap bitmap) {
//        //返回可用于储存此位图像素的最小字节数
//        int bytes = bitmap.getAllocationByteCount();
//        if (argbbuffer == null || bytes != bufferlength) {
//            //  使用allocate()静态方法创建字节缓冲区
//            argbbuffer = ByteBuffer.allocate(bytes);
//            bufferlength = bytes;
//        }
//        argbbuffer.rewind();
//        // 将位图的像素复制到指定的缓冲区
//        bitmap.copyPixelsToBuffer(argbbuffer);
//        byte[] argb = argbbuffer.array();
//        return argb;
//    }
//
//    private AiriaRectifyUtil() {
//    }
//
//    public void init(byte[] modelBytes, String modeName, boolean useNpu,boolean isMmodel) {
//        this.useNpu = useNpu;
//        this.modeName = modeName;
//        if (useNpu) {
//            System.loadLibrary("DjIoom_h");
//        } else {
//            if(isMmodel){
//                System.loadLibrary("DjIoom_c_m");
//            } else {
//                System.loadLibrary("DjIoom_c");
//            }
//        }
//        bBoxVector = new BBoxVector_CO();
//
//        if (isRectifyInitSucceed) {
//            Log.i(CheckClient.getRRTT(), "-------jjpp-init_already");
//            return;
//        }
//        Log.d(CheckClient.getRRTT(), "----jjpp vs " + CorrectObject.Version());
//        Log.i(CheckClient.getRRTT(), "-------jjpp-init_start");
//        int initCode
//                = CorrectObject.Init(modelBytes, modelBytes.length, mAddress);
//        try {
//            Thread.sleep(300);
//        } catch (InterruptedException e) {
//            e.printStackTrace();
//        }
//        isRectifyInitSucceed = initCode == 0;
//        if (isRectifyInitSucceed) {
//            Log.i(CheckClient.getRRTT(), "jjpp-init_succeed");
//        } else {
//            Log.e(CheckClient.getRRTT(), " jjpp-init_fail,code=" + initCode);
//        }
//    }
//
//
//    public String getTargetFromBitmap(Bitmap bitmap) {
//        List<Result> resultsOfRectify = rectify(bitmap);
//        if (resultsOfRectify != null && !resultsOfRectify.isEmpty()) {
//            Result mostCloseResult = getCenterResult(resultsOfRectify);
//            return CheckClient.foi(mostCloseResult.label);
//        }
//        return "未知";
//    }
//
//    public Result getCenterResult(List<Result> resultsOfRectify) {
//        Result mostCloseResult = resultsOfRectify.get(0);
//        long distanceToTheCenter = 0;
//        for (Result result : resultsOfRectify) {
//            long rx = (result.x1 + result.x2) / 2;
//            long ry = (result.y1 + result.y2) / 2;
//            long r = Math.round(Math.sqrt(rx * rx + ry * ry));
//            if (distanceToTheCenter == 0) {
//                distanceToTheCenter = r;
//                mostCloseResult = result;
//            } else if (r < distanceToTheCenter) {
//                distanceToTheCenter = r;
//                mostCloseResult = result;
//            }
//        }
//        return mostCloseResult;
//    }
//
//    public List<Result> rectify(Bitmap bitmap) {
//        if (isReleasing.get()) {
//            Log.d(CheckClient.getRRTT(), "jjpp_XXX- 失败，释放中");
//            return null;
//        }
//        if (doing.compareAndSet(false, true)) {
//            try {
//                if (!isRectifyInitSucceed) {
//                    Log.d(CheckClient.getRRTT(), "jjpp_XXX- 失败，初始化未成功");
//                    doing.set(false);
//                    return null;
//                }
//                startTime = System.currentTimeMillis();
//                Log.i(CheckClient.getRRTT(), "jjpp_XXX-start");
//                int rectifyErrorCode = CorrectObject.Inference(mAddress[0], bitmap2ARGB(bitmap), bufferlength, bitmap.getWidth(), bitmap.getHeight(), bBoxVector);
//                if (rectifyErrorCode != 0) {
//                    Log.d(CheckClient.getRRTT(), "jjpp_XXX 失败，code=" + rectifyErrorCode);
//                    doing.set(false);
//                    return null;
//                }
//                Log.i(CheckClient.getRRTT(), "jjpp_XXX-end,costTime=" + (System.currentTimeMillis() - startTime));
//                doing.set(false);
//                return bBoxVector.getConvertedResults(0.25);
//            } catch (Exception e) {
//                e.printStackTrace();
//                doing.set(false);
//                return null;
//            }
//        } else {
//            return null;
//        }
//    }
//
//    public void release() {
//        if (isReleasing.compareAndSet(false, true)) {
//            try {
//                if (isRectifyInitSucceed) {
//                    while (doing.get()) {
//                        try {
//                            Thread.sleep(20);
//                        } catch (InterruptedException e) {
//                            Thread.currentThread().interrupt();
//                            isReleasing.set(false);
//                            return;
//                        }
//                    }
//                    int code = CorrectObject.Release(mAddress[0]);
//                    Log.d(CheckClient.getRRTT(), "jjpp_XXX 资源释放" + code);
//                    isRectifyInitSucceed = false;
//                }
//            } catch (Exception e) {
//                e.printStackTrace();
//            }
//            isReleasing.set(false);
//        }
//    }
//
//    public boolean isInitSucceed() {
//        return isRectifyInitSucceed;
//    }
//
//    public boolean isAvailable(boolean useNpu) {
//        boolean noNeedinit = isRectifyInitSucceed &&
//                (this.useNpu == useNpu);
//        Log.i(CheckClient.getRRTT(), "jjpp XXX test init_need=" + !noNeedinit + " " + isRectifyInitSucceed + " " + modeName + "=?" + this.modeName + " " + useNpu + "=?" + this.useNpu);
//        return noNeedinit;
//    }
//}
