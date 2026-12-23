package com.airia.drone.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.fczw.aipatrol.util.ToastUtils;

import dji.v5.common.callback.CommonCallbacks;
import dji.v5.common.error.IDJIError;
import dji.v5.manager.account.UserAccountManager;

public class LoginDJIAccountActivity extends BaseActivity {
    private Handler mHandler = new Handler(Looper.getMainLooper());

    public static void start(Activity ac) {
        ac.startActivity(new Intent(ac, LoginDJIAccountActivity.class));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UserAccountManager.getInstance().logInDJIUserAccount(LoginDJIAccountActivity.this, true, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onSuccess() {
                ToastUtils.setResultToToast("登录大疆账号成功");

                setResult(Activity.RESULT_OK);
                finish();
            }

            @Override
            public void onFailure(IDJIError djiError) {
                ToastUtils.setResultToToast("登录大疆账号失败" + djiError.description());

                finish();
            }
        });
        mHandler.postDelayed(mCheckLoginDialogDismissRunnable, 1000L);
    }

    @Override
    protected void onDestroy() {
        mHandler.removeCallbacks(mCheckLoginDialogDismissRunnable);
        super.onDestroy();
    }

    private Runnable mCheckLoginDialogDismissRunnable = () -> {
        if (loginDialogDismissed()) {
            finish();
        } else {
            checkLoginDialogDismiss();
        }
    };

    private void checkLoginDialogDismiss() {
        mHandler.postDelayed(mCheckLoginDialogDismissRunnable, 200);
    }

    private boolean loginDialogDismissed() {
        return getSupportFragmentManager().getFragments().size() == 0;
    }
}
