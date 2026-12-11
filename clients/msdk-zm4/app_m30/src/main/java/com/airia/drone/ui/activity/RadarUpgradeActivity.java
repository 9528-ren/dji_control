package com.airia.drone.ui.activity;

import android.os.Bundle;
import android.os.Environment;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.airia.drone.R;
import com.airia.drone.update.DownloadInter;
import com.airia.drone.update.RadarUpgradeManager;
import com.airia.drone.update.ToolUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

public class RadarUpgradeActivity extends AppCompatActivity {

    private static final String TAG = "RadarUpgradeActivity";

    // Intent keys
    public static final String EXTRA_CURRENT_VERSION = "extra_current_version";
    public static final String EXTRA_TARGET_VERSION = "extra_target_version";
    public static final String EXTRA_DOWNLOAD_URL = "extra_download_url";

    private String currentVersion;
    private String targetVersion;
    private String targetRadarDownloadUrl;

    private int currentStep = 1;

    // UI Elements
    private TextView tvSubtitle;
    private LinearLayout llStep1, llStep2, llStep3;
    private Button btnPrev, btnNext, btnCancel;

    // Step 1
    private TextView tvCurrentVersion, tvTargetVersion;

    // Step 2
    private TextView tvDownloadStatus, tvDownloadPercent;
    private ProgressBar pbDownload;

    // Step 3
    private TextView tvUploadTitle, tvUploadPercent, tvLogContent;
    private ProgressBar pbUpload;
    private ScrollView svLog;

    // Logic
    private File selectedUpgradeFile;
    private RadarUpgradeManager radarUpgradeManager;
    private boolean isDownloading = false;
    private boolean isUpgrading = false;
    private boolean isUpgradeSuccess = false;
    private retrofit2.Call<okhttp3.ResponseBody> downloadCall;
    private ImageView ivUsbLineRemind;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_radar_upgrade);

        currentVersion = getIntent().getStringExtra(EXTRA_CURRENT_VERSION);
        targetVersion = getIntent().getStringExtra(EXTRA_TARGET_VERSION);
        targetRadarDownloadUrl = getIntent().getStringExtra(EXTRA_DOWNLOAD_URL);

        if (TextUtils.isEmpty(currentVersion)) currentVersion = "未知";
        if (TextUtils.isEmpty(targetVersion)) targetVersion = "未知";

        radarUpgradeManager = new RadarUpgradeManager();

        initViews();
        updateUIForStep();
    }

    private void initViews() {
        tvSubtitle = findViewById(R.id.tv_subtitle);
        llStep1 = findViewById(R.id.ll_step1);
        llStep2 = findViewById(R.id.ll_step2);
        llStep3 = findViewById(R.id.ll_step3);

        tvCurrentVersion = findViewById(R.id.tv_current_version);
        tvTargetVersion = findViewById(R.id.tv_target_version);
        tvCurrentVersion.setText("当前版本：" + currentVersion);
        tvTargetVersion.setText("目标版本：" + targetVersion);

        tvDownloadStatus = findViewById(R.id.tv_download_status);
        tvDownloadPercent = findViewById(R.id.tv_download_percent);
        pbDownload = findViewById(R.id.pb_download);

        tvUploadTitle = findViewById(R.id.tv_upload_title);
        tvUploadPercent = findViewById(R.id.tv_upload_percent);
        tvLogContent = findViewById(R.id.tv_log_content);
        pbUpload = findViewById(R.id.pb_upload);
        svLog = findViewById(R.id.sv_log);

        btnPrev = findViewById(R.id.btn_prev);
        btnNext = findViewById(R.id.btn_next);
        btnCancel = findViewById(R.id.btn_cancel);

        btnPrev.setOnClickListener(v -> handlePrev());
        btnNext.setOnClickListener(v -> handleNext());
        btnCancel.setOnClickListener(v -> handleCancel());
    }

    private void updateUIForStep() {
        llStep1.setVisibility(currentStep == 1 ? View.VISIBLE : View.GONE);
        llStep2.setVisibility(currentStep == 2 ? View.VISIBLE : View.GONE);
        llStep3.setVisibility(currentStep == 3 ? View.VISIBLE : View.GONE);

        tvSubtitle.setText("步骤 " + currentStep + "/3");

        switch (currentStep) {
            case 1:
                tvSubtitle.setText("步骤 1/3：准备升级");
                btnPrev.setVisibility(View.GONE);
                btnNext.setText("下一步");
                btnNext.setEnabled(true);
                btnCancel.setEnabled(true);
                break;
            case 2:
                tvSubtitle.setText("步骤 2/3：下载固件");
                btnPrev.setVisibility(View.VISIBLE);
                btnNext.setText("下一步");

                if (isDownloading) {
                    btnPrev.setEnabled(true);
                    btnNext.setEnabled(false);
                    btnCancel.setEnabled(true);
                } else if (selectedUpgradeFile != null && selectedUpgradeFile.exists()) {
                    btnPrev.setEnabled(true);
                    btnNext.setEnabled(true);
                    btnCancel.setEnabled(true);
                } else {
                    btnPrev.setEnabled(true);
                    btnNext.setEnabled(false); // Can't proceed without file
                    btnCancel.setEnabled(true);
                }
                break;
            case 3:
                tvSubtitle.setText("步骤 3/3：传输与安装");
                btnPrev.setVisibility(View.VISIBLE);

                if (isUpgrading) {
                    btnPrev.setEnabled(false);
                    btnNext.setEnabled(false);
                    btnCancel.setEnabled(false); // Prevent cancel during flash
                    btnNext.setText("正在升级...");
                } else if (isUpgradeSuccess) {
                    btnPrev.setVisibility(View.GONE);
                    btnCancel.setVisibility(View.GONE);
                    btnNext.setEnabled(true);
                    btnNext.setText("完成");
                } else {
                    btnPrev.setEnabled(true);
                    btnNext.setEnabled(true);
                    btnCancel.setEnabled(true);
                    btnNext.setText("重试");
                }
                break;
        }
    }

    private void handlePrev() {
        if (currentStep > 1) {
            if (currentStep == 2 && isDownloading) {
                cancelDownload();
            }
            currentStep--;
            updateUIForStep();
        }
    }

    private void handleNext() {
        if (currentStep == 1) {
            currentStep = 2;
            updateUIForStep();

            // Auto start download if not already downloaded
            if (selectedUpgradeFile == null || !selectedUpgradeFile.exists()) {
                startDownload();
            }
        } else if (currentStep == 2) {
            currentStep = 3;
            updateUIForStep();

            // Auto start upgrade
            checkRadarConnectivityAndUpgrade();
        } else if (currentStep == 3) {
            if (isUpgradeSuccess) {
                finish();
            } else {
                // Retry upgrade
                checkRadarConnectivityAndUpgrade();
            }
        }
    }

    private void handleCancel() {
        if (isUpgrading) {
            ToastUtils.setResultToToast("操作进行中，请稍候...");
            return;
        }
        if (isDownloading) {
            cancelDownload();
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        if (isUpgrading) {
            ToastUtils.setResultToToast("正在升级中，请勿退出");
            return;
        }
        if (isDownloading) {
            cancelDownload();
        }
        super.onBackPressed();
    }

    private void cancelDownload() {
        if (downloadCall != null && !downloadCall.isCanceled()) {
            downloadCall.cancel();
            downloadCall = null;
        }
        isDownloading = false;
        tvDownloadStatus.setText("下载已取消");
    }

    private void startDownload() {
        if (TextUtils.isEmpty(targetRadarDownloadUrl)) {
            ToastUtils.setResultToToast("无效的下载地址");
            return;
        }

        isDownloading = true;
        updateUIForStep();

        tvDownloadStatus.setText("正在连接服务器...");
        pbDownload.setProgress(0);
        tvDownloadPercent.setText("0%");

        File downloadDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (downloadDir == null) {
            ToastUtils.setResultToToast("无法访问存储");
            isDownloading = false;
            updateUIForStep();
            return;
        }

        String fileName = "Maicro_install_" + targetVersion + ".bin";
        File savedFile = new File(downloadDir, fileName);

        String finalUrl = targetRadarDownloadUrl;
        if (!finalUrl.startsWith("http://") && !finalUrl.startsWith("https://")) {
            finalUrl = "http://" + SharedPreferencesUtil.getSpDownLoadServerPort(this) + finalUrl;
        }

        downloadCall = ToolUtil.downloadFile(0, finalUrl, savedFile, "", new DownloadInter() {
            @Override
            public void start() {
                runOnUiThread(() -> tvDownloadStatus.setText("正在下载..."));
            }

            @Override
            public void progress(int percent, long fileLength) {
                runOnUiThread(() -> {
                    pbDownload.setProgress(percent);
                    tvDownloadPercent.setText(percent + "%");
                });
            }

            @Override
            public void success() {
                runOnUiThread(() -> {
                    isDownloading = false;
                    selectedUpgradeFile = savedFile;
                    tvDownloadStatus.setText("下载完成：" + savedFile.getName());
                    updateUIForStep();
                });
            }

            @Override
            public void fail() {
                runOnUiThread(() -> {
                    if (downloadCall != null && downloadCall.isCanceled()) {
                        // handled by cancelDownload
                        return;
                    }
                    isDownloading = false;
                    tvDownloadStatus.setText("下载失败，请返回上一步重试");
                    ToastUtils.setResultToToast("下载失败");
                    updateUIForStep();
                });
            }
        });
    }

    private void checkRadarConnectivityAndUpgrade() {
        isUpgrading = true;
        updateUIForStep();

        tvUploadTitle.setText("正在检查雷达连接...");
        tvLogContent.setText("Checking connectivity to 127.0.0.1:5000...\n");

        new Thread(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", 5000), 2000);
                runOnUiThread(() -> {
                    tvLogContent.append("Connectivity check passed.\n");
                    startRadarUpgrade();
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    isUpgrading = false;
                    ToastUtils.setResultToToast("无法访问127.0.0.1:5000，请确认线束");
                    tvLogContent.append("Connectivity check failed: " + e.getMessage() + "\n");
                    tvUploadTitle.setText("连接雷达失败");
                    updateUIForStep();
                });
            }
        }).start();
    }

    private void startRadarUpgrade() {
        tvUploadTitle.setText("正在向雷达传输固件...");
        pbUpload.setProgress(0);
        tvUploadPercent.setText("0%");

        String baseUrl = "http://127.0.0.1:5000";

        radarUpgradeManager.uploadPackage(baseUrl + "/upload", selectedUpgradeFile, new RadarUpgradeManager.UploadCallback() {
            @Override
            public void onProgress(int percent) {
                pbUpload.setProgress(percent);
                tvUploadPercent.setText(percent + "%");
            }

            @Override
            public void onSuccess(String jobId) {
                Log.i(TAG, "Upload success, Job ID: " + jobId);
                tvLogContent.append("Upload success. Job ID: " + jobId + "\n");
                tvUploadTitle.setText("正在安装固件，请勿断电...");
                startListeningLogs(baseUrl, jobId);
            }

            @Override
            public void onError(String error) {
                isUpgrading = false;
                ToastUtils.setResultToToast("传输失败: " + error);
                tvLogContent.append("Upload failed: " + error + "\n");
                tvUploadTitle.setText("传输失败");
                updateUIForStep();
            }
        });
    }

    private void startListeningLogs(String baseUrl, String jobId) {
        String logUrl = baseUrl + "/log/" + jobId;
        radarUpgradeManager.startLogStream(logUrl, new RadarUpgradeManager.LogCallback() {
            @Override
            public void onLog(String message) {
                tvLogContent.append(message + "\n");
                svLog.fullScroll(View.FOCUS_DOWN);
            }

            @Override
            public void onComplete() {
                isUpgrading = false;
                isUpgradeSuccess = true;
                ToastUtils.setResultToToast("升级完成");
                tvLogContent.append("\n======================\nUpgrade process completed.\n");
                tvUploadTitle.setText("固件升级完成！");
                updateUIForStep();
            }

            @Override
            public void onError(String error) {
                isUpgrading = false;
                tvLogContent.append("\n[Connection Interrupted: " + error + "]\n");
                tvUploadTitle.setText("安装过程中断或异常");
                updateUIForStep();
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (radarUpgradeManager != null) {
            radarUpgradeManager.stopLogStream();
        }
        if (downloadCall != null && !downloadCall.isCanceled()) {
            downloadCall.cancel();
        }
    }
}