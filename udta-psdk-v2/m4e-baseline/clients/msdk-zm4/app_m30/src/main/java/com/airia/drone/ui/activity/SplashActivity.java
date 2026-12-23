package com.airia.drone.ui.activity;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.airia.drone.R;
import com.airia.drone.callback.DroneConnectCallback;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.m3.M3WidgetControlActivity;

import java.util.concurrent.atomic.AtomicBoolean;

import dji.v5.ux.core.communication.DefaultGlobalPreferences;
import dji.v5.ux.core.communication.GlobalPreferencesManager;
import dji.v5.ux.core.util.UxSharedPreferencesUtil;

/**
 * 启动页: 只做 SDK 初始化, 然后直接进入"妙算3 控件"页。
 *
 * 旧流程为 Splash -> LaunchActivity(登录) -> TaskChooseActivity(首页) -> 妙算3,
 * 现在按要求去掉登录页和首页, 点击图标即进入妙算3 界面。
 *
 * 说明:
 *  1. 原来这些初始化在 TaskChooseActivity 里做, 跳过它以后必须在这里补上,
 *     否则 FPV 图传和 ProductType 查询都拿不到 SDK 状态。
 *  2. 等 SDK 注册回调之后再进妙算3: 妙算3 页面一进来就 connect MOP,
 *     而 MOP 的 native 实现要等 SDKManager.registerApp 成功后才加载,
 *     否则会报 "No implementation found ... native_ConnectPipeline"。
 *     注册失败/无网络时用 6 秒兜底, 保证页面仍能打开。
 *  3. 启动页延后 1.5 秒再 finish: 妙算3 是普通 AppCompatActivity,
 *     要等它 onCreate 把自身登记进 App 活动栈后, 启动页才能安全退出。
 */
public class SplashActivity extends BaseActivity {

    private final AtomicBoolean entered = new AtomicBoolean(false);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        initSdk();
        new Handler(Looper.getMainLooper()).postDelayed(this::enterM3, 6000);
    }

    private void initSdk() {
        UxSharedPreferencesUtil.initialize(this);
        GlobalPreferencesManager.initialize(new DefaultGlobalPreferences(this));
        AiriaDroneController.INSTANCE.startConnect(getApplicationContext(),
                new DroneConnectCallback() {
                    @Override
                    public void onProductConnected() {
                    }

                    @Override
                    public void onProductDisconnected() {
                    }

                    @Override
                    public void onRegisterError(String error) {
                        runOnUiThread(SplashActivity.this::enterM3);
                    }

                    @Override
                    public void onRegisterSucceed() {
                        runOnUiThread(SplashActivity.this::enterM3);
                    }
                });
    }

    private void enterM3() {
        if (!entered.compareAndSet(false, true)) {
            return;
        }
        startActivity(new Intent(SplashActivity.this, M3WidgetControlActivity.class));
        new Handler(Looper.getMainLooper()).postDelayed(this::finish, 1500);
    }
}
