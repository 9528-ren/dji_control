package com.fczw.aipatrol.http;

import android.content.Context;
import android.text.TextUtils;
import com.airia.drone.application.App;
import com.airia.drone.update.data.CategoryBean;
import com.airia.drone.update.data.CategoryListResp;
import com.airia.drone.update.data.UpdateDataResp;
import com.airia.drone.update.data.UpdateDataRespList;
import com.airia.drone.update.listener.UpdateInterface;
import com.fczw.aipatrol.data.LoginUserDetailData;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.NetworkUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.ResponseBody;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.adapter.rxjava.RxJavaCallAdapterFactory;
import retrofit2.adapter.rxjava2.RxJava2CallAdapterFactory;
import retrofit2.converter.gson.GsonConverterFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;


public class UpgradeApiUtil {

    private static HttpLoggingInterceptor logging;
    private static OkHttpClient.Builder httpClientBuilder;
    private static OkHttpClient okHttpClient;
    private static Retrofit.Builder retrofitBuilder;
    private static Retrofit retrofit;

    // Separate instances for downloading large files
    private static OkHttpClient downloadOkHttpClient;
    private static Retrofit downloadRetrofit;
    private static UserApi downloadService;

    private static boolean init = false;
    private static final String TAG = "Patrol@UpgradeApiUtil";

    public static String encryptAndDecrypt(String value) {
        byte[] bt = value.getBytes();
        for (int i = 0; i < bt.length; i++) {
            bt[i] = (byte) (bt[i] ^ (int) 'd');
        }
        String newresult = new String(bt, 0, bt.length);
        return newresult;
    }


    public static Call<ResponseBody> downloadAppPackage(String url) {
        // Parse params from url
        Map<String, String> params = new HashMap<>();
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            java.util.Set<String> args = uri.getQueryParameterNames();
            for (String key : args) {
                params.put(key, uri.getQueryParameter(key));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        long timestamp = System.currentTimeMillis() / 1000;
        String rfcTimestamp = getRfc3339Timestamp(timestamp);
        String signature = getHmacSha256Signature(params, timestamp);

        return getDownloadService().downloadAppPackage(APP_KEY, rfcTimestamp, signature, url);
    }

    public static <S> S createService(Class<S> serviceClass, String base_url) {
        if (!init) {
            logging = new HttpLoggingInterceptor(message -> {
                Log.e("httpLogPrint", message);
            });
            logging.setLevel(HttpLoggingInterceptor.Level.BODY);

            httpClientBuilder = new OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .addInterceptor(logging);

            okHttpClient = httpClientBuilder.build();
            retrofitBuilder = new Retrofit.Builder()
                    .baseUrl(base_url)
                    .addCallAdapterFactory(RxJavaCallAdapterFactory.create())
                    .addCallAdapterFactory(RxJava2CallAdapterFactory.create())
                    .addConverterFactory(new NullOnEmptyConverterFactory())
                    .addConverterFactory(GsonConverterFactory.create());
            retrofit = retrofitBuilder.client(okHttpClient).build();
            init = true;
        }
        return retrofit.create(serviceClass);
    }

    private static UserApi getDownloadService() {
        if (downloadService == null) {
            String baseUrl = "http://" + SharedPreferencesUtil.getSpDownLoadServerPort(App.getInstance().getApplicationContext());

            // Create a separate OkHttpClient without BODY logging for downloads
            HttpLoggingInterceptor downloadLogging = new HttpLoggingInterceptor(message -> {
                Log.e("httpLogPrint", message);
            });
            downloadLogging.setLevel(HttpLoggingInterceptor.Level.HEADERS); // Only log headers to avoid loading the whole file into memory

            downloadOkHttpClient = new OkHttpClient.Builder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(60, TimeUnit.SECONDS)
                    .readTimeout(120, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .addInterceptor(downloadLogging)
                    .build();

            downloadRetrofit = new Retrofit.Builder()
                    .baseUrl(baseUrl)
                    .addCallAdapterFactory(RxJavaCallAdapterFactory.create())
                    .addCallAdapterFactory(RxJava2CallAdapterFactory.create())
                    .addConverterFactory(new NullOnEmptyConverterFactory())
                    .addConverterFactory(GsonConverterFactory.create())
                    .client(downloadOkHttpClient)
                    .build();

            downloadService = downloadRetrofit.create(UserApi.class);
        }
        return downloadService;
    }

    final static UserApi service = createService(UserApi.class, "http://"
            + SharedPreferencesUtil.getSpDownLoadServerPort(App.getInstance().getApplicationContext()));
    private static final MediaType MIME_JSON = MediaType.parse("application/json; charset=utf-8");
    private static String auth = "";

    private static String getAuth() {
        if (TextUtils.isEmpty(auth)) {
            LoginUserDetailData loginUserDetailData =
                    SharedPreferencesUtil.getSpUser(App.getInstance().getApplicationContext().
                            getApplicationContext());
            if (loginUserDetailData != null) {
                auth = loginUserDetailData.token;
            }
        }
        return auth;
    }

    private static String getImageSign(String fileName, String timestamp, String apikey) {
        TreeMap<String, Object> params = new TreeMap<String, Object>();
        if (!TextUtils.isEmpty(fileName)) {
            params.put("fileName", fileName);
        }
        params.put("timestamp", timestamp);
        if (!TextUtils.isEmpty(apikey)) {
            params.put("apikey", apikey);
        }
        StringBuilder s1 = new StringBuilder();
        for (String key : params.keySet()) {
            s1.append(key).append("=").append(params.get(key)).append("&");
        }
        s1.deleteCharAt(s1.length() - 1);
        Log.d(TAG, "yssign=" + s1.toString());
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

    public static final String APP_KEY = "LYrTFV0bi2CsDxUmRvPdnNS6cQFstNSE";
    private static final String APP_SECRET = "690f05a45f97eaa6093cfbb26980a927d7016981d684d66feb7c95b92452c5be";
    private static final String CATEGORY_CODE = "TYPE_PEIWANGAPP"; // app
    public static final String CATEGORY_CODE_RADAR = "TYPE_PEIWANGRADAR";// 雷达
    public static final String CATEGORY_CODE_ALGORITHM = "TYPE_PEIWANGALGORITHM";// 算法

    public interface RadarVersionsCheckCallback {
        void onResult(boolean hasVersions, List<UpdateDataResp.UpdateDetail> versions);

        void onError(String error);
    }

    public static void checkRadarVersions(Context context, boolean isRadar, RadarVersionsCheckCallback callback) {
        if (!NetworkUtil.isNetworkAvailable(context)) {
            callback.onError("No network");
            return;
        }

        Log.i(TAG, "checkRadarVersions");
        long timestamp = System.currentTimeMillis() / 1000;
        String rfcTimestamp = getRfc3339Timestamp(timestamp);
        Map<String, String> params = new HashMap<>();
        String signature = getHmacSha256Signature(params, timestamp);

        String radarCategoryCode = isRadar ? CATEGORY_CODE_RADAR : CATEGORY_CODE_ALGORITHM;

        service.getVersions(APP_KEY, rfcTimestamp, signature, radarCategoryCode).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG, "checkRadarVersions response: " + responseString);
                        UpdateDataRespList resp = GsonUtil.fromJson(responseString, UpdateDataRespList.class);

                        if (resp != null && resp.code == 0 && resp.data != null && !resp.data.isEmpty()) {
                            callback.onResult(true, resp.data);
                        } else {
                            callback.onResult(false, null);
                        }
                    } catch (Exception e) {
                        callback.onError(e.getMessage());
                    }
                } else {
                    callback.onError("Request failed: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                callback.onError(t.getMessage());
            }
        });
    }

    public interface RadarVersionCheckCallback {
        void onResult(boolean hasUpdate, String version, String downloadUrl);

        void onError(String error);
    }

    public static void checkRadarVersion(Context context, RadarVersionCheckCallback callback) {
        if (!NetworkUtil.isNetworkAvailable(context)) {
            callback.onError("No network");
            return;
        }

        Log.i(TAG, "checkRadarVersion");
        long timestamp = System.currentTimeMillis() / 1000;
        String rfcTimestamp = getRfc3339Timestamp(timestamp);
        Map<String, String> params = new HashMap<>();
        String signature = getHmacSha256Signature(params, timestamp);

        String radarCategoryCode = CATEGORY_CODE_RADAR;

        service.getLatestVersion(APP_KEY, rfcTimestamp, signature, radarCategoryCode).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG, "checkRadarVersion response: " + responseString);
                        UpdateDataResp resp = GsonUtil.fromJson(responseString, UpdateDataResp.class);

                        if (resp != null && resp.code == 0 && resp.data != null) {
                            callback.onResult(true, resp.data.version, resp.data.download_url);
                        } else {
                            callback.onResult(false, null, null);
                        }
                    } catch (Exception e) {
                        callback.onError(e.getMessage());
                    }
                } else {
                    callback.onError("Request failed: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                callback.onError(t.getMessage());
            }
        });
    }

    private static String getHmacSha256Signature(Map<String, String> params, long timestamp) {
        try {
            // 1. Sort params
            TreeMap<String, String> sortedParams = new TreeMap<>(params);

            // 2. Build query string
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
                sb.append(entry.getKey()).append("=").append(entry.getValue()).append("&");
            }

            // Remove trailing & if exists
            if (sb.length() > 0) {
                sb.deleteCharAt(sb.length() - 1);
            }

            // 3. Append timestamp
            if (sb.length() > 0) {
                sb.append("&timestamp=").append(timestamp);
            } else {
                sb.append("timestamp=").append(timestamp);
            }

            String signStr = sb.toString();

            // 4. HMAC-SHA256
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            javax.crypto.spec.SecretKeySpec secretKey = new javax.crypto.spec.SecretKeySpec(APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(secretKey);
            byte[] hashBytes = mac.doFinal(signStr.getBytes(StandardCharsets.UTF_8));

            // Hex encoding
            StringBuilder hexString = new StringBuilder();
            for (byte b : hashBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            e.printStackTrace();
            return "";
        }
    }

    private static String getRfc3339Timestamp(long timestamp) {
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        sdf.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return sdf.format(new java.util.Date(timestamp * 1000));
    }

    //检查版本更新
    public static void versionCheck(Context context, UpdateInterface updateInterface) {
        if (!NetworkUtil.isNetworkAvailable(context)) {
            Log.i(TAG, "升级接口调用时无网络");
            return;
        }
        Log.i(TAG, "checkAppVersion");
//        VersionCheckDialog checkDialog = new VersionCheckDialog(context);
//        checkDialog.show();

        long timestamp = System.currentTimeMillis() / 1000;
        String rfcTimestamp = getRfc3339Timestamp(timestamp);

        // Step 1: Get Categories
        Map<String, String> params = new HashMap<>();
        String signature = getHmacSha256Signature(params, timestamp);

        Log.d(TAG, "Checking categories...");

        service.getCategories(APP_KEY, rfcTimestamp, signature).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG, "getCategories response: " + responseString);

                        CategoryListResp categoryResp = GsonUtil.fromJson(responseString, CategoryListResp.class);

                        if (categoryResp != null && categoryResp.code == 0 && categoryResp.data != null) {
                            String targetCategoryCode = null;
                            for (CategoryBean category : categoryResp.data) {
                                if (CATEGORY_CODE.equals(category.code)) {
                                    targetCategoryCode = category.code;
                                    break;
                                }
                            }

                            if (targetCategoryCode != null) {
                                // Step 2: Get Latest Version for the category
                                checkLatestVersion(context, updateInterface, targetCategoryCode);
                            } else {
//                                checkDialog.dismiss();
                                Log.e(TAG, "Target category not found: " + CATEGORY_CODE);
                                ToastUtils.setResultToToast("未找到对应软件类别");
                            }
                        } else {
//                            checkDialog.dismiss();
                            Log.e(TAG, "Get categories failed: " + (categoryResp != null ? categoryResp.message : "unknown error"));
                        }
                    } catch (Exception e) {
//                        checkDialog.dismiss();
                        Log.printErrStackTrace(TAG, e, "getCategories parse error");
                        ToastUtils.setResultToToast("获取软件类别失败");
                    }
                } else {
//                    checkDialog.dismiss();
                    Log.e(TAG, "Get categories request failed: " + response.code());
                    ToastUtils.setResultToToast("获取软件类别失败");
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
//                checkDialog.dismiss();
                Log.printErrStackTrace(TAG, t, "getCategories network error");
                ToastUtils.setResultToToast("网络访问失败");
            }
        });
    }

    private static void checkLatestVersion(Context context, UpdateInterface updateInterface, String categoryCode) {
        long timestamp = System.currentTimeMillis() / 1000;
        String rfcTimestamp = getRfc3339Timestamp(timestamp);
        // getLatestVersion has no query params, only path param, so params map is empty for signature
        Map<String, String> params = new HashMap<>();
        String signature = getHmacSha256Signature(params, timestamp);

        Log.d(TAG, "Checking version for " + categoryCode);

        service.getLatestVersion(APP_KEY, rfcTimestamp, signature, categoryCode).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
//                checkDialog.dismiss();
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG, "versionCheck response: " + responseString);

                        // Parse outer response structure (code, message, data)
                        // Assuming the structure is generic: {code: 0, message: "...", data: {...}}
                        // We can use UpdateDataResp which has similar structure but 'data' is UpdateDetail
                        UpdateDataResp resp = GsonUtil.fromJson(responseString, UpdateDataResp.class);

                        if (resp != null && resp.code == 0 && resp.data != null) {
                            if (resp.data.canUpdate()) {
                                updateInterface.update(resp.data.generateMsg());
                            } else {
                                Log.i(TAG, "No update available or version is not higher.");
                                ToastUtils.setResultToToast("当前已是最新版本");
                            }
                        } else {
                            Log.e(TAG, "Version check failed: " + (resp != null ? resp.msg : "unknown error"));
                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG, e, "versionCheck parse error");
                    }
                } else {
                    Log.e(TAG, "Version check request failed: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
//                checkDialog.dismiss();
                Log.printErrStackTrace(TAG, t, "versionCheck network error");
            }
        });
    }
}
