package com.airia.drone.ui.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.util.ToastUtils;

public class ChooseDirectionDialog extends CustomDialog {

    private RadioGroup rg_line_direction;
    private TextView negativeBtn, positiveBtn, jumpBtn;
    private EditText edittext_tower_point_device_part_name_peiwang_dialog_choose_direction;
    private LinearLayout ly_line_direction;


    private int belongType = 0;

    public String getDevicePartName() {
        return devicePartName;
    }

    private String devicePartName = "未知";

    public int getBelongType() {
        return belongType;
    }

    public ChooseDirectionDialog(Context context, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, R.layout.dialog_choose_direction, R.style.myDialogTheme);
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        edittext_tower_point_device_part_name_peiwang_dialog_choose_direction =
                findViewById(R.id.edittext_tower_point_device_part_name_peiwang_dialog_choose_direction);
        rg_line_direction = findViewById(R.id.rg_line_direction);

        rg_line_direction.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_pre:
                        belongType = -1;
                        break;
                    case R.id.rb_next:
                        belongType = 1;
                        break;
                    default:
                        break;
                }
            }
        });

        ly_line_direction = findViewById(R.id.ly_line_direction);
        if (PeiWangNavHandler.getInstance().isManualAddPointStage()) {
            ly_line_direction.setVisibility(View.GONE);
            rg_line_direction.check(R.id.rb_pre);
        } else {
            ly_line_direction.setVisibility(View.VISIBLE);
        }

        positiveBtn = findViewById(R.id.tv_positive);
        positiveBtn.setOnClickListener(v -> {
            if (edittext_tower_point_device_part_name_peiwang_dialog_choose_direction == null ||
                    TextUtils.isEmpty(edittext_tower_point_device_part_name_peiwang_dialog_choose_direction.getText().toString())) {
                ToastUtils.setResultToToast("请填写拍照名称");
                return;
            }
            devicePartName =
                    edittext_tower_point_device_part_name_peiwang_dialog_choose_direction.getText().toString().trim();
            if (belongType == 0) {
                ToastUtils.setResultToToast("请选择拍照点归属于哪一个塔");
                return;
            }
            clickCallback.onPositiveClick();
        });

        negativeBtn = findViewById(R.id.tv_negative);
        negativeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clickCallback.onNegativeClick();
                dismiss();
            }
        });

    }
}
