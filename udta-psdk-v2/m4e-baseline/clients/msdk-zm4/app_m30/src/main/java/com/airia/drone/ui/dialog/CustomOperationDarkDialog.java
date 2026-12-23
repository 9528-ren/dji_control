package com.airia.drone.ui.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.tencent.mars.xlog.Log;

public class CustomOperationDarkDialog extends CustomDialog {
    private final String TAG = "Patrol@CustomOperationDarkDialog";
    private TextView dialog_title, dialog_msg, btn_cancel, btn_confirm, btn_neutral, dialog_error_msg;
    private LinearLayout ly_btn_neutral;

    public CustomOperationDarkDialog(Context context, int width, int height, String title, String errorMsg, String msg, String confirm, String cancel, String neutral, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_custom_operation_dark, R.style.myDialogDarkTheme, Gravity.LEFT | Gravity.TOP, context.getResources().getDimension(R.dimen.dp_5), context.getResources().getDimension(R.dimen.uxsdk_110_dp));
        Log.i(TAG, "CustomOperationDarkDialog title:" + title + ";msg:" + msg + ";confirm:" + confirm + ";cancel:" + cancel + ";neutral:" + neutral);
        dialog_title = findViewById(R.id.dialog_title);
        dialog_title.setText(title);
        dialog_msg = findViewById(R.id.dialog_msg);
        dialog_msg.setText(msg);
        dialog_error_msg = findViewById(R.id.dialog_error_msg);
        if (errorMsg == null) {
            dialog_error_msg.setVisibility(View.GONE);
        } else {
            dialog_error_msg.setVisibility(View.VISIBLE);
            dialog_error_msg.setText("异常退出原因：" + errorMsg);
        }
        btn_cancel = findViewById(R.id.btn_cancel);
        btn_cancel.setText(cancel);
        btn_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });
        btn_confirm = findViewById(R.id.btn_confirm);
        btn_confirm.setText(confirm);
        if (title.contains("删除")) {
            btn_confirm.setTextColor(getContext().getResources().getColor(R.color.red_ff3e3e));
        } /*else {
            btn_confirm.setTextColor(getContext().getResources().getColor(R.color.colorAccent));
        }*/
        btn_confirm.setOnClickListener(v -> {
            dismiss();
            clickCallback.onPositiveClick();
        });
        ly_btn_neutral = findViewById(R.id.ly_btn_neutral);
        btn_neutral = findViewById(R.id.btn_neutral);
        if (TextUtils.isEmpty(neutral)) {
            ly_btn_neutral.setVisibility(View.GONE);
        } else {
            ly_btn_neutral.setVisibility(View.VISIBLE);
            btn_neutral.setText(neutral);
            btn_neutral.setOnClickListener(v -> {
                dismiss();
                clickCallback.onNeutralClick();
            });
        }
    }

    public interface onDialogButtonClickCallback {

        void onPositiveClick();

        void onNeutralClick();

        void onNegativeClick();
    }
}
