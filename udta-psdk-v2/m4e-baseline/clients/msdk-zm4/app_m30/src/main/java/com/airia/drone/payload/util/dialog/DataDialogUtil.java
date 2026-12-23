package com.airia.drone.payload.util.dialog;

import android.content.Context;
import android.text.TextUtils;

import com.airia.drone.ui.dialog.LoadingDataDialog;

public class DataDialogUtil {
    private static LoadingDataDialog loadingDataDialog = null;

    public static void showDataDialig(Context context, String content) {
        loadingDataDialog = new LoadingDataDialog(context);
        loadingDataDialog.show();
        if (!TextUtils.isEmpty(content)) {
            loadingDataDialog.setContent(content);
        }
    }

    public static void dismissDataDialog() {
        if (loadingDataDialog != null && loadingDataDialog.isShowing()) {
            loadingDataDialog.dismiss();
        }
    }
}
