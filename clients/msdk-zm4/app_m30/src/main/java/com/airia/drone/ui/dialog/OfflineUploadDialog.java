package com.airia.drone.ui.dialog;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.NetworkUtil;
import com.tencent.mars.xlog.Log;

import java.util.Locale;

public class OfflineUploadDialog extends CustomDialog {
    TextView tv_dialog_progress_title, tv_dialog_progress_cancel,
            tv_dialog_progress_download_tip, tv_dialog_progress_download_tip_r,
            tv_dialog_progress_upload_tip, tv_dialog_progress_upload_tip_r;
    ProgressBar pb_dialog_download_progress;
    ProgressBar pb_dialog_upload_progress;
    Button btn_dialog_progress_see_origin_pic;
    private int downloadMax = 100;
    private int uploadMax = 100;
    private boolean uploading = false;

    public OfflineUploadDialog(Context context, int downloadMax, int uploadMax) {
        super(context, R.layout.dialog_progress, R.style.myDialogTheme, Gravity.CENTER_HORIZONTAL);
        setCancelable(false);
        tv_dialog_progress_title = this.findViewById(R.id.tv_dialog_progress_title);
        tv_dialog_progress_title.setText("数据上传");
        tv_dialog_progress_cancel = this.findViewById(R.id.tv_dialog_progress_cancel);
        tv_dialog_progress_cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
            }
        });
        tv_dialog_progress_download_tip = this.findViewById(R.id.tv_dialog_progress_download_tip);
        tv_dialog_progress_download_tip_r = this.findViewById(R.id.tv_dialog_progress_download_tip_r);
        pb_dialog_download_progress = this.findViewById(R.id.pb_dialog_download_progress);
        pb_dialog_download_progress.setProgress(0);
        btn_dialog_progress_see_origin_pic = this.findViewById(R.id.btn_dialog_progress_see_origin_pic);
        btn_dialog_progress_see_origin_pic.setVisibility(View.GONE);


        tv_dialog_progress_upload_tip = this.findViewById(R.id.tv_dialog_progress_upload_tip);
        tv_dialog_progress_upload_tip_r = this.findViewById(R.id.tv_dialog_progress_upload_tip_r);
        pb_dialog_upload_progress = this.findViewById(R.id.pb_dialog_upload_progress);
        pb_dialog_upload_progress.setProgress(0);
        pb_dialog_upload_progress.setVisibility(View.VISIBLE);
        tv_dialog_progress_upload_tip.setVisibility(View.VISIBLE);
        tv_dialog_progress_upload_tip_r.setVisibility(View.VISIBLE);
        if (downloadMax > 0) {
            this.downloadMax = downloadMax;
            this.uploadMax = uploadMax;
            pb_dialog_download_progress.setMax(downloadMax);
            tv_dialog_progress_download_tip.setText("0/" + downloadMax);
            tv_dialog_progress_download_tip_r.setText(null);
            pb_dialog_upload_progress.setMax(uploadMax);
            tv_dialog_progress_upload_tip.setText("0/" + uploadMax);
            tv_dialog_progress_upload_tip_r.setText(null);
        } else {
            tv_dialog_progress_download_tip.setText("航迹上传进度未知");
            tv_dialog_progress_download_tip_r.setText(null);
            tv_dialog_progress_upload_tip.setText("照片上传进度未知");
            tv_dialog_progress_upload_tip_r.setText(null);
        }
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                Log.i("fczw-NetWork", "开始监控流量");
                Log.i("fczw-NetWork", NetworkUtil.getNetSpeed(App.getInstance().getApplication()));
                while (OfflineUploadDialog.this != null && OfflineUploadDialog.this.isShowing()) {
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    Log.i("fczw-NetWork", NetworkUtil.getNetSpeed(App.getInstance().getApplication()));
                    if (uploading && tv_dialog_progress_title != null) {
                        tv_dialog_progress_title.post(new Runnable() {
                            @Override
                            public void run() {
                                tv_dialog_progress_upload_tip_r.setText(String.format(Locale.CHINESE, "上传速度:%.2fMB/s",
                                        NetworkUtil.getSpeedUploadInKByte() * 1.0 / 1000));
                            }
                        });
                    }

                }
                Log.i("fczw-NetWork", "停止监控流量");

            }
        });
    }


    public void updateDownloadProgress(int progress, int totalCount) {
        if (totalCount == 0) {
            pb_dialog_download_progress.setProgress(progress);
            tv_dialog_progress_download_tip.setText(progress + "/" + downloadMax);
            if (progress < downloadMax) {
                tv_dialog_progress_download_tip_r.setText("上传杆塔航迹中");
            } else {
                tv_dialog_progress_download_tip_r.setText("航迹已上传完成");
            }
        } else {
//            pb_dialog_download_progress.setProgress(progress);
//            tv_dialog_progress_download_tip.setText(progress + "/" + downloadMax);
//            tv_dialog_progress_download_tip_r.setText("正在创建线路杆塔");
        }
    }

    public void updateUploadProgress(int progress, int totalCount) {
        if (totalCount == 0) {
            pb_dialog_upload_progress.setProgress(progress);
            tv_dialog_progress_upload_tip.setText(progress + "/" + uploadMax);
            if (progress < uploadMax) {
                tv_dialog_progress_upload_tip_r.setText("上传杆塔照片中");
            } else {
                tv_dialog_progress_upload_tip_r.setText("照片已上传完成");
            }
        }

    }
}
