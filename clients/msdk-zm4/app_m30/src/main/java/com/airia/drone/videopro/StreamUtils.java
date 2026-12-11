package com.airia.drone.videopro;

import android.graphics.Bitmap;

import com.fczw.aipatrol.data.LiveStreamData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.lang.ref.WeakReference;

import dji.v5.ux.core.widget.fpv.FPVWidget;

public class StreamUtils {
    private static final String TAG = "Patrol@StreamUtils";
    private static final StreamUtils instance = new StreamUtils();
    OnLiveChangeListener onLiveChangeListener;
    private LiveStreamData liveStreamData;
    private boolean isStream = false;
    private WeakReference<FPVWidget> fpvWidgetWeakReference;

    private StreamUtils() {
    }

    public static StreamUtils getInstance() {
        return instance;
    }

    public void initStream(FPVWidget fpvWidget, OnLiveChangeListener liveChangeListener) {
        this.fpvWidgetWeakReference = new WeakReference<>(fpvWidget);
        this.onLiveChangeListener = liveChangeListener;
    }


    public void connect(String stream_url, int stream_zip) {
        liveStreamData = LiveStreamData.readStreamFileData();
        if (liveStreamData == null) {
            liveStreamData = LiveStreamData.getDefault();
        }
        if (stream_zip == 0 || stream_zip == 2) {
            liveStreamData.setMimeType("video/avc");
        }
        if (stream_zip == 1 || stream_zip == 3) {
            liveStreamData.setMimeType("video/hevc");
        }
        if ("video/avc".equals(liveStreamData.getMimeType())) {
            liveStreamData.setH264RtmpLink(stream_url);
        } else if ("video/hevc".equals(liveStreamData.getMimeType())) {
            liveStreamData.setH265RtmpLink(stream_url);
        }
        liveStreamData.setInitiative(false);
        EncodeManager.getInstance().setEncodeParams(liveStreamData);
        LiveStreamData.writeStreamFile(liveStreamData);
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                if (EncodeManager.getInstance().connectRtmp() >= 0) {
                    if (onLiveChangeListener != null) {
                        onLiveChangeListener.onStatusChanged(0);
                    }
                    if (fpvWidgetWeakReference != null) {
                        getBitmapAndSend(fpvWidgetWeakReference.get());
                    }
                    Log.i(TAG, "推流成功");
                    ToastUtils.setResultToToast("视频流推送成功");
                    isStream = true;
                } else {
                    Log.i(TAG, "推流失败");
                    ToastUtils.setResultToToast("连接失败，无法推视频流");
                    EncodeManager.getInstance().disconnectRtmp();
                    isStream = false;
                }
            }
        });
    }

    private void getBitmapAndSend(FPVWidget fpvWidget) {
        if (fpvWidget == null) {
            return;
        }
        Log.i(TAG, "getBitmapAndSend start");
        EncodeManager.getInstance().initEncoder();
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                    return;
                }
                while (EncodeManager.getInstance().isRunning()) {
                    long startTime = System.currentTimeMillis();
                    Log.v(TAG, "getBitmapAndSend getBitmap start");
                    try {
                        Bitmap bitmap = fpvWidget
                                .getBitmap(liveStreamData.getVideoWidth(), liveStreamData.getVideoHeight());
                        Log.v(TAG, "getBitmapAndSend getBitmap end " + bitmap.getWidth() + " " + bitmap.getHeight() +
                                " " + bitmap.hashCode() + " " + (System.currentTimeMillis() - startTime));
                        if (!bitmap.isRecycled()) {
                            EncodeManager.getInstance().encodeAndSend(bitmap);
                        }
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
                    } catch (Exception exception) {
                        Log.e(TAG, "getBitmapAndSend error:" + exception);
                    }
                }
            }
        });
    }

    public void release() {
        Log.i(TAG, "release: lvs start");
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                EncodeManager.getInstance().releaseEncoder();
                if (onLiveChangeListener != null) {
                    onLiveChangeListener.onStatusChanged(2);
                }
                onLiveChangeListener = null;
                ToastUtils.setResultToToast("停止推视频流");
                isStream = false;
                Log.i(TAG, "release: lvs end");
            }
        });
    }

    public void destroy() {
        if (fpvWidgetWeakReference != null) {
            fpvWidgetWeakReference.clear();
        }
        onLiveChangeListener = null;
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
}
