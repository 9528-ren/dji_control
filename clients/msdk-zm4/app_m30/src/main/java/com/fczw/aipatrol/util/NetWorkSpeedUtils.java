package com.fczw.aipatrol.util;

import android.content.Context;
import android.net.TrafficStats;
import android.os.Handler;
import android.os.Message;

import java.util.Timer;
import java.util.TimerTask;

/**
 * 获取实时发送网速
 */
public class NetWorkSpeedUtils {
    private final Context context;

    private final Handler mHandler;

    private long lastTotalTxBytes = 0;  //发送网速

    private long lastTimeStamp = 0;
    private Timer timer = null;
    private TimerTask task = null;

    public NetWorkSpeedUtils(Context context, Handler mHandler) {

        this.context = context;

        this.mHandler = mHandler;

    }

    public void startShowNetSpeed() {

        lastTotalTxBytes = getTotalTxBytes();

        lastTimeStamp = System.currentTimeMillis();

        task = new TimerTask() {
            @Override
            public void run() {
                showNetSpeed();
            }
        };
        timer = new Timer();
        timer.schedule(task, 1000, 1000); // 1s后启动任务，每2s执行一次

    }

    public void release() {
        if (timer != null) {
            timer.cancel();
            timer.purge();
        }
        timer = null;
        if (task != null) {
            task.cancel();
        }
        task = null;
    }

    /**
     * 接收网速
     *
     * @return
     */
    private long getTotalRxBytes() {
        return TrafficStats.getUidRxBytes(context.getApplicationInfo().uid) == TrafficStats.UNSUPPORTED ? 0 : (
                TrafficStats.getTotalRxBytes() / 1024);//转为KB

    }

    /**
     * 发送网速
     *
     * @return
     */
    private long getTotalTxBytes() {

        return TrafficStats.getUidTxBytes(context.getApplicationInfo().uid) == TrafficStats.UNSUPPORTED ? 0 : (
                TrafficStats.getTotalTxBytes() / 1024);//转为KB

    }

    private void showNetSpeed() {

        long nowTotalTxBytes = getTotalTxBytes();

        long nowTimeStamp = System.currentTimeMillis();
        long speed = 0;
        if (nowTimeStamp - lastTimeStamp != 0) {
            speed = ((nowTotalTxBytes - lastTotalTxBytes) * 1000 / (nowTimeStamp - lastTimeStamp));//毫秒转换
//            long speed2 = ((nowTotalTxBytes - lastTotalTxBytes) * 1000 % (nowTimeStamp - lastTimeStamp));//毫秒转换
        }

        lastTimeStamp = nowTimeStamp;

        lastTotalTxBytes = nowTotalTxBytes;

        Message msg = mHandler.obtainMessage();

        msg.what = 100;

        msg.obj = speed + " kB/s";

        mHandler.sendMessage(msg);//更新界面

    }
}
