package com.fczw.aipatrol.http;

import com.fczw.aipatrol.data.LiveStreamData;
import com.fczw.aipatrol.util.GsonUtil;
import com.tencent.mars.xlog.Log;

import java.io.IOException;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.MediaType;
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

public class EncodeApiUtil {
    private static final String TAG = "Patrol@EncodeApiUtil";
    private static final MediaType MIME_JSON = MediaType.parse("application/json; charset=utf-8");
    private static String mPublishUrl = "60.216.51.122:245"; //172.10.40.69:9001 //maicro-vc.nat300.top
    private static EncodeApi service = null;
    private static HttpLoggingInterceptor logging;
    private static OkHttpClient.Builder httpClientBuilder;
    private static OkHttpClient okHttpClient;
    private static Retrofit.Builder retrofitBuilder;
    private static Retrofit retrofit;

    public static <S> S createService(Class<S> serviceClass, String base_url) {
        Log.i(TAG, "createService base_url:" + base_url);
        logging = new HttpLoggingInterceptor(new HttpLoggingInterceptor.Logger() {
            @Override
            public void log(String message) {
                Log.i(TAG, message);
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
        return retrofit.create(serviceClass);
    }

    public static void initService() {
        LiveStreamData liveStreamData = LiveStreamData.readStreamFileData();
        Log.i(TAG, "initService liveStreamData:" + liveStreamData);
        String url;
        if (liveStreamData != null && liveStreamData.getPublishLink() != null &&
                !liveStreamData.getPublishLink().isEmpty()) {
            Log.i(TAG, "initService PublishLink:" + liveStreamData.getPublishLink());
            url = liveStreamData.getPublishLink();
            if (!url.equals(mPublishUrl)) {
                mPublishUrl = url;
                service = createService(EncodeApi.class, "http://" + mPublishUrl);
            }
        }
        if (service == null) {
            service = createService(EncodeApi.class, "http://" + mPublishUrl);
        }
        if (liveStreamData == null) {
            liveStreamData = LiveStreamData.getDefault();
        }
        liveStreamData.setPublishLink(mPublishUrl);
        LiveStreamData.writeStreamFile(liveStreamData);
    }

    public static boolean reportOnPublish(String stream, int width, int height) {
        initService();
        HashMap<String, Object> onPublishMap = new HashMap<>();
        try {
            onPublishMap.put("action", "on_publish");
            onPublishMap.put("app", "live");
            onPublishMap.put("stream", stream);
            onPublishMap.put("width", width);
            onPublishMap.put("height", height);
            Log.d(TAG, "reportOnPublish Map :" + GsonUtil.getJsonString(onPublishMap));
        } catch (Exception e) {
            e.printStackTrace();
        }
        final Call<ResponseBody> call = service
                .reportOnPublish(RequestBody.create(MIME_JSON, GsonUtil.getJsonString(onPublishMap)));
        AtomicBoolean isSucceed = new AtomicBoolean(false);
        CountDownLatch countDownLatch = new CountDownLatch(1);
        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                Log.d(TAG, " reportOnPublish response code " + response.code());
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        Log.d(TAG, " reportOnPublish response body " + response.body().string());
                        isSucceed.set(true);
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                } else {
                    Log.printErrStackTrace(TAG, new HttpException(response), "reportOnUnPublish");
                }
                countDownLatch.countDown();
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG, t, "reportOnPublish");
                countDownLatch.countDown();
            }
        });
        try {
            countDownLatch.await();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        return isSucceed.get();

    }

    public static boolean reportOnUnPublish(String stream) {
        initService();
        HashMap<String, Object> onUnPublishMap = new HashMap<>();
        try {
            onUnPublishMap.put("action", "on_unpublish");
            onUnPublishMap.put("app", "live");
            onUnPublishMap.put("stream", stream);
            Log.d(TAG, "reportOnUnPublish Map :" + GsonUtil.getJsonString(onUnPublishMap));
        } catch (Exception e) {
            e.printStackTrace();
        }
        final Call<ResponseBody> call = service
                .reportOnUnPublish(RequestBody.create(MIME_JSON, GsonUtil.getJsonString(onUnPublishMap)));
        AtomicBoolean isSucceed = new AtomicBoolean(false);
        CountDownLatch countDownLatch = new CountDownLatch(1);
        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        Log.d(TAG, " reportOnUnPublish response " + response.body().string());
                        isSucceed.set(true);
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                } else {
                    Log.printErrStackTrace(TAG, new HttpException(response), "reportOnUnPublish");
                }
                countDownLatch.countDown();
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG, t, "reportOnUnPublish");
                countDownLatch.countDown();
            }
        });
        try {
            countDownLatch.await();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        return isSucceed.get();

    }
}
