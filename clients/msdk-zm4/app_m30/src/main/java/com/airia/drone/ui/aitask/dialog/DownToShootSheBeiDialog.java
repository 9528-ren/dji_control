package com.airia.drone.ui.aitask.dialog;

import android.content.Context;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;

public class DownToShootSheBeiDialog extends CustomDialog {

    private TextView tv_negative_dialog, tv_positive_dialog;
    private TextView tv_dialog_title, allow_down_dialog;

    public DownToShootSheBeiDialog(Context context, int width, int height, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_down_to_shoot_shebei, R.style.myDialogTheme);
        setCancelable(false);
        tv_positive_dialog = findViewById(R.id.tv_positive_dialog);
        tv_positive_dialog.setOnClickListener(v -> {
            clickCallback.onPositiveClick();
            dismiss();
        });
        tv_negative_dialog = findViewById(R.id.tv_negative_dialog);
        tv_negative_dialog.setOnClickListener(v -> {
            clickCallback.onNegativeClick();
            dismiss();
        });
        tv_dialog_title = findViewById(R.id.tv_dialog_title);
        allow_down_dialog = findViewById(R.id.allow_down_dialog);
    }

    public void updateContent(String title, String noticeContent, String positive, String negative) {
//        tv_dialog_title.setText("下降拍塔号牌确认");
//        allow_down_dialog.setText("是否允许下降到合适位置拍摄塔号牌");
        tv_dialog_title.setText(title);
        allow_down_dialog.setText(noticeContent);
        tv_positive_dialog.setText(positive);
        tv_negative_dialog.setText(negative);
    }
}
