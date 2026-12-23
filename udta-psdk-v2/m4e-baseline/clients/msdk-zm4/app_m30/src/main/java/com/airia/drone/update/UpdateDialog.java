package com.airia.drone.update;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.fczw.aipatrol.http.UpgradeApiUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.Objects;

public class UpdateDialog extends Dialog {
    private RelativeLayout rl_update_advise;
    private TextView tv_update_later, tv_update_now, tv_update_force, tv_progress, tv_install_tip, tv_detail, tv_version_msg;
    private LinearLayout ll_download_progress;
    private ProgressBar progressBar;
    private UpdateMessage message;
    private File apkFile;
    private Activity activity;
    private StringBuilder stringBuilder = new StringBuilder();

    public UpdateDialog(@NonNull Context context, Activity activity, UpdateMessage message) {
        super(context);
        this.message = message;
        apkFile = new File(activity.getExternalFilesDir("update"), "update.apk");
        this.activity = activity;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dialog_version_update);
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        Objects.requireNonNull(getWindow()).setBackgroundDrawableResource(android.R.color.transparent);
        initView();
        if (message != null) {
            if (!TextUtils.isEmpty(message.tip)) {
                tv_detail.setText(message.tip);
            }

            StringBuilder stringBuilder = new StringBuilder();
            stringBuilder.append("版本号:");
            if (!TextUtils.isEmpty(message.version)) {
                if (message.version.contains("1.0.0.2700")) {
                    stringBuilder.append("v1.0.0.27");
                } else {
                    stringBuilder.append(message.version);
                }
            }
            stringBuilder.append("      大小");
            stringBuilder.append(": " + message.size + "");
            tv_version_msg.setText(stringBuilder.toString());

            showUpdate(message.isForce);
        }
    }

    @SuppressLint("ResourceAsColor")
    @Override
    protected void onStart() {
        super.onStart();
        if(true){
            return;
        }
        Window window = getWindow();
        window.getDecorView().setPadding(0, 0, 0, 0);
        WindowManager.LayoutParams params = window.getAttributes();
        params.width = ToolUtil.getScreenWidth(getContext()) - 300;
        params.height = ToolUtil.getScreenHeight(getContext()) - 100;
        window.setAttributes(params);
    }

    private void initView() {
        rl_update_advise = findViewById(R.id.rl_update_advise);
        tv_update_later = findViewById(R.id.tv_update_later);
        tv_update_now = findViewById(R.id.tv_update_now);
        tv_update_force = findViewById(R.id.tv_update_force);
        tv_progress = findViewById(R.id.tv_progress);
        tv_install_tip = findViewById(R.id.tv_install_tip);
        tv_detail = findViewById(R.id.tv_detail);
        ll_download_progress = findViewById(R.id.ll_download_progress);
        progressBar = findViewById(R.id.progressBar);
        tv_version_msg = findViewById(R.id.tv_version_msg);

        tv_update_later.setOnClickListener(view -> dismiss());
        tv_update_now.setOnClickListener(view -> downLoad());
        tv_update_force.setOnClickListener(view -> downLoad());
    }

    public void showUpdate(boolean isForce) {
        if (isForce) {
            tv_update_force.setVisibility(View.VISIBLE);
        } else {
            rl_update_advise.setVisibility(View.VISIBLE);
        }
    }

    private void downLoad() {
        // 测试路径  "http://221.6.205.98:9099/staticFiles/appstore/apk/20230518113820-PhoneShip_1.3.5.apk"
        if (TextUtils.isEmpty(message.urlPath)) {
            ToastUtils.setResultToToast("未获取到下载路径");
            return;
        }
        Log.i("升级处理", "app路径--" + message.urlPath);
        double totalSize = 0L;
        if (!TextUtils.isEmpty(message.size)) {
            try {
                String s1 = message.size.replaceAll(" ", "");
                String s2 = s1.split("MB")[0];
                totalSize = Double.parseDouble(s2);
            } catch (Exception e) {

            }
        }
        ToolUtil.downloadFile((long) (totalSize * 1024 * 1024), message.urlPath, apkFile, UpgradeApiUtil.APP_KEY, new DownloadInter() {
            @Override
            public void fail() {
                activity.runOnUiThread(() -> {
                    ToastUtils.setResultToToast("安装失败，请重启app");
                    dismiss();
                    if (message.isForce) {
                        Log.i("升级处理", "强制升级失败，退出app");
                        System.exit(0);
                    }
                });

            }

            @Override
            public void progress(int progress, long fileLength) {
                activity.runOnUiThread(() -> {
                    stringBuilder.setLength(0);
                    stringBuilder.append("下载中 ");
                    stringBuilder.append(progress);
                    stringBuilder.append("%");
                    progressBar.setProgress(progress);
                    tv_progress.setText(stringBuilder.toString());
                });
            }

            @Override
            public void success() {
                activity.runOnUiThread(() -> {
                    ll_download_progress.setVisibility(View.GONE);
                    tv_install_tip.setVisibility(View.VISIBLE);
                    ToolUtil.installApk(apkFile, activity);
                });
            }

            @Override
            public void start() {
                activity.runOnUiThread(() -> {
                    rl_update_advise.setVisibility(View.GONE);
                    tv_update_force.setVisibility(View.GONE);
                    ll_download_progress.setVisibility(View.VISIBLE);
                });
            }
        });
    }
}
