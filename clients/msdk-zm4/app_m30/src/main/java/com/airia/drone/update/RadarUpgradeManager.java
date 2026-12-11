package com.airia.drone.update;

import android.os.Handler;
import android.os.Looper;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import okio.BufferedSink;
import okio.ForwardingSink;
import okio.Okio;
import okio.Sink;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

public class RadarUpgradeManager {

    private static final String TAG = "RadarUpgradeManager";
    private final OkHttpClient client;
    private final Handler mainHandler;
    private Call logCall;

    public RadarUpgradeManager() {
        this.client = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.SECONDS) // Disable read timeout for SSE
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public interface UploadCallback {
        void onProgress(int percent);

        void onSuccess(String jobId);

        void onError(String error);
    }

    public interface LogCallback {
        void onLog(String message);

        void onComplete();

        void onError(String error);
    }

    /**
     * Uploads the upgrade package to the server.
     *
     * @param url      The upload URL
     * @param file     The file to upload
     * @param callback Callback for progress and result
     */
    public void uploadPackage(String url, File file, UploadCallback callback) {
        String contentType = "application/octet-stream"; // Or determine based on file
        RequestBody fileBody = RequestBody.create(MediaType.parse(contentType), file);
        ProgressRequestBody progressBody = new ProgressRequestBody(fileBody, new ProgressRequestBody.Listener() {
            private int lastPercent = -1;

            @Override
            public void onProgress(int percent) {
                if (percent != lastPercent) {
                    lastPercent = percent;
                    mainHandler.post(() -> callback.onProgress(percent));
                }
            }
        });

        MultipartBody requestBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", file.getName(), progressBody)
                .build();

        Request request = new Request.Builder()
                .url(url)
                .post(requestBody)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                mainHandler.post(() -> callback.onError("Upload failed: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful()) {
                    try {
                        String responseStr = response.body().string();
                        JSONObject json = new JSONObject(responseStr);
                        String jobId = json.optString("job_id");
                        if (jobId != null && !jobId.isEmpty()) {
                            mainHandler.post(() -> callback.onSuccess(jobId));
                        } else {
                            mainHandler.post(() -> callback.onError("Invalid response: No job_id"));
                        }
                    } catch (Exception e) {
                        mainHandler.post(() -> callback.onError("Parse response failed: " + e.getMessage()));
                    }
                } else {
                    String errorMsg = "Upload failed: " + response.code();
                    try {
                        String body = response.body().string();
                        JSONObject json = new JSONObject(body);
                        if (json.has("error")) {
                            errorMsg += " " + json.getString("error");
                        } else if (json.has("message")) {
                            errorMsg += " " + json.getString("message");
                        }
                    } catch (Exception ignored) {
                    }
                    final String finalError = errorMsg;
                    mainHandler.post(() -> callback.onError(finalError));
                }
            }
        });
    }

    /**
     * Starts listening to the log stream via SSE.
     *
     * @param url      The log URL
     * @param callback Callback for logs
     */
    public void startLogStream(String url, LogCallback callback) {
        Request request = new Request.Builder()
                .url(url)
                .build();

        logCall = client.newCall(request);
        logCall.enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                if (!call.isCanceled()) {
                    mainHandler.post(() -> callback.onError("Log stream connection failed: " + e.getMessage()));
                }
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful()) {
                    mainHandler.post(() -> callback.onError("Log stream failed: " + response.code()));
                    return;
                }

                ResponseBody body = response.body();
                if (body == null) {
                    mainHandler.post(() -> callback.onError("No response body"));
                    return;
                }

                InputStream is = body.byteStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                String line;
                try {
                    while ((line = reader.readLine()) != null && !call.isCanceled()) {
                        if (line.startsWith("data:")) {
                            String data = line.substring(5).trim();
                            if ("EOF".equals(data)) {
                                mainHandler.post(callback::onComplete);
                                break;
                            } else {
                                mainHandler.post(() -> callback.onLog(data));
                            }
                        }
                    }
                } catch (IOException e) {
                    if (!call.isCanceled()) {
                        mainHandler.post(() -> callback.onError("Reading log stream failed: " + e.getMessage()));
                    }
                } finally {
                    reader.close();
                }
            }
        });
    }

    public void stopLogStream() {
        if (logCall != null) {
            logCall.cancel();
            logCall = null;
        }
    }

    private static class ProgressRequestBody extends RequestBody {
        private final RequestBody delegate;
        private final Listener listener;

        public interface Listener {
            void onProgress(int percent);
        }

        public ProgressRequestBody(RequestBody delegate, Listener listener) {
            this.delegate = delegate;
            this.listener = listener;
        }

        @Override
        public MediaType contentType() {
            return delegate.contentType();
        }

        @Override
        public long contentLength() throws IOException {
            return delegate.contentLength();
        }

        @Override
        public void writeTo(BufferedSink sink) throws IOException {
            CountingSink countingSink = new CountingSink(sink, listener, contentLength());
            BufferedSink bufferedSink = Okio.buffer(countingSink);
            delegate.writeTo(bufferedSink);
            bufferedSink.flush();
        }

        private static class CountingSink extends ForwardingSink {
            private long bytesWritten = 0;
            private final Listener listener;
            private final long contentLength;

            public CountingSink(Sink delegate, Listener listener, long contentLength) {
                super(delegate);
                this.listener = listener;
                this.contentLength = contentLength;
            }

            @Override
            public void write(Buffer source, long byteCount) throws IOException {
                super.write(source, byteCount);
                bytesWritten += byteCount;
                if (contentLength > 0) {
                    int percent = (int) (100 * bytesWritten / contentLength);
                    listener.onProgress(percent);
                }
            }
        }
    }
}
