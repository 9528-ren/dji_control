package com.airia.drone.ui.activity;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentTransaction;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.airia.drone.BuildConfig;
import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.callback.DroneConnectCallback;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.core.AiriaMediaManager;
import com.airia.drone.core.FlyZoneController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.map.MaicroAMapWidget;
import com.airia.drone.payload.core.PlHeartbeatController;
import com.airia.drone.payload.core.PlManager;
import com.airia.drone.payload.core.PlObsDataManager;
import com.airia.drone.payload.data.PlRespDeviceInfo;
import com.airia.drone.payload.page.LidarSettingActivity;
import com.airia.drone.payload.page.manage.PointRecordActivity;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.airia.drone.ui.adapter.TaskInfoListAdapter;
import com.airia.drone.ui.adapter.TaskTowerDataDetailListAdapter;
import com.airia.drone.ui.adapter.TowerChoseAdapter;
import com.airia.drone.ui.aitask.dialog.CreateAITaskDialog;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.DataDialogUtil;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.airia.drone.ui.flightpath.fragment.PointFileManageNewFragment;
import com.airia.drone.ui.fragment.BaseFragment;
import com.airia.drone.ui.fragment.photo.TaskPhotoManageFragment;
import com.airia.drone.ui.jingxihua.view.ProgressButton;
import com.airia.drone.ui.recordpoint.dialog.CreateCollectTaskDialog;
import com.airia.drone.ui.view.CircleProgressView;
import com.airia.drone.update.ToolUtil;
import com.airia.drone.update.data.UpdateDataResp;
import com.amap.api.maps.CameraUpdateFactory;
import com.amap.api.maps.model.CameraPosition;
import com.amap.api.maps.model.LatLng;
import com.amap.api.maps.offlinemap.OfflineMapActivity;
import com.amap.api.navi.AmapNaviPage;
import com.amap.api.services.weather.LocalWeatherForecastResult;
import com.amap.api.services.weather.LocalWeatherLiveResult;
import com.amap.api.services.weather.WeatherSearch;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianTaskManager;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunTaskManager;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.LoginUserDetailData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.data.TaskListCacheData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.TowerProgressData;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.db.TaskFinishRecord;
import com.fczw.aipatrol.http.UpgradeApiUtil;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LocationUtils;
import com.fczw.aipatrol.util.NetworkUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.StorageUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.TowerFileParser;
import com.fczw.aipatrol.util.WeatherAndGeocodeSearcher;
import com.tencent.mars.xlog.Log;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import dji.v5.common.utils.GeoidManager;
import dji.v5.manager.account.LoginState;
import dji.v5.manager.account.UserAccountManager;
import dji.v5.ux.core.communication.DefaultGlobalPreferences;
import dji.v5.ux.core.communication.GlobalPreferencesManager;
import dji.v5.ux.core.util.UxSharedPreferencesUtil;
import rx.Subscriber;
import rx.schedulers.Schedulers;

public class TaskChooseActivity extends BaseActivity implements
        View.OnClickListener, WeatherSearch.OnWeatherSearchListener {

    private AlertDialog alert;

    private MaicroAMapWidget mapWidget;
    private ImageView iv_locate_phone, iv_locate_tower, iv_module_back;

    private RelativeLayout ly_guide, ly_module_title;

    /**
     * 用户信息
     */
    private LinearLayout ll_panel_user;

    /**
     * 用户头像
     */
    private ImageView iv_panel_user_head;

    /**
     * 用户名字
     */
    private TextView tv_panel_user_name;

    /**
     * 用户公司
     */
    private TextView tv_panel_user_company;

    /**
     * 大疆账号
     */
    private TextView tv_panel_dji_account;
    private TextView tv_panel_fczw_account;

    /**
     * 航线管理
     */
    private TextView tv_panel_flight_path;

    /**
     * 任务管理
     */
    private TextView tv_panel_mission_manage;

    /**
     * 离线地图
     */
    private TextView tv_panel_offline_map;

    private TextView tv_panel_offline_data;

    /**
     * 历史轨迹
     */
    private TextView tv_panel_flight_history;

    /**
     * 飞行照片
     */
    private TextView tv_panel_photo_preview;

    private TextView tv_panel_point_record;

    /**
     * 数据统计
     */
    private TextView tv_panel_data_record;

    private FlyZoneController flyZoneController;

    /**
     * 任务管理所属的任务列表
     */
    private RecyclerView recycleView_mission_detail;
    private SwipeRefreshLayout swipeRefresh_mission_detail;

    /**
     * 选择杆塔并绑定，弹框用
     */
    private LinearLayout rl_dialog_choose_tower;
    RecyclerView rcv_dialog_download_result_list;

    private TextView tv_dialog_load_waypoint;
    private TextView tv_dialog_title;

    private TextView iv_dot_connected;
    private TextView tv_drone_id_or_connect_tip;
    private TextView tv_app_version;
    private TextView tv_drone_name;
    private TextView tv_rc_check_frequency;
    private TextView tv_manual_update;
    private AlertDialog alertForCheckFrequency;
    private Dialog manualUpdateDialog;
    private WebView manualUpdateWebView;
    private TextView tv_drone_sn, tv_radar_version, tv_algorithm;
    private TextView tv_drone_battery;
    private TextView tv_drone_storage;
    private RelativeLayout rl_drone_tip;
    private AtomicBoolean isAircraftConnect = new AtomicBoolean(false);
    private boolean isConnected = false;

    /**
     * 全选按钮
     */
    private CheckBox cb_select_all;

    /**
     * 杆塔下载进度，弹框用
     */
    private RelativeLayout rl_dialog_downloading;

    private TextView tv_dialog_downloading_progress_tip;
    private ProgressBar pb_dialog_downloading;

    private LatLng latLng = null;

    /**
     * 工单详情，弹框用
     */
    private ConstraintLayout rl_dialog_task_detail_panel;

    private TaskInfoListAdapter taskInfoListAdapter;

    private TowerChoseAdapter towerChoseAdapter;

    private CustomDialog customDialog;

    private LinearLayout ll_task_point_info;

    /**
     * 当前类型的任务数据
     */
    private List<TaskInfo> taskInfos = new ArrayList<>();

    /**
     * 所有任务数据
     */
    private List<TaskInfo> convertedTaskInfoList = new ArrayList<>();

    private boolean isNewLoaded = false;


    private final String TAG = getClass().getSimpleName();


    private ExecutorService downloadService;

    private AtomicBoolean isTaskBound = new AtomicBoolean(false);

    private TaskInfo chosenTask = null;
    private List<TowerPointData> chosenTowerPointData = new ArrayList<>();
    private List<TaskDataBean> chosenTaskDataBeans = new ArrayList<>();
    private LineTowerTaskData bindLineTowerTaskData = new LineTowerTaskData();
    private CustomDialog taskDataCustomDialog;
    private List<TowerProgressData> towerProgressDataList = new ArrayList<>();
    private TaskTowerDataDetailListAdapter taskTowerDataDetailListAdapter;

    private TextView tv_panel_home_page, tv_ai_task, tv_refined_task, tv_collect_task, tv_tongdao_task, tv_special_task, tv_tree_task, tv_infra_task, tv_module_name;
    private LinearLayout ly_home_page, ll_panel_fold, ly_panel_tasks, ly_ai_flight, ly_collect_flight, ly_refined_flight, ly_direct_flight;
    private ImageView iv_create_task;
    private FrameLayout fragment_container;
    private List<BaseFragment> mFragmentList;
    private TaskPhotoManageFragment taskPhotoManageFragment;
    private PointFileManageNewFragment pointFileManageFragment;
    private ManualRecordTowerDataManageFragment2 manualRecordTowerDataManageFragment;

    private CreateAITaskDialog createAITaskDialog;
    private CreateCollectTaskDialog createCollectTaskDialog;

    public LineTowerTaskData getCurrentLineTowerTaskData() {
        return bindLineTowerTaskData;
    }

    public void setChosenTask(TaskInfo taskInfo) {
        chosenTask = taskInfo;
    }

    private ImageView iv_panel_expand;
    private TextView tv_panel_scene;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_task_choose);
/*        int validDay = ToolUtil.ldm_certificate_valid_day();
        if (validDay <= 7) {
            ToastUtils.setResultToToast("ldm证书还有 " + validDay + "  天到期\n请提前联系开发人员更新证书");
        }*/

        ly_guide = findViewById(R.id.ly_guide);
        iv_locate_phone = findViewById(R.id.iv_locate_phone);
        iv_locate_phone.setOnClickListener(this);
        iv_locate_tower = findViewById(R.id.iv_locate_tower);
        iv_locate_tower.setOnClickListener(this);
        ll_panel_user = findViewById(R.id.ll_panel_user);
        iv_panel_user_head = findViewById(R.id.iv_panel_user_head);
        tv_panel_user_name = findViewById(R.id.tv_panel_user_name);
        LoginUserDetailData loginUserDetailData = SharedPreferencesUtil.getSpUser(this);
        tv_panel_user_name.setText(loginUserDetailData != null ?
                loginUserDetailData.name : "未知");
        tv_panel_user_name.setSelected(true);
        tv_panel_user_company = findViewById(R.id.tv_panel_user_company);
        if (loginUserDetailData != null && loginUserDetailData.company != null &&  !loginUserDetailData.company.isEmpty()) {
            tv_panel_user_company.setText(loginUserDetailData.company);
        } else {
            tv_panel_user_company.setVisibility(View.GONE);
        }
        tv_panel_user_company.setSelected(true);

        tv_panel_mission_manage = findViewById(R.id.tv_panel_mission_manage);
        tv_panel_mission_manage.setOnClickListener(this);
        tv_panel_flight_path = findViewById(R.id.tv_panel_flight_path);
        tv_panel_flight_path.setOnClickListener(this);
        tv_panel_flight_history = findViewById(R.id.tv_panel_flight_history);
        tv_panel_flight_history.setOnClickListener(this);
        tv_panel_photo_preview = findViewById(R.id.tv_panel_photo_preview);
        tv_panel_photo_preview.setOnClickListener(this);
        tv_panel_point_record = findViewById(R.id.tv_panel_point_record);
        tv_panel_point_record.setOnClickListener(this);
        tv_panel_offline_map = findViewById(R.id.tv_panel_offline_map);
        tv_panel_offline_map.setOnClickListener(this);
        tv_panel_offline_data = findViewById(R.id.tv_panel_offline_data);
        tv_panel_offline_data.setOnClickListener(this);
        tv_panel_data_record = findViewById(R.id.tv_panel_data_record);
        tv_panel_data_record.setOnClickListener(this);
        tv_panel_dji_account = findViewById(R.id.tv_panel_dji_account);
        tv_panel_dji_account.setOnClickListener(this);
        tv_panel_fczw_account = findViewById(R.id.tv_panel_fczw_account);
        tv_panel_fczw_account.setOnClickListener(this);

        tv_panel_home_page = findViewById(R.id.tv_panel_home_page);
        ly_panel_tasks = findViewById(R.id.ly_panel_tasks);
        ll_panel_fold = findViewById(R.id.ll_panel_fold);
        tv_ai_task = findViewById(R.id.tv_ai_task);
        tv_collect_task = findViewById(R.id.tv_collect_task);
        tv_refined_task = findViewById(R.id.tv_refined_task);
        tv_tongdao_task = findViewById(R.id.tv_tongdao_task);
        tv_tree_task = findViewById(R.id.tv_tree_task);
        tv_special_task = findViewById(R.id.tv_special_task);
        tv_infra_task = findViewById(R.id.tv_infra_task);
        ly_home_page = findViewById(R.id.ly_home_page);
        ly_ai_flight = findViewById(R.id.ly_ai_flight);
        ly_collect_flight = findViewById(R.id.ly_collect_flight);
        ly_refined_flight = findViewById(R.id.ly_refined_flight);
        ly_direct_flight = findViewById(R.id.ly_direct_flight);
        iv_create_task = findViewById(R.id.iv_create_task);
        tv_panel_home_page.setSelected(true);

        ly_module_title = findViewById(R.id.ly_module_title);
        iv_module_back = findViewById(R.id.iv_module_back);
        iv_module_back.setOnClickListener(this);
        tv_module_name = findViewById(R.id.tv_module_name);

        ll_task_point_info = findViewById(R.id.ll_task_point_info);
        ll_task_point_info.setVisibility(View.GONE);
        if (!LaunchActivity.isAppStarted()) {
            Log.d(TAG, "从TaskActivity退出，注销");
            startActivity(new Intent(TaskChooseActivity.this, LaunchActivity.class));
            finish();
            return;
        }
        mapWidget = findViewById(R.id.task_choose_map_widget);
        mapWidget.onCreate(savedInstanceState);
        mapWidget.initAMap(this, false);
        initDroneConnectionPanel();
        fetchTaskInfoList(true);
        initTaskListView();
        initLines();
        App.getInstance().initLocalFlightData();
        App.getInstance().taskActivityAlive = true;
        fragment_container = findViewById(R.id.fragment_container);
        taskPhotoManageFragment = new TaskPhotoManageFragment();
        pointFileManageFragment = new PointFileManageNewFragment();
        manualRecordTowerDataManageFragment = new ManualRecordTowerDataManageFragment2();
        mFragmentList = new ArrayList<>();
        refreshPanelSelected(R.id.tv_panel_home_page);
        GeoidManager.getInstance().init(App.getInstance().getApplication());
        if (StorageUtil.getAvailableStorageSpaceInGB() < 10) {
            ToastUtils.setResultToToast("当前遥控器剩余空间为：" + String.format(Locale.CHINESE, "%.2f", StorageUtil.getAvailableStorageSpaceInGB()) + "GB，请注意清理空间！");
        }

        PlObsDataManager.getInstance().init();
        PlManager.getInstance().init();
        PlManager.getInstance().getHeartbeatController().registerPlCodeStatusCallbackSticky(mPlCodeStatusCallback, true);

        View iv_tower_icon = findViewById(R.id.iv_tower_icon);
        iv_tower_icon.setOnClickListener(new View.OnClickListener() {
            private int count = 0;
            private long lastClickTime = 0;

            @Override
            public void onClick(View v) {
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastClickTime < 600) {
                    count++;
                    if (count > 2) {
                        count = 0;
                        LidarSettingActivity.start(TaskChooseActivity.this);
                    }
                } else {
                    count = 1;
                }
                lastClickTime = currentTime;
            }
        });

        iv_panel_expand = findViewById(R.id.iv_panel_expand);
        iv_panel_expand.setOnClickListener(this);
        tv_panel_scene = findViewById(R.id.tv_panel_scene);
    }

    private DroneConnectCallback droneConnectCallback = new DroneConnectCallback() {
        @Override
        public void onProductConnected() {
            Log.i(TAG, "product connect " +
                    AiriaDroneStatus.getDroneStatus().model);
            if (isAircraftConnect.compareAndSet(false, true)) {
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        while ((!AiriaDroneController.isAircraftConnect() ||
                                TextUtils.isEmpty(AiriaDroneStatus.getDroneStatus().sn)) && !(isFinishing() || isDestroyed())) {
                            try {
                                Thread.sleep(500);
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                                isAircraftConnect.set(false);
                                return;
                            }
                        }
                        if (!(isFinishing() || isDestroyed())) {
                            updateViewAfterDroneConnectionChange();
                            isConnected = true;
                            startHeartBeat(chosenTask != null ? chosenTask.getTaskNO() : null, AiriaDroneStatus.getDroneStatus().sn, null);
                            try {
                                if (!isPaused) {//finish之前会在onSaveInstanceState之后用，所以加上是否onPause判断和捕获异常
                                    if (!LoginState.LOGGED_IN.equals(UserAccountManager.getInstance().getLoginInfo().getLoginState())) {
                                        /*UserAccountManager.getInstance().logInDJIUserAccount(TaskChooseActivity.this, true, new CommonCallbacks.CompletionCallback() {
                                            @Override
                                            public void onSuccess() {
                                                ToastUtils.setResultToToast("登录大疆账号成功");
                                            }

                                            @Override
                                            public void onFailure(@NonNull IDJIError error) {
                                                ToastUtils.setResultToToast("登录大疆账号失败" + error.description());
                                            }
                                        });*/
                                        //LoginDJIAccountActivity.start(TaskChooseActivity.this);
                                    }
                                }
                            } catch (Exception e) {
                                e.printStackTrace();
                            }
                        }
                        isAircraftConnect.set(false);
                    }
                });
            }
        }

        @Override
        public void onProductDisconnected() {
            Log.e(TAG, "product disconnect ");
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    updateViewAfterDroneConnectionChange();
                }
            });
        }

        @Override
        public void onRegisterError(String error) {
            ToastUtils.setResultToToast(error);
        }

        @Override
        public void onRegisterSucceed() {

        }
    };

    private void connectDjiAircraft() {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                UxSharedPreferencesUtil.initialize(TaskChooseActivity.this);
                GlobalPreferencesManager.initialize(new DefaultGlobalPreferences(TaskChooseActivity.this));
            }
        });
        AiriaDroneController.INSTANCE.startConnect(getApplicationContext(), droneConnectCallback);
    }


    private void updateChosenTowerInfoPanel(boolean isShow) {
        ((TextView) (this.ll_task_point_info.findViewById(R.id.tv_task_road_length)))
                .setText((int) getRoadLengthOf(chosenTowerPointData) + "米");
        ((TextView) (this.ll_task_point_info.findViewById(R.id.tv_task_cost_time)))
                .setText(getPlanFlightTimeOf(chosenTowerPointData));

        ((TextView) (this.ll_task_point_info.findViewById(R.id.tv_task_point_count)))
                .setText(getPointCountOf(chosenTowerPointData) + "个");
        ((TextView) (this.ll_task_point_info.findViewById(R.id.tv_task_photo_count)))
                .setText(getPhotoCountOf(chosenTowerPointData) + "张");
        if (chosenTask != null && chosenTask.getTowerPointDataList() != null) {
            mapWidget.showChosenTaskMapMarkers(chosenTask.getTowerPointDataList());
        }
        if (isShow) {
            ll_task_point_info.setVisibility(View.VISIBLE);
            if (chosenTowerPointData.size() > 0) {
                mapWidget.getAMap().moveCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition(mapWidget.getGdGps(chosenTowerPointData.get(0).getTowerLatLng()), 20, 0, 0)));
            }
        } else {
            ll_task_point_info.setVisibility(View.GONE);
            mapWidget.releaseMarkers();
        }
//        AmapNaviParams params = new AmapNaviParams(null, null, null, AmapNaviType.DRIVER, AmapPageType.ROUTE);
//        //启动导航组件
//        AmapNaviPage.getInstance().showRouteActivity(getApplicationContext(), params, null);
    }


    private int getPhotoCountOf(List<TowerPointData> chosenTowerPointData) {
        if (chosenTowerPointData == null || chosenTowerPointData.isEmpty()) {
            return 0;
        } else {
            int photoCount = 0;
            for (TowerPointData towerPointDatum : chosenTowerPointData) {
                photoCount += towerPointDatum.getPhotoCount();
            }
            return photoCount;
        }
    }

    private int getPointCountOf(List<TowerPointData> chosenTowerPointData) {
        if (chosenTowerPointData == null || chosenTowerPointData.isEmpty()) {
            return 0;
        } else {
            int pointCount = 0;
            for (TowerPointData towerPointDatum : chosenTowerPointData) {
                pointCount += towerPointDatum.getPointCount();
            }
            return pointCount;
        }
    }

    private String getPlanFlightTimeOf(List<TowerPointData> chosenTowerPointData) {
        if (chosenTowerPointData == null || chosenTowerPointData.isEmpty()) {
            return "0分0秒";
        } else {
            double length = getRoadLengthOf(chosenTowerPointData);
            long time = (long) (length / 0.9);
            return (time / 60) + "分" + (time % 60) + "秒";
        }
    }

    private double getRoadLengthOf(List<TowerPointData> chosenTowerPointData) {
        if (chosenTowerPointData == null || chosenTowerPointData.isEmpty()) {
            return 0;
        } else {
            double length = 0;
            for (int i = 0; i < chosenTowerPointData.size(); i++) {
                length += chosenTowerPointData.get(i).getPointPathLength();
                if (i < chosenTowerPointData.size() - 1) {
                    length += chosenTowerPointData.get(i).getDistanceToAnotherTower(chosenTowerPointData.get(i + 1));
                }
            }
            return length;
        }
    }

    private void initDroneConnectionPanel() {
        tv_drone_name = findViewById(R.id.tv_drone_name);
        tv_rc_check_frequency = findViewById(R.id.tv_rc_check_frequency);
        tv_rc_check_frequency.setOnClickListener(this);
        tv_manual_update = findViewById(R.id.tv_manual_update);
        tv_manual_update.setOnClickListener(this);
        tv_drone_name.setText("飞机未链接");
        iv_dot_connected = findViewById(R.id.iv_dot_connected);
        tv_drone_id_or_connect_tip = findViewById(R.id.tv_drone_id_or_connect_tip);
        tv_drone_id_or_connect_tip.setText("请检查盒子连接");
        tv_app_version = findViewById(R.id.tv_app_version);
        tv_app_version.setText(getCurrentVersionInfo());
        rl_drone_tip = findViewById(R.id.rl_drone_tip);
        rl_drone_tip.setVisibility(View.GONE);
        tv_drone_sn = findViewById(R.id.tv_drone_sn);
        tv_radar_version = findViewById(R.id.tv_radar_version);
        tv_radar_version.setOnClickListener(this);
        tv_algorithm = findViewById(R.id.tv_algorithm);
        tv_algorithm.setOnClickListener(this);
        tv_drone_battery = findViewById(R.id.tv_drone_battery);
        tv_drone_storage = findViewById(R.id.tv_drone_storage);
    }

    private String getCurrentVersionInfo() {
        return "APP版本：" + BuildConfig.VERSION_NAME.substring(0, Math.min(17, BuildConfig.VERSION_NAME.length()));
    }
    private void updateViewAfterDroneConnectionChange() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Drawable drawableStart = ContextCompat.getDrawable(TaskChooseActivity.this, R.drawable.shape_29f1a4);
                if (AiriaDroneController.isAircraftConnect()) {
                    String model = AiriaDroneStatus.getDroneStatus().model;
                    if (model != null && model.endsWith("_SERIES")) {
                        model = model.substring(0, model.length() - 7);
                    }
                    String zmName = "ZM4";
                    if (model != null && model.contains("DJI_MAVIC_3")) {
                        zmName = "ZM3";
                    }
                    tv_drone_name.setText(zmName + " + " + (model == null ? "" : model));
                    iv_dot_connected.setBackground(getDrawable(R.drawable.bg_radius_50dp_4d29f1a4));
                    iv_dot_connected.setText("在线");
                    drawableStart = ContextCompat.getDrawable(TaskChooseActivity.this, R.drawable.shape_29f1a4);
                    /* tv_drone_id_or_connect_tip.setText("序列号:" + AiriaDroneStatus.getDroneStatus().sn);
                    rl_drone_tip.setVisibility(View.VISIBLE);
                    tv_drone_sn.setText("固件版本:" + AiriaDroneStatus.getDroneStatus().firmwareVersion);
                    tv_drone_battery.setText(AiriaDroneStatus.getDroneStatus().battery + "%");
                    tv_drone_storage.setText(AiriaDroneStatus.getDroneStatus().sdAiriaCameraStorage.remainingSpace / 1024 + "GB"); */
                } else {
                    //rl_drone_tip.setVisibility(View.GONE);
                    iv_dot_connected.setBackground(getDrawable(R.drawable.bg_radius_50dp_4df84445));
                    iv_dot_connected.setText("离线");
                    drawableStart = ContextCompat.getDrawable(TaskChooseActivity.this, R.drawable.shape_f84445);
                }
                iv_dot_connected.setCompoundDrawablesRelativeWithIntrinsicBounds(drawableStart, null, null, null);
            }
        });
    }

    private PlHeartbeatController.PlCodeStatusCallback mPlCodeStatusCallback = new PlHeartbeatController.PlCodeStatusCallback() {
        @Override
        public void onPlCodeStatusChanged(boolean plCodeOk, boolean algorithmOk, boolean versionConsistent, PlRespDeviceInfo plRespDeviceInfo) {
            if (plRespDeviceInfo != null && !plRespDeviceInfo.empty()) {
                currentPlRespDeviceInfo = plRespDeviceInfo;
                runOnUiThread(() -> {
                    if (!TextUtils.isEmpty(plRespDeviceInfo.getSn())) {
                        tv_drone_id_or_connect_tip.setText("设备序列号：" + plRespDeviceInfo.getSn());
                    } else {
                        tv_drone_id_or_connect_tip.setText("飞机序列号：" + AiriaDroneStatus.getDroneStatus().sn);
                    }
                    tv_radar_version.setText("盒子版本：" + plRespDeviceInfo.getVersion());
                    tv_algorithm.setText("算法版本：" + plRespDeviceInfo.getAlgorithm());
                    rl_drone_tip.setVisibility(View.VISIBLE);
                    int batteryPercent = AiriaDroneStatus.getDroneStatus().battery;
                    int storagePercent = 10;
                    Integer totalInM = plRespDeviceInfo.getTotal();
                    Integer residueInM = plRespDeviceInfo.getResidue();
                    if (totalInM == null || residueInM == null) {
                        storagePercent = 0;
                    } else {
                        double total = totalInM / 1024.0;
                        double residue = residueInM / 1024.0;
                        storagePercent = (int) (residue / total * 100);
                    }
                    CircleProgressView progressBattery = findViewById(R.id.progress_battery);
                    CircleProgressView progressStorage = findViewById(R.id.progress_storage);

                    progressBattery.setProgress(batteryPercent);
                    tv_drone_battery.setText(String.format("%d%%", batteryPercent));


                    progressStorage.setProgress(storagePercent);
                    tv_drone_storage.setText(String.format("%d%%", storagePercent));

                    updateProgressColor(progressBattery, tv_drone_battery, batteryPercent, true);
                    updateProgressColor(progressStorage, tv_drone_storage, storagePercent, false);
                });
            } else {
                runOnUiThread(() -> {
                    tv_drone_id_or_connect_tip.setText("请检查盒子连接");
                    rl_drone_tip.setVisibility(View.GONE);
                });
            }
        }
    };

    private void updateProgressColor(CircleProgressView progressView, TextView textView, int percent, boolean isBattery) {
        int color;
        int iconRes;
        if (percent < 15) {
            color = Color.parseColor("#E74C3C");
            iconRes = isBattery ? R.mipmap.icon_battery_low : R.mipmap.icon_storage_low;
        } else if (percent < 40) {
            color = Color.parseColor("#F59230");
            iconRes = isBattery ? R.mipmap.icon_battery_medium : R.mipmap.icon_storage_medium;
        } else {
            color = Color.parseColor("#3498DB");
            iconRes = isBattery ? R.mipmap.icon_battery : R.mipmap.icon_storage;
        }
        textView.setTextColor(color);
        progressView.setProgressColor(color);
        progressView.setCenterIcon(iconRes);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        // 等待尺寸确定后再进行弹框初始化，偷懒了，其实可以不一定在这个地方初始化
        initTaskDataDialog();
        initTowerFileDownloadDialog();
    }

    private void initTaskDataDialog() {
        if (taskDataCustomDialog == null) {
            taskDataCustomDialog = new CustomDialog(TaskChooseActivity.this,
                    CustomDialog.ratioOfWidth(0.6F), CustomDialog.ratioOfHeight(0.8F),
                    R.layout.dialog_task_data_detail, R.style.myDialogTheme);
            taskDataCustomDialog.setCancelable(false);
            taskDataCustomDialog.setCanceledOnTouchOutside(false);
            RecyclerView dialog_task_data_detail_rcv_tower_data =
                    taskDataCustomDialog.findViewById(R.id.dialog_task_data_detail_rcv_tower_data);
            dialog_task_data_detail_rcv_tower_data.addItemDecoration(new SpacesItemDecoration(2));
            dialog_task_data_detail_rcv_tower_data.setLayoutManager(new LinearLayoutManager(TaskChooseActivity.this));
            taskTowerDataDetailListAdapter = new TaskTowerDataDetailListAdapter(towerProgressDataList, TaskChooseActivity.this);
            dialog_task_data_detail_rcv_tower_data.setAdapter(taskTowerDataDetailListAdapter);
        }
    }

    private void showTaskDataDialog(TaskInfo ti) {
        if (taskDataCustomDialog == null) {
            return;
        }
        TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(ti.getTaskNO());
        updateTaskDataProgresses(ti, taskFinishRecord == null ? null : taskFinishRecord.returnTaskDataBeanList());
        TextView tv_negative = taskDataCustomDialog.findViewById(R.id.tv_negative);

        tv_negative.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (UserApiUtil.startOrFinishTask(ti.getTaskNO(), false, 0)) {
                            TaskFinishRecord taskFinishRecord = DbRecordUtil
                                    .queryTaskFinishRecord(ti.getTaskNO());
                            if (taskFinishRecord != null) {
                                taskFinishRecord.setFinished(true);
                                DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
                            }
                            ti.setFinished(true);
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (taskDataCustomDialog != null) {
                                        taskDataCustomDialog.dismiss();
                                    }
                                    if (taskInfoListAdapter != null) {
                                        taskInfoListAdapter.notifyItemChanged(taskInfos.indexOf(ti));
                                    }
                                }
                            });
                        }
                    }
                });
                return true;
            }
        });
        tv_negative.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ToastUtils.setResultToToast("请长按按钮来完成任务，谨慎操作!!");
            }
        });
        TextView tv_positive = taskDataCustomDialog.findViewById(R.id.tv_positive);
        tv_positive.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (taskDataCustomDialog != null) {
                    taskDataCustomDialog.dismiss();
                }
            }
        });
        taskTowerDataDetailListAdapter.updateData(towerProgressDataList);
        taskDataCustomDialog.show();

    }

    @Nullable
    private void updateTaskDataProgresses(TaskInfo ti, List<TaskDataBean> taskDataBeans) {
        towerProgressDataList.clear();
        // 汇总已飞过的杆塔数据进度,这里肯定是不为空的，因为拉了任务列表后就初始化了
        Log.i(TAG, ti.getTaskNO() + "刷新数据进度");
        if (ti.getTowerPointDataList() != null) {
            for (int i = 0; i < ti.getTowerPointDataList().size(); i++) {
                TowerProgressData towerProgressData = new TowerProgressData();
                towerProgressData.expectCount = ti.getTowerPointDataList().get(i).getPhotoCount();
                towerProgressData.name = ti.getTowerPointDataList().get(i).getName();
                towerProgressData.finished = false;
                towerProgressData.actualCount = 0;
                if (taskDataBeans != null && !taskDataBeans.isEmpty()) {
                    for (int j = 0; j < taskDataBeans.size(); j++) {
                        if (i == taskDataBeans.get(j).getTowerIndexInTask()) {
                            if (taskDataBeans.get(j).isShot()) {
                                towerProgressData.actualCount += 1;
                                if (towerProgressData.actualCount >= towerProgressData.expectCount
                                        || (ti.getTask_mode() == TaskMode.TASK_MODE_WP_TONG_DAO.mode && towerProgressData.actualCount > 0)) {
                                    towerProgressData.finished = true;
                                    ti.getTowerPointDataList().get(i).setFinished(true);
                                    Log.i(TAG, "刷新数据进度 " + towerProgressData.name + "数据完成");
                                }
                            }
                        }/* else if (i < taskDataBeans.get(j).getTowerIndexInTask()) {
                            break;
                        }*/
                    }
                }
                Log.i(TAG, "刷新数据进度 " + towerProgressData.name + ": expectCount=" + towerProgressData.expectCount +
                        ",actualCount=" + towerProgressData.actualCount +
                        ",finish=" + towerProgressData.finished);
                towerProgressDataList.add(towerProgressData);
            }
        }
    }

    /**
     * 树障巡检任务执行前检查巡检进度
     *
     * @param ti
     * @param taskDataBeans
     */
    private void checkTaskDataProgresses(TaskInfo ti, List<TaskDataBean> taskDataBeans) {
        // 汇总已飞过的杆塔数据进度,这里肯定是不为空的，因为拉了任务列表后就初始化了
        Log.i(TAG, ti.getTaskNO() + "刷新数据进度");
        if (ti.getTowerPointDataList() != null) {
            for (int i = 0; i < ti.getTowerPointDataList().size(); i++) {
                TowerProgressData towerProgressData = new TowerProgressData();
                towerProgressData.expectCount = 5;
                towerProgressData.name = ti.getTowerPointDataList().get(i).getName();
                towerProgressData.finished = false;
                towerProgressData.actualCount = 0;
                if (taskDataBeans != null && !taskDataBeans.isEmpty()) {
                    for (int j = 0; j < taskDataBeans.size(); j++) {
                        Log.i(TAG, "刷新数据进度 " + i + "/" + taskDataBeans.get(j).getTowerIndexInTask());
                        if (i == taskDataBeans.get(j).getTowerIndexInTask()) {
                            if (taskDataBeans.get(j).isShot()) {
                                towerProgressData.actualCount += 1;
                                if (towerProgressData.actualCount >= towerProgressData.expectCount) {
                                    towerProgressData.finished = true;
                                    ti.getTowerPointDataList().get(i).setFinished(true);
                                    ti.getTowerPointDataList().get(i).setCollected(true);
                                    Log.i(TAG, "刷新数据进度 " + towerProgressData.name + "数据完成");
                                }
                            }
                        } /*else if (i < taskDataBeans.get(j).getTowerIndexInTask()) {
                            break;
                        }*/
                    }
                    if (i == ti.getTowerPointDataList().size() - 1 && ti.getTowerPointDataList().get(i - 1).isFinished() && ti.getTowerPointDataList().get(i - 1).getCollected()) {
                        towerProgressData.finished = true;
                        ti.getTowerPointDataList().get(i).setFinished(true);
                        ti.getTowerPointDataList().get(i).setCollected(true);
                    }
                }
                Log.i(TAG, "刷新数据进度 " + towerProgressData.name + ": expectCount=" + towerProgressData.expectCount +
                        ",actualCount=" + towerProgressData.actualCount +
                        ",finish=" + towerProgressData.finished);
            }
        }
    }

    private void initTaskListView() {
        recycleView_mission_detail = findViewById(R.id.recycleView_mission_detail);
        swipeRefresh_mission_detail = findViewById(R.id.swipeRefresh_mission_detail);
        swipeRefresh_mission_detail.setOnRefreshListener(() -> {
            Log.i(TAG, "下拉刷新");
            fetchTaskInfoList(true);
        });
        recycleView_mission_detail.setLayoutManager(new LinearLayoutManager(TaskChooseActivity.this));
        recycleView_mission_detail.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                Log.i(TAG, "onScrolled dx " + dx + " dy " + dy);
                super.onScrolled(recyclerView, dx, dy);
                LinearLayoutManager layoutManager = (LinearLayoutManager) recyclerView.getLayoutManager();
                int lastItemPosition = layoutManager.findLastCompletelyVisibleItemPosition();
                if (layoutManager.getItemCount() != 0 && lastItemPosition == layoutManager.getItemCount() - 1 && dy != 0) {
                    fetchTaskInfoList(false);
                }
            }
        });
        taskInfoListAdapter = new TaskInfoListAdapter(TaskChooseActivity.this,
                taskInfos, new TaskInfoListAdapter.TaskInfoListListener() {
            @Override
            public void onDetailClicked(int position) {
                if (0 <= position && position < taskInfos.size()) {
                    showTaskDetailDialog(taskInfos.get(position));
                }
            }

            @Override
            public void onStartTask(int position) {
                if (!ready2MainPage()) {
                    return;
                }
                if (!checkSdcard()) {
                    return;
                }
                if (!AiriaDroneStatus.getDroneStatus().supportThermal && taskInfos.get(position).getTask_mode() == TaskMode.TASK_MODE_WP_INFRA.mode) {
                    ToastUtils.setResultToToast("请注意，该飞机不支持执行红外任务！");
                    return;
                }
                if (taskInfos.get(position).getTask_mode() != TaskMode.TASK_MODE_WP.mode) {
                    bindTask(position, true);
                }
                refreshBindLineTowerTaskData(taskInfos.get(position));
                App.getInstance().setBoundTaskInfo(chosenTask);
                App.getInstance().setChosenTowerPointData(chosenTowerPointData);
                App.getInstance().setLineTowerTaskData(bindLineTowerTaskData);
                if (chosenTask != null) {
                    AiriaThreadPoolManager.execute(() -> UserApiUtil.startOrFinishTask(chosenTask.getTaskNO(), true, 0));
                    gotoMainActivity();
                }
            }

            @Override
            public void onBindTask(int position) {
                bindTask(position, false);
            }

            @Override
            public void onTowerDownload(int position, ProgressButton progressButton) {
                showTowerDataDownloadDialogOfTask(taskInfos.get(position), progressButton);
            }

            @Override
            public void onTowerChoose(int position) {
                if (0 <= position && position < taskInfos.size()) {
                    chooseTowerChooseDialogOfTask(taskInfos.get(position));
                }
            }

            @Override
            public void onTaskFinish(int position) {
                if (0 <= position && position < taskInfos.size()) {
                    if (taskInfos.get(position).isFileDownload() || taskInfos.get(position).getTask_mode() != TaskMode.TASK_MODE_WP.mode) {
                        showTaskDataDialog(taskInfos.get(position));
                    } else {
                        ToastUtils.setResultToToast("请先绑定任务下载航迹文件！");
                    }
                }
            }

            @Override
            public void onMapShow(int position, boolean isShow) {
                if (TaskMode.isWayPointTask(taskInfos.get(position).getTask_mode())) {
                    updateChosenTowerInfoPanel(isShow);
                }
            }
        });
        recycleView_mission_detail.addItemDecoration(new SpacesItemDecoration(5));
        recycleView_mission_detail.setAdapter(taskInfoListAdapter);
    }

    private void bindTask(int position, boolean isStart) {
        if (isStart && taskInfos.get(position).equals(chosenTask)) {
            return;
        }
        if (isTaskBound.compareAndSet(false, true)) {
            if (0 <= position && position < taskInfos.size()) {
                if (chosenTask != null) {
                    chosenTask.setBound(false);
                    chosenTask.setTowerLoad(false);
                    Log.i(TAG, " 解绑任务 " + chosenTask);
                    chosenTask = null;
                    if (taskInfoListAdapter != null) {
                        taskInfoListAdapter.notifyItemChanged(taskInfos.indexOf(chosenTask));
                    }
                }
                chosenTask = taskInfos.get(position);
                chosenTask.setBound(true);
                chosenTask.setTowerLoad(false);
                Log.i(TAG, " 绑定任务 " + chosenTask);
                stopHeartBeat();
                startHeartBeat(chosenTask != null ? chosenTask.getTaskNO() : null, AiriaDroneStatus.getDroneStatus().sn, null);
                if (taskInfoListAdapter != null) {
                    taskInfoListAdapter.notifyItemChanged(position);
                }
                if (!chosenTask.isAreCollectionTask()) {
                    TaskFinishRecord taskFinishRecord = DbRecordUtil
                            .queryTaskFinishRecord(chosenTask.getTaskNO());
                    if (taskFinishRecord != null) {
                        chosenTaskDataBeans = taskFinishRecord.returnTaskDataBeanList();
                    }
                } else {
                    chosenTaskDataBeans.clear();
                    chosenTowerPointData.clear();
                    chosenTowerPointData.addAll(chosenTask.getCollectionTowerPointDataList());
                }
            }
        } else {
            if (taskInfos.get(position).isBound()) {
                taskInfos.get(position).setBound(false);
                taskInfos.get(position).setTowerLoad(false);
                if (taskInfoListAdapter != null) {
                    taskInfoListAdapter.notifyItemChanged(position);
                }
                isTaskBound.set(false);
                Log.i(TAG, " 解绑任务 " + chosenTask);
                chosenTask = null;
                chosenTowerPointData.clear();
            } else {
                taskInfos.get(position).setBound(true);
                if (taskInfoListAdapter != null) {
                    taskInfoListAdapter.notifyItemChanged(position);
                }
                if (chosenTask != null) {
                    chosenTask.setBound(false);
                    chosenTask.setTowerLoad(false);
                    Log.i(TAG, " 解绑任务 " + chosenTask);
                    if (taskInfoListAdapter != null) {
                        taskInfoListAdapter.notifyItemChanged(taskInfos.indexOf(chosenTask));
                    }
                }
                chosenTask = taskInfos.get(position);
                chosenTask.setBound(true);
                chosenTask.setTowerLoad(false);
                Log.i(TAG, " 绑定任务 " + chosenTask);
                if (!chosenTask.isAreCollectionTask()) {
                    TaskFinishRecord taskFinishRecord = DbRecordUtil
                            .queryTaskFinishRecord(chosenTask.getTaskNO());
                    if (taskFinishRecord != null) {
                        chosenTaskDataBeans = taskFinishRecord.returnTaskDataBeanList();
                    }
                } else {
                    chosenTaskDataBeans.clear();
                    chosenTowerPointData.clear();
                    chosenTowerPointData.addAll(chosenTask.getCollectionTowerPointDataList());
                }
            }
        }
    }

    private void refreshBindLineTowerTaskData(TaskInfo taskInfo) {
        if (taskInfo != null) {
            int sceneId = App.getInstance().getLoginUserDetailData().sceneId;
            if (sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                PeiwangTaskManager.initTaskLineInfo(bindLineTowerTaskData, taskInfo.getPatrolLineName());
                bindLineTowerTaskData.setTaskName(taskInfo.getTask_name());
                bindLineTowerTaskData.setMode(taskInfo.getTask_mode());
                bindLineTowerTaskData.setTask_id(taskInfo.getTask_id());
                bindLineTowerTaskData.setTask_no(taskInfo.getTaskNO());
                bindLineTowerTaskData.setTask_media_bucket(taskInfo.getMedia_bucket());
                if (taskInfo.getPatrolTowerNames() != null && !taskInfo.getPatrolTowerNames().isEmpty()) {
                    if (taskInfo.getTask_mode() == TaskMode.TASK_MODE_AI_NAV.mode || TaskMode.isAITask(taskInfo.getTask_mode()) || (taskInfo.getTask_mode() == TaskMode.TASK_MODE_POINT_RECORDER.mode && !taskInfo.isCollectionWithTower())) {
                        List<String> towerNames = taskInfo.getPatrolTowerNames();
                        try {
                            Collections.sort(towerNames, TowerPointData.TowerPointDataComparatorName);
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                        String towerName = towerNames.get(towerNames.size() - 1);
                        LineTowerTaskData.setNextTowerName(towerName, bindLineTowerTaskData);
                        bindLineTowerTaskData.setTower_no(bindLineTowerTaskData.getTmpNavTpd().getTowerName());
                    }

                }
                bindLineTowerTaskData.getTotalTowerPointDataList().clear();
                bindLineTowerTaskData.getTotalTaskTowerPointDataList().clear();
                if (taskInfo.getTowerPointDataList() != null) {
                    //树障巡检执行前检查任务巡检进度
                    if (taskInfo.getTask_mode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                        TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(taskInfo.getTaskNO());
                        checkTaskDataProgresses(taskInfo, taskFinishRecord == null ? null : taskFinishRecord.returnTaskDataBeanList());
                    }
                    bindLineTowerTaskData.getTotalTowerPointDataList().addAll(taskInfo.getTowerPointDataList());
                    bindLineTowerTaskData.getTotalTaskTowerPointDataList().addAll(taskInfo.getTowerPointDataList());
                }
                App.getInstance().setLineTowerTaskData(bindLineTowerTaskData);
            }
            if (sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                KuaiXunTaskManager.initTaskLineInfo(bindLineTowerTaskData, taskInfo.getPatrolLineName());
                bindLineTowerTaskData.setTaskName(taskInfo.getTask_name());
                bindLineTowerTaskData.setMode(taskInfo.getTask_mode());
                bindLineTowerTaskData.setTask_id(taskInfo.getTask_id());
                bindLineTowerTaskData.setTask_no(taskInfo.getTaskNO());
                bindLineTowerTaskData.setTask_media_bucket(taskInfo.getMedia_bucket());
                App.getInstance().setLineTowerTaskData(bindLineTowerTaskData);
            }
            if (sceneId == SceneMode.SCENE_MODE_JJ.sceneId) {
                bindLineTowerTaskData = JiJianTaskManager.createLine(taskInfo.getPatrolLineName().get(0), TaskChooseActivity.this);
                if (taskInfo.getTowersBeanList() != null && !taskInfo.getTowersBeanList().isEmpty()) {
                    bindLineTowerTaskData.setTowerNames(taskInfo.getPatrolTowerNames());
                    bindLineTowerTaskData.setTower_no(taskInfo.getTowersBeanList().get(0).getTower_no());
                    bindLineTowerTaskData.setAltitude(taskInfo.getTowersBeanList().get(0).getAltitude());
                    bindLineTowerTaskData.setLongitude(taskInfo.getTowersBeanList().get(0).getLongitude());
                    bindLineTowerTaskData.setLatitude(taskInfo.getTowersBeanList().get(0).getLatitude());
                }
                bindLineTowerTaskData.setTaskName(taskInfo.getTask_name());
                bindLineTowerTaskData.setMode(taskInfo.getTask_mode());
                bindLineTowerTaskData.setTask_id(taskInfo.getTask_id());
                bindLineTowerTaskData.setTask_no(taskInfo.getTaskNO());
                bindLineTowerTaskData.setTask_media_bucket(taskInfo.getMedia_bucket());
                App.getInstance().setLineTowerTaskData(bindLineTowerTaskData);
            }
        } else {
            App.getInstance().setLineTowerTaskData(null);
        }
    }

    private void initTowerFileDownloadDialog() {
        if (customDialog == null) {
            customDialog = new CustomDialog(TaskChooseActivity.this, CustomDialog.ratioOfWidth(0.6F), CustomDialog.ratioOfHeight(0.8F),
                    R.layout.dialog_task, R.style.myDialogTheme);
            tv_dialog_title = customDialog.findViewById(R.id.tv_dialog_title);
            rl_dialog_choose_tower = customDialog.findViewById(R.id.rl_dialog_choose_tower);
            rl_dialog_downloading = customDialog.findViewById(R.id.rl_dialog_downloading);
            rl_dialog_task_detail_panel = customDialog.findViewById(R.id.rl_dialog_task_detail_panel);
            customDialog.setCancelable(false);
            customDialog.setCanceledOnTouchOutside(false);
            customDialog.findViewById(R.id.tv_dialog_cancel).
                    setOnClickListener(v -> {
                        AiriaThreadPoolManager.shutdownThreadPoolNow(downloadService);
                        customDialog.dismiss();
                    });
            cb_select_all = customDialog.findViewById(R.id.cb_select_all);
            cb_select_all.setOnCheckedChangeListener((compoundButton, isChecked) -> {
                if (towerChoseAdapter != null) {
                    towerChoseAdapter.setChooseArrayAll(isChecked);
                    towerChoseAdapter.notifyDataSetChanged();
                }
            });
        }
    }

    private void filledTaskInfo(TaskInfo task_info) {
        if (task_info == null || task_info.getLocalTowerFilePath() == null) {
            return;
        }
        List<String> trueLocalFiles = new ArrayList<>();
        for (String s : task_info.getLocalTowerFilePath()) {
            if (!trueLocalFiles.contains(s)) {
                trueLocalFiles.add(s);
            }
        }
        boolean isNeedDownload = false;
        for (String trueLocalFile : trueLocalFiles) {
            if (!new File(trueLocalFile).exists()) {
                Log.i(TAG, "发现航迹文件未下载，" + trueLocalFile);
                isNeedDownload = true;
            }
        }
        if (isNeedDownload) {
            return;
        }
        parseDownloadFile(task_info, trueLocalFiles);
    }

    private void showTowerDataDownloadDialogOfTask(TaskInfo task_info, ProgressButton progressButton) {
        if (task_info.isAreCollectionTask()) {
            Log.i(TAG, "no need to downloadFile for task " + task_info.getTaskNO());
            task_info.setFileDownload(true);
            return;
        }
        List<String> trueLocalFiles = new ArrayList<>();
        for (String s : task_info.getLocalTowerFilePath()) {
            if (!trueLocalFiles.contains(s)) {
                trueLocalFiles.add(s);
            }
        }
        boolean isNeedDownload = true;
        // TODO: 2021/12/10 下载杆塔数据
        downloadService = AiriaThreadPoolManager.
                getExecutorService(1, "task tower file downloader ");
        downloadService.execute(new Runnable() {
            @Override
            public void run() {
                boolean isShowErrorToast = false;
                int downloadTimes = 0;
                int currentIndex = 0;
                for (int i = 0; i < task_info.getRemoteTowerFilePath().size(); i++) {
                    if (currentIndex != i) {
                        currentIndex = i;
                        downloadTimes = 1;
                    } else {
                        downloadTimes++;
                    }
                    CompletableFuture<String> completableFuture = new CompletableFuture<>();
                    AtomicBoolean isDownloadSucceed = new AtomicBoolean(false);
                    StringBuilder stringBuilder = new StringBuilder();
                    Log.i(TAG, "showTowerDataDownloadDialogOfTask:" + task_info.getRemoteTowerFilePath().get(i));
                    if (task_info.getRemoteTowerFilePath().get(i).isEmpty() || task_info.getRemoteTowerFilePath().get(i) == null) {
                        continue;
                    }
                    UserApiUtil.downloadFileContent(task_info.getRemoteTowerFilePath().get(i))
                            .subscribeOn(Schedulers.io())
                            .observeOn(Schedulers.io())
                            .subscribe(new Subscriber<String>() {
                                @Override
                                public void onCompleted() {
                                    unsubscribe();
                                }

                                @Override
                                public void onError(Throwable e) {
                                    unsubscribe();
                                    Log.e(TAG, "showTowerDataDownloadDialogOfTask download fail " + e.getMessage());
                                    completableFuture.complete(e.getMessage());
                                }

                                @Override
                                public void onNext(String fileContent) {
                                    unsubscribe();
                                    if (fileContent.contains("\"err\":true")) {
                                        Log.e(TAG, "showTowerDataDownloadDialogOfTask onNext " + fileContent);
                                        try {
                                            ResponseResult responseResult = GsonUtil.fromJson(fileContent, ResponseResult.class);
                                            if (responseResult.isErr()) {
                                                completableFuture.complete(responseResult.getMsg());
                                            }
                                        } catch (Exception exception) {
                                            completableFuture.complete(fileContent);
                                        }
                                    } else if (fileContent.contains("document not found")) {
                                        Log.e(TAG, "showTowerDataDownloadDialogOfTask 下载内容错误 航迹文件不存在:" + fileContent);
                                        completableFuture.complete(fileContent);
                                    } else {
                                        stringBuilder.append(fileContent);
                                        completableFuture.complete(null);
                                    }
                                }
                            });
                    try {
                        String result = completableFuture.get(30, TimeUnit.SECONDS);
                        isDownloadSucceed.set(result == null);
                        if (isDownloadSucceed.get()) {
                            writeToFile(task_info.getLocalTowerFilePath().get(i), stringBuilder.toString());
                            refreshDownloadProgress(i, task_info.getLocalTowerFilePath().size(), progressButton);
                        } else {
                            if (result != null && (result.contains("No address associated with hostname") || result.contains("HTTP 404 Not Found"))) {
                                if (!isShowErrorToast) {
                                    Log.e(TAG, "showTowerDataDownloadDialogOfTask 航迹文件地址错误，下载失败:" + result);
                                    ToastUtils.setResultToToast("航迹文件地址错误，下载失败");
                                    isShowErrorToast = true;
                                }
                            } else if (result != null && result.contains("document not found")) {
                                Log.e(TAG, "showTowerDataDownloadDialogOfTask 航迹文件不存在，下载失败:" + result);
                                ToastUtils.setResultToToast("航迹文件不存在，下载失败");
                            } else {
                                Log.i(TAG, "showTowerDataDownloadDialogOfTask 第" + currentIndex + "个航迹文件 下载失败尝试次数:" + downloadTimes);
                                if (downloadTimes < 5) {
                                    i--;
                                }
                            }
                        }
                    } catch (InterruptedException | ExecutionException | TimeoutException e) {
                        e.printStackTrace();
                        return;
                    }
                }
                parseDownloadFile(task_info, trueLocalFiles);
            }
        });
    }

    private void parseDownloadFile(TaskInfo ti, List<String> trueLocalFiles) {
        if (ti.isAreCollectionTask()) {
            Log.i(TAG, "无需解析任务" + ti + "的航迹文件");
            return;
        }
        List<TowerPointData> tmp = new ArrayList<>();
        for (String trueLocalFile : trueLocalFiles) {
            try {
                if (trueLocalFile.toLowerCase().contains("kml")) {
                    tmp.addAll(TowerFileParser.parseKml(new File(trueLocalFile)));
                } else if (trueLocalFile.toLowerCase().contains("trl")) {
                    tmp.addAll(TowerFileParser.parseTrl(new File(trueLocalFile)));
                } else if (trueLocalFile.toLowerCase().contains("json")) {
                    tmp.addAll(TowerFileParser.parseRecordPointJson(new File(trueLocalFile)));
                }
            } catch (Exception e) {
                Log.printErrStackTrace("TASK", e, "解析路线文件失败");
            }
        }

        if (ti.getTowerPointDataList() == null) {
            ToastUtils.setResultToToast("路线解析失败");
            return;
        }
        for (TowerPointData towerPointData : ti.getTowerPointDataList()) {
            boolean isfilled = false;
            if (TextUtils.isEmpty(towerPointData.getTowerName()) ||
                    TextUtils.isEmpty(towerPointData.getLineName())) {
                continue;
            }
            for (TowerPointData pointData : tmp) {
                if (TextUtils.isEmpty(pointData.getTowerName()) ||
                        TextUtils.isEmpty(pointData.getLineName())) {
                    continue;
                }
                if (towerPointData.getTowerName().replace("塔", "").replace("#00", "#").replace("#0", "#")
                        .equals(pointData.getTowerName().replace("塔", "").replace("#00", "#").replace("#0", "#")) &&
                        pointData.getLineName().replace("线", "").equals(towerPointData.getLineName().replace("线", ""))) {
                    towerPointData.setTowerType(pointData.getTowerType());
                    towerPointData.setAttribute_types(pointData.getAttribute_types());
                    towerPointData.setWayPointList(pointData.getWayPointList());
                    towerPointData.fixDevicePartName();
                    isfilled = true;
                    break;
                }
            }
            if (!isfilled) {
                towerPointData.setWayPointList(TowerFileParser.parseTowerFile(towerPointData.getTowerFile()));
            }
        }

        ti.setFileDownload(true);
        recordTaskTowerDetail(ti);
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (taskInfoListAdapter != null) {
                    taskInfoListAdapter.notifyItemChanged(taskInfos.indexOf(ti));
                }
            }
        });
    }

    private void recordTaskTowerDetail(TaskInfo ti) {
        List<TaskDataBean> dataBeanList = new ArrayList<>();
        try {
            Log.i("TASK", "--- task tower detail begin --- ");
            if (ti.getTowerPointDataList() != null && !ti.getTowerPointDataList().isEmpty()) {
                Log.i("TASK", "----- task tower count " + ti.getTowerPointDataList().size() + "-----");
                int pointIndexInTask = 0;
                int photoIndexInTask = 0;
                int towerIndexInTask = 0;
                for (int i = 0; i < ti.getTowerPointDataList().size(); i++) {
                    Log.i("TASK", "------tower " + (i + 1) + " begin ------- ");
                    towerIndexInTask = i;
                    TowerPointData towerPointData = ti.getTowerPointDataList().get(towerIndexInTask);
                    String taskMediaFolderPath = App.getInstance().getMediaFolderPath() + ti.getTask_name() + "(" + DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + ")" + "/"
                            + towerPointData.getLineName() + "/" + towerPointData.getLineName() + towerPointData.getTowerName() + "/";
                    //在使用时创建,避免创建过多的空目录
                    /*File folderFile = new File(taskMediaFolderPath);
                    if (!folderFile.exists()) {
                        boolean b = folderFile.mkdirs();
                        if (b) {
                            Log.i(App.TAG, "succeed to create folder " + taskMediaFolderPath);
                        } else {
                            Log.i(App.TAG, "fail to create folder " + taskMediaFolderPath);
                        }
                    }*/
                    boolean isOnlyTongDao = ti.getTask_mode() == TaskMode.TASK_MODE_WP_TONG_DAO.mode;

                    boolean isSpecialTask = ti.getTask_mode() == TaskMode.TASK_MODE_WP_SPECIAL.mode;

                    if (towerPointData.getWayPointList() != null && !towerPointData.getWayPointList().isEmpty()) {
                        boolean haveTongDaoPoint = false;
                        boolean haveTowerUpPoint = false;
                        if (isOnlyTongDao) {
                            for (PointSimpleData simpleData : towerPointData.getWayPointList()) {
                                if (simpleData.getShoot() && simpleData.getDevicePartName().contains("通道")) {
                                    haveTongDaoPoint = true;
                                } else if (simpleData.getShoot() && simpleData.getDevicePartName().equals("塔头上侧")) {
                                    haveTowerUpPoint = true;
                                } else if (simpleData.getShoot() && simpleData.getDevicePartName().equals("塔顶位置")) {
                                    haveTowerUpPoint = true;
                                }
                            }
                            if (haveTongDaoPoint) {
                                towerPointData.getWayPointList().removeIf(new Predicate<PointSimpleData>() {
                                    @Override
                                    public boolean test(PointSimpleData pointSimpleData) {
                                        return pointSimpleData.getShoot() && !pointSimpleData.getDevicePartName().contains("通道");
                                    }
                                });
                            } else if (haveTowerUpPoint) {
                                towerPointData.getWayPointList().removeIf(new Predicate<PointSimpleData>() {
                                    @Override
                                    public boolean test(PointSimpleData pointSimpleData) {
                                        return pointSimpleData.getShoot() && !pointSimpleData.getDevicePartName().equals("塔头上侧") && !pointSimpleData.getDevicePartName().equals("塔顶位置");
                                    }
                                });
                            } else {
                                towerPointData.getWayPointList().clear();
                            }
                        }

                        if (isSpecialTask) {
                            if (ti.getShoot_name() != null && ti.getShoot_name().length > 0) {
                                Log.i(TAG, "SpecialTask getShoot_name:" + Arrays.toString(ti.getShoot_name()));
                                StringBuilder stringBuilder = new StringBuilder();
                                for (int i1 = 0; i1 < ti.getShoot_name().length; i1++) {
                                    stringBuilder.append(ti.getShoot_name()[i1]).append("_");
                                }
                                Log.i(TAG, "SpecialTask getShoot_name_sb:" + stringBuilder);
                                towerPointData.getWayPointList().removeIf(new Predicate<PointSimpleData>() {
                                    @Override
                                    public boolean test(PointSimpleData pointSimpleData) {
                                        return pointSimpleData.getShoot() && !stringBuilder.toString().contains(pointSimpleData.getDevicePartName());
                                    }
                                });
                            }
                        }

                        towerPointData.fixDevicePartName();
                        towerPointData.fixMediaName();
                        for (int k = 0; k < towerPointData.getWayPointList().size(); k++) {
                            PointSimpleData pointSimpleData = towerPointData.getWayPointList().get(k);
                            if (pointSimpleData.getShoot()) {
                                TaskDataBean taskDataBean = new TaskDataBean();
                                taskDataBean.setTowerIndexInTask(towerIndexInTask);
                                taskDataBean.setPhotoIndexInTask(photoIndexInTask);
                                taskDataBean.setPointIndexInTask(pointIndexInTask);
                                taskDataBean.setLineName(towerPointData.getLineName());
                                taskDataBean.setMediaBucket(towerPointData.getPhotoBucket());
                                taskDataBean.setTowerName(towerPointData.getTowerName());
                                taskDataBean.setFolderPath(taskMediaFolderPath);
                                taskDataBean.setTaskNO(ti.getTaskNO());
                                taskDataBean.setTaskId(ti.getTask_id());
                                taskDataBean.setPointIndexInTower(k);
                                String mediaName = towerPointData.getLineName() + App.APPEND_STR +
                                        towerPointData.getTowerName() + App.APPEND_STR +
                                        ((isOnlyTongDao && haveTowerUpPoint) ? "通道" : pointSimpleData.getDevicePartName()) + ".JPG";
                                taskDataBean.setMediaName(mediaName);
                                taskDataBean.setDevicePartName((isOnlyTongDao && haveTowerUpPoint) ? "通道" : pointSimpleData.getDevicePartName());
                                dataBeanList.add(taskDataBean);
                                pointSimpleData.setMediaName(mediaName);
                                pointSimpleData.setSavePath(towerPointData.getLineName()
                                        + "/" + towerPointData.getTowerName() + "/");
                                photoIndexInTask++;
                            }
                            pointSimpleData.setIndex(pointIndexInTask);
                            pointIndexInTask++;
                        }
                    }
                    FileUtil.printLongText("TASK", GsonUtil.toPrettyFormat(ti.getTowerPointDataList().get(i)));
                    Log.i("TASK", "------tower " + (1 + 1) + " end ------- ");
                }
            } else {
                Log.i("TASK", "----- empty -----");
            }
            Log.i("TASK", "--- task tower detail end --- ");

            TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(ti.getTaskNO());
            if (taskFinishRecord == null) {
                taskFinishRecord = new TaskFinishRecord();
                taskFinishRecord.setFileDownload(true);
                taskFinishRecord.setTaskId(ti.getTask_id());
                taskFinishRecord.setTaskNO(ti.getTaskNO());
                taskFinishRecord.setFinished(false);
                taskFinishRecord.updateTotalTaskDataList(dataBeanList);
                DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
            } else {
                if (taskFinishRecord.returnTaskDataBeanList().isEmpty()) {
                    taskFinishRecord.updateTotalTaskDataList(dataBeanList);
                    taskFinishRecord.setFileDownload(true);
                    DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
                }
            }
            dataBeanList.clear();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }


    private void refreshDownloadProgress(int i, int size, ProgressButton progressButton) {
        runOnUiThread(new Runnable() {
            @SuppressLint("SetTextI18n")
            @Override
            public void run() {
                int progress = (int) ((i + 1) * 100 / (size * 1f));
                if (progress > 100) {
                    progress = 100;
                }
                progressButton.updateProgress(progress);
                progressButton.setText("下载" + progress + "%");
            }
        });
    }

    private void writeToFile(String filePath, String content) {
        String folder = filePath.substring(0, filePath.lastIndexOf("/"));
        File folderFile = new File(folder);
        if (!folderFile.exists()) {
            folderFile.mkdirs();
        }
        File file = new File(filePath);
        FileOutputStream fileOutputStream = null;
        try {
            fileOutputStream = new FileOutputStream(file);
            fileOutputStream.write(content.getBytes());
            fileOutputStream.flush();
            fileOutputStream.close();
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            try {
                if (fileOutputStream != null) {
                    fileOutputStream.close();
                }
            } catch (IOException e) {
                Log.printErrStackTrace(TAG, e, "");
            }
        }
    }

    /**
     * 关联航线
     *
     * @param taskInfo
     */
    private void chooseTowerChooseDialogOfTask(TaskInfo taskInfo) {
        if (rl_dialog_choose_tower == null) {
            return;
        }
        if (taskInfo == null) {
            return;
        }

        if (!taskInfo.isAreCollectionTask()) {
            updateTaskDataProgresses(taskInfo, chosenTaskDataBeans);
        } else {
            towerProgressDataList.clear();
            for (int i = 0; i < taskInfo.getCollectionTowerPointDataList().size(); i++) {
                TowerPointData towerPointData = taskInfo.getCollectionTowerPointDataList().get(i);
                towerProgressDataList.add(new TowerProgressData(towerPointData.getName(), -1, -1, false));
            }
        }

        int count = 0;
        for (TowerProgressData towerProgressData : towerProgressDataList) {
            if (!towerProgressData.finished) {
                count++;
            }
        }
        final boolean available = count > 0;
        if (!available) {
            ToastUtils.setResultToToast("本任务已经飞完了，无法再关联航线");
            return;
        }
        if (customDialog != null && customDialog.isShowing()) {
            customDialog.dismiss();
        }
        if (customDialog != null) {
            customDialog.show();
        }
        if (taskInfo.isFileDownload()) {
            tv_dialog_title.setText("已下载航迹文件");
        }
        rl_dialog_choose_tower.setVisibility(View.VISIBLE);
        cb_select_all.setVisibility(View.VISIBLE);
        cb_select_all.setChecked(false);
        rl_dialog_task_detail_panel.setVisibility(View.GONE);
        rl_dialog_downloading.setVisibility(View.GONE);

        rcv_dialog_download_result_list =
                rl_dialog_choose_tower.findViewById(R.id.rcv_dialog_download_result_list);
        GridLayoutManager gridLayoutManager = new GridLayoutManager(
                TaskChooseActivity.this, 4,
                GridLayoutManager.VERTICAL, false);
        rcv_dialog_download_result_list.setLayoutManager(gridLayoutManager);
        towerChoseAdapter = new
                TowerChoseAdapter(towerProgressDataList,
                TaskChooseActivity.this);
        rcv_dialog_download_result_list.addItemDecoration(new SpacesItemDecoration(2));
        rcv_dialog_download_result_list.setAdapter(towerChoseAdapter);

        tv_dialog_load_waypoint =
                rl_dialog_choose_tower.findViewById(R.id.tv_dialog_load_waypoint);
        tv_dialog_load_waypoint.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!available) {
                    ToastUtils.setResultToToast("本任务已经飞完了，无法再选择航迹");
                    return;
                }
                if (towerChoseAdapter != null) {
                    loadTaskTowers(towerChoseAdapter.getChosenTowerDatas());
                }
            }
        });
    }

    /**
     * 导入选中的杆塔数据
     *
     * @param chosenTowerProgressDataList
     */
    private void loadTaskTowers(List<TowerProgressData> chosenTowerProgressDataList) {
        if (chosenTowerProgressDataList != null && !chosenTowerProgressDataList.isEmpty()) {
            chosenTowerPointData.clear();
            List<TowerPointData> towerPointDataList_1 = new ArrayList<>();

            if (!chosenTask.isAreCollectionTask()) {
                for (int i = 0; i < chosenTask.getTowerPointDataList().size(); i++) {
                    for (TowerProgressData dataProgress : chosenTowerProgressDataList) {
                        if (dataProgress.name.equals(chosenTask.getTowerPointDataList().get(i).getName())) {
                            TowerPointData clonedTowerPointData =
                                    chosenTask.getTowerPointDataList().get(i).getClone();
                            Log.i(TAG, clonedTowerPointData.getName() + "开始调整航点进度");
                            for (int j = 0; j < chosenTaskDataBeans.size(); j++) {
                                if (chosenTaskDataBeans.get(j).getTowerIndexInTask() == i
                                        && chosenTaskDataBeans.get(j).isShot()) {
                                    int shotPointIndex = chosenTaskDataBeans.get(j).getPointIndexInTower();
                                    clonedTowerPointData.getWayPointList()
                                            .get(shotPointIndex)
                                            .setShoot(false);
                                }
                            }
                            if (clonedTowerPointData.getPhotoCount() > 0) {
                                towerPointDataList_1.add(clonedTowerPointData);
                                if (clonedTowerPointData.getPhotoCount() !=
                                        chosenTask.getTowerPointDataList().get(i).getPhotoCount()) {
                                    Log.i(TAG, clonedTowerPointData.getName() + "断点续飞");
                                } else {
                                    Log.i(TAG, clonedTowerPointData.getName() + "完整飞行");
                                }
                            } else {
                                Log.i(TAG, clonedTowerPointData.getName() + "已飞完,删除");
                            }
                        }
                    }
                }
            } else {
                for (TowerProgressData towerProgressData : chosenTowerProgressDataList) {
                    for (TowerPointData towerPointData : chosenTask.getCollectionTowerPointDataList()) {
                        if (towerPointData.getName().equals(towerProgressData.name)) {
                            double towerLat = towerPointData.getTowerLatLng().latitude;
                            double towerLon = towerPointData.getTowerLatLng().longitude;
                            if (!LocationUtils.rightInChina(towerLat, towerLon)) {
                                ToastUtils.setResultToToast(towerPointData.getTowerName() + "杆塔经纬度数值不合理！");
                                return;
                            }
                            towerPointDataList_1.add(towerPointData);
                        }
                    }
                }
            }
            /*try {
                Collections.sort(towerPointDataList_1, TowerPointData.TowerPointDataComparator);
            } catch (Exception e) {
                e.printStackTrace();
            }*/
            chosenTowerPointData.addAll(towerPointDataList_1);
            chosenTask.setTowerLoad(true);
            if (taskInfoListAdapter != null) {
                taskInfoListAdapter.notifyItemChanged(taskInfos.indexOf(chosenTask));
            }
            if (customDialog != null && customDialog.isShowing()) {
                customDialog.dismiss();
            }
        }
    }

    private void showTaskDetailDialog(TaskInfo taskInfo) {
        if (rl_dialog_task_detail_panel == null) {
            return;
        }
        if (customDialog != null && customDialog.isShowing()) {
            customDialog.dismiss();
        }

        customDialog.show();
        rl_dialog_choose_tower.setVisibility(View.GONE);
        rl_dialog_downloading.setVisibility(View.GONE);
        rl_dialog_task_detail_panel.setVisibility(View.VISIBLE);
        tv_dialog_title.setText("工单详情");

        TextView task_no_info = rl_dialog_task_detail_panel.findViewById(R.id.task_no_info);
        task_no_info.setText(taskInfo.getTaskNO());

        TextView task_name_info = rl_dialog_task_detail_panel.findViewById(R.id.task_name_info);
        task_name_info.setText(taskInfo.getTask_name());

        TextView tv_dialog_task_start_time = rl_dialog_task_detail_panel.findViewById(R.id.tv_dialog_task_start_time);
        tv_dialog_task_start_time.setText(taskInfo.getTaskCreateTimeFormat());

        TextView tv_dialog_task_type = rl_dialog_task_detail_panel.findViewById(R.id.tv_dialog_task_type);
        tv_dialog_task_type.setText(taskInfo.getPatrolType());

        TextView tv_dialog_task_line = rl_dialog_task_detail_panel.findViewById(R.id.tv_dialog_task_line);
        tv_dialog_task_line.setText(taskInfo.getPatrolLineNameDescription());

        TextView tv_dialog_task_worker = rl_dialog_task_detail_panel.findViewById(R.id.tv_dialog_task_worker);
        tv_dialog_task_worker.setText(App.getInstance().getLoginUserDetailData().name);

        TextView tv_dialog_task_machine = rl_dialog_task_detail_panel.findViewById(R.id.tv_dialog_task_machine);
        tv_dialog_task_machine.setText(AiriaDroneStatus.getDroneStatus().model);

        TextView tv_dialog_task_dept = rl_dialog_task_detail_panel.findViewById(R.id.tv_dialog_task_dept);
        tv_dialog_task_dept.setText(App.getInstance().getLoginUserDetailData().company);

        TextView tv_dialog_task_content = rl_dialog_task_detail_panel.findViewById(R.id.tv_dialog_task_content);
        tv_dialog_task_content.setText(taskInfo.getTaskTowersDescription());

        if (customDialog.isShowing()) {
            customDialog.dismiss();
        }
        customDialog.show();
    }

    private AtomicBoolean isFetchingTaskInfo = new AtomicBoolean(false);
    private int currentNext_Id = 0;//加载任务数据用

    private void fetchTaskInfoList(boolean isNewLoaded) {
        this.isNewLoaded = isNewLoaded;
        if (isNewLoaded) {
            currentNext_Id = 0;
        }
        Log.i(TAG, "fetchTaskInfoList 加载数据参数 " + isNewLoaded + "  " + currentNext_Id);
        if (!isNewLoaded && currentNext_Id == 0) {
            Log.i(TAG, "fetchTaskInfoList 数据到底不再刷新 ");
            return;
        }
        FileUtil.createDir(App.getInstance().getPointFolderPath());
        if (isFetchingTaskInfo.compareAndSet(false, true)) {
            runOnUiThread(() -> DataDialogUtil.showDataDialog(TaskChooseActivity.this, "获取任务中..."));
            UserApiUtil.getTaskInfos(ResponseResult.TaskInfoBean.class, currentNext_Id)
                    .subscribeOn(Schedulers.immediate())
                    .observeOn(Schedulers.io())
                    .subscribe(new Subscriber<ResponseResult<ResponseResult.TaskInfoBean>>() {
                        @Override
                        public void onCompleted() {
                            unsubscribe();
                            runOnUiThread(DataDialogUtil::dismissDataDialog);
                        }

                        @Override
                        public void onError(Throwable e) {
                            runOnUiThread(() -> {
                                swipeRefresh_mission_detail.setRefreshing(false);
                                DataDialogUtil.dismissDataDialog();
                            });
                            unsubscribe();
                            if (e.getMessage().contains("UnknownHostException")) {
                                if (!NetworkUtil.isNetworkAvailable(getApplicationContext())) {
                                    ToastUtils.setResultToToast("拉取任务失败，网络未连接，请检查网络");
                                } else {
                                    ToastUtils.setResultToToast("拉取任务失败，DNS解析错误，请检查服务器地址是否正确");
                                }
                            }
                            Log.printErrStackTrace(TAG, e, "拉取任务失败");
                            Log.i(TAG, "尝试从缓存中恢复任务");
                            TaskListCacheData taskListCacheData = SharedPreferencesUtil
                                    .getObject(TaskChooseActivity.this, "cache_taskData", TaskListCacheData.class);
                            taskInfos.clear();
                            if (taskListCacheData != null && taskListCacheData.taskInfos != null) {
                                taskInfos.addAll(taskListCacheData.taskInfos);
                            }
                            refreshTaskInfoFinishState();
                            isFetchingTaskInfo.set(false);
                        }

                        @Override
                        public void onNext(ResponseResult<ResponseResult.TaskInfoBean> responseResult) {
                            unsubscribe();
                            runOnUiThread(() -> {
                                swipeRefresh_mission_detail.setRefreshing(false);
                                DataDialogUtil.dismissDataDialog();
                            });
                            if (responseResult == null || responseResult.getData() == null) {
                                Log.e(TAG, "获取到的任务结果为空");
                                return;
                            }
                            List<TaskInfo> taskInfoList = new ArrayList<>();
                            if (!TextUtils.isEmpty(responseResult.getData().getImg_notify_url())) {
                                SharedPreferencesUtil.setSpDefaultNotifyUrl(TaskChooseActivity.this,
                                        responseResult.getData().getImg_notify_url());
                            }
                            try {
                                convertedTaskInfoList = responseResult.getData().getConvertedTaskInfo();
                                synchronized (convertedTaskInfoList) {
                                    for (int i = 0; i < convertedTaskInfoList.size(); i++) {
                                        TaskInfo taskInfo = convertedTaskInfoList.get(i);
                                        if (taskInfo.getScene_id() == App.getInstance().getLoginUserDetailData().sceneId) {
                                            if (tv_refined_task.isSelected() && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP.mode) {
                                                taskInfoList.add(taskInfo);
                                            }
                                            if (tv_collect_task.isSelected() && taskInfo.getTask_mode() == TaskMode.TASK_MODE_POINT_RECORDER.mode) {
                                                taskInfoList.add(taskInfo);
                                            }
                                            if (tv_ai_task.isSelected() && (taskInfo.getTask_mode() == TaskMode.TASK_MODE_AI_NAV.mode || TaskMode.isAITask(taskInfo.getTask_mode()))) {
                                                taskInfoList.add(taskInfo);
                                            }
                                            if (tv_tongdao_task.isSelected() && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_TONG_DAO.mode) {
                                                taskInfoList.add(taskInfo);
                                            }
                                            if (tv_special_task.isSelected() && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_SPECIAL.mode) {
                                                taskInfoList.add(taskInfo);
                                            }
                                            if (tv_infra_task.isSelected() && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_INFRA.mode) {
                                                taskInfoList.add(taskInfo);
                                            }
                                            if (tv_tree_task.isSelected() && taskInfo.getTask_mode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                                                taskInfoList.add(taskInfo);
                                            }
                                        }
                                    }
                                }
                            } catch (Exception e) {
                                e.printStackTrace();
                                Log.printErrStackTrace("API", e, "任务获取失败");
                            }
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (isNewLoaded) {
                                        taskInfos.clear();
                                    }
                                    taskInfos.addAll(taskInfoList);
                                    currentNext_Id = responseResult.getData().getNext_id();
                                    refreshTaskInfoFinishState();
                                    if (taskInfoListAdapter != null) {
                                        taskInfoListAdapter.notifyDataSetChanged();
                                    }
                                    isFetchingTaskInfo.set(false);
                                }
                            });
                        }
                    });
        }
    }

    private void refreshLocalTaskInfo(int resId) {
        Log.i(TAG, "refreshLocalTaskInfo start");
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                List<TaskInfo> taskInfoList = new ArrayList<>();
                synchronized (convertedTaskInfoList) {
                    for (int i = 0; i < convertedTaskInfoList.size(); i++) {
                        TaskInfo taskInfo = convertedTaskInfoList.get(i);
                        if (taskInfo.getScene_id() == App.getInstance().getLoginUserDetailData().sceneId) {
                            if (tv_refined_task.getId() == resId && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP.mode) {
                                taskInfoList.add(taskInfo);
                            }
                            if (tv_collect_task.getId() == resId && taskInfo.getTask_mode() == TaskMode.TASK_MODE_POINT_RECORDER.mode) {
                                taskInfoList.add(taskInfo);
                            }
                            if (tv_ai_task.getId() == resId && (taskInfo.getTask_mode() == TaskMode.TASK_MODE_AI_NAV.mode || TaskMode.isAITask(taskInfo.getTask_mode()))) {
                                taskInfoList.add(taskInfo);
                            }
                            if (tv_tongdao_task.getId() == resId && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_TONG_DAO.mode) {
                                taskInfoList.add(taskInfo);
                            }
                            if (tv_special_task.getId() == resId && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_SPECIAL.mode) {
                                taskInfoList.add(taskInfo);
                            }
                            if (tv_infra_task.getId() == resId && taskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_INFRA.mode) {
                                taskInfoList.add(taskInfo);
                            }
                            if (tv_tree_task.getId() == resId && taskInfo.getTask_mode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                                taskInfoList.add(taskInfo);
                            }
                        }
                    }
                }
                taskInfos.clear();
                taskInfos.addAll(taskInfoList);
                refreshTaskInfoFinishState();
                if (taskInfoListAdapter != null) {
                    taskInfoListAdapter.notifyDataSetChanged();
                }
                Log.i(TAG, "refreshLocalTaskInfo end");
            }
        });
    }

    private void initLines() {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                UserApiUtil.getLinesList();
            }
        });
    }

    private void refreshTaskInfoFinishState() {
        List<TaskFinishRecord> taskFinishRecords = DbRecordUtil.getAllTaskFinishRecord();
        Log.i(TAG, "刷新任务状态");
        for (TaskInfo info : taskInfos) {
            if (info.isAreCollectionTask()) {
                continue;
            }
            boolean isInRecord = false;
            for (TaskFinishRecord finishRecord : taskFinishRecords) {
                if (info.getTaskNO().equals(finishRecord.getTaskNO())) {
                    isInRecord = true;
                    if (!info.isFinished()) {
                        info.setFinished(finishRecord.getFinished());
                    }
                    if (TextUtils.isEmpty(finishRecord.getNotifyUrl())) {
                        finishRecord.setNotifyUrl(SharedPreferencesUtil.getSpDefaultNotifyUrl(this));
                    }
                    if (finishRecord.getFileDownload()) {
                        filledTaskInfo(info);
                    }
                    break;
                }
            }
            if (!isInRecord) {
                TaskFinishRecord taskFinishRecord = new TaskFinishRecord();
                taskFinishRecord.setCloudTask(true);
                taskFinishRecord.setNotifyUrl(SharedPreferencesUtil.getSpDefaultNotifyUrl(this));
                taskFinishRecord.setTaskId(info.getTask_id());
                taskFinishRecord.setTaskNO(info.getTaskNO());
                DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
            }
        }
        //update cache
        SharedPreferencesUtil.setObject(TaskChooseActivity.this, "cache_taskData",
                new TaskListCacheData(tv_panel_user_name.getText().toString(), taskInfos));
    }

    private void refreshPanelSelected(int resId) {
        Log.i(TAG, "refreshPanelSelected");
        updateChosenTowerInfoPanel(false);
        boolean isModule = tv_panel_flight_path.getId() == resId
                || tv_panel_photo_preview.getId() == resId || tv_panel_offline_data.getId() == resId;
        ll_panel_fold.setVisibility(isModule ? View.GONE : View.VISIBLE);
        ly_module_title.setVisibility(isModule ? View.VISIBLE : View.GONE);
        if (tv_panel_home_page.getId() == resId) {
            if (!tv_panel_home_page.isSelected()) {
                ly_home_page.setVisibility(View.VISIBLE);
                mapWidget.setVisibility(View.GONE);
                tv_panel_home_page.setSelected(true);
            }
        } else {
            if (tv_panel_home_page.isSelected()) {
                ly_home_page.setVisibility(View.GONE);
                tv_panel_home_page.setSelected(false);
            }
        }

        if (tv_panel_mission_manage.getId() == resId || tv_ai_task.getId() == resId || tv_refined_task.getId() == resId || tv_collect_task.getId() == resId || tv_tongdao_task.getId() == resId || tv_special_task.getId() == resId || tv_infra_task.getId() == resId || tv_tree_task.getId() == resId) {
            if (!tv_panel_mission_manage.isSelected()) {
                swipeRefresh_mission_detail.setVisibility(View.VISIBLE);
                if (tv_refined_task.getId() == resId || tv_tongdao_task.getId() == resId || tv_special_task.getId() == resId || tv_infra_task.getId() == resId || tv_tree_task.getId() == resId) {
                    iv_create_task.setVisibility(View.GONE);
                } else {
                    iv_create_task.setVisibility(View.VISIBLE);
                }
                tv_panel_mission_manage.setSelected(true);
                mapWidget.setVisibility(View.VISIBLE);
                setMapParams(FrameLayout.LayoutParams.MATCH_PARENT);
                ly_panel_tasks.setVisibility(View.VISIBLE);
                if (tv_panel_mission_manage.getId() == resId) {
                    tv_ai_task.setSelected(true);
                }
                if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                    fetchTaskInfoList(true);
                } else {
                    refreshLocalTaskInfo(tv_ai_task.getId());
                }
            }
        } else {
            if (tv_panel_mission_manage.isSelected()) {
                tv_panel_mission_manage.setSelected(false);
                swipeRefresh_mission_detail.setVisibility(View.GONE);
                iv_create_task.setVisibility(View.GONE);
                mapWidget.setVisibility(View.GONE);
                ly_panel_tasks.setVisibility(View.GONE);
            }
        }

        if (tv_ai_task.getId() == resId) {
            if (!tv_ai_task.isSelected()) {
                iv_create_task.setVisibility(View.VISIBLE);
                tv_ai_task.setSelected(true);
            }
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_ai_task.getId());
            }
        } else {
            if (tv_ai_task.isSelected() && ly_ai_flight.getId() != resId && tv_panel_mission_manage.getId() != resId) {
                tv_ai_task.setSelected(false);
            }
        }

        if (tv_collect_task.getId() == resId) {
            if (!tv_collect_task.isSelected()) {
                iv_create_task.setVisibility(View.VISIBLE);
                tv_collect_task.setSelected(true);
            }
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_collect_task.getId());
            }
        } else {
            if (tv_collect_task.isSelected() && ly_collect_flight.getId() != resId) {
                tv_collect_task.setSelected(false);
            }
        }

        if (tv_refined_task.getId() == resId) {
            if (!tv_refined_task.isSelected()) {
                iv_create_task.setVisibility(View.GONE);
                tv_refined_task.setSelected(true);
            }
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_refined_task.getId());
            }
        } else {
            if (tv_refined_task.isSelected() && ly_refined_flight.getId() != resId) {
                tv_refined_task.setSelected(false);
            }
        }

        if (tv_tongdao_task.getId() == resId) {
            if (!tv_tongdao_task.isSelected()) {
                iv_create_task.setVisibility(View.GONE);
                tv_tongdao_task.setSelected(true);
            }
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_tongdao_task.getId());
            }
        } else {
            if (tv_tongdao_task.isSelected()) {
                tv_tongdao_task.setSelected(false);
            }
        }

        if (tv_special_task.getId() == resId) {
            if (!tv_special_task.isSelected()) {
                iv_create_task.setVisibility(View.GONE);
                tv_special_task.setSelected(true);
            }
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_special_task.getId());
            }
        } else {
            if (tv_special_task.isSelected()) {
                tv_special_task.setSelected(false);
            }
        }

        if (tv_infra_task.getId() == resId) {
            if (!tv_infra_task.isSelected()) {
                iv_create_task.setVisibility(View.GONE);
                tv_infra_task.setSelected(true);
            }
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_infra_task.getId());
            }
        } else {
            if (tv_infra_task.isSelected()) {
                tv_infra_task.setSelected(false);
            }
        }

        if (tv_tree_task.getId() == resId) {
            if (!tv_tree_task.isSelected()) {
                iv_create_task.setVisibility(View.GONE);
                tv_tree_task.setSelected(true);
            }
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_tree_task.getId());
            }
        } else {
            if (tv_tree_task.isSelected()) {
                tv_tree_task.setSelected(false);
            }
        }

        if (ly_ai_flight.getId() == resId) {
            iv_create_task.setVisibility(View.VISIBLE);
            swipeRefresh_mission_detail.setVisibility(View.VISIBLE);
            tv_panel_mission_manage.setSelected(true);
            mapWidget.setVisibility(View.VISIBLE);
            setMapParams(FrameLayout.LayoutParams.MATCH_PARENT);
            ly_panel_tasks.setVisibility(View.VISIBLE);
            tv_ai_task.setSelected(true);
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_ai_task.getId());
            }
        }
        if (ly_collect_flight.getId() == resId) {
            iv_create_task.setVisibility(View.VISIBLE);
            swipeRefresh_mission_detail.setVisibility(View.VISIBLE);
            tv_panel_mission_manage.setSelected(true);
            mapWidget.setVisibility(View.VISIBLE);
            setMapParams(FrameLayout.LayoutParams.MATCH_PARENT);
            ly_panel_tasks.setVisibility(View.VISIBLE);
            tv_collect_task.setSelected(true);
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_collect_task.getId());
            }
        }
        if (ly_refined_flight.getId() == resId) {
            iv_create_task.setVisibility(View.GONE);
            swipeRefresh_mission_detail.setVisibility(View.VISIBLE);
            tv_panel_mission_manage.setSelected(true);
            mapWidget.setVisibility(View.VISIBLE);
            setMapParams(FrameLayout.LayoutParams.MATCH_PARENT);
            ly_panel_tasks.setVisibility(View.VISIBLE);
            tv_refined_task.setSelected(true);
            if (convertedTaskInfoList.isEmpty() || !isNewLoaded) {
                fetchTaskInfoList(true);
            } else {
                refreshLocalTaskInfo(tv_refined_task.getId());
            }
        }

        if (tv_panel_flight_path.getId() == resId) {
            if (!tv_panel_flight_path.isSelected()) {
                ly_home_page.setVisibility(View.GONE);
                mapWidget.setVisibility(View.VISIBLE);
                setMapParams((int) getResources().getDimension(R.dimen.uxsdk_500_dp));
                fragment_container.setVisibility(View.VISIBLE);
                setFragmentParams((int) getResources().getDimension(R.dimen.uxsdk_500_dp));
                ly_module_title.setVisibility(View.VISIBLE);
                tv_module_name.setText("航线管理");
                Log.i(TAG, "pointFileManageFragment:" + pointFileManageFragment.isHidden());
                if (pointFileManageFragment.isAdded() && !pointFileManageFragment.isHidden()) {
                    pointFileManageFragment.updateData(true);
                } else {
                    showCurrentFragment(pointFileManageFragment);
                }
                tv_panel_flight_path.setSelected(true);
            }
        } else {
            if (tv_panel_flight_path.isSelected()) {
                if (tv_panel_photo_preview.getId() != resId && tv_panel_offline_data.getId() != resId) {
                    fragment_container.setVisibility(View.GONE);
                }
                tv_panel_flight_path.setSelected(false);
            }
        }

        if (tv_panel_photo_preview.getId() == resId) {
            if (!tv_panel_photo_preview.isSelected()) {
                ly_home_page.setVisibility(View.GONE);
                fragment_container.setVisibility(View.VISIBLE);
                setFragmentParams(RelativeLayout.LayoutParams.MATCH_PARENT);
                ly_module_title.setVisibility(View.VISIBLE);
                tv_module_name.setText("飞行照片");
                showCurrentFragment(taskPhotoManageFragment);
                tv_panel_photo_preview.setSelected(true);
            }
        } else {
            if (tv_panel_photo_preview.isSelected()) {
                if (tv_panel_flight_path.getId() != resId && tv_panel_offline_data.getId() != resId) {
                    fragment_container.setVisibility(View.GONE);
                }
                tv_panel_photo_preview.setSelected(false);
            }
        }

        if (tv_panel_offline_data.getId() == resId) {
            if (!tv_panel_offline_data.isSelected()) {
                ly_home_page.setVisibility(View.GONE);
                fragment_container.setVisibility(View.VISIBLE);
                setFragmentParams(RelativeLayout.LayoutParams.MATCH_PARENT);
                ly_module_title.setVisibility(View.VISIBLE);
                tv_module_name.setText("离线数据");
                Log.i(TAG, "manualRecordTowerDataManageFragment:" + manualRecordTowerDataManageFragment.isHidden());
                if (manualRecordTowerDataManageFragment.isAdded() && !manualRecordTowerDataManageFragment.isHidden()) {
                    manualRecordTowerDataManageFragment.initData();
                } else {
                    showCurrentFragment(manualRecordTowerDataManageFragment);
                }
                tv_panel_offline_data.setSelected(true);
            }
        } else {
            if (tv_panel_offline_data.isSelected()) {
                if (tv_panel_flight_path.getId() != resId && tv_panel_photo_preview.getId() != resId) {
                    fragment_container.setVisibility(View.GONE);
                }
                tv_panel_offline_data.setSelected(false);
            }
        }

        if (tv_panel_offline_map.getId() == resId) {
            if (!tv_panel_offline_map.isSelected()) {
                ly_home_page.setVisibility(View.VISIBLE);
                mapWidget.setVisibility(View.GONE);
                tv_panel_offline_map.setSelected(true);
            }
        } else {
            if (tv_panel_offline_map.isSelected()) {
                if (tv_panel_mission_manage.getId() == resId || ly_ai_flight.getId() == resId || ly_collect_flight.getId() == resId || ly_refined_flight.getId() == resId) {
                    ly_home_page.setVisibility(View.GONE);
                }
                tv_panel_offline_map.setSelected(false);
            }
        }

        if (tv_panel_point_record.getId() == resId) {
            if (!tv_panel_point_record.isSelected()) {
                ly_home_page.setVisibility(View.VISIBLE);
                mapWidget.setVisibility(View.GONE);
                tv_panel_point_record.setSelected(true);
            }
        } else {
            if (tv_panel_point_record.isSelected()) {
                if (tv_panel_mission_manage.getId() == resId || ly_ai_flight.getId() == resId || ly_collect_flight.getId() == resId || ly_refined_flight.getId() == resId) {
                    ly_home_page.setVisibility(View.GONE);
                }
                tv_panel_point_record.setSelected(false);
            }
        }

        if (tv_panel_flight_history.getId() == resId) {
            if (!tv_panel_flight_history.isSelected()) {
                ly_home_page.setVisibility(View.VISIBLE);
                mapWidget.setVisibility(View.GONE);
                tv_panel_flight_history.setSelected(true);
            }
        } else {
            if (tv_panel_flight_history.isSelected()) {
                if (tv_panel_mission_manage.getId() == resId || ly_ai_flight.getId() == resId || ly_collect_flight.getId() == resId || ly_refined_flight.getId() == resId) {
                    ly_home_page.setVisibility(View.GONE);
                }
                tv_panel_flight_history.setSelected(false);
            }
        }

        if (tv_panel_data_record.getId() == resId) {
            if (!tv_panel_data_record.isSelected()) {
                ly_home_page.setVisibility(View.VISIBLE);
                mapWidget.setVisibility(View.GONE);
                tv_panel_data_record.setSelected(true);
            }
        } else {
            if (tv_panel_data_record.isSelected()) {
                if (tv_panel_mission_manage.getId() == resId || ly_ai_flight.getId() == resId || ly_collect_flight.getId() == resId || ly_refined_flight.getId() == resId) {
                    ly_home_page.setVisibility(View.GONE);
                }
                tv_panel_data_record.setSelected(false);
            }
        }

        if (tv_panel_dji_account.getId() == resId) {
            if (!tv_panel_dji_account.isSelected()) {
                ly_home_page.setVisibility(View.VISIBLE);
                mapWidget.setVisibility(View.GONE);
                tv_panel_dji_account.setSelected(true);
            }
        } else {
            if (tv_panel_dji_account.isSelected()) {
                if (tv_panel_mission_manage.getId() == resId || ly_ai_flight.getId() == resId || ly_collect_flight.getId() == resId || ly_refined_flight.getId() == resId) {
                    ly_home_page.setVisibility(View.GONE);
                }
                tv_panel_dji_account.setSelected(false);
            }
        }

        if (tv_panel_fczw_account.getId() == resId) {
            if (!tv_panel_fczw_account.isSelected()) {
                ly_home_page.setVisibility(View.VISIBLE);
                mapWidget.setVisibility(View.GONE);
                tv_panel_fczw_account.setSelected(true);
            }
        } else {
            if (tv_panel_fczw_account.isSelected()) {
                if (tv_panel_mission_manage.getId() == resId || ly_ai_flight.getId() == resId || ly_collect_flight.getId() == resId || ly_refined_flight.getId() == resId) {
                    ly_home_page.setVisibility(View.GONE);
                }
                tv_panel_fczw_account.setSelected(false);
            }
        }
    }

    private void showCreateTaskDialog() {
        if (createAITaskDialog == null) {
            createAITaskDialog = new CreateAITaskDialog(this, CustomDialog.ratioOfWidth(0.6F), ViewGroup.LayoutParams.WRAP_CONTENT, new onDialogButtonClickCallback() {
                @Override
                public void onPositiveClick() {
                    bindLineTowerTaskData = new LineTowerTaskData();
                    final String lineName = createAITaskDialog.getLineName();
                    String taskName = createAITaskDialog.getTaskName();
                    int kVNumber = createAITaskDialog.getKVNumber();
                    if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_PD.sceneId) {
                        List<String> lineList = new ArrayList<>();
                        lineList.add(lineName);
                        PeiwangTaskManager.initTaskLineInfo(bindLineTowerTaskData, lineList);
                        bindLineTowerTaskData.setTaskName(taskName);
                        bindLineTowerTaskData.setMode(TaskMode.TASK_MODE_AI_NAV.mode);
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                Log.i(TAG, "开始创建配电AI导航任务");
                                PeiwangTaskManager.createPeiwangTask(TaskChooseActivity.this);
                            }
                        });
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                while (TextUtils.isEmpty(bindLineTowerTaskData.getTask_no()) && !isFinishing() && !isDestroyed()) {
                                    try {
                                        Thread.sleep(1000);
                                    } catch (InterruptedException e) {
                                        Log.i(TAG, "等待配网任务创建失败: 被中断");
                                        return;
                                    }
                                }
                                App.getInstance().setLineTowerTaskData(bindLineTowerTaskData);
                                App.getInstance().setBoundTaskInfo(chosenTask);
                                if (chosenTask != null) {
                                    chosenTaskDataBeans.clear();
                                    chosenTowerPointData = chosenTask.getCollectionTowerPointDataList();
                                }
                                App.getInstance().setChosenTowerPointData(chosenTowerPointData);
                                fetchTaskInfoList(true);
                                if (createAITaskDialog.isStartNow()) {
                                    if (chosenTask.getPatrolLineName() == null || chosenTask.getPatrolLineName().isEmpty()) {
                                        Log.i(TAG, "创建配电AI导航任务: 线路为空，无法立即执行");
                                        ToastUtils.setResultToToast("创建任务: 线路为空，无法立即执行！");
                                        return;
                                    }
                                    if (!ready2MainPage()) {
                                        return;
                                    }
                                    if (!checkSdcard()) {
                                        return;
                                    }
                                    if (chosenTask != null && chosenTowerPointData != null) {
                                        AiriaThreadPoolManager.execute(() -> UserApiUtil.startOrFinishTask(chosenTask.getTaskNO(), true, 0));
                                        gotoMainActivity();
                                    }
                                }
                            }
                        });
                    }
                    if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_JJ.sceneId) {
                        bindLineTowerTaskData = JiJianTaskManager.createLine(lineName, TaskChooseActivity.this);
                        bindLineTowerTaskData.setTaskName(taskName);
                        bindLineTowerTaskData.setMode(TaskMode.TASK_MODE_AI_NAV.mode);
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                while (bindLineTowerTaskData.getLineName() != null && !isFinishing() && !isDestroyed()) {
                                    try {
                                        Thread.sleep(1000);
                                    } catch (InterruptedException e) {
                                        Log.i(TAG, "等待基建线路创建失败: 被中断");
                                        return;
                                    }
                                }
                                Log.i(TAG, "开始创建基建AI导航任务");
                                JiJianTaskManager.createJiJianTask(TaskChooseActivity.this);
                            }
                        });

                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                while (TextUtils.isEmpty(bindLineTowerTaskData.getTask_no()) && !isFinishing() && !isDestroyed()) {
                                    try {
                                        Thread.sleep(1000);
                                    } catch (InterruptedException e) {
                                        Log.i(TAG, "等待基建任务创建失败: 被中断");
                                        return;
                                    }
                                }
                                App.getInstance().setLineTowerTaskData(bindLineTowerTaskData);
                                App.getInstance().setBoundTaskInfo(chosenTask);
                                if (chosenTask != null) {
                                    chosenTaskDataBeans.clear();
                                    chosenTowerPointData = chosenTask.getCollectionTowerPointDataList();
                                }
                                App.getInstance().setChosenTowerPointData(chosenTowerPointData);
                                fetchTaskInfoList(true);
                                if (createAITaskDialog.isStartNow()) {
                                    if (chosenTask.getPatrolLineName() == null || chosenTask.getPatrolLineName().isEmpty()) {
                                        Log.i(TAG, "创建基建AI导航任务: 线路为空，无法立即执行");
                                        ToastUtils.setResultToToast("创建任务: 线路为空，无法立即执行！");
                                        return;
                                    }
                                    if (!ready2MainPage()) {
                                        return;
                                    }
                                    if (!checkSdcard()) {
                                        return;
                                    }
                                    if (chosenTask != null && chosenTowerPointData != null) {
                                        AiriaThreadPoolManager.execute(() -> UserApiUtil.startOrFinishTask(chosenTask.getTaskNO(), true, 0));
                                        return;
                                    }
                                    if (!checkSdcard()) {
                                        return;
                                    }
                                    if (chosenTask != null && chosenTowerPointData != null) {
                                        gotoMainActivity();
                                    }
                                }
                            }
                        });
                    }
                    if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                        List<String> lineList = new ArrayList<>();
                        lineList.add(lineName);
                        KuaiXunTaskManager.initTaskLineInfo(bindLineTowerTaskData, lineList);
                        bindLineTowerTaskData.setTaskName(taskName);
                        bindLineTowerTaskData.setMode(TaskMode.TASK_MODE_AI_NAV.mode);
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                Log.i(TAG, "开始创建快巡AI导航任务");
                                KuaiXunTaskManager.createKuaiXunTask(TaskChooseActivity.this);
                            }
                        });

                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                while (TextUtils.isEmpty(bindLineTowerTaskData.getTask_no()) && !isFinishing() && !isDestroyed()) {
                                    try {
                                        Thread.sleep(1000);
                                    } catch (InterruptedException e) {
                                        Log.i(TAG, "等待快巡任务创建失败: 被中断");
                                        return;
                                    }
                                }
                                App.getInstance().setLineTowerTaskData(bindLineTowerTaskData);
                                App.getInstance().setBoundTaskInfo(chosenTask);
                                if (chosenTask != null) {
                                    chosenTaskDataBeans.clear();
                                    chosenTowerPointData = chosenTask.getCollectionTowerPointDataList();
                                }
                                App.getInstance().setChosenTowerPointData(chosenTowerPointData);
                                fetchTaskInfoList(true);
                                if (createAITaskDialog.isStartNow()) {
                                    if (chosenTask.getPatrolLineName() == null || chosenTask.getPatrolLineName().isEmpty()) {
                                        Log.i(TAG, "创建快巡AI导航任务: 线路为空，无法立即执行");
                                        ToastUtils.setResultToToast("创建任务: 线路为空，无法立即执行！");
                                        return;
                                    }
                                    if (!ready2MainPage()) {
                                        return;
                                    }
                                    if (!checkSdcard()) {
                                        return;
                                    }
                                    if (chosenTask != null && chosenTowerPointData != null) {
                                        gotoMainActivity();
                                    }
                                }
                            }
                        });
                    }
                }

                @Override
                public void onNegativeClick() {

                }
            });
        }
        if (createAITaskDialog.isShowing()) {
            createAITaskDialog.dismiss();
        }

        if (createCollectTaskDialog == null) {
            createCollectTaskDialog = new CreateCollectTaskDialog(this, CustomDialog.ratioOfWidth(0.6F), ViewGroup.LayoutParams.WRAP_CONTENT, new onDialogButtonClickCallback() {
                @Override
                public void onPositiveClick() {
                    bindLineTowerTaskData = new LineTowerTaskData();
                    final String lineName = createCollectTaskDialog.getLineName();
                    String taskName = createCollectTaskDialog.getTaskName();
                    List<String> lineList = new ArrayList<>();
                    lineList.add(lineName);
                    PeiwangTaskManager.initTaskLineInfo(bindLineTowerTaskData, lineList);
                    bindLineTowerTaskData.setTaskName(taskName);
                    bindLineTowerTaskData.setMode(TaskMode.TASK_MODE_POINT_RECORDER.mode);
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            Log.i(TAG, "开始创建配网采点任务");
                            PeiwangTaskManager.createPeiwangTask(TaskChooseActivity.this);
                        }
                    });

                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            while (TextUtils.isEmpty(bindLineTowerTaskData.getTask_no()) && !isFinishing() && !isDestroyed()) {
                                try {
                                    Thread.sleep(1000);
                                } catch (InterruptedException e) {
                                    Log.i(TAG, "等待配网任务创建失败: 被中断");
                                    return;
                                }
                            }
                            App.getInstance().setLineTowerTaskData(bindLineTowerTaskData);
                            App.getInstance().setBoundTaskInfo(chosenTask);
                            if (chosenTask != null) {
                                chosenTaskDataBeans.clear();
                                chosenTowerPointData = chosenTask.getCollectionTowerPointDataList();
                            }
                            App.getInstance().setChosenTowerPointData(chosenTowerPointData);
                            fetchTaskInfoList(true);
                            if (createCollectTaskDialog.isStartNow()) {
                                if (chosenTask.getPatrolLineName() == null || chosenTask.getPatrolLineName().isEmpty()) {
                                    Log.i(TAG, "创建配网采点任务: 线路为空，无法立即执行");
                                    ToastUtils.setResultToToast("创建任务: 线路为空，无法立即执行！");
                                    return;
                                }
                                if (!ready2MainPage()) {
                                    return;
                                }
                                if (!checkSdcard()) {
                                    return;
                                }
                                if (chosenTask != null && chosenTowerPointData != null) {
                                    AiriaThreadPoolManager.execute(() -> UserApiUtil.startOrFinishTask(chosenTask.getTaskNO(), true, 0));
                                    gotoMainActivity();
                                }
                            }
                        }
                    });
                }

                @Override
                public void onNegativeClick() {

                }
            });
        }
        if (createCollectTaskDialog.isShowing()) {
            createCollectTaskDialog.dismiss();
        }

        if (tv_ai_task.isSelected()) {
            createAITaskDialog.setCanceledOnTouchOutside(false);
            createAITaskDialog.show();
        }

        if (tv_collect_task.isSelected()) {
            createCollectTaskDialog.setCanceledOnTouchOutside(false);
            createCollectTaskDialog.show();
        }
    }

    private void gotoMainActivity() {
        //下方检查代码用于地域检查拦截，默认注释掉，需要时解注释然后修改对接对于范围
//        if (AiriaDroneStatus.getDroneStatus().latitude < 22.2 || AiriaDroneStatus.getDroneStatus().latitude > 23.4 ||
//                AiriaDroneStatus.getDroneStatus().longitude < 111 || AiriaDroneStatus.getDroneStatus().longitude > 112.6) {
//            ToastUtils.setResultToToast("您当前所在位置不在可用地域内，请联系APP 提供方！！");
//            return;
//        }
        if (checkFcVersion()) {
            stopHeartBeat();
            Intent intent = new Intent(TaskChooseActivity.this, MainActivity.class);
            startActivity(intent);
            AmapNaviPage.getInstance().exitRouteActivity();
        }
    }

    private boolean checkFcVersion() {
        /*if (!AiriaDroneController.isAircraftConnect()) {
            return true;
        }
        /*if (AiriaDroneStatus.getDroneStatus().fcFirmwareVersion == null) {
            ToastUtils.setResultToToast("飞机版本需要为14.03.0012(大疆app查看)");
            return false;
        }
        Log.i(TAG, "当前飞机版本: " + AiriaDroneStatus.getDroneStatus().fcFirmwareVersion);
        if (!AiriaDroneStatus.getDroneStatus().fcFirmwareVersion.equals("10.00.00.31")) {
            ToastUtils.setResultToToast("飞机版本需要为14.03.0012(大疆app查看)");
            return false;
        }*/
        return true;
    }

    public void showCurrentFragment(BaseFragment currentFragment) {
        FragmentTransaction ft = getSupportFragmentManager().beginTransaction();
        if (mFragmentList.contains(currentFragment)) { //已经add
            for (BaseFragment fragment : mFragmentList) {
                if (fragment == currentFragment) {
                    ft.show(fragment);
                } else {
                    ft.hide(fragment);
                }
            }
        } else { //没有add
            for (BaseFragment fragment : mFragmentList) {
                ft.hide(fragment);
            }
            ft.add(R.id.fragment_container, currentFragment);
            mFragmentList.add(currentFragment);
        }
        ft.commitAllowingStateLoss();
    }

    private void setFragmentParams(int width) {
        RelativeLayout.LayoutParams layoutParams = (RelativeLayout.LayoutParams) fragment_container.getLayoutParams();
        layoutParams.width = width;
        fragment_container.setLayoutParams(layoutParams);
    }

    private void setMapParams(int width) {
        FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) mapWidget.getLayoutParams();
        layoutParams.width = width;
        if (width == FrameLayout.LayoutParams.MATCH_PARENT) {
            if (tv_panel_home_page.getText().equals("首页")) {
                layoutParams.leftMargin = (int) getResources().getDimension(R.dimen.uxsdk_150_dp);
            } else {
                layoutParams.leftMargin = (int) getResources().getDimension(R.dimen.uxsdk_54_dp);
            }
        } else {
            layoutParams.leftMargin = 0;
        }
        mapWidget.setLayoutParams(layoutParams);
    }

    private void setPanelParams(int width) {
        RelativeLayout.LayoutParams layoutParams = (RelativeLayout.LayoutParams) ll_panel_fold.getLayoutParams();
        layoutParams.width = width;
        ll_panel_fold.setLayoutParams(layoutParams);
    }

    public void showTaskPhotoManageFragment() {
        setFragmentParams(RelativeLayout.LayoutParams.MATCH_PARENT);
        showCurrentFragment(taskPhotoManageFragment);
    }

    public void showPointFileManageFragment() {
        setFragmentParams((int) getResources().getDimension(R.dimen.uxsdk_500_dp));
        Log.i(TAG, "pointFileManageFragment:" + pointFileManageFragment.isHidden());
        if (pointFileManageFragment.isAdded() && !pointFileManageFragment.isHidden()) {
            pointFileManageFragment.updateData(true);
        } else {
            showCurrentFragment(pointFileManageFragment);
        }
    }

    public void showHomePage() {
        refreshPanelSelected(R.id.tv_panel_home_page);
    }

    public void showChosenTower(List<TowerPointData> towerPointData) {
        mapWidget.showChosenPointFileMapMarkers(towerPointData);
    }

    public void clearChosenTower() {
        mapWidget.releaseMarkers();
    }

    @Override
    public void onClick(View v) {
        switch (v.getId()) {
            case R.id.iv_module_back:
                showHomePage();
                break;
            case R.id.tv_panel_home_page:
                refreshPanelSelected(R.id.tv_panel_home_page);
                break;
            case R.id.ly_ai_flight:
                refreshPanelSelected(R.id.ly_ai_flight);
                break;
            case R.id.tv_ai_task:
                refreshPanelSelected(R.id.tv_ai_task);
                break;
            case R.id.ly_collect_flight:
                refreshPanelSelected(R.id.ly_collect_flight);
                break;
            case R.id.tv_collect_task:
                refreshPanelSelected(R.id.tv_collect_task);
                break;
            case R.id.ly_refined_flight:
                refreshPanelSelected(R.id.ly_refined_flight);
                break;
            case R.id.tv_refined_task:
                refreshPanelSelected(R.id.tv_refined_task);
                break;
            case R.id.tv_tongdao_task:
                refreshPanelSelected(R.id.tv_tongdao_task);
                break;
            case R.id.tv_special_task:
                refreshPanelSelected(R.id.tv_special_task);
                break;
            case R.id.tv_infra_task:
                refreshPanelSelected(R.id.tv_infra_task);
                break;
            case R.id.tv_tree_task:
                refreshPanelSelected(R.id.tv_tree_task);
                break;
            case R.id.iv_create_task:
                showCreateTaskDialog();
                break;
            case R.id.ly_direct_flight:
                if (!ready2MainPage()) {
                    return;
                }
                if (!checkSdcard()) {
                    return;
                }
                App.getInstance().setBoundTaskInfo(null);
                App.getInstance().setChosenTowerPointData(null);
                App.getInstance().setLineTowerTaskData(null);
                gotoMainActivity();
                break;
            case R.id.iv_locate_phone:

                if (mapWidget.getAMap() == null) {
                    return;
                }
                Location phoneLocation = mapWidget.getAMap().getMyLocation();
                if (phoneLocation != null) {
                    mapWidget.getAMap().moveCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition(new LatLng(mapWidget.getAMap().getMyLocation().getLatitude(), mapWidget.getAMap().getMyLocation().getLongitude()), 15, 0, 0)));
                } else {
                    ToastUtils.setResultToToast("定位失败");
                }

                break;
            case R.id.iv_locate_tower:

                if (mapWidget.getAMap() == null) {
                    return;
                }
                if (chosenTowerPointData == null || chosenTowerPointData.isEmpty()) {
                    ToastUtils.setResultToToast("未导入杆塔");
                    return;
                }
                LatLng towerLocation = chosenTowerPointData.get(0).getTowerLatLng();
                if (towerLocation != null) {
                    mapWidget.getAMap().moveCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition(mapWidget.getGdGps(towerLocation), 15, 0, 0)));
                } else {
                    ToastUtils.setResultToToast("杆塔定位失败");
                }

                break;
            case R.id.tv_panel_mission_manage:
                // TODO: 2021/12/7 任务管理
                refreshPanelSelected(R.id.tv_panel_mission_manage);
                break;
            case R.id.tv_panel_flight_path:
                // TODO: 2021/12/7 航线管理
                refreshPanelSelected(R.id.tv_panel_flight_path);
//                startActivity(new Intent(TaskChooseActivity.this, PointFileManageActivity.class));
                break;
            case R.id.tv_panel_photo_preview:
                // TODO: 2021/12/7 照片预览
                refreshPanelSelected(R.id.tv_panel_photo_preview);
                /*if (alert != null && alert.isShowing()) {
                    alert.dismiss();
                }
                alert = new AlertDialog.Builder(TaskChooseActivity.this)
                        .setTitle("请选择图片浏览类型")
                        .setSingleChoiceItems(new String[]{"基建线路", "其它线路"},
                                0, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        if (which == 0) {
                                            startActivity(new Intent(TaskChooseActivity.this, GridLineTaskPhotoManageActivity.class));
                                        } else {
                                            startActivity(new Intent(TaskChooseActivity.this, TaskPhotoManageActivity.class));
                                        }
                                        alert.dismiss();
                                    }
                                }).show();*/
                break;

            case R.id.tv_panel_point_record:
                PointRecordActivity.start(this);
                break;

            case R.id.tv_panel_flight_history:
                // TODO: 2021/12/7 历史轨迹
                refreshPanelSelected(R.id.tv_panel_flight_history);
//                ToastUtils.setResultToToast("开发中，敬请期待");
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        ToastUtils.setResultToToast("请等待重置数据");
                        DbRecordUtil.resetAllUploadRecord();
                        ToastUtils.setResultToToast("重置数据结束，可以重新下载和上传数据了");
                    }
                });
                break;

            case R.id.tv_panel_offline_data:
                refreshPanelSelected(R.id.tv_panel_offline_data);
//                startActivity(new Intent(TaskChooseActivity.this, ManualRecordTowerDataManageFragment.class));
                break;
            case R.id.tv_panel_offline_map:
                refreshPanelSelected(R.id.tv_panel_offline_map);
                startActivity(new Intent(TaskChooseActivity.this, OfflineMapActivity.class));
                break;
            case R.id.tv_panel_data_record:
                // TODO: 2021/12/7 解禁限飞
                refreshPanelSelected(R.id.tv_panel_data_record);
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (flyZoneController == null) {
                            flyZoneController = new FlyZoneController();
                        }
                        try {
                            flyZoneController.unLock(mapWidget.getAMap().getMyLocation().getLatitude(),
                                    mapWidget.getAMap().getMyLocation().getLongitude());
                            ToastUtils.setResultToToast("解禁执行结束");
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                });

                break;
            case R.id.tv_panel_dji_account:
                // TODO: 2021/12/7 大疆账号
                refreshPanelSelected(R.id.tv_panel_dji_account);
                if (!LoginState.LOGGED_IN.equals(UserAccountManager.getInstance().getLoginInfo().getLoginState())) {
                    LoginDJIAccountActivity.start(TaskChooseActivity.this);
                } else {
                    ToastUtils.setResultToToast("DJI账号已登陆");
                }

                break;
            case R.id.tv_panel_fczw_account:
                refreshPanelSelected(R.id.tv_panel_fczw_account);
                UserApiUtil.doLogout(null)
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
                                SharedPreferencesUtil.setSpUser(TaskChooseActivity.this, null);
                                App.getInstance().setLoginUserDetailData(null);
                                startActivity(new Intent(TaskChooseActivity.this, LaunchActivity.class));
                                SharedPreferencesUtil.setObject(TaskChooseActivity.this, "cache_taskData",
                                        null);
                                finish();
                            }

                            @Override
                            public void onNext(String s) {
                                unsubscribe();
                                isLogout = true;
                                Log.i(TAG, "注销成功，退出登录");
                                SharedPreferencesUtil.setSpUser(TaskChooseActivity.this, null);
                                App.getInstance().setLoginUserDetailData(null);
                                startActivity(new Intent(TaskChooseActivity.this, LaunchActivity.class));
                                SharedPreferencesUtil.setObject(TaskChooseActivity.this, "cache_taskData",
                                        null);
                                finish();
                            }
                        });

                break;
            case R.id.iv_panel_expand:
                refreshPanelShow();
                break;
            case R.id.tv_radar_version:
                showRadarVersionsDialog(true);
                break;
            case R.id.tv_algorithm:
                showRadarVersionsDialog(false);
                break;
            case R.id.tv_rc_check_frequency:
                if (!com.fczw.aipatrol.util.ClickHelper.isFastClick(R.id.tv_rc_check_frequency)) {
                    showRcPairingConfirmationDialog();
                }
                break;
            case R.id.tv_manual_update:
                if (!com.fczw.aipatrol.util.ClickHelper.isFastClick(R.id.tv_manual_update)) {
                    openManualUpdatePage();
                }
                break;
            default:
                break;
        }
    }

    private void openManualUpdatePage() {
        String url = "http://127.0.0.1:5000";
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            if (intent.resolveActivity(getPackageManager()) != null) {
                startActivity(intent);
                return;
            }
        } catch (Exception ignored) {
        }
        showManualUpdateInWebView(url);
    }

    private void showManualUpdateInWebView(String url) {
        if (manualUpdateDialog != null && manualUpdateDialog.isShowing()) {
            manualUpdateDialog.dismiss();
        }
        manualUpdateDialog = new Dialog(this);
        manualUpdateDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        manualUpdateDialog.setContentView(R.layout.dialog_manual_update_webview);
        manualUpdateDialog.setCanceledOnTouchOutside(false);
        manualUpdateDialog.setCancelable(false);

        manualUpdateWebView = manualUpdateDialog.findViewById(R.id.webview_manual_update);
        manualUpdateWebView.getSettings().setJavaScriptEnabled(true);
        manualUpdateWebView.getSettings().setDomStorageEnabled(true);
        manualUpdateWebView.getSettings().setLoadWithOverviewMode(true);
        manualUpdateWebView.getSettings().setUseWideViewPort(true);
        manualUpdateWebView.setWebViewClient(new WebViewClient());
        manualUpdateWebView.loadUrl(url);

        Button btnClose = manualUpdateDialog.findViewById(R.id.btn_manual_update_close);
        btnClose.setOnClickListener(v -> {
            if (manualUpdateWebView != null) {
                try {
                    manualUpdateWebView.loadUrl("about:blank");
                    manualUpdateWebView.stopLoading();
                } catch (Exception ignored) {
                }
                manualUpdateWebView.destroy();
                manualUpdateWebView = null;
            }
            manualUpdateDialog.dismiss();
        });
        manualUpdateDialog.show();
        if (manualUpdateDialog.getWindow() != null) {
            DisplayMetrics displayMetrics = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);
            int width = (int) (displayMetrics.widthPixels * 0.9);
            int height = (int) (displayMetrics.heightPixels * 0.98);
            manualUpdateDialog.getWindow().setLayout(width, height);
        }
    }

    private void refreshPanelShow() {
        // 获取 Drawable 资源
        Drawable drawableEnd = ContextCompat.getDrawable(this, R.drawable.selector_arrow_right);
        Drawable drawableStart = ContextCompat.getDrawable(this, R.drawable.selector_task_manage);
        if (tv_panel_home_page.getText().equals("首页")) {
            tv_panel_scene.setVisibility(View.GONE);
            tv_panel_home_page.setText("");
            tv_panel_mission_manage.setText("");
            tv_panel_mission_manage.setCompoundDrawablesRelativeWithIntrinsicBounds(drawableStart, null, null, null);
            tv_ai_task.setText("");
            tv_refined_task.setText("");
            tv_collect_task.setText("");
            tv_tongdao_task.setText("");
            tv_special_task.setText("");
            tv_infra_task.setText("");
            tv_tree_task.setText("");
            tv_panel_flight_path.setText("");
            tv_panel_photo_preview.setText("");
            tv_panel_point_record.setText("");
            tv_panel_flight_history.setText("");
            tv_panel_offline_data.setText("");
            tv_panel_offline_map.setText("");
            tv_panel_data_record.setText("");
            tv_panel_dji_account.setText("");
            tv_panel_fczw_account.setText("");
            setPanelParams((int) getResources().getDimension(R.dimen.uxsdk_54_dp));
        } else {
            tv_panel_scene.setVisibility(View.GONE);
            tv_panel_home_page.setText("首页");
            tv_panel_mission_manage.setText("任务管理");
            tv_panel_mission_manage.setCompoundDrawablesRelativeWithIntrinsicBounds(drawableStart, null, drawableEnd, null);
            tv_ai_task.setText("自适应巡检");
            tv_refined_task.setText("精细化巡检");
            tv_collect_task.setText("智能采点");
            tv_tongdao_task.setText("通道巡检");
            tv_special_task.setText("特殊巡检");
            tv_infra_task.setText("红外巡检");
            tv_tree_task.setText("树障巡检");
            tv_panel_flight_path.setText("航线管理");
            tv_panel_photo_preview.setText("飞行照片");
            tv_panel_point_record.setText("点云报告");
            tv_panel_flight_history.setText("重置任务数据");
            tv_panel_offline_data.setText("离线数据");
            tv_panel_offline_map.setText("离线地图");
            tv_panel_data_record.setText("解禁限飞");
            tv_panel_dji_account.setText("大疆账号");
            tv_panel_fczw_account.setText("退出登录");
            setPanelParams((int) getResources().getDimension(R.dimen.uxsdk_150_dp));
        }
        if (tv_panel_mission_manage.isSelected()) {
            setMapParams(FrameLayout.LayoutParams.MATCH_PARENT);
        }
    }

    private String targetRadarVersion;
    private String targetRadarDownloadUrl;
    private PlRespDeviceInfo currentPlRespDeviceInfo;

    // 显示配对确认对话框
    private void showRcPairingConfirmationDialog() {
        if (alertForCheckFrequency != null && alertForCheckFrequency.isShowing()) {
            alertForCheckFrequency.dismiss();
        }

        dji.sdk.keyvalue.key.DJIKey<dji.sdk.keyvalue.value.remotecontroller.PairingState> pairingStateKey = dji.sdk.keyvalue.key.KeyTools.createKey(dji.sdk.keyvalue.key.RemoteControllerKey.KeyPairingStatus);

        dji.v5.manager.KeyManager.getInstance().getValue(pairingStateKey, new dji.v5.common.callback.CommonCallbacks.CompletionCallbackWithParam<dji.sdk.keyvalue.value.remotecontroller.PairingState>() {
            @Override
            public void onSuccess(dji.sdk.keyvalue.value.remotecontroller.PairingState mPairingState) {
                String messageResId = (mPairingState == dji.sdk.keyvalue.value.remotecontroller.PairingState.PAIRING)     
                        ? "确认要停止对频吗？"
                        : "确认要开始对频吗？";

                alertForCheckFrequency = new android.app.AlertDialog.Builder(TaskChooseActivity.this)
                        .setTitle("请确认")
                        .setMessage(messageResId)
                        .setPositiveButton(R.string.confirm, (dialog, which) ->
                                handlePairingConfirmation(it -> {
                                    ToastUtils.setResultToToast(it);  
                                    return kotlin.Unit.INSTANCE;
                                }))
                        .setNegativeButton(R.string.cancel, (dialog, which) -> dialog.dismiss())
                        .show();
            }

            @Override
            public void onFailure(@androidx.annotation.NonNull dji.v5.common.error.IDJIError error) {
                // 配对状态检查失败
                ToastUtils.setResultToToast("配对状态检查失败 " + error.description());
            }
        });

    }

    public void handlePairingConfirmation(@androidx.annotation.Nullable final kotlin.jvm.functions.Function1<String, kotlin.Unit> callback) {
        if (!dji.v5.manager.SDKManager.getInstance().isRegistered()) {
            return;
        }

        dji.sdk.keyvalue.key.DJIKey<Boolean> isMotorOn = dji.sdk.keyvalue.key.KeyTools.createKey(dji.sdk.keyvalue.key.FlightControllerKey.KeyAreMotorsOn);
        dji.sdk.keyvalue.key.DJIKey<Boolean> connect = dji.sdk.keyvalue.key.KeyTools.createKey(dji.sdk.keyvalue.key.FlightControllerKey.KeyConnection);
        dji.sdk.keyvalue.key.DJIKey<dji.sdk.keyvalue.value.remotecontroller.PairingState> pairingState = dji.sdk.keyvalue.key.KeyTools.createKey(dji.sdk.keyvalue.key.RemoteControllerKey.KeyPairingStatus);

        // 1. 检查连接状态
        dji.v5.manager.KeyManager.getInstance().getValue(connect, new dji.v5.common.callback.CommonCallbacks.CompletionCallbackWithParam<Boolean>() {
            @Override
            public void onSuccess(Boolean mConnect) {
                // 2. 检查电机状态
                checkMotorStatus(mConnect, isMotorOn, pairingState, callback);
            }

            @Override
            public void onFailure(@androidx.annotation.NonNull dji.v5.common.error.IDJIError error) {
                // 连接检查失败
                if (callback != null) {  
                    Log.w(TAG, "连接检查失败 " + error.description());   
                }
                // 检查配对状态
                checkPairingStatus(pairingState, callback);
            }
        });
    }

    private void checkMotorStatus(Boolean mConnect, dji.sdk.keyvalue.key.DJIKey<Boolean> isMotorOn, 
                                  dji.sdk.keyvalue.key.DJIKey<dji.sdk.keyvalue.value.remotecontroller.PairingState> pairingState, kotlin.jvm.functions.Function1<String, kotlin.Unit> callback) {
        dji.v5.manager.KeyManager.getInstance().getValue(isMotorOn, new dji.v5.common.callback.CommonCallbacks.CompletionCallbackWithParam<Boolean>() {
            @Override
            public void onSuccess(Boolean mIsMotorOn) {
                // 3. 检查是否可以配对（电机是否运转）
                if (mConnect && mIsMotorOn) {
                    ToastUtils.setResultToToast("由于电机在运转，无法进行遥控器对频。");
                    return;
                }
                // 4. 检查配对状态
                checkPairingStatus(pairingState, callback);
            }

            @Override
            public void onFailure(@androidx.annotation.NonNull dji.v5.common.error.IDJIError error) {
                // 电机状态检查失败
                if (callback != null) {
                    Log.w(TAG, "电机状态检查失败 " + error.description());
                }
                // 检查配对状态
                checkPairingStatus(pairingState, callback);
            }
        });
    }

    private void checkPairingStatus(dji.sdk.keyvalue.key.DJIKey<dji.sdk.keyvalue.value.remotecontroller.PairingState> pairingState, kotlin.jvm.functions.Function1<String, kotlin.Unit> callback) {
        dji.v5.manager.KeyManager.getInstance().getValue(pairingState, new dji.v5.common.callback.CommonCallbacks.CompletionCallbackWithParam<dji.sdk.keyvalue.value.remotecontroller.PairingState>() {
            @Override
            public void onSuccess(dji.sdk.keyvalue.value.remotecontroller.PairingState mPairingState) {
                // 5. 根据配对状态执行相应操作
                if (mPairingState == dji.sdk.keyvalue.value.remotecontroller.PairingState.PAIRING) {
                    stopPairing().subscribe(createPairingObserver(false, callback));
                } else {
                    startPairing().subscribe(createPairingObserver(true, callback));
                }
            }

            @Override
            public void onFailure(@androidx.annotation.NonNull dji.v5.common.error.IDJIError error) {
                // 配对状态检查失败
                if (callback != null) {
                    callback.invoke("配对状态检查失败 " + error.description());
                }
            }
        });
    }

    private io.reactivex.rxjava3.core.CompletableObserver createPairingObserver(boolean isStartPairing, kotlin.jvm.functions.Function1<String, kotlin.Unit> callback) {
        return new io.reactivex.rxjava3.core.CompletableObserver() {
            @Override
            public void onSubscribe(@androidx.annotation.NonNull io.reactivex.rxjava3.disposables.Disposable d) {
                // 可以在这里添加订阅管理
            }

            @Override
            public void onComplete() {
                Log.w(TAG, "对频状态 " + isStartPairing);
            }

            @Override
            public void onError(@androidx.annotation.NonNull Throwable e) {
                // 配对操作失败
                String errorMessage = e.getMessage();
                ToastUtils.setResultToToast(errorMessage);
                if (callback != null) {
                    String message = isStartPairing ? "开始对频失败 " : " 停止对频失败: ";
                    callback.invoke(message + errorMessage);
                }
            }
        };
    }

    private io.reactivex.rxjava3.core.Completable startPairing() {
        return dji.v5.common.utils.RxUtil.performActionWithOutResult(
                dji.sdk.keyvalue.key.KeyTools.createKey(dji.sdk.keyvalue.key.RemoteControllerKey.KeyRequestPairing)      
        );
    }

    private io.reactivex.rxjava3.core.Completable stopPairing() {
        return dji.v5.common.utils.RxUtil.performActionWithOutResult(
                dji.sdk.keyvalue.key.KeyTools.createKey(dji.sdk.keyvalue.key.RemoteControllerKey.KeyStopPairing)
        );
    }

    private void showRadarVersionsDialog(boolean isRadar) {
        UpgradeApiUtil.checkRadarVersions(this, isRadar, new UpgradeApiUtil.RadarVersionsCheckCallback() {
            @Override
            public void onResult(boolean hasVersions, List<UpdateDataResp.UpdateDetail> versions) {
                if (hasVersions && versions != null && !versions.isEmpty()) {
                    runOnUiThread(() -> {
                        String[] versionNames = new String[versions.size()];
                        for (int i = 0; i < versions.size(); i++) {
                            versionNames[i] = "v" + versions.get(i).version;
                        }

                        new androidx.appcompat.app.AlertDialog.Builder(TaskChooseActivity.this)
                                .setTitle("选择雷达固件版本")
                                .setItems(versionNames, (dialog, which) -> {
                                    UpdateDataResp.UpdateDetail selectedVersion = versions.get(which);
                                    targetRadarVersion = selectedVersion.version;
                                    targetRadarDownloadUrl = selectedVersion.download_url;
                                    showRadarUpdateDialog(isRadar ? currentPlRespDeviceInfo.getVersion() : currentPlRespDeviceInfo.getAlgorithm(), targetRadarVersion, targetRadarDownloadUrl);
                                })
                                .setNegativeButton("取消", null)
                                .show();
                    });
                } else {
                    runOnUiThread(() -> ToastUtils.setResultToToast("未找到可用的雷达固件版本"));
                }
            }

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    ToastUtils.setResultToToast("获取版本列表失败: " + error);
                    Log.e(TAG, "Failed to get radar versions: " + error);
                });
            }
        });
    }

    private void showRadarUpdateDialog(String currentVersion, String targetVersion, String downloadUrl) {
        runOnUiThread(() -> {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("雷达固件升级")
                    .setMessage("检测到新版本雷达固件。\n当前版本: " + currentVersion + "\n最新版本: " + targetVersion + "\n请尽快联系管理员进行升级。")
                    .setPositiveButton("立即升级", (dialog, which) -> {
                        dialog.dismiss();
                        Intent intent = new Intent(TaskChooseActivity.this, RadarUpgradeActivity.class);
                        intent.putExtra(RadarUpgradeActivity.EXTRA_CURRENT_VERSION, currentVersion);
                        intent.putExtra(RadarUpgradeActivity.EXTRA_TARGET_VERSION, targetVersion);
                        intent.putExtra(RadarUpgradeActivity.EXTRA_DOWNLOAD_URL, downloadUrl);
                        startActivity(intent);
                    })
                    .setNegativeButton("稍后", (dialog, which) -> {
                        dialog.dismiss();
                    })
                    .setCancelable(false)
                    .show();
        });
    }

    private boolean ready2MainPage() {
        if (!AiriaDroneController.isSDKManagerInitialized()) {
            ToastUtils.setResultToToast("SDK未初始化完成，请稍后重试！");
            return false;
        }
        if (!BuildConfig.DEBUG && !AiriaDroneController.isAircraftConnect()) {
            ToastUtils.setResultToToast("飞机未连接，请稍后重试！");
            return false;
        }
        return true;
    }

    private boolean checkSdcard() {
        if (BuildConfig.DEBUG) {
            return true;
        }
        /* if (AiriaDroneStatus.getDroneStatus().sdAiriaCameraStorage.remainingSpace < 3 || StorageUtil.getAvailableStorageSpaceInGB() < 3) {
            ToastUtils.setResultToToast("【SD卡未插入】或者【剩余存储空间不足】");
            return false;
        } */
        return true;
    }

    private boolean isTaskUnDone() {
        if (taskInfos.isEmpty()) {
            return false;
        }
        for (TaskInfo taskInfo : taskInfos) {
            if (!taskInfo.isFinished()) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapWidget.onResume();
        connectDjiAircraft();
        startHeartBeat(chosenTask != null ? chosenTask.getTaskNO() : null, AiriaDroneStatus.getDroneStatus().sn, null);
        if (isConnected) {
            updateViewAfterDroneConnectionChange();
        }
        if (chosenTask == null && App.getInstance().getBoundTaskInfo() == null &&
                App.getInstance().getChosenTowerPointData() != null) {
            if (chosenTowerPointData != App.getInstance().getChosenTowerPointData()) {
                chosenTowerPointData.clear();
                chosenTowerPointData.addAll(App.getInstance().getChosenTowerPointData());
            }
        }
        if (chosenTowerPointData != null && chosenTowerPointData.size() > 0) {
            mapWidget.getAMap().moveCamera(CameraUpdateFactory.newLatLngZoom(mapWidget.getGdGps(new LatLng(chosenTowerPointData.get(0).getTowerLatLng().latitude, chosenTowerPointData.get(0).getTowerLatLng().longitude)), 14));
        }
        /*if (chosenTask != null && (tv_refined_task.isSelected() || tv_tongdao_task.isSelected() || tv_special_task.isSelected())) {
            mapWidget.showChosenTaskMapMarkers(chosenTask.getTowerPointDataList());
            updateChosenTowerInfoPanel(true);
        }*/
    }

    @Override
    protected void onPause() {
        super.onPause();
        mapWidget.onPause();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        mapWidget.onLowMemory();
    }

    @Override
    protected void onSaveInstanceState(@NonNull @NotNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mapWidget.onSaveInstanceState(outState);
    }

    private long mLstBackPressHitTime = -1L;

    private boolean needHideFragment = false;

    private boolean isFragmentShow() {
        for (BaseFragment fragment : mFragmentList) {
            if (fragment.isVisible()) {
                return true;
            }
        }
        return false;
    }

    private void hideAllFragment() {
        FragmentTransaction ft = getSupportFragmentManager().beginTransaction();
        for (BaseFragment fragment : mFragmentList) {
            ft.hide(fragment);
        }
        ft.commitAllowingStateLoss();
    }

    @Override
    public void onBackPressed() {
        needHideFragment = isFragmentShow();
        if (needHideFragment) {
            hideAllFragment();
            showHomePage();
        } else {
            long crtTime = System.currentTimeMillis();
            if (crtTime - mLstBackPressHitTime < 2000) {
                super.onBackPressed();
            } else {
                mLstBackPressHitTime = crtTime;
                ToastUtils.setResultToToast("再次滑动退出APP");
            }
        }
    }

    // 按下返回物理按键返回设置当前时间
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
                if (event.getDeviceId() == 8) {
                    needHideFragment = isFragmentShow();
                }
                break;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        PlManager.getInstance().getHeartbeatController().registerPlCodeStatusCallbackSticky(mPlCodeStatusCallback, false);
        PlManager.getInstance().release();
        PlObsDataManager.getInstance().release();
        super.onDestroy();
        if (manualUpdateWebView != null) {
            manualUpdateWebView.destroy();
            manualUpdateWebView = null;
        }
        if (manualUpdateDialog != null && manualUpdateDialog.isShowing()) {
            manualUpdateDialog.dismiss();
        }
        if (alert != null && alert.isShowing()) {
            alert.dismiss();
        }
        UserApiUtil.logout();
        AiriaMediaManager.getInstance().stopUploadPhoto();
        WeatherAndGeocodeSearcher.getInstance().unregister();
        AmapNaviPage.getInstance().exitRouteActivity();
        stopHeartBeat();
        AiriaThreadPoolManager.shutdownThreadPoolNow(downloadService);
        if (customDialog != null && customDialog.isShowing()) {
            customDialog.dismiss();
        }
        if (taskInfos != null) {
            taskInfos.clear();
        }
        if (chosenTowerPointData != null) {
            chosenTowerPointData.clear();
        }
        if (chosenTask != null) {
            chosenTask.clearCache();
        }
        if (rcv_dialog_download_result_list != null) {
            rcv_dialog_download_result_list.removeAllViews();
        }
        rcv_dialog_download_result_list = null;

        if (recycleView_mission_detail != null) {
            recycleView_mission_detail.removeAllViews();
        }
        recycleView_mission_detail = null;

        taskInfoListAdapter = null;
        towerChoseAdapter = null;
        Log.i(TAG, " onDestroy 解绑任务 " + chosenTask);
        chosenTask = null;
        App.getInstance().resetCache();
        if (mapWidget != null) {
            if (mapWidget.getAMap() != null) {
                mapWidget.getAMap().clear();
            }
            mapWidget.releaseMarkers();
            mapWidget.onDestroy();
        }
        Log.appenderFlush();
        //Log.appenderClose();
        AiriaThreadPoolManager.shutdown();
        AiriaDroneController.destroy();

        if (!isLogout) {
            LocationUtils.removeLocationUpdatesListener();
            App.getInstance().taskActivityAlive = false;
            if (!App.getInstance().mainActivityAlive) {
                Log.appenderFlush();
                Log.appenderClose();
                System.exit(0);
            }
        }
    }

    @Override
    public void onWeatherLiveSearched(LocalWeatherLiveResult localWeatherLiveResult, int i) {

    }

    @Override
    public void onWeatherForecastSearched(LocalWeatherForecastResult localWeatherForecastResult, int i) {

    }
}