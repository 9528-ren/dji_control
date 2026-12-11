package com.fczw.aipatrol.autopilot.peiwang.view;

import android.content.Context;
import android.view.WindowManager;

import com.airia.drone.R;
import com.airia.drone.ui.dialog.CustomDialog;

public class PeiwangTowerConfirmDialog extends CustomDialog {
    private static final String TAG = "PeiwangTowerConfirmDialog";

    private ActionListener mActionListener;

    public void setActionListener(ActionListener listener) {
        mActionListener = listener;
    }

    public PeiwangTowerConfirmDialog(Context context) {
        super(context, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, R.layout.peiwang_tower_confirm_dialog, R.style.myTransDialogTheme);
        setCancelable(false);

        findViewById(R.id.peiwang_tower_confirm_no).setOnClickListener(v -> {
            notifyChoiceMake(0);
            dismiss();
        });
        findViewById(R.id.peiwang_tower_confirm_yes).setOnClickListener(v -> {
            notifyChoiceMake(1);
            dismiss();
        });
    }

    private void notifyChoiceMake(int towerExist) {
        if (mActionListener != null) {
            mActionListener.onChoiceMake(towerExist);
        }
    }

    public interface ActionListener {
        void onChoiceMake(int towerExist);
    }
}
