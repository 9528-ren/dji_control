package com.fczw.aipatrol.http;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;

import com.airia.drone.application.App;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.update.VersionCheckDialog;
import com.airia.drone.update.data.UpdateDataReq;
import com.airia.drone.update.data.UpdateDataResp;
import com.airia.drone.update.listener.UpdateInterface;
import com.alibaba.fastjson.JSONObject;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.data.ImageCheckData;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.LoginUserDetailData;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.data.ResponseTResult;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.User;
import com.fczw.aipatrol.data.VerifyCodeInfo;
import com.fczw.aipatrol.util.AESUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.NetworkUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.google.gson.internal.$Gson$Types;
import com.google.gson.reflect.TypeToken;
import com.tencent.mars.xlog.Log;

import org.bouncycastle.util.encoders.Base64;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution;
import dji.v5.common.utils.GpsUtils;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.functions.Consumer;
import okhttp3.Headers;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import okhttp3.internal.http.HttpHeaders;
import okhttp3.logging.HttpLoggingInterceptor;
import okio.Buffer;
import okio.BufferedSource;
import okio.GzipSource;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.adapter.rxjava.HttpException;
import retrofit2.adapter.rxjava.RxJavaCallAdapterFactory;
import retrofit2.adapter.rxjava2.RxJava2CallAdapterFactory;
import retrofit2.converter.gson.GsonConverterFactory;
import rx.Observable;
import rx.Subscriber;
import rx.schedulers.Schedulers;


public class UserApiUtil {

    private static HttpLoggingInterceptor logging;
    private static OkHttpClient.Builder httpClientBuilder;
    private static OkHttpClient okHttpClient;
    private static Retrofit.Builder retrofitBuilder;
    private static Retrofit retrofit;
    private static boolean init = false;
    private static final String TAG = "Patrol@UserApiUtil";
    private static final String TAG_TASK = "Patrol@UserApiUtil@Task";
    private static String Base_Url;

    public static String encryptAndDecrypt(String value) {
        byte[] bt = value.getBytes();
        for (int i = 0; i < bt.length; i++) {
            bt[i] = (byte) (bt[i] ^ (int) 'd');
        }
        String newresult = new String(bt, 0, bt.length);
        return newresult;
    }

    /**
     * Returns true if the body in question probably contains human readable text. Uses a small sample
     * of code points to detect unicode control characters commonly used in binary file signatures.
     */
    static boolean isPlaintext(Buffer buffer) {
        try {
            Buffer prefix = new Buffer();
            long byteCount = buffer.size() < 64 ? buffer.size() : 64;
            buffer.copyTo(prefix, 0, byteCount);
            for (int i = 0; i < 16; i++) {
                if (prefix.exhausted()) {
                    break;
                }
                int codePoint = prefix.readUtf8CodePoint();
                if (Character.isISOControl(codePoint) && !Character.isWhitespace(codePoint)) {
                    return false;
                }
            }
            return true;
        } catch (EOFException e) {
            return false; // Truncated UTF-8 sequence.
        }
    }

    private static boolean bodyHasUnknownEncoding(Headers headers) {
        String contentEncoding = headers.get("Content-Encoding");
        return contentEncoding != null
                && !contentEncoding.equalsIgnoreCase("identity")
                && !contentEncoding.equalsIgnoreCase("gzip");
    }

    public static <S> S createService(Class<S> serviceClass, String base_url) {
        if (!init || (!base_url.equals(Base_Url))) {
            Base_Url = base_url;
            logging = new HttpLoggingInterceptor(new HttpLoggingInterceptor.Logger() {
                @Override
                public void log(String message) {
                    Log.i(TAG, message);
                }
            });
            logging.setLevel(HttpLoggingInterceptor.Level.BASIC);

            httpClientBuilder = new OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS);
            if (!SharedPreferencesUtil.getSpEnableHttpCrypt(App.getInstance().getApplication())) {
                Log.i(TAG, "使用 非加密 通信");
                httpClientBuilder.addInterceptor(logging);
            } else {
                Log.i(TAG, "使用 加密 通信");
                httpClientBuilder.addInterceptor(new Interceptor() {
                    @Override
                    public okhttp3.Response intercept(Interceptor.Chain chain) throws IOException {

                        //原始request
                        Request request = chain.request();
                        RequestBody oldRequestBody = request.body();
                        MediaType mediaType = MediaType.parse("text/plain; charset=utf-8");
                        if (oldRequestBody != null) {
                            Buffer requestBuffer = new Buffer();
                            oldRequestBody.writeTo(requestBuffer);
                            byte[] oldBodyStr = requestBuffer.readByteArray();
                            requestBuffer.close();
                            Log.d("HTTP_D", "原始request body长度：" + oldBodyStr.length);

                            byte[] newBodyBytes = AESUtil.encode(oldBodyStr, true);
                            String originalContentTypeString = oldRequestBody.contentType().toString();
                            boolean haveMultiPart = originalContentTypeString.contains("multipart");

                            RequestBody newBody = RequestBody.create(haveMultiPart ? oldRequestBody.contentType() : mediaType, newBodyBytes);

                            //构造新的request
                            request = request.newBuilder()
                                    .method(request.method(), newBody)
                                    .header("Crypto-Version", "local@@@0001")
                                    .build();
                        } else {
                            request = request.newBuilder()
                                    .header("Content-Type", "text/plain; charset=utf-8")
                                    .header("Crypto-Version", "local@@@0001")
                                    .method(request.method(), null)
                                    .build();
                            Log.d("HTTP_D", "Null Body");
                        }
                        boolean logBody = true;
                        boolean logHeaders = true;

                        RequestBody requestBody = request.body();
                        boolean hasRequestBody = requestBody != null;

                        String requestStartMessage = "--> "
                                + request.method()
                                + ' ' + request.url();
                        if (hasRequestBody) {
                            requestStartMessage += " (" + requestBody.contentLength() + "-byte body)";
                        }
                        Log.i("HTTP_D", requestStartMessage);

                        if (logHeaders) {
                            if (hasRequestBody) {
                                // Request body headers are only present when installed as a network interceptor. Force
                                // them to be included (when available) so there values are known.
                                if (requestBody.contentType() != null) {
                                    Log.d("HTTP_D", "Content-Type: " + requestBody.contentType());
                                }
                                if (requestBody.contentLength() != -1) {
                                    Log.d("HTTP_D", "Content-Length: " + requestBody.contentLength());
                                }
                            }

                            Headers headers = request.headers();
                            for (int i = 0, count = headers.size(); i < count; i++) {
                                String name = headers.name(i);
                                // Skip headers from the request body as they are explicitly logged above.
                                if (!"Content-Type".equalsIgnoreCase(name) && !"Content-Length".equalsIgnoreCase(name)) {
                                    Log.d("HTTP_D", headers.name(i) + ": " + headers.value(i));
                                }
                            }

                            if (!logBody || !hasRequestBody) {
                                Log.i("HTTP_D", "--> END " + request.method());
                            } else if (bodyHasUnknownEncoding(request.headers())) {
                                Log.i("HTTP_D", "--> END " + request.method() + " (encoded body omitted)");
                            } else if (requestBody.isDuplex()) {
                                Log.i("HTTP_D", "--> END " + request.method() + " (duplex request body omitted)");
                            } else {
                                Buffer buffer = new Buffer();
                                requestBody.writeTo(buffer);

                                Charset charset = StandardCharsets.UTF_8;
                                MediaType contentType = requestBody.contentType();
                                if (contentType != null) {
                                    charset = contentType.charset(StandardCharsets.UTF_8);
                                }

                                Log.d("HTTP_D", "");
                                if (isPlaintext(buffer)) {
                                    Log.i("HTTP_D", buffer.readString(charset));
                                    Log.i("HTTP_D", "--> END " + request.method()
                                            + " (" + requestBody.contentLength() + "-byte body)");
                                } else {
                                    Log.i("HTTP_D", "--> END " + request.method() + " (binary "
                                            + requestBody.contentLength() + "-byte body omitted)");
                                }
                            }
                        }
                        long startNs = System.nanoTime();
                        //原始response
                        okhttp3.Response response = chain.proceed(request);
                        if ("local@@@0001".equals(response.header("Crypto-Version"))) {
                            //用AES密钥解密oldResponseBodyStr
                            ResponseBody oldResponseBody = response.body();
                            ResponseBody newResponseBody = ResponseBody.create(mediaType, AESUtil.decode(oldResponseBody.bytes(), true));
                            oldResponseBody.close();
                            //构造新的response
                            response = response.newBuilder().body(newResponseBody).build();
                        }
                        ResponseBody responseBody = response.body();
                        long contentLength = responseBody.contentLength();
                        String bodySize = contentLength != -1 ? contentLength + "-byte" : "unknown-length";
                        Log.i("HTTP_D", "<-- "
                                + response.code()
                                + (response.message().isEmpty() ? "" : ' ' + response.message())
                                + ' ' + response.request().url()
                                + " (" + (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)) + "ms" + (!logHeaders ? ", " + bodySize + " body" : "") + ')');

                        if (logHeaders) {
                            Headers headers = response.headers();
                            for (int i = 0, count = headers.size(); i < count; i++) {
                                Log.d("HTTP_D", headers.name(i) + ": " + headers.value(i));
                            }

                            if (!logBody || !HttpHeaders.hasBody(response)) {
                                Log.i("HTTP_D", "<-- END HTTP");
                            } else if (bodyHasUnknownEncoding(response.headers())) {
                                Log.i("HTTP_D", "<-- END HTTP (encoded body omitted)");
                            } else {
                                BufferedSource source = responseBody.source();
                                source.request(Long.MAX_VALUE); // Buffer the entire body.
                                Buffer buffer = source.getBuffer();

                                Long gzippedLength = null;
                                if ("gzip".equalsIgnoreCase(headers.get("Content-Encoding"))) {
                                    gzippedLength = buffer.size();
                                    try (GzipSource gzippedResponseBody = new GzipSource(buffer.clone())) {
                                        buffer = new Buffer();
                                        buffer.writeAll(gzippedResponseBody);
                                    }
                                }

                                Charset charset = StandardCharsets.UTF_8;
                                MediaType contentType = responseBody.contentType();
                                if (contentType != null) {
                                    charset = contentType.charset(StandardCharsets.UTF_8);
                                }

                                if (!isPlaintext(buffer)) {
                                    Log.i("HTTP_D", "");
                                    Log.i("HTTP_D", "<-- END HTTP (binary " + buffer.size() + "-byte body omitted)");
                                    return response;
                                }

                                if (contentLength != 0) {
                                    Log.i("HTTP_D", "");
                                    Log.i("HTTP_D", buffer.clone().readString(charset));
                                }

                                if (gzippedLength != null) {
                                    Log.i("HTTP_D", "<-- END HTTP (" + buffer.size() + "-byte, "
                                            + gzippedLength + "-gzipped-byte body)");
                                } else {
                                    Log.i("HTTP_D", "<-- END HTTP (" + buffer.size() + "-byte body)");
                                }
                            }
                        }
                        return response;
                    }
                });
            }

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

    //测试升级服务
//    private static UserApi service = createService(UserApi.class, "http://"
//            + "172.10.40.63:30086" + "/v1/");
    private static UserApi service = createService(UserApi.class, buildBaseUrl(SharedPreferencesUtil.getSpDefaultServerPort(App.getInstance().getApplication())));
    //    private static final MediaType MIME_JSON = MediaType.parse("application/json; charset=utf-8");
    private static final MediaType MIME_JSON = SharedPreferencesUtil.getSpEnableHttpCrypt(App.getInstance().getApplication()) ?
            MediaType.parse("text/plain; charset=utf-8") :
            MediaType.parse("application/json; charset=utf-8");
    private static String auth = "";

    private static String buildBaseUrl(String serverAddress) {
        return String.format("http://%s/v1/", serverAddress);
    }

    private static String getAuth() {
        if (TextUtils.isEmpty(auth)) {
            LoginUserDetailData loginUserDetailData =
                    SharedPreferencesUtil.getSpUser(App.getInstance().getApplication().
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
        Log.i(TAG, "yssign=" + s1.toString());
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

    public static Observable<ResponseResult> doLogin(String userNameR, String userPasswordR, int sceneId, String sceneName, String codeUuid, String codeInput) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG, "doLogin error: no network, ignore");
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
//        String userName = userNameR;
//        String userPassword = userPasswordR;
        String userName = Base64.toBase64String(AESUtil.encode(userNameR.getBytes(StandardCharsets.UTF_8), false));
        String userPassword = Base64.toBase64String(AESUtil.encode(userPasswordR.getBytes(StandardCharsets.UTF_8), false));
        String userInfo = null;
        try {
            userInfo = JSONObject.toJSONString(new User(userName, userPassword, sceneId));
            if (!TextUtils.isEmpty(codeUuid) && !TextUtils.isEmpty(codeInput)) {
                JSONObject temp = JSONObject.parseObject(userInfo);
                temp.put("chptcha_id", codeUuid);
                temp.put("chptcha_answer", codeInput);
                userInfo = temp.toJSONString();
            }
            Log.i(TAG, "doLogin，us：" + userNameR + ", encrypted：" + userName + " ，all：" + userInfo);
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (userInfo == null) {
            return null;
        }
        final Call<ResponseBody> call = service.login(RequestBody.create(MIME_JSON, userInfo));
        return Observable.create(subscriber -> call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call1,
                                   Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String loginResult = response.body().string();
                        Log.i(TAG, "doLogin r" + loginResult);
                        ResponseResult responseResult = GsonUtil.fromJson(loginResult, ResponseResult.class);
                        if (responseResult != null && responseResult.getData() != null
                                && responseResult.getCode() == 200) {
                            if (!TextUtils.isEmpty(responseResult.getData().getAuth_token())) {
                                auth = responseResult.getData().getAuth_token();
                                Log.i(TAG, "doLogin token=" + auth);
                                App.getInstance().setLoginUserDetailData(new LoginUserDetailData(
                                        userNameR, encryptAndDecrypt(userPasswordR), responseResult.getData().getName(),
                                        responseResult.getData().getOrg_name(),
                                        System.currentTimeMillis() + 1 * 24 * 3_600L * 1_000L,
                                        auth, sceneId, sceneName));
                                SharedPreferencesUtil.setSpUser(
                                        App.getInstance().getApplication().getApplicationContext(),
                                        App.getInstance().getLoginUserDetailData());
                                subscriber.onNext(responseResult);
                                Log.i(TAG, "doLogin ls");
                            } else {
                                Log.e(TAG, "doLogin，" + "token为空");
                                subscriber.onError(new Exception("操作失败，token为空"));
                            }
                        } else {
                            Log.e(TAG, "doLogin，" + (responseResult == null ? "rr" : responseResult.getMsg()));
                            if (responseResult != null && responseResult.getCode() == 72000) {
                                String errorMsg = responseResult.getCode() + responseResult.getData().getAuth_token();
                                Log.e(TAG, "doLogin，errorMsg" + errorMsg);
                                subscriber.onError(new IOException("操作失败," + errorMsg));
                            } else {
                                subscriber.onError(new IOException("操作失败," +
                                        (responseResult == null ? "响应异常" : responseResult.getMsg())));
                            }
                        }
                    } catch (Exception e) {
                        subscriber.onError(e);
                    }

                } else {
                    subscriber.onError(new HttpException(response));
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call1, Throwable t) {
                subscriber.onError(new UserApiException(call1, t));
            }
        }));
    }


    public static void logout() {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG, "-l-o error: no network, ignore");
            return;
        }
        final Call<ResponseBody> call = service.logout(getAuth());
        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call,
                                   Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        ResponseResult responseResult =
                                GsonUtil.fromJson(response.body().string(), ResponseResult.class);
                        if (responseResult != null && responseResult.getCode() == 200) {
                            Log.i(TAG, "-l-o");
                        } else {
                            Log.e(TAG, "-l-o f，" +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg()));
                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG, e, "-l-o");
                    }
                } else {
                    Log.e(TAG, "-l-o f," + response.toString());
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG, t, "注销");
            }
        });
    }

    public static Observable<ResponseTResult<VerifyCodeInfo>> getLoginVerifyCode() {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG, "get login verify code error: no network, ignore");
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        final Call<ResponseBody> call = service.getLoginVerifyCode();
        return Observable.create(subscriber -> call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call,
                                   Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        ResponseTResult<VerifyCodeInfo> responseResult =
                                GsonUtil.fromJson(response.body().string(), new TypeToken<ResponseTResult<VerifyCodeInfo>>() {
                                }.getType());
                        if (responseResult != null && responseResult.getCode() == 200) {
                            subscriber.onNext(responseResult);
                        } else {
                            subscriber.onError(new IOException("获取验证码失败," +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg())));
                        }
                    } catch (Exception e) {
                        subscriber.onError(e);
                    }
                } else {
                    subscriber.onError(new HttpException(response));
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                subscriber.onError(new UserApiException(call, t));
            }
        }));
    }

    public static Observable<String> doLogout(String auth) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG, "doLogout error: no network, ignore");
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        Log.i(TAG, "doLogout auth :" + auth);
        final Call<ResponseBody> call = service.logout(auth == null ? getAuth() : auth);
        return Observable.create(new Observable.OnSubscribe<String>() {
            @Override
            public void call(final Subscriber<? super String> subscriber) {
                call.enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call,
                                           Response<ResponseBody> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                ResponseResult responseResult =
                                        GsonUtil.fromJson(response.body().string(), ResponseResult.class);
                                if (responseResult != null && responseResult.getCode() == 200) {
                                    Log.i(TAG, "doLogout success");
                                    subscriber.onNext("s");
                                } else {
                                    Log.e(TAG, "doLogout fail，" +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg()));
                                    subscriber.onError(
                                            new IOException("doLogout fail," +
                                                    (responseResult == null ? "响应异常" : responseResult.getMsg())));
                                }
                            } catch (Exception e) {
                                subscriber.onError(e);
                            }
                        } else {
                            subscriber.onError(new HttpException(response));
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call, Throwable t) {
                        subscriber.onError(new UserApiException(call, t));
                    }
                });
            }
        });
    }


    public static long reportTowerPointFileUploaded(TowerPointData tpd, String mediaId, TowerShotStrategy towerShotStrategy) {
        if (tpd == null) {
            return -1;
        }
        String tagInfo = "createLineTower";
        HashMap<String, Object> hashMap = new HashMap<>(4);
        try {
            hashMap.put("latitude", tpd.getTowerLat());
            hashMap.put("longitude", tpd.getTowerLon());
            hashMap.put("altitude", tpd.getTowerAbsoluteAltInMM());
            if (!TextUtils.isEmpty(mediaId)) {
                hashMap.put("media_id", mediaId);
            }
            if (!TextUtils.isEmpty(tpd.getTowerName())) {
                hashMap.put("tower_no", tpd.getTowerName());
            }
            if (towerShotStrategy != null) {
                hashMap.put("attribute_types", towerShotStrategy.attribute_types);
                hashMap.put("towerType", towerShotStrategy.towerType);
            }
            Log.i(TAG_TASK, tagInfo + "，mi" + mediaId + ",ts：" + GsonUtil.getJsonString(hashMap));
        } catch (Exception e) {
            e.printStackTrace();
        }
        final Call<ResponseBody> call = tpd.getTowerAbsoluteAltInMM() == 0 ? service.reportTowerPointFileUploaded(getAuth(), 0/*tpd.getLineId()*/, RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap))) :
                service.reportTowerPointFileUploaded(getAuth(), 0, 0/*tpd.getLineId(), tpd.getTowerId()*/, RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));

        CompletableFuture<Long> completableFuture = new CompletableFuture<>();
        String finalTagInfo = tagInfo;
        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call1,
                                   Response<ResponseBody> response) {
                long towerId = -1;
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        FileUtil.printLongText(TAG_TASK, finalTagInfo + " t" + responseString);
                        Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseTResult.class, ResponseResult.TowerInfoBean.class);
                        ResponseTResult<ResponseResult.TowerInfoBean> responseResult = GsonUtil.fromJson(responseString, listType);
                        if (responseResult != null && responseResult.getCode() == 200) {
                            Log.i(TAG_TASK, finalTagInfo + " success");
                            if (responseResult.getData() != null) {
                                towerId = responseResult.getData().getId();
                            } else {
                                towerId = 1;
                            }
                        } else {
                            Log.e(TAG_TASK, finalTagInfo + "，" +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg()));

                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG_TASK, e, finalTagInfo + "fail");
                    }
                } else {
                    Log.printErrStackTrace(TAG_TASK, new HttpException(response), finalTagInfo + "fail");
                }
                completableFuture.complete(towerId);
            }

            @Override
            public void onFailure(Call<ResponseBody> call1, Throwable t) {
                Log.printErrStackTrace(TAG_TASK, t, finalTagInfo + "fail");
                completableFuture.complete(-1L);
            }
        });


        try {
            return completableFuture.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e1) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            e.printStackTrace();
        }
        return -1;
    }

    public static String uploadFile(File mediaFile, String bucket) {
        MultipartBody.Part body = MultipartBody.Part.
                createFormData("media", mediaFile.getName(),
                        RequestBody.create(MediaType.parse("multipart/form-data"), mediaFile));
        final Call<ResponseBody> uploadCall = service.uploadFile(getAuth(), body, bucket);
        CompletableFuture<String> completableFuture = new CompletableFuture<>();
        uploadCall.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call,
                                   Response<ResponseBody> response) {
                String tmpResult = null;
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG_TASK, "上传文件接口返回" + responseString);
                        ResponseResult responseResult = GsonUtil
                                .fromJson(responseString, ResponseResult.class);
                        if (responseResult != null && responseResult.getCode() == 200 && responseResult.getData() != null) {
                            tmpResult = responseResult.getData().getMedia_id();
                        } else {
                            Log.e(TAG_TASK, "上传文件失败，" + responseString);
                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG_TASK, e, "上传文件失败");
                    }
                } else {
                    Log.printErrStackTrace(TAG_TASK, new HttpException(response), "上传文件失败");
                }
                completableFuture.complete(tmpResult);
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG_TASK, t, "上传文件失败");
                completableFuture.complete(null);
            }
        });

        try {
            return completableFuture.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            e.printStackTrace();
        }
        return null;
    }

    public static <T> Observable<ResponseResult<T>> getTaskInfos(Class<T> dataElementType, int next_id) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "getTaskInfos error: no network, ignore, id: " + next_id);
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        Log.i(TAG_TASK, "getTaskInfos :" + next_id);
        int scene_id = 2;
        if (App.getInstance().getLoginUserDetailData() != null) {
            scene_id = App.getInstance().getLoginUserDetailData().sceneId;
        }
        final Call<ResponseBody> call = service.getTaskInfoList(getAuth(), next_id, scene_id);
        return Observable.create((Observable.OnSubscribe<ResponseResult<T>>) subscriber -> call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call1,
                                   Response<ResponseBody> response) {

                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        FileUtil.printLongText(TAG_TASK, "getTaskInfos:" + responseString);
                        Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseResult.class, dataElementType);
                        ResponseResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                        if (responseResult != null && responseResult.getCode() == 200) {
                            Log.i(TAG_TASK, "getTaskInfos success");
                            subscriber.onNext(responseResult);
                        } else {
                            Log.e(TAG_TASK, "getTaskInfos error，" +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg()));
                            subscriber.onError(new IOException("获取任务列表失败," +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg())));
                        }
                    } catch (Exception e) {
                        subscriber.onError(e);
                    }
                } else {
                    subscriber.onError(new HttpException(response));
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call1, Throwable t) {
                subscriber.onError(new UserApiException(call1, t));
            }
        }));
    }

    public static Observable<String> downloadFileContent(String url) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "download file error: no network, ignore, url: " + url);
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        Log.i(TAG_TASK, "download file " + url);
        final Call<ResponseBody> call = service.downloadFile(url);
        return Observable.create(new Observable.OnSubscribe<String>() {
            @Override
            public void call(final Subscriber<? super String> subscriber) {
                call.enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call,
                                           Response<ResponseBody> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                subscriber.onNext(response.body().string());
                            } catch (Exception e) {
                                subscriber.onError(e);
                            }
                        } else {
                            subscriber.onError(new HttpException(response));
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call, Throwable t) {
                        subscriber.onError(new UserApiException(call, t));
                    }
                });
            }
        });
    }

    public static HashMap<String, String> map = new HashMap<>();

    public static <T> Observable<ResponseTResult<T>> heartBeat(Class<T> dataElementType, String droneSN, String model) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG, String.format("heartBeat error: no network, ignore, sn: %s, model: %s", droneSN, model));
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
//        Log.i(TAG, "heartBeat droneSN:" + droneSN + ";model:" + model);
        final Call<ResponseBody> call = service.heartbeat(getAuth(), droneSN, model);
        return Observable.create((Observable.OnSubscribe<ResponseTResult<T>>) subscriber -> call.enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call1,
                                           Response<ResponseBody> response) {

                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                String responseString = response.body().string();
                                FileUtil.printLongText(TAG, "heartBeat t" + responseString);
                                Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseTResult.class, dataElementType);
                                ResponseTResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                                if (responseResult != null && responseResult.getCode() == 200) {
                                    Log.i(TAG, "heartBeat success");
                                    subscriber.onNext(responseResult);
                                } else {
                                    Log.e(TAG, "heartBeat，" +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg()));
                                    subscriber.onError(new IOException("操作失败," +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg())));
                                }
                            } catch (Exception e) {
                                subscriber.onError(e);
                            } finally {
                                if (response != null && response.body() != null) {
                                    response.body().close();
                                }
                            }
                        } else {
                            subscriber.onError(new HttpException(response));
                            if (response != null && response.body() != null) {
                                response.body().close();
                            }
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call1, Throwable t) {
                        subscriber.onError(new UserApiException(call1, t));
                    }
                })).subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io());
    }

    private static HashMap<String, Object> droneStatusMap = new HashMap<>();

    public static void reportNewDroneStatus(String taskNo, AiriaDroneStatus airiaDroneStatus, float speed,
                                            double distance, float hVelocity, String tower_no, String line_name) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG, "post drone status error: no network, ignore");
            return;
        }
        //        droneStatusMap.put("device_sn", droneSn);
        droneStatusMap.put("latitude", airiaDroneStatus.latitude);
        droneStatusMap.put("longitude", airiaDroneStatus.longitude);
        droneStatusMap.put("altitude", (int) airiaDroneStatus.relativeAlt);
        droneStatusMap.put("speed", speed);
        droneStatusMap.put("aircraftHead", (int) airiaDroneStatus.aircraftYaw);
        droneStatusMap.put("aircraftPitch", (int) airiaDroneStatus.aircraftPitch);
        droneStatusMap.put("aircraftRoll", (int) airiaDroneStatus.aircraftRoll);
        droneStatusMap.put("aircraftBattery", (int) airiaDroneStatus.battery);
        droneStatusMap.put("gimbalPitch", (int) airiaDroneStatus.gimbalPitch);
        droneStatusMap.put("aircraftModel", airiaDroneStatus.model);
        droneStatusMap.put("imgSign", String.format(Locale.CHINESE, "%.1fMbps", airiaDroneStatus.videoDataRate));
        droneStatusMap
                .put("channelInterference", String.format(Locale.CHINESE, "%d dBm", airiaDroneStatus.rssi));
        droneStatusMap.put("compass", airiaDroneStatus.compassCalibrationState.toString());
        droneStatusMap.put("flightMode", airiaDroneStatus.fcFlightMode.toString());
        droneStatusMap.put("rtkStatus", airiaDroneStatus.rtkNetworkStatus);
        droneStatusMap.put("rtkNum", airiaDroneStatus.rtkSatelliteCount);
        droneStatusMap.put("satelliteNum", airiaDroneStatus.rtkSatelliteCount);
        droneStatusMap.put("download", String.format(Locale.CHINESE, "%d kB/s", NetworkUtil.getSpeedDownloadInKByte()));
        droneStatusMap.put("upload", String.format(Locale.CHINESE, "%d kB/s", NetworkUtil.getSpeedUploadInKByte()));
        droneStatusMap.put("distance", distance);
        droneStatusMap.put("verticalVelocity", airiaDroneStatus.velocityZ);
        droneStatusMap.put("horizontalVelocity", hVelocity);
        droneStatusMap.put("tower_no", tower_no);
        droneStatusMap.put("line_name", line_name);

        if (!TextUtils.isEmpty(taskNo)) {
            droneStatusMap.put("task_no", taskNo);
        }
        droneStatusMap.put("signal", airiaDroneStatus.signalQuality);
        int rtk = 0;
        if (airiaDroneStatus.rtkPositionSolution.equals(RTKPositioningSolution.FIXED_POINT)) {
            rtk = 1;
        }
        if (airiaDroneStatus.rtkPositionSolution.equals(RTKPositioningSolution.FLOAT)) {
            rtk = 2;
        }
        if (airiaDroneStatus.rtkPositionSolution.equals(RTKPositioningSolution.SINGLE_POINT)) {
            rtk = 3;
        }
        if (airiaDroneStatus.rtkPositionSolution.equals(RTKPositioningSolution.NONE)) {
            rtk = 4;
        }
        droneStatusMap.put("rtk", rtk);
        droneStatusMap.put("wind_speed", airiaDroneStatus.windSpeed);
        droneStatusMap.put("storage_left_capacity", airiaDroneStatus.sdAiriaCameraStorage.remainingSpace);
        int home_distance = (int) distance;
        if (airiaDroneStatus.homeLocation != null) {
            home_distance = (int) GpsUtils.distance(airiaDroneStatus.homeLocation.getLatitude(), airiaDroneStatus.homeLocation.getLongitude(), airiaDroneStatus.latitude, airiaDroneStatus.longitude);
        }
        droneStatusMap.put("home_distance", home_distance);
        droneStatusMap.put("aircraft_total_flight_duration", airiaDroneStatus.aircraftTotalFlightDuration);
        droneStatusMap.put("aircraft_total_flight_distance", airiaDroneStatus.aircraftTotalFlightDistance);
        droneStatusMap.put("aircraft_total_flight_times", airiaDroneStatus.aircraftTotalFlightTimes);
//        Log.i(TAG, "post drone status model:" + AiriaDroneController.getDroneModel());
        droneStatusMap.put("model", AiriaDroneController.getDroneModel());
        String fileMapInfo = GsonUtil.getJsonString(droneStatusMap);
        Log.i(TAG, "post drone status  " + fileMapInfo);
        final Call<ResponseBody> call = service.reportStatus(getAuth(), airiaDroneStatus.sn,
                RequestBody.create(MIME_JSON, fileMapInfo));
        CompletableFuture<Boolean> completableFuture = new CompletableFuture<>();
        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        Log.i(TAG, " post drone status response " + response.body().string());
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
                completableFuture.complete(true);
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG, t, " post drone status fail");
                completableFuture.complete(false);
            }
        });
        try {
            completableFuture.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            e.printStackTrace();
        }
    }

    private static final HashMap<String, Object> taskDataMap = new HashMap<>();


    public static boolean reportTaskData(String taskNo, long towerId, String image_name,
                                         String compr_media_id, String droneSn, LineTowerTaskData.PhotoInfo photoInfo) {
        taskDataMap.put("tower_id", towerId);
        taskDataMap.put("img_name", image_name);
        taskDataMap.put("media_id", compr_media_id);
        taskDataMap.put("drone_sn", droneSn);
        if (photoInfo != null) {
            taskDataMap.put("panorama", photoInfo.isPanorama());
            taskDataMap.put("row", photoInfo.getPhotoRowIndex());
            taskDataMap.put("column", photoInfo.getPhotoColumnIndex());
            taskDataMap.put("head", photoInfo.getAircraftHead());
            taskDataMap.put("direction", photoInfo.getTowerDirection());
            taskDataMap.put("max_column", photoInfo.getMax_column());
            if (photoInfo.isPanorama() == 1) {
                Log.i(TAG_TASK, "reportTaskData rect :" + GsonUtil.getJsonString(photoInfo.getPanoramaRect()));
                taskDataMap.put("rect", GsonUtil.getJsonString(photoInfo.getPanoramaRect()));
            } else {
                taskDataMap.remove("rect");
                taskDataMap.remove("position");
                if (photoInfo.isKeyShot() == 1) {
                    Log.i(TAG_TASK, "reportTaskData rect :" + GsonUtil.getJsonString(photoInfo.getPanoramaRect()) + ", position :" + GsonUtil.getJsonString(photoInfo.getKeyShotRect()));
                    taskDataMap.put("rect", GsonUtil.getJsonString(photoInfo.getPanoramaRect()));
                    taskDataMap.put("position", GsonUtil.getJsonString(photoInfo.getKeyShotRect()));
                }
            }
        }
        String fileMapInfo = null;
        fileMapInfo = GsonUtil.getJsonString(taskDataMap);
        Log.i(TAG_TASK, "reportTaskData photoInfo : " + photoInfo);
        Log.i(TAG_TASK, "reportTaskData post task data status  " + fileMapInfo);

        final Call<ResponseBody> call = service.uploadTaskData(getAuth(), taskNo,
                RequestBody.create(MIME_JSON, fileMapInfo));
        CompletableFuture<Boolean> completableFuture = new CompletableFuture<>();
        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call,
                                   Response<ResponseBody> response) {
                boolean succeed = false;
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG_TASK, " reportTaskData rdr " + responseString);
                        ResponseResult responseResult = GsonUtil
                                .fromJson(responseString, ResponseResult.class);
                        succeed = (responseResult != null && responseResult.getCode() == 200);
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG_TASK, e, "rdr");
                    }
                } else {
                    Log.printErrStackTrace(TAG_TASK, new HttpException(response), "rdr");
                }
                completableFuture.complete(succeed);
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG_TASK, t, "reportTaskData rdr");
                completableFuture.complete(false);
            }
        });
        try {
            return completableFuture.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            e.printStackTrace();
        }
        return false;
    }


    public static Boolean startOrFinishTask(String taskNo, boolean start, long task_mileage) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, String.format("try %s task error: no network, ignore, taskNo: %s", start ? "active" : "finish", taskNo));
            return false;
        }
        final String desc = start ? "active" : "finish" + " task " + taskNo + " ";
        Log.i(TAG_TASK, "try " + desc);

        HashMap<String, Object> hashMap = new HashMap<>();
        try {
            hashMap.put("task_no", taskNo);
            if (start) {
                hashMap.put("dev_sn", AiriaDroneStatus.getDroneStatus().sn);
            } else {
                hashMap.put("task_mileage", task_mileage);
            }
            Log.i(TAG_TASK, desc + " data :" + GsonUtil.getJsonString(hashMap));
        } catch (Exception e) {
            e.printStackTrace();
        }

        Call<ResponseBody> calltmp = null;
        if (start) {
            calltmp = service.activeTask(getAuth(), RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));
        } else {
            calltmp = service.finishTask(getAuth(), RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));
        }
        final Call<ResponseBody> call = calltmp;
        CompletableFuture<Boolean> completableFuture = new CompletableFuture<>();
        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call,
                                   Response<ResponseBody> response) {
                boolean succeed = false;
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG_TASK, desc + responseString);
                        ResponseResult responseResult = GsonUtil
                                .fromJson(responseString, ResponseResult.class);
                        succeed = (responseResult != null && responseResult.getCode() == 200);
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG_TASK, e, desc);
                    }
                } else {
                    Log.printErrStackTrace(TAG_TASK, new HttpException(response), desc);
                }
                completableFuture.complete(succeed);
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG_TASK, t, desc);
                completableFuture.complete(false);
            }
        });
        try {
            return completableFuture.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            e.printStackTrace();
        }
        return false;
    }

    public static <T> Observable<ResponseResult<T>> getScenes(Class<T> dataElementType) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG, "getScenes error: no network, ignore");
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        final Call<ResponseBody> call = service.scenes();
        return Observable.create(subscriber -> call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call1,
                                   Response<ResponseBody> response) {

                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        FileUtil.printLongText(TAG, "getScenes t" + responseString);
                        Type listType = $Gson$Types.newParameterizedTypeWithOwner(null, ResponseResult.class, dataElementType);
                        ResponseResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                        if (responseResult != null && responseResult.getCode() == 200) {
                            Log.i(TAG, "getScenes");
                            subscriber.onNext(responseResult);
                        } else {
                            Log.e(TAG, "getScenes ，" +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg()));
                            subscriber.onError(new IOException("操作失败," +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg())));
                        }
                    } catch (Exception e) {
                        subscriber.onError(e);
                    }
                } else {
                    subscriber.onError(new HttpException(response));
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call1, Throwable t) {
                subscriber.onError(new UserApiException(call1, t));
            }
        }));
    }

    public static void getLinesList() {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "getLines error: no network, ignore");
            App.getInstance().getCurrentLinesBeans().clear();
            return;
        }
        StringBuilder description = new StringBuilder();
        description.append("获取线路列表");
        CompletableFuture<String> completableFutureLines = new CompletableFuture<>();
        getLines(ResponseResult.LinesBean.class, App.getInstance().getLoginUserDetailData().getSceneId())
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .subscribe(new Subscriber<ResponseResult<ResponseResult.LinesBean>>() {
                    @Override
                    public void onCompleted() {
                        unsubscribe();
                    }

                    @Override
                    public void onError(Throwable e) {
                        Log.printErrStackTrace(TAG_TASK, e, "线路列表失败");
                        unsubscribe();
                        description.append("失败，").append(e.getMessage());
                        completableFutureLines.complete("获取线路列表失败" + e.getMessage());
                    }

                    @Override
                    public void onNext(ResponseResult<ResponseResult.LinesBean> responseResult) {
                        unsubscribe();
                        if (responseResult == null || responseResult.getData() == null) {
                            Log.e(TAG_TASK, "getLines 获取到的线路列表为空");
                            description.append("失败，获取到的线路列表为空");
                            completableFutureLines.complete("获取线路列表失败 获取到的线路列表为空");
                            return;
                        }
                        try {
                            List<ResponseResult.LinesBean> linesBeanList = responseResult.getData().getList();
                            Log.i(TAG_TASK, "getLines linesBeanList :" + GsonUtil.getJsonString(linesBeanList));
                            if (linesBeanList != null && !linesBeanList.isEmpty()) {
                                App.getInstance().setCurrentLinesBeans(linesBeanList);
                            }
                            description.append("成功");
                            completableFutureLines.complete(null);
                        } catch (Exception e) {
                            e.printStackTrace();
                            Log.printErrStackTrace(TAG_TASK, e, "getLines 线路列表获取失败");
                            description.append("失败，").append(e.getMessage());
                            completableFutureLines.complete("获取线路列表失败" + e.getMessage());
                        }
                    }
                });
        try {
            if (null != completableFutureLines.get()) {
                Log.e(TAG_TASK, description.toString());
                App.getInstance().getCurrentLinesBeans().clear();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.printErrStackTrace(TAG_TASK, e, description.toString());
        } catch (ExecutionException e1) {
            e1.printStackTrace();
            Log.printErrStackTrace(TAG_TASK, e1, description.toString());
        }
    }

    private static <T> Observable<ResponseResult<T>> getLines(Class<T> dataElementType, int sceneId) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "getLines error: no network, ignore, sceneId: " + sceneId);
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        Log.i(TAG_TASK, "getLines sceneId:" + sceneId);
        final Call<ResponseBody> call = service.lines(getAuth(), sceneId);
        return Observable.create(subscriber -> call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call1,
                                   Response<ResponseBody> response) {

                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        FileUtil.printLongText(TAG_TASK, "getLines t" + responseString);
                        Type listType = $Gson$Types.newParameterizedTypeWithOwner(null, ResponseResult.class, dataElementType);
                        ResponseResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                        if (responseResult != null && responseResult.getCode() == 200) {
                            Log.i(TAG_TASK, "getLines");
                            subscriber.onNext(responseResult);
                        } else {
                            Log.e(TAG_TASK, "getLines ，" +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg()));
                            subscriber.onError(new IOException("操作失败," +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg())));
                        }
                    } catch (Exception e) {
                        subscriber.onError(e);
                    }
                } else {
                    subscriber.onError(new HttpException(response));
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call1, Throwable t) {
                subscriber.onError(new UserApiException(call1, t));
            }
        }));
    }

    public static <T> Observable<ResponseResult<T>> createLine(Class<T> dataElementType,
                                                               LineTowerTaskData lineTowerTaskData) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "createLine error: no network, ignore, data: " + (lineTowerTaskData == null ? null : lineTowerTaskData));
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        HashMap<String, Object> hashMap = new HashMap<>();
        try {
            hashMap.put("name", lineTowerTaskData.getLineName());
            hashMap.put("voltage", lineTowerTaskData.getVoltage());
            hashMap.put("scene_id", lineTowerTaskData.getScene_id());
            Log.i(TAG_TASK, "createLine data :" + GsonUtil.getJsonString(hashMap));
        } catch (Exception e) {
            e.printStackTrace();
        }
        final Call<ResponseBody> call = service.createLine(getAuth(), RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));
        return Observable.create((Observable.OnSubscribe<ResponseResult<T>>) subscriber -> call.enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call1,
                                           Response<ResponseBody> response) {

                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                String responseString = response.body().string();
                                FileUtil.printLongText(TAG_TASK, "createLine t" + responseString);
                                Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseResult.class, dataElementType);
                                ResponseResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                                if (responseResult != null && responseResult.getCode() == 200) {
                                    Log.i(TAG_TASK, "createLine success");
                                    subscriber.onNext(responseResult);
                                } else {
                                    Log.e(TAG_TASK, "createLine，" +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg()));
                                    subscriber.onError(new IOException("操作失败," +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg())));
                                }
                            } catch (Exception e) {
                                subscriber.onError(e);
                            }
                        } else {
                            subscriber.onError(new HttpException(response));
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call1, Throwable t) {
                        subscriber.onError(new UserApiException(call1, t));
                    }
                })).subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io());
    }

    public static <T> Observable<ResponseTResult<T>> createLineTower(Class<T> dataElementType,
                                                                     LineTowerTaskData lineTowerTaskData) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "createLineTower error: no network, ignore, data: " + (lineTowerTaskData == null ? null : lineTowerTaskData));
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        HashMap<String, Object> hashMap = new HashMap<>();

        try {
            hashMap.put("tower_no", lineTowerTaskData.getTower_no());
            hashMap.put("longitude", lineTowerTaskData.getLongitude());
            hashMap.put("latitude", lineTowerTaskData.getLatitude());
            hashMap.put("altitude", lineTowerTaskData.getAltitude());
            hashMap.put("attribute_types", lineTowerTaskData.getAltitude());
            hashMap.put("towerType", lineTowerTaskData.getAltitude());
            Log.i(TAG_TASK, "createLineTower data :" + GsonUtil.getJsonString(hashMap));
        } catch (Exception e) {
            e.printStackTrace();
        }
        final Call<ResponseBody> call = service.createLineTower(getAuth(), "0"/*Long.toString(lineTowerTaskData.getLine_id())*/, RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));
        return Observable.create((Observable.OnSubscribe<ResponseTResult<T>>) subscriber -> call.enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call1,
                                           Response<ResponseBody> response) {

                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                String responseString = response.body().string();
                                FileUtil.printLongText(TAG_TASK, "createLineTower t" + responseString);
                                Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseTResult.class, dataElementType);
                                ResponseTResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                                if (responseResult != null && responseResult.getCode() == 200) {
                                    Log.i(TAG_TASK, "createLineTower success");
                                    subscriber.onNext(responseResult);
                                } else {
                                    Log.e(TAG_TASK, "createLineTower，" +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg()));
                                    subscriber.onError(new IOException("操作失败," +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg())));
                                }
                            } catch (Exception e) {
                                subscriber.onError(e);
                            }
                        } else {
                            subscriber.onError(new HttpException(response));
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call1, Throwable t) {
                        subscriber.onError(new UserApiException(call1, t));
                    }
                })).subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io());
    }

    public static <T> Observable<ResponseTResult<T>> updateLineTower(Class<T> dataElementType,
                                                                     LineTowerTaskData lineTowerTaskData) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "updateLineTower error: no network, ignore, data: " + (lineTowerTaskData == null ? null : lineTowerTaskData));
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        HashMap<String, Object> hashMap = new HashMap<>();

        try {
            hashMap.put("longitude", lineTowerTaskData.getLongitude());
            hashMap.put("latitude", lineTowerTaskData.getLatitude());
            hashMap.put("altitude", lineTowerTaskData.getAltitude());
            hashMap.put("prev_id", 0);
            Log.i(TAG_TASK, "updateLineTower :" + GsonUtil.getJsonString(hashMap));
        } catch (Exception e) {
            e.printStackTrace();
        }
        final Call<ResponseBody> call = service.updateLineTower(getAuth(), "0", "0",/*Long.toString(lineTowerTaskData.getLine_id()), Long.toString(lineTowerTaskData.getTower_id()),*/ RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));
        return Observable.create((Observable.OnSubscribe<ResponseTResult<T>>) subscriber -> call.enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call1,
                                           Response<ResponseBody> response) {

                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                String responseString = response.body().string();
                                FileUtil.printLongText(TAG_TASK, "updateLineTower t" + responseString);
                                Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseTResult.class, dataElementType);
                                ResponseTResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                                if (responseResult != null && responseResult.getCode() == 200) {
                                    Log.i(TAG_TASK, "updateLineTower success");
                                    subscriber.onNext(responseResult);
                                } else {
                                    Log.e(TAG_TASK, "updateLineTower，" +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg()));
                                    subscriber.onError(new IOException("操作失败," +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg())));
                                }
                            } catch (Exception e) {
                                subscriber.onError(e);
                            }
                        } else {
                            subscriber.onError(new HttpException(response));
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call1, Throwable t) {
                        subscriber.onError(new UserApiException(call1, t));
                    }
                })).subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io());
    }

    public static <T> Observable<ResponseTResult<T>> createTask(Class<T> dataElementType,
                                                                LineTowerTaskData lineTowerTaskData) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "createTask error: no network, ignore, data: " + (lineTowerTaskData == null ? null : lineTowerTaskData));
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        HashMap<String, Object> hashMap = new HashMap<>();
        try {
            hashMap.put("mode", lineTowerTaskData.getMode());
            hashMap.put("scene_id", App.getInstance().getLoginUserDetailData().sceneId);
            hashMap.put("task_mileage", 100);
            hashMap.put("name", lineTowerTaskData.getTaskName());
            hashMap.put("dev_sn", AiriaDroneStatus.getDroneStatus().sn);
            hashMap.put("line_name", lineTowerTaskData.getLineName());
            hashMap.put("voltage", lineTowerTaskData.getVoltage());
            Log.i(TAG_TASK, "createTask :" + GsonUtil.getJsonString(hashMap));
        } catch (Exception e) {
            e.printStackTrace();
        }
        final Call<ResponseBody> call = service.createTask(getAuth(), RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));
        return Observable.create((Observable.OnSubscribe<ResponseTResult<T>>) subscriber -> call.enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call1,
                                           Response<ResponseBody> response) {

                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                String responseString = response.body().string();
                                FileUtil.printLongText(TAG_TASK, "createTask  t" + responseString);
                                if (!TextUtils.isEmpty(lineTowerTaskData.getTask_no())) {
                                    if (!TextUtils.isEmpty(responseString) && responseString.contains("200") && responseString.contains("ok")) {
                                        subscriber.onNext(new ResponseTResult<>());
                                        return;
                                    }
                                }
                                Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseTResult.class, dataElementType);
                                ResponseTResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                                if (responseResult != null && responseResult.getCode() == 200) {
                                    Log.i(TAG_TASK, "createTask success");
                                    subscriber.onNext(responseResult);
                                } else {
                                    Log.e(TAG_TASK, "createTask，" +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg()));
                                    subscriber.onError(new IOException("操作失败," +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg())));
                                    ToastUtils.setResultToToast(responseResult.getMsg());
                                }
                            } catch (Exception e) {
                                subscriber.onError(e);
                            }
                        } else {
                            subscriber.onError(new HttpException(response));
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call1, Throwable t) {
                        subscriber.onError(new UserApiException(call1, t));
                    }
                })).subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io());
    }

    public static ResponseResult.TaskInfoBean createOfflineTask(LineTowerTaskData lineTowerTaskData) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "createOfflineTask error: no network, ignore, data: " + (lineTowerTaskData == null ? null : lineTowerTaskData));
            return null;
        }
        HashMap<String, Object> hashMap = new HashMap<>();
        hashMap.put("mode", lineTowerTaskData.getMode());
        hashMap.put("scene_id", App.getInstance().getLoginUserDetailData().sceneId);
        hashMap.put("task_mileage", 100);
        hashMap.put("name", lineTowerTaskData.getTaskName());
        hashMap.put("dev_sn", AiriaDroneStatus.getDroneStatus().sn);
        hashMap.put("line_name", lineTowerTaskData.getLineName());
        hashMap.put("voltage", lineTowerTaskData.getVoltage());
        Log.i(TAG_TASK, "createOfflineTask :" + GsonUtil.getJsonString(hashMap));
        final Call<ResponseBody> call = service.createTask(getAuth(), RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));
        CompletableFuture<ResponseResult.TaskInfoBean> completableFuture = new CompletableFuture<>();
        call.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call1,
                                   Response<ResponseBody> response) {
                ResponseResult.TaskInfoBean tmp = null;
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        FileUtil.printLongText(TAG_TASK, "createOfflineTask t" + responseString);

                        Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseTResult.class, ResponseResult.TaskInfoBean.class);
                        ResponseTResult<ResponseResult.TaskInfoBean> responseResult = GsonUtil.fromJson(responseString, listType);
                        if (responseResult != null && responseResult.getCode() == 200) {
                            Log.i(TAG_TASK, "createOfflineTask success");
                            tmp = responseResult.getData();
                        } else {
                            Log.e(TAG_TASK, "createOfflineTask fail 0，" +
                                    (responseResult == null ? "响应异常" : responseResult.getMsg()));

                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG_TASK, e, "createOfflineTask  fail 1");
                    }
                } else {
                    Log.printErrStackTrace(TAG_TASK, new HttpException(response), "createOfflineTask  fail 2");

                }
                completableFuture.complete(tmp);
            }

            @Override
            public void onFailure(Call<ResponseBody> call1, Throwable t) {
                Log.printErrStackTrace(TAG_TASK, new UserApiException(call1, t), "createOfflineTask  fail 3");
                completableFuture.complete(null);
            }
        });
        try {
            return completableFuture.get(15, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Log.printErrStackTrace(TAG_TASK, e, "createTask fail 4");
        } catch (InterruptedException e) {
            Log.printErrStackTrace(TAG_TASK, e, "createTask fail 5");
        } catch (TimeoutException e) {
            Log.printErrStackTrace(TAG_TASK, e, "createTask fail 6");
        }
        return null;
    }


    public static <T> Observable<ResponseTResult<T>> towerFinish(Class<T> dataElementType, String tower_no, long
            task_id) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, "towerFinish error: no network, ignore, tower_no: " + tower_no + ",task_id: " + task_id);
            return Observable.create(subscriber -> {
                subscriber.onError(new Exception("无网络"));
            });
        }
        HashMap<String, Object> hashMap = new HashMap<>();
        try {
            hashMap.put("tower_no", tower_no);
            hashMap.put("task_id", task_id);
            Log.i(TAG_TASK, "towerFinish :" + GsonUtil.getJsonString(hashMap));
        } catch (Exception e) {
            e.printStackTrace();
        }
        final Call<ResponseBody> call = service.towerFinish(getAuth(), RequestBody.create(MIME_JSON, GsonUtil.getJsonString(hashMap)));
        return Observable.create((Observable.OnSubscribe<ResponseTResult<T>>) subscriber -> call.enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call1,
                                           Response<ResponseBody> response) {

                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                String responseString = response.body().string();
                                FileUtil.printLongText(TAG_TASK, "towerFinish t" + responseString);
                                Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseTResult.class, dataElementType);
                                ResponseTResult<T> responseResult = GsonUtil.fromJson(responseString, listType);
                                if (responseResult != null && responseResult.getCode() == 200) {
                                    Log.i(TAG_TASK, "towerFinish success");
                                    subscriber.onNext(responseResult);
                                } else {
                                    Log.e(TAG_TASK, "towerFinish，" +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg()));
                                    subscriber.onError(new IOException("操作失败," +
                                            (responseResult == null ? "响应异常" : responseResult.getMsg())));
                                }
                            } catch (Exception e) {
                                subscriber.onError(e);
                            }
                        } else {
                            subscriber.onError(new HttpException(response));
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call1, Throwable t) {
                        subscriber.onError(new UserApiException(call1, t));
                    }
                })).subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io());
    }

    private static RequestBody toRequestBody(String value) {
        RequestBody requestBody = RequestBody.create(MediaType.parse("multipart/form-data"), value);
        return requestBody;
    }

    public static String uploadRouteFile(long task_id, File mediaFile) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, String.format("上传航迹文件 error: no network, ignore, task_id: %s, name: %s , model: %s", task_id, mediaFile.getName(), AiriaDroneStatus.getDroneStatus().model));
            return "上传航迹文件失败, 无网络";
        }
        Log.i(TAG_TASK, "上传航迹文件 task_id:" + task_id + ";name:" + mediaFile.getName() + "; model:" + AiriaDroneStatus.getDroneStatus().model);
        MultipartBody.Part fileBody = MultipartBody.Part.
                createFormData("media", mediaFile.getName(),
                        RequestBody.create(MediaType.parse("multipart/form-data"), mediaFile));
        HashMap<String, RequestBody> routeFileBody = new HashMap<>();
        routeFileBody.put("task_id", toRequestBody(String.valueOf(task_id)));
        routeFileBody.put("drone_model", toRequestBody(AiriaDroneStatus.getDroneStatus().model));
        final Call<ResponseBody> uploadCall = service.uploadRouteFile(getAuth(), fileBody, routeFileBody);
        CompletableFuture<String> completableFuture = new CompletableFuture<>();
        uploadCall.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call,
                                   Response<ResponseBody> response) {
                String tmpResult = "上传航迹文件Response处理中 ";
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG_TASK, "上传航迹文件接口返回" + responseString);
                        ResponseResult responseResult = GsonUtil.fromJson(responseString, ResponseResult.class);
                        if (responseResult != null && responseResult.getCode() == 200) {
                            tmpResult = null;
                        } else {
                            tmpResult = "上传航迹文件失败, " + responseResult.getMsg();
                            Log.e(TAG_TASK, "上传航迹文件失败，" + responseString);
                        }
                    } catch (Exception e) {
                        tmpResult = "上传航迹文件失败, " + e.getMessage();
                        Log.printErrStackTrace(TAG_TASK, e, "上传航迹文件失败");
                    }
                } else {
                    tmpResult = "HTTP " + response.code() + " " + response.message();
                    Log.printErrStackTrace(TAG_TASK, new HttpException(response), "上传航迹文件失败");
                }
                completableFuture.complete(tmpResult);
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG_TASK, t, "上传航迹文件失败");
                completableFuture.complete("上传航迹文件失败, " + t.getMessage());
            }
        });
        String result;
        try {
            result = completableFuture.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            result = "上传航迹文件失败, " + e.getMessage();
        } catch (ExecutionException e) {
            e.printStackTrace();
            result = "上传航迹文件失败, " + e.getMessage();
        }
        Log.e(TAG_TASK, "上传航迹文件 result:" + result);
        return result;
    }

    public static String uploadTaskImageCheck(long task_id, String fileName) {

        Log.i(TAG_TASK, "检查文件上传 task_id:" + task_id + ";imageName:" + fileName);

        ImageCheckData imageCheckData = new ImageCheckData(task_id, fileName, "");
        String body = GsonUtil.getJsonString(imageCheckData);
        final Call<ResponseBody> uploadCall = service.uploadTaskImageCheck(getAuth(), RequestBody.create(MIME_JSON, body));
        CompletableFuture<String> completableFuture = new CompletableFuture<>();
        uploadCall.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG_TASK, "检查图片文件接口返回" + responseString);
                        Type listType = com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, ResponseTResult.class, ResponseResult.ImageCheckBean.class);
                        ResponseTResult<ResponseResult.ImageCheckBean> responseResult = GsonUtil.fromJson(responseString, listType);
                        if (responseResult.getCode() == 200){
                            if (responseResult.getData() != null && responseResult.getData().isIs_already_uploaded()){
                                completableFuture.complete("OK");
                            }else {
                                completableFuture.complete(null);
                            }
                        }else {
                            completableFuture.complete(responseResult.getMsg());
                        }

                    } catch (Exception e) {
                        completableFuture.complete(e.getMessage());
                    }
                } else {
                    Log.i(TAG, "检查图片文件接口返回" + response.code() + " " + response.message());
                    Log.printErrStackTrace(TAG_TASK, new HttpException(response), "检查图片文件失败");
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG_TASK, t, "检查图片文件失败");
                completableFuture.complete("检查图片文件失败, " + t.getMessage());
            }
        });
        String result;
        try {
            result = completableFuture.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            result = "检查图片文件失败, " + e.getMessage();
        } catch (ExecutionException e) {
            e.printStackTrace();
            result = "检查图片文件失败, " + e.getMessage();
        }
        Log.e(TAG_TASK, "检查图片文件 result:" + result);
        return result;
    }


    public static String uploadTaskImage(long task_id, File mediaFile, LineTowerTaskData.PhotoInfo photoInfo) {
        if (!NetworkUtil.isNetworkAvailable(App.getInstance().getApplication())) {
            Log.i(TAG_TASK, String.format("上传图片文件 error: no network, ignore, task_id: %s, imageName: %s", task_id, mediaFile.getName()));
            return "上传图片文件失败, 无网络";
        }
        String isNeedupload = uploadTaskImageCheck(task_id, mediaFile.getName());
        if (isNeedupload != null) {
            if (!isNeedupload.equals("OK")){
                ToastUtils.setResultToToast(isNeedupload);
            }
            return null;
        }
        Log.i(TAG_TASK, "上传图片文件 task_id:" + task_id + ";imageName:" + mediaFile.getName());
        MultipartBody.Part fileBody = MultipartBody.Part.
                createFormData("image", mediaFile.getName(),
                        RequestBody.create(MediaType.parse("multipart/form-data"), mediaFile));
        HashMap<String, RequestBody> routeFileBody = new HashMap<>();
        routeFileBody.put("task_id", toRequestBody(String.valueOf(task_id)));
        routeFileBody.put("drone_model", toRequestBody(AiriaDroneStatus.getDroneStatus().model));
        final Call<ResponseBody> uploadCall = service.uploadTaskImage(getAuth(), fileBody, routeFileBody);
        /*if (photoInfo != null) {
            taskDataMap.put("panorama", photoInfo.isPanorama());
            taskDataMap.put("row", photoInfo.getPhotoRowIndex());
            taskDataMap.put("column", photoInfo.getPhotoColumnIndex());
            taskDataMap.put("head", photoInfo.getAircraftHead());
            taskDataMap.put("direction", photoInfo.getTowerDirection());
            taskDataMap.put("max_column", photoInfo.getMax_column());
            if (photoInfo.isPanorama() == 1) {
                Log.i(TAG_TASK, "reportTaskData rect :" + GsonUtil.getJsonString(photoInfo.getPanoramaRect()));
                taskDataMap.put("rect", GsonUtil.getJsonString(photoInfo.getPanoramaRect()));
            } else {
                taskDataMap.remove("rect");
                taskDataMap.remove("position");
                if (photoInfo.isKeyShot() == 1) {
                    Log.i(TAG_TASK, "reportTaskData rect :" + GsonUtil.getJsonString(photoInfo.getPanoramaRect()) + ", position :" + GsonUtil.getJsonString(photoInfo.getKeyShotRect()));
                    taskDataMap.put("rect", GsonUtil.getJsonString(photoInfo.getPanoramaRect()));
                    taskDataMap.put("position", GsonUtil.getJsonString(photoInfo.getKeyShotRect()));
                }
            }
        }*/
        CompletableFuture<String> completableFuture = new CompletableFuture<>();
        uploadCall.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call,
                                   Response<ResponseBody> response) {
                String tmpResult = "上传图片文件Response处理中 ";
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseString = response.body().string();
                        Log.i(TAG_TASK, "上传图片文件接口返回" + responseString);
                        ResponseResult responseResult = GsonUtil.fromJson(responseString, ResponseResult.class);
                        if (responseResult != null && responseResult.getCode() == 200) {
                            tmpResult = null;
                        } else {
                            tmpResult = "上传图片文件失败, " + responseResult.getMsg();
                            Log.e(TAG_TASK, "上传图片文件失败，" + responseString);
                        }
                    } catch (Exception e) {
                        tmpResult = "上传图片文件失败, " + e.getMessage();
                        Log.printErrStackTrace(TAG_TASK, e, "上传图片文件失败");
                    }
                } else {
                    tmpResult = "HTTP " + response.code() + " " + response.message();
                    Log.printErrStackTrace(TAG_TASK, new HttpException(response), "上传图片文件失败");
                }
                completableFuture.complete(tmpResult);
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Log.printErrStackTrace(TAG_TASK, t, "上传图片文件失败");
                completableFuture.complete("上传图片文件失败, " + t.getMessage());
            }
        });
        String result;
        try {
            result = completableFuture.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            result = "上传图片文件失败, " + e.getMessage();
        } catch (ExecutionException e) {
            e.printStackTrace();
            result = "上传图片文件失败, " + e.getMessage();
        }
        Log.e(TAG_TASK, "上传图片文件 result:" + result);
        return result;
    }

    public static void changeUrl(String new_url) {
        Log.i(TAG, "重新启动服务");
        init = false;
        service = createService(UserApi.class, "http://" + new_url + "/v1/");
    }

    public static void setAuth(String auth) {
        UserApiUtil.auth = auth == null ? "" : auth;
    }

    public static class UserApiException extends Throwable {
        Call<ResponseBody> call;

        public UserApiException(Call<ResponseBody> call, Throwable t) {
            super(t);
            this.call = call;
        }

        public Call<ResponseBody> getCall() {
            return call;
        }

    }


    //检查版本更新
    @SuppressLint("CheckResult")
    public static void versionCheck(Context context, UpdateInterface updateInterface) {
        if (!NetworkUtil.isNetworkAvailable(context)) {
            Log.i(TAG, "升级接口调用时无网络");
            return;
        }
        /*VersionCheckDialog checkDialog = new VersionCheckDialog(context);
        checkDialog.show();*/
        UpdateDataReq updateDataReq = new UpdateDataReq();
        Log.d(TAG,"auth="+getAuth());
        service.version_check(getAuth(), updateDataReq)
                .subscribeOn(io.reactivex.schedulers.Schedulers.newThread())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new Consumer<UpdateDataResp>() {
                    @Override
                    public void accept(UpdateDataResp resp) throws Exception {
                        //checkDialog.dismiss();
                        if (resp != null) {
                            Log.i(TAG, "versionCheck =" + resp);
                            if (resp.code == 200 && resp.data != null) {
                                if (resp.data.canUpdate()) {
                                    updateInterface.update(resp.data.generateMsg());
                                }
                            }
                        } else {

                        }
                    }
                }, throwable -> /*checkDialog.dismiss()*/{});
    }
}
