package com.fczw.aipatrol.http;

import android.text.TextUtils;

import com.airia.drone.application.App;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.authchecklib.CheckClient;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.adapter.rxjava.HttpException;
import retrofit2.adapter.rxjava.RxJavaCallAdapterFactory;
import retrofit2.converter.gson.GsonConverterFactory;

public class ImageApiUtil {

    private static HttpLoggingInterceptor logging;
    private static OkHttpClient.Builder httpClientBuilder;
    private static OkHttpClient okHttpClient;
    private static Retrofit.Builder retrofitBuilder;
    private static Retrofit retrofit;
    private static boolean init = false;

    public static <S> S createService(Class<S> serviceClass, String base_url) {
        if (!init) {
            logging = new HttpLoggingInterceptor(new HttpLoggingInterceptor.Logger() {
                @Override
                public void log(String message) {
                    Log.i("Http", message);
                }
            });
            logging.setLevel(HttpLoggingInterceptor.Level.BODY);

            httpClientBuilder = new OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .addInterceptor(logging);

            okHttpClient = httpClientBuilder.build();
            retrofitBuilder = new Retrofit.Builder()
                    .baseUrl(base_url)
                    .addCallAdapterFactory(RxJavaCallAdapterFactory.create())
                    .addConverterFactory(new NullOnEmptyConverterFactory())
                    .addConverterFactory(GsonConverterFactory.create());
            retrofit = retrofitBuilder.client(okHttpClient).build();
            init = true;
        }
        return retrofit.create(serviceClass);
    }

    private static ImageApi service = null;

    private static String getImageSign(String fileName, String timestamp, String apikey) {
        TreeMap<String, Object> params = new TreeMap<String, Object>();
        if (!TextUtils.isEmpty(fileName)) {
            params.put("fileName", fileName);
        }
        params.put("notifyUrl", SharedPreferencesUtil.getSpDefaultNotifyUrl(App.getInstance().getApplication()));
        params.put("timestamp", timestamp);
        if (!TextUtils.isEmpty(apikey)) {
            params.put("apikey", apikey);
        }
        StringBuilder s1 = new StringBuilder();
        for (String key : params.keySet()) {
            s1.append(key).append("=").append(params.get(key)).append("&");
        }
        s1.deleteCharAt(s1.length() - 1);
        Log.i("API", "压缩文件sign=" + s1.toString());
        StringBuilder sb = new StringBuilder();
        try {
            MessageDigest md = MessageDigest.getInstance("md5");
            byte[] md5 = md.digest(s1.toString().getBytes(StandardCharsets.UTF_8));

            // 将字节数据转换为十六进制
            for (byte b : md5) {
                sb.append(Integer.toHexString(b & 0xff));
            }
        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
        }
        return sb.toString();
    }

    private static StringBuilder tmpStringBuilder = new StringBuilder();

    public static String uploadMediaFile(File mediaFile) {
        if (service == null) {
            service = createService(ImageApi.class, "http://"
                    + SharedPreferencesUtil.getDefaultImageServerPort(App.getInstance().getApplication()) + "/v1/");
        }
        String timestamp = String.valueOf(System.currentTimeMillis() / 1000);
        RequestBody body = new MultipartBody.Builder()
                .addFormDataPart("sign", getImageSign(mediaFile.getName(), timestamp, CheckClient.getKA()))
                .addFormDataPart("notifyUrl", SharedPreferencesUtil.getSpDefaultNotifyUrl(App.getInstance().getApplication()))
                .addFormDataPart("timestamp", timestamp)
                .addFormDataPart("file",
                        mediaFile.getName(),
                        RequestBody.create(MediaType.parse("multipart/form-data"), mediaFile))
                .build();
        final Call<ResponseBody> uploadCall = service.uploadFile(body);
        CountDownLatch countDownLatch = new CountDownLatch(1);

//        return Observable.create(new Observable.OnSubscribe<ResponseResult>() {
//            @Override
//            public void call(final Subscriber<? super ResponseResult> subscriber) {
        uploadCall.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call,
                                   Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i("API", "上传照片接口返回" + responseString);
                        ResponseResult responseResult = GsonUtil
                                .fromJson(responseString, ResponseResult.class);
                        if (responseResult != null && responseResult.getCode() == 200 && responseResult.getData() != null) {
                            tmpStringBuilder.setLength(0);
                            tmpStringBuilder.append(responseResult.getData().getImage_id());

                        } else {
                            Log.e("API", "上传照片失败，" + responseString);
                            tmpStringBuilder.setLength(0);
                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace("API", e, "上传照片失败");
                        tmpStringBuilder.setLength(0);
                    }
                } else {
                    Log.printErrStackTrace("API", new HttpException(response), "上传照片失败");
                    tmpStringBuilder.setLength(0);
                }
                countDownLatch.countDown();
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                tmpStringBuilder.setLength(0);
                Log.printErrStackTrace("API", t, "上传照片失败");
                countDownLatch.countDown();
            }
        });

        try {
            countDownLatch.await();
            return tmpStringBuilder.toString();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
//            }
//        });
    }
}
