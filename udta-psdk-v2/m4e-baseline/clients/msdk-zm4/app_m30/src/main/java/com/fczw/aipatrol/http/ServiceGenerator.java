package com.fczw.aipatrol.http;


import com.tencent.mars.xlog.Log;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.adapter.rxjava.RxJavaCallAdapterFactory;
import retrofit2.converter.gson.GsonConverterFactory;



public class ServiceGenerator {

    //    prod
//    private static final String API_BASE_URL = "http://192.168.200.2:8001/android/api/";
//    private static final String API_BASE_URL = "http://" + SharedPreferencesUtil.getDefaultUploadPath(App.getInstance()) + "/android/api/";
    private  String API_BASE_URL ;
    //    Tets
//    public static final String HARVESTER_URL = "52.221.186.173";
//    private static final String API_BASE_URL = "http://52.221.186.173/api/";

    private static HttpLoggingInterceptor logging;
    private static OkHttpClient.Builder httpClientBuilder;
    private static OkHttpClient okHttpClient;
    private static Retrofit.Builder retrofitBuilder;
    private static Retrofit retrofit;
    private static boolean init = false;


    public static <S> S createService(Class<S> serviceClass,String base_url) {
        if (!init) {
            logging = new HttpLoggingInterceptor(new HttpLoggingInterceptor.Logger() {
                @Override
                public void log(String message) {
                    Log.i("Http", message);
                }
            });
            logging.setLevel(HttpLoggingInterceptor.Level.BODY);

            httpClientBuilder = new OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.MINUTES)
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


    public static OkHttpClient getOkHttpClient() {
        return okHttpClient;
    }
}