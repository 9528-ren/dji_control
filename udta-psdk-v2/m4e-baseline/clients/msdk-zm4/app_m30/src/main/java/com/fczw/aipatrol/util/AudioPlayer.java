package com.fczw.aipatrol.util;

import android.content.Context;
import android.media.MediaPlayer;

import com.tencent.mars.xlog.Log;

import java.util.HashMap;

import cn.maicro.type.MaicroVoice;
import dji.v5.ux.core.util.AudioUtil;


public class AudioPlayer {


    private static MediaPlayer mMediaPlayer;  //播放录音文件
    private static boolean isPause = false;

    static {
        if (mMediaPlayer == null) {
            mMediaPlayer = new MediaPlayer();
            mMediaPlayer.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    mMediaPlayer.reset();
                    return false;
                }
            });
        }
    }

    private static HashMap<Integer, String> voiceRawList = null;


    private static MediaPlayer.OnCompletionListener onCompletionListenter = new MediaPlayer.OnCompletionListener() {
        @Override
        public void onCompletion(MediaPlayer mp) {
            Log.i("VOICE", "播放语音完毕");
        }
    };

    public static void cancelPlayMaicroVoice(MaicroVoice maicroVoice) {
        AiriaThreadPoolManager.execute(() -> {
            AudioUtil.cancelPlay(maicroVoice.rawId);
        });
    }

    public static void playMaicroVoice(Context context, MaicroVoice maicroVoice, boolean ignoreWhenBusy) {
        Log.i("AudioPlayer", "申请播放语音: " + maicroVoice.description + maicroVoice.rawId);
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                AudioUtil.playSound(context, maicroVoice.rawId, ignoreWhenBusy);
            }
        });
    }

    public static void playMaicroVoice(Context context, MaicroVoice maicroVoice) {
        playMaicroVoice(context, maicroVoice, true);
//        if(mMediaPlayer==null){
//            mMediaPlayer = new MediaPlayer();
//            mMediaPlayer.setOnErrorListener( new MediaPlayer.OnErrorListener() {
//                @Override
//                public boolean onError(MediaPlayer mp, int what, int extra) {
//                    mMediaPlayer.reset();
//                    return false;
//                }
//            });
//        }else{
//            mMediaPlayer.reset();
//        }
//        try {
//            mMediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
//            mMediaPlayer.setOnCompletionListener(onCompletionListenter);
//            AssetFileDescriptor afd = context.getResources().openRawResourceFd(rawId);
//            mMediaPlayer.setDataSource(afd.getFileDescriptor(),afd.getStartOffset(),afd.getLength());
//            mMediaPlayer.prepare();
//            Log.i("VOICE","播放语音开始");
//            mMediaPlayer.start();
//        } catch (Exception e) {
//            Log.printErrStackTrace("VOICE",e,"语音提示播放异常");
//        }
    }

    /**
     * 暂停
     */
    public synchronized static void pause() {
        if (mMediaPlayer != null && mMediaPlayer.isPlaying()) {
            mMediaPlayer.pause();
            isPause = true;
        }
    }

    //停止Au
    public synchronized static void stop() {
        if (mMediaPlayer != null && mMediaPlayer.isPlaying()) {
            mMediaPlayer.stop();
            isPause = false;
        }
    }

    /**
     * resume继续
     */
    public synchronized static void resume() {
        if (mMediaPlayer != null && isPause) {
            mMediaPlayer.start();
            isPause = false;
        }
    }

    public static boolean isPause() {
        return isPause;
    }

    public static void setPause(boolean isPause) {
        AudioPlayer.isPause = isPause;
    }

    /**
     * release释放资源
     */
    public static void release() {
        if (mMediaPlayer != null) {
            isPause = false;
            mMediaPlayer.stop();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }
    }

    public synchronized static void reset() {
        if (mMediaPlayer != null) {
            mMediaPlayer.reset();
            isPause = false;
        }
    }

    /**
     * 判断是否在播放视频
     *
     * @return
     */
    public synchronized static boolean isPlaying() {
        return mMediaPlayer != null && mMediaPlayer.isPlaying();
    }

}
