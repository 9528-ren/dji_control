package com.airia.drone.ui.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.ui.activity.OriginalPhotoCheckActivity;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.NetworkUtil;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PhotoDownloadDialog extends CustomDialog {

    TextView tv_dialog_progress_title, tv_dialog_progress_cancel,
            tv_dialog_progress_download_tip, tv_dialog_progress_download_tip_r,
            tv_dialog_progress_upload_tip, tv_dialog_progress_upload_tip_r;
    ProgressBar pb_dialog_download_progress;
    ProgressBar pb_dialog_upload_progress;
    Button btn_dialog_progress_see_origin_pic;
    private int downloadMax = 100;
    private int uploadMax = 100;
    private boolean uploading = false;
    private List<String> originalPhotoPaths = new ArrayList<>();

    public PhotoDownloadDialog(Context context, int downloadMax) {
        this(context, downloadMax, false);
    }

    public PhotoDownloadDialog(Context context, int downloadMax, boolean uploadVisible) {
        super(context, R.layout.dialog_progress, R.style.myDialogTheme, Gravity.CENTER_HORIZONTAL);
        tv_dialog_progress_title = this.findViewById(R.id.tv_dialog_progress_title);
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
        btn_dialog_progress_see_origin_pic.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.i("TASKDATA", " photoFolderPath :" + GsonUtil.getJsonString(originalPhotoPaths) + " ," + originalPhotoPaths.hashCode());
                OriginalPhotoCheckActivity.startThisActivity(context, originalPhotoPaths.toArray(new String[]{}));
            }
        });
        btn_dialog_progress_see_origin_pic.setEnabled(false);

        tv_dialog_progress_upload_tip = this.findViewById(R.id.tv_dialog_progress_upload_tip);
        tv_dialog_progress_upload_tip_r = this.findViewById(R.id.tv_dialog_progress_upload_tip_r);
        pb_dialog_upload_progress = this.findViewById(R.id.pb_dialog_upload_progress);
        pb_dialog_upload_progress.setProgress(0);
        if (uploadVisible) {
            tv_dialog_progress_upload_tip.setVisibility(View.VISIBLE);
            tv_dialog_progress_upload_tip_r.setVisibility(View.VISIBLE);
            pb_dialog_upload_progress.setVisibility(View.VISIBLE);
        }
        if (downloadMax > 0) {
            this.downloadMax = downloadMax;
            pb_dialog_download_progress.setMax(downloadMax);
            tv_dialog_progress_download_tip.setText("0/" + downloadMax);
            tv_dialog_progress_download_tip_r.setText(null);
            if (uploadVisible) {
                pb_dialog_upload_progress.setMax(downloadMax);
                tv_dialog_progress_upload_tip.setText("0/" + downloadMax);
                tv_dialog_progress_upload_tip_r.setText(null);
            }
        } else {
            tv_dialog_progress_download_tip.setText("下载进度未知");
            tv_dialog_progress_download_tip_r.setText(null);

            if (uploadVisible) {
                tv_dialog_progress_upload_tip.setText("上传进度未知");
                tv_dialog_progress_upload_tip_r.setText(null);
            }
        }

        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                Log.i("fczw-NetWork", "开始监控流量");
                Log.i("fczw-NetWork", NetworkUtil.getNetSpeed(App.getInstance().getApplication()));
                while (PhotoDownloadDialog.this != null && PhotoDownloadDialog.this.isShowing()) {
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


    public void updateDownloadMax(int max) {
        pb_dialog_download_progress.setMax(max);
        this.downloadMax = max;
    }


    public void updateDownloadSpeed(float totalFileSize, float downloadSpeed) {
        tv_dialog_progress_download_tip_r.setText(String.format(Locale.CHINESE, "照片大小:%.2fMB,下载速度:%.2fMB/s", totalFileSize, downloadSpeed));
    }

    public void updateDownloadProgress(int progress, int totalCount) {
        if (progress > -1) {
            if (progress == 0 && totalCount == -1) {
                tv_dialog_progress_download_tip_r.setText("获取列表超时，请重启无人机后再试");
                tv_dialog_progress_download_tip_r.setText(null);
                btn_dialog_progress_see_origin_pic.setEnabled(true);
                btn_dialog_progress_see_origin_pic.setSelected(true);
            } else if (progress == 0 && totalCount == 0) {
                tv_dialog_progress_download_tip_r.setText("未获取到目标照片，请检查sd卡内照片");
                tv_dialog_progress_download_tip_r.setText(null);
            } else {
                pb_dialog_download_progress.setProgress(progress);
                tv_dialog_progress_download_tip.setText(progress + "/" + downloadMax);
                if (progress < downloadMax) {
                    tv_dialog_progress_download_tip_r.setText("准备下载下一张原图照片");
                } else {
                    btn_dialog_progress_see_origin_pic.setEnabled(true);
                    btn_dialog_progress_see_origin_pic.setSelected(true);
                    tv_dialog_progress_download_tip_r.setText("原图照片已全部下载完成");
                }
            }
        } else {
            if (totalCount == -1) {
                tv_dialog_progress_download_tip.setText("正在获取下载原图照片列表");
                tv_dialog_progress_download_tip_r.setText(null);
                btn_dialog_progress_see_origin_pic.setEnabled(true);
                btn_dialog_progress_see_origin_pic.setSelected(true);
            } else if (totalCount == -2 && progress == -2) {
                tv_dialog_progress_download_tip.setText("未找到对应的任务记录，无法进行下载");
                tv_dialog_progress_download_tip_r.setText(null);
            } else if (totalCount == -3 && progress == -3) {
                tv_dialog_progress_download_tip.setText("照片已下载完成");
                tv_dialog_progress_download_tip_r.setText(null);
                pb_dialog_download_progress.setProgress(downloadMax);
                btn_dialog_progress_see_origin_pic.setEnabled(true);
                btn_dialog_progress_see_origin_pic.setSelected(true);
            } else if (totalCount == -4 && progress == -4) {
                tv_dialog_progress_download_tip.setText("未连接无人机，无法下载");
                tv_dialog_progress_download_tip_r.setText(null);
                btn_dialog_progress_see_origin_pic.setEnabled(true);
                btn_dialog_progress_see_origin_pic.setSelected(true);
            }
        }
    }

    public void updateUploadProgress(int progress, int totalCount) {
        if (progress > -1) {
            if (totalCount == -1) {
                pb_dialog_upload_progress.setProgress(uploadMax);
                tv_dialog_progress_upload_tip.setText("当前无数据需要上传");
                tv_dialog_progress_upload_tip_r.setText(null);
                tv_dialog_progress_title.setText("关闭");
            } else if (progress == 0 && totalCount == 0) {
                tv_dialog_progress_title.setText("照片上传中");
                tv_dialog_progress_upload_tip.setText("该次飞行无需数据或者数据丢失");
                tv_dialog_progress_upload_tip_r.setText(null);
            } else if (totalCount > 0) {
                if (!uploading) {
                    uploading = true;
                }
                tv_dialog_progress_title.setText("照片上传中");
                pb_dialog_upload_progress.setProgress(progress);
                tv_dialog_progress_upload_tip.setText(progress + "/" + uploadMax);
                if (progress < uploadMax) {
                    tv_dialog_progress_upload_tip_r.setText("准备上传下一张照片");
                } else {
                    uploading = false;
                    tv_dialog_progress_upload_tip_r.setText("下载照片已全部上传完成");
                }
            }
        } else {
            tv_dialog_progress_title.setText("照片上传");
            if (totalCount == -1) {
                tv_dialog_progress_upload_tip.setText("该次飞行无法上传照片，照片文件夹已丢失");
                tv_dialog_progress_upload_tip_r.setText(null);
            } else if (totalCount == -2) {
                tv_dialog_progress_upload_tip.setText("无法上传照片，压缩功能不可用");
                tv_dialog_progress_upload_tip_r.setText(null);
            } else if (totalCount == -3) {
                tv_dialog_progress_upload_tip.setText("无法上传照片，请等待！下载重置完成！的提示");
                tv_dialog_progress_upload_tip_r.setText(null);
            } else if (totalCount == -4) {
                tv_dialog_progress_upload_tip.setText("下载状态已重置，请重新选择照片下载上传");
                tv_dialog_progress_upload_tip_r.setText(null);

            }
        }
    }

    public void addPhotoPath(String photoFolderPath) {
        if (TextUtils.isEmpty(photoFolderPath)) {
            return;
        }
        if (!photoFolderPath.endsWith("/")) {
            photoFolderPath = photoFolderPath + "/";
        }
        Log.i("TASKDATA", "try add photoFolderPath :" + photoFolderPath + " ," + originalPhotoPaths.hashCode());
        if (!originalPhotoPaths.contains(photoFolderPath)) {
            originalPhotoPaths.add(photoFolderPath);
            Log.i("TASKDATA", "successfully add photoFolderPath :" + photoFolderPath + " ," + originalPhotoPaths.hashCode());
        }
    }


    public void updateUploadMax(int size) {
        pb_dialog_upload_progress.setMax(size);
        this.uploadMax = size;
    }
}
