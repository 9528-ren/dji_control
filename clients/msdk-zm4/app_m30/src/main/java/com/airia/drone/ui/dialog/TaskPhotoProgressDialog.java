package com.airia.drone.ui.dialog;

import android.app.Dialog;
import android.content.Context;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import com.airia.drone.R;
import com.airia.drone.databinding.DialogPhotoDownloadingBinding;

/**
 * @ClassName TaskPhotoDownloadDialog
 * @Description 飞行照片下载中对话框
 * @Author marydeng
 * @Date 2023/6/29 15:33
 * @Version 1.0
 */
public class TaskPhotoProgressDialog extends Dialog {

    private final DialogPhotoDownloadingBinding binding;
    private DialogListener dialogListener;

    public TaskPhotoProgressDialog(Context context) {
        super(context, R.style.myDialogTheme);
        binding = DialogPhotoDownloadingBinding.inflate(LayoutInflater.from(context));

        setContentView(binding.getRoot());

        Window window = getWindow();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                window.getDecorView().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        WindowManager.LayoutParams layoutParams = window.getAttributes();
        layoutParams.width = WindowManager.LayoutParams.WRAP_CONTENT;
        layoutParams.height = WindowManager.LayoutParams.WRAP_CONTENT;
        layoutParams.gravity = Gravity.CENTER;
        window.setAttributes(layoutParams);

        initView();
    }

    private void initView() {
        binding.pbDialog.setMax(100);
        binding.pbDialog.setProgress(0);
        binding.tvProgress.setText("0%");
        binding.tvCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TaskPhotoProgressDialog.this.dismiss();
                if (dialogListener != null) {
                    dialogListener.onCancelClick();
                }
            }
        });
    }

    public void showDownloadDialog() {
        if (this.isShowing()) {
            this.dismiss();
        }

        binding.tvProgressTitle.setText(getContext().getString(R.string.dialog_title_download));
        binding.pbDialog.setProgress(0);
        binding.tvProgress.setText("0%");

        this.show();
    }

    public void showUploadDialog() {
        if (this.isShowing()) {
            this.dismiss();
        }

        binding.tvProgressTitle.setText(getContext().getString(R.string.dialog_title_upload));
        binding.pbDialog.setProgress(0);
        binding.tvProgress.setText("0%");

        this.show();

    }

    public void showDeleteDialog() {
        if (this.isShowing()) {
            this.dismiss();
        }
        binding.tvProgressTitle.setText(getContext().getString(R.string.dialog_title_delete));
        binding.pbDialog.setProgress(0);
        binding.tvProgress.setText("0%");
        this.show();
    }


    public void updateProgress(int progress) {
        binding.pbDialog.setProgress(progress);
        binding.tvProgress.setText(progress + "%");
    }

    public void setDialogListener(DialogListener dialogListener) {
        this.dialogListener = dialogListener;
    }

    public interface DialogListener {
        void onCancelClick();
    }

}
