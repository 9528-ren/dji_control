package com.airia.drone.videopro;

import static org.opencv.core.CvType.CV_8UC1;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Environment;
import android.text.TextUtils;

import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.data.LiveStreamData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.NetworkUtil;
import com.tencent.mars.xlog.Log;

import org.opencv.android.Utils;
import org.opencv.core.Mat;
import org.opencv.imgproc.Imgproc;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

import airia.airiaship.cn.RtmpApi;

public class ScreenEncodeManager {
    private static final String TAG = "Patrol@StreamScreenEncodeManager";
    private static final ScreenEncodeManager instance = new ScreenEncodeManager();
    private static String path =
            Environment.getExternalStorageDirectory().getAbsolutePath() + "/encode_android.h265";
    //帧率20 或者 30 都可以，30已经相对来说效果最好了
    private final int mFrameRate = 25;
    private final int TIMEOUT_TIME = 10000;
    public AtomicBoolean isRunning = new AtomicBoolean(false);
    Mat mBitmapMat, mRGBA2I420Mat;
    byte[] input = null;
    long pts = 0;
    long generateIndex = 0;
    int failCount = 0;
    byte[] return_buff = null;
    private MediaCodec mMediaCodec;
    private int mWidth = 1280;
    private int mHeight = 720;
    private String mRtmpUrl = "rtmp://172.10.40.69:1935";
    private String mRtmpParam = null;
    private MediaFormat mMediaFormat;
    private int mBitRate = 1228;
    private String mMimeType = "video/hevc";
    private String mStreamChannel = "compress_video";
    private int mStreamType = 3;
    private BufferedOutputStream outputStream;
    private Bitmap encodeBitmap;
    private int screenRtmpHandle = -1;
    private boolean isInitiative;

    private ScreenEncodeManager() {
    }

    public static ScreenEncodeManager getInstance() {
        return instance;
    }

    public void setMimeType(String mimeType) {
        Log.i(TAG, "setMimeType :" + mimeType);
        mMimeType = mimeType;
    }

    public void setWidthHeight(int width, int height) {
        Log.i(TAG, "setWidthHeight:" + width + " * " + height);
        mWidth = width;
        mHeight = height;
    }

    public void setBitRate(int bitRate) {
        Log.i(TAG, "setBitRate :" + bitRate);
        //传进来的是Kbit/s,所以要转换单位
        mBitRate = bitRate * 1000;
    }

    public void setStreamType(int streamType) {
        Log.i(TAG, "setStreamType :" + streamType);
        mStreamType = streamType;
    }

    public void setStreamUrl(String streamUrl) {
        Log.i(TAG, "setStreamUrl :" + streamUrl);
        mRtmpUrl = streamUrl;
    }

    public void setStreamParam(String param) {
        mRtmpParam = param;
    }

    public boolean isInitiative() {
        return isInitiative;
    }

    public void setInitiative(boolean initiative) {
        Log.i(TAG, "setInitiative :" + initiative);
        isInitiative = initiative;
    }

    public void setEncodeParams(LiveStreamData liveStreamData) {
        String mimeType = liveStreamData.getMimeType();
        if ("video/avc".equals(mimeType)) {
            setBitRate(Integer.parseInt(liveStreamData.getH264BiteRate()));
            setMimeType(mimeType);
            setStreamType(2);
            setStreamUrl(liveStreamData.getH264RtmpLink());
            setStreamParam(liveStreamData.getH264RtmpParam());
        } else if ("video/hevc".equals(mimeType)) {
            setBitRate(Integer.parseInt(liveStreamData.getH265BiteRate()));
            setMimeType(mimeType);
            setStreamType(3);
            setStreamUrl(liveStreamData.getH265RtmpLink());
            setStreamParam(liveStreamData.getH265RtmpParam());
        }
//        setWidthHeight(liveStreamData.getVideoWidth(), liveStreamData.getVideoHeight());
        setInitiative(liveStreamData.isInitiative());
    }

    public void initEncoder() {
        if (isRunning.compareAndSet(false, true)) {
            Log.i(TAG, "initEncoder start mMimeType:" + mMimeType + ";mBitRate: " + mBitRate);
            Log.i(TAG, "initEncoder mWidth :" + mWidth + ";mHeight:" + mHeight);
            mMediaFormat = MediaFormat.createVideoFormat(mMimeType, mWidth, mHeight);
            mMediaFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar);
            mMediaFormat.setInteger(MediaFormat.KEY_BIT_RATE, mBitRate);
            mMediaFormat.setInteger(MediaFormat.KEY_BITRATE_MODE, 2);
            mMediaFormat.setInteger(MediaFormat.KEY_FRAME_RATE, mFrameRate);
            mMediaFormat.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            try {
                mMediaCodec = MediaCodec.createEncoderByType(mMimeType);
                mMediaCodec.configure(mMediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                mMediaCodec.start();
            } catch (Exception e) {
                e.printStackTrace();
                Log.printErrStackTrace(TAG, e, "configure MediaCodec error");
            }
            /*AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    if (mStreamType == 3) {
                        EncodeApiUtil.reportOnPublish(getStreamChannel(), mWidth, mHeight);
                    }
                }
            });*/
            mBitmapMat = new Mat();
            mRGBA2I420Mat = new Mat(mHeight * 3 / 2, mWidth, CV_8UC1);
            return_buff = null;
            input = null;
            Log.i(TAG, "initEncoder end");
            AudioEncodeManager.getInstance().startAudio(screenRtmpHandle);
        }
    }

    @SuppressLint("NewApi")
    public boolean isSupportAvcCodec() {
        for (int j = MediaCodecList.getCodecCount() - 1; j >= 0; j--) {
            MediaCodecInfo codecInfo = MediaCodecList.getCodecInfoAt(j);
            String[] types = codecInfo.getSupportedTypes();
            for (int i = 0; i < types.length; i++) {
                if (types[i].equalsIgnoreCase("video/avc")) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isSupportHevcCodec() {
        MediaCodecList codecList = new MediaCodecList(0);
        MediaCodecInfo[] codecInfos = codecList.getCodecInfos();
        for (int i = 0; i < codecInfos.length; i++) {
            MediaCodecInfo codecInfo = codecInfos[i];
            if (codecInfo.isEncoder() && (codecInfo.getName().contains("hevc"))) {
                return true;
            }
        }
        return false;
    }

    public boolean isRunning() {
        return isRunning.get();
    }

    public void disconnectRtmp() {
        Log.i(TAG, "DisConnectRtmp start ");
        RtmpApi.getInstance().DisConnectRtmp(screenRtmpHandle);
        Log.i(TAG, "DisConnectRtmp end ");
    }

    public void releaseEncoder() {
        if (isRunning.compareAndSet(true, false)) {
            try {
                Log.i(TAG, "releaseEncoder start ");
                mMediaCodec.stop();
                mMediaCodec.release();
                if (outputStream != null) {
                    try {
                        outputStream.flush();
                        outputStream.close();
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
                mMediaCodec = null;
                mMediaFormat = null;
                mBitmapMat = null;
                mRGBA2I420Mat = null;
                if (encodeBitmap != null && !encodeBitmap.isRecycled()) {
                    encodeBitmap.recycle();
                    encodeBitmap = null;
                }
                AudioEncodeManager.getInstance().stopRecorder();
                disconnectRtmp();
                /*AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (mStreamType == 3) {
                            EncodeApiUtil.reportOnUnPublish(getStreamChannel());
                        }
                    }
                });*/
                Log.i(TAG, "releaseEncoder end ");
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private String getStreamChannel() {
        if (AiriaDroneStatus.getDroneStatus().sn != null) {
            mStreamChannel = AiriaDroneStatus.getDroneStatus().sn;
        }
        Log.i(TAG, "getStreamChannel:" + mStreamChannel);
        return mStreamChannel;
    }

    public int connectRtmp() {
        String url;
        if (isInitiative) {
            if (!TextUtils.isEmpty(mRtmpParam)) {
                url = String.format("%s/live/%s", mRtmpUrl, mRtmpParam);
            } else {
                url = mRtmpUrl + "/live/" + getStreamChannel();
            }
        } else {
            url = mRtmpUrl;
        }
        Log.i(TAG, "connectRtmp start url:" + url);
        screenRtmpHandle = RtmpApi.getInstance().connectRtmp(url);
        Log.i(TAG, "connectRtmp end：" + screenRtmpHandle);
        return screenRtmpHandle;

    }

    public void encodeAndSend(Bitmap bitmap) {
        Log.v(TAG, "encodeAndSend bitmap：" + bitmap + ";mBitmapMat:" + mBitmapMat + " ;isRunning: " + isRunning.get());
        if (bitmap != null) {
            encodeBitmap = bitmap;
        }
        if (isRunning.get() && encodeBitmap != null) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    long startTime = System.currentTimeMillis();
                    NetworkUtil.getNetSpeed(App.getInstance().getApplication());
                    Log.v(TAG, "encodeAndSend rgba2I420Mat start");
                    if (mBitmapMat != null && mRGBA2I420Mat != null) {
                        try {
                            Utils.bitmapToMat(encodeBitmap, mBitmapMat);
                            /*Imgproc.putText(mBitmapMat, NetworkUtil.getSpeedUploadInKByte() + " kB/s",
                                new Point(80, 80), FONT_ITALIC, 0.8, new Scalar(255, 0, 0), 2, 0, false);*/
                            Imgproc.cvtColor(mBitmapMat, mRGBA2I420Mat, Imgproc.COLOR_RGBA2YUV_I420);
                            if (return_buff == null) {
                                return_buff = new byte[(int) (mRGBA2I420Mat.width() * mRGBA2I420Mat.height() *
                                        mRGBA2I420Mat.channels())];
                            }
                            mRGBA2I420Mat.get(0, 0, return_buff);
                            Log.v(TAG, "encodeAndSend rgba2I420Mat end");
                            if (input == null) {
                                input = new byte[mWidth * mHeight * 3 / 2];
                            }
                            Log.v(TAG, "encodeAndSend: return_buff.length :" + return_buff.length + ";input.length:" +
                                    input.length);
                            I420ToNV12(return_buff, input, mWidth, mHeight);
                            Log.v(TAG,
                                    "encodeAndSend getNV21 end:" + (System.currentTimeMillis() - startTime));
                            Log.v(TAG, "encodeAndSend input:" + input);
                            if (bitmap != null && !bitmap.isRecycled()) {
                                bitmap.recycle();
                            }
                            if (input != null) {
                                try {
                                    ByteBuffer[] inputBuffers = mMediaCodec.getInputBuffers();
                                    ByteBuffer[] outputBuffers = mMediaCodec.getOutputBuffers();
                                    int inputBufferIndex = mMediaCodec.dequeueInputBuffer(-1);
                                    if (inputBufferIndex >= 0) {
                                        pts = computePresentationTime(generateIndex);
                                        ByteBuffer inputBuffer = inputBuffers[inputBufferIndex];
                                        inputBuffer.clear();
                                        inputBuffer.put(input);
                                        mMediaCodec.queueInputBuffer(inputBufferIndex, 0, input.length, pts, 0);
                                        generateIndex += 1;
                                    }

                                    MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
                                    int outputBufferIndex = mMediaCodec.dequeueOutputBuffer(bufferInfo, TIMEOUT_TIME);

                                    while (outputBufferIndex >= 0) {
                                        ByteBuffer outputBuffer = outputBuffers[outputBufferIndex];
                                        byte[] outData = new byte[bufferInfo.size];
                                        outputBuffer.get(outData);
                                        Log.v(TAG, "encodeAndSend SendData bufferInfo.size :" + bufferInfo.size +
                                                ";mStreamType:" + mStreamType);
                                        Log.v(TAG, "encodeAndSend SendData mWidth :" + mWidth + ";mHeight:" + mHeight);
                                        int result = RtmpApi.getInstance().SendData(screenRtmpHandle, outData, bufferInfo.size, mStreamType, mWidth, mHeight, mFrameRate);
                                        Log.i(TAG, "encodeAndSend SendData  result :" + result + "  flags = " +
                                                bufferInfo.flags);
                                        if (result != 0) {
                                            failCount++;
                                        }
                                        Log.v(TAG, "encodeAndSend SendData failCount :" + failCount);
//                                        if (mStreamType == 2 && outputStream != null) {
//                                            try {
//                                                outputStream.write(outData, 0, outData.length);
//                                            } catch (Exception e) {
//                                                try {
//                                                    if (outputStream != null) {
//                                                        outputStream.close();
//                                                    }
//                                                    outputStream = null;
//                                                } catch (IOException ex) {
//                                                    ex.printStackTrace();
//                                                }
//                                            }
//                                        }
                                        mMediaCodec.releaseOutputBuffer(outputBufferIndex, false);
                                        outputBufferIndex = mMediaCodec.dequeueOutputBuffer(bufferInfo, TIMEOUT_TIME);
                                    }
                                    Log.v(TAG, "encodeAndSend end :" + (System.currentTimeMillis() - startTime));
                                } catch (Throwable t) {
                                    t.printStackTrace();
                                }
                            }
                        } catch (Exception exception) {
                            Log.e(TAG, "encodeAndSend :" + exception);
                        }
                    }
                }
            });
        }
    }

    private void createFile() {
        path = Environment.getExternalStorageDirectory().getAbsolutePath() + "/"
                + DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis())
                + "_encode_android.h264";
        Log.i(TAG, "createFile :" + path);
        File file = new File(path);
        if (file.exists()) {
            file.delete();
        }
        try {
            outputStream = new BufferedOutputStream(new FileOutputStream(file));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    //I420 转 NV12数据
    private void I420ToNV12(byte[] I420, byte[] NV12, int width, int height) {
        int ySize = width * height;
        int yuvSize = width * height * 3 / 2;
        int uIndex = ySize;
        int vIndex = ySize * 5 / 4;
        System.arraycopy(I420, 0, NV12, 0, ySize);
        for (int i = ySize; i < yuvSize; i += 2) {
            NV12[i] = I420[uIndex++];
            NV12[i + 1] = I420[vIndex++];
        }
    }

    /**
     * Generates the presentation time for frame N, in microseconds.
     */
    private long computePresentationTime(long frameIndex) {
        return 132 + frameIndex * 1000000 / mFrameRate;
    }
}
