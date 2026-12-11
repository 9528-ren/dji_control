package com.airia.drone.ui.dialog;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;

public class DataDialogUtil {
    private static LoadingDataDialog loadingDataDialog = null;
    private static final String TAG = "DataDialogUtil";

    public static void showDataDialog(Context context, String content) {
        if (loadingDataDialog != null && loadingDataDialog.isShowing()) {
            loadingDataDialog.dismiss();
        }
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

    public static void destroy(){
        if (loadingDataDialog != null && loadingDataDialog.isShowing()) {
            loadingDataDialog.dismiss();
        }
        loadingDataDialog = null;
    }

    public static void setContent(String content) {
        if (loadingDataDialog != null && loadingDataDialog.isShowing() && !TextUtils.isEmpty(content)) {
            loadingDataDialog.setContent(content);
        }
    }
}
