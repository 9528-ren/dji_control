package com.airia.drone.ui.flightpath.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.ui.dialog.CustomDialog;
import com.fczw.aipatrol.util.ToastUtils;

public class CreatePointFileGroupDialog extends CustomDialog {
    private final String TAG = "Patrol@CreatePointFileGroupDialog";
    private EditText et_group_name;
    private TextView btn_cancel, btn_confirm;
    private String groupName;
    private TextView dialog_title;
    private ImageView dialog_cancel;

    public String getGroupName() {
        return groupName;
    }

    public CreatePointFileGroupDialog(Context context, int width, int height, @NonNull onGroupDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_create_point_file_group, R.style.myDialogTheme, Gravity.CENTER);
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("创建分组");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });
        et_group_name = findViewById(R.id.et_group_name);
        btn_cancel = findViewById(R.id.btn_cancel);
        btn_cancel.setOnClickListener(v -> {
            boolean checkOK = confirmGroupSettings();
            if (!checkOK) {
                return;
            }
            dismiss();
            clickCallback.onCreateClick();
        });
        btn_confirm = findViewById(R.id.btn_confirm);
        btn_confirm.setOnClickListener(v -> {
            boolean checkOK = confirmGroupSettings();
            if (!checkOK) {
                return;
            }
            dismiss();
            clickCallback.onCreateLoadClick();
        });
    }

    private boolean confirmGroupSettings() {
        if (TextUtils.isEmpty(et_group_name.getText())) {
            ToastUtils.setResultToToast("请填写分组名称");
            return false;
        }
        groupName = et_group_name.getText().toString();
        if (groupName.endsWith("线")) {
            ToastUtils.setResultToToast("分组名尽量不要以线结尾");
            return false;
        }
        return true;
    }

    public interface onGroupDialogButtonClickCallback {

        void onCreateLoadClick();

        void onCreateClick();

        void onNegativeClick();
    }
}
