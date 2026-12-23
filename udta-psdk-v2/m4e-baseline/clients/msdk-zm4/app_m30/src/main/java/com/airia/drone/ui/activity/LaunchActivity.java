package com.airia.drone.ui.activity;


import com.airia.drone.payload.gl.PointCloudPreviewActivity1;
import com.airia.drone.openGL.PointCloudPlayActivity;
import com.airia.drone.payload.jni.PCDParser;
import com.airia.drone.payload.jni.PointXYZRGB;
import com.airia.drone.payload.jni.PCDCompressor;
import com.airia.drone.payload.util.PlUtil;
import com.airia.drone.payload.core.PlReader;
import android.view.ViewGroup;

import java.io.FileFilter;
import java.util.ArrayList;
import java.util.List;
import com.airia.drone.payload.jni.ZtGeographyCoordinateTransform;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.app.AlertDialog;
import android.content.DialogInterface;

import androidx.annotation.NonNull;

import com.airia.drone.BuildConfig;
import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.openGL.PointCloudPreviewActivity;
import com.airia.drone.payload.page.LidarSettingActivity;
import com.airia.drone.payload.page.manage.PointRecordActivity;
import com.airia.drone.payload.view.PlShootPointItemObsWidget;
import com.airia.drone.payload.view.PlShootPointWidget;
import com.airia.drone.payload.view.data.PlShootPointInfo;
import com.airia.drone.ui.dialog.CustomOperationDialog;
import com.airia.drone.ui.dialog.DataDialogUtil;
import com.airia.drone.ui.view.ChooseSceneView;
import com.airia.drone.update.UpdateDialog;
import com.amap.api.maps.MapsInitializer;
import com.bumptech.glide.Glide;
import com.fczw.aipatrol.data.LoginUserDetailData;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.data.ResponseTResult;
import com.fczw.aipatrol.data.ScenesData;
import com.fczw.aipatrol.data.VerifyCodeInfo;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.http.UpgradeApiUtil;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.AntiHijackingUtil;
import com.fczw.aipatrol.util.ClickHelper;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LocationUtils;
import com.fczw.aipatrol.util.NetworkUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tbruyelle.rxpermissions2.RxPermissions;
import com.tencent.mars.xlog.Log;

import org.bouncycastle.util.encoders.Base64;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import rx.Observable;
import rx.Subscriber;
import rx.schedulers.Schedulers;


public class LaunchActivity extends BaseActivity {
    private EditText login_userName;
    private EditText login_passWord;
    private EditText et_login_code;
    private ImageView iv_login_code;
    private RelativeLayout rl_login_verify_code;

    private static boolean isAppLogin = false;
    private ChooseSceneView chooseSceneView;
    List<ResponseResult.ScenesBean> scenesBeanList = new ArrayList<>();
    String[] scenes = new String[]{};

    public static boolean isAppStarted() {
        return isAppLogin;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!this.isTaskRoot()) {
            Log.e(TAG, "-life- not root ,finish launcher");
            finish();
            return;
        }

        //getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_launch);
        login_userName = findViewById(R.id.et_login_userName);
        login_passWord = findViewById(R.id.et_login_passWord);
        iv_login_code = findViewById(R.id.iv_login_code);
        et_login_code = findViewById(R.id.et_login_code);
        rl_login_verify_code = findViewById(R.id.rl_login_verify_code);
        TextView tv_app_version = findViewById(R.id.tv_app_version);
        ImageView image_show = findViewById(R.id.image_show);
        image_show.setOnClickListener(view -> {
            if (ClickHelper.isFastClick(view.getId())) {
                return;
            }
            image_show.setSelected(!image_show.isSelected());
            if (image_show.isSelected()) {
                login_passWord.setTransformationMethod(HideReturnsTransformationMethod.getInstance());
            } else {
                login_passWord.setTransformationMethod(PasswordTransformationMethod.getInstance());
            }
            if (!TextUtils.isEmpty(login_passWord.getText())) {
                login_passWord.setSelection(login_passWord.getText().length());
            }
        });
        String appVersion = getVersion();
        tv_app_version.setText(appVersion);
        Log.i(TAG, "当前智鸳版本为" + appVersion);
        isAppLogin = false;
        scenes = getResources().getStringArray(R.array.scenes_list);
        if (!scenesBeanList.isEmpty()) {
            scenes = new String[scenesBeanList.size()];
            for (int i = 0; i < scenesBeanList.size(); i++) {
                scenes[i] = scenesBeanList.get(i).getName();
            }
        } else {
            for (int i = 0; i < scenes.length; i++) {
                ResponseResult.ScenesBean scenesBean = new ResponseResult.ScenesBean();
                scenesBean.setId(i + 1);
                scenesBean.setName(scenes[i]);
                scenesBeanList.add(scenesBean);
            }
        }
        getScenesList(this);
        chooseSceneView = findViewById(R.id.rv_select_scene);
        chooseSceneView.setData(scenesBeanList);
        setDefaultScene();

        checkPermissions();
        MapsInitializer.updatePrivacyShow(this, true, true);
        forceStopDjiApp();

        findViewById(R.id.tv_login_pc_convert).setOnClickListener(view -> {
            File rawFile = new File("/storage/emulated/0/pc");
            if (rawFile.isDirectory()) {
                    File[] fileArray = rawFile.listFiles(new FileFilter() {
                        @Override
                        public boolean accept(File file) {
                            return (file.isDirectory() || file.getName().endsWith(".pcd"));
                        }
                    });
                    if (fileArray != null && fileArray.length > 0) {
                        String[] fileNameArray = new String[fileArray.length];
                        for (int i = 0; i < fileArray.length; i++) {
                            fileNameArray[i] = fileArray[i].getName();
                        }
                        new AlertDialog.Builder(LaunchActivity.this)
                                    .setTitle("选择pcd点云文件")
                                    .setItems(fileNameArray, (dialog, which) -> {
                                        dialog.dismiss();
                                        File targetFile = fileArray[which];
                                        
                                        AiriaThreadPoolManager.execute(() -> {
                                                        if (targetFile.isFile()) {
                                                            cvtPcd2Txt(targetFile);
                                                        } else {
                                                            File[] targetFileArray = targetFile.listFiles();
                                                            for (File file : targetFileArray) {
                                                                if (file.isFile() && file.getName().endsWith(".pcd")) {
                                                                    cvtPcd2Txt(file);
                                                                }
                                                            }
                                                        }
                                                        
                                        });
                                    }).create().show();
                    } else {
                        ToastUtils.setResultToToast("当前目录下没有pcd点云文件");
                    }
            } else {
                ToastUtils.setResultToToast("当前目录下没有txt点云文件");
            }
        });

        findViewById(R.id.tv_login_pc_test).setOnClickListener(view -> {
            File rawFile = new File("/storage/emulated/0/pc");
                if (rawFile.isDirectory()) {
                    File[] fileArray = rawFile.listFiles(new FileFilter() {
                        @Override
                        public boolean accept(File file) {
                            return (file.isFile() && (file.getName().endsWith(".txt") || file.getName().endsWith(".mcp")));
                        }
                    });
                    if (fileArray != null && fileArray.length > 0) {
                        String[] fileNameArray = new String[fileArray.length];
                        for (int i = 0; i < fileArray.length; i++) {
                            fileNameArray[i] = fileArray[i].getName();
                        }
                        new AlertDialog.Builder(LaunchActivity.this)
                                    .setTitle(String.format("选择txt/%s点云文件", PlReader.PCD_COMPRESSED_FORMAT))
                                    .setItems(fileNameArray, (dialog, which) -> {
                                        dialog.dismiss();
                                        File targetFile = fileArray[which];
                                        com.airia.drone.openGL.PointCloudPlayActivity.start(LaunchActivity.this, targetFile.getAbsolutePath(), false);
                                    }).create().show();
                    } else {
                        ToastUtils.setResultToToast(String.format("当前目录下没有txt/%s点云文件", PlReader.PCD_COMPRESSED_FORMAT));
                    }
                } else {
                    ToastUtils.setResultToToast("当前目录不存在");
                }
        });

        if (SharedPreferencesUtil.getIgnorePlResp()) {
            ToastUtils.setResultToToast("录包功能（测试用）已开启，如非所需，请关闭");
        }

        //testPCDCompress();
       PlShootPointItemObsWidget itemView = new PlShootPointItemObsWidget(LaunchActivity.this);
        itemView.setData(new PlShootPointInfo());

        /* int direction = PlShootPointItemObsWidget.DIRECTION_UP;
        int viewWidth = 1920;
        int viewHeight = 1200;

        ((ViewGroup) findViewById(R.id.test_container)).addView(itemView, itemView.getLayoutParam(viewWidth, viewHeight, direction)); */

        //检查版本更新
        UpgradeApiUtil.versionCheck(this, message -> {
            UpdateDialog updateDialog = new UpdateDialog(this, this, message);
            updateDialog.show();
        });
    }

    private void testPCDCompress() {
        PCDCompressor pcdCompressor = new PCDCompressor();
        List<PointXYZRGB> points = new ArrayList<>();
        points.add(new PointXYZRGB(15.2905635834F, 13.6955957413F, 2.9959571362F, (char)121, (char)131, (char)143));
        points.add(new PointXYZRGB(15.2030458450F, 13.7859754562F, 2.9795303345F, (char)185, (char)200, (char)220));
        points.add(new PointXYZRGB(15.0613842010F, 12.8196735382F, 2.8272852898F, (char)192, (char)203, (char)222));
        points.add(new PointXYZRGB(15.1698865891F, 13.0721111298F, 2.8460121155F, (char)187, (char)198, (char)217));
        points.add(new PointXYZRGB(15.2857437134F, 13.5000505447F, 2.8656594753F, (char)184, (char)198, (char)218));

        byte[] compressed = pcdCompressor.compress(points);
        Log.i(TAG, "test pcd compress, compressed: %s", PlUtil.bytesToHexStringNoReverse(compressed));

        List<PointXYZRGB> decompressed = pcdCompressor.decompress(compressed);
        for (PointXYZRGB point : decompressed) {
            Log.i(TAG, "test pcd decompress, point: %s", point.toString());
        }
    }

    private void cvtPcd2Txt(File rawFile) {
        File dir = rawFile.getParentFile();
        String fileName = rawFile.getName();
        Log.i(TAG, "cvt pcd 2 txt, start: %s", fileName);
        PCDParser parser = new PCDParser();
        List<PointXYZRGB> points = new ArrayList<>();
        boolean success = parser.loadFromFile(rawFile.getAbsolutePath(), points);
        if (success) {
            File targetFile = new File(dir, fileName.replace(".pcd", ".txt"));
            BufferedWriter writer = null;
            try {
                writer = new BufferedWriter(new FileWriter(targetFile));
                for (PointXYZRGB point : points) {
                    float x = point.x;
                    float y = point.y;
                    float z = point.z;
                    int r = point.r;
                    int g = point.g;
                    int b = point.b;

                    String line = String.format(Locale.US, "%.10f %.10f %.10f %d %d %d%n",
                            x, y, z,
                            r, g, b
                    );
                    writer.write(line);
                }
                Log.i(TAG, "cvt pcd 2 txt, end");
            } catch (IOException e) {
                Log.e(TAG, "cvt pcd 2 txt, error", e);
            } finally {
                if (writer != null) {
                    try {
                        writer.close();
                    } catch (IOException e) {}
                }
            }
        } else {
            // Handle error
        }
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        refreshCode();
    }

    private void setDefaultScene() {
        for (ResponseResult.ScenesBean scene : scenesBeanList) {
            if (scene.getName().contains("配")) {
                chooseSceneView.setSelectedData(scene);
                break;
            }
        }
    }

    public String getVersion() {
        try {
            PackageManager manager = this.getPackageManager();
            PackageInfo info = manager.getPackageInfo(this.getPackageName(), 0);
            String version = info.versionName;
            return "V" + version;
        } catch (Exception e) {
            e.printStackTrace();
            return "未知";
        }
    }

    private void refreshSceneSpinner() {
        chooseSceneView.setData(scenesBeanList);
        setDefaultScene();
        checkLogin();
    }

    @SuppressLint("CheckResult")
    private void checkPermissions() {
        RxPermissions rxPermissions = new RxPermissions(this);
        rxPermissions.request(
                        Manifest.permission.INTERNET,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_WIFI_STATE,
                        Manifest.permission.ACCESS_NETWORK_STATE,
                        Manifest.permission.CHANGE_WIFI_STATE,
                        Manifest.permission.READ_PHONE_STATE,
                        Manifest.permission.KILL_BACKGROUND_PROCESSES,
                        Manifest.permission.RECORD_AUDIO)
                .subscribe(aBoolean -> {
                    if (aBoolean) {
                        //数据库存储外部路径需要等权限授权成功后再进行初始化创建数据库
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    DbRecordUtil.init(getApplication());
                                    FileUtil.createDir(App.getInstance().getRecordPointPhotoPreviewFolderPath());
                                    FileUtil.createDir(App.getInstance().getPreviewMediaFolderPath());
                                    FileUtil.createDir(App.getInstance().getPointFolderPath());
                                    FileUtil.createDir(App.getInstance().getSdRecordPointFolderPath());
                                    FileUtil.createDir(App.getInstance().getPdRecordPointFolderPath());
                                } catch (Exception e) {
                                    Log.printErrStackTrace("DbRecordUtil", e, "数据库初始化失败");
                                    DbRecordUtil.clearDb2ReInit(getApplication());
                                }
                            }
                        });
                        App.getInstance().loadWp();
                        LocationUtils.init(App.getInstance().getApplication().getApplicationContext());
                        MapsInitializer.updatePrivacyAgree(LaunchActivity.this, true);
                        checkLogin();
                        refreshCode();
                        showFirstOpenAppTip();
                    } else {
                        ToastUtils.setResultToToast(getString(R.string.permission_need));
                    }
                });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        for (int permission : grantResults) {
            if (permission == PackageManager.PERMISSION_DENIED) {
                Toast.makeText(this, "申请权限失败", Toast.LENGTH_LONG).show();
                break;
            }
        }
    }

    private void showFirstOpenAppTip() {
        if (!SharedPreferencesUtil.getFirstOpenApp()) {
            return;
        }
        new AlertDialog.Builder(LaunchActivity.this)
            .setTitle("首次使用提示")
            .setMessage("请确认盒子类型是否正确？")
            .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    SharedPreferencesUtil.setFirstOpenApp(false);
                    startActivity(new Intent(LaunchActivity.this, SettingActivity.class));
                }
            })
            .show();
    }

    private void checkLogin() {
        LoginUserDetailData loginUserResponseData = SharedPreferencesUtil.getSpUser(this);
        if (BuildConfig.DEBUG) {
            Log.i(TAG, "DEBUG模式，自动跳过后端登录");
            bypassLogin();
            return;
        }
        if (loginUserResponseData != null) {
            ResponseResult.ScenesBean scenesBean = null;
            for (int i = 0; i < scenesBeanList.size(); i++) {
                if (loginUserResponseData.sceneId == scenesBeanList.get(i).getId()) {
                    scenesBean = scenesBeanList.get(i);
                }
            }
            gotoLogin(loginUserResponseData.account, loginUserResponseData.getP() != null ? UserApiUtil.encryptAndDecrypt(loginUserResponseData.getP()) : null, scenesBean);
        } else {
            gotoLogin(null, null, null);
        }
    }

    private void bypassLogin() {
        int sceneId = 1;
        String sceneName = "默认场景";
        if (!scenesBeanList.isEmpty()) {
            sceneId = scenesBeanList.get(0).getId();
            sceneName = scenesBeanList.get(0).getName();
        }
        App.getInstance().setLoginUserDetailData(new LoginUserDetailData(
                "debug", "debug", "debug",
                "调试模式(离线)",
                System.currentTimeMillis() + 24 * 3_600L * 1_000L,
                "debug", sceneId, sceneName));
        SharedPreferencesUtil.setSpUser(
                App.getInstance().getApplication().getApplicationContext(),
                App.getInstance().getLoginUserDetailData());
        isAppLogin = true;
        afterLoginSucceed();
    }

    private void gotoLogin(String account, String s, ResponseResult.ScenesBean scenesBean) {
        login_userName.setText(account);
        Boolean defaultLogin = SharedPreferencesUtil.getSpDefaultUserLogin(this);
        if (defaultLogin != null && defaultLogin) {
            login_passWord.setText(s);
            if (scenesBean != null) {
                chooseSceneView.setSelectedData(scenesBean);
            }
        }
        TextView tv_password_forget = findViewById(R.id.tv_password_forget);
        tv_password_forget.setOnClickListener(v -> {
            ToastUtils.setResultToToast("功能开发中，敬请期待");
        });

        CheckBox cb_default_login = findViewById(R.id.cb_default_login);
        cb_default_login.setChecked(defaultLogin != null ? defaultLogin : false);
        cb_default_login.setOnCheckedChangeListener((buttonView, isChecked) -> {
            SharedPreferencesUtil.setSpDefaultUserLogin(this, isChecked);
        });

        TextView tv_change_setting = findViewById(R.id.tv_change_setting);
        tv_change_setting.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(LaunchActivity.this, SettingActivity.class));
            }
        });
        Button login_btn = findViewById(R.id.btn_login);
        login_btn.setOnClickListener(v -> {
            /*
            UserApiUtil.setAuth("YYolqorUT+9QJPwgR+PQ/hiZ5Byt0ME/UmX7CAca8Ye2Bl+X7T0zlSwXL2Sa01N6XRR9F/bh4fF9NPrWQlhhODOluQPAh6GfoH9wprFB0To=");
            App.getInstance().setLoginUserDetailData(new LoginUserDetailData(
                    "dmlapp", UserApiUtil.encryptAndDecrypt("!Qaz2wsx"),"dmlapp",
                    "国网安徽省电力公司淮南供电公司",
                    System.currentTimeMillis() + 1 * 24 * 3_600L * 1_000L,
                    "YYolqorUT+9QJPwgR+PQ/huvJt0TimRFBqFUFDTo5F9pieDBBL7NvnaeiiEIVH8Ars6AfbARe1YJqe4FomhCt/EFGmE7aRqrDmI1m7+ri48=", 3, "基建"));
            SharedPreferencesUtil.setSpUser(
                    App.getInstance().getApplication().getApplicationContext(),
                    App.getInstance().getLoginUserDetailData());
            isAppLogin = true;
            afterLoginSucceed();
            */

            loginInternal();
        });
        if (BuildConfig.DEBUG) {
            login_btn.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    int sceneId = chooseSceneView.getSelectedData().getId();
                    String sceneName = chooseSceneView.getSelectedData().getName();
                    App.getInstance().setLoginUserDetailData(new LoginUserDetailData(
                            "111", "111", "111",
                            "111",
                            System.currentTimeMillis() + 1 * 24 * 3_600L * 1_000L,
                            "111", sceneId, sceneName));
                    SharedPreferencesUtil.setSpUser(
                            App.getInstance().getApplication().getApplicationContext(),
                            App.getInstance().getLoginUserDetailData());
                    isAppLogin = true;
                    afterLoginSucceed();

                    return true;
                }
            });
        }
        iv_login_code.setOnClickListener(v -> {
            long crtTime = System.currentTimeMillis();
            if (crtTime - lstAchieveCodeTime < 1000) {
                ToastUtils.setResultToToast("点击太快，请稍后再试");
                return;
            }
            lstAchieveCodeTime = crtTime;

            refreshCode();
        });

    }

    private long lstAchieveCodeTime = -1;
    private String crtVerifyCodeUuid;

    /**
     * 刷新时机：
     * 1. 首次进入且拥有权限；
     * 2. 从其他界面返回；
     * 3. 点击登录：还没有成功获取验证码 && 还没填写验证码
     * 4. 点击登录：接口error返回
     */
    private void refreshCode() {
        if (!SharedPreferencesUtil.getSpEnableVerifyCode(LaunchActivity.this)) {
            rl_login_verify_code.setVisibility(View.GONE);
            login_passWord.setImeOptions(EditorInfo.IME_ACTION_DONE);
            return;
        }
        login_passWord.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        rl_login_verify_code.setVisibility(View.VISIBLE);
        et_login_code.setText("");
        iv_login_code.setClickable(false);
        UserApiUtil.getLoginVerifyCode()
                .subscribeOn(Schedulers.immediate())
                .observeOn(Schedulers.io())
                .subscribe(new Subscriber<ResponseTResult<VerifyCodeInfo>>() {
                    @Override
                    public void onCompleted() {
                        runOnUiThread(() -> {
                            iv_login_code.setClickable(true);
                        });
                        unsubscribe();
                    }

                    @Override
                    public void onError(Throwable e) {
                        runOnUiThread(() -> {
                            crtVerifyCodeUuid = null;
                            iv_login_code.setImageResource(R.mipmap.img_fail);
                            if (e.getMessage().contains("UnknownHostException")) {
                                if (!NetworkUtil.isNetworkAvailable(getApplicationContext())) {
                                    ToastUtils.setResultToToast("网络未连接，请检查网络");
                                } else {
                                    ToastUtils.setResultToToast("DNS解析错误，请检查服务器地址是否正确");
                                }
                            } else {
                                ToastUtils.setResultToToast(e.getLocalizedMessage());
                            }
                        });
                        unsubscribe();
                    }

                    @Override
                    public void onNext(ResponseTResult<VerifyCodeInfo> resp) {
                        unsubscribe();
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        runOnUiThread(() -> {
                            VerifyCodeInfo info = resp.getData();
                            crtVerifyCodeUuid = info.getChptcha_id();
                            String imgBase64 = info.getImg_base64();
                            int index = imgBase64.indexOf(",");
                            if (index != -1) {
                                byte[] imgData = Base64.decode(imgBase64.substring(index + 1));
                                Glide.with(LaunchActivity.this)
                                        .load(imgData)
                                        .placeholder(R.mipmap.img_fail)
                                        .into(iv_login_code);
                            } else {
                                ToastUtils.setResultToToast("验证码图片异常");
                            }
                        });
                    }
                });
    }

    private void loginInternal() {
        if (login_userName.getText().toString().isEmpty() || login_passWord.getText().toString().isEmpty()) {
            ToastUtils.setResultToToast(getString(R.string.user_password_empty));
            return;
        }
        if (SharedPreferencesUtil.getSpEnableVerifyCode(LaunchActivity.this) &&
                et_login_code.getText().toString().isEmpty()) {
            if (crtVerifyCodeUuid == null) {
                refreshCode();
            }
            ToastUtils.setResultToToast("验证码不能为空");
            return;
        }
        if (!NetworkUtil.isNetworkAvailable(getApplicationContext())) {
            ToastUtils.setResultToToast("网络未连接，请检查网络");
            return;
        }
        doLogin(login_userName.getText().toString().trim(), login_passWord.getText().toString().trim());
    }

    private void afterLoginSucceed() {
        startActivity(new Intent(LaunchActivity.this, TaskChooseActivity.class));
        finish();
    }

    private void doLogin(String user, String password) {
        LoginUserDetailData loginUserResponseData = SharedPreferencesUtil.getSpUser(this);
        if (loginUserResponseData != null && !user.equals(loginUserResponseData.account)) {
            UserApiUtil.doLogout(null);
        }
        if (scenesBeanList.isEmpty()) {
            Log.i(TAG, "scenesBeanList empty");
            ToastUtils.setResultToToast("场景列表为空");
            return;
        }
        int sceneId = chooseSceneView.getSelectedData().getId();
        String sceneName = chooseSceneView.getSelectedData().getName();
        if (sceneName == null) {
            Log.i(TAG, "未选择场景");
            ToastUtils.setResultToToast("未选择场景");
            return;
        }
        DataDialogUtil.showDataDialog(this, "登录中...");
        String codeInput = et_login_code.getText().toString();
        boolean verifyCodeEnable = SharedPreferencesUtil.getSpEnableVerifyCode(LaunchActivity.this);
        Observable<ResponseResult> loginObservable = UserApiUtil.doLogin(user, password, sceneId, sceneName,
                verifyCodeEnable ? crtVerifyCodeUuid : null, verifyCodeEnable ? codeInput : null);
        if (loginObservable != null) {
            loginObservable
                    .subscribeOn(Schedulers.immediate())
                    .observeOn(Schedulers.io())
                    .subscribe(new Subscriber<ResponseResult>() {
                        @Override
                        public void onCompleted() {
                            unsubscribe();
                            runOnUiThread(DataDialogUtil::dismissDataDialog);
                        }

                        @Override
                        public void onError(Throwable e) {
                            runOnUiThread(() -> {
                                if (e.getLocalizedMessage().contains("操作失败")) {
                                    refreshCode();
                                }
                                DataDialogUtil.dismissDataDialog();
                                if (e.getLocalizedMessage().startsWith("操作失败,72000")) {
                                    String auth = e.getLocalizedMessage().replace("操作失败,72000", "");
                                    showConfirmDialog(auth);
                                } else {
                                    ToastUtils.setResultToToast(e.getMessage());
                                }
                            });
                            unsubscribe();
                        }

                        @Override
                        public void onNext(ResponseResult responseResult) {
                            runOnUiThread(DataDialogUtil::dismissDataDialog);
                            unsubscribe();
                            isAppLogin = true;
                            afterLoginSucceed();
                        }
                    });
        }
    }

    CustomOperationDialog confirmLoginDialog;

    private void showConfirmDialog(String auth) {
        if (confirmLoginDialog == null) {
            confirmLoginDialog = new CustomOperationDialog(this, (int) getResources().getDimension(R.dimen.uxsdk_500_dp), (int) getResources().getDimension(R.dimen.uxsdk_300_dp), "确定强制登录", "该账号已在另一台设备登录，确定强制登录？", "确认", "取消", "", new CustomOperationDialog.onDialogButtonClickCallback() {
                @Override
                public void onPositiveClick() {
                    UserApiUtil.doLogout(auth)
                            .subscribeOn(Schedulers.immediate())
                            .observeOn(Schedulers.io())
                            .subscribe(new Subscriber<String>() {
                                @Override
                                public void onCompleted() {
                                    unsubscribe();
                                }

                                @Override
                                public void onError(Throwable e) {
                                    unsubscribe();
                                    isLogout = true;
                                    ToastUtils.setResultToToast(e.getMessage());
                                    Log.i(TAG, "注销失败，退出登录");
                                }

                                @Override
                                public void onNext(String s) {
                                    unsubscribe();
                                    isLogout = true;
                                    Log.i(TAG, "注销成功，退出登录");
                                    SharedPreferencesUtil.setSpUser(LaunchActivity.this, null);
                                    App.getInstance().setLoginUserDetailData(null);
                                    SharedPreferencesUtil.setObject(LaunchActivity.this, "cache_taskData", null);
                                    runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            loginInternal();
                                        }
                                    });
                                }
                            });
                }

                @Override
                public void onNeutralClick() {

                }

                @Override
                public void onNegativeClick() {

                }
            });
        }
        if (confirmLoginDialog.isShowing()) {
            confirmLoginDialog.dismiss();
        }
        confirmLoginDialog.show();
    }

    private AtomicBoolean isFetchingScenes = new AtomicBoolean(false);

    public void getScenesList(Context context) {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                if (isFetchingScenes.compareAndSet(false, true)) {
                    UserApiUtil.getScenes(ResponseResult.ScenesBean.class)
                            .subscribeOn(Schedulers.immediate())
                            .observeOn(Schedulers.io())
                            .subscribe(new Subscriber<ResponseResult<ResponseResult.ScenesBean>>() {
                                @Override
                                public void onCompleted() {
                                    unsubscribe();
                                }

                                @Override
                                public void onError(Throwable e) {
                                    Log.printErrStackTrace("API", e, "场景列表失败");
                                    unsubscribe();
                                }

                                @Override
                                public void onNext(ResponseResult<ResponseResult.ScenesBean> responseResult) {
                                    unsubscribe();
                                    if (responseResult == null || responseResult.getData() == null) {
                                        Log.e(TAG, "获取到的场景列表为空");
                                        return;
                                    }
                                    try {
                                        scenesBeanList = responseResult.getData().getList();
                                        Log.i(TAG, "scenesBeanList :" + GsonUtil.getJsonString(scenesBeanList));
                                        ScenesData scenesData = new ScenesData();
                                        scenesData.setScenesBeanList(scenesBeanList);
                                        SharedPreferencesUtil.setSpScenes(context, scenesData);
                                        runOnUiThread(new Runnable() {
                                            @Override
                                            public void run() {
                                                refreshSceneSpinner();
                                                isFetchingScenes.set(false);
                                            }
                                        });
                                    } catch (Exception e) {
                                        e.printStackTrace();
                                        Log.printErrStackTrace("API", e, "场景列表获取失败");
                                    }
                                }
                            });
                }
            }
        });
    }

    public void forceStopDjiApp() {
        ActivityManager activityManager = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        try {
            //pilot2
            activityManager.killBackgroundProcesses("com.dji.industry.pilot");
            //v5 sample
            activityManager.killBackgroundProcesses("dji.sampleV5.aircraft");
            //Maicro飞机
            activityManager.killBackgroundProcesses("com.jzi.aviator");
        } catch (Exception exception) {
            exception.printStackTrace();
        }

    }

    @Override
    protected void onStop() {
        super.onStop();
        new Thread(() -> {
            // 白名单
            boolean safe = AntiHijackingUtil.checkActivity(getApplicationContext());
            // 系统桌面
            boolean isHome = AntiHijackingUtil.isHome(getApplicationContext());
            // 锁屏操作
            boolean isReflectScreen = AntiHijackingUtil.isReflectScreen(getApplicationContext());
            // 判断程序是否当前显示
            Log.i(TAG, "app安全情况 " + safe + "   " + isHome + "  " + isReflectScreen);
            if (!safe && !isHome && !isReflectScreen) {
                Looper.prepare();
                Toast.makeText(getApplicationContext(), "注意防范app被劫持", Toast.LENGTH_LONG).show();
                Looper.loop();
            }
        }).start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (confirmLoginDialog != null) {
            if (confirmLoginDialog.isShowing()) {
                confirmLoginDialog.dismiss();
            }
            confirmLoginDialog = null;
        }
    }
}