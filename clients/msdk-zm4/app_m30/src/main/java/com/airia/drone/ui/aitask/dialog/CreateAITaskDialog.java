package com.airia.drone.ui.aitask.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.fczw.aipatrol.autopilot.peiwang.TowerLineNameView;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;

public class CreateAITaskDialog extends CustomDialog {
    private final String TAG = "Patrol@CreateAITaskDialog";
    private EditText et_task_name;
    private TowerLineNameView et_line_name;
    private TextView drone_info, user_info, company_info, btn_cancel, btn_confirm;
    private Switch switch_startNow;
    private String taskName, lineName;
    private boolean isStartNow;
    private TextView dialog_title;
    private ImageView dialog_cancel;
    private int kVNumber = -1;

    public String getTaskName() {
        return taskName;
    }

    public String getLineName() {
        return lineName;
    }

    public int getKVNumber() {
        return kVNumber;
    }

    public boolean isStartNow() {
        return isStartNow;
    }

    public CreateAITaskDialog(Context context, int width, int height, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_create_ai_task, R.style.myDialogTheme, Gravity.CENTER);
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("创建AI自主巡检任务");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });
        et_task_name = findViewById(R.id.et_task_name);
        et_line_name = findViewById(R.id.et_line_name);
        if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
            et_line_name.setContent("10", "");
        } else {
            et_line_name.setContent("220", "");
        }
        drone_info = findViewById(R.id.drone_info);
        drone_info.setText(AiriaDroneStatus.getDroneStatus().model);
        user_info = findViewById(R.id.user_info);
        user_info.setText(App.getInstance().getLoginUserDetailData().name);
        company_info = findViewById(R.id.company_info);
        company_info.setText(App.getInstance().getLoginUserDetailData().company);
        btn_cancel = findViewById(R.id.btn_cancel);
        btn_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });
        btn_confirm = findViewById(R.id.btn_confirm);
        btn_confirm.setOnClickListener(v -> {
            boolean checkOK = confirmPeiWangSettings();
            if (!checkOK) {
                return;
            }
            dismiss();
            clickCallback.onPositiveClick();
        });
        switch_startNow = findViewById(R.id.switch_startNow);
        switch_startNow.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                isStartNow = isChecked;
            }
        });
    }

    private boolean confirmPeiWangSettings() {
        if (TextUtils.isEmpty(et_task_name.getText())) {
            ToastUtils.setResultToToast("请填写任务名称");
            return false;
        }
        taskName = et_task_name.getText().toString();

        lineName = et_line_name.getContent();
        if (LineRuleUtils.checkLineNameError(lineName)) {
            return false;
        }

        kVNumber = et_line_name.getKV();

        if (switch_startNow.isChecked()) {
            isStartNow = true;
        }

        return true;
    }
}
