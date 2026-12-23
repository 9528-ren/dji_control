package com.airia.drone.videopro;

import android.annotation.TargetApi;
import android.content.Intent;
import android.graphics.Bitmap;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.util.DisplayMetrics;

import androidx.annotation.Nullable;

import com.fczw.aipatrol.data.LiveStreamData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;

public class ScreenStreamUtils {
    private static final String TAG = "Patrol@StreamScreenUtils";
    private static final ScreenStreamUtils instance = new ScreenStreamUtils();
    OnLiveChangeListener onLiveChangeListener;
    MediaProjection mediaProjection;
    ImageReader mImageReader;
    VirtualDisplay virtualDisplay;
    private LiveStreamData liveStreamData;
    private boolean isStream = false;
    private int mediaResultCode = 0;
    private Intent mediaResultData;
    private WeakReference<MediaProjectionManager> mMediaProjectionManagerWeakReference;

    public int getMediaResultCode() {
        return mediaResultCode;
    }

    public Intent getMediaResultData() {
        return mediaResultData;
    }

    public void setMediaResultCode(int result) {
        this.mediaResultCode = result;
    }

    public void setMediaResultData(Intent intent) {
        this.mediaResultData = intent;
    }

    public void setMediaProjectionManager(MediaProjectionManager mediaProjectionManager) {
        this.mMediaProjectionManagerWeakReference = new WeakReference<>(mediaProjectionManager);
    }

    public void destroy() {
        if (mMediaProjectionManagerWeakReference != null) {
            mMediaProjectionManagerWeakReference.clear();
        }
        onLiveChangeListener = null;
    }

    private ScreenStreamUtils() {
    }

    public static ScreenStreamUtils getInstance() {
        return instance;
    }

    public boolean initStream(OnLiveChangeListener liveChangeListener) {
        this.onLiveChangeListener = liveChangeListener;
        liveStreamData = LiveStreamData.readStreamFileData();
        if (liveStreamData == null) {
            liveStreamData = LiveStreamData.getDefault();
        }
        return initStream();
    }

    public boolean initStream() {
        mImageReader = ImageReader.newInstance(1280, 720, 0x1, 4); //ImageFormat.RGB_565
        return startVirtual();
    }

    public void connect(String stream_url, int stream_zip) {
        if (stream_zip == 0 || stream_zip == 1) {
            liveStreamData.setMimeType("video/avc");
        }
        if (stream_zip == 2 || stream_zip == 3) {
            liveStreamData.setMimeType("video/hevc");
        }

        if ("video/avc".equals(liveStreamData.getMimeType())) {
            liveStreamData.setH264RtmpLink(stream_url);
        } else if ("video/hevc".equals(liveStreamData.getMimeType())) {
            liveStreamData.setH265RtmpLink(stream_url);
        }
        liveStreamData.setInitiative(false);
        ScreenEncodeManager.getInstance().setEncodeParams(liveStreamData);
        LiveStreamData.writeStreamFile(liveStreamData);
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                if (ScreenEncodeManager.getInstance().connectRtmp() >= 0) {
                    if (onLiveChangeListener != null) {
                        onLiveChangeListener.onStatusChanged(0);
                    }
                    getBitmapAndSend();
                    Log.i(TAG, "推屏幕流成功");
                    ToastUtils.setResultToToast("屏幕流推送成功");
                    isStream = true;
                } else {
                    Log.i(TAG, "推屏幕流失败");
                    ToastUtils.setResultToToast("连接失败，无法推屏幕流");
                    ScreenEncodeManager.getInstance().disconnectRtmp();
                    isStream = false;
                }
            }
        });
    }

    public void getBitmapAndSend() {
        Log.i(TAG, "getBitmapAndSend start");
        ScreenEncodeManager.getInstance().initEncoder();
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                    return;
                }
                while (ScreenEncodeManager.getInstance().isRunning()) {
                    long startTime = System.currentTimeMillis();
                    Log.v(TAG, "getBitmapAndSend getBitmap start");
                    try {
                        Bitmap bitmap = startCapture();
                        if (bitmap != null) {
                            Log.v(TAG,
                                    "getBitmapAndSend getBitmap end " + bitmap.getWidth() + " " + bitmap.getHeight() +
                                            " " + bitmap.hashCode() + " " + (System.currentTimeMillis() - startTime));
                        }
                        ScreenEncodeManager.getInstance().encodeAndSend(bitmap);
                        Log.v(TAG, "getBitmapAndSend encodeAndSend end:" + (System.currentTimeMillis() - startTime));
                        if (System.currentTimeMillis() - startTime < 40 &&
                                0 < System.currentTimeMillis() - startTime) {
                            try {
                                Thread.sleep(Math.max(40 - (System.currentTimeMillis() - startTime), 0));
                            } catch (InterruptedException e) {
                                Log.e(TAG, "getBitmapAndSend sleep time Exception :" + e.toString());
                                Thread.currentThread().interrupt();
                                break;
                            }
                        }
                        Log.v(TAG, "getBitmapAndSend end :" + (System.currentTimeMillis() - startTime));
                        /*Bitmap mScreenBitmap = Bitmap.createBitmap(liveStreamData.getVideoWidth(), liveStreamData.getVideoHeight(), Bitmap.Config.ARGB_8888);
                        PixelCopy.request(getWindow(), mScreenBitmap, copyResult -> {
                            if (PixelCopy.SUCCESS == copyResult) {
                                Log.i(TAG, "onPixelCopyFinished SUCCESS ");
                                Log.i(TAG, "getBitmapAndSend getBitmap end " + mScreenBitmap.getWidth() + " " + mScreenBitmap.getHeight() +
                                        " " + mScreenBitmap.hashCode() + " " + (System.currentTimeMillis() - startTime));
                                if (!mScreenBitmap.isRecycled()) {
                                    ScreenEncodeManager.getInstance().encodeAndSend(mScreenBitmap);
                                }
                                Log.i(TAG, "getBitmapAndSend encodeAndSend end:" + (System.currentTimeMillis() - startTime));
                                if (System.currentTimeMillis() - startTime < 40 &&
                                        0 < System.currentTimeMillis() - startTime) {
                                    try {
                                        Thread.sleep(Math.max(40 - (System.currentTimeMillis() - startTime), 0));
                                    } catch (InterruptedException e) {
                                        Log.i(TAG, "getBitmapAndSend sleep time Exception :" + e.toString());
                                        Thread.currentThread().interrupt();
                                        return;
                                    }
                                }
                                Log.i(TAG, "getBitmapAndSend end :" + (System.currentTimeMillis() - startTime));
                            } else {
                                Log.i(TAG, "onPixelCopyFinished FAILED");
                            }
                        }, new Handler(Looper.getMainLooper()));*/
                    } catch (Exception exception) {
                        Log.e(TAG, "getBitmapAndSend error:" + exception);
                    }
                }
            }
        });
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    private @Nullable Bitmap startCapture() {
        Image image = mImageReader.acquireLatestImage();
        if (image != null) {
            int width = image.getWidth();
            int height = image.getHeight();
            final Image.Plane[] planes = image.getPlanes();
            final ByteBuffer buffer = planes[0].getBuffer();
            int pixelStride = planes[0].getPixelStride();
            int rowStride = planes[0].getRowStride();
            int rowPadding = rowStride - pixelStride * width;
            Bitmap bitmap = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888);
            bitmap.copyPixelsFromBuffer(buffer);
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, width, height);
            image.close();
            Log.v(TAG, "image data captured");
            return bitmap;
        }
        return null;
    }

    public void release() {
        Log.i(TAG, "release: lvs start");
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                ScreenEncodeManager.getInstance().releaseEncoder();
                tearDownMediaProjection();
                stopVirtual();
                if (onLiveChangeListener != null) {
                    onLiveChangeListener.onStatusChanged(2);
                }
                ToastUtils.setResultToToast("停止推屏幕流");
                isStream = false;
                Log.i(TAG, "release: lvs end");
            }
        });
    }

    public boolean getIsStream() {
        Log.v(TAG, "getIsStream :" + isStream);
        return isStream;
    }

    public void setIsStream(boolean isStream) {
        this.isStream = isStream;
    }

    public interface OnLiveChangeListener {
        void onStatusChanged(int var1);
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    public boolean startVirtual() {
        if (mediaProjection != null) {
            Log.i(TAG, "want to display virtual");
        } else {
            Log.i(TAG, "start screen capture intent");
            Log.i(TAG, "want to build mediaprojection and display virtual");
            setUpMediaProjection();
        }
        return virtualDisplay();
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    public void setUpMediaProjection() {
        mediaProjection = mMediaProjectionManagerWeakReference.get().getMediaProjection(mediaResultCode, mediaResultData);
        Log.i(TAG, "mMediaProjection defined");
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    public boolean virtualDisplay() {
        if (mediaProjection != null) {
            virtualDisplay = mediaProjection.createVirtualDisplay("screen-mirror", 1280, 720, DisplayMetrics.DENSITY_MEDIUM, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, mImageReader
                    .getSurface(), null, null);
            Log.i(TAG, "virtual displayed");
            return true;
        } else {
            Log.i(TAG, "virtual displayed fail");
            return false;
        }
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    public void tearDownMediaProjection() {
        if (mediaProjection != null) {
            mediaProjection.stop();
            mediaProjection = null;
        }
        Log.i(TAG, "mMediaProjection undefined");
    }

    public void stopVirtual() {
        if (virtualDisplay == null) {
            return;
        }
        virtualDisplay.release();
        virtualDisplay = null;
        Log.i(TAG, "virtual display stopped");
    }
}
