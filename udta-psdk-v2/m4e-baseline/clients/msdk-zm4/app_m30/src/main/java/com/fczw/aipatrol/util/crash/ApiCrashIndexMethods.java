package com.fczw.aipatrol.util.crash;

import com.google.gson.Gson;
import com.tencent.mars.xlog.Log;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLSession;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okhttp3.logging.HttpLoggingInterceptor;

/**
 * 类描述：
 * 创建人： 花小宝
 * 创建时间：2020/12/17
 */
public class ApiCrashIndexMethods {

    private static final MediaType MIME_JSON = MediaType.parse("application/json; charset=utf-8");

    public static void sentCrashToDingDing(CrashBean crashBean) {
        OkHttpClient.Builder builder = new OkHttpClient().newBuilder();
        HttpLoggingInterceptor logging = new HttpLoggingInterceptor(new HttpLoggingInterceptor.Logger() {
            @Override
            public void log(String message) {
                Log.i("Http", message);
            }
        });
        logging.setLevel(HttpLoggingInterceptor.Level.BODY);
        OkHttpClient client = builder.readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .hostnameVerifier(new HostnameVerifier() {
                    @Override
                    public boolean verify(String hostname, SSLSession session) {
                        if (Objects.isNull(hostname)) {
                            // Hostname is not trusted
                            return false;
                        }
//                        for (String host : allowedHostNames) {
//                            if (host.contains(hostname)) {
//                                // Hostname is trusted
//                                return true;
//                            }
//                        }
//                        // Hostname is not trusted
//                        return false;
                        return true;
                    }
                })
                .build();
        String bodyJson = null;
        Gson gson = new Gson();
        try {
            bodyJson = gson.toJson(crashBean);
        } catch (Exception e) {
            e.printStackTrace();
        }
        Log.e("crash", "body=" + bodyJson + ",crashMap=" + crashBean.toString());
        Request request = new Request.Builder()
                .url("https://oapi.dingtalk.com/robot/send?access_token=bf3726ff0ca6ade8efcea2493d3e895f62e91b0b8d6ad6949f4241131b091f20")
                .post(RequestBody.create(MIME_JSON, bodyJson))
                .build();

        try {
            Response response = client.newCall(request).execute();
            if (response.isSuccessful()) {
                ResponseBody responseBody = response.body();
                Log.i("crash", "response: " + responseBody.string());
            } else {
                Log.e("crash", "response error " + response.message());
            }

        } catch (IOException e) {
            e.printStackTrace();
        }

    }
}
