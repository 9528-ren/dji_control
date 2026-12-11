package com.fczw.aipatrol.util;

import android.app.Application;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkInfo;
import android.net.TrafficStats;
import android.text.TextUtils;

import com.airia.drone.callback.IsNetworkConnected;
import com.airia.drone.update.GlobalStaticData;
import com.tencent.mars.xlog.Log;

import org.apache.commons.net.telnet.TelnetClient;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

import rx.Observable;
import rx.schedulers.Schedulers;


public class NetworkUtil {

    private static String TAG = "NETWORK";

    public static float getLatency() {
        return latency;
    }

    static float latency = -1;

    public static boolean isNetworkAvailable(Context context) {
        if (context == null) {
            return false;
        }
        ConnectivityManager connectivity = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivity != null) {
            Network[] networks = connectivity.getAllNetworks();
            NetworkInfo networkInfo;
            for (Network mNetwork : networks) {
                if (mNetwork != null) {
                    networkInfo = connectivity.getNetworkInfo(mNetwork);
                    if (networkInfo != null && NetworkInfo.DetailedState.CONNECTED.equals(networkInfo.getDetailedState())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean ping(String ip) {
        String result = null;
        try {
            latency = -1;
            Log.d(TAG, "try to ping :(" + ip + ")");
            Process p = Runtime.getRuntime().exec("ping -c 1 " + ip);
            InputStream input = p.getInputStream();
            BufferedReader in = new BufferedReader(new InputStreamReader(input));
            StringBuilder stringBuffer = new StringBuilder();
            String content;
            stringBuffer.append("ping result content : ").append("\n");
            float latencyTmp = 0;
            while ((content = in.readLine()) != null) {
                try {
                    if (content.contains("time=") && content.contains(" ms")) {
                        latencyTmp += Float.parseFloat(content.substring(content.lastIndexOf("time=") + 5, content.lastIndexOf(" ms")));
                    }
                } catch (NumberFormatException e) {
                    e.printStackTrace();
                }
                stringBuffer.append(content).append("\n");
            }
            if (latencyTmp > 0) {
                latency = latencyTmp;
            }
            stringBuffer.append("latency=").append(latency);
            System.out.println(stringBuffer.toString());
            Log.d(TAG, stringBuffer.toString());
            int status = p.waitFor();
            if (status == 0) {
                result = "success";
                return true;
            } else {
                result = "failed";
            }
        } catch (Exception e) {
            result = e.getMessage();
        } finally {
            System.out.println("ping result = " + result);
        }
        return false;
    }


    private static long lastTotalRxBytes = 0;
    private static long lastTotalTxBytes = 0;
    private static long lastTimeStamp = 0;

    private static long speedUploadInKByte;
    private static long speedDownloadInKByte;

    private static long lstLogTime = -1;

    public static long getSpeedUploadInKByte() {
        return speedUploadInKByte;
    }

    public static long getSpeedDownloadInKByte() {
        return speedDownloadInKByte;
    }

    public static String getNetSpeed(Application application) {
        if (application == null) {
            return "no application ,unknown";
        }
        int uid = application.getApplicationInfo().uid;
        long nowTotalRxBytes = getTotalRxBytes(uid);
        long nowTotalTxBytes = getTotalTxBytes(uid);
        long nowTimeStamp = System.currentTimeMillis();
        if (nowTimeStamp - lstLogTime > 5000) {
            lstLogTime = nowTimeStamp;
            Log.d(TAG, "网络-x----速度-nowTotalTxBytes:" + nowTotalTxBytes + " 时间：" + (nowTimeStamp - lastTimeStamp) + "差量：" + (nowTotalTxBytes - lastTotalTxBytes) + " nowTotalTxBytes:" + nowTotalTxBytes + " lastTotalTxBytes:" + lastTotalTxBytes);
        }
        if (nowTimeStamp - lastTimeStamp != 0) {
            speedDownloadInKByte = ((nowTotalRxBytes - lastTotalRxBytes) * 1000 / (nowTimeStamp - lastTimeStamp));//毫秒转换
            speedUploadInKByte = ((nowTotalTxBytes - lastTotalTxBytes) * 1000 / (nowTimeStamp - lastTimeStamp));//毫秒转换
        }
        lastTimeStamp = nowTimeStamp;
        lastTotalRxBytes = nowTotalRxBytes;
        lastTotalTxBytes = nowTotalTxBytes;
        return "网络速度下行:" + (speedDownloadInKByte + " kB/s") + " 上行:" + speedUploadInKByte + " kB/s";
    }


    /**
     * 下行 700kB/s 直播临界
     * 实际用到的流量
     *
     * @param uid getApplicationInfo().uid 当前线程
     * @return
     */
    public static long getTotalRxBytes(int uid) {
        return TrafficStats.getUidRxBytes(uid) == TrafficStats.UNSUPPORTED ? 0 : (TrafficStats.getTotalRxBytes() / 1024);//转为KB
    }

    /**
     * 上行实际用到的流量
     *
     * @param uid getApplicationInfo().uid 当前线程
     * @return
     */
    public static long getTotalTxBytes(int uid) {
        return TrafficStats.getUidRxBytes(uid) == TrafficStats.UNSUPPORTED ? 0 : (TrafficStats.getTotalTxBytes() / 1024);//转为KB
    }

    public static void telent(IsNetworkConnected isNetworkConnected) {
        Log.i("telent网络", GlobalStaticData.current_ip +"  "+GlobalStaticData.current_port);
        Observable.create((Observable.OnSubscribe<String>) subscriber -> {
                    String content = "";
                    try {
                        TelnetClient client = new TelnetClient();
                        client.connect(GlobalStaticData.current_ip, GlobalStaticData.current_port);

                        InputStream inputStream = client.getInputStream();
                        OutputStream outputStream = client.getOutputStream();

                        outputStream.write("command\n".getBytes());
                        outputStream.flush();

                        BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream));

                        StringBuilder stringBuilder=new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) {
                            stringBuilder.append(line+"\n");
                            content = line;
                        }
                        content=stringBuilder.toString();
                        // 关闭连接
                        client.disconnect();
                    } catch (Exception e) {
                        Log.i("telent网络","error  "+e);
                    } finally {
                        subscriber.onNext(content);
                        subscriber.onCompleted();
                    }
                }).observeOn(Schedulers.io())
                .subscribeOn(Schedulers.io())
                .subscribe(string -> {
                    Log.i("telent网络","具体内容  "+string);
                    if(isNetworkConnected!=null){
                        isNetworkConnected.isConnected(!(TextUtils.isEmpty(string) || string.contains("ECONNREFUSED")));
                    }
                });
    }
}
