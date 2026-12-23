package com.airia.drone.core;

import android.graphics.Bitmap;

import com.airia.drone.data.PARData;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.authchecklib.CheckClient;
import com.tencent.mars.xlog.Log;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.maicro.ai.WrappedByteArray;
import cn.maicro.fb.AiResults;
import cn.maicro.util.AlgoRunner;
import cn.maicro.util.Result;
import cn.maicro.util.ResultConvertUtil;

public class AiriaDetectUtil {

    private static final String TAG = "AiriaDetectUtil";
    public static AiriaDetectUtil INSTANCE = new AiriaDetectUtil();
    private final AtomicBoolean doing = new AtomicBoolean(false);
    private final AtomicBoolean isReleasing = new AtomicBoolean(false);
    private AiProvider.ModelType currentModelType;
    private boolean isPmInitSucceed = false;

    private long startTime = 0;
    private ByteBuffer argbbuffer;
    private int bufferlength;
    private String currentModelName = "";
    private AlgoRunner mAlgoRunner;

    private AiriaDetectUtil() {
    }

    private byte[] bitmap2ARGB(Bitmap bitmap) {
        Bitmap tmp = PARData.getBetterBitmap("图像增强", bitmap.getWidth(),
                bitmap.getHeight(), bitmap);
        //返回可用于储存此位图像素的最小字节数
        int bytes = tmp.getAllocationByteCount();
        if (argbbuffer == null || bytes != bufferlength) {
            //  使用allocate()静态方法创建字节缓冲区
            argbbuffer = ByteBuffer.allocate(bytes);
            bufferlength = bytes;
        }
        argbbuffer.rewind();
        // 将位图的像素复制到指定的缓冲区
        tmp.copyPixelsToBuffer(argbbuffer);
        byte[] argb = argbbuffer.array();
        tmp.recycle();
        return argb;
    }

    public String getTargetFromBitmap(Bitmap bitmap) {
        List<Result> resultsOfRectify = identify(bitmap);
        if (resultsOfRectify != null && !resultsOfRectify.isEmpty()) {
            Result mostCloseResult = getLargerAndCenterResult(resultsOfRectify);
            return CheckClient.foi(mostCloseResult.label);
        }
        return "未知";
    }

    /**
     * 本方法主要用于筛选纠偏目标
     * 1.找到视野内最大的两个目标
     * 2.如果目标框大小接近，选择更靠近画面中心的那个
     *
     * @param resultsOfRectify
     * @return
     */
    public Result getLargerAndCenterResult(List<Result> resultsOfRectify) {
        if (resultsOfRectify.get(0).label == 1) {
            try {
                Collections.sort(resultsOfRectify, new Comparator<Result>() {
                    @Override
                    public int compare(Result o1, Result o2) {
                        return (int) (o1.getTargetRectCenterDistanceToViewCenter(960, 720) -
                                o2.getTargetRectCenterDistanceToViewCenter(960, 720));
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
            return resultsOfRectify.get(0);
        }
        try {
            Collections.sort(resultsOfRectify, new Comparator<Result>() {
                @Override
                public int compare(Result o1, Result o2) {
                    return o1.getTargetRectArea() - o2.getTargetRectArea();
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (resultsOfRectify.size() >= 2) {
            if (resultsOfRectify.get(resultsOfRectify.size() - 1).getTargetRectArea() - resultsOfRectify.get(resultsOfRectify.size() - 2).getTargetRectArea() < 100) {
                return resultsOfRectify.get(resultsOfRectify.size() - 1).getTargetRectCenterDistanceToViewCenter(960, 720) <
                        resultsOfRectify.get(resultsOfRectify.size() - 2).getTargetRectCenterDistanceToViewCenter(960, 720) ?
                        resultsOfRectify.get(resultsOfRectify.size() - 1) : resultsOfRectify.get(resultsOfRectify.size() - 2);
            } else {
                return resultsOfRectify.get(resultsOfRectify.size() - 1);
            }
        } else {
            return resultsOfRectify.get(resultsOfRectify.size() - 1);
        }
    }

    public void initAlgo(String libAbsolutePath, byte[] modelData, AiProvider.ModelType modelType) {
        if (isPmInitSucceed && currentModelType == modelType) {
            Log.i(CheckClient.getRRTT(), "-------jjkk-init_already");
            return;
        }
        if (modelData == null || modelData.length == 0) {
            Log.i(CheckClient.getRRTT(), "-------jjkk-init_fail no data");
            return;
        }

        mAlgoRunner = new AlgoRunner(libAbsolutePath, modelData);
        isPmInitSucceed = mAlgoRunner.IsAvailable();
        if (isPmInitSucceed) {
            currentModelType = modelType;
            currentModelName = modelType.modelName;
            Log.i(CheckClient.getRRTT(), "jjkk-init_succeed:" + modelType);
        } else {
            Log.e(CheckClient.getRRTT(), " jjkk-init_fail ");
        }
    }

    public List<Result> identify(Bitmap bitmap) {
        return identify(bitmap, 0);//测试识别塔顶旋转框时改为6  // 测试输电塔头关键点改为8
    }

    public List<Result> identify(Bitmap bitmap, int flag) {
        if (isReleasing.get()) {
            Log.d(CheckClient.getRRTT(), "jjkk_XXX- 失败，释放中");
            return null;
        }
        if (doing.compareAndSet(false, true)) {
            try {
                if (!isPmInitSucceed) {
                    Log.d(CheckClient.getRRTT(), "jjkk_XXX- 失败，初始化未成功");
                    doing.set(false);
                    return null;
                }
                startTime = System.currentTimeMillis();
                Log.i(CheckClient.getRRTT(), "jjkk_XXX-start:" + currentModelName);
                long costTime = 0;
                List<Result> results = null;
                if (currentModelType.version > 0) {
                    if (mAlgoRunner == null) {
                        Log.d(CheckClient.getRRTT(), "jjkk_XXX- 失败，已释放资源");
                        doing.set(false);
                        return null;
                    }
                    WrappedByteArray fbResult = new WrappedByteArray();
                    mAlgoRunner.Inference(fbResult, bitmap, flag);
                    AiResults aiResults = AlgoRunner.GetAiResults(fbResult);
                    results = ResultConvertUtil.getResultsFromAlgoResults(aiResults);
                }
                costTime = (System.currentTimeMillis() - startTime);
                Log.i(CheckClient.getRRTT(), "jjkk_XXX-end,costTime=" + costTime);
                if (results != null && !results.isEmpty()) {
                    results.get(0).detectTime = costTime;
                }
                doing.set(false);
                return results;
            } catch (Exception e) {
               Log.printErrStackTrace(TAG,e,"识别异常");
                doing.set(false);
                return null;
            }
        } else {
            return null;
        }
    }

    public void release() {
        if (isReleasing.compareAndSet(false, true)) {
            try {
                if (isPmInitSucceed) {
                    while (doing.get()) {
                        try {
                            Thread.sleep(20);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            isReleasing.set(false);
                            return;
                        }
                    }
                    int code = -1;
                    if (currentModelType.version > 0) {
                        mAlgoRunner = null;
                    }
                    isPmInitSucceed = false;
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            isReleasing.set(false);
        }
    }

    public boolean isAvailable(AiProvider.ModelType modelType) {
        boolean noNeedinit = isPmInitSucceed && currentModelType == modelType;
        Log.i(CheckClient.getRRTT(), "jjkk XXX test pmInitSucceed=" + isPmInitSucceed
                + ", modeType=" + modelType + " sameM?" + (currentModelType == modelType));
        return noNeedinit;
    }

    public boolean isInitSucceed() {
        return isPmInitSucceed;
    }


}
