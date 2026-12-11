package com.airia.drone.application;

import static com.airia.drone.ui.activity.DJIConnectionControlActivity.ACCESSORY_ATTACHED;

import com.fczw.aipatrol.autopilot.peiwang.wp.WpUtil;
import com.fczw.aipatrol.autopilot.peiwang.wp.data.WpInfo;
import com.fczw.aipatrol.data.PointSimpleData;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.system.ErrnoException;
import android.system.Os;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.multidex.MultiDex;

import com.airia.drone.BuildConfig;
import com.airia.drone.broadcast.OnDJIUSBAttachedReceiver;
import com.airia.drone.payload.core.PlManager;
import com.airia.drone.ui.directflight.data.flightmodel.FlightPathData;
import com.airia.drone.ui.directflight.data.flightmodel.SecondFlightModel;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.LoginUserDetailData;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.authchecklib.CheckClient;
import com.google.gson.Gson;
import com.tencent.bugly.Bugly;
import com.tencent.mars.xlog.Log;
import com.tencent.mars.xlog.Xlog;
import com.tencent.mmkv.MMKV;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import dji.v5.ux.thermaldata.CameraThermalData;
import dji.v5.ux.thermaldata.ThermalDataOperation;
import xcrash.ICrashCallback;
import xcrash.XCrash;

public class App extends Application {
    public static final String TAG = "Tinker.AppLike.AiPatrol";

    // 是否使用MOP协议
    public static final boolean PAYLOAD_PROTOCAL_MOP = true;

    public static final boolean isPdNoPopDemo = false;

    //    public final String pointFolderPath = "/sdcard/fczw/aipatrol/point/";
//    public final String recordPointFolderPath = "/sdcard/fczw/aipatrol/point/record/";
//    public final String recordPointPhotoPreviewFolderPath = "/sdcard/fczw/aipatrol/recordPointPhoto/";
//    public final String mediaFolderPath = "/sdcard/fczw/aipatrol/mediaFolder/";
//    public final String previewMediaFolderPath = "/sdcard/fczw/aipatrol/previewMediaFolder/";
//    public final String rectifyPhotoCachePath = "/sdcard/fczw/photoSave/";

    /**
     * 障碍物数据存储根目录
     *
     * @return "/sdcard/fczw/aipatrol/obstacle/"
     */
    public String getObstacleFolderPath() {
        return String.format("%ssdcard%sfczw%saipatrol%sobstacle%s", File.separator, File.separator,
                File.separator, File.separator, File.separator);
    }

    /**
     * 数据库读取根目录
     *
     * @return "/sdcard/fczw/aipatrol/db/"
     */
    public String getDbFolderPath() {
        return String.format("%ssdcard%sfczw%saipatrol%sdb%s", File.separator, File.separator,
                File.separator, File.separator, File.separator);
    }

    /**
     * 缓存航迹的读取根目录
     *
     * @return "/sdcard/fczw/aipatrol/point/"
     */
    public String getPointFolderPath() {
        return CheckClient.gpfp();
    }

    /**
     * 拼接航迹的读取根目录kmz
     *
     * @return "/sdcard/fczw/aipatrol/reeditPoint/"
     */
    public String getReeditPointFolderPath() {
        return Environment.getExternalStorageDirectory().getAbsolutePath() +"/fczw/aipatrol/Kmz/";
    }
    /**
     * 采集的输电航迹文件后默认存储根目录
     *
     * @return "/sdcard/fczw/aipatrol/point/record/输电/"
     */
    public String getSdRecordPointFolderPath() {
        return CheckClient.grpfp() + "输电/";
    }

    /**
     * 采集的配电航迹文件后默认存储根目录
     *
     * @return "/sdcard/fczw/aipatrol/point/record/配电/"
     */
    public String getPdRecordPointFolderPath() {
        return CheckClient.grpfp() + "配电/";
    }

    public String getSzRecordPointFolderPath() {
        return CheckClient.grpfp() + "树障/";
    }

    /**
     * 采点时记录拍照点的图传画面截图保存根目录
     *
     * @return "/sdcard/fczw/aipatrol/recordPointPhoto/"
     */
    public String getRecordPointPhotoPreviewFolderPath() {
        return CheckClient.grpppfp();
    }

    /**
     * 航点任务原图照片保存根目录
     *
     * @return "/sdcard/fczw/aipatrol/mediaFolder/"
     */
    public String getMediaFolderPath() {
        return CheckClient.gmfp();
    }

    /**
     * 航点任务预览帧照片保存根目录
     *
     * @return "/sdcard/fczw/aipatrol/previewMediaFolder/"
     */
    public String getPreviewMediaFolderPath() {
        return CheckClient.gpmfp();
    }

    /**
     * 识别调测时喂入算法的留存图像帧的保存目录
     *
     * @return "/sdcard/fczw/photoSave/"
     */
    public String getRectifyPhotoCachePath() {
        return CheckClient.grpcp();
    }


    private static App INSTANCE;

    private LoginUserDetailData loginUserDetailData;

    public List<TowerPointData> getChosenTowerPointData() {
        return chosenTowerPointData;
    }

    public void setChosenTowerPointData(List<TowerPointData> chosenTowerPointData) {
        this.chosenTowerPointData = chosenTowerPointData;
    }

    public LineTowerTaskData getLineTowerTaskData() {
        return chosenLineTowerTaskData;
    }

    public void setLineTowerTaskData(LineTowerTaskData chosenLineTowerTaskData) {
        this.chosenLineTowerTaskData = chosenLineTowerTaskData;
    }

    public List<ResponseResult.LinesBean> getCurrentLinesBeans() {
        return currentLinesBeans;
    }

    public void setCurrentLinesBeans(List<ResponseResult.LinesBean> currentLinesBeans) {
        this.currentLinesBeans = currentLinesBeans;
    }

    public List<SecondFlightModel> getCurrentFlightPointDatas() {
        return flightModelList;
    }

    public void initLocalFlightData() {
        AiriaThreadPoolManager.execute(() -> App.getInstance().setCurrentFlightPointDatas(FlightPathData.getInstance().getFlightDataList()));
    }

    public void setCurrentFlightPointDatas(List<SecondFlightModel> flightModelList) {
        this.flightModelList = flightModelList;
    }


    public void resetCache() {
        if (chosenTowerPointData != null) {
            chosenTowerPointData.clear();
        }
        loginUserDetailData = null;
        chosenTowerPointData = null;
        boundTaskInfo = null;
    }

    public boolean taskActivityAlive = false, mainActivityAlive = false;

    private List<TowerPointData> chosenTowerPointData = null;

    private LineTowerTaskData chosenLineTowerTaskData = null;

    private List<ResponseResult.LinesBean> currentLinesBeans = new ArrayList<>();

    private List<SecondFlightModel> flightModelList = new ArrayList<>();

    public TaskInfo getBoundTaskInfo() {
        return boundTaskInfo;
    }

//    public String boundTaskNo ;
//
//    public String getBoundTaskNo() {
//        return boundTaskNo;
//    }
//
//    public void setBoundTaskNo(String boundTaskNo) {
//        this.boundTaskNo = boundTaskNo;
//    }

    public void setBoundTaskInfo(TaskInfo boundTaskInfo) {
        this.boundTaskInfo = boundTaskInfo;
    }

    private TaskInfo boundTaskInfo;

    private Map<String, List<WpInfo>> wpNameMap = new HashMap<>();

    public Map<String, List<WpInfo>> getWpNameMap() {
        return wpNameMap;
    }

    public void loadWp() {
        wpNameMap.clear();

        long startTime = System.currentTimeMillis();
        String wpDirPath = App.getInstance().getPdRecordPointFolderPath();
        if (TextUtils.isEmpty(wpDirPath)) {
            return;
        }
        File wpRootDir = new File(wpDirPath);
        if (!wpRootDir.exists()) {
            return;
        }
        File[] wpDirs = wpRootDir.listFiles((dir, name) -> (dir.isDirectory() && name.toLowerCase().endsWith("线")));
        if (wpDirs == null || wpDirs.length == 0) {
            return;
        }
        // 按文件名升序排序
        Arrays.sort(wpDirs, Comparator.comparing(File::getName));

        for (File wpDir : wpDirs) {
            String dirName = wpDir.getName();
            // 获取当前文件夹中的所有文件
            File[] files = wpDir.listFiles(file -> 
                file.isFile() && 
                file.getName().endsWith(".json") && 
                file.getName().contains(dirName) &&
                !file.getName().matches(".*[\u4e00-\u9fa5]\\.(json)$")
            );
            
            if (files != null && files.length > 0) {
                List<WpInfo> wpFiles = new ArrayList<>();

                // 按文件名升序排序
                Arrays.sort(files, Comparator.comparing(File::getName));
                // 将排序后的文件添加到结果列表中
                for (File file : files) {
                    PointSimpleData targetPointData = WpUtil.loadTowerTopShootPointFromWpFile(file);
                    if (targetPointData != null) {
                        WpInfo wpInfo = new WpInfo();
                        wpInfo.setFileName(file.getName());
                        wpInfo.setFilePath(file.getAbsolutePath());
                        wpInfo.setPos(new double[] {targetPointData.getLat(), targetPointData.getLon(), targetPointData.getAlt()});
                        wpFiles.add(wpInfo);
                    }
                }

                if (wpFiles.size() > 0) {
                    wpNameMap.put(dirName, wpFiles);
                }
            }
        }
        Log.i(TAG, "load wp: %s, cost: %dms", wpNameMap.toString(), System.currentTimeMillis() - startTime);
    }

    public static App getInstance() {
        return INSTANCE;
    }

    public LoginUserDetailData getLoginUserDetailData() {
        return loginUserDetailData;
    }

    public void setLoginUserDetailData(LoginUserDetailData loginUserDetailData) {
        this.loginUserDetailData = loginUserDetailData;
    }

    /**
     * 巡检数据拼接的分隔字符串（替换原下划线“_”）
     */
    public static final String APPEND_STR = "@@@";


    public Application getApplication() {
        return this;
    }

    @SuppressLint("MissingPermission")
    public String getUniqueId() {
        final TelephonyManager tm = (TelephonyManager) getBaseContext().getSystemService(Context.TELEPHONY_SERVICE);
        final String tmDevice, tmSerial, androidId;
        tmDevice = "" + tm.getDeviceId();
        tmSerial = "" + tm.getSimSerialNumber();
        androidId = "" + android.provider.Settings.Secure.getString(getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
        UUID deviceUuid = new UUID(androidId.hashCode(), ((long) tmDevice.hashCode() << 32) | tmSerial.hashCode());
        String uniqueId = deviceUuid.toString();
        return uniqueId;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        System.out.println(" fczw-aipatrol-app onCreate ");
        BroadcastReceiver br = new OnDJIUSBAttachedReceiver();
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACCESSORY_ATTACHED);
        registerReceiver(br, filter);
        INSTANCE = this;
        try {
            Os.setenv("ADSP_LIBRARY_PATH",
                    this.getApplicationInfo().nativeLibraryDir +
                            ";/system/lib/rfsa/adsp;/system/vendor/lib/rfsa/adsp;/dsp", true
            );
        } catch (ErrnoException e) {
            e.printStackTrace();
        }

        String logPath = Environment.getExternalStorageDirectory().getPath() + "/fczw/aipatrol/xlog";
        String cachePtah = getCacheDir().getAbsolutePath() + "/xlogCache";
        Xlog xlog = new Xlog();
        Log.setLogImp(xlog);
        Xlog.open(true, BuildConfig.DEBUG ? Xlog.LEVEL_DEBUG : Xlog.LEVEL_INFO, Xlog.AppednerModeAsync, cachePtah, logPath,
                "fczw_aipatrol",
                "55fe0d366d00f1d7b468549f8cf93488838a2ecb18e44b1c0729e68618595331c7d3c74b04f29fbabb374d5f3d0d792e8fdd281916d5a772262ef7c155bae19c");
        Log.setConsoleLogOpen(BuildConfig.DEBUG);


        Log.i("APP", "fczw-aipatrol-app onCreate");

        ToastUtils.initContext(this);

        //load native lib for xlog end
        CheckClient.getInstance().setLogger(new CheckClient.Logger() {
            @Override
            public void i(String s) {
                Log.i("auth", s);
            }

            @Override
            public void e(String s) {
                Log.e("auth", s);
            }
        });
        Bugly.init(getApplicationContext(), "9b3ac4abf1", false);
//        initCrash();


//        TencentMatrixUtil.init(this);
        MMKV.initialize(this);
        SharedPreferencesUtil.migrate(this);

        String content = SharedPreferencesUtil.getSpThermaldata(this);
        if (!TextUtils.isEmpty(content)) {
            ThermalDataOperation.cameraThermalData = new Gson().fromJson(content, CameraThermalData.class);
        }
        initXCrash(getApplicationContext());
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        // you must install multiDex whatever tinker is installed!
        MultiDex.install(base);
        com.cySdkyc.clx.Helper.install(this);
        //Beta.installTinker(this);
    }

    @TargetApi(Build.VERSION_CODES.ICE_CREAM_SANDWICH)
    public void registerActivityLifecycleCallback(Application.ActivityLifecycleCallbacks callbacks) {
        registerActivityLifecycleCallbacks(callbacks);
    }

    private List<Activity> activityList = new ArrayList<>();
    private WeakReference<Activity> mCurrentActivityWeakRef;

    public void setCrtActivity(@NonNull Activity activity) {
        mCurrentActivityWeakRef = new WeakReference<>(activity);
    }

    public @Nullable Activity getCrtActivity() {
        if (mCurrentActivityWeakRef != null) {
            return mCurrentActivityWeakRef.get();
        }
        return null;
    }

    public void addActivity(Activity activity) {
        activityList.add(activity);
    }

    public void removeActivity(Activity activity) {
        activityList.remove(activity);
        if (activityList != null && activityList.isEmpty()) {
            System.exit(0);
        }
    }

    public void stopAllActivity() {
        try {
            for (int i = 0; i < activityList.size(); i++) {
                if (!activityList.get(i).isDestroyed() && !activityList.get(i).isFinishing()) {
                    activityList.get(i).finish();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        activityList.clear();
    }

    private void initXCrash(Context context) {
        String versionName = "";
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo packageInfo = pm.getPackageInfo(context.getPackageName(), 0);
            versionName = packageInfo.versionName;
        } catch (Exception e) {

        }
        XCrash.InitParameters initParameters = new XCrash.InitParameters();
        initParameters.setLogDir(Environment.getExternalStorageDirectory().getPath() + "/fczw/aipatrol/xlog");
        initParameters.setAppVersion(versionName);
        
        ICrashCallback nativeCrashCallback = new ICrashCallback() {
            @Override
            public void onCrash(String logPath, String emergency) throws Exception {
                Log.e("XCRASH", " native logPath: " + logPath + " emergency=" + emergency);
                renameCrashLog(logPath, "native");
            }
        };
        initParameters.setNativeCallback(nativeCrashCallback);

        ICrashCallback javaCrashCallback = new ICrashCallback() {
            @Override
            public void onCrash(String logPath, String emergency) throws Exception {
                Log.e("XCRASH", " java logPath: " + logPath + " emergency=" + emergency);
                renameCrashLog(logPath, "java");
            }
        };
        initParameters.setJavaCallback(javaCrashCallback);
        
        XCrash.init(context, initParameters);
    }

    private void renameCrashLog(String logPath, String type) {
        try {
            if (logPath != null) {
                File file = new File(logPath);
                if (file.exists()) {
                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.getDefault());
                    String timeStr = sdf.format(new java.util.Date());
                    String newName = "fczw_aipatrol_" + timeStr + "." + type + ".xcrash";
                    File newFile = new File(file.getParentFile(), newName);
                    file.renameTo(newFile);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

}
