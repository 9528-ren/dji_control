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

public class CustomOperationDialog extends CustomDialog {
    private final String TAG = "Patrol@CustomOperationDialog";
    private TextView dialog_title, dialog_msg, btn_cancel, btn_confirm, btn_neutral;
    private LinearLayout ly_btn_neutral;

    public CustomOperationDialog(Context context, int width, int height, String title, String msg, String confirm, String cancel, String neutral, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_custom_operation, R.style.myDialogTheme, Gravity.CENTER);
        Log.i(TAG, "CustomOperationDialog title:" + title + ";msg:" + msg + ";confirm:" + confirm + ";cancel:" + cancel + ";neutral:" + neutral);
        dialog_title = findViewById(R.id.dialog_title);
        dialog_title.setText(title);
        dialog_msg = findViewById(R.id.dialog_msg);
        dialog_msg.setText(msg);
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
        } else {
            btn_confirm.setTextColor(getContext().getResources().getColor(R.color.colorAccent));
        }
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
