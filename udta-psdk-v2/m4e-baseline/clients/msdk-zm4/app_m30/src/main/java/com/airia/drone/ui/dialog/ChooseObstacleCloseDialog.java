package com.airia.drone.ui.dialog;

import android.content.Context;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.ArrayList;
import java.util.List;

public class ChooseObstacleCloseDialog extends CustomDialog {

    private CheckBox cb_close_horizontal, cb_close_upward, cb_close_downward;
    private TextView negativeBtn, positiveBtn;

    public ChooseObstacleCloseDialog(Context context, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, CustomDialog.ratioOfWidth(0.65F), CustomDialog.ratioOfHeight(0.6F), R.layout.dialog_choose_obstacle_close, R.style.myDialogTheme);
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        cb_close_horizontal = findViewById(R.id.cb_close_horizontal);
        cb_close_upward = findViewById(R.id.cb_close_upward);
        cb_close_downward = findViewById(R.id.cb_close_downward);
        positiveBtn = findViewById(R.id.tv_positive);
        positiveBtn.setOnClickListener(v -> {
            List<Integer> modeList = new ArrayList<>();
            if (cb_close_horizontal.isChecked()) {
                modeList.add(0);
            }
            if (cb_close_upward.isChecked()) {
                modeList.add(1);
            }
            if (cb_close_downward.isChecked()) {
                modeList.add(2);
            }
            if (modeList.isEmpty()) {
                ToastUtils.setResultToToast("请选择避障关闭方向！");
            } else {
                clickCallback.onPositiveClick(modeList);
                dismiss();
            }
        });

        negativeBtn = findViewById(R.id.tv_negative);
        negativeBtn.setOnClickListener(v -> dismiss());

    }

    public void refreshCheck() {
        if (AiriaDroneStatus.getDroneStatus().perceptionInfo != null) {
            cb_close_horizontal.setChecked(!AiriaDroneStatus.getDroneStatus().perceptionInfo.isHorizontalObstacleAvoidanceEnabled());
            cb_close_upward.setChecked(!AiriaDroneStatus.getDroneStatus().perceptionInfo.isUpwardObstacleAvoidanceEnabled());
            cb_close_downward.setChecked(!AiriaDroneStatus.getDroneStatus().perceptionInfo.isDownwardObstacleAvoidanceEnabled());
        }
    }

    public interface onDialogButtonClickCallback {
        void onPositiveClick(List<Integer> modeList);
    }
}
