package com.airia.drone.update;

import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;
import android.util.DisplayMetrics;

import androidx.core.content.FileProvider;

import com.airia.drone.application.App;
import com.fczw.aipatrol.http.UpgradeApiUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import okhttp3.ResponseBody;
import retrofit2.Call;

public class ToolUtil {

    public static int dp2px(Context context, int dp) {
        final float scale = context.getResources().getDisplayMetrics().density;
        return (int) (dp * scale + 0.5f);
    }


    public static int px2dp(Context context, int px) {
        final float scale = context.getResources().getDisplayMetrics().density;
        return (int) (px / scale + 0.5f);
    }

    public static int getScreenWidth(Context context) {
        Resources resources = context.getResources();
        DisplayMetrics dm = resources.getDisplayMetrics();
        int screenWidth = dm.widthPixels;
        return screenWidth;
    }

    public static int getScreenHeight(Context context) {
        Resources resources = context.getResources();
        DisplayMetrics dm = resources.getDisplayMetrics();
        int screenHeight = dm.heightPixels;
        return screenHeight;
    }

    public static void installApk(File apk, Context context) {
        if (!apk.exists()) {
            return;
        }
        Uri apkUri;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            apkUri = FileProvider.getUriForFile(context,
                    context.getPackageName() + ".provider", apk);
        } else {
            apkUri = Uri.fromFile(apk);
        }
        Intent intent = new Intent();
        intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
        intent.setAction(Intent.ACTION_VIEW);
        intent.addCategory("android.intent.category.DEFAULT");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    private static int current_progress = 0;
    public static Call<ResponseBody> downloadFile(long totalSize, String netFilePath, File savedFile, String appKey, DownloadInter inter) {
        Log.i("下载过程", "参数 " + totalSize + "<<" + netFilePath + "<<" + savedFile.getAbsolutePath());

        // Use UserApiUtil to create the call, which already has Retrofit/OkHttp configuration
        // But UserApiUtil returns Call<ResponseBody>. We need to handle it.
        // Actually, since the user asked to add the method to UserApi, we should use it here instead of raw HttpURLConnection.

        Call<ResponseBody> call = UpgradeApiUtil.downloadAppPackage(netFilePath);

        new Thread(() -> {
            try {
                current_progress = 0;
                inter.start();

                retrofit2.Response<ResponseBody> response = call.execute();

                if (response.isSuccessful() && response.body() != null) {
                    long maxLength = response.body().contentLength();
                    if (maxLength <= 0) {
                        maxLength = totalSize;
                    }

                    InputStream is = response.body().byteStream();
                    FileOutputStream fos = new FileOutputStream(savedFile);
                    byte[] buffer = new byte[4096];
                    int len;
                    long currentCount = 0;

                    while ((len = is.read(buffer)) != -1) {
                        // Check if call was canceled
                        if (call.isCanceled()) {
                            fos.close();
                            is.close();
                            Log.i("下载过程", "取消");
                            // We can delete the partially downloaded file if needed
                            if (savedFile.exists()) {
                                savedFile.delete();
                            }
                            return;
                        }

                        fos.write(buffer, 0, len);
                        currentCount += len;
                        if (maxLength > 0) {
                            int percent = (int) (currentCount * 100 / maxLength);
                            if (current_progress != percent) {
                                current_progress = percent;
                                Log.i("下载过程", "进度--" + current_progress);
                            }
                            inter.progress(percent, maxLength);
                        }
                    }
                    fos.close();
                    is.close();
                    Log.i("下载过程", "succeed");
                    inter.success();
                } else {
                    Log.i("下载过程", "失败" + response.code());
                    inter.fail();
                }
            } catch (Exception e) {
                if (call.isCanceled()) {
                    Log.i("下载过程", "下载取消");
                    if (savedFile.exists()) {
                        savedFile.delete();
                    }
                } else {
                    Log.printErrStackTrace("下载过程", e, "下载失败");
                    inter.fail();
                }
            }
        }).start();

        return call;
    }


    //模糊搜索
    public static boolean search(String text, String pattern) {
        boolean flag = false;
        if (TextUtils.isEmpty(text) || TextUtils.isEmpty(pattern)) {
            return flag;
        }
        char[] chars1 = pattern.toCharArray();
        char[] chars2 = text.toCharArray();
        List<Integer> list = new ArrayList<>();
        for (int i = 0; i < chars1.length; i++) {

            for (int j = list.size() == 0 ? 0 : list.get(list.size() - 1); j < chars2.length; j++) {
                if (chars1[i] == chars2[j] && (list.size() == 0 || j > list.get(list.size() - 1))) {
                    list.add(j);
                    break;
                }
            }
            if (list.size() != i + 1) {
                flag = false;
                break;
            } else {
                flag = true;
            }
        }
        return flag;
    }

    public  static boolean isValidIPAddress(String ipAddress) {
        if ((ipAddress != null) && (!ipAddress.isEmpty())) {
            return Pattern.matches("^([1-9]|[1-9]\\d|1\\d{2}|2[0-4]\\d|25[0-5])(\\.(\\d|[1-9]\\d|1\\d{2}|2[0-4]\\d|25[0-5])){3}$", ipAddress);
        }
        return false;
    }

    public  static boolean isValidIPPort(String port){
        if (!TextUtils.isEmpty(port)) {
            return Pattern.matches("[0-9]|[1-9]\\d{1,3}|[1-5]\\d{4}|6[0-4]\\d{4}|65[0-4]\\d{2}|655[0-2]\\d|6553[0-5]", port);
        }
        return false;
    }

    //保留一位小数
    public static String roundToOneDecimalPlace(double num) {
        DecimalFormat df = new DecimalFormat("#.#");
        return df.format(num);
    }

    public static double roundToOneDecimalPlace2(double num) {
        double result = 0;
        DecimalFormat df = new DecimalFormat("#.#");
        try {
            Double.parseDouble(df.format(num));
        } catch (Exception e) {

        }
        return result;
    }


    //证书有效期
    public static final long CertificateValidTime = 1783353600000L;//2026-7-7 00:00:00

    //获取有效期还有几天
    public static int ldm_certificate_valid_day() {
        long time = CertificateValidTime;
        int validDay = 0;
        long currentTime = System.currentTimeMillis();
        if (time > currentTime) {
            validDay = (int) ((time - currentTime) / (1 * 24 * 3600 * 1000));
        }
        return validDay;
    }

    //LDM是否无效
    public static boolean isLDMInvalide(){
        boolean inValide=true;
        Long lastLicenseTime = SharedPreferencesUtil.getObject(App.getInstance().getApplication(), SharedPreferencesUtil.SP_LDM_LICENSE_TIME, Long.class);
        if(lastLicenseTime!=null){
            if(lastLicenseTime>=CertificateValidTime){
                inValide=false;
            }
        }
        return inValide;
    }

}
