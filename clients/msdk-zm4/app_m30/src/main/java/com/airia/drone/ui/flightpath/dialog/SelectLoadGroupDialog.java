package com.airia.drone.ui.flightpath.dialog;

import android.content.Context;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.ui.adapter.SpinnerAdapter;
import com.airia.drone.ui.dialog.CustomDialog;
import com.fczw.aipatrol.util.ToastUtils;

public class SelectLoadGroupDialog extends CustomDialog {
    private final String TAG = "Patrol@SelectLoadGroupDialog";
    private TextView btn_cancel, btn_confirm;
    private String groupName;
    private TextView dialog_title;
    private ImageView dialog_cancel;
    private Spinner spinner_group_name;
    private SpinnerAdapter spinner_group_adapter;

    public String getGroupName() {
        return groupName;
    }

    public SelectLoadGroupDialog(Context context, int width, int height, String[] groupNames, @NonNull onSelectGroupDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_select_point_file_group, R.style.myDialogTheme, Gravity.CENTER);
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("文件导入");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });
        spinner_group_name = findViewById(R.id.spinner_group_name);
        spinner_group_adapter = new SpinnerAdapter(context, R.layout.spinner_checked_black_text, groupNames, spinner_group_name);
        spinner_group_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
        spinner_group_name.setAdapter(spinner_group_adapter);
        btn_cancel = findViewById(R.id.btn_cancel);
        btn_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onCreateClick();
        });
        btn_confirm = findViewById(R.id.btn_confirm);
        btn_confirm.setOnClickListener(v -> {
            boolean checkOK = confirmGroupSettings(groupNames);
            if (!checkOK) {
                return;
            }
            dismiss();
            clickCallback.onLoadClick();
        });
    }

    private boolean confirmGroupSettings(String[] groupNames) {
        if (spinner_group_name.getSelectedItemId() < 0) {
            ToastUtils.setResultToToast("请务必选中一项！");
            return false;
        }
        groupName = groupNames[(int) spinner_group_name.getSelectedItemId()];
        return true;
    }

    public interface onSelectGroupDialogButtonClickCallback {

        void onLoadClick();

        void onCreateClick();

        void onNegativeClick();
    }
}
