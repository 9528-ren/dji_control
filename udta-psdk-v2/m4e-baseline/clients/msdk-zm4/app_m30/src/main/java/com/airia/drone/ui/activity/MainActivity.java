package com.airia.drone.ui.activity;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.Instrumentation;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Message;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ToggleButton;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.constraintlayout.widget.ConstraintSet;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import com.airia.drone.BuildConfig;
import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.callback.CameraCallback;
import com.airia.drone.callback.DroneActionCallback;
import com.airia.drone.callback.EmptyCompletionCallbackWithParam;
import com.airia.drone.callback.StreamStatusCallback;
import com.airia.drone.callback.WaypointMissionCallback;
import com.airia.drone.core.AiriaAircraft;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDetectUtil;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaMediaManager;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.data.AiriaRcStickMoveData;
import com.airia.drone.data.PARData;
import com.airia.drone.data_process.OperationMessage;
import com.airia.drone.data_process.RecordMessage;
import com.airia.drone.map.MaicroAMapWidget;
import com.airia.drone.map.MapData;
import com.airia.drone.openGL.PcGLSurfaceView;
import com.airia.drone.payload.core.DynamicFloatArray;
import com.airia.drone.payload.core.PlHeartbeatController;
import com.airia.drone.payload.core.PlManager;
import com.airia.drone.payload.core.PlObsDataManager;
import com.airia.drone.payload.core.PlReader;
import com.airia.drone.payload.data.AiriaCMDType;
import com.airia.drone.payload.data.PlError;
import com.airia.drone.payload.data.PlReqBagControlInfo;
import com.airia.drone.payload.data.PlReqChannelModeling;
import com.airia.drone.payload.data.PlReqDaoxianInfoDetect;
import com.airia.drone.payload.data.PlReqDaoxianModeling;
import com.airia.drone.payload.data.PlReqExtractDaoxian;
import com.airia.drone.payload.data.PlReqFileControl;
import com.airia.drone.payload.data.PlReqLineInfo;
import com.airia.drone.payload.data.PlReqLogLineInfo;
import com.airia.drone.payload.data.PlReqLogTowerInfo;
import com.airia.drone.payload.data.PlReqObsInfoDetect;
import com.airia.drone.payload.data.PlReqPathSafety;
import com.airia.drone.payload.data.PlReqPayloadControlInfo;
import com.airia.drone.payload.data.PlReqPcBroadcastDetect;
import com.airia.drone.payload.data.PlReqSlamInfoDetect;
import com.airia.drone.payload.data.PlReqTowerInfoDetect;
import com.airia.drone.payload.data.PlReqWpControl;
import com.airia.drone.payload.data.PlRespDaoxianInfo;
import com.airia.drone.payload.data.PlRespDeviceInfo;
import com.airia.drone.payload.data.PlRespFileControl;
import com.airia.drone.payload.data.PlRespLogLineInfo;
import com.airia.drone.payload.data.PlRespLogTowerInfo;
import com.airia.drone.payload.data.PlRespReportListInfo;
import com.airia.drone.payload.data.PlRespTowerInfo;
import com.airia.drone.payload.obs.PlObsDataCallback;
import com.airia.drone.payload.obs.data.ObsData;
import com.airia.drone.payload.page.PDFReadActivity;
import com.airia.drone.payload.view.AltLineChart;
import com.airia.drone.payload.view.PlDaoxianInfoWidget;
import com.airia.drone.payload.view.PlObsOverviewView;
import com.airia.drone.payload.view.PlObsView;
import com.airia.drone.payload.view.PlShootPointWidget;
import com.airia.drone.payload.view.PlStatusWidget1;
import com.airia.drone.payload.view.PlTowerInfoWidget;
import com.airia.drone.payload.view.data.PlShootPointInfo;
import com.airia.drone.smart_collect_point.TempUtil;
import com.airia.drone.ui.aitask.dialog.AiTowerRecordDialog;
import com.airia.drone.ui.aitask.dialog.ConfirmTerrainTypeDialog;
import com.airia.drone.ui.aitask.dialog.DownToShootSheBeiDialog;
import com.airia.drone.ui.aitask.dialog.JiJianAINavigationDialog;
import com.airia.drone.ui.aitask.dialog.KuaiXunAINavigationDialog;
import com.airia.drone.ui.aitask.dialog.PeiWangAINavigationDialog;
import com.airia.drone.ui.aitask.dialog.PeiWangRecordTreeBarrierDialog;
import com.airia.drone.ui.aitask.dialog.PeiWangTreeObstaclesAINavigationDialog;
import com.airia.drone.ui.dialog.CheckTowerNameDialog;
import com.airia.drone.ui.dialog.ChooseDirectionDialog;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.CustomOperationDarkDialog;
import com.airia.drone.ui.dialog.KuaiXunSideShotSettingDialog;
import com.airia.drone.ui.dialog.LiveStreamSettingNewDialog;
import com.airia.drone.ui.dialog.ParamChooseLineDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.airia.drone.ui.directflight.dialog.SelectAllFlightPathDialog;
import com.airia.drone.ui.finddrone.LocationFragment;
import com.airia.drone.ui.finddrone.RightMenuFragment;
import com.airia.drone.ui.finddrone.calback.FindDroneCallback;
import com.airia.drone.ui.fragment.BaseFragment;
import com.airia.drone.ui.fragment.RtkMaicroFragment;
import com.airia.drone.ui.fragment.photo.TaskPhotoManageFragment;
import com.airia.drone.ui.fragment.settings.BatterySettingsFragment;
import com.airia.drone.ui.fragment.settings.FlightSettingsFragment;
import com.airia.drone.ui.fragment.settings.GeneralSettingsFragment;
import com.airia.drone.ui.fragment.settings.GimbalSettingsFragment;
import com.airia.drone.ui.fragment.settings.HDSettingsFragment;
import com.airia.drone.ui.fragment.settings.LiveStreamSettingsFragment;
import com.airia.drone.ui.fragment.settings.RemoteSettingsFragment;
import com.airia.drone.ui.fragment.settings.VisionSettingsFragment;
import com.airia.drone.ui.jingxihua.dialog.ChooseFlyWaypointsDialog;
import com.airia.drone.ui.jingxihua.dialog.MissionDialog;
import com.airia.drone.ui.view.AINavInfoView;
import com.airia.drone.ui.view.AITowerInfoView;
import com.airia.drone.ui.view.MultiTrackingView;
import com.airia.drone.ui.view.ResizeAnimation;
import com.airia.drone.ui.view.TongDaoAlarmView;
import com.airia.drone.videopro.ScreenEncodeManager;
import com.airia.drone.videopro.ScreenStreamUtils;
import com.airia.drone.videopro.StreamUtils;
import com.alibaba.fastjson.JSON;
import com.amap.api.maps.model.LatLng;
import com.amap.api.maps.model.Marker;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.AutoPilotUxCallback;
import com.fczw.aipatrol.autopilot.DirectionControlUxCallback;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.TowerType;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerAttrBean;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.autopilot.peiwang.paylaod.PlInteractCallback;
import com.fczw.aipatrol.autopilot.peiwang.view.PeiwangDirectionControlView;
import com.fczw.aipatrol.autopilot.peiwang.view.PeiwangTowerConfirmDialog;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerSideShootSetting;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunNavHandler;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunTaskManager;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;
import com.fczw.aipatrol.data.DJI_MSDK_BUG_LIST;
import com.fczw.aipatrol.data.LineTowerPhotoInfo;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.PhotoFolderTaskInfo;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.PreviewImageTimeAndIndexData;
import com.fczw.aipatrol.data.STData;
import com.fczw.aipatrol.data.ShotPointPack;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.data.TongDaoAlarmData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.MaicroWorkState;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.db.TaskFinishRecord;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AIPhotoRecorder;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.AudioPlayer;
import com.fczw.aipatrol.util.BitmapUtil;
import com.fczw.aipatrol.util.CheckUserUtil;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LocationUtils;
import com.fczw.aipatrol.util.MaicroTowerPointAndPhotoRecorder;
import com.fczw.aipatrol.util.NetWorkSpeedUtils;
import com.fczw.aipatrol.util.NotificationMsg;
import com.fczw.aipatrol.util.NotificationMsgPanel;
import com.fczw.aipatrol.util.SensorAlertManager;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.TowerFileParser;
import com.fczw.aipatrol.wp.PointRecorder;
import com.fczw.aipatrol.wp.WayPointKit;
import com.fczw.authchecklib.CheckClient;
import com.google.gson.Gson;
import com.tencent.mars.xlog.Log;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import org.opencv.android.OpenCVLoader;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import cn.maicro.util.ResultConvertUtil;
import dji.sdk.keyvalue.key.FlightControllerKey;
import dji.sdk.keyvalue.key.KeyTools;
import dji.sdk.keyvalue.value.camera.CameraType;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.camera.LiveViewSourceCameraType;
import dji.sdk.keyvalue.value.camera.PhotoRatio;
import dji.sdk.keyvalue.value.common.CameraLensType;
import dji.sdk.keyvalue.value.common.ComponentIndexType;
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection;
import dji.sdk.keyvalue.value.flightcontroller.FCFlightMode;
import dji.sdk.keyvalue.value.flightcontroller.GoHomeState;
import dji.sdk.keyvalue.value.flightcontroller.LowBatteryRTHInfo;
import dji.sdk.keyvalue.value.flightcontroller.RemoteControllerFlightMode;
import dji.sdk.keyvalue.value.product.ProductType;
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution;
import dji.v5.common.utils.GpsUtils;
import dji.v5.common.video.channel.VideoChannelType;
import dji.v5.common.video.interfaces.IVideoChannel;
import dji.v5.common.video.interfaces.VideoChannelStateChangeListener;
import dji.v5.manager.KeyManager;
import dji.v5.manager.aircraft.lte.LTELinkType;
import dji.v5.manager.datacenter.MediaDataCenter;
import dji.v5.manager.interfaces.ICameraStreamManager;
import dji.v5.utils.common.JsonUtil;
import dji.v5.utils.common.LogUtils;
import dji.v5.ux.cameracore.widget.autoexposurelock.AutoExposureLockWidget;
import dji.v5.ux.cameracore.widget.cameracontrols.CameraControlsWidget;
import dji.v5.ux.cameracore.widget.cameracontrols.exposuresettings.ExposureSettingsPanel;
import dji.v5.ux.cameracore.widget.cameracontrols.lenscontrol.LensControlWidget;
import dji.v5.ux.cameracore.widget.focusexposureswitch.FocusExposureSwitchWidget;
import dji.v5.ux.cameracore.widget.focusmode.FocusModeWidget;
import dji.v5.ux.cameracore.widget.fpvinteraction.FPVInteractionWidget;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;
import dji.v5.ux.cameracore.widget.fpvinteraction.TouchTargetListener;
import dji.v5.ux.core.base.SchedulerProvider;
import dji.v5.ux.core.extension.ViewExtensions;
import dji.v5.ux.core.panel.systemstatus.SystemStatusListPanelWidget;
import dji.v5.ux.core.ui.hsi.HSIPerceptionLayer;
import dji.v5.ux.core.ui.hsi.HSIView;
import dji.v5.ux.core.ui.setting.fragment.RtkMenuFragment;
import dji.v5.ux.core.util.CameraUtil;
import dji.v5.ux.core.util.CommonUtils;
import dji.v5.ux.core.util.DataProcessor;
import dji.v5.ux.core.widget.battery.BatteryWidget;
import dji.v5.ux.core.widget.flightmode.FlightModeWidget;
import dji.v5.ux.core.widget.fpv.FPVWidget;
import dji.v5.ux.core.widget.gpssignal.GpsSignalWidget;
import dji.v5.ux.core.widget.hsi.HorizontalSituationIndicatorWidget;
import dji.v5.ux.core.widget.hsi.PrimaryFlightDisplayWidget;
import dji.v5.ux.core.widget.remotecontrollersignal.RemoteControllerSignalWidget;
import dji.v5.ux.core.widget.simulator.SimulatorIndicatorWidget;
import dji.v5.ux.core.widget.systemstatus.SystemStatusWidget;
import dji.v5.ux.core.widget.videosignal.VideoSignalWidget;
import dji.v5.ux.thermalCamera.CameraThermalPanelWidget;
import dji.v5.ux.thermaldata.ThermalDataOperation;
import dji.v5.ux.training.simulatorcontrol.SimulatorControlWidget;
import dji.v5.ux.visualcamera.CameraVisiblePanelWidget;
import dji.v5.ux.visualcamera.zoom.FocalZoomWidget;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import kotlin.text.Charsets;

@RequiresApi(api = Build.VERSION_CODES.N)
public class MainActivity extends BaseActivity implements View.OnClickListener {

    private NotificationMsgPanel notificationMsgPanel;
    private SensorAlertManager sensorAlertManager;
    private AltLineChart main_alt_line_chart;
    private PlStatusWidget1 main_pl_status_widget1;
    private ToggleButton main_test_view;
    private PlShootPointWidget main_payload_shoot_point;
    private PlTowerInfoWidget main_payload_tower_info;
    private PlDaoxianInfoWidget main_payload_daoxian_info;
    private TextView main_payload_tower_info_des;
    private PlObsView main_payload_obs_view;
    private PlObsOverviewView main_payload_obs_overview;
    private PcGLSurfaceView main_point_cloud_preview;
    /* 飞行前检查状态栏 */
    private SystemStatusWidget preFlightStatusWidget;
    /* 模拟器状态栏 */
    private SimulatorIndicatorWidget widget_simulator_indicator;
    /*飞行模式状态栏 */
    private FlightModeWidget mFlightWidget;
    /* 当前RTK定位信息状态栏 */
    private GpsSignalWidget gpsSignalWidget;
    /* 遥控器状态栏 */
    private RemoteControllerSignalWidget mRemoteWidget;
    /* 图传状态栏 */
    private VideoSignalWidget mVideoWidget;
    /* 电池状态栏 */
    private BatteryWidget mBatteryWidget;
    /**
     * 飞机的姿态指示器
     */
    protected HorizontalSituationIndicatorWidget horizontalSituationIndicatorWidget;
    private ConstraintLayout fpvWidget_container;
    private FPVWidget primaryFpvWidget;
    private FPVInteractionWidget fpvInteractionWidget;
    private FPVWidget secondaryFPVWidget;
    private VideoChannelStateChangeListener primaryChannelStateListener = null;
    private VideoChannelStateChangeListener secondaryChannelStateListener = null;
    /* 系统状态列表 */
    private SystemStatusListPanelWidget systemStatusListPanelWidget;
    protected SimulatorControlWidget simulatorControlWidget;
    /* 变焦/广角/红外 切换控件  */
    protected LensControlWidget lensControlWidget;
    /* 红外相机设置 */
    protected CameraThermalPanelWidget cameraThermalPanelWidget;
    /* 相机参数显示 */
    protected CameraVisiblePanelWidget visualCameraPanel;
    /* AE lock点击切换控件 */
    protected AutoExposureLockWidget autoExposureLockWidget;
    /* 自动/手动变焦点击切换控件 */
    protected FocusModeWidget focusModeWidget;

    protected FocalZoomWidget focalZoomWidget;

    /* 聚焦/调光点击切换控件 */
    protected FocusExposureSwitchWidget focusExposureSwitchWidget;
    /* camera设置菜单 */
    protected CameraControlsWidget cameraControlsWidget;
    protected ExposureSettingsPanel exposureSettingsPanel;
    protected PrimaryFlightDisplayWidget pfvFlightDisplayWidget;
    //    private RTKWidget rtkStatusPanel;
    private CompositeDisposable compositeDisposable;
    private final DataProcessor<CameraSource> cameraSourceProcessor
            = DataProcessor.create(new CameraSource(ComponentIndexType.UNKNOWN, CameraLensType.UNKNOWN));
    private HSIView hsiView;
    private PeiwangDirectionControlView peiwangDirectionControl;

    private long pausedTime = 0;
    private AlertDialog alert;
    public TextView tv_live_stream, tv_simulate, tv_record_frame, tv_load_waypoints, tv_target_recognition, tv_record_point, tv_record_point_cloud, tv_record_bag, tv_ai_nav_go, tv_ai_nav_go_pause, tv_manual_add_point, tv_manual_collect_tower;
    private ViewGroup ly_info;
    private TextView tv_drone_status, tv_ai_found_device_result, tv_rtmp_status, tv_info_expand, tv_current_time, tv_app_version, tv_record_standard;
    boolean isRecordFrameTestUser = CheckUserUtil.isTest(App.getInstance().getLoginUserDetailData() != null ?
            App.getInstance().getLoginUserDetailData().account : null);
    private ImageView iv_photo_preview;
    private long pointHoverTimeForRectify = 0;
    private AiTowerRecordDialog aiTowerRecordDialog;
    private DownToShootSheBeiDialog downToShootSheBeiDialog;
    private KuaiXunSideShotSettingDialog kuaiXunSideShotSettingDialog;
    private MissionDialog missionCustomDialog;
    private boolean rectify_enable = false, ai_ae_enable = false, useNpu = false,
            spot_check = false, record_video = false, auto_rtl = false, defect_enable = false, isPd = false,
            need_thermal = false;
    private int allowZoomTimes = 0;
    private boolean testAI = false && BuildConfig.DEBUG;
    private boolean testAE = false && BuildConfig.DEBUG;
    private boolean testAEResearch = false && BuildConfig.DEBUG;
    private boolean testDetour = false && BuildConfig.DEBUG;
    private boolean testSavePicture = false && BuildConfig.DEBUG;
    // 对比辅助拍照前后的照片效果，意味着一个点位需要拍两张照片
    private boolean testAIContrast = false;
    private int AIPhotoCount = 0;
    private int ev_step = 0;
    private BlockingQueue<TaskDataBean> shotTaskDataBeanQueue = new LinkedBlockingQueue<>();


    private boolean hideTimeAndRelations = false;
    private long startSavePictureTime = 0;
    private Instrumentation inst = null;
    private int xOffset = 0;
    private float dstXoffset = 0;
    private boolean isXoffsetCorrect = false;
    private int tailSafePointCount = 0;

    private LiveStreamSettingNewDialog mLiveStreamSettingNewDialog;
    private ChooseDirectionDialog chooseDirectionDialog;

    private long missionStartTime = 0;
    private long missionEndTime = 0;

    private long[] mdeAddress = {0};

    private AtomicBoolean overPitch = new AtomicBoolean(false),
            overYaw = new AtomicBoolean(false);
    private int rightCount = 0;

    private StringBuilder stringBuilder = new StringBuilder(),
            aiRectifyResultStringBuilder = new StringBuilder();

    private Boolean obstacleAvoidanceEnabled = null;
    private boolean rtkFinalCheck = false;
    private Boolean simulateOn = null;
    private Double groundAlt = null;
    private int targetX, targetY;
    private AtomicBoolean isDownloadingAfterShot = new AtomicBoolean(false);

    private boolean useAe = true;
    private boolean useEv = false;

    private PointSimpleData preRecordPoint;
    private List<PointSimpleData> recordPoints = new ArrayList<>();
    private AtomicBoolean forceStop = new AtomicBoolean(false), forceStopInit = new AtomicBoolean(false);
    private AtomicBoolean isPointRecording = new AtomicBoolean(false),
            isRectifyEnding = new AtomicBoolean(false),
            isAEFixed = new AtomicBoolean(false),
            isRectifying = new AtomicBoolean(false);
    private StringBuilder rectifyStringBuilder = new StringBuilder();
    private long aiRectifyUpdateTime = 0;
    private AtomicBoolean rectifyInited = new AtomicBoolean(false);

    public boolean ai_navgoing = false;
    private List<Result> aiRectifyResults = new ArrayList<>(),
            aiRectifyCacheResults = new ArrayList<>();
    private boolean missionNotAllowed = false;
    private AtomicBoolean isLoadingWayPoints = new AtomicBoolean(false);

    private ExecutorService executorServiceForRectify;
    private ExecutorService refreshStatusService;
    private ExecutorService recordStatusService;
    private ExecutorService downloadAfterShotService;
    private ExecutorService reportStatusService;
    private ExecutorService detourService;
    private ExecutorService obstracleDistanceWatchService;

    private ConcurrentLinkedDeque<MultiTrackingView> multiTrackingViewList = new ConcurrentLinkedDeque<>();

    private boolean isFaceRecognition;

    private boolean isInRecordTask = false;

    private final String TAG = "Patrol@" + getClass().getSimpleName();
    private final String TAG_2 = "Patrol_XXX_@" + getClass().getSimpleName();
    private final String TAG_3 = "ManualHelp_@" + getClass().getSimpleName();
    private final String TAG_AI = "Patrol@AI@" + getClass().getSimpleName();

    private List<TowerPointData> chosenTowerPointDatas = new ArrayList<>();
    private List<TowerPointData> wpChosenTowerPointDatas = new ArrayList<>();
    private List<TowerPointData> recordChosenTowerPointDatas = new ArrayList<>();
    private boolean[] chooseTowers;
    private TaskInfo bindTaskInfo;
    private boolean inCloudTask = true;

    private boolean needAnZoomPhoto = false;
    private boolean needAnWidePhoto = false;
    private boolean needAnInfraPhoto = false;
    private boolean needAnSuperPhoto = false;
    private List<PointSimpleData> chosenPoints = new ArrayList<>();

    private int windowWidth = 0, windowHeight = 0;
    private AtomicBoolean isInRecordingScreen = new AtomicBoolean(false);
    private boolean isCheckingMissionProgress = false;
    private long frameCount = 0;

    private TaskFinishRecord tmpTaskFinishRecord;

    //每一架次飞行的截图存放位置和拍过的照片index的记录，需要注意，一个任务可能需要多个架次才能飞完
    private PreviewImageTimeAndIndexData currentPreviewImageTimeAndIndexData;

    private List<TaskDataBean> totalTaskDataBean;
    private List<TaskDataBean> aiRecordTaskDataBeanList = new ArrayList<>();

    private int currentTaskShootCount = 0;
    /**
     * 配网AI自适应的当前拍照数量
     */
    private int currentPeiWangTaskShootCount = 0;

    private List<TaskDataBean> finishTaskDataBeanList = new ArrayList<>();

    private String downloadDescription = "0/0", uploadDescription = "0/0";

    private TaskDataBean currentTaskDataBean, cachePreTaskDataBean;

    private TaskDataBean preTaskDataBean;

    private String currentShootSnapPath = App.getInstance().getRecordPointPhotoPreviewFolderPath();

    private String currentShootSnapFolder = null;

    private final String currentRecordPictureTotalFolderPath = Environment.getExternalStorageDirectory().getPath() + "/fczw/aipatrol/recordScreen/";
    private String currentRecordPictureTmpFolderPath;

    private boolean useRtk() {
        return AiriaDroneStatus.getDroneStatus().isRTKEnabled;
    }

    private ImageView mBtnSettings, mBtnSettingsClose, mBtnFlightMode, mBtnVision, mBtnRemote,
            mBtnHD, mBtnSmartBattery, mBtnGimbal, mBtnRTK, mBtnGeneralSettings;
    private ConstraintLayout mLySettings;
    public boolean mIsSettingsPanelOpen = false;
    private Fragment mFlightSettingsFragment, mVisionSettingsFragment, mRemoteSettingsFragment, mHDSettingsFragment,
            mBatterySettingsFragment, mGimbalSettingsFragment, mRTKSettingsFragment, mGeneralSettingsFragment, mRtkMaicroFragment;
    public BaseFragment mLiveStreamSettingsFragment;
    public TextView mSettingsName, tv_thermal_zoom_together;
    public ImageView mBtnBack;

    private int width = AiProvider.getINSTANCE().getBitmapWH().width, height = AiProvider.getINSTANCE().getBitmapWH().height;
    private double yawAngleW = 74.1;
    private double pitchAngleW = 56.7;
    private String currentMissionId = "";

    private TowerPointData currentTowerPointData = null;

    private WayPointKit wayPointKit = WayPointKit.Companion.getInstance();

    private int widgetHeight;
    private int widgetWidth;
    private int widgetRightMargin;
    private int widgetBottomMargin;

    private int[] currentObstacleDistances = new int[6];
    private int[] lastObstacleDistances = new int[6];
    private AtomicBoolean isDetouring = new AtomicBoolean(false);
    private boolean isWpDetouring = false;
    private boolean isWpFinish2Detouring = false;

    private int currentPointZoomInCount = 0;
    private double currentPointLastMaxScale = 0;

    private long gridLinePhotoEndTime = 0;
    private String gridLinePreviewPhotoPath = null;

    public LineTowerTaskData getCurrentLineTowerTaskData() {
        return currentLineTowerTaskData;
    }

    private LineTowerTaskData currentLineTowerTaskData = new LineTowerTaskData();

    private PlRespDeviceInfo plRespDeviceInfo = new PlRespDeviceInfo();

    private String aiNavGoStagePrefix;

    MediaProjectionManager mediaProjectionManager;
    private boolean isInitMediaProjection = false;
    private static final int REQUEST_CODE_MEDIA_PROJECTION = 1001;
    private String stream_phone_addr;
    private int stream_zip;
    private boolean isRecordFrame = false;

    private PointRecorder pointRecorder = PointRecorder.getInstance();

    //记录线路杆塔信息，用于保存照片记录
    private List<LineTowerPhotoInfo> lineTowerPhotoInfoList = new ArrayList<>();

    private SelectAllFlightPathDialog selectAllFlightPathDialog;
    public PeiWangAINavigationDialog peiWangAINavigationDialog;
    private JiJianAINavigationDialog jiJianAINavigationDialog;
    private KuaiXunAINavigationDialog kuaiXunAINavigationDialog;
    private PeiwangTowerConfirmDialog peiwangTowerConfirmDialog;
    private PeiWangTreeObstaclesAINavigationDialog peiWangTreeObstaclesAINavigationDialog;
    private RelativeLayout ly_back, ly_work_state;
    private ImageView iv_work_state;
    private TextView tv_flight_title, tv_work_state, tv_chosen_tower_info;
    public int maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_IDLE.state;
    private CustomOperationDarkDialog unFinishTaskBackDialog, stopAiOptDialog;
    private boolean isMapMini = true;
    private MaicroAMapWidget mapWidget;
    private ImageView fpv_enlarge, amap_enlarge, iv_info_expand, tongdao_info_expand;
    private ImageView iv_vision_front, iv_vision_back, iv_vision_left, iv_vision_right;
    private ConstraintLayout ly_widget_secondary_fpv, ly_fpv_Operation, ly_fpv_dji, root_view;
    private ConstraintLayout cl_main_content, cl_map_view, cl_main_point_cloud, cl_fpv_holder;
    private boolean isMapFullScreen = false;
    private boolean isPointCloudFullScreen = false;
    private ViewGroup ll_drone_top_bar;
    private TextView tv_drone_location;
    private Button btn_mark_start_point;
    private TextView tv_distance_from_start;
    private boolean isAltitudeEnabled = false;
    private double markLat = Double.NaN;
    private double markLng = Double.NaN;
    private double markAlt = 0;
    private boolean isStartPointMarked = false;
    private AINavInfoView aiNavInfoView;
    private AITowerInfoView aiTowerInfoView;
    private CheckTowerNameDialog checkTowerNameDialog;
    private List<TongDaoAlarmData> tongDaoAlarmDataList = new ArrayList<>();
    private TongDaoAlarmView tongDaoAlarmView;
    private String currentTongDaoAlarmTmpFolderPath;
    private boolean isTongDaoTask = false;
    private int lastTongDaoCount = 0;
    private boolean isNavGoDialogShow = false;
    private AtomicBoolean isUpdateTowerFile = new AtomicBoolean(false);

    private ImageButton btn_find_drone;

    private Button btn_render_html;
    private WebView webView;

    private final StreamStatusCallback streamStatusCallback = (stream_addr, stream_phone_addr, stream_zip, stream_switch) -> {
        Log.i(TAG, "onStreamChange stream_addr :" + stream_addr + ";stream_phone_addr:" + stream_phone_addr + ";stream_zip:" + stream_zip + ";stream_switch:" + stream_switch);
        if (SharedPreferencesUtil.getIsActivePushStream(this)) {
            Log.i(TAG, "onStreamChange 开启了主动推流，所以不做拉流的开关响应");
            return;
        }
        if (!StreamUtils.getInstance().getIsStream()) {
            if (SharedPreferencesUtil.getSpEnableStream(this)) {
                if (stream_addr != null && !stream_addr.isEmpty()) {
                    StreamUtils.getInstance().setIsStream(true);
                    StreamUtils.getInstance().connect(stream_addr, stream_zip);
                }
            }
        } else {
            if (stream_addr == null || stream_addr.isEmpty()) {
                StreamUtils.getInstance().setIsStream(false);
                StreamUtils.getInstance().release();
            }
        }
        if (!ScreenStreamUtils.getInstance().getIsStream()) {
            if (SharedPreferencesUtil.getSpEnableStream(this)) {
                if (stream_phone_addr != null && !stream_phone_addr.isEmpty()) {
                    if (!isInitMediaProjection) {
                        isInitMediaProjection = true;
                        this.stream_phone_addr = stream_phone_addr;
                        this.stream_zip = stream_zip;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                Intent captureIntent = mediaProjectionManager.createScreenCaptureIntent();
                                startActivityForResult(captureIntent, REQUEST_CODE_MEDIA_PROJECTION);
                            }
                        });
                    } else {
                        if (ScreenStreamUtils.getInstance().initStream(this.screenStreamLiveChangeListener)) {
                            ScreenStreamUtils.getInstance().setIsStream(true);
                            ScreenStreamUtils.getInstance().connect(stream_phone_addr, stream_zip);
                        }
                    }
                }
            }
        } else {
            if (stream_phone_addr == null || stream_phone_addr.isEmpty()) {
                ScreenStreamUtils.getInstance().setIsStream(false);
                ScreenStreamUtils.getInstance().release();
            }
        }
    };

    private void testManualHelp() {
        setCanTouchTarget(true, new TouchTargetListener() {
            @Override
            public void onTouchTarget(float xProportion, float yProportion) {
                Log.i(TAG_3, " onTouchTarget xp=" + xProportion + ",yp=" + yProportion);
            }

            @Override
            public void onRectDraw(float startXp, float startYp, float endXp, float endYp, float slopDegree) {
                Log.i(TAG_3, " onRectDraw startXp=" + startXp + ",startYp=" + startYp + ",endXp=" + endXp + ",endYp=" + endYp);
            }

            @Override
            public void onSectionLocked(double startXp, double startYp, double endXp, double endYp) {
                Log.i(TAG_3, " onSectionLocked startXp=" + startXp + ",startYp=" + startYp + ",endXp=" + endXp + ",endYp=" + endYp);
            }

            @Override
            public void onDrawTargetPath(double pathLength, double slopDegree) {
                Log.i(TAG_3, " onDrawTargetPath pathLength=" + pathLength + ",slopDegree=" + slopDegree);
            }

            @Override
            public void onTouchStart() {

            }
        });
        if (alert != null && alert.isShowing()) {
            alert.dismiss();
        }

        String[] strings = new String[ManualHelpType.totalManualHelpTypes.length];
        for (int i = 0; i < ManualHelpType.totalManualHelpTypes.length; i++) {
            strings[i] = ManualHelpType.totalManualHelpTypes[i].description;
        }
        alert = new AlertDialog.Builder(MainActivity.this)
                .setSingleChoiceItems(strings, -1, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        handleManualTypeSet(ManualHelpType.totalManualHelpTypes[which]);
                        if (ManualHelpType.totalManualHelpTypes[which] == ManualHelpType.MakeSection) {
                            showSectionRectForSectionChoose(new RectF(0.3f, 0.3f, 0.7f, 0.7f));
                        }
                        alert.dismiss();
                    }
                })
                .setCancelable(false)
                .show();
    }

    public void setCanTouchTarget(boolean canTouchTarget, TouchTargetListener touchTargetListener) {
        Log.i(TAG, "当前设置辅助触摸交互功能：" + (canTouchTarget ? "启用" : "停用"));
        if (fpvInteractionWidget != null) {
            fpvInteractionWidget.setCanTouchTarget(canTouchTarget);
        }
        if (fpvInteractionWidget != null) {
            fpvInteractionWidget.setTouchTargetListener(touchTargetListener);
        }
    }

    public void handleManualTypeSet(ManualHelpType manualHelpType) {
        Log.i(TAG, "当前阶段启用了辅助类型" + manualHelpType);
        if (fpvInteractionWidget != null) {
            fpvInteractionWidget.resetManualHelpFlag();
            fpvInteractionWidget.setManualHelpType(manualHelpType);
        }
    }

    public void showSectionRectForSectionChoose(RectF rectFInProportion) {
        Log.i(TAG, "当前阶段显示了区域选择比例框" + rectFInProportion);
        if (fpvInteractionWidget != null) {
            fpvInteractionWidget.showSectionRect(rectFInProportion);
        }
    }

    public void handleAiResults(List<Result> resultList, int[] needed_labels, boolean needArrow, int width, int height, String stagePrefix) {
        handleAiResults(resultList, needed_labels, needArrow, width, height, stagePrefix, true);
    }

    public void handleAiResults(List<Result> originalResultList, int[] needed_labels, boolean needArrow, int width, int height, String stagePrefix, boolean need_Draw_AI) {
        if (!ai_navgoing && !PointRecorder.getInstance().isInRecordMode()) {
            return;
        }
        if (originalResultList == null) {
            return;
        }
        List<Result> resultList = new ArrayList<>(originalResultList);
        if (needArrow) {
            List<RectF> arrows = null;
            if (resultList != null && !resultList.isEmpty()) {
                for (Result result : resultList) {
                    if (result.iskeyPoint && result.slopArrow != null && result.slopArrow.isValid()) {
                        if (arrows == null) {
                            arrows = new ArrayList<>();
                        }
                        arrows.add(new RectF(result.slopArrow.startX,
                                result.slopArrow.startY,
                                result.slopArrow.endX, result.slopArrow.endY));
                        Log.i(TAG, "箭头 " + result);
                    }
                }
            }
            primaryFpvWidget.updateArrows(arrows);
            if (arrows != null) {
                try {
                    Thread.sleep(400);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        aiRectifyCacheResults.clear();
        if (resultList != null && !resultList.isEmpty()) {
            aiRectifyCacheResults.addAll(resultList);
        }
        aiNavGoStagePrefix = stagePrefix;
        if (PeiWangNavHandler.getInstance().isShootTowerDevice()) {
            try {
                if (resultList != null) {
                    resultList.removeIf(new Predicate<Result>() {
                        @Override
                        public boolean test(Result result) {
                            return result == null || !ResultConvertUtil.isTowerDevice(result);
                        }
                    });
                }
            } catch (Exception e) {
                Log.printErrStackTrace(TAG, e, "移除无异常的非设备框");
            }
        }
        if (need_Draw_AI) {
            try {
                if (resultList != null) {
                    resultList.removeIf(new Predicate<Result>() {
                        @Override
                        public boolean test(Result result) {
                            return result == null || (result.label == 2 && result.subLabel < 1);
                        }
                    });
                }
            } catch (Exception e) {
                Log.printErrStackTrace(TAG, e, "移除无异常的绝缘子框");
            }
            updateMultiTrackingView(resultList, needed_labels, width, height);
        } else {
            updateMultiTrackingView(null, null, width, height);
        }
    }

    public void showDownToShootNoDialog(PeiWangNavSetting peiWangNavSetting, double downHeight) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (downToShootSheBeiDialog != null && downToShootSheBeiDialog.isShowing()) {
                    downToShootSheBeiDialog.dismiss();
                }


                DisplayMetrics displayMetrics = getResources().getDisplayMetrics();
                int windowsWidth = displayMetrics.widthPixels;
                int windowsHeight = displayMetrics.heightPixels;

                downToShootSheBeiDialog = new DownToShootSheBeiDialog(MainActivity.this,
                        (int) (0.7 * windowsWidth), (int) (0.4 * windowsHeight), new onDialogButtonClickCallback() {
                    @Override
                    public void onPositiveClick() {
                        Log.i(TAG, "塔号牌拍照策略已确定 1 ");
                        peiWangNavSetting.setDownToShootNo(1);
                    }

                    @Override
                    public void onNegativeClick() {
                        Log.i(TAG, "塔号牌拍照策略已确定 0 ");
                        peiWangNavSetting.setDownToShootNo(0);
                    }

                });
                downToShootSheBeiDialog.updateContent("下降拍塔号牌确认", String.format("是否允许下降 %.1f 米拍摄塔号牌", downHeight), "下降拍摄", "不下降");
                downToShootSheBeiDialog.show();
            }
        });
    }

    private ConfirmTerrainTypeDialog confirmTerrainTypeDialog;

    public void showConfirmTerrainTypeDialog(PeiWangNavSetting peiWangNavSetting) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (confirmTerrainTypeDialog != null && confirmTerrainTypeDialog.isShowing()) {
                    confirmTerrainTypeDialog.dismiss();
                }

                DisplayMetrics displayMetrics = getResources().getDisplayMetrics();
                int windowsWidth = displayMetrics.widthPixels;
                int windowsHeight = displayMetrics.heightPixels;

                confirmTerrainTypeDialog = new ConfirmTerrainTypeDialog(MainActivity.this,
                        (int) (0.7 * windowsWidth), (int) (0.45 * windowsHeight), new ConfirmTerrainTypeDialog.onConfirmTerrainTypeCallback() {
                    @Override
                    public void onConfirmTerrainType(int terrainType) {
                        Log.i(TAG, "地势类型确认 " + terrainType);
                        peiWangNavSetting.setTerrainType(terrainType);
                    }

                });
                confirmTerrainTypeDialog.show();
            }
        });
    }

    private static class CameraSource {
        ComponentIndexType devicePosition;
        CameraLensType lensType;

        public CameraSource(ComponentIndexType devicePosition, CameraLensType lensType) {
            this.devicePosition = devicePosition;
            this.lensType = lensType;
        }
    }

    private long plLstClickTime = -1L;

    /**
     * 避免pl指令连续点击
     */
    private boolean canPlClick() {
        long currentTimeMillis = System.currentTimeMillis();
        if (currentTimeMillis - plLstClickTime > 1_000L) {
            plLstClickTime = currentTimeMillis;
            return true;
        }
        return false;
    }

    @SuppressLint("MissingInflatedId")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        disableAutoFill();
        App.getInstance().mainActivityAlive = true;
        setContentView(R.layout.activity_main);
        Log.i("地图操作", "初始化");
        MapData.can_add_marker = false;
        OpenCVLoader.initDebug();
        //禁止息屏
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dji.v5.ux.sdk.ToastUtils.INSTANCE.init(this);
        widgetWidth = (int) getResources().getDimension(R.dimen.uxsdk_189_dp);
        widgetHeight = (int) getResources().getDimension(R.dimen.uxsdk_113_dp);
        widgetRightMargin = (int) getResources().getDimension(R.dimen.uxsdk_5_dp);
        widgetBottomMargin = (int) getResources().getDimension(R.dimen.uxsdk_3_dp);
        mapWidget = findViewById(R.id.maicro_amap_widget);
        mapWidget.onCreate(savedInstanceState);
        mapWidget.initAMap(this, true);
        mapWidget.moveCamera();
        mapWidget.setOnMarkerClickCallback(new MaicroAMapWidget.onMarkerClickCallback() {
            @Override
            public void onMarkerClick(Marker marker, boolean isSelect) {
                for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                    if (chosenTowerPointDatas.get(i).getTowerName().equals(marker.getTitle()) && chosenTowerPointDatas.get(i).getLineName().equals(marker.getSnippet())) {
                        chooseTowers[i] = isSelect;
                    }
                }
                StringBuilder stringBuilder = new StringBuilder();
                stringBuilder.append("选中杆塔：\n");
                for (int i = 0; i < chooseTowers.length; i++) {
                    if (chooseTowers[i]) {
                        tv_chosen_tower_info.setVisibility(View.VISIBLE);
                        stringBuilder.append(chosenTowerPointDatas.get(i).getLineName()).append(chosenTowerPointDatas.get(i).getTowerName()).append("\n");
                    }
                }
                Log.i(TAG, "onMarkerClick " + stringBuilder);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tv_chosen_tower_info.setText(stringBuilder.toString());
                    }
                });
            }
        });
        initTaskInfo();
        initCustomWidgets();
        //initNotificationMsgTest();
        notificationMsgPanel = findViewById(R.id.main_notification_msg_panel);
        ToastUtils.setNotificationMsgPanel(notificationMsgPanel);
        /*sensorAlertManager = SensorAlertManager.getInstance();
        sensorAlertManager.init(this, notificationMsgPanel);*/
        initDjiWidgets();
        initClickListener();
        initSettings(savedInstanceState);
        setShootCallbackAndDroneActionCallback();
        addC2Listener();

        if (AiriaDroneController.isAircraftConnect()) {
            startUpdateStatus(360);
            recordMessage();
            startUpdateObstracleDistance(100);
            startReportStatus(6_000);
            startHeartBeat(bindTaskInfo != null ? bindTaskInfo.getTaskNO() : null,
                    AiriaDroneStatus.getDroneStatus().sn, streamStatusCallback);
        }
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(6000);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                    return;
                }
                try {
                    /*if (AiriaDroneStatus.getDroneStatus().supportThermal) {
                        AiriaCamera.setPhotoSaveType(true, LiveViewSourceCameraType.INFRARED_CAMERA);
                        if (LocationUtils.rightInChina(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude)) {
                            AiriaCamera.setFitThermalPalette(AiriaDroneStatus.getDroneStatus().longitude, AiriaDroneStatus.getDroneStatus().latitude);
                        } else {
                            AiriaCamera.setFitThermalPalette(mapWidget.currentRemoteLatLng.longitude, mapWidget.currentRemoteLatLng.latitude);
                        }
                    }*/
                    AiriaCamera.setShootModeAsync();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });

        //接收任务相关信息回调，以便做出处理
        wayPointKit.setWaypointMissionCallback(waypointMissionCallback);

        EventBus.getDefault().register(this);
        AiriaRcButtonController.listenRcButtonDown();
        AiriaRcButtonController.listenGunLunOperation();
        AiriaRcButtonController.listenPauseButtonDown();
        StreamUtils.getInstance().initStream(primaryFpvWidget, streamLiveChangeListener);
        mediaProjectionManager = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        ScreenStreamUtils.getInstance().setMediaProjectionManager(mediaProjectionManager);

        fetchInitValue();
        if (bindTaskInfo == null && App.isPdNoPopDemo) {
            tv_ai_nav_go.performClick();
            setAllBtnGone();
        }

        findViewById(R.id.main_payload_tower_info_detect).setOnClickListener(v -> {
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(50, 30, 50, 30);

            // 创建迭帧数量输入框
            EditText lineNameInput = new EditText(this);
            lineNameInput.setHint("请输入迭帧数量");
            // 仅允许输入数字
            lineNameInput.setInputType(InputType.TYPE_CLASS_NUMBER);
            lineNameInput.setSingleLine(true);
            lineNameInput.setText("1");
            layout.addView(lineNameInput);


            ToggleButton toggle = new ToggleButton(this);
            toggle.setChecked(false);
            toggle.setTextOn("开");
            toggle.setTextOff("关");
            layout.addView(toggle);


            new AlertDialog.Builder(this)
                    .setTitle("杆塔检测设置")
                    .setView(layout)
                    .setPositiveButton("确认", (dialog, which) -> {
                        if (lineNameInput.getText().toString().trim().length() == 0) {
                            ToastUtils.setResultToToast("请输入迭帧数量");
                            return;
                        }
                        int plTowerInfoFrameNum = Integer.parseInt(lineNameInput.getText().toString().trim());
                        if (plTowerInfoFrameNum < 1) {
                            ToastUtils.setResultToToast("迭帧数量必须大于0");
                            return;
                        }

                        boolean open = toggle.isChecked();
                        PlReqTowerInfoDetect plReqTowerInfoDetect = PlReqTowerInfoDetect.build(open ? 1 : 0, plTowerInfoFrameNum);

                        String content = JSON.toJSONString(plReqTowerInfoDetect);
                        PlManager.getInstance().send(AiriaCMDType.CMD_100.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                            @Override
                            public Unit invoke(PlError plError) {
                                return null;
                            }
                        }, null);
                    })
                    .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                    .show();
        });
        findViewById(R.id.main_payload_daoxian_info_detect).setOnClickListener(v -> {
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(50, 30, 50, 30);

            // 创建迭帧数量输入框
            EditText lineNameInput = new EditText(this);
            lineNameInput.setHint("请输入迭帧数量");
            // 仅允许输入数字
            lineNameInput.setInputType(InputType.TYPE_CLASS_NUMBER);
            lineNameInput.setSingleLine(true);
            lineNameInput.setText("1");
            layout.addView(lineNameInput);


            ToggleButton toggle = new ToggleButton(this);
            toggle.setChecked(false);
            toggle.setTextOn("开");
            toggle.setTextOff("关");
            layout.addView(toggle);


            new AlertDialog.Builder(this)
                    .setTitle("导线检测设置")
                    .setView(layout)
                    .setPositiveButton("确认", (dialog, which) -> {
                        if (lineNameInput.getText().toString().trim().length() == 0) {
                            ToastUtils.setResultToToast("请输入迭帧数量");
                            return;
                        }
                        int plLineInfoFrameNum = Integer.parseInt(lineNameInput.getText().toString().trim());
                        if (plLineInfoFrameNum < 1) {
                            ToastUtils.setResultToToast("迭帧数量必须大于0");
                            return;
                        }

                        boolean open = toggle.isChecked();
                        PlReqDaoxianInfoDetect plReqDaoxianInfoDetect = PlReqDaoxianInfoDetect.build(open ? 1 : 0, plLineInfoFrameNum);

                        String content = JSON.toJSONString(plReqDaoxianInfoDetect);
                        PlManager.getInstance().send(AiriaCMDType.CMD_104.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                            @Override
                            public Unit invoke(PlError plError) {
                                return null;
                            }
                        }, null);
                    })
                    .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                    .show();
        });
        findViewById(R.id.main_payload_set_tower_info).setOnClickListener(v -> {
            // slam建模：建模+提导线
            showSlamDialog(false, false, true);
        });
        findViewById(R.id.main_payload_obs_info_detect).setOnClickListener(v -> {
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(50, 30, 50, 30);

            ToggleButton toggle = new ToggleButton(this);
            toggle.setChecked(false);
            toggle.setTextOn("开");
            toggle.setTextOff("关");
            layout.addView(toggle);

            new AlertDialog.Builder(this)
                    .setTitle("obs检测控制")
                    .setView(layout)
                    .setPositiveButton("确认", (dialog, which) -> {
                        boolean open = toggle.isChecked();

                        PlReqObsInfoDetect item = PlReqObsInfoDetect.build(open ? 1 : 0);
                        String content = JSON.toJSONString(item);
                        PlManager.getInstance().send(AiriaCMDType.CMD_103.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                            @Override
                            public Unit invoke(PlError plError) {
                                return null;
                            }
                        }, null);
                    })
                    .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                    .show();
        });
        findViewById(R.id.main_payload_pc_broadcast).setOnClickListener(v -> {
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(50, 30, 50, 30);

            ToggleButton toggle = new ToggleButton(this);
            toggle.setChecked(false);
            toggle.setTextOn("开");
            toggle.setTextOff("关");
            layout.addView(toggle);

            new AlertDialog.Builder(this)
                    .setTitle("点云广播控制")
                    .setView(layout)
                    .setPositiveButton("确认", (dialog, which) -> {
                        boolean open = toggle.isChecked();

                        PlReqPcBroadcastDetect item = PlReqPcBroadcastDetect.build(open ? 1 : 0);
                        String content = JSON.toJSONString(item);
                        PlManager.getInstance().send(AiriaCMDType.CMD_800.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                            @Override
                            public Unit invoke(PlError plError) {
                                return null;
                            }
                        }, null);
                    })
                    .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                    .show();
        });
        findViewById(R.id.main_payload_control).setOnClickListener(v -> {
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(50, 30, 50, 30);

            ToggleButton toggle = new ToggleButton(this);
            toggle.setTextOn("开");
            toggle.setTextOff("关");
            layout.addView(toggle);

            // 创建线路名称输入框
            EditText lineNameInput = new EditText(this);
            lineNameInput.setHint("请输入线路名称，形如10kVxxx线");
            lineNameInput.setSingleLine(true);
            String lineName = String.format("10kV%s线", DateOrTimeFormatUtil.getSlamLineTimeTmp(System.currentTimeMillis()));
            lineNameInput.setText(lineName);
            layout.addView(lineNameInput);

            toggle.setChecked(false);

            new AlertDialog.Builder(this)
                    .setTitle("盒子飞行控制")
                    .setView(layout)
                    .setPositiveButton("确认", (dialog, which) -> {
                        String plTowerInfoLIneName = null;

                        boolean open = toggle.isChecked();
                        plTowerInfoLIneName = lineNameInput.getText().toString().trim();
                        if (TextUtils.isEmpty(plTowerInfoLIneName)) {
                            ToastUtils.setResultToToast("请先设置线路名称");
                            return;
                        }
                        PlReqPayloadControlInfo item = new PlReqPayloadControlInfo();
                        item.setType(open ? 1 : 0);
                        item.setLine_name(plTowerInfoLIneName);
                        String content = JSON.toJSONString(item);
                        Log.e("payload_control_send content:", content);
                        PlManager.getInstance().send(AiriaCMDType.CMD_1000.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                            @Override
                            public Unit invoke(PlError plError) {
                                Log.e("payload_control_error", plError.getDescription());
                                return null;
                            }
                        }, new Function1<String, Unit>() {
                            @Override
                            public Unit invoke(String s) {
                                Log.e("payload_control_success", s);
                                return null;
                            }
                        });
                    })
                    .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                    .show();
        });
        findViewById(R.id.main_payload_connect_mop).setOnClickListener(v -> {
            //AiriaFlightController.INSTANCE.resumeWriteConnect(true);
            PlManager.getInstance().connect();
        });
        findViewById(R.id.main_payload_disconnect_mop).setOnClickListener(v -> {
            PlManager.getInstance().disconnect();
        });
        findViewById(R.id.main_payload_daoxian_modeling1).setOnClickListener(v -> {
            if (mTestPathSafetyDialog == null) {
                LinearLayout view = new LinearLayout(this);
                view.setOrientation(LinearLayout.VERTICAL);
                view.setPadding(50, 30, 50, 30);
                EditText startLat = new EditText(this);
                startLat.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                startLat.setHint("起始点纬度");
                view.addView(startLat);
                EditText startLng = new EditText(this);
                startLng.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                startLng.setHint("起始点经度");
                view.addView(startLng);
                EditText startAlt = new EditText(this);
                startAlt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                startAlt.setHint("起始点高度");
                view.addView(startAlt);

                EditText endLat = new EditText(this);
                endLat.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                endLat.setHint("结束点纬度");
                view.addView(endLat);
                EditText endLng = new EditText(this);
                endLng.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                endLng.setHint("结束点经度");
                view.addView(endLng);
                EditText endAlt = new EditText(this);
                endAlt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                endAlt.setHint("结束点高度");
                view.addView(endAlt);

                mTestPathSafetyDialog = new AlertDialog.Builder(this)
                        .setView(view)
                        .setPositiveButton("确认", (dialog, which) -> {
                            /*String startLatDes = ((EditText) view.getChildAt(0)).getText().toString();
                            String startLngDes = ((EditText) view.getChildAt(1)).getText().toString();
                            String startAltDes = ((EditText) view.getChildAt(2)).getText().toString();
                            String endLatDes = ((EditText) view.getChildAt(3)).getText().toString();
                            String endLngDes = ((EditText) view.getChildAt(4)).getText().toString();
                            String endAltDes = ((EditText) view.getChildAt(5)).getText().toString();
                            if (startLatDes.isEmpty() || startLngDes.isEmpty() || startAltDes.isEmpty() || endLatDes.isEmpty() || endLngDes.isEmpty() || endAltDes.isEmpty()) {
                                ToastUtils.setResultToToast("请输入完整信息");
                                return;
                            }*/


                            double[] posArray = {32.027873, 118.917936, 24.96, 32.027841, 118.917973, 24.96,
                                    32.027904, 118.917974, 24.96,
                                    32.027905, 118.917899, 24.96};
                            int[] pathArray = {0, 1, 1, 2};
                            PlReqPathSafety item = PlReqPathSafety.build(posArray, pathArray,
                                    0.8, 3.0,
                                    2.0, -0.8,
                                    new double[]{32.123456, 118.123456, 24.96,
                                            32.654321, 118.654321, 20.96,
                                            31.123456, 117.123456, 14.96,
                                            31.654321, 117.654321, 10.96});

                            String content = JSON.toJSONString(item);
                            PlManager.getInstance().send(AiriaCMDType.CMD_300.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                                @Override
                                public Unit invoke(PlError plError) {
                                    return null;
                                }
                            }, null);
                        })
                        .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                        .create();
            }

            mTestPathSafetyDialog.show();
        });
        findViewById(R.id.main_payload_daoxian_modeling2).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }

            double[] posArray = {32.027873, 118.917936, 24.96, 32.027841, 118.917973, 24.96,
                    32.027904, 118.917974, 24.96,
                    32.027905, 118.917899, 24.96};
            int[] pathArray = {0, 1, 1, 2};
            PlReqPathSafety item = PlReqPathSafety.build(posArray, pathArray,
                    0.8, 3.0,
                    2.0, -0.8,
                    new double[]{32.123456, 118.123456, 24.96,
                            32.654321, 118.654321, 20.96,
                            31.123456, 117.123456, 14.96,
                            31.654321, 117.654321, 10.96});
            String content = JSON.toJSONString(item);
            PlManager.getInstance().send(AiriaCMDType.CMD_300.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                @Override
                public Unit invoke(PlError plError) {
                    return null;
                }
            }, null);
        });
        findViewById(R.id.main_payload_download_report).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }
            if (!canPlClick()) {
                return;
            }
            PlManager.getInstance().send(AiriaCMDType.CMD_203.CMDType, "EMPTY".getBytes(Charsets.UTF_8),
                    plError -> {
                        if (plError != PlError.SUC) {
                            ToastUtils.setResultToToast(plError.getDescription());
                        }
                        return null;
                    }, s -> {
                        PlRespReportListInfo plRespReportList = JSON.parseObject(s, PlRespReportListInfo.class);
                        if (plRespReportList != null && plRespReportList.getReports() != null) {
                            List<PlRespReportListInfo.PlRespReportItem> reports = plRespReportList.getReports();
                            if (reports.size() < 1) {
                                ToastUtils.setResultToToast("没有报告");
                                return null;
                            }
                            String[] nameArray = new String[reports.size()];
                            for (int i = 0; i < reports.size(); i++) {
                                nameArray[i] = reports.get(i).getName();
                            }
                            runOnUiThread(() -> {
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("报告列表")
                                        .setItems(nameArray, (dialog, which) -> {
                                            if (!plReady(false)) {
                                                return;
                                            }
                                            PlReqFileControl plReqFileControl = new PlReqFileControl();
                                            plReqFileControl.setType(PlReqFileControl.FILE_TYPE_REPORT);
                                            plReqFileControl.setCmd(PlReqFileControl.CMD_START_DOWNLOAD);
                                            plReqFileControl.setParam(5);
                                            plReqFileControl.setFilename(/*"report_test/10kV13测试线_#2-#3_15.pdf"*/nameArray[which]);
                                            String content = JSON.toJSONString(plReqFileControl);
                                            PlManager.getInstance().send(AiriaCMDType.CMD_201.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                                                @Override
                                                public Unit invoke(PlError plError) {
                                                    return null;
                                                }
                                            }, null);
                                            ToastUtils.setResultToToast("开始下载，预计时长10s");
                                        })
                                        .create()
                                        .show();
                            });
                        } else {
                            ToastUtils.setResultToToast("没有报告");
                        }
                        return null;
                    });
        });
        findViewById(R.id.main_payload_download_aar).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }
            if (!canPlClick()) {
                return;
            }
            PlReqLineInfo plReqLineInfo = PlReqLineInfo.buildDef();
            String reqContent = JSON.toJSONString(plReqLineInfo);
            PlManager.getInstance().send(AiriaCMDType.CMD_203.CMDType, reqContent.getBytes(Charsets.UTF_8),
                    plError -> {
                        if (plError != PlError.SUC) {
                            ToastUtils.setResultToToast(plError.getDescription());
                        }
                        return null;
                    }, s -> {
                        PlRespReportListInfo plRespReportList = JSON.parseObject(s, PlRespReportListInfo.class);
                        if (plRespReportList != null && plRespReportList.getReports() != null) {
                            List<PlRespReportListInfo.PlRespReportItem> reports = plRespReportList.getReports();
                            if (reports.size() < 1) {
                                ToastUtils.setResultToToast("没有线路");
                                return null;
                            }
                            String[] nameArray = new String[reports.size()];
                            for (int i = 0; i < reports.size(); i++) {
                                nameArray[i] = reports.get(i).getName();
                            }
                            runOnUiThread(() -> {
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("线路列表")
                                        .setItems(nameArray, (dialog, which) -> {
                                            if (!plReady(false)) {
                                                return;
                                            }
                                            PlReqFileControl plReqFileControl = new PlReqFileControl();
                                            plReqFileControl.setType(PlReqFileControl.FILE_TYPE_AAR);
                                            plReqFileControl.setCmd(PlReqFileControl.CMD_START_DOWNLOAD);
                                            plReqFileControl.setParam(5);
                                            plReqFileControl.setFilename(/*"report_test/10kV13测试线_#2-#3_15.pdf"*/nameArray[which]);
                                            String content = JSON.toJSONString(plReqFileControl);
                                            PlManager.getInstance().send(
                                                    AiriaCMDType.CMD_201.CMDType,
                                                    content.getBytes(Charsets.UTF_8),
                                                    plError -> {
                                                        if (plError == PlError.SUC) {
                                                        } else {
                                                            ToastUtils.setResultToToast("下载失败: " + plError.getDescription());
                                                        }
                                                        return null;
                                                    },
                                                    p1 -> {
                                                        // {"err_code":0,"filename":"10kV创研路27线_#008","task_code":1}
                                                        PlRespFileControl resp = JSON.parseObject(p1, PlRespFileControl.class);
                                                        int errorCode = resp.getErr_code();
                                                        if (errorCode == 0) {
                                                            ToastUtils.setResultToToast("开始下载");
                                                        } else {
                                                            final String errorDes;
                                                            switch (errorCode) {
                                                                case 1:
                                                                    errorDes = "未连接数据线";
                                                                    break;
                                                                case 2:
                                                                    errorDes = "文件不存在";
                                                                    break;
                                                                case 3:
                                                                    errorDes = "下载中，请勿重复点击";
                                                                    break;
                                                                default:
                                                                    errorDes = "未知原因";
                                                                    break;
                                                            }
                                                            ToastUtils.setResultToToast(String.format("下载失败(%s): %s", errorCode, errorDes));
                                                        }
                                                        return null;
                                                    }
                                            );
                                        })
                                        .create()
                                        .show();
                            });
                        } else {
                            ToastUtils.setResultToToast("没有线路");
                        }
                        return null;
                    });
        });
        findViewById(R.id.main_payload_generate_report).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }
            if (!canPlClick()) {
                return;
            }

            PlManager.getInstance().send(AiriaCMDType.CMD_203.CMDType, "EMPTY".getBytes(Charsets.UTF_8),
                    plError -> {
                        if (plError != PlError.SUC) {
                            ToastUtils.setResultToToast(plError.getDescription());
                        }
                        return null;
                    }, s -> {
                        PlRespReportListInfo plRespReportList = JSON.parseObject(s, PlRespReportListInfo.class);
                        if (plRespReportList != null && plRespReportList.getReports() != null) {
                            List<PlRespReportListInfo.PlRespReportItem> reports = plRespReportList.getReports();
                            if (reports.size() < 1) {
                                ToastUtils.setResultToToast("没有报告");
                                return null;
                            }
                            String[] nameArray = new String[reports.size()];
                            for (int i = 0; i < reports.size(); i++) {
                                nameArray[i] = reports.get(i).getName();
                            }
                            runOnUiThread(() -> {
                                boolean[] checkedItems = new boolean[nameArray.length];
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("选择杆塔")
                                        .setMultiChoiceItems(nameArray, checkedItems, (dialog, which, isChecked) -> {
                                            checkedItems[which] = isChecked;
                                        })
                                        .setPositiveButton("确定", (dialog, which) -> {
                                            StringBuilder selectedFiles = new StringBuilder();
                                            for (int i = 0; i < nameArray.length; i++) {
                                                if (checkedItems[i]) {
                                                    if (selectedFiles.length() > 0) {
                                                        selectedFiles.append(",");
                                                    }
                                                    selectedFiles.append(nameArray[i]);
                                                }
                                            }
                                            if (selectedFiles.length() > 0) {
                                                if (!plReady(false)) {
                                                    return;
                                                }
                                                PlReqFileControl plReqFileControl = new PlReqFileControl();
                                                plReqFileControl.setType(PlReqFileControl.FILE_TYPE_REPORT);
                                                plReqFileControl.setCmd(PlReqFileControl.CMD_START_DOWNLOAD);
                                                plReqFileControl.setParam(5);
                                                plReqFileControl.setFilename(selectedFiles.toString());
                                                String content = JSON.toJSONString(plReqFileControl);

                                                PlManager.getInstance().send(
                                                        AiriaCMDType.CMD_201.CMDType,
                                                        content.getBytes(Charsets.UTF_8),
                                                        null,
                                                        plError -> null
                                                );
                                                ToastUtils.setResultToToast("开始生成，预计时长20s");
                                            } else {
                                                ToastUtils.setResultToToast("请至少选择一个杆塔");
                                            }
                                        })
                                        .setNegativeButton("取消", null)
                                        .create()
                                        .show();
                            });
                        } else {
                            ToastUtils.setResultToToast("没有报告");
                        }
                        return null;
                    });
        });
        findViewById(R.id.main_payload_download_pc).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }
            if (!canPlClick()) {
                return;
            }
            PlManager.getInstance().send(AiriaCMDType.CMD_203.CMDType, "EMPTY".getBytes(Charsets.UTF_8),
                    plError -> {
                        if (plError != PlError.SUC) {
                            ToastUtils.setResultToToast(plError.getDescription());
                        }
                        return null;
                    }, s -> {
                        PlRespReportListInfo plRespReportList = JSON.parseObject(s, PlRespReportListInfo.class);
                        if (plRespReportList != null && plRespReportList.getReports() != null) {
                            List<PlRespReportListInfo.PlRespReportItem> reports = plRespReportList.getReports();
                            if (reports.size() < 1) {
                                ToastUtils.setResultToToast("没有点云文件");
                                return null;
                            }
                            String[] nameArray = new String[reports.size()];
                            for (int i = 0; i < reports.size(); i++) {
                                nameArray[i] = reports.get(i).getName();
                            }
                            runOnUiThread(() -> {
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("点云文件列表")
                                        .setItems(nameArray, (dialog, which) -> {
                                            if (!plReady(false)) {
                                                return;
                                            }
                                            PlReqFileControl plReqFileControl = new PlReqFileControl();
                                            plReqFileControl.setType(PlReqFileControl.FILE_TYPE_POINT_CLOUD);
                                            plReqFileControl.setCmd(PlReqFileControl.CMD_START_DOWNLOAD);
                                            plReqFileControl.setParam(5);
                                            plReqFileControl.setFilename(/*"report_test/10kV13测试线_#2-#3_15.pdf"*/nameArray[which]);
                                            String content = JSON.toJSONString(plReqFileControl);
                                            PlManager.getInstance().send(AiriaCMDType.CMD_201.CMDType, content.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                                                @Override
                                                public Unit invoke(PlError plError) {
                                                    return null;
                                                }
                                            }, null);
                                            ToastUtils.setResultToToast("开始下载，预计时长20s");
                                        })
                                        .create()
                                        .show();
                            });
                        } else {
                            ToastUtils.setResultToToast("没有点云文件");
                        }
                        return null;
                    });
        });
        findViewById(R.id.main_payload_wp_upload).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }
            String demoWpFilePath = "/storage/emulated/0/wp_demo.json";
            File demoWpFile = new File(demoWpFilePath);
            if (demoWpFile.exists()) {
                String content = FileUtil.readContentFromFile(demoWpFile);
                if (!TextUtils.isEmpty(content)) {
                    PlManager.getInstance().send(AiriaCMDType.CMD_501.CMDType, content.getBytes(Charsets.UTF_8), null, null);
                } else {
                    ToastUtils.setResultToToast("航迹文件内容为空，路径: /sdcard/wp_demo.json");
                }
            } else {
                ToastUtils.setResultToToast("航迹文件不存在，路径: /sdcard/wp_demo.json");
            }
        });
        findViewById(R.id.main_payload_wp_start).setOnClickListener(v -> {
            if (!plReady()) {
                return;
            }
            String content = JSON.toJSONString(PlReqWpControl.build(PlReqWpControl.CMD_START_MISSION));
            PlManager.getInstance().send(AiriaCMDType.CMD_502.CMDType, content.getBytes(Charsets.UTF_8), plError -> null, null);
        });
        findViewById(R.id.main_payload_wp_start).setOnLongClickListener(v -> {
            if (!plReady(false)) {
                return true;
            }
            String content = JSON.toJSONString(PlReqWpControl.build(PlReqWpControl.CMD_START_MISSION));
            PlManager.getInstance().send(AiriaCMDType.CMD_502.CMDType, content.getBytes(Charsets.UTF_8), plError -> null, null);
            return true;
        });
        findViewById(R.id.main_payload_wp_stop).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }
            String content = JSON.toJSONString(PlReqWpControl.build(PlReqWpControl.CMD_STOP_MISSION));
            PlManager.getInstance().send(AiriaCMDType.CMD_502.CMDType, content.getBytes(Charsets.UTF_8), plError -> null, null);
        });
        findViewById(R.id.main_payload_wp_pause).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }
            String content = JSON.toJSONString(PlReqWpControl.build(PlReqWpControl.CMD_PAUSE_MISSION));
            PlManager.getInstance().send(AiriaCMDType.CMD_502.CMDType, content.getBytes(Charsets.UTF_8), plError -> null, null);
        });
        findViewById(R.id.main_payload_wp_resume).setOnClickListener(v -> {
            if (!plReady()) {
                return;
            }
            String content = JSON.toJSONString(PlReqWpControl.build(PlReqWpControl.CMD_RESUME_MISSION));
            PlManager.getInstance().send(AiriaCMDType.CMD_502.CMDType, content.getBytes(Charsets.UTF_8), plError -> null, null);
        });
        findViewById(R.id.main_payload_wp_resume).setOnLongClickListener(v -> {
            if (!plReady(false)) {
                return true;
            }
            String content = JSON.toJSONString(PlReqWpControl.build(PlReqWpControl.CMD_RESUME_MISSION));
            PlManager.getInstance().send(AiriaCMDType.CMD_502.CMDType, content.getBytes(Charsets.UTF_8), plError -> null, null);
            return true;
        });
        findViewById(R.id.main_payload_bag_control).setOnClickListener(v -> {
            // // slam建模：录制bag+fake建模
            showSlamDialog(true, true, false);
        });
        findViewById(R.id.main_payload_daoxian_detect).setOnClickListener(v -> {
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(50, 30, 50, 30);

            // 创建线路名称输入框
            EditText lineNameInput = new EditText(this);
            lineNameInput.setHint("请输入线路名称，形如10kVxxx线");
            lineNameInput.setSingleLine(true);
            String lineName = String.format("10kV%s线", DateOrTimeFormatUtil.getSlamLineTimeTmp(System.currentTimeMillis()));
            lineNameInput.setText(lineName);
            layout.addView(lineNameInput);

            // 创建杆塔号输入框
            EditText towerNameInput = new EditText(this);
            towerNameInput.setHint("请输入杆塔号，形如#001_#002");
            towerNameInput.setSingleLine(true);
            towerNameInput.setText("#001_#002");
            layout.addView(towerNameInput);

            AlertDialog bagDialog = new AlertDialog.Builder(this)
                    .setTitle("导线提取")
                    .setView(layout)
                    .setPositiveButton("确认", (dialog, which) -> {
                        String plTowerInfo = null;

                        String plTowerInfoLIneName = lineNameInput.getText().toString().trim();
                        String plTowerInfoTowerName = towerNameInput.getText().toString().trim();
                        plTowerInfo = String.format("%s_%s", plTowerInfoLIneName, plTowerInfoTowerName);
                        Log.i(TAG, "sendExtractDaoxian plTowerInfo: %s", plTowerInfo);

                        if (TextUtils.isEmpty(plTowerInfo)) {
                            ToastUtils.setResultToToast("请先设置线路名称和杆塔号");
                            return;
                        }

                        PlReqExtractDaoxian extractDaoxian = new PlReqExtractDaoxian();
                        extractDaoxian.setLine_name(plTowerInfo);
                        String daoxiandetectContent = JSON.toJSONString(extractDaoxian);
                        PlManager.getInstance().send(AiriaCMDType.CMD_705.CMDType, daoxiandetectContent.getBytes(Charsets.UTF_8), plError -> {
                            Log.i(TAG, " sendExtractDaoxian: %s", plError.toString());
                            return null;
                        }, s -> {
                            Log.i(TAG, " sendExtractDaoxian: %s", s);
                            return null;
                        });


                    })
                    .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                    .create();
            bagDialog.show();
            // 设置dialog宽度为屏幕宽度的60%
            DisplayMetrics displayMetrics = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);
            int width = (int) (displayMetrics.widthPixels * 0.6);
            bagDialog.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        });
        findViewById(R.id.main_payload_report_preview).setOnClickListener(v -> {
            List<String> fileList = PlReader.listFile(".pdf");
            if (fileList.size() > 0) {
                String[] nameArray = new String[fileList.size()];
                for (int i = 0; i < fileList.size(); i++) {
                    nameArray[i] = fileList.get(i);
                }
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("遥控器树障报告列表(.pdf)")
                        .setItems(nameArray, (dialog, which) -> {
                            PDFReadActivity.start(MainActivity.this, fileList.get(which));
                        })
                        .create()
                        .show();
            } else {
                ToastUtils.setResultToToast("遥控器上没有查找到树障报告文件");
            }
        });
        findViewById(R.id.main_payload_pc_preview).setOnClickListener(v -> {
            List<String> fileList = PlReader.listFile(PlReader.PCD_SUFFIX);
            if (fileList.size() > 0) {
                String[] nameArray = new String[fileList.size()];
                for (int i = 0; i < fileList.size(); i++) {
                    nameArray[i] = fileList.get(i);
                }
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(String.format("遥控器点云文件列表(%s)", PlReader.PCD_SUFFIX))
                        .setItems(nameArray, (dialog, which) -> {
                            com.airia.drone.openGL.PointCloudPlayActivity.start(MainActivity.this, fileList.get(which), false);
                        })
                        .create()
                        .show();
            } else {
                ToastUtils.setResultToToast("遥控器上没有查找到点云文件");
            }
        });
        findViewById(R.id.main_payload_log_download).setOnClickListener(v -> {
            if (!plReady(false)) {
                return;
            }
            if (!canPlClick()) {
                return;
            }

            // Step 1: Request line list (CMD_901)
            PlReqLogLineInfo lineRequest = new PlReqLogLineInfo();
            lineRequest.setP_num(0);
            lineRequest.setP_size(10);
            lineRequest.setKeyword("");
            lineRequest.setTime_span("");

            String lineRequestContent = JSON.toJSONString(lineRequest);
            PlManager.getInstance().send(AiriaCMDType.CMD_901.CMDType, lineRequestContent.getBytes(Charsets.UTF_8),
                    plError -> {
                        if (plError != PlError.SUC) {
                            ToastUtils.setResultToToast(plError.getDescription());
                        }
                        return null;
                    }, lineResponseContent -> {
                        PlRespLogLineInfo lineResponse = JSON.parseObject(lineResponseContent, PlRespLogLineInfo.class);
                        if (lineResponse != null && lineResponse.getRet() == 0 && lineResponse.getList() != null) {
                            List<String> lineNames = new ArrayList<>();
                            for (PlRespLogLineInfo.LineInfo line : lineResponse.getList()) {
                                lineNames.add(line.getName());
                            }

                            String[] nameArray = lineNames.toArray(new String[0]);
                            runOnUiThread(() -> {
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("选择线路")
                                        .setItems(nameArray, (dialog, which) -> {
                                            String selectedLine = lineResponse.getList().get(which).getName();
                                            requestTowerList(selectedLine);
                                        })
                                        .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                                        .create()
                                        .show();
                            });
                        } else {
                            ToastUtils.setResultToToast("获取线路列表失败");
                        }
                        return null;
                    });
        });
        main_payload_shoot_point = findViewById(R.id.main_paylod_shoot_point);

        main_payload_tower_info_des = findViewById(R.id.main_payload_tower_info_des);

        main_point_cloud_preview = findViewById(R.id.main_point_cloud_preview);
        /* AiriaThreadPoolManager.execute(() -> {
            PCDCompressor compressor = new PCDCompressor();
            compressor.decompress("/storage/emulated/0/pc/compressed_data.mcp", 10_000, (xyz, rgb) -> {
                main_point_cloud_preview.addPointCloudData(xyz, rgb);
                try {
                    Thread.sleep(1_00L);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
        }); */
        View main_point_cloud_scale = findViewById(R.id.main_point_cloud_scale);
        main_point_cloud_scale.setOnClickListener(v -> {
            togglePointCloudFullScreen();
        });
        /*main_point_cloud_scale.setOnClickListener(v -> {
            if (main_point_cloud_preview.getScaleMode() == PcGLSurfaceView.SCALE_MODE_LARGE) {
                main_point_cloud_preview.setScaleMode(PcGLSurfaceView.SCALE_MODE_SMALL);
                main_point_cloud_scale.setTranslationX(0);
                main_point_cloud_scale.setTranslationY(0);
            } else {
                main_point_cloud_preview.setScaleMode(PcGLSurfaceView.SCALE_MODE_LARGE);
                main_point_cloud_scale.setTranslationX(main_point_cloud_preview.getTranslationX());
                main_point_cloud_scale.setTranslationY(main_point_cloud_preview.getTranslationY());
            }
        });*/
        //main_point_cloud_preview.setFixFov(true);
        //String pcFilePath = "/storage/emulated/0/d_demo.txt";
        //main_point_cloud_preview.setPcFilePath(pcFilePath);
        PlManager.getInstance().registerPointCloudCallback(mPointCloudCallback, true);
        PlManager.getInstance().registerTowerInfoCallback(mTowerInfoCallback, true);
        PlManager.getInstance().getHeartbeatController().registerPlCodeStatusCallbackSticky(plCodeStatusCallback, true);
        PlManager.getInstance().registerLineInfoCallback(mLineInfoCallback, true);

        /* new Handler().postDelayed(() -> {
            AiriaThreadPoolManager.execute(new Runnable() {
                PcFileUtil.readPointCloudWithCallback("/storage/emulated/0/pc/out.txt", 1_00L, new PcFileUtil.ReadPcFileCallback() {
                    @Override
                    public void onGetPcSegment(@NonNull DynamicFloatArray xyz, @NonNull DynamicFloatArray rgb) {
                        main_point_cloud_preview.addPointCloudData(xyz, rgb);
                    }
                });
            });
         }, 3_000L); */

        /*ArrayList<Float> data = com.airia.drone.openGL.FileUtil.readPointCloudWGS84(this, pcFilePath*//*, mBounds*//*);
        ArrayList<Float> dataColor = com.airia.drone.openGL.FileUtil.readPointCloudColor(this, pcFilePath, 1);
        main_point_cloud_preview.addPointCloudData(list2Array(data), list2Array(dataColor));*/

        /* new Handler().postDelayed(() -> {
            PeiWangNavSetting peiWangNavSetting = new PeiWangNavSetting.Builder().create();
            LineTowerTaskData currentLineTowerTaskData = new LineTowerTaskData();
            String savedLineName = isPd ? SharedPreferencesUtil.getSpLastRecordPdLineName(MainActivity.this) : SharedPreferencesUtil.getSpLastRecordSdLineName(MainActivity.this);
            final String defaultLineName = TextUtils.isEmpty(savedLineName) ? (isPd ? "10kV测试线" : "220kV测试线") : savedLineName;
            currentLineTowerTaskData.setTaskName("自适应巡检任务" + currentShootSnapFolder);
            currentLineTowerTaskData.setTask_no(currentShootSnapFolder);
            currentLineTowerTaskData.setOnLineTask(false);
            currentLineTowerTaskData.setLineName(defaultLineName);
            if (currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().isEmpty()) {
                currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().add(new PeiWangLineAndTowerPatch(defaultLineName, "#001", true));
            }
            currentLineTowerTaskData.setCurrentTowerNumber(1);
            currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
            currentLineTowerTaskData.getTmpNavTpd().setTowerName("#001");
            AiTowerRecordDialog aiTowerRecordDialog = new AiTowerRecordDialog(MainActivity.this,
                    CustomDialog.ratioOfWidth(0.45F), CustomDialog.ratioOfHeight(1F), currentLineTowerTaskData, peiWangNavSetting, null);
            aiTowerRecordDialog.show();
        }, 5_000L); */

        if (SharedPreferencesUtil.getIgnorePlResp()) {
            ToastUtils.setResultToToast("录包功能（测试用）已开启，如非所需，请关闭");
        }

        findViewById(R.id.btn_record_tree_barrier).setOnClickListener(v -> {
            initLineTowerTaskData();
            PeiWangRecordTreeBarrierDialog peiWangRecordTreeBarrierDialog = new PeiWangRecordTreeBarrierDialog(this,
                    CustomDialog.ratioOfWidth(0.75F), CustomDialog.ratioOfHeight(0.8F), currentLineTowerTaskData, bindTaskInfo, new onDialogButtonClickCallback() {
                @Override
                public void onPositiveClick() {
                }

                @Override
                public void onNegativeClick() {
                }
            });
            peiWangRecordTreeBarrierDialog.setCurrentTaskInfo(this, currentLineTowerTaskData, bindTaskInfo);
            peiWangRecordTreeBarrierDialog.show();
        });

        main_payload_obs_view = findViewById(R.id.main_payload_obs_view);
        PlObsDataManager.getInstance().registerObsDataCallback(mPlObsDataCallback, true);

        main_payload_obs_overview = findViewById(R.id.main_payload_obs_overview);
        PlObsDataManager.getInstance().registerForwardDisCallback(mPlForwardDisCallback, true);

        main_payload_tower_info = findViewById(R.id.main_payload_tower_info);
        main_payload_daoxian_info = findViewById(R.id.main_payload_daoxian_info);

        main_test_view = findViewById(R.id.main_test_view);
        main_test_view.setOnCheckedChangeListener((buttonView, isChecked) -> {
            main_payload_obs_view.setVisibility(isChecked ? View.GONE : View.VISIBLE);
            main_payload_tower_info_des.setVisibility(isChecked ? View.GONE : View.VISIBLE);
            main_payload_daoxian_info.setVisibility(isChecked ? View.GONE : View.VISIBLE);
        });
        main_test_view.setChecked(true);

        main_pl_status_widget1 = findViewById(R.id.main_pl_status_widget1);
        main_pl_status_widget1.setInternalFuncActiveCallback(new PlStatusWidget1.InternalFuncActiveCallback() {
            @Override
            public void onInternalFuncActive() {
                View main_pl_order_container = findViewById(R.id.main_pl_order_container);
                boolean containerVisible = (main_pl_order_container.getVisibility() == View.VISIBLE);
                main_pl_order_container.setVisibility(containerVisible ? View.GONE : View.VISIBLE);
            }
        });

        /* SpeedCommandController sp = new SpeedCommandController();
        sp.setExecuteCommandCallback(new SpeedCommandController.ExecuteCommandCallback() {
            @Override
            public void onExecute(double speedRight, double speedForward, double speedYawCounterClockWise, double speedUpward) {
                Log.i("scc", "%s, %s, %s, %s", speedRight, speedForward, speedYawCounterClockWise, speedUpward);
            }
        });
        sp.start();
        sp.submit(1.0, 2.0, 3.0, 4.0);

        new Handler().postDelayed(() -> {
            sp.stop();
            sp.stop();
        }, 15_000L);

        new Handler().postDelayed(() -> {
            sp.start();
            sp.submit(4.0, 3.0, 2.0, 1.0);
        }, 20_000L);

        new Handler().postDelayed(() -> {
            sp.stop();
            sp.stop();
        }, 25_000L); */

        main_alt_line_chart = findViewById(R.id.main_alt_line_chart);

        /*AiriaDroneStatus.registerAltChangeCallback(new AiriaDroneStatus.AltChangeCallback() {
            @Override
            public void onRelAltChange(double relAlt) {
                main_alt_line_chart.post(() -> {
                    main_alt_line_chart.addRelativeAltitudeData(relAlt);
                });
            }

            @Override
            public void onAbsAltChange(double absAlt) {
                main_alt_line_chart.post(() -> {
                    main_alt_line_chart.addAbsoluteAltitudeData(absAlt);
                });
            }
        }, true);*/

        // 创建模拟数据
        List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> mockLineData = new ArrayList<>();

        // 添加第一条导线数据
        /* PlRespDaoxianInfo.PlRespDaoxianItemInfo line1 = new PlRespDaoxianInfo.PlRespDaoxianItemInfo();
        line1.setNearOffsetX(1.0);
        line1.setNearOffsetY(0.5);
        line1.setNearOffsetZ(0.0);
        line1.setRemoteOffsetX(2.0);
        line1.setRemoteOffsetY(1.0);
        line1.setRemoteOffsetZ(0.0);
        mockLineData.add(line1);

        new Handler().postDelayed(() -> {
            main_payload_daoxian_info.setData(mockLineData);
        }, 5_000L); */

        initHtmlRenderButton();
    }

    private void initHtmlRenderButton() {
        btn_render_html = findViewById(R.id.btn_render_html);
        if (btn_render_html != null) {
            btn_render_html.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    chooseAndRenderHtml();
                }
            });
        }
    }

    private void chooseAndRenderHtml() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("text/html");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(intent, "选择HTML文件"), 1002);
        } catch (Exception e) {
            ToastUtils.setResultToToast("无法打开文件选择器");
            e.printStackTrace();
        }
    }

    private void requestTowerList(String lineName) {
        PlReqLogTowerInfo towerRequest = new PlReqLogTowerInfo();
        towerRequest.setP_num(0);
        towerRequest.setP_size(10);
        towerRequest.setLine_name(lineName);
        towerRequest.setKeyword("");
        towerRequest.setTime_span("");

        String towerRequestContent = JSON.toJSONString(towerRequest);
        PlManager.getInstance().send(AiriaCMDType.CMD_902.CMDType, towerRequestContent.getBytes(Charsets.UTF_8),
                plError -> {
                    if (plError != PlError.SUC) {
                        ToastUtils.setResultToToast(plError.getDescription());
                    }
                    return null;
                }, towerResponseContent -> {
                    PlRespLogTowerInfo towerResponse = JSON.parseObject(towerResponseContent, PlRespLogTowerInfo.class);
                    if (towerResponse != null && towerResponse.getRet() == 0 && towerResponse.getList() != null) {
                        List<String> towerNames = new ArrayList<>();
                        for (PlRespLogTowerInfo.TowerInfo tower : towerResponse.getList()) {
                            towerNames.add(tower.getName());
                        }

                        String[] nameArray = towerNames.toArray(new String[0]);
                        runOnUiThread(() -> {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("选择杆塔")
                                    .setItems(nameArray, (dialog, which) -> {
                                        String selectedTower = towerResponse.getList().get(which).getName();
                                        initiateLogDownload(selectedTower);
                                    })
                                    .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                                    .create()
                                    .show();
                        });
                    } else {
                        ToastUtils.setResultToToast("获取杆塔列表失败");
                    }
                    return null;
                });
    }

    String plTowerInfo = null;

    private void showSlamDialog(boolean recordBag, boolean fakeSlam, boolean extractDaoxian) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(50, 30, 50, 30);

        ToggleButton toggle = new ToggleButton(this);
        toggle.setTextOn("开");
        toggle.setTextOff("关");
        layout.addView(toggle);

        // 创建线路名称输入框
        EditText lineNameInput = new EditText(this);
        lineNameInput.setHint("请输入线路名称，形如10kVxxx线");
        lineNameInput.setSingleLine(true);
        String lineName = String.format("10kV%s线", DateOrTimeFormatUtil.getSlamLineTimeTmp(System.currentTimeMillis()));
        lineNameInput.setText(lineName);
        layout.addView(lineNameInput);

        // 创建杆塔号输入框
        EditText towerNameInput = new EditText(this);
        towerNameInput.setHint("请输入杆塔号，形如#001_#002");
        towerNameInput.setSingleLine(true);
        towerNameInput.setText("#001_#002");
        layout.addView(towerNameInput);

        // 创建abort_type设置
        LinearLayout abortTypeLayout = new LinearLayout(this);
        abortTypeLayout.setOrientation(LinearLayout.HORIZONTAL);
        abortTypeLayout.setPadding(0, 20, 0, 0);
        abortTypeLayout.setGravity(Gravity.CENTER_VERTICAL);

        TextView abortTypeLabel = new TextView(this);
        abortTypeLabel.setText("结束类型:");
        abortTypeLabel.setPadding(0, 0, 20, 0);
        abortTypeLayout.addView(abortTypeLabel);

        RadioGroup abortTypeGroup = new RadioGroup(this);
        abortTypeGroup.setOrientation(LinearLayout.HORIZONTAL);

        RadioButton normalRadio = new RadioButton(this);
        normalRadio.setText("正常结束");
        normalRadio.setId(View.generateViewId());
        abortTypeGroup.addView(normalRadio);

        RadioButton userRadio = new RadioButton(this);
        userRadio.setText("提前结束");
        userRadio.setId(View.generateViewId());
        abortTypeGroup.addView(userRadio);

        abortTypeGroup.check(normalRadio.getId());
        abortTypeLayout.addView(abortTypeGroup);
        layout.addView(abortTypeLayout);

        // 创建fly_type设置
        LinearLayout flyTypeLayout = new LinearLayout(this);
        flyTypeLayout.setOrientation(LinearLayout.HORIZONTAL);
        flyTypeLayout.setPadding(0, 20, 0, 0);
        flyTypeLayout.setGravity(Gravity.CENTER_VERTICAL);

        TextView flyTypeLabel = new TextView(this);
        flyTypeLabel.setText("建模位置:");
        flyTypeLabel.setPadding(0, 0, 20, 0);
        flyTypeLayout.addView(flyTypeLabel);

        RadioGroup flyTypeGroup = new RadioGroup(this);
        flyTypeGroup.setOrientation(LinearLayout.HORIZONTAL);

        RadioButton normalFlyRadio = new RadioButton(this);
        normalFlyRadio.setText("通道");
        normalFlyRadio.setId(View.generateViewId());
        flyTypeGroup.addView(normalFlyRadio);

        RadioButton leftFlyRadio = new RadioButton(this);
        leftFlyRadio.setText("杆塔左侧");
        leftFlyRadio.setId(View.generateViewId());
        flyTypeGroup.addView(leftFlyRadio);

        RadioButton rightFlyRadio = new RadioButton(this);
        rightFlyRadio.setText("杆塔右侧");
        rightFlyRadio.setId(View.generateViewId());
        flyTypeGroup.addView(rightFlyRadio);

        flyTypeGroup.check(normalFlyRadio.getId());
        flyTypeLayout.addView(flyTypeGroup);
        layout.addView(flyTypeLayout);

        ScrollView recordStandardScroll = new ScrollView(this);
        recordStandardScroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView recordStandard = new TextView(this);
        //显示采集规范
        StringBuilder sb = new StringBuilder();
        sb.append("采集数据标准\n");
        sb.append("一、起始位置\n");
        sb.append("1、距离塔顶2m高度; 2、塔后方4.5m~6.0m; 3、返回成功后开始飞;");
        sb.append("\n");
        sb.append("二、飞行过程\n");
        sb.append("1、匀加速1m/s,匀减速度2m/s; 2、最高速度4m/s; 3、尽量减少大机动性情况;");
        sb.append("\n");
        sb.append("三、结束位置\n");
        sb.append("1、塔顶位置结束;手飞时候注意减速过程,慢慢松摇杆;  程序已经按照匀减速度2m/s\n");
        sb.append("2、等待结束返回成功之后再进行其他操作;");

        SpannableString spannableString = new SpannableString(sb.toString());
        spannableString.setSpan(new StyleSpan(Typeface.BOLD), 0, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        spannableString.setSpan(new RelativeSizeSpan(1.5f), 0, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        recordStandard.setText(spannableString);
        recordStandard.setPadding(10, 10, 10, 10);

        recordStandardScroll.addView(recordStandard);
        layout.addView(recordStandardScroll);

        // 初始状态下，开关关闭，显示提取导线和结束类型设置
        lineNameInput.setVisibility(View.GONE);
        towerNameInput.setVisibility(View.GONE);
        abortTypeLayout.setVisibility(recordBag ? View.GONE : View.VISIBLE);
        flyTypeLayout.setVisibility(View.GONE);

        // 添加开关状态监听器
        toggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                // 开关打开时显示线路名称和杆塔号输入框
                lineNameInput.setVisibility(View.VISIBLE);
                towerNameInput.setVisibility(View.VISIBLE);
                // 隐藏结束类型设置
                abortTypeLayout.setVisibility(View.GONE);
                flyTypeLayout.setVisibility(recordBag ? View.GONE : View.VISIBLE);
            } else {
                // 开关关闭时隐藏线路名称和杆塔号输入框
                lineNameInput.setVisibility(View.GONE);
                towerNameInput.setVisibility(View.GONE);
                // 显示结束类型设置
                abortTypeLayout.setVisibility(recordBag ? View.GONE : View.VISIBLE);
                flyTypeLayout.setVisibility(View.GONE);
            }
        });
        toggle.setChecked(false);

        AlertDialog slamDialog = new AlertDialog.Builder(this)
                .setTitle(recordBag ? "bag开关控制" : "slam开关控制")
                .setView(layout)
                .setPositiveButton("确认", (dialog, which) -> {

                    boolean open = toggle.isChecked();
                    if (open) {
                        String plTowerInfoLIneName = lineNameInput.getText().toString().trim();
                        String plTowerInfoTowerName = towerNameInput.getText().toString().trim();
                        plTowerInfo = String.format("%s_%s", plTowerInfoLIneName, plTowerInfoTowerName);

                        if (TextUtils.isEmpty(plTowerInfo)) {
                            ToastUtils.setResultToToast("请先设置线路名称和杆塔号");
                            return;
                        }
                    }

                    PlReqBagControlInfo bagControlInfo = new PlReqBagControlInfo();
                    bagControlInfo.setStatus(open ? 1 : 0);
                    bagControlInfo.setLine_name(plTowerInfo);
                    String bagContent = JSON.toJSONString(bagControlInfo);

                    int abortType = abortTypeGroup.getCheckedRadioButtonId() == normalRadio.getId() ? PlReqSlamInfoDetect.ABORT_TYPE_NORMAL : PlReqSlamInfoDetect.ABORT_TYPE_USER;
                    int flyType;
                    if (flyTypeGroup.getCheckedRadioButtonId() == normalFlyRadio.getId()) {
                        flyType = PlReqSlamInfoDetect.FLY_TYPE_NORMAL;
                    } else if (flyTypeGroup.getCheckedRadioButtonId() == leftFlyRadio.getId()) {
                        flyType = PlReqSlamInfoDetect.FLY_TYPE_LEFT;
                    } else {
                        flyType = PlReqSlamInfoDetect.FLY_TYPE_RIGHT;
                    }
                    PlReqSlamInfoDetect slamInfoDetect = open ? PlReqSlamInfoDetect.buildOpenInfo(plTowerInfo, flyType, fakeSlam ? PlReqSlamInfoDetect.FAKE_SLAM_TRUE : PlReqSlamInfoDetect.FAKE_SLAM_FALSE) : PlReqSlamInfoDetect.buildCloseInfo(abortType);
                    String slamContent = JSON.toJSONString(slamInfoDetect);

                    if (open) {
                        PlManager.getInstance().send(AiriaCMDType.CMD_703.CMDType, slamContent.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                            @Override
                            public Unit invoke(PlError plError) {
                                return null;
                            }
                        }, null);
                        if (recordBag) {
                            PlManager.getInstance().send(AiriaCMDType.CMD_704.CMDType, bagContent.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                                @Override
                                public Unit invoke(PlError plError) {
                                    return null;
                                }
                            }, null);
                        }
                    } else {
                        if (recordBag) {
                            PlManager.getInstance().send(AiriaCMDType.CMD_704.CMDType, bagContent.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                                @Override
                                public Unit invoke(PlError plError) {
                                    return null;
                                }
                            }, null);
                        }
                        PlManager.getInstance().send(AiriaCMDType.CMD_703.CMDType, slamContent.getBytes(Charsets.UTF_8), new Function1<PlError, Unit>() {
                            @Override
                            public Unit invoke(PlError plError) {
                                return null;
                            }
                        }, null);
                        if (extractDaoxian) {
                            PlReqExtractDaoxian extractDaoxianInfo = new PlReqExtractDaoxian();
                            extractDaoxianInfo.setLine_name(plTowerInfo);
                            String daoxiandetectContent = JSON.toJSONString(extractDaoxianInfo);
                            PlManager.getInstance().send(AiriaCMDType.CMD_705.CMDType, daoxiandetectContent.getBytes(Charsets.UTF_8), plError -> {
                                Log.i(TAG, " sendExtractDaoxian: %s", plError.toString());
                                return null;
                            }, s -> {
                                Log.i(TAG, " sendExtractDaoxian: %s", s);
                                return null;
                            });
                        }
                    }
                })
                .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                .create();
        slamDialog.show();
        // 设置dialog宽度为屏幕宽度的60%
        DisplayMetrics displayMetrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);
        int width = (int) (displayMetrics.widthPixels * 0.6);
        slamDialog.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);

    }

    private void initiateLogDownload(String towerInfo) {
        PlReqFileControl plReqFileControl = new PlReqFileControl();
        plReqFileControl.setType(PlReqFileControl.FILE_TYPE_LOG);
        plReqFileControl.setCmd(PlReqFileControl.CMD_START_DOWNLOAD);
        plReqFileControl.setParam(1);
        plReqFileControl.setFilename(towerInfo);

        String content = JSON.toJSONString(plReqFileControl);
        PlManager.getInstance().send(AiriaCMDType.CMD_201.CMDType, content.getBytes(Charsets.UTF_8),
                plError -> {
                    if (plError != PlError.SUC) {
                        ToastUtils.setResultToToast(plError.getDescription());
                    }
                    return null;
                }, downloadResponseContent -> {
                    ToastUtils.setResultToToast("开始下载日志: " + towerInfo);
                    return null;
                });
    }

    private void showRecordStandard(boolean open) {
        if (open) {
            //显示采集规范
            StringBuilder sb = new StringBuilder();
            sb.append("采集数据标准\n");
            sb.append("一、起始位置\n");
            sb.append("1、距离塔顶2m高度;\n");
            sb.append("2、塔后方4.5m~6.0m\n");
            sb.append("3、返回成功后开始飞;\n");
            sb.append("\n");
            sb.append("二、飞行过程\n");
            sb.append("1、匀加速1m/s2,匀减速度2m/s2\n");
            sb.append("2、最高速度4m/s;\n");
            sb.append("3、尽量减少大机动性情况;\n");
            sb.append("\n");
            sb.append("三、结束位置\n");
            sb.append("1、塔顶位置结束;手飞时候注意减速过程,慢慢松摇杆;\n  程序已经按照匀减速度2m/s2\n");
            sb.append("2、等待结束返回成功之后再进行其他操作;");

            SpannableString spannableString = new SpannableString(sb.toString());
            spannableString.setSpan(new StyleSpan(Typeface.BOLD), 0, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            spannableString.setSpan(new RelativeSizeSpan(1.5f), 0, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tv_record_standard.setText(spannableString);
            tv_record_standard.setVisibility(View.VISIBLE);
        } else {
            tv_record_standard.setVisibility(View.GONE);
        }
    }

    private AlertDialog mTestPathSafetyDialog;

    private PlObsDataManager.PlForwardDisCallback mPlForwardDisCallback = new PlObsDataManager.PlForwardDisCallback() {
        @Override
        public void onForwardDisChange(double dis) {
            main_payload_obs_overview.setData(dis);
        }
    };

    private PlObsDataCallback mPlObsDataCallback = new PlObsDataCallback() {
        @Override
        public void onObsDataChanged(ArrayList<ObsData> obsDataRaw, ArrayList<ObsData> obsDataAdjusted, HashSet<Integer> removedIndexSet) {
            main_payload_obs_view.post(() -> main_payload_obs_view.setData(obsDataRaw, obsDataAdjusted, removedIndexSet));
        }

        @Override
        public void onObsControlPointChanged(double daoXianMaxH, double daoXianMaxV, double obsMaxH, double obsMaxV, double slope) {
            main_payload_obs_view.post(() -> main_payload_obs_view.setControlPointData(daoXianMaxH, daoXianMaxV, obsMaxH, obsMaxV, slope));
        }
    };

    private static final boolean ENABLE_PC_RECORD = false;
    private String PC_DIR = "/storage/emulated/0/fczw/pl/pc_record";
    private File mPcFile;
    private BufferedWriter mPcFileWriter;

    private void createPcFile() {
        if (!ENABLE_PC_RECORD) {
            return;
        }
        File pcDir = new File(PC_DIR);
        if (!pcDir.exists()) {
            pcDir.mkdirs();
        }
        closePcFile();
        SimpleDateFormat dateFormat = new SimpleDateFormat("MM-dd-HH-mm-ss", Locale.getDefault());
        String timestamp = dateFormat.format(new Date(System.currentTimeMillis()));
        mPcFile = new File(pcDir, String.format("pc_%s.txt", timestamp));
        try {
            mPcFileWriter = new BufferedWriter(new FileWriter(mPcFile));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void closePcFile() {
        try {
            if (mPcFileWriter != null) {
                mPcFileWriter.close();
                mPcFileWriter = null;
            }
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            mPcFileWriter = null;
        }
        if (mPcFile != null && mPcFile.length() < 1) {
            mPcFile.delete();
        }
    }

    private void writeData2PcFile(String line) {
        try {
            if (mPcFileWriter != null) {
                mPcFileWriter.write(line);
                mPcFileWriter.newLine();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private boolean plReady() {
        return plReady(true);
    }

    private boolean plReady(boolean checkRtk) {
        return PlManager.getInstance().ready(checkRtk);
    }

    private float[] list2Array(List<Float> list) {
        float[] array = new float[list.size()];
        for (int i = 0; i < list.size(); i++) {
            array[i] = list.get(i);
        }
        return array;
    }

    private PlReader.LineInfoCallback mLineInfoCallback = new PlReader.LineInfoCallback() {
        @Override
        public void onReceiveLineInfo(@Nullable List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> lineInfo) {
            main_payload_daoxian_info.setData(lineInfo);
            PeiWangNavHandler.getInstance().updatePlLineInfo(lineInfo);
        }
    };

    private PlReader.TowerInfoCallback mTowerInfoCallback = new PlReader.TowerInfoCallback() {
        @Override
        public void onReceiveTowerInfo(PlRespTowerInfo towerInfo) {
            List<double[]> towerInfoArray = towerInfo.parseTowerArray();
            main_payload_tower_info_des.post(new Runnable() {
                @Override
                public void run() {
                    main_payload_tower_info_des.setText(PlRespTowerInfo.format(towerInfoArray));
                    main_payload_tower_info.setData(towerInfoArray);
                }
            });

            PeiWangNavHandler.getInstance().updatePlTowerInfo(towerInfoArray);
        }
    };

    private PlReader.PointCloudCallback mPointCloudCallback = new PlReader.PointCloudCallback() {
        @Override
        public void onGetPointCloudSegment(DynamicFloatArray xyz, DynamicFloatArray rgb) {
            /* int size = Math.min(xyz.size(), rgb.size()) / 3;
            for (int i = 0; i < size;i++) {
                int startIndex = i * 3;
                writeData2PcFile(String.format("%.6f %.6f %.6f %.0f %.0f %.0f",
                        xyz.get(startIndex), xyz.get(startIndex + 1), xyz.get(startIndex + 2),
                        rgb.get(startIndex), rgb.get(startIndex + 1), rgb.get(startIndex + 2)));
            } */
            main_point_cloud_preview.addPointCloudData(xyz, rgb);
        }

        @Override
        public void onReceiveData(int code, String content) {
        }
    };

    private Function1<Unit, Unit> mRcModeChangeListener = unit -> {
        AiriaFlightController.refreshStickControlMode();
        return null;
    };

    private void fetchInitValue() {
        KeyManager.getInstance().getValue(KeyTools.createKey(FlightControllerKey.KeyLowBatteryRTHInfo), new EmptyCompletionCallbackWithParam<>());
    }

    /**
     * 电量是否够巡检完一基塔以及返航
     */
    private boolean batteryEnough4ExecuteAiNavAndGoHome() {
        int battery = AiriaDroneStatus.getDroneStatus().battery;
        Log.i(TAG, "crt fc battery: " + battery);
        LowBatteryRTHInfo rthInfo = KeyManager.getInstance().getValue(KeyTools.createKey(FlightControllerKey.KeyLowBatteryRTHInfo));
        if (rthInfo != null) {
            Integer batteryPercentNeededToGoHome = rthInfo.getBatteryPercentNeededToGoHome();
            boolean dataValid = (batteryPercentNeededToGoHome != null &&
                    batteryPercentNeededToGoHome > 0 && batteryPercentNeededToGoHome < 101);
            if (dataValid) {
                // 巡检单塔所需的耗电量（0-100）
                int batteryNeed4PatrolSingleTower = 10;

                // 不同公里数返航所需电量：
                // 1 公里：20，2 公里：25，3 公里：30，,4公里：35，,5 公里：40
                int batteryLimit = batteryPercentNeededToGoHome + batteryNeed4PatrolSingleTower;
                return battery > batteryLimit;
            }
        }

        return battery > 30;
    }

    /**
     * 检查盒子存储空间是否足够执行任务
     */
    private boolean storageEnough4ExecuteTask() {
        Integer residue = plRespDeviceInfo.getResidue();
        if (residue == null) {
            //ToastUtils.setResultToToast("盒子存储空间不足，无法开启飞行");
            return true; // If we don't have storage info, disallow the task
        }
        if (residue < 2 * 1024) { // Less than 2G
            ToastUtils.setResultToToast("盒子存储空间不足，无法开启飞行");
            return false;
        } else if (residue < 5 * 1024) { // Less than 5G
            ToastUtils.setResultToToast("盒子存储空间不足，请及时处理");
        }
        return true;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && data != null) {
            if (requestCode == 1002) {
                Uri uri = data.getData();
                if (uri != null) {
                    showHtmlInDialog(uri);
                }
            } else if (requestCode == REQUEST_CODE_MEDIA_PROJECTION) {
                if (resultCode == Activity.RESULT_OK && data != null) {
                    ScreenStreamUtils.getInstance().setMediaResultData(data);
                    ScreenStreamUtils.getInstance().setMediaResultCode(resultCode);
                    if (ScreenEncodeManager.getInstance().isInitiative()) {
                        if (ScreenStreamUtils.getInstance().initStream()) {
                            AiriaThreadPoolManager.execute(new Runnable() {
                                @Override
                                public void run() {
                                    if (ScreenEncodeManager.getInstance().connectRtmp() >= 0) {
                                        ScreenStreamUtils.getInstance().getBitmapAndSend();
                                        mOnLiveChangeListener.onStatusChanged(0);
                                    } else {
                                        Log.i(TAG, "推流失败");
                                        ToastUtils.setResultToToast("连接失败，无法推流");
                                        ScreenEncodeManager.getInstance().disconnectRtmp();
                                    }
                                }
                            });
                        }
                    } else {
                        if (SharedPreferencesUtil.getSpEnableStream(this)) {
                            if (ScreenStreamUtils.getInstance().initStream(screenStreamLiveChangeListener)) {
                                ScreenStreamUtils.getInstance().setIsStream(true);
                                Log.i(TAG, "REQUEST_CODE_MEDIA_PROJECTION connect stream_phone_addr :" + stream_phone_addr);
                                ScreenStreamUtils.getInstance().connect(stream_phone_addr, stream_zip);
                            }
                        }
                    }
                }
            }
        }

    }

    private void showHtmlInDialog(Uri htmlUri) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_html_render);

        webView = dialog.findViewById(R.id.webview_html);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setLoadWithOverviewMode(true);
        webView.getSettings().setUseWideViewPort(true);
        webView.setWebViewClient(new android.webkit.WebViewClient());

        try {
            File tempFile = copyUriToTempFile(htmlUri);
            if (tempFile != null) {
                webView.loadUrl("file://" + tempFile.getAbsolutePath());
            }
        } catch (Exception e) {
            ToastUtils.setResultToToast("读取HTML文件失败: " + e.getMessage());
            e.printStackTrace();
        }

        Button btnClose = dialog.findViewById(R.id.btn_close_dialog);
        btnClose.setOnClickListener(v -> {
            if (webView != null) {
                webView.destroy();
                webView = null;
            }
            dialog.dismiss();
        });
        dialog.show();
        // 设置dialog宽度为屏幕宽度的60%
        DisplayMetrics displayMetrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);
        int width = (int) (displayMetrics.widthPixels * 0.9);
        int height = (int) (displayMetrics.heightPixels * 0.98);
        dialog.getWindow().setLayout(width, height);
    }

    private File copyUriToTempFile(Uri uri) {
        File tempFile = null;
        InputStream inputStream = null;
        FileOutputStream outputStream = null;
        try {
            inputStream = getContentResolver().openInputStream(uri);
            if (inputStream == null) return null;

            String fileName = "temp_render_" + System.currentTimeMillis() + ".html";
            tempFile = new File(getCacheDir(), fileName);
            outputStream = new FileOutputStream(tempFile);

            byte[] buffer = new byte[8192];
            int length;
            while ((length = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, length);
            }
            outputStream.flush();
            return tempFile;
        } catch (Exception e) {
            e.printStackTrace();
            if (tempFile != null && tempFile.exists()) {
                tempFile.delete();
            }
            return null;
        } finally {
            try {
                if (inputStream != null) inputStream.close();
                if (outputStream != null) outputStream.close();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * 初始化任务和绑定杆塔信息
     */
    private void initTaskInfo() {
        isPd = App.getInstance().getLoginUserDetailData().getSceneId() == SceneMode.SCENE_MODE_PD.sceneId;
        bindTaskInfo = App.getInstance().getBoundTaskInfo();
        chosenTowerPointDatas = App.getInstance().getChosenTowerPointData();
        currentLineTowerTaskData = App.getInstance().getLineTowerTaskData();
        if (currentLineTowerTaskData != null) {
            LineParamData.getInstance().loadDataFromFile(currentLineTowerTaskData.getLineName(), isPd);
        }
        FileUtil.printLongText(TAG, "initTaskInfo 绑定任务: " + bindTaskInfo + ",预选航迹 " + chosenTowerPointDatas + ";currentLineTowerTaskData:" + GsonUtil.getJsonString(currentLineTowerTaskData));
        initTaskMapTower();
        if (bindTaskInfo == null) {
            inCloudTask = false;
            if (chosenTowerPointDatas == null || chosenTowerPointDatas.isEmpty()) {
                Log.i(TAG, "initTaskInfo 无绑定任务，无预选航迹，加载本地航迹");
                App.getInstance().initLocalFlightData();
                loadLocalPointFile();
            } else {
                Log.i(TAG, "initTaskInfo 无绑定任务，有预选航迹");
            }
        } else {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    if (bindTaskInfo.isAreCollectionTask()) {
                        if (chosenTowerPointDatas == null || chosenTowerPointDatas.isEmpty()) {
                            Log.i(TAG, "initTaskInfo 有绑定任务无预选航迹，但属于采集任务");
                        } else {
                            Log.i(TAG, "initTaskInfo 有绑定任务有预选航迹，但属于采集任务");
                            Log.i(TAG, "initTaskInfo 加载完选定航迹数量" + chosenTowerPointDatas.size());
                        }
                        isInRecordTask = true;
                    } else {
                        if (chosenTowerPointDatas == null || chosenTowerPointDatas.isEmpty()) {
                            Log.i(TAG, "initTaskInfo 有绑定任务无预选航迹，不属于采集任务");
                        } else {
                            Log.i(TAG, "initTaskInfo 有绑定任务有预选航迹，不属于采集任务");
                            Log.i(TAG, "initTaskInfo 加载完选定航迹数量" + chosenTowerPointDatas.size());
                        }
                        isInRecordTask = false;
                    }
                    tmpTaskFinishRecord = DbRecordUtil.queryTaskFinishRecord(bindTaskInfo.getTaskNO());
                    if (tmpTaskFinishRecord != null) {
                        totalTaskDataBean = tmpTaskFinishRecord.returnTaskDataBeanList();
                    }
                }
            });
            isTongDaoTask = bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_TONG_DAO.mode;
        }
    }

    /**
     * 初始化自定义控件及展示状态
     */
    /**
     * 通知消息容器测试入口（纯代码，无 XML 改动）。
     * 在屏幕顶部叠加一个 {@link NotificationMsgPanel} 及一组测试按钮，
     * 用于验证消息的新增/移除动画、危险等级排序、自动消失与满额驱逐逻辑。
     */
    private void initNotificationMsgTest() {
        final NotificationMsgPanel panel = findViewById(R.id.main_notification_msg_panel);

        // 测试按钮行
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        btnRow.setPadding(8, 8, 8, 8);
        final LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnLp.setMargins(4, 0, 4, 0);

        final java.util.concurrent.atomic.AtomicInteger seq = new java.util.concurrent.atomic.AtomicInteger(0);

        View.OnClickListener addNormalNormal = v -> panel.addMsg(new NotificationMsg.Builder()
                .text("常规消息 #" + seq.incrementAndGet())
                .type(NotificationMsg.MsgType.NORMAL)
                .level(NotificationMsg.DangerLevel.NORMAL)
                .build());
        View.OnClickListener addNormalWarning = v -> panel.addMsg(new NotificationMsg.Builder()
                .text("告警消息 #" + seq.incrementAndGet())
                .type(NotificationMsg.MsgType.NORMAL)
                .level(NotificationMsg.DangerLevel.WARNING)
                .build());
        View.OnClickListener addNormalSevere = v -> panel.addMsg(new NotificationMsg.Builder()
                .text("严重消息 #" + seq.incrementAndGet())
                .type(NotificationMsg.MsgType.NORMAL)
                .level(NotificationMsg.DangerLevel.SEVERE)
                .build());
        View.OnClickListener addPersistentNormal = v -> panel.addMsg(new NotificationMsg.Builder()
                .text("常驻常规 #" + seq.incrementAndGet())
                .type(NotificationMsg.MsgType.PERSISTENT)
                .level(NotificationMsg.DangerLevel.NORMAL)
                .build());
        View.OnClickListener addPersistentWarning = v -> panel.addMsg(new NotificationMsg.Builder()
                .text("常驻告警 #" + seq.incrementAndGet())
                .type(NotificationMsg.MsgType.PERSISTENT)
                .level(NotificationMsg.DangerLevel.WARNING)
                .build());
        View.OnClickListener addPersistentSevere = v -> panel.addMsg(new NotificationMsg.Builder()
                .text("常驻严重 #" + seq.incrementAndGet())
                .type(NotificationMsg.MsgType.PERSISTENT)
                .level(NotificationMsg.DangerLevel.SEVERE)
                .build());
        View.OnClickListener addBatch = v -> {
            // 连续添加 6 条普通消息，验证满额驱逐逻辑
            for (int i = 0; i < 6; i++) {
                int n = seq.incrementAndGet();
                panel.addMsg(new NotificationMsg.Builder()
                        .text("批量消息 #" + n)
                        .type(NotificationMsg.MsgType.NORMAL)
                        .level(i % 2 == 0 ? NotificationMsg.DangerLevel.NORMAL
                                : NotificationMsg.DangerLevel.WARNING)
                        .build());
            }
        };
        View.OnClickListener clearAll = v -> panel.clearAll();

        addTestButton(btnRow, btnLp, "常规普通", addNormalNormal);
        addTestButton(btnRow, btnLp, "告警普通", addNormalWarning);
        addTestButton(btnRow, btnLp, "严重普通", addNormalSevere);
        addTestButton(btnRow, btnLp, "常规常驻", addPersistentNormal);
        addTestButton(btnRow, btnLp, "告警常驻", addPersistentWarning);
        addTestButton(btnRow, btnLp, "严重常驻", addPersistentSevere);
        addTestButton(btnRow, btnLp, "批量满额", addBatch);
        addTestButton(btnRow, btnLp, "清空", clearAll);

        // 容器：消息面板 + 按钮行
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.addView(btnRow);

        // 叠加到屏幕顶部（addContentView 添加到内容 FrameLayout）
        android.widget.FrameLayout.LayoutParams flLp =
                new android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP);
        flLp.setMargins(0, 80, 0, 0);
        addContentView(container, flLp);
    }

    private void addTestButton(LinearLayout parent, LinearLayout.LayoutParams lp,
                               String text, View.OnClickListener l) {
        android.widget.Button b = new android.widget.Button(this);
        b.setText(text);
        b.setTextSize(10f);
        b.setPadding(4, 4, 4, 4);
        b.setOnClickListener(l);
        parent.addView(b, lp);
    }

    private void initCustomWidgets() {
        tv_drone_location = findViewById(R.id.tv_drone_location);
        tv_drone_location.setText(String.format(Locale.CHINESE, "%.6f°E，%.6f°N", mapWidget.currentRemoteLatLng.longitude, mapWidget.currentRemoteLatLng.latitude));
        btn_mark_start_point = findViewById(R.id.btn_mark_start_point);
        tv_distance_from_start = findViewById(R.id.tv_distance_from_start);
        btn_mark_start_point.setOnClickListener(v -> {
            AiriaDroneStatus status = AiriaDroneStatus.getDroneStatus();
            double lat = status.latitude;
            double lng = status.longitude;
            double alt = status.relativeAlt;
            String[] items = {"仅平面距离 (2D)", "包含高度 (3D)"};
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle(String.format(Locale.CHINESE, "标记起始点\n%.6f°E  %.6f°N  高度%.1fm", lng, lat, alt))
                    .setSingleChoiceItems(items, isAltitudeEnabled ? 1 : 0, (dialog, which) -> {
                        isAltitudeEnabled = which == 1;
                    })
                    .setPositiveButton("确认", (dialog, which) -> {
                        markLat = lat;
                        markLng = lng;
                        markAlt = alt;
                        isStartPointMarked = true;
                        btn_mark_start_point.setText(String.format(Locale.CHINESE, "已标记"));
                        tv_distance_from_start.setText("距标记点: --");
                    })
                    .setNegativeButton("取消", null)
                    .show();
        });
        ly_back = findViewById(R.id.ly_back);
        fpv_enlarge = findViewById(R.id.fpv_enlarge);
        amap_enlarge = findViewById(R.id.amap_enlarge);
        ly_widget_secondary_fpv = findViewById(R.id.ly_widget_secondary_fpv);
        iv_vision_front = findViewById(R.id.iv_vision_front);
        iv_vision_back = findViewById(R.id.iv_vision_back);
        iv_vision_left = findViewById(R.id.iv_vision_left);
        iv_vision_right = findViewById(R.id.iv_vision_right);
        iv_vision_front.setOnClickListener(v -> {
            clearVisionDirectionSelection();
            iv_vision_front.setSelected(true);
            secondaryFPVWidget.setVisionAssistViewDirection(VisionAssistDirection.FRONT);
        });
        iv_vision_back.setOnClickListener(v -> {
            clearVisionDirectionSelection();
            iv_vision_back.setSelected(true);
            secondaryFPVWidget.setVisionAssistViewDirection(VisionAssistDirection.BACK);
        });
        iv_vision_left.setOnClickListener(v -> {
            clearVisionDirectionSelection();
            iv_vision_left.setSelected(true);
            secondaryFPVWidget.setVisionAssistViewDirection(VisionAssistDirection.LEFT);
        });
        iv_vision_right.setOnClickListener(v -> {
            clearVisionDirectionSelection();
            iv_vision_right.setSelected(true);
            secondaryFPVWidget.setVisionAssistViewDirection(VisionAssistDirection.RIGHT);
        });
        ll_drone_top_bar = findViewById(R.id.ll_drone_top_bar);
        ly_fpv_Operation = findViewById(R.id.ly_fpv_Operation);
        ly_fpv_dji = findViewById(R.id.ly_fpv_dji);
        root_view = findViewById(R.id.root_view);
        cl_main_content = findViewById(R.id.cl_main_content);
        cl_map_view = findViewById(R.id.cl_map_view);
        cl_main_point_cloud = findViewById(R.id.cl_main_point_cloud);
        cl_fpv_holder = findViewById(R.id.cl_fpv_holder);
        tv_flight_title = findViewById(R.id.tv_flight_title);
        tv_load_waypoints = findViewById(R.id.tv_load_waypoints);
        tv_load_waypoints.setOnClickListener(this);
        ly_work_state = findViewById(R.id.ly_work_state);
        ly_work_state.setOnClickListener(this);
        iv_work_state = findViewById(R.id.iv_work_state);
        tv_work_state = findViewById(R.id.tv_work_state);
        tv_target_recognition = findViewById(R.id.tv_target_recognition);
        tv_target_recognition.setOnClickListener(this);
        //tv_target_recognition.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? View.VISIBLE : View.GONE);
        tv_target_recognition.setVisibility(View.GONE);
        tv_record_point = findViewById(R.id.tv_record_point);
        tv_record_point.setOnClickListener(this);
        tv_ai_nav_go = findViewById(R.id.tv_ai_nav_go);
        tv_ai_nav_go.setOnClickListener(this);
        tv_record_point_cloud = findViewById(R.id.tv_record_point_cloud);
        tv_record_point_cloud.setOnClickListener(this);
        tv_record_bag = findViewById(R.id.tv_record_bag);
        tv_record_bag.setOnClickListener(this);

        tv_simulate = findViewById(R.id.tv_simulate);
        tv_simulate.setOnClickListener(this);
        //tv_simulate.setVisibility(BuildConfig.DEBUG ? View.VISIBLE : View.GONE);

        tv_record_frame = findViewById(R.id.tv_record_frame);
        tv_record_frame.setOnClickListener(this);

        //tv_record_frame.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? View.VISIBLE : View.GONE);
        tv_drone_status = findViewById(R.id.tv_drone_status);
        iv_photo_preview = findViewById(R.id.iv_photo_preview);
        iv_photo_preview.setOnClickListener(this);
        tv_ai_found_device_result = findViewById(R.id.tv_ai_found_device_result);
        ly_info = findViewById(R.id.ly_info);
        ly_info.setOnClickListener(this);
        tv_info_expand = findViewById(R.id.tv_info_expand);

        tv_thermal_zoom_together = findViewById(R.id.tv_thermal_zoom_together);
        tv_thermal_zoom_together.setOnClickListener(this);

        tv_live_stream = findViewById(R.id.tv_live_stream);
        tv_live_stream.setOnClickListener(this);
        tv_live_stream.setVisibility(SharedPreferencesUtil.getIsActivePushStream(this) ? View.VISIBLE : View.GONE);

        tv_rtmp_status = findViewById(R.id.tv_rtmp_status);
        tv_chosen_tower_info = findViewById(R.id.tv_chosen_tower_info);

        /*ly_info.setVisibility(View.VISIBLE);*/
        String sceneName = App.getInstance().getLoginUserDetailData().getSceneName();
        if (bindTaskInfo != null) {
            if (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_WP.mode) {
                tv_flight_title.setText(sceneName + "精细化巡检");
            } else if (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_POINT_RECORDER.mode) {
                tv_flight_title.setText(sceneName + "智能采点");

            } else if (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_AI_NAV.mode) {
                tv_flight_title.setText(sceneName + "自适应巡检");
            } else if (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_TONG_DAO.mode) {
                tv_flight_title.setText(sceneName + "通道巡检");
            } else if (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_SPECIAL.mode) {
                tv_flight_title.setText(sceneName + "特殊巡检");
            } else if (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_WP_INFRA.mode) {
                tv_flight_title.setText(sceneName + "红外巡检");
            } else {
                tv_flight_title.setText(sceneName + TaskMode.getModeDescription(bindTaskInfo.getTask_mode()));
            }
            tv_load_waypoints.setVisibility(View.GONE);
            tv_record_point.setVisibility(View.GONE);
            tv_record_point_cloud.setVisibility(View.GONE);
            tv_record_bag.setVisibility(View.GONE);
            tv_ai_nav_go.setVisibility(View.GONE);
            maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_IDLE.state;
        } else {
            tv_flight_title.setText("配网2.0");
            //tv_load_waypoints.setVisibility(View.VISIBLE);
            if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {

            }
            tv_record_point.setVisibility(View.VISIBLE);
            tv_record_point_cloud.setVisibility(View.VISIBLE);
            tv_record_bag.setVisibility(View.VISIBLE);
            tv_ai_nav_go.setVisibility(View.VISIBLE);
            maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state;
        }
        refreshMaicroWorkStateBtn();
        peiwangDirectionControl = findViewById(R.id.main_peiwang_direction_control);
        PeiWangNavHandler.getInstance().setDirectionControlUxCallback(new DirectionControlUxCallback() {
            @Override
            public void onGetNextTowerDirection(@Nullable List<Double> preferDirectionList) {
                peiwangDirectionControl.post(() -> {
                    peiwangDirectionControl.showAllDirection(preferDirectionList, false);
                });
            }

            @Override
            public void notifyClearTowerDirection() {
                peiwangDirectionControl.post(() -> peiwangDirectionControl.clearDirection());
            }
        });
        KuaiXunNavHandler.getInstance().setDirectionControlUxCallback(new DirectionControlUxCallback() {
            @Override
            public void onGetNextTowerDirection(@Nullable List<Double> preferDirectionList) {
                peiwangDirectionControl.post(() -> {
                    peiwangDirectionControl.showAllDirection(preferDirectionList, false);
                });
            }

            @Override
            public void notifyClearTowerDirection() {
                peiwangDirectionControl.post(() -> peiwangDirectionControl.clearDirection());
            }
        });
        tv_current_time = findViewById(R.id.tv_current_time);
        tv_app_version = findViewById(R.id.tv_app_version);
        tv_app_version.setText(getCurrentVersionInfo());
        tv_record_standard = findViewById(R.id.tv_record_standard);
        initAINavInfoView();
        initTongDaoAlarmInfoView();
        iv_info_expand = findViewById(R.id.iv_info_expand);
        iv_info_expand.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                /*if (ai_navgoing || WayPointKit.Companion.isInMission()) {
                    aiNavInfoView.setVisibility(View.VISIBLE);
                    iv_info_expand.setVisibility(View.GONE);
                }*/
            }
        });
        tongdao_info_expand = findViewById(R.id.tongdao_info_expand);
        tongdao_info_expand.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isTongDaoTask) {
                    tongDaoAlarmView.setVisibility(View.VISIBLE);
                    tongdao_info_expand.setVisibility(View.GONE);
                }
            }
        });

        btn_find_drone = findViewById(R.id.btn_find_drone);
        btn_find_drone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showFindDroneMenuFragment();
                removeFindDroneCodeFragment();
            }
        });
        aiTowerInfoView = findViewById(R.id.ly_nav_tower_info);
    }

    private boolean isFindDroneMenuShow = false;


    private void removeFindDroneMenuFragment() {
        FragmentManager fragmentManager = getSupportFragmentManager();
        LocationFragment locationFragment = (LocationFragment) fragmentManager.findFragmentById(R.id.location_fragmet);
        if (locationFragment != null) {
            FragmentTransaction fragmentTransaction = fragmentManager.beginTransaction();
            fragmentTransaction.remove(locationFragment);
            fragmentTransaction.commit();
            isFindDroneMenuShow = false;
        }
    }

    private void showFindDroneMenuFragment() {
        FragmentManager fragmentManager = getSupportFragmentManager();
        LocationFragment locationFragment = (LocationFragment) fragmentManager.findFragmentById(R.id.location_fragmet);
        FragmentTransaction fragmentTransaction = fragmentManager.beginTransaction();
        if (isFindDroneMenuShow) {
            fragmentTransaction.remove(locationFragment);
            fragmentTransaction.commit();
            isFindDroneMenuShow = false;
        } else {
            locationFragment = new LocationFragment(new FindDroneCallback() {
                @Override
                public LatLng getRemoteLocation() {
                    return mapWidget.currentRemoteLatLng;
                }

                @Override
                public void updateDroneLocation(LatLng aircarftLocation) {
                    if (mapWidget != null) {
                        mapWidget.updateDroneMarker(aircarftLocation, true, 15f);
                    }

                }

                @Override
                public void updateRemoteLocation(LatLng remoteLocation) {
                    if (mapWidget != null) {
                        mapWidget.updateRemoteMarker(remoteLocation, true);
                    }
                }
            });
            fragmentTransaction.add(R.id.location_fragmet, locationFragment);
            fragmentTransaction.commit();
            isFindDroneMenuShow = true;
        }
    }

    public void removeFindDroneCodeFragment() {
        FragmentManager fragmentManager = getSupportFragmentManager();
        Fragment fragment = fragmentManager.findFragmentByTag("QRC");
        if (fragment instanceof RightMenuFragment) {
            fragmentManager.beginTransaction()
                    .remove(fragment)
                    .commit();
            fragmentManager.popBackStack(); // 如果有需要，可以弹出回退栈
        }
    }

    private void setAllBtnGone() {
        tv_ai_nav_go.setVisibility(View.GONE);
        tv_load_waypoints.setVisibility(View.GONE);
        tv_record_point.setVisibility(View.GONE);
        tv_record_point_cloud.setVisibility(View.GONE);
        tv_record_bag.setVisibility(View.GONE);
        //lensControlWidget.setVisibility(View.GONE);
    }

    private void initAINavInfoView() {
        aiNavInfoView = findViewById(R.id.ly_nav_info);
        aiNavInfoView.setCancelCallback(() -> {
            aiNavInfoView.setVisibility(View.GONE);
            iv_info_expand.setVisibility(View.VISIBLE);
        });
        tv_ai_nav_go_pause = findViewById(R.id.tv_ai_nav_go_pause);
        tv_ai_nav_go_pause.setOnClickListener(v -> {
            if (ai_navgoing) {
                PeiWangNavHandler.getInstance().setPauseStatus(!PeiWangNavHandler.getInstance().isPauseStatus());
                tv_ai_nav_go_pause.setText(PeiWangNavHandler.getInstance().isPauseStatus() ? "继续" : "暂停");
                PeiWangNavHandler.getInstance().handleNotifyNavPause();
            }
        });
        tv_manual_add_point = findViewById(R.id.tv_manual_add_point);
        tv_manual_add_point.setOnClickListener(v -> {
            if (ai_navgoing) {
                PeiWangNavHandler.getInstance().setManualAddPointStage(false);
            }
        });
        tv_manual_collect_tower = findViewById(R.id.tv_manual_collect_tower);
        tv_manual_collect_tower.setOnClickListener(v -> {
            if (ai_navgoing) {
                //开始人工采塔 先 设置参数，防止确认过程中飞机一直识别飞行
                //结束人工采塔 后 设置参数，防止确认过程中飞机已经进入虚拟控制进行飞行
                if ("开始人工采塔".contentEquals(tv_manual_collect_tower.getText())) {
                    PeiWangNavHandler.getInstance().setManualCollectTowerStage(true);
                    AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.start_manual_collect_tower_confirm, false);
                    showManualCollectTowerConfirmDialog(true);
                } else {
                    if (PointRecorder.getInstance().isInRecordMode()) {
                        ToastUtils.setResultToToast("请先结束当前杆塔采集！");
                        AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.finish_current_tower_collect, false);
                        return;
                    }
                    AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.finish_manual_collect_tower_confirm, false);
                    showManualCollectTowerConfirmDialog(false);
                }
            }
        });
    }

    public void refreshAINavPauseVisible() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (tv_ai_nav_go_pause.getVisibility() == View.VISIBLE && !PeiWangNavHandler.getInstance().isFlyToTower()) {
                    tv_ai_nav_go_pause.setVisibility(View.GONE);
                }
                if (tv_ai_nav_go_pause.getVisibility() == View.GONE && PeiWangNavHandler.getInstance().isFlyToTower()) {
                    if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {
                        tv_ai_nav_go_pause.setVisibility(View.VISIBLE);
                    }
                }
            }
        });
    }

    public void refreshAINavManualAddPointVisible() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (tv_manual_add_point.getVisibility() == View.VISIBLE && !PeiWangNavHandler.getInstance().isManualAddPointStage()) {
                    tv_manual_add_point.setVisibility(View.GONE);
                }
                if (tv_manual_add_point.getVisibility() == View.GONE && PeiWangNavHandler.getInstance().isManualAddPointStage()) {
                    tv_manual_add_point.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    public void refreshManualCollectTowerShow(PeiWangNavSetting peiWangNavSetting, boolean show) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (show) {
                    boolean isShow = peiWangNavSetting != null && peiWangNavSetting.isNeedManualCollectTower();
                    tv_manual_collect_tower.setVisibility(isShow ? View.VISIBLE : View.GONE);
                } else {
                    tv_manual_collect_tower.setVisibility(View.GONE);
                }
                tv_manual_collect_tower.setText("开始人工采塔");
                PeiWangNavHandler.getInstance().setManualCollectTowerStage(false);
            }
        });
    }

    private void initTongDaoAlarmInfoView() {
        tongDaoAlarmView = findViewById(R.id.ly_tongdao_alarm);
        tongDaoAlarmView.setCancelCallback(() -> {
            tongDaoAlarmView.setVisibility(View.GONE);
            tongdao_info_expand.setVisibility(View.VISIBLE);
        });
    }

    private void releaseTongDaoAlarmView() {
        tongDaoAlarmView.setVisibility(View.GONE);
        tongdao_info_expand.setVisibility(View.GONE);
        tongDaoAlarmDataList.clear();
    }

    public void rectify(boolean start) {
        if ((start && isFaceRecognition) || (!start && !isFaceRecognition)) {
            return;
        }
        clickRecognition();
    }

    /**
     * 追踪按钮状态切换
     */
    private void clickRecognition() {
        if (!isFaceRecognition) {
            isFaceRecognition = true;
            tv_target_recognition.setSelected(true);
            overYaw.set(false);
            overPitch.set(false);
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    if (isPd) {
                        if (isTongDaoTask) {
                            AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_TongDao_WaiPo_Rectify, true);
                        } else {
                            AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_Nav_go, true);
                        }
                    } else {
                        AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, true);
                    }
                    startRectify(pointHoverTimeForRectify);
                }
            });
        } else {
            stopRectify();
            aiRectifyCacheResults.clear();
            isFaceRecognition = false;
            tv_target_recognition.setSelected(false);
        }
    }

    private boolean canRecordPoint() {
        if (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - (-90.0F)) > 4) {
            ToastUtils.setResultToToast("请飞行到【塔顶正上方】，云台垂下");
            return false;
        }
        Result towerHeadResult = null;
        if (aiRectifyCacheResults != null && aiRectifyCacheResults.size() > 0) {
            for (Result item : aiRectifyCacheResults) {
                if (item != null && item.label == 6) {
                    if (towerHeadResult == null || item.getArea() > towerHeadResult.getArea()) {
                        towerHeadResult = item;
                    }
                }
            }
        }

        if (towerHeadResult == null) {
            return true;
        }

        int width = AiProvider.getBitmapWH().width;
        int height = AiProvider.getBitmapWH().height;
        boolean towerHeadBigEnough = Math.max(towerHeadResult.getWidth() / width, towerHeadResult.getHeight() / height) > 0.2;

        if (!towerHeadBigEnough) {
            ToastUtils.setResultToToast("距塔顶过高，请调整高度");
            return false;
        }

        return true;
    }

    private void clearVisionDirectionSelection() {
        iv_vision_front.setSelected(false);
        iv_vision_back.setSelected(false);
        iv_vision_left.setSelected(false);
        iv_vision_right.setSelected(false);
    }

    /**
     * 初始化DJI控件
     */
    private void initDjiWidgets() {
        fpvWidget_container = findViewById(R.id.fpv_holder);
        primaryFpvWidget = findViewById(R.id.widget_primary_fpv);
        secondaryFPVWidget = findViewById(R.id.widget_secondary_fpv);
        fpvInteractionWidget = findViewById(R.id.widget_fpv_interaction);
        fpvInteractionWidget.setInteractionEnabled(true);
        simulatorControlWidget = findViewById(R.id.widget_simulator_control);
        lensControlWidget = findViewById(R.id.widget_lens_control);
        systemStatusListPanelWidget = findViewById(R.id.widget_panel_system_status_list);
        cameraThermalPanelWidget = findViewById(R.id.panel_thermal_camera_setting);
        visualCameraPanel = findViewById(R.id.panel_visual_camera);
        autoExposureLockWidget = findViewById(R.id.widget_auto_exposure_lock);
        focusModeWidget = findViewById(R.id.widget_focus_mode);
        focalZoomWidget = findViewById(R.id.widget_focal_zoom);
        focusExposureSwitchWidget = findViewById(R.id.widget_focus_exposure_switch);
        exposureSettingsPanel = findViewById(R.id.panel_camera_controls_exposure_settings);
        pfvFlightDisplayWidget = findViewById(R.id.widget_fpv_flight_display_widget);
//        rtkStatusPanel = findViewById(R.id.rtkStatusPanel);
        cameraControlsWidget = findViewById(R.id.widget_camera_controls);
        cameraControlsWidget.getExposureSettingsIndicatorWidget().setStateChangeResourceId(R.id.panel_camera_controls_exposure_settings);
        horizontalSituationIndicatorWidget = findViewById(R.id.widget_horizontal_situation_indicator);
        preFlightStatusWidget = findViewById(R.id.preFlightStatusWidget);
        if (preFlightStatusWidget != null) {
            preFlightStatusWidget.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean shownNow = systemStatusListPanelWidget.getVisibility() == View.VISIBLE;
                    systemStatusListPanelWidget.setVisibility(shownNow ? View.INVISIBLE : View.VISIBLE);
                    onSystemStateListVisibilityChanged();
                }
            });
        }
        systemStatusListPanelWidget.setVisibilityChangedCallback(aBoolean -> {
            onSystemStateListVisibilityChanged();
            return null;
        });
        systemStatusListPanelWidget.registerRcModeChangeListener(mRcModeChangeListener, true);
        widget_simulator_indicator = findViewById(R.id.widget_simulator_indicator);
        if (BuildConfig.DEBUG) {
            if (widget_simulator_indicator != null) {
                widget_simulator_indicator.setOnClickListener(v -> ViewExtensions.toggleVisibility(simulatorControlWidget));
                findViewById(R.id.ly_title).setOnClickListener(v -> ViewExtensions.toggleVisibility(simulatorControlWidget));
            }
        }

        horizontalSituationIndicatorWidget = findViewById(R.id.widget_horizontal_situation_indicator);
        hsiView = horizontalSituationIndicatorWidget.findViewById(R.id.pfd_hsi_view);
        hsiView.setPerceptionDistanceWarnListener(new HSIPerceptionLayer.PerceptionDistanceWarnListener() {
            @Override
            public void warn() {
            }

            @Override
            public void stop(byte direction) {
            }

            @Override
            public void distance(float forward, float backward, float left, float right, float up, float down) {
                Log.i(TAG, "避障实时数据，forward:" + forward + ";backward:" + backward + ";left:" + left + ";right:" + right + ";up:" + up + ";down:" + down);
                PeiWangNavHandler.getInstance().updateObstacleDirectionDistance(forward, backward, left, right, up, down);
            }
        });
        MediaDataCenter.getInstance().getCameraStreamManager().addAvailableCameraUpdatedListener(availableCameraUpdatedListener);
        primaryFpvWidget.setOnFPVStreamSourceListener((devicePosition, lensType) -> {
            Log.i(TAG, "OnFPVStreamSource devicePosition :" + devicePosition + ";lensType :" + lensType);
            cameraSourceProcessor.onNext(new CameraSource(devicePosition, lensType));
            Log.i(TAG, "OnFPVStreamSource cameraSourceProcessor :" + cameraSourceProcessor);
        });

        if (AiriaAircraft.isM300() || AiriaAircraft.isM30Series()) {
            secondaryFPVWidget.setSurfaceViewZOrderOnTop(true);
            secondaryFPVWidget.setSurfaceViewZOrderMediaOverlay(true);
        }
        AiriaFlightController.INSTANCE.setOnVirtualStickEnabledListener(() -> {
            runOnUiThread(() -> {
                clearVisionDirectionSelection();
                secondaryFPVWidget.setVisionAssistViewDirection(VisionAssistDirection.AUTO);
            });
            return Unit.INSTANCE;
        });
        systemStatusListPanelWidget.setVisibility(View.INVISIBLE);
        visualCameraPanel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                visualCameraPanel.refreshVisible();
            }
        });
    }

    private final ICameraStreamManager.AvailableCameraUpdatedListener availableCameraUpdatedListener = new ICameraStreamManager.AvailableCameraUpdatedListener() {
        @Override
        public void onAvailableCameraUpdated(@NonNull List<ComponentIndexType> availableCameraList) {
            runOnUiThread(() -> updateFPVWidgetSource(availableCameraList));
        }

        @Override
        public void onCameraStreamEnableUpdate(@androidx.annotation.NonNull java.util.Map<dji.sdk.keyvalue.value.common.ComponentIndexType, java.lang.Boolean> cameraStreamEnableMap) {
            Log.i(TAG, "onCameraStreamEnableUpdate cameraStreamEnableMap:" + cameraStreamEnableMap);
        }
    };

    private void onSystemStateListVisibilityChanged() {
        boolean shownNow = systemStatusListPanelWidget.getVisibility() == View.VISIBLE;
        if (shownNow) {
            ly_info.setVisibility(View.GONE);
            tv_load_waypoints.setVisibility(View.GONE);
            /*tv_record_point.setVisibility(View.GONE);
            tv_ai_nav_go.setVisibility(View.GONE);*/
            /*ly_work_state.setVisibility(View.GONE);*/
            //tv_simulate.setVisibility(View.GONE);
            tv_target_recognition.setVisibility(View.GONE);
            tv_record_frame.setVisibility(View.GONE);
            //lensControlWidget.setVisibility(View.GONE);
            if (iv_info_expand.getVisibility() == View.VISIBLE) {
                iv_info_expand.setVisibility(View.INVISIBLE);
            }
            if (tongdao_info_expand.getVisibility() == View.VISIBLE) {
                tongdao_info_expand.setVisibility(View.INVISIBLE);
            }
            /*if (aiNavInfoView.getVisibility() == View.VISIBLE) {
                aiNavInfoView.setVisibility(View.INVISIBLE);
            }*/
            if (tongDaoAlarmView.getVisibility() == View.VISIBLE) {
                tongDaoAlarmView.setVisibility(View.INVISIBLE);
            }
            if (tv_ai_nav_go_pause.getVisibility() == View.VISIBLE) {
                tv_ai_nav_go_pause.setVisibility(View.INVISIBLE);
            }
        } else {
            if (isMapMini) {
                /*ly_work_state.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);*/
                lensControlWidget.setVisibility(/*isNavGoDialogShow ? View.GONE :*/ View.VISIBLE);
                if (tongDaoAlarmView.getVisibility() == View.INVISIBLE) {
                    tongDaoAlarmView.setVisibility(View.VISIBLE);
                }
                if (tongdao_info_expand.getVisibility() == View.INVISIBLE) {
                    tongdao_info_expand.setVisibility(View.VISIBLE);
                }
                if (ai_navgoing) {
                    if (!isNavGoDialogShow) {
                        if (tv_ai_nav_go_pause.getVisibility() == View.INVISIBLE) {
                            if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {
                                tv_ai_nav_go_pause.setVisibility(View.VISIBLE);
                            }
                        }
                        /*if (aiNavInfoView.getVisibility() == View.INVISIBLE) {
                            aiNavInfoView.setVisibility(View.VISIBLE);
                        }*/
                        if (iv_info_expand.getVisibility() == View.INVISIBLE) {
                            iv_info_expand.setVisibility(View.VISIBLE);
                        }
                    }
                } else {
                    /*if (aiNavInfoView.getVisibility() == View.INVISIBLE) {
                        aiNavInfoView.setVisibility(View.VISIBLE);
                    }*/
                    if (iv_info_expand.getVisibility() == View.INVISIBLE) {
                        iv_info_expand.setVisibility(View.VISIBLE);
                    }
                }
                if (bindTaskInfo == null) {
                    //tv_load_waypoints.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);
                    if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {

                    }
                    /*tv_record_point.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);
                    tv_ai_nav_go.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);*/
                }
                //tv_simulate.setVisibility(BuildConfig.DEBUG ? (isNavGoDialogShow ? View.GONE : View.VISIBLE) : View.GONE);
                //tv_target_recognition.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? (isNavGoDialogShow ? View.GONE : View.VISIBLE) : View.GONE);
                tv_target_recognition.setVisibility(View.GONE);
                //tv_record_frame.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? (isNavGoDialogShow ? View.GONE : View.VISIBLE) : View.GONE);
                btn_find_drone.setVisibility(View.GONE);
                removeFindDroneMenuFragment();
                removeFindDroneCodeFragment();
            }
            /*if (bindTaskInfo == null && App.isPdNoPopDemo) {
                setAllBtnGone();
            }*/
        }
    }

    AtomicBoolean isMapResizing = new AtomicBoolean(false);

    private void togglePointCloudFullScreen() {
        if (cl_main_content == null || cl_main_point_cloud == null) return;
        //在动画中明确排除干扰项 ：
        //通过 transition.excludeTarget() 明确指示 TransitionManager 在动画期间忽略 widget_panel_system_status_list (系统状态列表) 和 ly_settings (设置面板)。
        // 这可以彻底避免布局变化引发的意外重绘或唤醒。修复点云放大时widget_panel_system_status_list界面闪现的问题
        android.transition.AutoTransition transition = new android.transition.AutoTransition();
        transition.addTarget(R.id.cl_main_point_cloud);
        transition.addTarget(R.id.cl_map_view);
        transition.addTarget(R.id.cl_fpv_holder);
        transition.excludeTarget(R.id.widget_panel_system_status_list, true);
        transition.excludeTarget(R.id.ly_settings, true);
        android.transition.TransitionManager.beginDelayedTransition(cl_main_content, transition);
        ConstraintSet set = new ConstraintSet();
        set.clone(cl_main_content);

        if (!isPointCloudFullScreen) {
            // 放大至全屏
            set.clear(R.id.cl_main_point_cloud);
            set.connect(R.id.cl_main_point_cloud, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP);
            set.connect(R.id.cl_main_point_cloud, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM);
            set.connect(R.id.cl_main_point_cloud, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START);
            set.connect(R.id.cl_main_point_cloud, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END);
            set.constrainWidth(R.id.cl_main_point_cloud, ConstraintSet.MATCH_CONSTRAINT);
            set.constrainHeight(R.id.cl_main_point_cloud, ConstraintSet.MATCH_CONSTRAINT);
            cl_main_content.bringChildToFront(cl_main_point_cloud);

            isPointCloudFullScreen = true;
        } else {
            // 缩小至现有大小（恢复原状）
            set.clear(R.id.cl_main_point_cloud);
            set.connect(R.id.cl_main_point_cloud, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP);
            set.connect(R.id.cl_main_point_cloud, ConstraintSet.BOTTOM, R.id.cl_map_view, ConstraintSet.TOP);
            set.connect(R.id.cl_main_point_cloud, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START);
            set.connect(R.id.cl_main_point_cloud, ConstraintSet.END, R.id.cl_fpv_holder, ConstraintSet.START);
            set.setHorizontalWeight(R.id.cl_main_point_cloud, 1.0f);
            set.setVerticalWeight(R.id.cl_main_point_cloud, 3.0f);
            set.constrainWidth(R.id.cl_main_point_cloud, 0);
            set.constrainHeight(R.id.cl_main_point_cloud, 0);

            // 确保全屏切回来后，层级恢复，避免遮挡其他视图
            cl_main_content.bringChildToFront(cl_fpv_holder);
            cl_main_content.bringChildToFront(cl_map_view);
            cl_main_content.bringChildToFront(findViewById(R.id.cl_ai_info_view));

            isPointCloudFullScreen = false;
        }

        set.applyTo(cl_main_content);

        // 尝试触发 PointCloud SurfaceView 刷新
        if (main_point_cloud_preview != null) {
            main_point_cloud_preview.requestLayout();
        }
    }

    private void toggleMapFullScreen() {
        if (cl_main_content == null || cl_map_view == null) return;

        android.transition.TransitionManager.beginDelayedTransition(cl_main_content);
        ConstraintSet set = new ConstraintSet();
        set.clone(cl_main_content);

        if (!isMapFullScreen) {
            // 放大至全屏
            set.clear(R.id.cl_map_view);
            set.connect(R.id.cl_map_view, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP);
            set.connect(R.id.cl_map_view, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM);
            set.connect(R.id.cl_map_view, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START);
            set.connect(R.id.cl_map_view, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END);
            set.constrainWidth(R.id.cl_map_view, ConstraintSet.MATCH_CONSTRAINT);
            set.constrainHeight(R.id.cl_map_view, ConstraintSet.MATCH_CONSTRAINT);
            cl_main_content.bringChildToFront(cl_map_view);

            isMapFullScreen = true;
            isMapMini = false;
        } else {
            // 缩小至现有大小（恢复原状）
            set.clear(R.id.cl_map_view);
            set.connect(R.id.cl_map_view, ConstraintSet.TOP, R.id.cl_main_point_cloud, ConstraintSet.BOTTOM);
            set.connect(R.id.cl_map_view, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM);
            set.connect(R.id.cl_map_view, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START);
            set.connect(R.id.cl_map_view, ConstraintSet.END, R.id.cl_ai_info_view, ConstraintSet.START);
            set.setHorizontalWeight(R.id.cl_map_view, 1.0f);
            set.setVerticalWeight(R.id.cl_map_view, 1.0f);
            set.constrainWidth(R.id.cl_map_view, 0);
            set.constrainHeight(R.id.cl_map_view, 0);

            // 确保全屏切回来后，层级恢复，避免遮挡其他视图
            cl_main_content.bringChildToFront(cl_main_point_cloud);
            cl_main_content.bringChildToFront(cl_fpv_holder);
            cl_main_content.bringChildToFront(findViewById(R.id.cl_ai_info_view));

            isMapFullScreen = false;
            isMapMini = true;
        }

        set.applyTo(cl_main_content);
        if (mapWidget != null) {
            mapWidget.setMapMini(!isMapFullScreen);
        }
    }

    private void setParamsWhenMapChanged() {
        if (windowWidth < 1 || windowHeight < 1) {
            return;
        }
        if (isMapResizing.compareAndSet(false, true)) {
            ConstraintSet set = new ConstraintSet();
            primaryFpvWidget.destroyDecoder();
            if (isMapMini) {
                //放大地图
                resizeViews(mapWidget, primaryFpvWidget);
                amap_enlarge.setOnClickListener(view -> toggleMapFullScreen());
                fpvInteractionWidget.setInteractionEnabled(false);
                primaryFpvWidget.setCameraNameTextSize(8);
                primaryFpvWidget.setCameraSideTextSize(8);
                //更改约束布局
                set.clone(fpvWidget_container);
                set.clear(R.id.widget_primary_fpv);
                set.connect(R.id.widget_primary_fpv, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, widgetRightMargin);
                set.connect(R.id.widget_primary_fpv, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, widgetBottomMargin);
                set.clear(R.id.maicro_amap_widget);
                set.connect(R.id.maicro_amap_widget, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, 0);
                set.connect(R.id.maicro_amap_widget, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, 0);
//            set.connect(R.id.maicro_amap_widget, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP, widgetTopMargin);
                set.applyTo(fpvWidget_container);
                fpvWidget_container.bringChildToFront(primaryFpvWidget);
                fpvWidget_container.bringChildToFront(amap_enlarge);
                fpvWidget_container.bringChildToFront(tv_drone_location);
                root_view.bringChildToFront(ll_drone_top_bar);
                root_view.bringChildToFront(ly_fpv_Operation);
                ly_fpv_dji.setVisibility(View.GONE);
                ly_info.setVisibility(View.GONE);
                //tv_simulate.setVisibility(View.GONE);
                tv_target_recognition.setVisibility(View.GONE);
                tv_record_frame.setVisibility(View.GONE);
                //lensControlWidget.setVisibility(View.GONE);
                if (aiNavInfoView.getVisibility() == View.VISIBLE) {
                    aiNavInfoView.setVisibility(View.INVISIBLE);
                }
                if (iv_info_expand.getVisibility() == View.VISIBLE) {
                    iv_info_expand.setVisibility(View.INVISIBLE);
                }
                if (tongdao_info_expand.getVisibility() == View.VISIBLE) {
                    tongdao_info_expand.setVisibility(View.INVISIBLE);
                }
                if (tv_ai_nav_go_pause.getVisibility() == View.VISIBLE) {
                    tv_ai_nav_go_pause.setVisibility(View.INVISIBLE);
                }
                if (tongDaoAlarmView.getVisibility() == View.VISIBLE) {
                    tongDaoAlarmView.setVisibility(View.INVISIBLE);
                }
                if (ly_widget_secondary_fpv.getVisibility() == View.VISIBLE) {
                    fpvWidget_container.bringChildToFront(ly_widget_secondary_fpv);
                    secondaryFPVWidget.setSurfaceViewZOrderOnTop(true);
                    secondaryFPVWidget.setSurfaceViewZOrderMediaOverlay(true);
                }
                primaryFpvWidget.setSurfaceViewZOrderOnTop(true);
                primaryFpvWidget.setSurfaceViewZOrderMediaOverlay(true);
                isMapMini = false;
                mapWidget.setMapMini(false);
                primaryFpvWidget.refreshVideoSize(widgetWidth, widgetHeight);
                primaryFpvWidget.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        isMapResizing.set(false);
                    }
                }, 1_000); //延迟避免看到黑屏
                btn_find_drone.setVisibility(View.VISIBLE);
            } else {
                //缩小地图
                resizeViews(primaryFpvWidget, mapWidget);
                updateInteractionEnabled();
                primaryFpvWidget.setCameraNameTextSize(14);
                primaryFpvWidget.setCameraSideTextSize(14);
                set.clone(fpvWidget_container);
                set.clear(R.id.maicro_amap_widget);
                set.connect(R.id.maicro_amap_widget, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, widgetRightMargin);
                set.connect(R.id.maicro_amap_widget, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, widgetBottomMargin);
                set.clear(R.id.widget_primary_fpv);
                set.connect(R.id.widget_primary_fpv, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, 0);
                set.connect(R.id.widget_primary_fpv, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, 0);
//            set.connect(R.id.widget_primary_fpv, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP, widgetTopMargin);
                set.applyTo(fpvWidget_container);

                fpvWidget_container.bringChildToFront(fpvInteractionWidget);  //这个需要在最前面，事件才能响应
                fpvWidget_container.bringChildToFront(mapWidget);
                fpvWidget_container.bringChildToFront(amap_enlarge);
                fpvWidget_container.bringChildToFront(tv_drone_location);
                primaryFpvWidget.setSurfaceViewZOrderOnTop(false);
                primaryFpvWidget.setSurfaceViewZOrderMediaOverlay(false);
                if (ly_widget_secondary_fpv.getVisibility() == View.VISIBLE) {
                    fpvWidget_container.bringChildToFront(ly_widget_secondary_fpv);
                    secondaryFPVWidget.setSurfaceViewZOrderOnTop(false);
                    secondaryFPVWidget.setSurfaceViewZOrderMediaOverlay(false);
                }
                ly_fpv_dji.setVisibility(View.VISIBLE);
                tv_chosen_tower_info.setVisibility(View.GONE);
                lensControlWidget.setVisibility(/*isNavGoDialogShow ? View.GONE : */View.VISIBLE);
                if (tongDaoAlarmView.getVisibility() == View.INVISIBLE) {
                    tongDaoAlarmView.setVisibility(View.VISIBLE);
                }
                if (tongdao_info_expand.getVisibility() == View.INVISIBLE) {
                    tongdao_info_expand.setVisibility(View.VISIBLE);
                }
                if (ai_navgoing) {
                    if (!isNavGoDialogShow) {
                        if (tv_ai_nav_go_pause.getVisibility() == View.INVISIBLE) {
                            if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {
                                tv_ai_nav_go_pause.setVisibility(View.VISIBLE);
                            }
                        }
                        /*if (aiNavInfoView.getVisibility() == View.INVISIBLE) {
                            aiNavInfoView.setVisibility(View.VISIBLE);
                        }*/
                        if (iv_info_expand.getVisibility() == View.INVISIBLE) {
                            iv_info_expand.setVisibility(View.VISIBLE);
                        }
                    }
                } else {
                    /*if (aiNavInfoView.getVisibility() == View.INVISIBLE) {
                        aiNavInfoView.setVisibility(View.VISIBLE);
                    }*/
                    if (iv_info_expand.getVisibility() == View.INVISIBLE) {
                        iv_info_expand.setVisibility(View.VISIBLE);
                    }
                }
                if (bindTaskInfo == null) {
                    //tv_load_waypoints.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);
                    if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {

                    }
                    tv_record_point.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);
                    tv_record_point_cloud.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);
                    tv_record_bag.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);
                    tv_ai_nav_go.setVisibility(isNavGoDialogShow ? View.GONE : View.VISIBLE);
                }
                //tv_simulate.setVisibility(BuildConfig.DEBUG ? (isNavGoDialogShow ? View.GONE : View.VISIBLE) : View.GONE);
                //tv_target_recognition.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? (isNavGoDialogShow ? View.GONE : View.VISIBLE) : View.GONE);
                tv_target_recognition.setVisibility(View.GONE);
                //tv_record_frame.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? (isNavGoDialogShow ? View.GONE : View.VISIBLE) : View.GONE);
                if (bindTaskInfo == null && App.isPdNoPopDemo) {
                    setAllBtnGone();
                }
                isMapMini = true;
                mapWidget.setMapMini(true);
                primaryFpvWidget.refreshVideoSize(windowWidth, windowHeight); //有黑屏，尽量提前
                primaryFpvWidget.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        isMapResizing.set(false);
                    }
                }, 1_000); //延迟避免看到黑屏
                btn_find_drone.setVisibility(View.GONE);
                removeFindDroneMenuFragment();
                removeFindDroneCodeFragment();
            }
        }
    }

    private void refreshWpTowerPointData() {
        Log.i(TAG, "refreshWpTowerPointData finishTaskDataBeanList:" + GsonUtil.getJsonString(finishTaskDataBeanList));
        if (!finishTaskDataBeanList.isEmpty()) {
            for (int i = 0; i < wpChosenTowerPointDatas.size(); i++) {
                for (int i1 = 0; i1 < wpChosenTowerPointDatas.get(i).getWayPointList().size(); i1++) {
                    PointSimpleData pointSimpleData = wpChosenTowerPointDatas.get(i).getWayPointList().get(i1);
                    for (int i2 = 0; i2 < finishTaskDataBeanList.size(); i2++) {
                        TaskDataBean taskDataBean = finishTaskDataBeanList.get(i2);
                        Log.i(TAG, "refreshWpTowerPointData mediaName equals:" + pointSimpleData.getMediaName().equals(taskDataBean.getMediaName()));
                        if (pointSimpleData.getMediaName().equals(taskDataBean.getMediaName())) {
                            pointSimpleData.setShoot(false);
                        }
                    }
                }
                Log.i(TAG, "refreshWpTowerPointData getPhotoCount:" + wpChosenTowerPointDatas.get(i).getPhotoCount());
                if (wpChosenTowerPointDatas.get(i).getPhotoCount() == 0) {
                    wpChosenTowerPointDatas.get(i).setFinished(true);
                    updateWpFinishTower(wpChosenTowerPointDatas.get(i));
                }
            }
        }
    }

    public void initTaskMapTower() {
        if (bindTaskInfo != null && bindTaskInfo.getTowerPointDataList() != null && !bindTaskInfo.getTowerPointDataList().isEmpty()) {
            FileUtil.printLongText(TAG, "initTaskMapTower task_mode : " + bindTaskInfo.getTask_mode() + " " + bindTaskInfo.getPatrolType());
            FileUtil.printLongText(TAG, "initTaskMapTower towerPointData: " + bindTaskInfo.getTowerPointDataList().size() + " " + GsonUtil.getJsonString(bindTaskInfo.getTowerPointDataList()));
            mapWidget.showTaskMapMarkers(bindTaskInfo, maicroWorkState);
            mapWidget.refreshMarkersVisible();
        }
    }

    public void addMapTowerMarker(TowerPointData towerPointData) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mapWidget.addMapTowerMarkers(towerPointData);
            }
        });
    }

    public void updateWpFinishTower(TowerPointData towerPointData) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mapWidget.updateWpFinishTower(towerPointData);
            }
        });
    }

    public void updateWpInspectingTower() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mapWidget.updateWpInspectingTower();
            }
        });
    }

    private void hideOtherPanels(@Nullable View widget) {
        View[] panels = {simulatorControlWidget};
        for (View panel : panels) {
            if (widget != panel) {
                panel.setVisibility(View.GONE);
            }
        }
    }

    private void updateFPVWidgetSource(List<ComponentIndexType> availableCameraList) {
        Log.i(TAG, "availableCameraList= " + JsonUtil.toJson(availableCameraList));
        if (availableCameraList == null) {
            return;
        }

        ArrayList<ComponentIndexType> cameraList = new ArrayList<>(availableCameraList);

        //没有数据
        if (cameraList.isEmpty()) {
            secondaryFPVWidget.setVisibility(View.GONE);
            return;
        }

        //仅一路数据
        if (cameraList.size() == 1) {
            primaryFpvWidget.updateVideoSource(availableCameraList.get(0));
            secondaryFPVWidget.setVisibility(View.GONE);
            return;
        }

        //大于两路数据
        ComponentIndexType primarySource = getSuitableSource(cameraList, ComponentIndexType.LEFT_OR_MAIN);
        primaryFpvWidget.updateVideoSource(primarySource);
        cameraList.remove(primarySource);

        ComponentIndexType secondarySource;
        String cameraType = AiriaDroneStatus.getDroneStatus().cameraType;
        if (CameraType.M4T.name().equals(cameraType) || CameraType.M4E.name().equals(cameraType)) {
            secondarySource = ComponentIndexType.VISION_ASSIST;
        } else {
            secondarySource = getSuitableSource(cameraList, ComponentIndexType.FPV);
        }
        secondaryFPVWidget.updateVideoSource(secondarySource);

        secondaryFPVWidget.setVisibility(View.VISIBLE);
    }

    private ComponentIndexType getSuitableSource(List<ComponentIndexType> cameraList, ComponentIndexType defaultSource) {
        if (cameraList.contains(ComponentIndexType.LEFT_OR_MAIN)) {
            return ComponentIndexType.LEFT_OR_MAIN;
        } else if (cameraList.contains(ComponentIndexType.RIGHT)) {
            return ComponentIndexType.RIGHT;
        } else if (cameraList.contains(ComponentIndexType.UP)) {
            return ComponentIndexType.UP;
        } else if (cameraList.contains(ComponentIndexType.VISION_ASSIST)) {
            return ComponentIndexType.VISION_ASSIST;
        }
        return defaultSource;
    }

    private void initClickListener() {
        fpv_enlarge.setOnClickListener(v -> {
            if (!isMapMini) {
                setParamsWhenMapChanged();
            }
            swapVideoSource();
        });

        amap_enlarge.setOnClickListener(v -> {
            toggleMapFullScreen();
        });
        secondaryFPVWidget.setOnClickListener(v -> {
            if (!isMapMini) {
                setParamsWhenMapChanged();
            }
            swapVideoSource();
        });
        primaryFpvWidget.setOnClickListener(v -> {
            if (!isMapMini) {
                setParamsWhenMapChanged();
            }
        });

        /*mapWidget.getAMap().setOnMapClickListener(v -> {
            if (isMapMini) {
                setParamsWhenMapChanged();
            }
        });*/
        mapWidget.getAMap().setOnMapClickListener(latLng -> {
            toggleMapFullScreen();
        });
    }

    private void removeChannelStateListener() {
        IVideoChannel primaryChannel = MediaDataCenter.getInstance().getVideoStreamManager().getAvailableVideoChannel(VideoChannelType.PRIMARY_STREAM_CHANNEL);
        IVideoChannel secondaryChannel = MediaDataCenter.getInstance().getVideoStreamManager().getAvailableVideoChannel(VideoChannelType.SECONDARY_STREAM_CHANNEL);
        if (primaryChannel != null) {
            primaryChannel.removeVideoChannelStateChangeListener(primaryChannelStateListener);
        }
        if (secondaryChannel != null) {
            secondaryChannel.removeVideoChannelStateChangeListener(secondaryChannelStateListener);
        }
    }


    private boolean isThermalMode = false;//当前是红外模式

    private void onCameraSourceUpdated(ComponentIndexType devicePosition, CameraLensType lensType) {
        LogUtils.i(TAG, "onCameraSourceUpdated", devicePosition, lensType);
//        if (lensType != CameraLensType.UNKNOWN && lensType != CameraLensType.CAMERA_LENS_DEFAULT) {
        isThermalMode = lensType.value() == CameraLensType.CAMERA_LENS_THERMAL.value();
        fpvInteractionWidget.updateCameraSource(devicePosition, lensType);
        fpvInteractionWidget.updateGimbalIndex(CommonUtils.getGimbalIndex(devicePosition));
        lensControlWidget.updateCameraSource(devicePosition, lensType);
        cameraThermalPanelWidget.updateCameraSource(devicePosition, lensType);
        visualCameraPanel.updateCameraSource(devicePosition, lensType);
        if (autoExposureLockWidget != null) {
            autoExposureLockWidget.updateCameraSource(devicePosition, lensType);
        }
        if (focusModeWidget != null) {
            focusModeWidget.updateCameraSource(devicePosition, lensType);
        }
        if (focusExposureSwitchWidget != null) {
            focusExposureSwitchWidget.updateCameraSource(devicePosition, lensType);
        }
        focalZoomWidget.updateCameraSource(devicePosition, lensType);
        cameraControlsWidget.updateCameraSource(devicePosition, lensType);
        exposureSettingsPanel.updateCameraSource(devicePosition, lensType);
        horizontalSituationIndicatorWidget.updateCameraSource(devicePosition, lensType);
        updateViewVisibility(devicePosition, lensType);
        updateInteractionEnabled();
//        }
    }

    private void updateViewVisibility(ComponentIndexType devicePosition, CameraLensType lensType) {
        //只在fpv下显示
        pfvFlightDisplayWidget.setVisibility(CameraUtil.isFPVTypeView(devicePosition) ? View.VISIBLE : View.INVISIBLE);
        tv_thermal_zoom_together.setVisibility(CameraUtil.isFPVTypeView(devicePosition) || lensType != CameraLensType.CAMERA_LENS_THERMAL ? View.GONE : View.VISIBLE);
        //fpv下不显示
        lensControlWidget.setVisibility(CameraUtil.isFPVTypeView(devicePosition) ? View.INVISIBLE : View.VISIBLE);
        cameraThermalPanelWidget.setVisibility(CameraUtil.isFPVTypeView(devicePosition) ? View.INVISIBLE : View.VISIBLE);
        visualCameraPanel.setVisibility(CameraUtil.isFPVTypeView(devicePosition) ? View.INVISIBLE : View.VISIBLE);
        /*int FocusAndExposureVisibility = CameraUtil.isFPVTypeView(devicePosition) || lensType == CameraLensType.CAMERA_LENS_THERMAL ? View.INVISIBLE : View.VISIBLE;
        autoExposureLockWidget.setVisibility(FocusAndExposureVisibility);
        focusModeWidget.setVisibility(FocusAndExposureVisibility);
        focusExposureSwitchWidget.setVisibility(FocusAndExposureVisibility);*/
        cameraControlsWidget.setVisibility(CameraUtil.isFPVTypeView(devicePosition) ? View.INVISIBLE : View.VISIBLE);
//        cameraConfigBackground.setVisibility(CameraUtil.isFPVTypeView(devicePosition) ? View.INVISIBLE : View.VISIBLE);
        horizontalSituationIndicatorWidget.setSimpleModeEnable(!CameraUtil.isFPVTypeView(devicePosition));


        //有其他的显示逻辑，这里确保fpv下不显示
        if (CameraUtil.isFPVTypeView(devicePosition)) {
            exposureSettingsPanel.setVisibility(View.GONE);
        }

        //只在部分len下显示
        cameraThermalPanelWidget.setVisibility(CameraUtil.isThermal(lensType) ? View.VISIBLE : View.INVISIBLE);
        if (CameraUtil.isThermal(lensType)) {
            visualCameraPanel.setVisibility(View.GONE);
        }

        if (isThermalMode) {
            //做一些事情
            if (ThermalDataOperation.isThermalDataNotNull()) {
                cameraThermalPanelWidget.updateStatus(ThermalDataOperation.cameraThermalData);
                fpvInteractionWidget.showValue();
            }
        }
    }

    /**
     * Helper method to resize the FPV and Map Widgets.
     *
     * @param viewToEnlarge The view that needs to be enlarged to full screen.
     * @param viewToShrink  The view that needs to be shrunk to a thumbnail.
     */
    private void resizeViews(View viewToEnlarge, View viewToShrink) {
        //enlarge first widget
        ResizeAnimation enlargeAnimation = new ResizeAnimation(viewToEnlarge, widgetWidth, widgetHeight, windowWidth, windowHeight);
        viewToEnlarge.startAnimation(enlargeAnimation);

        //shrink second widget
        ResizeAnimation shrinkAnimation = new ResizeAnimation(viewToShrink, windowWidth, windowHeight, widgetWidth, widgetHeight);
        viewToShrink.startAnimation(shrinkAnimation);
    }

    /**
     * Swap the video sources of the FPV and secondary FPV widgets.
     */
    private void swapVideoSource() {
        ComponentIndexType primarySource = primaryFpvWidget.getWidgetModel().getCameraIndex();
        ComponentIndexType secondarySource = secondaryFPVWidget.getWidgetModel().getCameraIndex();
        //两个source都存在的情况下才进行切换
        if (primarySource != ComponentIndexType.UNKNOWN && secondarySource != ComponentIndexType.UNKNOWN) {
            primaryFpvWidget.updateVideoSource(secondarySource);
            secondaryFPVWidget.updateVideoSource(primarySource);
        }
    }

    private void updateInteractionEnabled() {
        fpvInteractionWidget.setInteractionEnabled(!CameraUtil.isFPVTypeView(primaryFpvWidget.getWidgetModel().getCameraIndex()));
    }


    private boolean isNotInSimulation() {
        boolean simulateOff = (simulateOn == null || !simulateOn);
        Log.i(TAG, "检查仿真开关:" + simulateOn);
        return simulateOff;
    }

    private String previewPath = "";//图片预览路径

    private void setShootCallbackAndDroneActionCallback() {
        Log.i(TAG, "设置拍照监听");
        previewPath = "";
        AiriaCamera.setPhotoAspectRatio(PhotoRatio.RATIO_4COLON3);
        AiriaCamera.Companion.setAF();
        AiriaCamera.Companion.resetZoom(2);
        if (focusExposureSwitchWidget != null) {
            focusExposureSwitchWidget.changeToSpot();
        }
        AiriaCamera.Companion.setCameraShootCallback(1, new CameraCallback() {
            @Override
            public void shooting() {
                Log.i(TAG, "shooting");
                if (pointRecorder.isInRecordMode()) {
                    if (pointRecorder.pointRecordMode() == 0 && !canRecordPoint()) {
                        return;
                    }
                    //执行采点处理
                    pointRecorder.recordShotPoint(MainActivity.this, isNotInSimulation());
                } else {
                    //非采点模式下的处理
                    String tmpFileName = DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + ".jpg";
                    //在刷新当前拍照点位记录时，如果上一个点位记录未经过拍照消耗，缓存一下
                    if (currentTaskDataBean != null && !currentTaskDataBean.isShot()) {
                        cachePreTaskDataBean = currentTaskDataBean;
                    } else {
                        cachePreTaskDataBean = null;
                    }
                    //如果当前按了多次拍照键，此时已经在处理拍照点了，需要保存下currentTaskDataBean，后面currentTaskDataBean会被重置
                    if (currentTaskDataBean != null && PeiWangNavHandler.getInstance().isAddPoint()) {
                        preTaskDataBean = currentTaskDataBean.getFullCopy();
                    }
                    currentTaskDataBean = wayPointKit.getCurrentTaskDataBean();
                    if (currentTaskDataBean != null) {
                        //航点任务处理拍照中部份
                        if (currentPreviewImageTimeAndIndexData != null) {
                            currentPreviewImageTimeAndIndexData.addPhotoIndex(currentTaskDataBean.getPhotoIndexInTask());
                        }
                        tmpFileName = tmpFileName.replace(".jpg",
                                App.APPEND_STR + currentTaskDataBean.getPhotoIndexInTask() + ".jpg");
                        Log.i(TAG, "架次" + currentShootSnapFolder + "新增一张照片" + currentTaskDataBean.getMediaName());
                        currentTaskDataBean.addPreviewFileShortPath(currentShootSnapFolder + "/" + tmpFileName);
                    } else {
                        //AI自适应处理塔顶采点的拍照
                        //todo 当前是拍照前先关联TaskDataBean,未来没有到塔之前手动采集的点位需要关联taskdata再更新
                        if (currentLineTowerTaskData != null && currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().size() > currentPeiWangTaskShootCount) {
                            currentTaskDataBean = currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().get(currentPeiWangTaskShootCount);
                            Log.i(TAG_AI, "shooting AI塔顶上方的拍照点位： " + currentTaskDataBean.getDevicePartName());
                            if (currentPreviewImageTimeAndIndexData != null) {
                                currentPreviewImageTimeAndIndexData.addPhotoIndex(currentTaskDataBean.getPhotoIndexInTask());
                            }
                            tmpFileName = tmpFileName.replace(".jpg",
                                    App.APPEND_STR + currentTaskDataBean.getPhotoIndexInTask() + ".jpg");
                            Log.i(TAG, "架次" + currentShootSnapFolder + "新增一张照片" + currentTaskDataBean.getMediaName());
                            currentTaskDataBean.addPreviewFileShortPath(currentShootSnapFolder + "/" + tmpFileName);
                            //截图照片路径更新，存储截图信息
                            AiriaThreadPoolManager.execute(new Runnable() {
                                @Override
                                public void run() {
                                    if (isPd) {
                                        PeiwangTaskManager.updateLineTowerPhotoInfo(currentTaskDataBean, currentLineTowerTaskData);
                                    } else {
                                        KuaiXunTaskManager.updateLineTowerPhotoInfo(currentTaskDataBean, currentLineTowerTaskData);
                                    }
                                }
                            });
                            currentPeiWangTaskShootCount++;
                        } else {
                            //AI自适应记录拍照点，是除塔顶六个点以外的手动采集的点位
                            if (ai_navgoing && isPd
                                    && currentLineTowerTaskData != null
                                    && (PeiWangNavHandler.getInstance().isFlyToTower() || PeiWangNavHandler.getInstance().isManualAddPointStage())
                                    && !PeiWangNavHandler.getInstance().isAddPoint() && !PeiWangNavHandler.getInstance().isManualCollectTowerStage()) {
                                PeiWangNavHandler.getInstance().setAddPoint(true);
                                PointSimpleData pointSimpleData = getCurrentPointSimpleData();
                                if (pointSimpleData == null) {
                                    PeiWangNavHandler.getInstance().setAddPoint(false);
                                    return;
                                }
                                //补点的TaskDataBean提前创建而非对话框确认之后，
                                //为了修复本架次第一个点位是补采拍照点，onNewPhoto在确认框命名更新数据之前，导致后面的拍照点的data都会错位。
                                currentTaskDataBean = new TaskDataBean();
                                int photoIndex = currentLineTowerTaskData.getLastPhotoIndexInTask() + currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().size() + currentLineTowerTaskData.getNextTowerExtraTaskDataBeans().size();
                                String tmpFileName1 = tmpFileName.replace(".jpg", App.APPEND_STR + photoIndex + ".jpg");
                                if (chooseDirectionDialog != null && chooseDirectionDialog.isShowing()) {
                                    chooseDirectionDialog.dismiss();
                                }
                                tmpFileName = tmpFileName1;
                                previewPath = currentShootSnapPath + tmpFileName;
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        chooseDirectionDialog = new ChooseDirectionDialog(MainActivity.this, new onDialogButtonClickCallback() {
                                            @Override
                                            public void onPositiveClick() {
                                                PeiWangNavHandler.getInstance().setAddPoint(false);
                                                chooseDirectionDialog.dismiss();
                                                pointSimpleData.setShoot(true);
                                                pointSimpleData.setManualAdd(true);
                                                pointSimpleData.setDevicePartName(chooseDirectionDialog.getDevicePartName());
                                                //补点也需要保存对应的拍摄照片数据,基本上补点的照片已经生成，所以重新创建并填充数据
                                                Log.i(TAG_AI, "shooting AI补点操作 11");
                                                pointSimpleData.setShotPointPack(AIPhotoRecorder.buildNewData("默认"));
                                                AIPhotoRecorder.writePhotoInfo(budian_mediaIndex, budian_fileSize, budian_timeCreated, budian_imageType, budian_dirNo, budian_fileNo, previewPath);
                                                currentTaskDataBean.addPreviewFileShortPath(currentShootSnapFolder + "/" + tmpFileName1);
                                                currentTaskDataBean.setDevicePartName(pointSimpleData.getDevicePartName());
                                                Log.i(TAG, "架次" + currentShootSnapFolder + "新增一张补点照片" + currentTaskDataBean.getDevicePartName());
                                                // TODO: 2024/6/25 这里需要和 preTaskDataBean做好处理
//                                                if (currentTaskDataBean == null) {
//                                                    currentTaskDataBean = preTaskDataBean;
//                                                }
                                                if (chooseDirectionDialog.getBelongType() < 0) {
                                                    Log.i(TAG_AI, "shooting AI补点操作 上基杆塔 ");
                                                    //第一个塔，没有上一级塔
                                                    if (currentLineTowerTaskData == null || currentLineTowerTaskData.getTowerCount() == 0 || currentLineTowerTaskData.getPreTowerPointData() == null) {
                                                        Log.i(TAG_AI, "shooting AI补点操作 第一个塔，没有上一级塔! ");
                                                        ToastUtils.setResultToToast("第一个塔，没有上一级塔!");
                                                        return;
                                                    }
                                                    if (currentLineTowerTaskData.getPreTowerPointData() != null) {
                                                        pointSimpleData.setMediaName(currentLineTowerTaskData.getPreTowerPointData().getName() + App.APPEND_STR + pointSimpleData.getDevicePartName() + ".JPG");
                                                        currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData);
                                                        currentTaskDataBean.setMediaName(pointSimpleData.getMediaName());

                                                        //需要修改拍照点名称，将最后一个参数换为可修改
                                                        AiriaThreadPoolManager.execute(new Runnable() {
                                                            @Override
                                                            public void run() {
                                                                if (currentLineTowerTaskData.getPreTowerPointData() != null) {
                                                                    PeiwangTaskManager.updateTaskDataBean(currentTaskDataBean, currentLineTowerTaskData.getPreTowerPointData(), currentLineTowerTaskData, peiWangAINavigationDialog.isPeiWangTowerNeedThermalPhoto());
                                                                }
                                                            }
                                                        });
                                                        //此时杆塔数目会加1，由于这是上一级塔的点，所以towerIndex需要-1
                                                        currentTaskDataBean.setTowerIndexInTask(currentTaskDataBean.getTowerIndexInTask() - 1);
                                                    } else {
                                                        Log.i(TAG_AI, "shooting AI补点操作 PreTowerPointData 为null");
                                                    }
                                                } else {
                                                    Log.i(TAG_AI, "shooting AI补点操作 下基杆塔");
                                                    if (currentLineTowerTaskData == null) {
                                                        Log.i(TAG_AI, "shooting AI补点操作 currentLineTowerTaskData数据为null");
                                                        return;
                                                    }
                                                    //需要修改拍照点名称，pointSimpleData setDevicePartName设置后再在PeiwangTaskManager中填充
                                                    currentLineTowerTaskData.getNextTowerExtraPoints().add(pointSimpleData);
                                                    currentLineTowerTaskData.getNextTowerExtraTaskDataBeans().add(currentTaskDataBean);
                                                }
                                                if (currentPreviewImageTimeAndIndexData != null) {
                                                    currentPreviewImageTimeAndIndexData.addPhotoIndex(currentTaskDataBean.getPhotoIndexInTask());
                                                }
                                                currentPeiWangTaskShootCount++;
                                            }

                                            @Override
                                            public void onNegativeClick() {
                                                PeiWangNavHandler.getInstance().setAddPoint(false);
                                            }
                                        });
                                        chooseDirectionDialog.setCancelable(false);
                                        chooseDirectionDialog.show();
                                    }
                                });

                            }
                        }
                    }
                    final String finalFileName = tmpFileName;
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            Bitmap bitmap = primaryFpvWidget.getBitmap(width, height);
                            BitmapUtil.saveBitmap(bitmap, currentShootSnapPath + finalFileName);
                            bitmap.recycle();
                            previewPath = currentShootSnapPath + finalFileName;
                        }
                    });
                }
                //不在外面加1，如果有只拍照不做记录时，不记为拍照点
                //改为在塔顶生成点拍照和手动打拍照点时++
                currentTaskShootCount++;
                //基建网格拍照的保存截图
                if (ai_navgoing && !TextUtils.isEmpty(gridLinePreviewPhotoPath)) {
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            Bitmap bitmap1 = primaryFpvWidget.getBitmap(width, height);
                            FileUtil.createDir(gridLinePreviewPhotoPath);
                            String filePath = gridLinePreviewPhotoPath + DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + ".jpg";
                            BitmapUtil.saveBitmap(bitmap1, filePath);
                            bitmap1.recycle();
                        }
                    });
                }
                Log.i(TAG, "shooting 拍照中：" + currentTaskShootCount + " " + currentPeiWangTaskShootCount);

                //航点任务处理
                if (testAIContrast) {
                    AIPhotoCount++;
                }
                wayPointKit.handleMergedPoint();
                boolean shouldResetAfterShoot = !testAIContrast || (AIPhotoCount > 0 && AIPhotoCount % 2 == 0);
                if (WayPointKit.Companion.isInMission() && shouldResetAfterShoot) {
                    //拍完照后回中云台
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Thread.sleep(700);
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                                return;
                            }
                            AiriaCamera.Companion.rotateGimbal(null, (float) -AiriaDroneStatus.getDroneStatus().gimbalYawRelative, true);
//                            AiriaCamera.Companion.setMF();
                            if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                                AiriaCamera.Companion.resetZoom(2);
                            }
                            try {
                                if (fpvInteractionWidget != null) {
                                    fpvInteractionWidget.decreaseEv(ev_step);
                                }
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                            }
                        }
                    });
                }

                if (WayPointKit.Companion.isInMission() && WayPointKit.Companion.isTestTG()) {
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Thread.sleep(700);
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                                return;
                            }
                            wayPointKit.resetCameraParam();
                        }
                    });
                }
            }

            /*DCFCameraType.ZOOM -> 1
            DCFCameraType.WIDE -> 2
            DCFCameraType.INFRARED -> 3
            DCFCameraType.SUPER_RESOLUTION -> 4*/
            private int budian_mediaIndex;
            private long budian_fileSize;
            private String budian_timeCreated;
            private int budian_imageType, budian_dirNo, budian_fileNo;

            @Override
            public void onNewPhoto(int mediaIndex, long fileSize, String timeCreated,
                                   int imageType, int dirNo, int fileNo) {
                Log.i(TAG, "onNewPhoto 当前执行任务模式:ai导航" + ai_navgoing + "  采点任务" + (pointRecorder.isInRecordMode()) + "  航点模式" + (WayPointKit.Companion.isInMission()));
                if (ai_navgoing && !PeiWangNavHandler.getInstance().isManualCollectTowerStage()) {
                    boolean isSame = budian_mediaIndex == mediaIndex &&
                            budian_fileSize == fileSize &&
                            budian_imageType == imageType &&
                            budian_dirNo == dirNo &&
                            budian_fileNo == fileNo;
                    if (!isSame) {
                        budian_mediaIndex = mediaIndex;
                        budian_fileSize = fileSize;
                        budian_timeCreated = timeCreated;
                        budian_imageType = imageType;
                        budian_dirNo = dirNo;
                        budian_fileNo = fileNo;
                        AIPhotoRecorder.writePhotoInfo(mediaIndex, fileSize, timeCreated, imageType, dirNo, fileNo, previewPath);
                        Log.i(TAG_AI, "onNewPhoto AI导航照片信息保存");
                    } else {
                        Log.i(TAG_AI, "onNewPhoto 本次信息与上次的信息相同，不执行更新");
                    }
                } else {
                    MaicroTowerPointAndPhotoRecorder.writePhotoInfo(mediaIndex, fileSize, timeCreated, imageType, dirNo, fileNo);
                    if (pointRecorder.isInRecordMode()) {
                        TempUtil.temp_spp = new ShotPointPack();
                        TempUtil.temp_spp.fileSize = fileSize;
                        TempUtil.temp_spp.timeCreated = 0;
                        TempUtil.temp_spp.timeString = timeCreated;
                        TempUtil.temp_spp.indexInDji = mediaIndex;
                        TempUtil.temp_spp.imageType = imageType;
                        TempUtil.temp_spp.dirNo = dirNo;
                        TempUtil.temp_spp.fileNo = fileNo;
                        TempUtil.temp_spp.recordTime = System.currentTimeMillis();
                        Log.i(TAG, "采点记录信息");
                    }
                }

                Log.i(TAG, "onNewPhoto 照片信息展示");
                Log.i(TAG, "onNewPhoto mediaIndex:" + mediaIndex + ";imageType:" + imageType + ";fileSize:" + fileSize + ";dirNo:" + dirNo + ";fileNo:" + fileNo + ";timeCreated:" + timeCreated);
                boolean needHandle =
                        (needAnZoomPhoto && imageType == 1)
                                || (needAnWidePhoto && imageType == 2) ||
                                (needAnInfraPhoto && imageType == 3) ||
                                (needAnSuperPhoto && imageType == 4 && AiriaCamera.Companion.getSuperResolutionProgress() > 98);
                if (currentLineTowerTaskData != null && (ai_navgoing || (gridLinePhotoEndTime > 0 && (System.currentTimeMillis() - gridLinePhotoEndTime) < 8_000)) && needHandle) {
                    Log.i(TAG, "onNewPhoto GridLine needHandle imageType:" + imageType + ";dirNo:" + dirNo + ";fileNo:" + fileNo + ";mediaIndex:" + mediaIndex + ";fileSize:" + fileSize);
                            /*if (imageType == 1 && needAnZoomPhoto) {
                                if (currentLineTowerTaskData.getStartMediaIndex() < 0) {
                                    currentLineTowerTaskData.setStartMediaIndex(mediaIndex);
                                }
                                currentLineTowerTaskData.setPhotoCount(currentLineTowerTaskData.getPhotoCount() + 1);
                                currentLineTowerTaskData.setEndMediaIndex(mediaIndex);
                            } else */
                    if (!currentLineTowerTaskData.getOtherTypeImageArray().isEmpty() && currentLineTowerTaskData.getOtherTypeImageArray().contains(Integer.toString(mediaIndex))) {
                        Log.i(TAG, "onNewPhoto GridLine 已经包含该mediaIndex：" + mediaIndex);
                    } else {
                        if (imageType == 2 && needAnWidePhoto) {
                            fpvInteractionWidget.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    needAnZoomPhoto = true;
                                    needAnSuperPhoto = true;
                                    needAnWidePhoto = false;
                                    needAnInfraPhoto = false;
                                }
                            }, 200);
                        }
                        if (TextUtils.isEmpty(currentLineTowerTaskData.getOtherTypeImageArray())) {
                            currentLineTowerTaskData.setOtherTypeImageArray(String.valueOf(mediaIndex));
                        } else {
                            currentLineTowerTaskData.setOtherTypeImageArray(currentLineTowerTaskData.getOtherTypeImageArray() + App.APPEND_STR + mediaIndex);
                        }
                        if (currentLineTowerTaskData.getStartMediaIndex() < 0) {
                            currentLineTowerTaskData.setStartMediaIndex(mediaIndex);
                        }
                        currentLineTowerTaskData.setPhotoCount(currentLineTowerTaskData.getPhotoCount() + 1);
                        currentLineTowerTaskData.setEndMediaIndex(mediaIndex);

                        if (TextUtils.isEmpty(currentLineTowerTaskData.getImageDirNoArray())) {
                            currentLineTowerTaskData.setImageDirNoArray(String.valueOf(dirNo));
                        } else {
                            currentLineTowerTaskData.setImageDirNoArray(currentLineTowerTaskData.getImageDirNoArray() + App.APPEND_STR + dirNo);
                        }

                        if (TextUtils.isEmpty(currentLineTowerTaskData.getImageFileNoArray())) {
                            currentLineTowerTaskData.setImageFileNoArray(String.valueOf(fileNo));
                        } else {
                            currentLineTowerTaskData.setImageFileNoArray(currentLineTowerTaskData.getImageFileNoArray() + App.APPEND_STR + fileNo);
                        }
                    }
                }


                // TODO: 2023/5/17 每个点多种照片的处理
                //缓存的taskData先消耗，因为存在两个拍照点执行进度比较快的情况，还未收到第一个点位的newFile回调就进入了第二个点位的拍照中。
                if (cachePreTaskDataBean != null) {
                    cachePreTaskDataBean.updateShot(mediaIndex, timeCreated, fileSize);
                    cachePreTaskDataBean.setDirNo(dirNo);
                    cachePreTaskDataBean.setFileNo(fileNo);
                    finishTaskDataBeanList.add(cachePreTaskDataBean);
                    Log.e(TAG, "onNewPhoto update pre taskDataBean " + GsonUtil.getJsonString(cachePreTaskDataBean));
                    shotTaskDataBeanQueue.offer(cachePreTaskDataBean);
                    startDownloadAfterShot();

                    if (ai_navgoing) {
                        //每次生成照片都保存taskDataBean
                        recordSinglePeiWangTask(cachePreTaskDataBean);
                    }
                } else if (currentTaskDataBean != null) {
                    currentTaskDataBean.updateShot(mediaIndex, timeCreated, fileSize);
                    currentTaskDataBean.setDirNo(dirNo);
                    currentTaskDataBean.setFileNo(fileNo);
                    finishTaskDataBeanList.add(currentTaskDataBean);
                    Log.e(TAG, "onNewPhoto update taskDataBean " + GsonUtil.getJsonString(currentTaskDataBean));
                    shotTaskDataBeanQueue.offer(currentTaskDataBean);
                    startDownloadAfterShot();

                    if (ai_navgoing) {
                        //每次生成照片都保存taskDataBean
                        recordSinglePeiWangTask(currentTaskDataBean);
                    }
                } else {
                    Log.e(TAG, "onNewPhoto update none taskDataBean ");
                }
                refreshWpTowerPointData();

                // 拍照航点执行记录更新
                if (WayPointKit.Companion.isInMission()) {
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {

                            //航点任务进度更新处理
                            if (inCloudTask) {
                                try {
                                    if (tmpTaskFinishRecord != null) {
                                        List<PreviewImageTimeAndIndexData> previewFolderList =
                                                tmpTaskFinishRecord.returnPreviewFolderList();
                                        previewFolderList.add(currentPreviewImageTimeAndIndexData);
                                        Log.i(TAG, "dt onNewPhoto 记录 " + currentPreviewImageTimeAndIndexData.toString());
                                        tmpTaskFinishRecord.setPreviewFolders(GsonUtil.getJsonString(previewFolderList));
                                        tmpTaskFinishRecord.updateTotalTaskDataList(totalTaskDataBean);
                                        savePhotoInfo(currentShootSnapPath);
                                        Log.i(TAG, "onNewPhoto PreviewFolders=" + tmpTaskFinishRecord.getPreviewFolders());
                                        DbRecordUtil.insertOrReplaceTaskFinishRecord(tmpTaskFinishRecord);
                                    }
                                } catch (Exception e) {
                                    Log.e(TAG, "onNewPhoto 拍照航点执行记录更新失败，异常信息=" + e.getMessage());
                                    e.printStackTrace();
                                }
                            } else {
                                if (tmpTaskFinishRecord != null) {
                                    tmpTaskFinishRecord.updateTotalTaskDataList(totalTaskDataBean);
                                    savePhotoInfo(currentShootSnapPath);
                                    Log.i(TAG, "onNewPhoto PreviewFolders=" + tmpTaskFinishRecord.getPreviewFolders());
                                    DbRecordUtil.insertOrReplaceTaskFinishRecord(tmpTaskFinishRecord);
                                }
                            }
                        }
                    });
                }
            }

            //这个回调目前仅在点位只拍红外时才会进行处理，其余情况应尽量避免在这里处理
            @Override
            public void onNewThermalPhoto(int mediaIndex, long fileSize, String timeCreated, int imageType, int dirNo, int fileNo) {
                if (cachePreTaskDataBean != null) {
                    if (cachePreTaskDataBean.getOnlyThermal()) {
                        cachePreTaskDataBean.updateShot(mediaIndex, timeCreated, fileSize);
                        cachePreTaskDataBean.setDirNo(dirNo);
                        cachePreTaskDataBean.setFileNo(fileNo);
                        finishTaskDataBeanList.add(cachePreTaskDataBean);
                    }
                    cachePreTaskDataBean.setThermalMediaIndexInDJI(mediaIndex);
                    Log.e(TAG, "onNewThermalPhoto update pre taskDataBean " + GsonUtil.getJsonString(cachePreTaskDataBean));
                } else if (currentTaskDataBean != null) {
                    if (currentTaskDataBean.getOnlyThermal()) {
                        currentTaskDataBean.updateShot(mediaIndex, timeCreated, fileSize);
                        currentTaskDataBean.setDirNo(dirNo);
                        currentTaskDataBean.setFileNo(fileNo);
                        finishTaskDataBeanList.add(currentTaskDataBean);
                    }
                    currentTaskDataBean.setThermalMediaIndexInDJI(mediaIndex);
                    Log.e(TAG, "onNewThermalPhoto update taskDataBean " + GsonUtil.getJsonString(currentTaskDataBean));
                } else {
                    Log.e(TAG, "onNewThermalPhoto update none thermal taskDataBean ");

                }
                refreshWpTowerPointData();
            }
        });
    }

    private void startDownloadAfterShot() {
        if (!DJI_MSDK_BUG_LIST.BUGLY_556002_FIXED) {
            return;
        }
        if (isDownloadingAfterShot.compareAndSet(false, true)) {
            downloadAfterShotService = AiriaThreadPoolManager.getExecutorService(1, "download-after-shot-service");
            downloadAfterShotService.execute(new Runnable() {
                @Override
                public void run() {
                    Log.i(TAG, "开始等待下载最新照片");
                    while (!isFinishing() && !isDestroyed()) {
                        TaskDataBean taskDataBean = shotTaskDataBeanQueue.peek();
                        if (taskDataBean == null) {
                            try {
                                Thread.sleep(1000);
                            } catch (InterruptedException e) {
                                Log.e(TAG, "等待下载最新照片失败，被中断");
                                break;
                            }
                        } else {
                            long startTime = System.currentTimeMillis();
                            Log.i(TAG, "开始单张下载");
                            String error = AiriaCamera.downloadAfterShot(taskDataBean);
                            if (TextUtils.isEmpty(error)) {
                                shotTaskDataBeanQueue.poll();
                            } else {
                                try {
                                    Thread.sleep(5000);
                                } catch (InterruptedException e) {
                                    Log.e(TAG, "等待下载最新照片失败，被中断");
                                    break;
                                }
                            }
                            Log.i(TAG, "结束单张下载，用时：" + (System.currentTimeMillis() - startTime));
                        }
                    }
                    Log.i(TAG, "停止等待下载最新照片");
                    isDownloadingAfterShot.set(false);
                }
            });
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        windowHeight = fpvWidget_container.getHeight();
        windowWidth = fpvWidget_container.getWidth();
        fpvInteractionWidget.updateWindowWidthAndHeight(windowWidth, windowHeight);
    }

    private void startUpdateStatus(int intervel) {
        refreshStatusService = AiriaThreadPoolManager.getExecutorService(1, "refresh-status-service");
        refreshStatusService.execute(new Runnable() {
            @Override
            public void run() {
                Log.i(TAG, "开始刷新状态");
                while (!isFinishing() && !isDestroyed()) {
                    try {
                        refreshFacingForNow();
                        AiriaRcStickMoveData.getInstance().checkManual();
                    } catch (Exception e) {
                        Thread.currentThread().interrupt();
                        Log.e(TAG, "角度刷新失败，被中断");
                        return;
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tv_drone_status.setText(getDroneStatusDescription());
                            tv_ai_found_device_result.setText(getAiRectifyDroneStatusDescription());
                            tv_current_time.setText(getCurrentTimeInfo());
                            AiriaDroneStatus status = AiriaDroneStatus.getDroneStatus();
                            if (LocationUtils.rightInChina(status.latitude, status.longitude)) {
                                tv_drone_location.setText(String.format(Locale.CHINESE, "%.6f°E，%.6f°N", status.longitude, status.latitude));
                            }
                            if (isStartPointMarked) {
                                float distance = LocationUtils.distanceBetween(markLat, markLng, status.latitude, status.longitude);
                                if (isAltitudeEnabled) {
                                    double curAlt = status.relativeAlt;
                                    distance = (float) Math.sqrt(distance * distance + Math.pow(markAlt - curAlt, 2));
                                }
                                String distText = distance >= 1000f
                                        ? String.format(Locale.CHINESE, "距离起始点: %.2fkm", distance / 1000f)
                                        : String.format(Locale.CHINESE, "距离起始点: %.1fm", distance);
                                tv_distance_from_start.setText(distText);
                            }
                            mapWidget.setHead();
                        }
                    });


                    try {
                        Thread.sleep(intervel);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        Log.e(TAG, "状态刷新失败，被中断");
                        break;
                    }
                }
                Log.i(TAG, "停止刷新状态");
            }
        });
    }

    private void recordMessage() {
        recordStatusService = AiriaThreadPoolManager.getExecutorService(1, "record-status-service");
        recordStatusService.execute(() -> {
            while (!isFinishing() && !isDestroyed()) {
                try {
                    operationMessage = new OperationMessage();
                    operationMessage.initData();
                    RecordMessage.recordBasicMessageLog(operationMessage.toString());
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });
    }

    private String getCurrentTimeInfo() {
        stringBuilder.setLength(0);
        stringBuilder.append(DateOrTimeFormatUtil.getTimeNameTmp6(System.currentTimeMillis())).append("\n");
        return stringBuilder.toString();
    }

    private String getCurrentVersionInfo() {
        return "版本号 " + BuildConfig.VERSION_NAME.substring(0, Math.min(17, BuildConfig.VERSION_NAME.length()));
    }

    /**
     * 每间隔500ms保存一次绕障图片
     */
    private static final long RECORD_OBSTACLE_IMG_DURATION = 500L;

    private long mLstRecordObstacleImgTime = -1L;

    private void startUpdateObstracleDistance(int intervel) {
        obstracleDistanceWatchService = AiriaThreadPoolManager.getExecutorService(1, "obstracle-distance-watch-service");
        obstracleDistanceWatchService.execute(new Runnable() {
            @Override
            public void run() {
                Log.i(TAG, "开始监控避障");
                while (!isFinishing() && !isDestroyed()) {
                    for (int i = 0; i < 6; i++) {
                        lastObstacleDistances[i] = currentObstacleDistances[i];
                        currentObstacleDistances[i] = Math.min(hsiView.getTofDistances()[i], hsiView.getPerceptionDistances()[i]);
                    }
                    AiriaDroneStatus.copyObstacleDistances(currentObstacleDistances);

                    if (AiProvider.getINSTANCE().shouldRecordObstacleScene()) {
                        long crtTime = System.currentTimeMillis();
                        if (crtTime - mLstRecordObstacleImgTime > RECORD_OBSTACLE_IMG_DURATION) {
                            mLstRecordObstacleImgTime = crtTime;

                            Bitmap bitmap = primaryFpvWidget.getBitmap(width, height);
                            if (bitmap != null) {
                                /**
                                 * 遇障截图：
                                 * 1. 根目录：/sdcard/fczw/aipatrol/obstacle/日期（0303-24）;
                                 *     1. 子目录，每间隔 1 分钟新建一个子目录，名称为时分（09:08）;
                                 *     2. 文件名称：24_毫秒.jpg;
                                 */
                                // 0303-24,09:08,24_毫秒
                                String obstacleDirFormatTime = DateOrTimeFormatUtil.getObstacleDirFormatTime(System.currentTimeMillis());
                                int fileIndex = obstacleDirFormatTime.lastIndexOf(",");
                                String temp = obstacleDirFormatTime.replace(",", File.separator);
                                String childPath = temp.substring(0, fileIndex);
                                String fileNameIgnoreSuffix = temp.substring(fileIndex + 1);

                                String obstacleRootDirPath = App.getInstance().getObstacleFolderPath();
                                File obstacleDir = new File(obstacleRootDirPath + childPath);
                                if (!obstacleDir.exists()) {
                                    obstacleDir.mkdirs();
                                }
                                String fileName = String.format("%s.jpg", fileNameIgnoreSuffix);
                                File file = new File(obstacleDir, fileName);

                                BitmapUtil.saveBitmap(bitmap, file.getAbsolutePath(), 80);
                            }
                        }
                    }
                    try {
                        Thread.sleep(intervel);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        Log.e(TAG, "避障监控失败，被中断");
                        break;
                    }
                }
                Log.i(TAG, "停止监控避障");
            }
        });
    }

    StringBuilder lensStringBuilder = new StringBuilder();

    private String getLensDesc() {
        lensStringBuilder.setLength(0);
        lensStringBuilder.append("焦距倍数:").append(AiriaCamera.Companion.getZoomRatio()).append("\n")
                .append("焦距:").append(AiriaCamera.Companion.getFocalLengthDecription()).append("\n")
                .append("曝光补偿:").append(AiriaDroneStatus.getDroneStatus().exposureSettings.getExposureCompensation().name().replace("NEG_", "-").replace("POS_", "+").replace("P", ".").replace("EV", "")).append("\n")
                .append("感光度:").append("ISO_").append(AiriaDroneStatus.getDroneStatus().exposureSettings.getIso()).append("\n")
                .append("光圈:").append(AiriaDroneStatus.getDroneStatus().exposureSettings.getAperture().name().replace("F_", "").replace("_DOT_", ".")).append("\n")
                .append("快门:").append(AiriaDroneStatus.getDroneStatus().exposureSettings.getShutterSpeed().name().replace("SHUTTER_SPEED", "").replace("1_", "1/").replace("DOT", ".")).append("\n")
                .append("模式:").append(AiriaDroneStatus.getDroneStatus().meteringMode.name());
        if (BuildConfig.DEBUG) {
            lensStringBuilder.append("\n").append(facingSun ? "FC" : "BC");
        }
        return lensStringBuilder.toString();
    }

    private void stopDetourWatch() {
        if (isDetouring.compareAndSet(true, false)) {
            AiriaThreadPoolManager.shutdownThreadPoolNow(detourService);
        }
    }

    private void startDetourWatching(int delay, int interval) {
        if (isDetouring.compareAndSet(false, true)) {
            detourService = AiriaThreadPoolManager.getExecutorService(1, "detour-service");
            detourService.execute(new Runnable() {
                @RequiresApi(api = Build.VERSION_CODES.N)
                @Override
                public void run() {
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException e) {
                        Log.e(TAG, "绕障监控失败，被中断");
                        ToastUtils.setResultToToast("绕障监控失败");
                        isDetouring.set(false);
                        return;
                    }

                    double relativeAlt = 0;
                    int speedWarmingTimes = 0, distanceWarmingTimes = 0;
                    Log.i(TAG, "开始监控绕障");
                    while (!isFinishing() && !isDestroyed() && isDetouring.get()) {
                        Log.i(TAG, "绕障 障碍物距离" + Arrays.toString(currentObstacleDistances));
                        float velocity = (float) Math.sqrt(AiriaDroneStatus.getDroneStatus().velocityX * AiriaDroneStatus.getDroneStatus().velocityX /*+
                                AiriaDroneStatus.getDroneStatus().velocityY * AiriaDroneStatus.getDroneStatus().velocityY*/);
                        int offset = currentObstacleDistances[0] - lastObstacleDistances[0];
                        Log.i(TAG, "绕障 前进了" + ((-offset) / 1000f) + "米，速度" + velocity);
                        if (AiriaDroneStatus.getDroneStatus().relativeAlt > 1.5 && !WayPointKit.Companion.isInMission()) {
                            Log.i(TAG, "绕障 不在任务中，结束");
                            ToastUtils.setResultToToast("不在任务中，绕障监控结束");
                            isDetouring.set(false);
                            return;
                        }
                        if (/*offset < -300 &&*/ currentObstacleDistances[0] < 8000) {
                            if (currentObstacleDistances[0] > 5000) {
                                speedWarmingTimes += (int) velocity;
                            } else {
                                if (velocity > 0.1) {
                                    speedWarmingTimes = 6;
                                }
                            }
                            distanceWarmingTimes += (8000 - currentObstacleDistances[0]) / 1000;
                            Log.e(TAG, "绕障 判定" + speedWarmingTimes + " " + distanceWarmingTimes);
                            if (speedWarmingTimes > 5 && distanceWarmingTimes > 5) {
                                isWpFinish2Detouring = true;
                                AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.start_detour, false);
                                Log.e(TAG, "绕障 已经离障碍物很近了");
                                wayPointKit.stopMissionForDetour(currentMissionId);
                                int count = 5;
                                while (AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.NAVI_GO) {
                                    try {
                                        if (count-- < 0) {
                                            ToastUtils.setResultToToast("停止任务失败");
                                            Log.e(TAG, "绕障 停止任务失败");
                                            return;
                                        }
                                        Thread.sleep(1000);
                                    } catch (InterruptedException e) {
                                        Thread.currentThread().interrupt();
                                        Log.e(TAG, "绕障 停止任务被中断");
                                        ToastUtils.setResultToToast("停止任务被中断");
                                        isDetouring.set(false);
                                        return;
                                    }
                                }
                                relativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                                if (currentObstacleDistances[4] > 8000 || currentObstacleDistances[4] == 0) {
                                    Log.e(TAG, "绕障 上方安全，尝试上升");
                                    try {
                                        if (AiriaFlightController.enableVirtualStick()) {
                                            AiriaFlightController.setSpeedLevel(0.7);
                                            AiriaFlightController.setSpeed(0, 0, 0, 0);
                                            while (!isFinishing() && !isDestroyed() && isDetouring.get()) {
                                                AiriaFlightController.setSpeed(0, 0, 0, 4);
                                                Thread.sleep(600);
                                                if (AiriaDroneStatus.getDroneStatus().relativeAlt > 1.5 && AiriaDroneStatus.getDroneStatus().fcFlightMode != FCFlightMode.JOYSTICK) {
                                                    Log.i(TAG, "绕障 不在速度控制中，结束");
                                                    ToastUtils.setResultToToast("绕障，不在速度控制中");
                                                    isDetouring.set(false);
                                                    return;
                                                }
                                                Log.e(TAG, "绕障 避障距离" + Arrays.toString(currentObstacleDistances));
                                                if (currentObstacleDistances[0] > 11000) {
                                                    AiriaFlightController.setSpeed(0, 0, 0, 0);
                                                    AiriaFlightController.disableVirtualStick();
                                                    Thread.sleep(2000);
                                                    Log.e(TAG, "绕障 上升结束，前方安全");
                                                    String error = wayPointKit.resumeMissionForDetour();
                                                    if (error != null) {
                                                        ToastUtils.setResultToToast("绕障 航线无法继续," + error + "，请手动接管");
                                                    } else {
                                                        ToastUtils.setResultToToast("绕障 启动绕障航线成功");
                                                        isWpDetouring = true;
                                                    }
                                                    isDetouring.set(false);
                                                    break;
                                                }
                                            }
                                        } else {
                                            Log.e(TAG, "绕障 开启速度控制失败");
                                            ToastUtils.setResultToToast("绕障 开启速度控制失败");
                                            isDetouring.set(false);
                                        }
                                    } catch (InterruptedException e) {
                                        Thread.currentThread().interrupt();
                                        ToastUtils.setResultToToast("速度控制失败");
                                        isDetouring.set(false);
                                        return;
                                    }
                                } else {
                                    isDetouring.set(false);
                                    String tip = "无法朝上绕障,上方障碍物距离" + currentObstacleDistances[4];
                                    Log.e(TAG, tip);
                                    ToastUtils.setResultToToast(tip);
                                }
                            }
                        } else {
                            Log.e(TAG, "绕障 重置判定次数");
                            speedWarmingTimes = 0;
                            distanceWarmingTimes = 0;
                            isWpFinish2Detouring = false;
                        }
                        try {
                            Thread.sleep(interval);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            isDetouring.set(false);
                            return;
                        }
                    }
                    isDetouring.set(false);
                }
            });
        }
    }

    private void startReportStatus(long delay) {
        reportStatusService = AiriaThreadPoolManager.getExecutorService(1, "report-status-service");
        reportStatusService.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    Log.e(TAG, "状态推送失败，被中断1");
                    return;
                }

                Log.i(TAG, "开始推送状态");
                while (!isFinishing() && !isDestroyed()) {
                    AiriaDroneStatus airiaDroneStatus = AiriaDroneStatus.getDroneStatus();
                    float velocity = (float) Math.sqrt(airiaDroneStatus.velocityX * airiaDroneStatus.velocityX +
                            airiaDroneStatus.velocityY * airiaDroneStatus.velocityY +
                            airiaDroneStatus.velocityZ * airiaDroneStatus.velocityZ);
                    float hVelocity = (float) Math.sqrt(airiaDroneStatus.velocityX * airiaDroneStatus.velocityX +
                            airiaDroneStatus.velocityY * airiaDroneStatus.velocityY);
                    Log.i(TAG, "hVelocity :" + hVelocity + " ; velocityZ :" + airiaDroneStatus.velocityZ);
                    double distance = 0;
                    if (LocationUtils.getLocation() != null) {
                        distance = GpsUtils.distance(LocationUtils.getLocation().getLatitude(), LocationUtils.getLocation().getLongitude()
                                , airiaDroneStatus.latitude, airiaDroneStatus.longitude);
                        Log.i(TAG, "distance :" + distance);
                    }
                    boolean isHigh = SharedPreferencesUtil.getHeartbeatHighFrequency(App.getInstance().getApplication());
                    Log.i(TAG, "ReportStatus isHigh:" + isHigh);
                    int interval = HEART_BEAT_LOW_INTERVAL;
                    if (isHigh) {
                        interval = HEART_BEAT_HIGH_INTERVAL;
                    }
                    try {
                        String towerName = wayPointKit.getCurrentTaskDataBean() == null ?
                                (currentTaskDataBean != null ? (currentTaskDataBean.getTowerName() != null ? currentTaskDataBean.getTowerName() : "") : "") : (wayPointKit.getCurrentTaskDataBean().getTowerName() != null ? wayPointKit.getCurrentTaskDataBean().getTowerName() : "");
                        String taskNo = bindTaskInfo != null ? bindTaskInfo.getTaskNO() : (currentLineTowerTaskData != null ? currentLineTowerTaskData.getTask_no() : null);
                        String lineName = wayPointKit.getCurrentTaskDataBean() == null ?
                                (currentTaskDataBean != null ? (currentTaskDataBean.getLineName() != null ? currentTaskDataBean.getLineName() : "") : "") : (wayPointKit.getCurrentTaskDataBean().getLineName() != null ? wayPointKit.getCurrentTaskDataBean().getLineName() : "");
                        UserApiUtil.reportNewDroneStatus(taskNo,
                                airiaDroneStatus, velocity, distance, hVelocity, towerName, lineName);
                        Thread.sleep(interval);
                    } catch (InterruptedException e) {
                        Log.e(TAG, "状态推送失败，被中断2");
                        return;
                    }
                }
                Log.i(TAG, "停止推送状态");
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        Log.d(TAG, " dispatchTouchEvent " + ev.toString());
        Log.d(TAG, " dispatchTouchEvent x=" + ev.getX() + "y=" + ev.getY());
        return super.dispatchTouchEvent(ev);
    }

    private OperationMessage operationMessage;

    private String getDroneStatusDescription() {
        stringBuilder.setLength(0);
        stringBuilder.append("     ").append(BuildConfig.VERSION_NAME.substring(0, Math.min(17, BuildConfig.VERSION_NAME.length()))).append("\n");
        simulateOn = AiriaDroneController.INSTANCE.isInSimulation();
        if (AiriaDroneStatus.getDroneStatus().lteLinkInfo != null && AiriaDroneStatus.getDroneStatus().lteLinkInfo.getLTELinkType() == LTELinkType.OCU_SYNC_LTE) {
            stringBuilder.append("4G增强中,信号等级 ").append(AiriaDroneStatus.getDroneStatus().lteLinkInfo.getLinkQualityLevel().getLteLinkQualityLevel().value()).append("\n");
        }
        if (!hideTimeAndRelations) {
            stringBuilder
                    .append(DateOrTimeFormatUtil.getTimeNameTmpIgnoreYear(System.currentTimeMillis())).append("\n")
//                    .append(simulateOn != null && simulateOn ? "仿真中\n" : "")
//                    .append("飞行模式").append(AiriaDroneStatus.getDroneStatus().fcFlightMode).append("\n")
                    .append(AiriaMediaManager.isDownloadingFile() ? "下载: " + downloadDescription + "\n" : "")
                    .append(AiriaMediaManager.isUploadingFile() ? "上传: " + uploadDescription + "\n" : "");
        }
        if (isRecordFrame) {
            stringBuilder.append("采帧中:").append(frameCount).append("\n");
        }
        if (WayPointKit.Companion.isInMission()) {
            if (wayPointKit.getCurrentTaskDataBean() != null) {
                stringBuilder.append("当前飞的杆塔:").append(wayPointKit.getCurrentTaskDataBean().getTowerName()).append("\n");
                updateWpInspectingTower();
                if (wayPointKit.getCurrentTaskDataBean().getLineName() != null && !wayPointKit.getCurrentTaskDataBean().getLineName().isEmpty()) {
                    aiNavInfoView.refreshLineName(wayPointKit.getCurrentTaskDataBean().getLineName());
                }
                if (wayPointKit.getCurrentTaskDataBean().getTowerName() != null && !wayPointKit.getCurrentTaskDataBean().getTowerName().isEmpty()) {
                    aiNavInfoView.refreshTowerName(wayPointKit.getCurrentTaskDataBean().getTowerName());
                }
            }
            stringBuilder.append("当前拍摄目标：").append(wayPointKit.getNameOfTarget()).append("\n");
            if (!wayPointKit.getNameOfTarget().isEmpty()) {
                aiNavInfoView.refreshNavStage(wayPointKit.getNameOfTarget());
            }
        }
        if (ai_navgoing && aiNavGoStagePrefix != null && !aiNavGoStagePrefix.isEmpty()) {
            // 最多显示 2 行
            stringBuilder.append(aiNavGoStagePrefix.substring(0, Math.min(18, aiNavGoStagePrefix.length()))).append("\n");
        }
        stringBuilder
                /*.append(String.format(Locale.CHINESE, "纬度:%.7f\n", AiriaDroneStatus.getDroneStatus().latitude))
                .append(String.format(Locale.CHINESE, "经度:%.7f\n", AiriaDroneStatus.getDroneStatus().longitude))*/
                .append(String.format(Locale.CHINESE, "云台俯仰角：%.1f",
                        AiriaDroneStatus.getDroneStatus().gimbalPitch)).append("\n")
                .append(String.format((useRtk() ? "海拔" : "相对") + "高度：%.2f",
                        (useRtk() ? (AiriaDroneStatus.getDroneStatus().absolutAlt == null ? 0 : AiriaDroneStatus.getDroneStatus().absolutAlt) :
                                AiriaDroneStatus.getDroneStatus().relativeAlt))).append("\n")
                .append(String.format(Locale.CHINESE, "机头航向角：%.1f",
                        AiriaDroneStatus.getDroneStatus().aircraftYaw)).append("\n")
                .append(String.format(Locale.CHINESE, "云台航向角：%.1f",
                        AiriaDroneStatus.getDroneStatus().gimbalYaw)).append("\n")
                .append(String.format(Locale.CHINESE, "云台航向偏角：%.1f",
                        AiriaDroneStatus.getDroneStatus().gimbalYawRelative)).append("\n")
//                .append(String.format(Locale.CHINESE, "云台模式：%s",
//                        AiriaDroneStatus.getDroneStatus().gimbalMode.name())).append("\n")
//                .append("焦距倍数:").append(String.format(Locale.CHINESE, "%.1f", AiriaCamera.Companion.getZoomRatio())).append("\n")
//                .append(AiriaCamera.Companion.getFocalLengthDecription()).append("\n")
//                .append("曝光补偿:").append(AiriaDroneStatus.getDroneStatus().exposureSettings.getExposureCompensation().name().replace("NEG_", "-").replace("POS_", "+").replace("P", ".").replace("EV", "")).append("\n")
//                .append("感光度:").append("ISO_").append(AiriaDroneStatus.getDroneStatus().exposureSettings.iso).append("\n")
//                .append("光圈:").append(AiriaDroneStatus.getDroneStatus().exposureSettings.getAperture().name().replace("F_", "").replace("_DOT_", ".")).append("\n")
//                .append("快门:").append(AiriaDroneStatus.getDroneStatus().exposureSettings.getShutterSpeed().name().replace("SHUTTER_SPEED", "").replace("1_", "1/").replace("DOT", ".")).append("\n")
//                .append("模式:").append(AiriaDroneStatus.getDroneStatus().meteringMode.name()).append("\n")
//                .append(AiriaDroneStatus.getDroneStatus().rtkUsed ? "rtk使用中" : "rtk未使用")
//                .append("\n")
//                .append(String.format("rtk解：%s", AiriaDroneStatus.getDroneStatus().rtkPositionSolution))
//                .append("\n")
//                .append(String.format("rtk网络：%s", AiriaDroneStatus.getDroneStatus().rtkNetworkStatus))
//                .append("\n")
                .append(String.format(Locale.CHINESE, "前%.1f右%.1f后%.1f",
                        currentObstacleDistances[0] / 1000f, currentObstacleDistances[1] / 1000f, currentObstacleDistances[2] / 1000f))
                .append("\n")
                .append(String.format(Locale.CHINESE, "左%.1f上%.1f下%.1f",
                        currentObstacleDistances[3] / 1000f, currentObstacleDistances[4] / 1000f, currentObstacleDistances[5] / 1000f))
                .append("\n");
        if (AiriaAircraft.isM30T()) {
            stringBuilder.append(String.format(Locale.CHINESE, "激光测距:%.2f米\n", AiriaDroneStatus.getDroneStatus().laserDistance));
        }
        return stringBuilder.toString();
    }

    private String getAiRectifyDroneStatusDescription() {
        aiRectifyResultStringBuilder.setLength(0);
        if (!isRectifying.get() && !ai_navgoing && !PointRecorder.getInstance().isInRecordMode()) {
            aiRectifyResultStringBuilder.append("未开始识别").append("\n");
        } else {
            aiRectifyResults.clear();
            aiRectifyResults.addAll(aiRectifyCacheResults);
            for (int i = 0; i < aiRectifyResults.size(); i++) {
                if (aiRectifyResults.get(i) != null) {
                    aiRectifyResultStringBuilder
                            .append(String.format(Locale.CHINESE, "score=%.1f,height=%.0f,width=%.0f,名称=%s",
                                    aiRectifyResults.get(i).score,
                                    aiRectifyResults.get(i).getHeight(),
                                    aiRectifyResults.get(i).getWidth(),
                                    ResultConvertUtil.getTagFromLabel(aiRectifyResults.get(i)))).append("\n");
                }
            }
            if (!aiRectifyResults.isEmpty() && aiRectifyResults.get(0) != null) {
                aiRectifyResultStringBuilder.append("识别耗时:").append(aiRectifyResults.get(0).detectTime);
            }
            if (aiRectifyResultStringBuilder.length() == 0) {
                aiRectifyResultStringBuilder.append("未识别到任何目标").append("\n");
            }
        }
        if (missionStartTime > 0) {
            long missionCostTime = (missionEndTime == 0 ? (System.currentTimeMillis() - missionStartTime) : (missionEndTime - missionStartTime)) / 1000;
            aiRectifyResultStringBuilder.append("任务执行时间:").append(String.format(Locale.CHINESE, "%02d分%02d秒", missionCostTime / 60, missionCostTime % 60)).append("\n");
        }
//        aiRectifyResultStringBuilder.append("当前任务状态：").append(WayPointKit.getInstance().getMissionState())
//                .append(" ").append(WayPointKit.getInstance().getWaypointProgress());
        return aiRectifyResultStringBuilder.toString();
    }


    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (mapWidget != null) {
            mapWidget.onLowMemory();
        }
    }


    private boolean isGcing = false;
    private AtomicBoolean isRtkRefreshing = new AtomicBoolean(false);

    @Override
    protected void onResume() {
        super.onResume();
        if (mapWidget != null) {
            mapWidget.onResume();
        }
        Log.i(TAG, "背景宽" + fpvWidget_container.getWidth() + ",高" + fpvWidget_container.getHeight());
        refreshRtkAndBizhang();
        simulateOn = AiriaDroneController.INSTANCE.isInSimulation();
        Log.i(TAG, "生命周期  onResume");
        compositeDisposable = new CompositeDisposable();
        compositeDisposable.add(systemStatusListPanelWidget.closeButtonPressed()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(pressed -> {
                    if (pressed) {
                        ViewExtensions.hide(systemStatusListPanelWidget);
                    }
                }));
        compositeDisposable.add(simulatorControlWidget.getUIStateUpdates()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(simulatorControlWidgetState -> {
                    Log.i(TAG, "simulatorControlWidget" + simulatorControlWidgetState);
                    if (simulatorControlWidgetState instanceof SimulatorControlWidget.UIState.VisibilityUpdated) {
                        if (((SimulatorControlWidget.UIState.VisibilityUpdated) simulatorControlWidgetState).isVisible()) {
                            hideOtherPanels(simulatorControlWidget);
                        }
                    }
                }));
        Log.i(TAG, "simulatorControlWidget");
        compositeDisposable.add(cameraSourceProcessor.toFlowable()
                .observeOn(SchedulerProvider.computation())
                .throttleLast(500, TimeUnit.MILLISECONDS)
                .subscribe(result -> runOnUiThread(() -> onCameraSourceUpdated(result.devicePosition, result.lensType)))
        );
        Log.i(TAG, "cameraSourceProcessor");

        if (isThermalMode) {
            if (ThermalDataOperation.isThermalDataNotNull()) {
                cameraThermalPanelWidget.updateStatus(ThermalDataOperation.cameraThermalData);
                fpvInteractionWidget.showValue();
            }
        }
//        simulateClickTest(1688, 1050);
    }

    @Override
    protected void onPause() {
        if (ThermalDataOperation.isThermalDataNotNull()) {
            String content = new Gson().toJson(ThermalDataOperation.cameraThermalData);
            SharedPreferencesUtil.setSpThermaldata(this, content);
        }
        if (compositeDisposable != null) {
            compositeDisposable.dispose();
            compositeDisposable = null;
        }
        super.onPause();
        if (mapWidget != null) {
            mapWidget.onPause();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
    }

    private PlHeartbeatController.PlCodeStatusCallback plCodeStatusCallback = (plCodeOk, algorithmOk, versionConsistent, plRespDeviceInfo) -> {
        if (plRespDeviceInfo != null) {
            MainActivity.this.plRespDeviceInfo = plRespDeviceInfo;
        }
        /*if (plRespDeviceInfo != null && !plRespDeviceInfo.empty()) {
            MainActivity.this.plRespDeviceInfo = plRespDeviceInfo;
            if (sensorAlertManager != null) {
                sensorAlertManager.updateSensorAlerts(plRespDeviceInfo);
            }
        } else {
            if (sensorAlertManager != null) {
                sensorAlertManager.clearAllAlerts();
            }
        }*/
    };

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mapWidget != null) {
            mapWidget.onSaveInstanceState(outState);
        }
    }

    @Override
    protected void onDestroy() {
        ToastUtils.setNotificationMsgPanel(null);
        /*if (sensorAlertManager != null) {
            sensorAlertManager.release();
        }*/
        PlManager.getInstance().getHeartbeatController().registerPlCodeStatusCallbackSticky(plCodeStatusCallback, false);
        PlObsDataManager.getInstance().registerForwardDisCallback(mPlForwardDisCallback, false);
        PlObsDataManager.getInstance().registerObsDataCallback(mPlObsDataCallback, false);
        PlManager.getInstance().registerLineInfoCallback(mLineInfoCallback, false);
        PlManager.getInstance().registerTowerInfoCallback(mTowerInfoCallback, false);
        PlManager.getInstance().registerPointCloudCallback(mPointCloudCallback, false);
        if (systemStatusListPanelWidget != null) {
            systemStatusListPanelWidget.registerRcModeChangeListener(mRcModeChangeListener, false);
        }
        PeiWangNavHandler.getInstance().setPlInteractCallback(null);
        PeiWangNavHandler.getInstance().setDirectionControlUxCallback(null);
        PeiWangNavHandler.getInstance().setAutoPilotUxCallback(null);
        KuaiXunNavHandler.getInstance().setDirectionControlUxCallback(null);
        EventBus.getDefault().post(TaskPhotoManageFragment.EVENT_MSG_TYPE_UPDATE_PHOTO);
        pointRecorder.destroyOnUIThread();
        dji.v5.ux.sdk.ToastUtils.INSTANCE.destroy();
        MediaDataCenter.getInstance().getCameraStreamManager().removeAvailableCameraUpdatedListener(availableCameraUpdatedListener);
        MediaDataCenter.getInstance().getVideoStreamManager().clearAllStreamSourcesListeners();
        removeChannelStateListener();
        EventBus.getDefault().unregister(this);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        stopHeartBeat();
        AiriaDroneController.INSTANCE.stopSimulation();
        stopRectify();
        AiriaMediaManager.destroy();
        AiriaCamera.Companion.setCameraShootCallback(1, null);
        removeC2Listener();
        AiriaThreadPoolManager.shutdownThreadPoolNow(refreshStatusService);
        AiriaThreadPoolManager.shutdownThreadPoolNow(recordStatusService);
        AiriaThreadPoolManager.shutdownThreadPoolNow(reportStatusService);
        AiriaThreadPoolManager.shutdownThreadPoolNow(obstracleDistanceWatchService);
        AiriaThreadPoolManager.shutdownThreadPoolNow(detourService);
        AiriaThreadPoolManager.shutdownThreadPoolNow(downloadAfterShotService);

        if (mLiveStreamSettingNewDialog != null) {
            mLiveStreamSettingNewDialog.release();
            if (mLiveStreamSettingNewDialog.isShowing()) {
                mLiveStreamSettingNewDialog.dismiss();
            }
        }
        if (alert != null && alert.isShowing()) {
            alert.dismiss();
        }
        if (missionCustomDialog != null && missionCustomDialog.isShowing()) {
            missionCustomDialog.dismiss();
        }

        dismissAINavDialog();
        releaseTongDaoAlarmView();

        if (stopAiOptDialog != null && stopAiOptDialog.isShowing()) {
            stopAiOptDialog.dismiss();
        }

        wayPointKit.setWaypointMissionCallback(null);
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                forceStop.set(true);
                AiProvider.getINSTANCE().release();
            }
        });
        rectifyInited.set(false);
        stopDetourWatch();
        if (mapWidget != null) {
            if (mapWidget.getAMap() != null) {
                mapWidget.getAMap().clear();
            }
            mapWidget.releaseMarkers();
            mapWidget.releaseAddMarkerLine();
            mapWidget.onDestroy();
        }
        super.onDestroy();
        App.getInstance().mainActivityAlive = false;
        if (StreamUtils.getInstance().getIsStream()) {
            StreamUtils.getInstance().setIsStream(false);
            StreamUtils.getInstance().release();
        }
        StreamUtils.getInstance().destroy();
        if (ScreenStreamUtils.getInstance().getIsStream()) {
            ScreenStreamUtils.getInstance().setIsStream(false);
            ScreenStreamUtils.getInstance().release();
        }
        ScreenStreamUtils.getInstance().destroy();
        if (!App.getInstance().taskActivityAlive) {
            Log.appenderFlush();
            Log.appenderClose();
            System.exit(0);
        }
    }


    private void refreshRtkAndBizhang() {
        if (isRtkRefreshing.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    while (!AiriaDroneController.isAircraftConnect() || AiriaDroneController.getProductType() == ProductType.UNKNOWN) {
                        if (isFinishing() || isDestroyed()) {
                            isRtkRefreshing.set(false);
                            return;
                        }
                        try {
                            Log.i(TAG, "等待飞机连接成功");
                            Thread.sleep(1000);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            isRtkRefreshing.set(false);
                            return;
                        }
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tv_simulate.setSelected(AiriaDroneController.INSTANCE.isInSimulation());
                            if (fpvInteractionWidget != null) {
                                fpvInteractionWidget.hideExposureAndFocusView();
                            }
                        }
                    });
                    isRtkRefreshing.set(false);
                }
            });
        }
    }


    @Subscribe(threadMode = ThreadMode.BACKGROUND)
    public void onSTDataRecieved(STData stData) {
        if (stData.fs) {
            setSimulateClickCenter(primaryFpvWidget, stData.kY);
        } else {
            setSimulateClickCenter(primaryFpvWidget, 0.5f);
        }
    }

    private void initMissionDialog() {
        if (missionCustomDialog == null) {
            missionCustomDialog = new MissionDialog(MainActivity.this, bindTaskInfo, (int) (windowWidth * 0.618), (int) (windowHeight * 0.8),
                    R.layout.dialog_mission_progress, R.style.myDialogTheme, new MissionDialog.OnClickCallback() {
                @Override
                public void onCanceled() {
                    missionNotAllowed = true;
                    missionCustomDialog.dismiss();
                }

                @Override
                public void onConfirm() {
                    if (groundAlt == null) {
                        ToastUtils.setResultToToast("不能确定起飞海拔,无法飞行");
                        missionCustomDialog.dismiss();
                        return;
                    }
                    if (chooseTowers == null) {
                        ToastUtils.setResultToToast("杆塔数据出错");
                        missionCustomDialog.dismiss();
                        return;
                    }
                    clearVisionDirectionSelection();
                    secondaryFPVWidget.setVisionAssistViewDirection(VisionAssistDirection.AUTO);
                    double takeOffAlt = missionCustomDialog.getTakeOffAlt();
                    double goHomeAlt = missionCustomDialog.getGoHomeAlt();
                    AiriaFlightController.setGoHomeHeightInM((int) goHomeAlt);
                    wayPointKit.setWatchRtk(useRtk() && missionCustomDialog.isCheck_rtk());

                    AiriaDroneStatus airiaDroneStatus = AiriaDroneStatus.getCopyDroneStatus();
                    if (useRtk() && (!airiaDroneStatus.rtkUsed || airiaDroneStatus.rtkPositionSolution != RTKPositioningSolution.FIXED_POINT)) {
                        ToastUtils.setResultToToast("rtk不稳定，请稍后再试");
                        missionCustomDialog.dismiss();
                        return;
                    }
                    WayPointKit.Companion.getInstance().notifyMissionStopped();
                    testDetour = /*testDetour || */missionCustomDialog.isDetour_enable();
                    Log.i(TAG, "起飞时飞机状态留存" + airiaDroneStatus);
                    allowZoomTimes = 0;
                    if (missionCustomDialog.getAiHelpTimeInMs() > 2500) {
                        allowZoomTimes = 3;
                    } else if (missionCustomDialog.getAiHelpTimeInMs() > 1500) {
                        allowZoomTimes = 2;
                    } else if (missionCustomDialog.getAiHelpTimeInMs() > 1000) {
                        allowZoomTimes = 1;
                    }
                    auto_rtl = missionCustomDialog.isAuto_rtl();
                    spot_check = missionCustomDialog.isSpot_check();
                    ai_ae_enable = missionCustomDialog.isFocus_auto();
                    record_video = missionCustomDialog.isRecord_video();
                    rectify_enable = missionCustomDialog.isRectify_enable();
                    useNpu = missionCustomDialog.isUse_npu();
                    defect_enable = missionCustomDialog.isDefect_enable();
                    testAIContrast = missionCustomDialog.isAi_contrast_enable();
                    AIPhotoCount = 0;
                    ev_step = missionCustomDialog.getEv_steps();
                    boolean isHeadAlongWayLine = missionCustomDialog.isHeadAlongWayLine();
                    boolean isGimbalAlongWayLine = missionCustomDialog.isGimbalAlongWayLine();
                    need_thermal = missionCustomDialog.isThermal_need();
                    if (need_thermal) {
                        Log.i(TAG, "设置了红外参数11");
                        AiriaCamera.setPhotoSaveType(true, LiveViewSourceCameraType.INFRARED_CAMERA);
                    } else {
                        AiriaCamera.setPhotoSaveType(true);
                    }

                    if (rectify_enable) {
                        if (isPd) {
                            if (isTongDaoTask) {
                                AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_TongDao_WaiPo_Rectify, true);
                            } else {
                                AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_Nav_go, true);
                            }
                        } else {
                            AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, false);
                        }
                    }
                    Log.d(TAG, String.format(Locale.CHINESE,
                            "flight advanced config : %b,%b,%b,%b,%b,%b,%b,%b,%b,%b,%b",
                            useNpu, spot_check, ai_ae_enable, record_video, rectify_enable, auto_rtl, defect_enable, testAIContrast,
                            isHeadAlongWayLine, isGimbalAlongWayLine, need_thermal));

                    chosenPoints.clear();
                    wpChosenTowerPointDatas.clear();
                    tailSafePointCount = 0;
                    List<TowerPointData> tpds = new ArrayList<>();
                    int shootCount = 0;
                    int photoIndex = 0;
                    if (!inCloudTask) {
                        totalTaskDataBean = new ArrayList<>();
                    }
                    int towerSelectCount = 0;
                    StringBuilder missionBriefInfoStringBuilder = new StringBuilder();
                    missionBriefInfoStringBuilder.append("杆塔号");
                    double safeAbsoluteAlt = takeOffAlt + groundAlt;
                    Log.i(TAG, "起飞安全海拔" + safeAbsoluteAlt + "，地面海拔" + groundAlt + "，安全高度" + takeOffAlt);
                    //是否为逆序飞行，是则反向遍历杆塔列表
                    for (int i = missionCustomDialog.isReverseWaypoints() ? chooseTowers.length - 1 : 0; missionCustomDialog.isReverseWaypoints() ? i >= 0 : i < chooseTowers.length; ) {
                        //当前塔到下个杆塔之间增加安全点来连接两塔航迹
                        List<PointSimpleData> currentWayPointList = chosenTowerPointDatas.get(i).getWayPointList();
                        if (chooseTowers[i] && currentWayPointList != null && !currentWayPointList.isEmpty()) {
                            double currentMaxHeight = currentWayPointList.get(0).getAlt();
                            for (int i1 = 0; i1 < currentWayPointList.size(); i1++) {
                                if (currentWayPointList.get(i1).getAlt() > currentMaxHeight) {
                                    currentMaxHeight = currentWayPointList.get(i1).getAlt();
                                }
                            }
                            //将当前选择的线路与杆塔保存下来，为后续预览照片信息保存准备start
                            wpChosenTowerPointDatas.add(chosenTowerPointDatas.get(i).getClone());
                            String lineName = chosenTowerPointDatas.get(i).getLineName();
                            String towerName = chosenTowerPointDatas.get(i).getTowerName();
                            boolean isLineExist = false;
                            for (LineTowerPhotoInfo lineTowerPhotoInfo : lineTowerPhotoInfoList) {
                                if (lineTowerPhotoInfo.getLineName().equals(lineName)) {
                                    isLineExist = true;
                                    if (!lineTowerPhotoInfo.getTowerIds().contains(towerName)) {
                                        lineTowerPhotoInfo.getTowerIds().add(towerName);
                                    }
                                    break;
                                }
                            }
                            if (!isLineExist) {
                                LineTowerPhotoInfo lineTowerPhotoInfo = new LineTowerPhotoInfo();
                                lineTowerPhotoInfo.setLineName(lineName);
                                List<String> towerIds = new ArrayList<>();
                                towerIds.add(towerName);
                                lineTowerPhotoInfo.setTowerIds(towerIds);
                                lineTowerPhotoInfoList.add(lineTowerPhotoInfo);
                            }
                            //将当前选择的线路与杆塔保存下来，为后续预览照片信息保存准备end
                            towerSelectCount++;
                            missionBriefInfoStringBuilder.append(chosenTowerPointDatas.get(i).getTowerName());
                            if (i != chosenTowerPointDatas.size() - 1) {
                                missionBriefInfoStringBuilder.append("、");
                            }
                            if (!chosenPoints.isEmpty()) {
                                PointSimpleData lastPoint = chosenPoints.get(chosenPoints.size() - 1);
                                PointSimpleData firstPoint = currentWayPointList.get(0);
                                double angeToNext = WayPointKit.Companion.getA(
                                        lastPoint.getLat(), lastPoint.getLon(),
                                        firstPoint.getLat(), firstPoint.getLon());

                                //上基塔的塔上方过度点
                                PointSimpleData upLastP = new PointSimpleData();
                                upLastP.setLat(lastPoint.getLat());
                                upLastP.setLon(lastPoint.getLon());
                                upLastP.setAlt(lastPoint.getAlt() + 1);
                                upLastP.setHead(angeToNext);
                                upLastP.setUseOriginalHead(true);
                                upLastP.setGimbalPitch(0d);
                                upLastP.setUseOriginalGimbalPitch(true);
                                upLastP.setDevicePartName("过渡点");
                                Log.i(TAG, "在" + chosenTowerPointDatas.get(i).getName() + "处理时添加了上一个塔上方过渡点" + GsonUtil.getJsonString(upLastP));
                                chosenPoints.add(upLastP);

                                //下基塔的塔上方过渡点
                                PointSimpleData upFirstP = new PointSimpleData();
                                upFirstP.setLat(firstPoint.getLat());
                                upFirstP.setLon(firstPoint.getLon());
                                upFirstP.setAlt(Math.max(currentMaxHeight, firstPoint.getAlt() + 1));
                                upFirstP.setHead(angeToNext);
                                upFirstP.setUseOriginalHead(true);
                                upFirstP.setGimbalPitch(0d);
                                upFirstP.setUseOriginalGimbalPitch(true);
                                upFirstP.setDevicePartName("过渡点");

                                if (upFirstP.getAlt() - upLastP.getAlt() > 1) {
                                    PointSimpleData safeP1 = new PointSimpleData();
                                    safeP1.setLat(upLastP.getLat());
                                    safeP1.setLon(upLastP.getLon());
                                    safeP1.setHead(angeToNext);
                                    safeP1.setUseOriginalHead(true);
                                    safeP1.setGimbalPitch(0d);
                                    safeP1.setUseOriginalGimbalPitch(true);
                                    safeP1.setAlt(upFirstP.getAlt());
                                    safeP1.setDevicePartName("过渡点");
                                    Log.i(TAG, "在" + chosenTowerPointDatas.get(i).getName() + "添加了上一个塔上方安全点" + GsonUtil.getJsonString(safeP1));
                                    chosenPoints.add(safeP1);
                                }
                                if (upLastP.getAlt() - upFirstP.getAlt() > 1) {
                                    PointSimpleData safeP1 = new PointSimpleData();
                                    safeP1.setLat(upFirstP.getLat());
                                    safeP1.setLon(upFirstP.getLon());
                                    safeP1.setHead(angeToNext);
                                    safeP1.setUseOriginalHead(true);
                                    safeP1.setGimbalPitch(0d);
                                    safeP1.setUseOriginalGimbalPitch(true);
                                    safeP1.setAlt(upLastP.getAlt());
                                    safeP1.setDevicePartName("过渡点");
                                    Log.i(TAG, "在" + chosenTowerPointDatas.get(i).getName() + "添加了本塔上方安全点" + GsonUtil.getJsonString(safeP1));
                                    chosenPoints.add(safeP1);
                                }
                                Log.i(TAG, "在" + chosenTowerPointDatas.get(i).getName() + "添加了本塔上方过渡点" + GsonUtil.getJsonString(upFirstP));
                                chosenPoints.add(upFirstP);

                            }
                            boolean haveTongDaoPoint = false;
                            boolean haveTowerUpPoint = false;

                            for (PointSimpleData pointSimpleData : currentWayPointList) {
                                if (pointSimpleData.isTongdaoPoint()) {
                                    haveTongDaoPoint = true;
                                } else if (pointSimpleData.isTowerUpPoint()) {
                                    haveTowerUpPoint = true;
                                }
                                if (haveTongDaoPoint && haveTowerUpPoint) {
                                    break;
                                }
                            }


                            if (!inCloudTask) {
                                if (missionCustomDialog.isOnlyShootNextTower()) {
                                    //注意，如果是平台下发的通道任务，在TaskChooseActivity里已经处理了航点
                                    if (haveTongDaoPoint) {
                                        currentWayPointList.removeIf(new Predicate<PointSimpleData>() {
                                            @Override
                                            public boolean test(PointSimpleData pointSimpleData) {
                                                return pointSimpleData.getShoot() && !pointSimpleData.getDevicePartName().contains("通道");
                                            }
                                        });
                                    } else if (haveTowerUpPoint) {
                                        currentWayPointList.removeIf(new Predicate<PointSimpleData>() {
                                            @Override
                                            public boolean test(PointSimpleData pointSimpleData) {
                                                return pointSimpleData.getShoot() && !pointSimpleData.getDevicePartName().equals("塔头上侧") && !pointSimpleData.getDevicePartName().equals("塔顶位置");
                                            }
                                        });
                                    } else {
                                        currentWayPointList.clear();
                                    }
                                }
                                //用户选择本地缓存目录下的航迹时，需要根据选择生成任务记录，以便可以下载数据
                                for (PointSimpleData pointSimpleData : currentWayPointList) {
                                    FileUtil.printLongText(TAG, "非任务航点添加拍照数据前：" + GsonUtil.getJsonString(pointSimpleData));
                                    if (missionCustomDialog.isOnlyShootNextTower()) {
                                        if (haveTongDaoPoint) {
                                            if (pointSimpleData.isTongdaoPoint()) {
                                                TaskDataBean taskDataBean = new TaskDataBean();
                                                taskDataBean.setMediaName(pointSimpleData.getMediaName());
                                                taskDataBean.setDevicePartName(pointSimpleData.getDevicePartName());
                                                taskDataBean.setFolderPath("/" + chosenTowerPointDatas.get(i).getLineName() + "/" + chosenTowerPointDatas.get(i).getLineName() +
                                                        chosenTowerPointDatas.get(i).getTowerName() + "/");
                                                taskDataBean.setShot(false);
                                                taskDataBean.setPointIndexInTask(i);
                                                taskDataBean.setTowerIndexInTask(i);
                                                taskDataBean.setPhotoIndexInTask(photoIndex++);
                                                taskDataBean.setDownloaded(false);
                                                taskDataBean.setUploaded(false);
                                                taskDataBean.setRepeatedTimes(testAIContrast ? 1 : 0);
                                                taskDataBean.setLineName(chosenTowerPointDatas.get(i).getLineName());
                                                taskDataBean.setTowerName(chosenTowerPointDatas.get(i).getTowerName());
                                                totalTaskDataBean.add(taskDataBean);
                                                Log.i(TAG, "isOnlyShootNextTower haveTongDaoPoint 非任务航点添加拍照数据：" + GsonUtil.getJsonString(taskDataBean));
                                            }
                                        } else if (haveTowerUpPoint) {
                                            if (pointSimpleData.isTowerUpPoint()) {
                                                PointSimpleData pn = WayPointKit.Companion.getP(pointSimpleData, 1.0, WayPointKit.Companion.getFixAngle(pointSimpleData.getHead() - 180), -60, WayPointKit.Companion.getFixAngle(pointSimpleData.getHead() - 180) - 180, 2.1);
                                                pn.setDevicePartName("通道");
                                                pn.setMediaName(lineName + App.APPEND_STR + towerName + App.APPEND_STR + pn.getDevicePartName() + ".JPG");
                                                TaskDataBean taskDataBean = new TaskDataBean();
                                                taskDataBean.setMediaName(pn.getMediaName());
                                                taskDataBean.setDevicePartName(pn.getDevicePartName());
                                                taskDataBean.setFolderPath("/" + chosenTowerPointDatas.get(i).getLineName() + "/" + chosenTowerPointDatas.get(i).getLineName() +
                                                        chosenTowerPointDatas.get(i).getTowerName() + "/");
                                                taskDataBean.setShot(false);
                                                taskDataBean.setPointIndexInTask(i);
                                                taskDataBean.setTowerIndexInTask(i);
                                                taskDataBean.setPhotoIndexInTask(photoIndex++);
                                                taskDataBean.setDownloaded(false);
                                                taskDataBean.setUploaded(false);
                                                taskDataBean.setRepeatedTimes(testAIContrast ? 1 : 0);
                                                taskDataBean.setLineName(chosenTowerPointDatas.get(i).getLineName());
                                                taskDataBean.setTowerName(chosenTowerPointDatas.get(i).getTowerName());
                                                totalTaskDataBean.add(taskDataBean);
                                                Log.i(TAG, "isOnlyShootNextTower haveTowerUpPoint 非任务航点添加拍照数据：" + GsonUtil.getJsonString(taskDataBean));
                                            }
                                        }
                                    } else {
                                        if (pointSimpleData.getShoot()) {
                                            TaskDataBean taskDataBean = new TaskDataBean();
                                            taskDataBean.setMediaName(pointSimpleData.getMediaName());
                                            taskDataBean.setDevicePartName(pointSimpleData.getDevicePartName());
                                            taskDataBean.setFolderPath("/" + chosenTowerPointDatas.get(i).getLineName() + "/" + chosenTowerPointDatas.get(i).getLineName() +
                                                    chosenTowerPointDatas.get(i).getTowerName() + "/");
                                            taskDataBean.setShot(false);
                                            taskDataBean.setPointIndexInTask(i);
                                            taskDataBean.setTowerIndexInTask(i);
                                            taskDataBean.setPhotoIndexInTask(photoIndex++);
                                            taskDataBean.setDownloaded(false);
                                            taskDataBean.setUploaded(false);
                                            taskDataBean.setRepeatedTimes(testAIContrast ? 1 : 0);
                                            taskDataBean.setLineName(chosenTowerPointDatas.get(i).getLineName());
                                            taskDataBean.setTowerName(chosenTowerPointDatas.get(i).getTowerName());
                                            totalTaskDataBean.add(taskDataBean);
                                            Log.i(TAG, "非任务航点添加拍照数据：" + GsonUtil.getJsonString(taskDataBean));
                                        }
                                    }
                                }
                            }
                            int photoCount = 0;
                            if (isTongDaoTask || (bindTaskInfo == null && missionCustomDialog.isOnlyShootNextTower())) {
                                if (haveTongDaoPoint) {
                                    for (PointSimpleData pointSimpleData : currentWayPointList) {
                                        if (pointSimpleData.getDevicePartName().contains("通道")) {
                                            photoCount++;
                                            chosenPoints.add(pointSimpleData);
                                        } else if (!pointSimpleData.getShoot()) {
                                            chosenPoints.add(pointSimpleData);
                                        }
                                    }
                                } else if (haveTowerUpPoint) {
                                    for (PointSimpleData pointSimpleData : currentWayPointList) {
                                        if ("塔头上侧".equals(pointSimpleData.getDevicePartName()) || "塔顶位置".equals(pointSimpleData.getDevicePartName())) {
                                            photoCount++;
                                            PointSimpleData pn = WayPointKit.Companion.getP(pointSimpleData, 1.0, WayPointKit.Companion.getFixAngle(pointSimpleData.getHead() - 180), -60, WayPointKit.Companion.getFixAngle(pointSimpleData.getHead() - 180) - 180, 2.1);
                                            pn.setDevicePartName("通道");
                                            chosenPoints.add(pn);
                                        } else if (!pointSimpleData.getShoot()) {
                                            chosenPoints.add(pointSimpleData);
                                        }
                                    }
                                }
                            } else {
                                chosenPoints.addAll(currentWayPointList);
                                PointSimpleData lastPoint = currentWayPointList.get(currentWayPointList.size() - 1);
                                if (currentMaxHeight - lastPoint.getAlt() > 0.5) {
                                    double diffAlt = currentMaxHeight - lastPoint.getAlt();
                                    PointSimpleData pointSimpleData = new PointSimpleData();
                                    PeiwangTaskManager.setSafePointData(pointSimpleData, lastPoint);
                                    PointSimpleData afterPoint = WayPointKit.Companion.getP(pointSimpleData, diffAlt, pointSimpleData.getHead(), pointSimpleData.getGimbalPitch(), pointSimpleData.getHead(), 1);
                                    chosenPoints.add(afterPoint);
                                }
                                photoCount = chosenTowerPointDatas.get(i).getPhotoCount();
                            }
                            //根据杆塔选择修改通道的机头角度，防止出现倒拍通道
                            if (chosenTowerPointDatas.get(i).bePw() && !currentWayPointList.isEmpty()
                                    && i < chooseTowers.length - 1) {
                                int k = i + 1;
                                for (; k < chooseTowers.length; k++) {
                                    if (chooseTowers[k]) {
                                        TowerPointData thisTpd = chosenTowerPointDatas.get(i);
                                        TowerPointData nextTpd = chosenTowerPointDatas.get(k);
                                        Double toward = thisTpd.getAngleToNextTower(nextTpd);
                                        if (toward != null) {
                                            PointSimpleData pointSimpleData = chosenPoints.get(chosenPoints.size() - 1);
                                            if (pointSimpleData.getDevicePartName() != null && pointSimpleData.getDevicePartName().contains("通道")) {
                                                pointSimpleData.setHead(toward);
                                            } else {
                                                Log.i(TAG, "当前设置的航点名字 " + pointSimpleData.getDevicePartName());
                                            }
                                        }
                                        break;
                                    }
                                }
                            }

                            tpds.add(chosenTowerPointDatas.get(i));
                            shootCount += photoCount;
                            Log.i(TAG, "选择了" + chosenTowerPointDatas.get(i).getName() + "，拍照点" + photoCount);
                        }
                        i = missionCustomDialog.isReverseWaypoints() ? i - 1 : i + 1;
                    }
                    if (chosenPoints.size() < 2) {
                        Log.d(TAG, "航点数过少");
                        ToastUtils.setResultToToast("请先至少选择一个至少包含两个航点的航迹");
                        missionCustomDialog.dismiss();
                        return;
                    }
                    List<PointSimpleData> tmp = new ArrayList<>();
                    PointSimpleData firstPointSimpleData = chosenPoints.get(0);
                    PointSimpleData lastPointSimpleData = chosenPoints.get(chosenPoints.size() - 1);

                    boolean onFly = (airiaDroneStatus.onFlying || airiaDroneStatus.armed);
                    groundAlt = (double) missionCustomDialog.getGroundAlt();
                    double currentAbsoluteAlt = AiriaDroneStatus
                            .getDroneStatus().absolutAlt == null ? AiriaDroneStatus
                            .getDroneStatus().relativeAlt + groundAlt : AiriaDroneStatus
                            .getDroneStatus().absolutAlt;
                    double takeoffAbsoluteAlt = takeOffAlt + groundAlt;
                    double firstUpAlt = firstPointSimpleData.getAlt() + (takeOffAlt < 35 ? 2 : 1.5);

                    PointSimpleData secondSafeLocation = new PointSimpleData();
                    secondSafeLocation.setLat(airiaDroneStatus.latitude);
                    secondSafeLocation.setLon(airiaDroneStatus.longitude);
                    secondSafeLocation.setAlt(Math.max(currentAbsoluteAlt, Math.max(firstUpAlt, takeoffAbsoluteAlt)));
                    double distance2DFromFirstPoint = GpsUtils.distance(
                            airiaDroneStatus.latitude, airiaDroneStatus.longitude,
                            firstPointSimpleData.getLat(), firstPointSimpleData.getLon());
                    double headToFirstPoint = WayPointKit.getA(airiaDroneStatus.latitude, airiaDroneStatus.longitude,
                            firstPointSimpleData.getLat(), firstPointSimpleData.getLon());
                    secondSafeLocation.setGimbalPitch(0d);
                    secondSafeLocation.setUseOriginalGimbalPitch(true);
                    secondSafeLocation.setHead(headToFirstPoint);
                    secondSafeLocation.setUseOriginalHead(true);
                    if (onFly) {
                        //在空中悬停时上传执行航点任务，需要主动添加当前位置上方安全点。在地面上执行航线任务时飞控会自己添加
                        tmp.add(secondSafeLocation);
                    }
                    if (distance2DFromFirstPoint > 1) {
                        PointSimpleData thirdSafeLocation = new PointSimpleData();
                        thirdSafeLocation.setLon(firstPointSimpleData.getLon());
                        thirdSafeLocation.setLat(firstPointSimpleData.getLat());
                        thirdSafeLocation.setAlt(secondSafeLocation.getAlt());
                        thirdSafeLocation.setHead(headToFirstPoint);
                        thirdSafeLocation.setUseOriginalHead(true);
                        thirdSafeLocation.setGimbalPitch(0d);
                        thirdSafeLocation.setUseOriginalGimbalPitch(true);
                        if (onFly) {
                            //在空中悬停时上传执行航点任务，需要主动添加第一个航点上方安全点。在地面上执行航线任务时飞控会自己添加
                            tmp.add(thirdSafeLocation);
                        }
                    }

                    //移除过近的非拍照点，避免报错航点过近
                    //本区块代码,主要是为了删除过近的非拍照航点，减少后续处理复杂度
                    for (int i = 0; i < chosenPoints.size() - 1; i++) {
                        PointSimpleData p1 = chosenPoints.get(i);
                        PointSimpleData p2 = chosenPoints.get(i + 1);
                        if (WayPointKit.Companion.isSamePosition(p1, p2)) {
                            if (!p1.getShoot()) {
                                Log.i(TAG, "移除过近非拍照点" + GsonUtil.getJsonString(p1));
                                chosenPoints.remove(i);
                                i--;
                            } else if (!p2.getShoot()) {
                                Log.i(TAG, "移除过近非拍照点" + GsonUtil.getJsonString(p2));
                                chosenPoints.remove(i + 1);
                            }
                        }
                    }
                    tmp.addAll(chosenPoints);
                    chosenPoints.clear();
                    if (testAE) {
                        Log.i(TAG, "光线测试，调整云台角度");
                        Random random = new Random(100);
                        for (PointSimpleData pointSimpleData : tmp) {
                            if (pointSimpleData.getShoot()) {
                                pointSimpleData.setGimbalPitch((double) (-random.nextInt(91)));
                            }
                        }
                    }
                    chosenPoints.addAll(tmp);

                    Log.i(TAG, "航迹选择完毕,共" + chosenPoints.size() + "个航点，共" + shootCount + "个拍照点");
                    for (int c = 0; c < chosenPoints.size(); c++) {
                        Log.i(TAG, "航点序号" + c + " : " + GsonUtil.getJsonString(chosenPoints.get(c)));
                    }

                    //对尾点是拍照点的情况下，增加一个过度点，防止出现辅助异常以及拍照回调处理异常
                    if (!chosenPoints.isEmpty() && chosenPoints.get(chosenPoints.size() - 1).getShoot()) {
                        PointSimpleData lastP = chosenPoints.get(chosenPoints.size() - 1).getCopy();
                        lastP.setDevicePartName("过渡点");
                        lastP.setShoot(false);
                        lastP.setAlt(lastP.getAlt() + 0.6);
                        Log.i(TAG, "在末尾添加一个过度点，避免飞行控制异常");
                        chosenPoints.add(lastP);
                    }
                    Log.i(TAG, "totalTaskDataBean:" + totalTaskDataBean + ";inCloudTask:" + inCloudTask);
                    if (totalTaskDataBean != null && !totalTaskDataBean.isEmpty()) {
                        for (TaskDataBean taskDataBean : totalTaskDataBean) {
                            Log.i(TAG, "航迹选择完毕,任务数据的拍摄点位:" + taskDataBean.getDevicePartName());
                        }
                    }
                    //后续注释
                    /*if (mVisionSettingsFragment != null) {
                        Log.i(TAG,"去关闭避障");
                        ((VisionSettingsFragment) mVisionSettingsFragment).disableBiZhang();
                    }*/
                    //会出现wayPointKit的waypointMissionCallback监听回调一直没有走，所以有可能为null，在此处再次设置一下。
                    if (wayPointKit.getWaypointMissionCallback() == null) {
                        wayPointKit.setWaypointMissionCallback(waypointMissionCallback);
                    }
                    String loadError = wayPointKit.loadWayPoints(
                            chosenPoints, totalTaskDataBean, missionCustomDialog.getGroundAlt(),
                            (int) airiaDroneStatus.aircraftYaw,
                            missionCustomDialog.getChosenSpeed(),
                            rectify_enable, missionCustomDialog.getAiHelpTimeInMs(),
                            !testAEResearch, record_video, ai_ae_enable,
                            spot_check, auto_rtl, useNpu, takeOffAlt, defect_enable, isPd,
                            isHeadAlongWayLine, isGimbalAlongWayLine, testAIContrast, need_thermal,
                            isTongDaoTask || (bindTaskInfo == null && missionCustomDialog.isOnlyShootNextTower()));
                    if (loadError != null) {
                        ToastUtils.setResultToToast(loadError);
                    } else {
                        missionBriefInfoStringBuilder.append("\n");
                        missionBriefInfoStringBuilder.append("杆塔个数：").append(towerSelectCount).append("\n");
                        missionBriefInfoStringBuilder.append("航点个数：").append(chosenPoints.size()).append("\n")
                                .append("拍照点：").append(shootCount).append("\n")
                                .append("安全起飞高度：").append(secondSafeLocation.getAlt() - groundAlt).append("\n")
                                .append("返航高度:").append(missionCustomDialog.getGoHomeAlt()).append("\n");
                        missionCustomDialog.showUploadingPanel(missionBriefInfoStringBuilder.toString(), chosenPoints.size());
                    }


                }

                @Override
                public void onStart() {
                    if (rtkFinalCheck) {
                        ToastUtils.setResultToToast("未使用RTK来计算航线，请确认安全！！如果继续请再点击一次");
                        rtkFinalCheck = false;
                        return;
                    }
                    //航线任务上传并准备好后，启动任务的按钮才能点击
                    if (!missionNotAllowed) {
                        wayPointKit.startMission(currentMissionId);
                    }
                }
            });
        }
    }

    public void loadLocalPointFile() {
        if (inCloudTask && isInRecordTask) {
            return;
        }
        if (!LaunchActivity.isAppStarted()) {
            Log.d(TAG, "从MainActivity退出，注销");
            SharedPreferencesUtil.setSpUser(MainActivity.this, null);
            App.getInstance().setLoginUserDetailData(null);
            startActivity(new Intent(MainActivity.this, LaunchActivity.class));
            finish();
            return;
        }
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                FileUtil.createDir(currentShootSnapPath);
                File pointFile = new File(App.getInstance().getPointFolderPath());
                File[] groupFiles = pointFile.listFiles();
                FileUtil.printLongText(TAG, "loadLocalPointFile All:" + Arrays.toString(groupFiles));
                if (groupFiles != null) {
                    chosenTowerPointDatas = new ArrayList<>();
                    for (File groupFile : groupFiles) {
                        if (groupFile.isDirectory() /*&& !groupFile.getName().contains("线")*/) {
                            Log.i(TAG, "loadLocalPointFile groupFile:" + groupFile.getAbsolutePath());
                            chosenTowerPointDatas.addAll(TowerFileParser.loadLocalFileFromPointFolder(groupFile.getAbsolutePath()));
                        }
                    }
                }
                for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                    Log.i(TAG, "loadLocalPointFile chosenTowerPointData:" + chosenTowerPointDatas.get(i).toString());
                }
            }
        });
    }

    public void updateLocalPointFile() {
        if (isUpdateTowerFile.compareAndSet(true, false)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    File pointFile = new File(App.getInstance().getPointFolderPath());
                    File[] groupFiles = pointFile.listFiles();
                    FileUtil.printLongText(TAG, "updateLocalPointFile All:" + Arrays.toString(groupFiles));
                    if (groupFiles != null) {
                        chosenTowerPointDatas = new ArrayList<>();
                        for (File groupFile : groupFiles) {
                            if (groupFile.isDirectory() && !groupFile.getName().contains("线")) {
                                Log.i(TAG, "updateLocalPointFile groupFile:" + groupFile.getAbsolutePath());
                                chosenTowerPointDatas.addAll(TowerFileParser.loadLocalFileFromPointFolder(groupFile.getAbsolutePath()));
                            }
                        }
                    }
                    for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                        Log.i(TAG, "updateLocalPointFile chosenTowerPointData:" + chosenTowerPointDatas.get(i).toString());
                    }
                }
            });
        }
    }

    public void addTowerPointData(TowerPointData towerPointData) {
        try {
            FileUtil.printLongText(TAG, "addTowerPointData :" + GsonUtil.getJsonString(towerPointData));
            towerPointData.fixDevicePartName();
            towerPointData.fixMediaName();
            Log.i(TAG, "addTowerPointData chosenTowerPointDatas.size():" + chosenTowerPointDatas.size());
            Log.i(TAG, "addTowerPointData recordChosenTowerPointDatas.size():" + recordChosenTowerPointDatas.size());
            for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                //当前航线是覆盖的航线时，更新列表
                if (chosenTowerPointDatas.get(i).getTowerFile().equals(towerPointData.getTowerFile())) {
                    Log.i(TAG, "addTowerPointData chosenTowerPointDatas 覆盖:" + towerPointData.getTowerFile());
                    chosenTowerPointDatas.remove(i);
                    chosenTowerPointDatas.add(i, towerPointData);
                    if (recordChosenTowerPointDatas.isEmpty()) {
                        recordChosenTowerPointDatas.add(towerPointData);
                    } else {
                        boolean isContain = false;
                        for (int i1 = 0; i1 < recordChosenTowerPointDatas.size(); i1++) {
                            if (recordChosenTowerPointDatas.get(i).getTowerFile().equals(towerPointData.getTowerFile())) {
                                Log.i(TAG, "addTowerPointData recordChosenTowerPointDatas 覆盖:" + towerPointData.getTowerFile());
                                recordChosenTowerPointDatas.remove(i);
                                recordChosenTowerPointDatas.add(i, towerPointData);
                                isContain = true;
                            }
                        }
                        if (!isContain) {
                            recordChosenTowerPointDatas.add(towerPointData);
                        }
                    }
                    try {
                        chosenTowerPointDatas.sort(TowerPointData.TowerPointDataComparator);
                        recordChosenTowerPointDatas.sort(TowerPointData.TowerPointDataComparator);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                    addMapTowerMarker(towerPointData);
                    return;
                }
            }
            chosenTowerPointDatas.add(towerPointData);
            try {
                chosenTowerPointDatas.sort(TowerPointData.TowerPointDataComparator);
            } catch (Exception e) {
                e.printStackTrace();
            }
            recordChosenTowerPointDatas.add(towerPointData);
            addMapTowerMarker(towerPointData);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void removeLastTowerPointData() {
        if (chosenTowerPointDatas.size() > 0) {
            chosenTowerPointDatas.remove(chosenTowerPointDatas.size() - 1);
        }
    }

    private void refreshFacingForNow() {
        refreshFacing(AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                AiriaDroneStatus.getDroneStatus().aircraftYaw,
                -1,
                AiriaDroneStatus.getDroneStatus().gimbalPitch);
    }

    private long startRectifyTime = 0;
    private long endRectifyTime = 0;

    /**
     * 开启纠偏识别
     *
     * @param hoverTime
     */
    private void startRectify(long hoverTime) {
        if (isRectifying.compareAndSet(false, true)) {
            forceStop.set(false);
            overYaw.set(false);
            overPitch.set(false);
            isAEFixed.set(false);
            isFaceRecognition = true;
            if (hoverTime > 0) {
                currentPointZoomInCount = 0;
                currentPointLastMaxScale = 0;
                startRectifyTime = System.currentTimeMillis();
                endRectifyTime = startRectifyTime + hoverTime;
            } else {
                startRectifyTime = 0;
                endRectifyTime = 0;
                if (testSavePicture) {
                    startSavePictureTime = 0;
                    currentRecordPictureTmpFolderPath = currentRecordPictureTotalFolderPath + DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + "/";
                    FileUtil.createDir(currentRecordPictureTmpFolderPath);
                }
            }
            aiRectifyCacheResults.clear();

//            AiriaThreadPoolManager.execute(new Runnable() {
//                @Override
//                public void run() {
//                    AiProvider.getINSTANCE().collectingFromLogCat(forceStop, MainActivity.this);
//                }
//            });
            executorServiceForRectify = AiriaThreadPoolManager.getExecutorService(1, CheckClient.getRRTT());

            executorServiceForRectify.execute(new Runnable() {
                @Override
                public void run() {

//                     TODO: 2022/4/20 测试纠偏sdk代码 开始
                    if (testAI) {
                        File file = new File("/sdcard/fczw/rectify_test/");
                        FileUtil.createDir(App.getInstance().getRectifyPhotoCachePath());

                        if (file.exists() && file.isDirectory()) {
                            File[] testImages = file.listFiles(new FilenameFilter() {
                                @Override
                                public boolean accept(File dir, String name) {
                                    return name.toLowerCase().contains(".jpg");
                                }
                            });

                            if (testImages != null) {
                                for (int i = 0; i < testImages.length; i++) {
                                    long bitmapDealStart = System.currentTimeMillis();
                                    Bitmap bitmap = BitmapUtil.readBitmap(testImages[i].getAbsolutePath());
                                    onBitmapReceived(bitmap, bitmap.getWidth(), bitmap.getHeight());
                                    if (forceStop.get()) {
                                        break;
                                    }
                                    if (!bitmap.isRecycled()) {
                                        bitmap.recycle();
                                    }
                                    Log.d(TAG_2, "本次bitmap处理用时" + (System.currentTimeMillis() - bitmapDealStart) + "ms");

                                    try {
                                        Thread.sleep(300);
                                    } catch (InterruptedException e) {
                                        Thread.currentThread().interrupt();
                                        break;
                                    }
                                }
                            }
                            return;
                        }
                    }
//                     TODO: 2022/4/20 测试纠偏sdk代码块 结束

                    if (ai_ae_enable) {
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    if (fpvInteractionWidget != null) {
                                        fpvInteractionWidget.increaseEv(ev_step);
                                    }
                                } catch (InterruptedException e) {
                                    e.printStackTrace();
                                }

                                AiriaCamera.setAELockEnable(false);
                            }
                        });
                    }

//                    if (focusExposureSwitchWidget != null) {
//                        focusExposureSwitchWidget.changeToFocus();
//                    }

                    long bitmapDealStart = 0;
                    int detectCount = 1;

//                    if (testAIContrast) {
//                        // 效果对比，在AI辅助前拍一张
//                        String setShootPhotoError = AiriaCamera.Companion.shootPhotoSync();
//                        try {
//                            Thread.sleep(1000);
//                        } catch (InterruptedException e) {
//                            Thread.currentThread().interrupt();
//                            return;
//                        }
//                    }
                    bitmapDealStart = System.currentTimeMillis();
                    if (WayPointKit.Companion.isInMission() && isTongDaoTask) {
                        lastTongDaoCount = tongDaoAlarmView.getDataCount();
                    }
                    while (isRectifying.get() && !forceStop.get()) {
                        if (endRectifyTime > 0 && System.currentTimeMillis() > endRectifyTime - 300) {
                            Log.d(TAG_2, "stop r-");
                            break;
                        }

                        Bitmap bitmap = primaryFpvWidget.getBitmap(width, height);
                        if (testSavePicture && (startSavePictureTime == 0 || System.currentTimeMillis() - startSavePictureTime > 1999)) {
                            BitmapUtil.saveBitmap(bitmap,
                                    currentRecordPictureTmpFolderPath
                                            + DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + ".jpg");
                            startSavePictureTime = System.currentTimeMillis();
                        }
                        onBitmapReceived(bitmap, bitmap.getWidth(), bitmap.getHeight());
                        if (forceStop.get()) {
                            break;
                        }
                        try {
                            Thread.sleep(100);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                        long costTime = (System.currentTimeMillis() - bitmapDealStart);
                        Log.d(TAG_2, "cbm t" + costTime + "ms");

                        if (startRectifyTime > 0) {
                            if (hoverTime <= costTime) {
                                Log.d(TAG_2, "花费时间" + costTime + "ms,超过" + hoverTime + "ms");
                                break;
                            }
                            if (hoverTime < 1.6 * costTime) {
                                try {
                                    Thread.sleep(hoverTime - costTime);
                                    Log.d(TAG_2, "花费时间" + costTime + "ms,接近" + hoverTime + "ms，等待结束");
                                    break;
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    break;
                                }
                            }
                        }
                    }
                    if (WayPointKit.Companion.isInMission() && isTongDaoTask && tongDaoAlarmDataList.size() == lastTongDaoCount) {
                        Log.i(TAG, "本拍照点未检测到通道外破,当前外破巡检正常");
                        ToastUtils.setResultToToast("当前外破巡检正常");
                    }
                    Log.d(TAG_2, "纠偏变焦处理结束,花费" + (System.currentTimeMillis() - bitmapDealStart) + "ms");
                    //等纠偏结束后开始对焦
//                    AiriaCamera.Companion.setAFAndFocus();
                    aiRectifyCacheResults.clear();
                    forceStop.set(true);
                    clearTrackingView();
                    isFaceRecognition = false;
                    isRectifying.set(false);
                }
            });
        }
    }

    private void simulateClick(float x, float y) {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                while (AiriaCamera.Companion.getIsAEDealing() && !isDestroyed() && !isFinishing()) {
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                Log.i(TAG, "aaa tar x=" + x + " ,y=" + y);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        fpvInteractionWidget.onTouch(fpvInteractionWidget, MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_UP, x /*+ xOffset*/, Math.max(y - fpvInteractionWidget.getY(), 0), 0));
                        isAEFixed.set(true);
                    }
                });
            }
        });
    }


    //模拟点击测试
    private void simulateClickTest(float x, float y) {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
//                runOnUiThread(new Runnable() {
//                    @Override
//                    public void run() {
                try {
                    Thread.sleep(10_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                inst = new Instrumentation();
                int count = 0;
                while (count++ < 200 && !isFinishing() && !isDestroyed()) {
//                    primaryFpvWidget.showVideoDecoderState("点击前" + count);
                    inst.sendPointerSync(MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(),
                            MotionEvent.ACTION_DOWN, x, y, 0));
                    inst.sendPointerSync(MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(),
                            MotionEvent.ACTION_UP, x, y, 0));
//                    primaryFpvWidget.showVideoDecoderState("点击后");
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
//                    }
//                });
            }
        });
    }

    private void setSimulateClickCenter(View view, float k) {
//        if (fpv_overlay != null) {
//            fpv_overlay.cl(0.5f, k);
//        }
        float x = view.getX() + (view.getRight() - view.getLeft()) / 2;
        float y = view.getY() + (view.getBottom() - view.getTop()) * k;
        if (k > 0.5) {
            Bitmap bitmap = primaryFpvWidget.getBitmap(width, height);
            PARData parData = PARData.calculate("底部分析", bitmap, 0, (int) (bitmap.getHeight() * 0.75),
                    bitmap.getWidth(), (int) (bitmap.getHeight() * 0.96));
            doli(primaryFpvWidget, bitmap.getWidth(), bitmap.getHeight(), parData, false);
            bitmap.recycle();
            return;
        }

//        Log.i(TAG, "t target x " + x + " y " + y);
//        Log.i(TAG, "t center l " + rl_bg_container.getLeft()
//                + " t " + rl_bg_container.getTop()
//                + " r " + rl_bg_container.getRight() + " b " + rl_bg_container.getBottom() +
//                " x " + rl_bg_container.getX() + " y " + rl_bg_container.getY());
//        dstXoffset = x;
        simulateClick(x, y);
    }

    private void onBitmapReceived(Bitmap bitmap, int bitmapWidth, int bitmapHeight) {
        if (bitmap == null) {
            Log.e(CheckClient.getRRTT(), "null bitmap received");
            return;
        }
        Log.d(CheckClient.getRRTT(), "bitmap w=" + bitmap.getWidth() + ",h=" + bitmap.getHeight()
                + " ,c=" + bitmap.getConfig() + " ,ByteCount=" + bitmap.getByteCount()
                + ",AllocationByteCount=" + bitmap.getAllocationByteCount());
        if (!isRectifying.get()) {
            if (!bitmap.isRecycled()) {
                bitmap.recycle();
            }
            return;
        }
        boolean isInMission = WayPointKit.Companion.isInMission();
        if (isInMission && testAEResearch) {
            if ((overPitch.get() && overYaw.get()) ||
                    (pausedTime > 0 && (System.currentTimeMillis() - pausedTime) > 4000)) {
                if (isRectifyEnding.compareAndSet(false, true)) {
                    if (!bitmap.isRecycled()) {
                        bitmap.recycle();
                    }
                    pausedTime = 0;
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            if (testAIContrast) {
                                String setShootPhotoError = AiriaCamera.Companion.shootPhotoSync();
                                try {
                                    Thread.sleep(1000);
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    isRectifyEnding.set(false);
                                    return;
                                }
                                AiriaCamera.Companion.resetZoom(2);
                            } else {
                                captureAction(overYaw.get() && overPitch.get());
                            }
                            wayPointKit.resumeMission();
                            isRectifyEnding.set(false);
                        }
                    });
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            clickRecognition();
                        }
                    });
                    return;
                }
            }
        }


        int currentTarget = wayPointKit.getLabelOfTarget();
        int[] targetRect = new int[4];
        rectifyStringBuilder.setLength(0);
        List<Result> resultsOfRectify = null;
        if (isTongDaoTask) {
            resultsOfRectify = AiriaDetectUtil.INSTANCE.identify(bitmap, 1);
        } else {
            resultsOfRectify = AiProvider.getINSTANCE().detectBitmap(bitmap);
        }
        if (forceStop.get() || (endRectifyTime > 0 && System.currentTimeMillis() > endRectifyTime)) {
            if (!bitmap.isRecycled()) {
                bitmap.recycle();
            }
            return;
        }
        List<RectF> arrows = null;
        if (resultsOfRectify != null && !resultsOfRectify.isEmpty()) {
            for (Result result : resultsOfRectify) {
                if (result.iskeyPoint && result.slopArrow.isValid()) {
                    if (arrows == null) {
                        arrows = new ArrayList<>();
                    }
                    arrows.add(new RectF(result.slopArrow.startX,
                            result.slopArrow.startY,
                            result.slopArrow.endX, result.slopArrow.endY));
                    Log.i(TAG, "箭头 " + result);
                }
            }
        }
        /*if (WayPointKit.Companion.isInMission() && isTongDaoTask && tongDaoAlarmDataList.size() == lastTongDaoCount && lastTongDaoCount < 2) {
            Result result = new Result();
            int halfSize = 60;
            result.x1 = (int) Math.max(Math.round(0.5 * width) - halfSize, 0);
            result.x2 = (int) Math.min(Math.round(0.5 * width) + halfSize, width);
            result.y1 = (int) Math.max(Math.round(0.5 * height) - halfSize, 0);
            result.y2 = (int) Math.min(Math.round(0.5 * height) + halfSize, height);
            result.label = 50;
            result.score = 0.7f;
            result.isManualSet = true;
            if (resultsOfRectify == null) {
                resultsOfRectify = new ArrayList<>();
            }
            resultsOfRectify.add(result);
            Log.i(TAG, "通道巡检 添加手动辅助识别结果" + result);
        }*/
//        primaryFpvWidget.updateArrows(arrows);
        if (resultsOfRectify == null) {
//            if (!testAEResearch) {
//                PARData parData = PARData.calculate("中心分析1 ", bitmap,
//                        (int) (bitmap.getWidth() * 0.3), (int) (bitmapHeight * 0.3),
//                        (int) (bitmapWidth * 0.7), (int) (bitmapHeight * 0.7));
//                doli(primaryFpvWidget, bitmapWidth, bitmapHeight, parData, true);
//            }
            if (!bitmap.isRecycled()) {
                bitmap.recycle();
            }
        } else {
            Log.i(TAG, "rectify results =" + GsonUtil.getJsonString(resultsOfRectify));
            if (WayPointKit.Companion.isInMission() && isTongDaoTask && tongDaoAlarmDataList.size() == lastTongDaoCount) {
                handleTongDaoWp(bitmap, resultsOfRectify);
            }
            if (aiRectifyUpdateTime == 0 || System.currentTimeMillis() - aiRectifyUpdateTime > 300) {
                aiRectifyUpdateTime = System.currentTimeMillis();
                aiRectifyCacheResults.clear();
                aiRectifyCacheResults.addAll(resultsOfRectify);
            }
            if (endRectifyTime > 0 && System.currentTimeMillis() > endRectifyTime - 200) {
                Log.i(TAG, "jjkk 无需画框和纠偏，时间超期");
                if (!bitmap.isRecycled()) {
                    bitmap.recycle();
                }
                return;
            }

            try {
                updateMultiTrackingView(resultsOfRectify, new int[]{currentTarget},
                        bitmapWidth, bitmapHeight);
            } catch (Exception e) {
                e.printStackTrace();
            }
            try {
                Thread.sleep(40);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }

            findTargetRect(isInMission, targetRect, resultsOfRectify, currentTarget);
            if (targetRect[0] == 0 && targetRect[1] == 0 && targetRect[2] == 0 && targetRect[3] == 0) {
//                if (!testAEResearch) {
//                    PARData parData = PARData.calculate("中心分析2 ", bitmap,
//                            (int) (bitmap.getWidth() * 0.3), (int) (bitmapHeight * 0.3),
//                            (int) (bitmapWidth * 0.7), (int) (bitmapHeight * 0.7));
//                    doli(primaryFpvWidget, bitmapWidth, bitmapHeight, parData, true);
//                }
                if (!bitmap.isRecycled()) {
                    bitmap.recycle();
                }
            } else {
                Log.i(CheckClient.getRRTT(), "135 r=" + targetRect[0] + "," + targetRect[1] + "," + targetRect[2] + "," + targetRect[3]);
                RectF rectF = new RectF(targetRect[0], targetRect[1], targetRect[2], targetRect[3]);
                PARData parData = PARData.calculate("目标区域分析", bitmap, rectF);
                postTargetRect(primaryFpvWidget, rectF, bitmapWidth, bitmapHeight, parData, currentTarget);
                bitmap.recycle();
            }
        }
    }

    /**
     * 50 推土机
     * 51 塔吊
     * 52 吊车
     * 53 挖掘机
     * 54 翻斗车
     * 55 水泥泵车
     * 56 其他施工机械
     * 57 铲车
     */
    private void handleTongDaoWp(Bitmap bitmap, List<Result> resultsOfRectify) {
        Bitmap tongdaoBitmap = Bitmap.createBitmap(bitmap);
        List<Result> tongDaoWaiPoResults = new ArrayList<>();
        StringBuilder tongDaoMsg = new StringBuilder();
        tongDaoMsg.append("识别到");
        for (int i = 0; i < resultsOfRectify.size(); i++) {
            if (50 <= resultsOfRectify.get(i).label && resultsOfRectify.get(i).label <= 57) {
                if (!tongDaoWaiPoResults.isEmpty()) {
                    tongDaoMsg.append("/");
                }
                tongDaoMsg.append(ResultConvertUtil.getTagFromLabel(resultsOfRectify.get(i)));
                tongDaoWaiPoResults.add(resultsOfRectify.get(i));
            }
        }
        tongDaoMsg.append("过近");
        Log.i(TAG, "通道巡检 handleTongDaoWp tongDaoMsg :" + tongDaoMsg);
        if (!tongDaoWaiPoResults.isEmpty()) {
            ToastUtils.setResultToToast("注意！" + tongDaoMsg);
            TongDaoAlarmData tongDaoAlarmData = new TongDaoAlarmData();
            String path = currentTongDaoAlarmTmpFolderPath
                    + tongDaoMsg + App.APPEND_STR + DateOrTimeFormatUtil.getTimeNameTmp7(System.currentTimeMillis()) + ".jpg";
            tongDaoAlarmData.setAlarmMsg(tongDaoMsg.toString());
            tongDaoAlarmData.setPreviewPath(path);
            Log.i(TAG, "通道巡检 handleTongDaoWp :" + GsonUtil.getJsonString(tongDaoAlarmData));
            tongDaoAlarmDataList.add(tongDaoAlarmData);
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    saveTongDaoBitmap(tongdaoBitmap, tongDaoWaiPoResults, tongDaoAlarmData);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tongDaoAlarmView.refreshData(tongDaoAlarmDataList);
                            if (tongDaoAlarmView.getVisibility() == View.GONE) {
                                tongDaoAlarmView.setVisibility(View.VISIBLE);
                                tongdao_info_expand.setVisibility(View.GONE);
                            }
                        }
                    });
                }
            });
        } else {
            Log.i(TAG, "本次识别未检测到通道外破,当前外破巡检正常");
        }
    }

    private void saveTongDaoBitmap(Bitmap bitmap, List<Result> resultsOfRectify, TongDaoAlarmData tongDaoAlarmData) {
        Bitmap bitmap1 = Bitmap.createBitmap(960, 720, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap1);
        Paint paint = new Paint();
        paint.setColor(Color.RED);
        paint.setStyle(Paint.Style.STROKE);//不填充
        paint.setStrokeWidth(1);  //线的宽度
        canvas.drawBitmap(bitmap, 0, 0, paint);

        TextPaint textPaint = new TextPaint();
        textPaint.setColor(Color.RED);
        textPaint.setTextSize(26);
        if (resultsOfRectify != null && !resultsOfRectify.isEmpty()) {
            for (int i = 0; i < resultsOfRectify.size(); i++) {
                Result result = resultsOfRectify.get(i);
                RectF rectF = result.getRect();
                Log.e(TAG, "加r " + rectF);
                canvas.drawRect(rectF, paint);
                String value = result.label > 10 && result.label < 13 ?
                        result.label + ",宽" + rectF.width() + "高" + rectF.height() :
                        result.label + ":" + ResultConvertUtil.getTagFromLabel(result);
                canvas.drawText(value, rectF.left + 2, rectF.bottom + 2, textPaint);
            }
        }
        canvas.save();
        canvas.restore();
        Log.e(TAG, "通道巡检 保存bm");
        BitmapUtil.saveBitmap(bitmap1, tongDaoAlarmData.getPreviewPath());
        try {
            Thread.sleep(800);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!bitmap1.isRecycled()) {
            bitmap1.recycle();
        }
        if (!bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

    private void testSpotTarget(View parent, int width, int height, int x, int y, Point target) {
        RectF trackingRect = new RectF();
        trackingRect.left = width / x * target.x;
        trackingRect.right = width / x * (target.x + 1);
        trackingRect.top = height / y * target.y;
        trackingRect.bottom = height / y * (target.y + 1);
        int leftOffset = parent.getLeft();
        int topOffset = parent.getTop();

        Log.i(CheckClient.getRRTT(), "clk target pwidth=" + parent.getWidth() + " pheight=" + parent.getHeight()
                + " pleft=" + leftOffset + " ptop=" + topOffset);
        final int l = (int) ((trackingRect.centerX() - trackingRect.width() / 2) * parent.getWidth() / width) + leftOffset;
        final int t = (int) ((trackingRect.centerY() - trackingRect.height() / 2) * parent.getHeight() / height) + topOffset;
        final int r = (int) ((trackingRect.centerX() + trackingRect.width() / 2) * parent.getWidth() / width) + leftOffset;
        final int b = (int) ((trackingRect.centerY() + trackingRect.height() / 2) * parent.getHeight() / height) + topOffset;
        int centerTargetX = (l + r) / 2;
        int centerTargetY = (t + b) / 2;
        Log.i(CheckClient.getRRTT(), "clk cl=" + l + " cr=" + r
                + " ct=" + t + " cb=" + b);
        simulateClick(centerTargetX, centerTargetY);
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Log.d(TAG, "被中断33");
            Thread.currentThread().interrupt();
        }
    }

    private void doli(View parent, int width, int height, PARData parData, boolean sleep) {
        if (spot_check || !sleep) {
            RectF trackingRect = new RectF();
            if (parData.min < 45 || parData.average < 72) {
                trackingRect.left = parData.minPosition.x;
                trackingRect.right = parData.minPosition.x + 2;
                trackingRect.top = parData.minPosition.y;
                trackingRect.bottom = parData.minPosition.y + 2;
            } else if (parData.average > 210 && parData.min > 180) {
                trackingRect.left = parData.maxPosition.x;
                trackingRect.right = parData.maxPosition.x + 2;
                trackingRect.top = parData.maxPosition.y;
                trackingRect.bottom = parData.maxPosition.y + 2;
            } else {
                Log.d(TAG, "no need to doli");
                return;
            }
            int leftOffset = parent.getLeft();
            int topOffset = parent.getTop();

            Log.i(CheckClient.getRRTT(), "clk target pwidth=" + parent.getWidth() + " pheight=" + parent.getHeight()
                    + " pleft=" + leftOffset + " ptop=" + topOffset);
            final int l = (int) ((trackingRect.centerX() - trackingRect.width() / 2) * parent.getWidth() / width) + leftOffset;
            final int t = (int) ((trackingRect.centerY() - trackingRect.height() / 2) * parent.getHeight() / height) + topOffset;
            final int r = (int) ((trackingRect.centerX() + trackingRect.width() / 2) * parent.getWidth() / width) + leftOffset;
            final int b = (int) ((trackingRect.centerY() + trackingRect.height() / 2) * parent.getHeight() / height) + topOffset;
            int centerTargetX = (l + r) / 2;
            int centerTargetY = (t + b) / 2;
            Log.i(CheckClient.getRRTT(), "clk cl=" + l + " cr=" + r
                    + " ct=" + t + " cb=" + b);
            simulateClick(centerTargetX, centerTargetY);
            if (sleep) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Log.d(TAG, "被中断33");
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void findTargetRect(boolean isInMission, int[] targetRect,
                                List<Result> resultsOfRectify, int currentTarget) {
        if (resultsOfRectify != null && resultsOfRectify.size() > 0) {
            rectifyStringBuilder.append("\n");
            for (int i = 0; i < resultsOfRectify.size(); i++) {
                rectifyStringBuilder.append(i).append(":")
                        .append(resultsOfRectify.get(i).toString()).append("\n");
            }
            Log.i(CheckClient.getRRTT(), " AE_XXX result:" + rectifyStringBuilder.toString()
                    + "；当前拍照目标 " + currentTarget + ",即" + CheckClient.foi(currentTarget));
            List<Result> resultList = new ArrayList<>();
            for (Result result : resultsOfRectify) {
                if (result.label == currentTarget || (result.label == 4 && currentTarget == 3)/*|| (result.label == 25 && !isInMission)*/) {
                    resultList.add(result);
                }
            }
            // 选择离中心点最近的那一个
            if (!resultList.isEmpty()) {
                //多个横担靠一起很难区分，目前选择放弃纠偏
                if (currentTarget == 1 && resultList.size() > 1) {
                    Log.i(CheckClient.getRRTT(), "AE_XXX 识别量过多，放弃纠偏，当前目标"
                            + currentTarget + ",即" + CheckClient.foi(currentTarget));
                } else {
                    Result mostCloseResult = AiProvider.getThatMoreLikeTheRightResult(resultList);
                    targetRect[0] = mostCloseResult.x1;
                    targetRect[1] = mostCloseResult.y1;
                    targetRect[2] = mostCloseResult.x2;
                    targetRect[3] = mostCloseResult.y2;
                    Log.i("AE_XXX", "AE_XXX 拍照目标所在位置 left=" + targetRect[0] + ",top=" + targetRect[1]
                            + ",right=" + targetRect[2] + ",bottom=" + targetRect[3]);
                }
            } else {
                Log.i(CheckClient.getRRTT(), "AE_XXX 未识别到当前拍照目标"
                        + currentTarget + ",即" + CheckClient.foi(currentTarget));
            }
        } else {
            Log.i(CheckClient.getRRTT(), "AE_XXX 未识别到当前拍照目标"
                    + currentTarget + ",即" + CheckClient.foi(currentTarget));
        }
    }

    public void clearTrackingView() {
        Log.i(TAG, "jjkk 画框清理");
        updateMultiTrackingView(null, null, width, height);
        primaryFpvWidget.updateArrows(null);
    }

    private void updateMultiTrackingView(List<Result> resultList, int[] targetLabel,
                                         int width, int height) {
        if (hideTimeAndRelations) {
            return;
        }
        runOnUiThread(() -> {
            Log.i(TAG, "jjkk 画框开始");
            boolean isChanged = false;
            if (!multiTrackingViewList.isEmpty()) {
                for (MultiTrackingView multiTrackingView : multiTrackingViewList) {
                    fpvWidget_container.removeView(multiTrackingView);
                }
                multiTrackingViewList.clear();
                isChanged = true;
            }

//                if (isRectifying.get()) {
            if (resultList != null && !resultList.isEmpty()) {
                try {
                    List<RectF> arrows = null;
                    for (Result result : resultList) {
                        if (result.iskeyPoint && result.slopArrow.isValid()) {
                            if (arrows == null) {
                                arrows = new ArrayList<>();
                            }
                            arrows.add(new RectF(result.slopArrow.startX,
                                    result.slopArrow.startY,
                                    result.slopArrow.endX, result.slopArrow.endY));
                            Log.i(TAG, "箭头 " + result);
                        }
                    }
                    primaryFpvWidget.updateArrows(arrows);
                    for (int i = 0; i < resultList.size(); i++) {
                        Result result1 = resultList.get(i);
                        if (result1 == null || !ResultConvertUtil.shouldDraw(result1)) {
                            continue;
                        }
                        MultiTrackingView trackingView = new MultiTrackingView(MainActivity.this);
                        trackingView.setId(View.generateViewId());
                        multiTrackingViewList.add(trackingView);
                        ConstraintLayout.LayoutParams layoutParams = new ConstraintLayout.LayoutParams(
                                ConstraintLayout.LayoutParams.WRAP_CONTENT, ConstraintLayout.LayoutParams.WRAP_CONTENT);
                        fpvWidget_container.addView(trackingView, layoutParams);
                        boolean isTarget = false;
                        if (targetLabel != null) {
                            for (int k : targetLabel) {
                                //devicePartName为地线时，默认将devicePartName转化为3，但是算法识别输出分为3和4，所以需要特殊处理
                                if (result1.label == k || (result1.label == 4 && k == 3)) {
                                    isTarget = true;
                                    break;
                                }
                            }
                        }
                        postMultiResultRect(primaryFpvWidget, trackingView, result1, isTarget, false, width, height, layoutParams);
                    }
                    isChanged = true;
                } catch (Exception e) {
                    e.printStackTrace();
                }
//            } else {
//                primaryFpvWidget.updateArrows(null);
            }
//                }
            if (isChanged) {
                fpvWidget_container.requestLayout();
            }
            Log.i(TAG, "jjkk 画框结束");
        });
    }

    public void updateTargetTowerMultiTrackingView(Result result, int width, int height) {
        if (hideTimeAndRelations) {
            return;
        }
        runOnUiThread(() -> {
            Log.i(TAG, "jjkk 画框开始");

            try {
                MultiTrackingView trackingView = new MultiTrackingView(MainActivity.this);
                trackingView.setId(View.generateViewId());
                multiTrackingViewList.add(trackingView);
                ConstraintLayout.LayoutParams layoutParams = new ConstraintLayout.LayoutParams(
                        ConstraintLayout.LayoutParams.WRAP_CONTENT, ConstraintLayout.LayoutParams.WRAP_CONTENT);
                fpvWidget_container.addView(trackingView, layoutParams);
                postMultiResultRect(primaryFpvWidget, trackingView, result, false, true, width, height, layoutParams);
            } catch (Exception e) {
                e.printStackTrace();
            }
            fpvWidget_container.requestLayout();
            Log.i(TAG, "jjkk 画框结束");
        });
    }

    /**
     * @param iv
     * @param result
     * @param isTargetLabel
     * @param t_width
     * @param t_height
     * @param layoutParams
     */
    private void postMultiResultRect(final View parent, final MultiTrackingView iv,
                                     final Result result, boolean isTargetLabel, boolean isTargetTower,
                                     int t_width, int t_height, ConstraintLayout.LayoutParams layoutParams) {
        int leftOffset = parent.getLeft();
        int topOffset = parent.getTop();

        Log.i(CheckClient.getRRTT(), "pwidth=" + parent.getWidth() + " pheight=" + parent.getHeight() +
                " pleft=" + leftOffset + " ptop=" + topOffset);
//横向left坐标
        final int l = (int) ((result.getCenterX() - result.getWidth() / 2) * parent.getWidth() / t_width) + leftOffset;
//纵向top坐标
        final int t = (int) ((result.getCenterY() - result.getHeight() / 2) * parent.getHeight() / t_height) + topOffset;
//横向right坐标
        final int r = (int) ((result.getCenterX() + result.getWidth() / 2) * parent.getWidth() / t_width) + leftOffset;
//纵向bottom坐标
        final int b = (int) ((result.getCenterY() + result.getHeight() / 2) * parent.getHeight() / t_height) + topOffset;
        iv.setX(l);
        iv.setY(t);
        layoutParams.width = r - l;
        layoutParams.height = b - t;
        Log.i(CheckClient.getRRTT(), "pwidth=" + parent.getWidth()
                + "pheight=" + parent.getHeight() + " Rect" + result.toShortString()
                + " pos [" + l + "," + t + "]" + ",w=" + (r - l) + ",h" + (b - t));
        iv.setParam(result, isTargetLabel, isTargetTower);
        if (result.label == 11 || result.label == 48) {
            iv.setRotation(result.slopeDegree.floatValue());
        }
    }

    /**
     * Post Result RectF
     *
     * @param rectF
     */
    private void postTargetRect(View parent, final RectF rectF, int t_width, int t_height, PARData
            parData, int targetLabel) {
        int leftOffset = parent.getLeft();
        int topOffset = parent.getTop();

        Log.i(CheckClient.getRRTT(), "target pwidth=" + parent.getWidth() + " pheight=" + parent.getHeight()
                + " pleft=" + leftOffset + " ptop=" + topOffset);
        final int l = (int) ((rectF.centerX() - rectF.width() / 2) * parent.getWidth() / t_width) + leftOffset;
        final int t = (int) ((rectF.centerY() - rectF.height() / 2) * parent.getHeight() / t_height) + topOffset;
        final int r = (int) ((rectF.centerX() + rectF.width() / 2) * parent.getWidth() / t_width) + leftOffset;
        final int b = (int) ((rectF.centerY() + rectF.height() / 2) * parent.getHeight() / t_height) + topOffset;

        int centerTargetX = (l + r) / 2;
        int centerTargetY = (t + b) / 2;
        targetX = centerTargetX;
        targetY = centerTargetY;
        int centerScreenX = parent.getWidth() / 2 + leftOffset;
        int centerScreenY = parent.getHeight() / 2 + topOffset;
        int targetOffsetX = centerScreenX - centerTargetX;
        int targetOffsetY = centerScreenY - centerTargetY;

        double widthScale = (r - l) * 1.0 / parent.getWidth();
        double heightScale = (b - t) * 1.0 / parent.getHeight();
        double maxScale = Math.max(widthScale, heightScale);
        Log.i(CheckClient.getRRTT(), "当前拍照目标是" + CheckClient.foi(targetLabel)
                + ",焦距倍数" + AiriaCamera.Companion.getZoomRatio()
                + ",横向占比" + widthScale + "，竖向占比" + heightScale);

        boolean needFixZoom = !isPd &&
                AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA;
        int focalLength = needFixZoom ? AiriaCamera.Companion.getFocalLength() : 24;
        int sleepTime = 0;
        boolean isFirstRotate = false;
        double k = 0.72;
        //滤掉占比缩小的情况
        if (needFixZoom && maxScale >= currentPointLastMaxScale) {
            currentPointLastMaxScale = maxScale;
            if (AiriaAircraft.isMavic3_Enterprice()) {
                k = 0.45;
            }
            if (WayPointKit.Companion.isInMission()) {
                if (targetLabel == 0 && defect_enable) {
                    if (AiriaCamera.Companion.getZoomRatio() >= 10) {
                        sleepTime = 1000;
                    } else {
                        isFirstRotate = true;
                        AiriaCamera.Companion.zoomInSync(8);
                    }
                    overPitch.set(true);
                    overYaw.set(true);
                } else {
                    //最多允许2次放大
                    if (currentPointZoomInCount < allowZoomTimes) {
                        currentPointZoomInCount++;
                        sleepTime = 200;
                        if (maxScale < 0.1) {
                            AiriaCamera.Companion.zoomInSync(7 * k);
                        } else if (maxScale < 0.3) {
                            AiriaCamera.Companion.zoomInSync(5 * k);
                        } else if (maxScale < 0.4) {
                            AiriaCamera.Companion.zoomInSync(3 * k);
                        } else if (maxScale < 0.50) {
                            if (targetLabel == 2) {
                                if (maxScale < 0.42) {
                                    AiriaCamera.Companion.zoomInSync(2 * k);
                                } else {
                                    AiriaCamera.Companion.zoomInSync(1 * k);
                                }
                            } else {
                                if (maxScale < 0.45) {
                                    AiriaCamera.Companion.zoomInSync(2 * k);
                                } else {
                                    AiriaCamera.Companion.zoomInSync(1 * k);
                                }
                            }
                        } else {
                            currentPointZoomInCount--;
                            sleepTime = 0;
                        }
                    }
                }
            }
        }

        doli(parent, t_width, t_height, parData, true);
        Float targetPitchF = null, angleToCenterY = null;
        Float targetYawF = null, angleToCenterX = null;
        float centerOffsetY = height / 2f - rectF.centerY();
        float angleDist = rectF.centerX() - width / 2f;
        if (Math.abs(centerOffsetY) > 15) {
            angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
        }
        if (Math.abs(angleDist) > 15) {
            angleToCenterX = (float) (angleDist / width * yawAngleW);
        }
        float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
        boolean isZoom = AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA;
        if (angleToCenterY != null) {
            //如果到达限位接口报错，不调整【发送失败,SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE】
            //yaw改为机头转动
            targetPitchF = angleToCenterY * (isZoom ? focalLengthKp : 1);
        }
        if (angleToCenterX != null) {
            targetYawF = angleToCenterX * (isZoom ? focalLengthKp : 1);
        }
        Log.i(CheckClient.getRRTT(), "toX=" + targetOffsetX + " toY=" + targetOffsetY +
                " tp=" + (targetPitchF == null ? "NO" : targetPitchF) +
                " ty=" + (targetYawF == null ? "NO" : targetYawF));
        if (sleepTime > 0) {
            try {
                Thread.sleep(sleepTime);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        if ((targetPitchF != null && (isFirstRotate || Math.abs(targetPitchF) > 0.5 || (targetLabel != 0 && Math.abs(targetPitchF) > 0.3))) || (targetYawF != null && (isFirstRotate || Math.abs(targetYawF) > 0.5 || (targetLabel != 0 && Math.abs(targetYawF) > 0.3)))) {
            AiriaCamera.Companion.rotateGimbal(targetPitchF, targetYawF, true);
            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        } else {
            overPitch.set(true);
            overYaw.set(true);
            Log.i(CheckClient.getRRTT(), "纠偏执行完毕");
            Log.i(CheckClient.getRRTT(), CheckClient.getInstance().getRRDD() + "结束");
        }
        Log.i(CheckClient.getRRTT(), "pr执行完毕");
    }

    private void captureAction(boolean center) {
        Log.i(TAG, "AE_XXX 开始拍测光前照片");
        if (!AiriaCamera.Companion.setMeterCenter()) {
            isRectifyEnding.set(false);
            return;
        }
        String setShootPhotoModeError = AiriaCamera.Companion.setShootModeSync();
        String setShootPhotoError = AiriaCamera.Companion.shootPhotoSync();
        try {
            Thread.sleep(1500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            isRectifyEnding.set(false);
            return;
        }
        if (ai_ae_enable) {
            try {
//                if (AiriaRectifyUtil.INSTANCE.isUseNpu()) {
//                    useXY = refreshTargetXYSync();
//                }
//                if (center && !facingSun) {
//                    if (useXY) {
//                        simulateClick(targetX, targetY);
//                    } else {
                Log.i(TAG, "AE_XXX 开始测光");
                Point targetPoint = PARData.calculateSpotTarget("研究AE_XXX ", primaryFpvWidget.getBitmap(width, height), 12, 8);
                ToastUtils.setResultToToast("点击区域" + targetPoint.toString());
                testSpotTarget(primaryFpvWidget, width, height, 12, 8, targetPoint);
//                setSimulateClickCenter(fpv_overlay, 0.6f);

//                    }
//                } else {
//                    setSimulateClickCenter(fpv_overlay, kpPitch);
//                }
                AiriaCamera.Companion.resetZoom(wayPointKit.getCurrentFocalLength());
//                if (AiriaDroneStatus.getDroneStatus().focusMode == SettingsDefinitions.FocusMode.MANUAL) {
//                    Thread.sleep(1500);
//                } else {
                Thread.sleep(3000);
//                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                isRectifyEnding.set(false);
                return;
            }
        } else {
            AiriaCamera.Companion.resetZoom(wayPointKit.getCurrentFocalLength());
        }
        Log.i(TAG, "AE_XXX 开始拍测光后照片");
        String setShootPhotoError1 = AiriaCamera.Companion.shootPhotoSync();
        int count = 100;
        do {
            try {
                Thread.sleep(20);
                if (AiriaDroneStatus.getDroneStatus().isShootingSinglePhoto) {
                    try {
                        Thread.sleep(400);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                    break;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                isRectifyEnding.set(false);
                return;
            }
        } while (count-- > 0);
        AiriaCamera.Companion.resetZoom(2);

        isRectifyEnding.set(false);
    }

    private void stopRectify() {
        Log.i(TAG, "stopRectify");
        if (isRectifying.compareAndSet(true, false)) {
//            AiriaThreadPoolManager.shutdownThreadPoolNow(executorServiceForRectify);
            forceStop.set(true);
            clearTrackingView();
        }
    }


    private boolean isStream = false;

    private NetWorkSpeedUtils netWorkSpeedUtil = null;
    private final LiveStreamSettingNewDialog.OnLiveChangeListener mOnLiveChangeListener = new LiveStreamSettingNewDialog.OnLiveChangeListener() {
        @Override
        public void onStatusChanged(int i) {
            if (i == 0) {
                isStream = true;
                if (netWorkSpeedUtil != null) {
                    netWorkSpeedUtil.release();
                }
                netWorkSpeedUtil = new NetWorkSpeedUtils(MainActivity.this, mHandler);
                netWorkSpeedUtil.startShowNetSpeed();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tv_live_stream.setSelected(true);
                        tv_rtmp_status.setVisibility(View.VISIBLE);
                    }
                });
            } else if (i == 2) {
                isStream = false;
                if (netWorkSpeedUtil != null) {
                    netWorkSpeedUtil.release();
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tv_live_stream.setSelected(false);
                        tv_rtmp_status.setVisibility(View.GONE);
                    }
                });
            }
            Log.i(TAG, "liveStreamManager live status code=" + i);
        }
    };

    private final StreamUtils.OnLiveChangeListener streamLiveChangeListener = new StreamUtils.OnLiveChangeListener() {
        @Override
        public void onStatusChanged(int i) {
            if (!ScreenStreamUtils.getInstance().getIsStream()) {
                if (i == 0) {
                    isStream = true;
                    if (netWorkSpeedUtil != null) {
                        netWorkSpeedUtil.release();
                    }
                    netWorkSpeedUtil = new NetWorkSpeedUtils(MainActivity.this, mHandler);
                    netWorkSpeedUtil.startShowNetSpeed();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tv_live_stream.setSelected(true);
                            tv_rtmp_status.setVisibility(View.VISIBLE);
                        }
                    });
                } else if (i == 2) {
                    isStream = false;
                    if (netWorkSpeedUtil != null) {
                        netWorkSpeedUtil.release();
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tv_live_stream.setSelected(false);
                            tv_rtmp_status.setVisibility(View.GONE);
                        }
                    });
                }
            }

            Log.i(TAG, "streamLiveChangeListener live status code=" + i);
        }
    };

    private final ScreenStreamUtils.OnLiveChangeListener screenStreamLiveChangeListener = new ScreenStreamUtils.OnLiveChangeListener() {
        @Override
        public void onStatusChanged(int i) {
            if (!StreamUtils.getInstance().getIsStream()) {
                if (i == 0) {
                    if (netWorkSpeedUtil != null) {
                        netWorkSpeedUtil.release();
                    }
                    netWorkSpeedUtil = new NetWorkSpeedUtils(MainActivity.this, mHandler);
                    netWorkSpeedUtil.startShowNetSpeed();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tv_live_stream.setSelected(true);
                            tv_rtmp_status.setVisibility(View.VISIBLE);
                        }
                    });
                } else if (i == 2) {
                    if (netWorkSpeedUtil != null) {
                        netWorkSpeedUtil.release();
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tv_live_stream.setSelected(false);
                            tv_rtmp_status.setVisibility(View.GONE);
                        }
                    });
                }
            }
            Log.i(TAG, "screenStreamLiveChangeListener live status code=" + i);
        }
    };

    private Handler mHandler = new Handler() {

        @Override
        public void handleMessage(Message msg) {
            switch (msg.what) {
                case 100:
                    tv_rtmp_status.setText("当前网速： " + msg.obj.toString());
                    break;
            }
            super.handleMessage(msg);
        }
    };

    public void recordAllPeiWangTask() {
        if (currentLineTowerTaskData == null) {
            Log.i(TAG_AI, "recordPeiWangTask currentLineTowerTaskData null return");
            return;
        }
        Log.i(TAG_AI, "recordPeiWangTask");
        tmpTaskFinishRecord.setTaskId(currentLineTowerTaskData.getTask_id());
        tmpTaskFinishRecord.setTaskNO(currentLineTowerTaskData.getTask_no());
        currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().removeIf(new Predicate<TaskDataBean>() {
            @Override
            public boolean test(TaskDataBean taskDataBean) {
                return !taskDataBean.isShot();
            }
        });
        currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().forEach(new Consumer<TaskDataBean>() {
            @Override
            public void accept(TaskDataBean taskDataBean) {
                taskDataBean.setTaskNO(currentLineTowerTaskData.getTask_no());
                taskDataBean.setTaskId(currentLineTowerTaskData.getTask_id());
                if (taskDataBean.getFolderPath() != null && !taskDataBean.getFolderPath().contains("mediaFolder")) {
                    taskDataBean.setFolderPath(
                            App.getInstance().getMediaFolderPath()
                                    + currentLineTowerTaskData.getTaskName() + "(" + currentShootSnapFolder + ")" +
                                    taskDataBean.getFolderPath());
                }
                taskDataBean.setMediaBucket(currentLineTowerTaskData.getTask_media_bucket());
            }
        });
        if (currentPreviewImageTimeAndIndexData != null) {
            List<PreviewImageTimeAndIndexData> previewFolderList = tmpTaskFinishRecord.returnPreviewFolderList();
            previewFolderList.add(currentPreviewImageTimeAndIndexData);
            FileUtil.printLongText(TAG_AI, "recordPeiWangTask currentPreviewImageTimeAndIndexData:" + GsonUtil.getJsonString(currentPreviewImageTimeAndIndexData));
            tmpTaskFinishRecord.setPreviewFolders(GsonUtil.getJsonString(previewFolderList));
            FileUtil.printLongText(TAG_AI, "recordPeiWangTask previewFolderList:" + GsonUtil.getJsonString(previewFolderList));
        }
        List<TaskDataBean> taskDataBeans = tmpTaskFinishRecord.returnTaskDataBeanList();
        taskDataBeans.addAll(currentLineTowerTaskData.getPeiwangShotTaskDataBeanList());
        tmpTaskFinishRecord.updateTotalTaskDataList(taskDataBeans);
        FileUtil.printLongText(TAG_AI, "recordPeiWangTask totalTaskDataList:" + tmpTaskFinishRecord.getTotalTaskDataList());
        DbRecordUtil.insertOrReplaceTaskFinishRecord(tmpTaskFinishRecord);
    }


    //避免数据丢失， 每拍一张，保存一次taskDataBean
    public void recordSinglePeiWangTask(TaskDataBean currentTaskDataBean) {
        if (currentLineTowerTaskData == null) {
            Log.i(TAG_AI, "recordSinglePeiWangTask currentLineTowerTaskData null return");
            return;
        }
        if (currentTaskDataBean == null || !currentTaskDataBean.isShot()) {
            Log.i(TAG_AI, "recordSinglePeiWangTask taskDataBean数据不对");
            return;
        }
        Log.i(TAG_AI, "recordSinglePeiWangTask :" + GsonUtil.getJsonString(currentTaskDataBean));
        tmpTaskFinishRecord.setTaskId(currentLineTowerTaskData.getTask_id());
        tmpTaskFinishRecord.setTaskNO(currentLineTowerTaskData.getTask_no());
        currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().removeIf(new Predicate<TaskDataBean>() {
            @Override
            public boolean test(TaskDataBean taskDataBean) {
                return !taskDataBean.isShot();
            }
        });
        currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().forEach(new Consumer<TaskDataBean>() {
            @Override
            public void accept(TaskDataBean taskDataBean) {
                taskDataBean.setTaskNO(currentLineTowerTaskData.getTask_no());
                taskDataBean.setTaskId(currentLineTowerTaskData.getTask_id());
                if (taskDataBean.getFolderPath() != null && !taskDataBean.getFolderPath().contains("mediaFolder")) {
                    taskDataBean.setFolderPath(
                            App.getInstance().getMediaFolderPath()
                                    + currentLineTowerTaskData.getTaskName() + "(" + currentShootSnapFolder + ")" +
                                    taskDataBean.getFolderPath());
                }
                taskDataBean.setMediaBucket(currentLineTowerTaskData.getTask_media_bucket());
            }
        });
        if (currentPreviewImageTimeAndIndexData != null) {
            List<PreviewImageTimeAndIndexData> previewFolderList = tmpTaskFinishRecord.returnPreviewFolderList();
            previewFolderList.add(currentPreviewImageTimeAndIndexData);
            FileUtil.printLongText(TAG_AI, "recordSinglePeiWangTask currentPreviewImageTimeAndIndexData:" + currentPreviewImageTimeAndIndexData.getFolder() + "lastPhotoIndex:" + currentPreviewImageTimeAndIndexData.getLastPhotoIndex());
            tmpTaskFinishRecord.setPreviewFolders(GsonUtil.getJsonString(previewFolderList));
//        FileUtil.printLongText(TAG_AI, "recordPeiWangTask previewFolderList:" + GsonUtil.getJsonString(previewFolderList));
        }
        List<TaskDataBean> taskDataBeans = tmpTaskFinishRecord.returnTaskDataBeanList();
//        taskDataBeans.addAll(currentLineTowerTaskData.getPeiwangShotTaskDataBeanList());
        taskDataBeans.add(currentTaskDataBean);
        tmpTaskFinishRecord.updateTotalTaskDataList(taskDataBeans);
//        FileUtil.printLongText(TAG_AI, "recordPeiWangTask totalTaskDataList:" + tmpTaskFinishRecord.getTotalTaskDataList());
        DbRecordUtil.insertOrReplaceTaskFinishRecord(tmpTaskFinishRecord);
    }


    @SuppressLint("SetTextI18n")
    @Override
    public void onClick(View v) {
        switch (v.getId()) {
            case R.id.ly_back:
                if (WayPointKit.Companion.isInMission()) {
                    if (alert != null && alert.isShowing()) {
                        alert.dismiss();
                    }
                    alert = new AlertDialog.Builder(MainActivity.this)
                            .setTitle("正在执行任务中，退出页面将停止任务")
                            .setPositiveButton("确认", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    wayPointKit.stopMission(currentMissionId);
                                    MainActivity.super.onBackPressed();
                                }
                            })
                            .setNegativeButton("取消", null)
                            .setCancelable(true)
                            .show();
                } else if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_FINISH.state || maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state || (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state && !tv_work_state.getText().toString().contains("继续采塔") && !tv_work_state.getText().toString().contains("继续巡检"))) {
                    if (unFinishTaskBackDialog == null) {
                        unFinishTaskBackDialog = new CustomOperationDarkDialog(this, (int) getResources().getDimension(R.dimen.dp_400), (int) getResources().getDimension(R.dimen.uxsdk_150_dp), "返回任务列表", null, "任务未结束，是否确认继续退出", "确认", "取消", "", new CustomOperationDarkDialog.onDialogButtonClickCallback() {
                            @Override
                            public void onPositiveClick() {
                                if (ai_navgoing) {
                                    AiProvider.getINSTANCE().stopAiNavPatrol(null);
                                }
                                finish();
                            }

                            @Override
                            public void onNeutralClick() {

                            }

                            @Override
                            public void onNegativeClick() {

                            }
                        });
                    }
                    unFinishTaskBackDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                        @Override
                        public void onDismiss(DialogInterface dialog) {
                            refreshBtnVisible(false);
                        }
                    });
                    if (unFinishTaskBackDialog.isShowing()) {
                        unFinishTaskBackDialog.dismiss();
                    }
                    unFinishTaskBackDialog.show();
                    refreshBtnVisible(true);
                } else {
                    finish();
                }
                break;
            case R.id.ly_info:
                ViewGroup.LayoutParams lyInfoLayoutParams = ly_info.getLayoutParams();
                boolean expandNow = tv_info_expand.getScaleY() == -1;
                if (expandNow) {
                    lyInfoLayoutParams.height = (int) getResources().getDimension(R.dimen.uxsdk_128_dp);
                    tv_info_expand.setScaleY(1);
                } else {
                    lyInfoLayoutParams.height = (int) getResources().getDimension(R.dimen.uxsdk_298_dp);
                    tv_info_expand.setScaleY(-1);
                }
            case R.id.tv_thermal_zoom_together:
                AiriaCamera.themalZoomTogether(tv_thermal_zoom_together);
                break;
            case R.id.tv_live_stream:
                if (mLiveStreamSettingNewDialog == null) {
                    mLiveStreamSettingNewDialog = new LiveStreamSettingNewDialog(this, primaryFpvWidget, mOnLiveChangeListener, new onDialogButtonClickCallback() {
                        @Override
                        public void onPositiveClick() {
                            if (!isInitMediaProjection) {
                                isInitMediaProjection = true;
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        Intent captureIntent = mediaProjectionManager.createScreenCaptureIntent();
                                        startActivityForResult(captureIntent, REQUEST_CODE_MEDIA_PROJECTION);
                                    }
                                });
                            } else {
                                if (ScreenStreamUtils.getInstance().initStream()) {
                                    AiriaThreadPoolManager.execute(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (ScreenEncodeManager.getInstance().connectRtmp() >= 0) {
                                                ScreenStreamUtils.getInstance().getBitmapAndSend();
                                                mOnLiveChangeListener.onStatusChanged(0);
                                            } else {
                                                Log.i(TAG, "推流失败");
                                                ToastUtils.setResultToToast("连接失败，无法推流");
                                                ScreenEncodeManager.getInstance().disconnectRtmp();
                                            }
                                        }
                                    });
                                }
                            }
                        }

                        @Override
                        public void onNegativeClick() {

                        }
                    });
                    mLiveStreamSettingNewDialog.show();
                } else {
                    if (isStream) {
                        mLiveStreamSettingNewDialog.release();
                    } else {
                        mLiveStreamSettingNewDialog.show();
                    }
                }
                break;
            case R.id.tv_load_waypoints:
                if (!tv_load_waypoints.isSelected() && maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state) {
                    tv_load_waypoints.setSelected(true);
                    App.getInstance().initLocalFlightData();
                    updateLocalPointFile();
                    maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_IDLE.state;
                    refreshMaicroWorkStateBtn();
                    break;
                }
                if (tv_load_waypoints.isSelected() && (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_IDLE.state || maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_MAP.state)) {
                    tv_load_waypoints.setSelected(false);
                    maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state;
                    refreshMaicroWorkStateBtn();
                    break;
                }
                break;
            case R.id.ly_work_state:
                clickWork();
                break;
            case R.id.tv_simulate:
                clickSimulateButton();
                break;
            case R.id.tv_target_recognition:
                clickRecognition();
                break;
            case R.id.tv_record_frame:
                clickRecordFrame();
                /*//测试切换相机镜头：广角，变焦，红外
                AiriaCamera.Companion.switchToNextCameraVideoStreamSource();
                //测试辅助的交互效果和回调
                testManualHelp();*/
                break;
            case R.id.iv_photo_preview:
                if (WayPointKit.Companion.isInMission()) {
                    ToastUtils.setResultToToast("任务中，暂时无法浏览照片");
                    return;
                }
                if (isPd) {
                    startActivity(new Intent(MainActivity.this, TaskPhotoManageActivity.class));
                } else if (App.getInstance().getLoginUserDetailData().getSceneId() == SceneMode.SCENE_MODE_JJ.sceneId) {
                    startActivity(new Intent(MainActivity.this, GridLineTaskPhotoManageActivity.class));
                }
                break;
            case R.id.tv_record_point:
                if (!tv_record_point.isSelected() && maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state) {
                    tv_record_point.setSelected(true);
                    maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_IDLE.state;
                    refreshMaicroWorkStateBtn();
                    break;
                }
                if (tv_record_point.isSelected() && (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_IDLE.state || maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state)) {
                    tv_record_point.setSelected(false);
                    if (ai_navgoing) {
                        maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state;
                    } else {
                        maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state;
                    }
                    refreshMaicroWorkStateBtn();
                    break;
                }
                if (!tv_record_point.isSelected() && ai_navgoing) {
                    tv_record_point.setSelected(true);
                    maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_IDLE.state;
                    refreshMaicroWorkStateBtn();
                }
                break;
            case R.id.tv_record_point_cloud:
                if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state) {
                    showSlamDialog(false, false, true);
                }
                break;
            case R.id.tv_record_bag:
                if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state) {
                    showSlamDialog(true, true, false);
                }
                break;
            case R.id.tv_ai_nav_go:
                if (!tv_ai_nav_go.isSelected() && maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state) {
                    tv_ai_nav_go.setSelected(true);
                    maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_IDLE.state;
                    refreshMaicroWorkStateBtn();
                    break;
                }
                if (tv_ai_nav_go.isSelected() && (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_IDLE.state || maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state)) {
                    tv_ai_nav_go.setSelected(false);
                    maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state;
                    refreshMaicroWorkStateBtn();
                    break;
                }
                break;
            case R.id.btn_settings:
            case R.id.btn_setting_close:
                if (!mIsSettingsPanelOpen && "各种参数设置".equals(mSettingsName.getText().toString().trim())) {
                    mSettingsName.setText("飞控参数设置");
                    setSettingsBtnFilter(mBtnFlightMode);
                    showSettingFragment(mFlightSettingsFragment);
                }
                Log.i(TAG, " SettingsPanel 1 " + mIsSettingsPanelOpen);
                moveSettingsPanel();
                break;
            case R.id.btn_flight_mode:
                if (mIsSettingsPanelOpen) {
                    Log.i(TAG, " SettingsPanel 11 " + mIsSettingsPanelOpen +
                            " mSettingsName :" + mSettingsName.getVisibility() + "," + mSettingsName.getX() + "," + mSettingsName.getY());
                    mSettingsName.setText("飞控参数设置");
                    setSettingsBtnFilter(mBtnFlightMode);
                    showSettingFragment(mFlightSettingsFragment);
                    // TODO: 2023/3/23 调测辅助代码，设置背景颜色
//                    findViewById(R.id.settingsContainer).setBackgroundColor(Color.RED);
                }
                break;
            case R.id.btn_vision:
                if (mIsSettingsPanelOpen) {
                    Log.i(TAG, " SettingsPanel 12 " + mIsSettingsPanelOpen +
                            " mSettingsName :" + mSettingsName.getVisibility() + "," + mSettingsName.getX() + "," + mSettingsName.getY());
                    mSettingsName.setText("感知避障设置");
                    setSettingsBtnFilter(mBtnVision);
                    showSettingFragment(mVisionSettingsFragment);
                    // TODO: 2023/3/23 调测辅助代码，设置背景颜色
//                    findViewById(R.id.settingsContainer).setBackgroundColor(Color.GREEN);
                }
                break;
            case R.id.btn_remote:
                if (mIsSettingsPanelOpen) {
                    Log.i(TAG, " SettingsPanel 13 " + mIsSettingsPanelOpen +
                            " mSettingsName :" + mSettingsName.getVisibility() + "," + mSettingsName.getX() + "," + mSettingsName.getY());
                    mSettingsName.setText("遥控器设置");
                    setSettingsBtnFilter(mBtnRemote);
                    showSettingFragment(mRemoteSettingsFragment);

                }
                break;
            case R.id.btn_hd:
                if (mIsSettingsPanelOpen) {
                    mSettingsName.setText("图传设置");
                    setSettingsBtnFilter(mBtnHD);
                    showSettingFragment(mHDSettingsFragment);
                }
                break;
            case R.id.btn_battery:
                if (mIsSettingsPanelOpen) {
                    mSettingsName.setText("智能电池设置");
                    setSettingsBtnFilter(mBtnSmartBattery);
                    showSettingFragment(mBatterySettingsFragment);

                }
                break;
            case R.id.btn_gimbal:
                if (mIsSettingsPanelOpen) {
                    mSettingsName.setText("云台设置");
                    setSettingsBtnFilter(mBtnGimbal);
                    showSettingFragment(mGimbalSettingsFragment);

                }
                break;
            case R.id.btn_rtk:
                // TODO: 2022/6/8 待完善
                if (mIsSettingsPanelOpen) {
                    mSettingsName.setText("RTK设置");
                    setSettingsBtnFilter(mBtnRTK);
                    /* String cameraType = AiriaDroneStatus.getDroneStatus().cameraType;
                    boolean uavSupport = (CameraType.M3E.name().equals(cameraType) || CameraType.M3T.name().equals(cameraType));
                    if (uavSupport && SharedPreferencesUtil.getPayloadProtocalMop()) {
                        showSettingFragment(mRtkMaicroFragment);
                        mRTKSettingsFragment.onStop();
                    }else {
                        showSettingFragment(mRTKSettingsFragment);
                    } */
                    showSettingFragment(mRTKSettingsFragment);
                }
                break;
            case R.id.btn_general_settings:
                if (mIsSettingsPanelOpen) {
                    mSettingsName.setText("通用设置");
                    setSettingsBtnFilter(mBtnGeneralSettings);
                    showSettingFragment(mGeneralSettingsFragment);
                }
                break;
            case R.id.widget_flight:
                Log.i(TAG, " SettingsPanel 2 " + mIsSettingsPanelOpen);
                if (!mIsSettingsPanelOpen) {
                    moveSettingsPanel();
                    mSettingsName.setText("飞控参数设置");
                    setSettingsBtnFilter(mBtnFlightMode);
                    showSettingFragment(mFlightSettingsFragment);
                }
                break;
            case R.id.widget_remote:
                Log.i(TAG, " SettingsPanel 3 " + mIsSettingsPanelOpen);
                if (!mIsSettingsPanelOpen) {
                    moveSettingsPanel();
                    mSettingsName.setText("遥控器设置");
                    setSettingsBtnFilter(mBtnRemote);
                    showSettingFragment(mRemoteSettingsFragment);
                }
                break;
            case R.id.widget_video:
                Log.i(TAG, " SettingsPanel 4 " + mIsSettingsPanelOpen);
                if (!mIsSettingsPanelOpen) {
                    moveSettingsPanel();
                    mSettingsName.setText("图传设置");
                    setSettingsBtnFilter(mBtnHD);
                    showSettingFragment(mHDSettingsFragment);
                }
                break;
            case R.id.widget_battery:
                Log.i(TAG, " SettingsPanel 5 " + mIsSettingsPanelOpen);
                if (!mIsSettingsPanelOpen) {
                    moveSettingsPanel();
                    mSettingsName.setText("智能电池设置");
                    setSettingsBtnFilter(mBtnSmartBattery);
                    showSettingFragment(mBatterySettingsFragment);
                }
                break;
            case R.id.btnBack:
                // TODO: 2022/6/8 待完善
                onSettingsBack();
                break;

        }
    }

    private List<Fragment> mSettingFragmentList;

    public void showSettingFragment(Fragment currentFragment) {
        FragmentTransaction ft = getSupportFragmentManager().beginTransaction();
        if (mSettingFragmentList.contains(currentFragment)) { //已经add
            for (Fragment fragment : mSettingFragmentList) {
                if (fragment == currentFragment) {
                    ft.show(fragment);
                } else {
                    ft.hide(fragment);
                }
            }
        } else { //没有add
            for (Fragment fragment : mSettingFragmentList) {
                ft.hide(fragment);
            }
            ft.add(R.id.settingsContainer, currentFragment);
            mSettingFragmentList.add(currentFragment);
        }
        ft.commitAllowingStateLoss();
    }

    /**
     * 直接飞行时点击选择航线飞行
     */
    private void clickSelectFlight() {
        if (pointRecorder.isInRecordMode()) {
            ToastUtils.setResultToToast("请先退出采点模式");
            return;
        }
        if (ai_navgoing) {
            ToastUtils.setResultToToast("请先退出AI自适应模式");
            return;
        }
        if (AiriaDroneController.isAircraftConnect()) {
            if (isCheckingMissionProgress) {
                ToastUtils.setResultToToast("请等待任务拍照进度确认，大约需要6秒");
                return;
            }
            rtkFinalCheck = false;
            if (AiriaAircraft.supportRtk() && useRtk() &&
                    (RTKPositioningSolution.FIXED_POINT != AiriaDroneStatus.getDroneStatus().rtkPositionSolution ||
                            !AiriaDroneStatus.getDroneStatus().rtkUsed)) {
                ToastUtils.setResultToToast("rtk未准备好,请检查rtk");
                Log.d(TAG, "rtk未准备好，无法执行航迹任务");
                return;
            }
            if (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch + 90) < 1.5) {
                ToastUtils.setResultToToast("云台角度不能朝下，请将云台往上打一些后再试");
                Log.d(TAG, "云台角度不能朝下，请将云台往上打一些后再试");
                return;
            }
            if (PeiWangNavHandler.TEST_WITH_PL && !plReady()) {
                return;
            }
            if (isNotInSimulation() && useRtk()) {
                if (!AiriaDroneStatus.getDroneStatus().onFlying &&
                        !AiriaDroneStatus.getDroneStatus().armed) {
                    groundAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
                } else {
                    if (AiriaDroneStatus.getDroneStatus().takeOffAltitude != null) {
                        groundAlt = AiriaDroneStatus.getDroneStatus().takeOffAltitude.doubleValue();
                    } else {
                        ToastUtils.setResultToToast("海拔高度未确定，无法起飞");
                        Log.d(TAG, "海拔高度未确定，无法起飞");
                        return;
                    }
                }
                Log.i(TAG, "更新起飞平面海拔" + groundAlt);
            } else {
                if (isNotInSimulation() && AiriaAircraft.supportRtk() && !useRtk()) {
                    rtkFinalCheck = true;
                    /*ToastUtils.setResultToToast("当前未使用RTK来计算航线，请注意安全！如非人为设置，请重启APP");
                    AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.not_use_rtk, false);*/
                }
            }

            if (groundAlt == null) {
                groundAlt = 0d;
                Log.i(TAG, "rtk未使用，使用默认海拔" + groundAlt);
            }

            Log.i(TAG, "起飞海拔" + groundAlt);
        }

        selectAllFlightPathDialog = new SelectAllFlightPathDialog(this, CustomDialog.ratioOfWidth(0.68F), CustomDialog.ratioOfHeight(0.7F), new SelectAllFlightPathDialog.onSelectFlightDialogButtonClickCallback() {
            @Override
            public void onMapSelectClick() {
                chooseTowers = new boolean[chosenTowerPointDatas.size()];
                Arrays.fill(chooseTowers, false);
                if (isMapMini) {
                    setParamsWhenMapChanged();
                }
                mapWidget.showAllWaypointMapMarkers(chosenTowerPointDatas, MaicroWorkState.MAICRO_WORK_STATE_MAP.state);
                maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_MAP.state;
                refreshMaicroWorkStateBtn();
            }

            @Override
            public void onPositiveClick() {
                List<TowerPointData> towerPointDatas = selectAllFlightPathDialog.getChosenTowerPointDatas();
                // 将所有towerPointData合并
                TowerPointData towerPointDataFull = new TowerPointData();
                towerPointDataFull.setWayPointList(new ArrayList<>());
                for (TowerPointData towerPointData : towerPointDatas) {
                    List<PointSimpleData> wayPointList = towerPointData.getWayPointList();
                    if (wayPointList != null) {
                        towerPointDataFull.getWayPointList().addAll(wayPointList);
                    }
                }
                if (towerPointDataFull.getWayPointList().size() > 0) {
                    if (true) {
                        String content = GsonUtil.getJsonString(towerPointDataFull);
                        //FileUtil.writeToFileWithCreateDir("/storage/emulated/0/test_full.json", content);
                        PlManager.getInstance().send(AiriaCMDType.CMD_501.CMDType, content.getBytes(Charsets.UTF_8), null, null);
                        return;
                    }
                } else {
                    ToastUtils.setResultToToast("所选航线缺少点位信息");
                    return;
                }

                chooseTowers = new boolean[chosenTowerPointDatas.size()];
                Arrays.fill(chooseTowers, false);
                for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                    for (int j = 0; j < towerPointDatas.size(); j++) {
                        if (chosenTowerPointDatas.get(i).equals(towerPointDatas.get(j))) {
                            chooseTowers[i] = true;
                        }
                    }
                }
                if (!isMapMini) {
                    setParamsWhenMapChanged();
                }
                flyWaypointsSelected();
            }

            @Override
            public void onNegativeClick() {

            }
        });
        if (selectAllFlightPathDialog.isShowing()) {
            selectAllFlightPathDialog.dismiss();
        }
        selectAllFlightPathDialog.show();
    }

    private long mLastClickWorkTime = -1L;

    /**
     * 点击执行任务开始/结束相关操作，区分不同场景和功能
     */
    private void clickWork() {
        long now = System.currentTimeMillis();
        if (now - mLastClickWorkTime < 500) {
            return;
        }
        mLastClickWorkTime = now;

        Log.e(TAG, "开始或结束任务操作  " + maicroWorkState + "    " + (bindTaskInfo == null ? "空" : bindTaskInfo.getTask_mode()));
        if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_BACK.state) {
            if (WayPointKit.Companion.isInMission()) {
                if (alert != null && alert.isShowing()) {
                    alert.dismiss();
                }
                alert = new AlertDialog.Builder(MainActivity.this)
                        .setTitle("正在执行任务中，退出页面将停止任务")
                        .setPositiveButton("确认", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                wayPointKit.stopMission(currentMissionId);
                                MainActivity.super.onBackPressed();
                            }
                        })
                        .setNegativeButton("取消", null)
                        .setCancelable(true)
                        .show();
            } else {
                finish();
            }
            return;
        }
        if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_MAP.state) {
            mapWidget.releaseMarkers();
            mapWidget.releaseAddMarkerLine();
            if (!isMapMini) {
                setParamsWhenMapChanged();
            }
            flyWaypointsSelected();
            return;
        }
        if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state || maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state) {
            if (WayPointKit.Companion.isInMission()) {
                if (WayPointKit.Companion.getPaused()) {
                    WayPointKit.Companion.resumeMission();
                } else {
                    WayPointKit.Companion.pauseMission(true);
                }
                return;
            }
        }
        if (bindTaskInfo != null) {
            if (TaskMode.isWayPointTask(bindTaskInfo.getTask_mode())) {
                if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_IDLE.state) {
                    clickFlyWaypointsButton();
                }
            }
            if (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_POINT_RECORDER.mode) {
                Log.e(TAG, "去执行采点任务");
                clickRecordPointsButton();
            }
            if (currentLineTowerTaskData != null && (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_AI_NAV.mode || TaskMode.isAITask(bindTaskInfo.getTask_mode()))) {
                Log.e(TAG, "去启动或者关闭ai导航");
                clickAiNavGoButton();
            }
            if (currentLineTowerTaskData != null && (bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode)) {
                Log.e(TAG, "去启动或者关闭ai树障巡检");
                clickAiNavGoButton();
            }
        } else {
            if (tv_record_point.isSelected()) {
                Log.e(TAG, "去执行采点任务22");
                clickRecordPointsButton();
            } else if (tv_ai_nav_go.isSelected()) {
                Log.e(TAG, "去执行自适应巡检任务22");
                clickAiNavGoButton();
            } else if (tv_load_waypoints.isSelected()) {
                Log.e(TAG, "直接飞行");
                clickSelectFlight();
            }
        }
    }

    /**
     * 点击执行航线执行相关操作
     */
    private void clickFlyWaypointsButton() {
        if (pointRecorder.isInRecordMode()) {
            ToastUtils.setResultToToast("请先退出采点模式");
            return;
        }
        if (ai_navgoing) {
            ToastUtils.setResultToToast("请先退出AI自适应模式");
            return;
        }
        if (!AiriaDroneController.isAircraftConnect()) {
            ToastUtils.setResultToToast("无人机未连接");
            return;
        }
        if (isCheckingMissionProgress) {
            ToastUtils.setResultToToast("请等待任务拍照进度确认，大约需要6秒");
            return;
        }
        rtkFinalCheck = false;
        if (AiriaAircraft.supportRtk() && useRtk() &&
                (RTKPositioningSolution.FIXED_POINT != AiriaDroneStatus.getDroneStatus().rtkPositionSolution ||
                        !AiriaDroneStatus.getDroneStatus().rtkUsed)) {
            ToastUtils.setResultToToast("rtk未准备好,请检查rtk");
            Log.d(TAG, "rtk未准备好，无法执行航迹任务");
            return;
        }
        if (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch + 90) < 1.5) {
            ToastUtils.setResultToToast("云台角度不能朝下，请将云台往上打一些后再试");
            Log.d(TAG, "云台角度不能朝下，请将云台往上打一些后再试");
            return;
        }
        if (PeiWangNavHandler.TEST_WITH_PL && !plReady()) {
            return;
        }
        if (isNotInSimulation() && useRtk()) {
            if (!AiriaDroneStatus.getDroneStatus().onFlying &&
                    !AiriaDroneStatus.getDroneStatus().armed) {
                groundAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
            } else {
                if (AiriaDroneStatus.getDroneStatus().takeOffAltitude != null) {
                    groundAlt = AiriaDroneStatus.getDroneStatus().takeOffAltitude.doubleValue();
                } else {
                    ToastUtils.setResultToToast("海拔高度未确定，无法起飞");
                    Log.d(TAG, "海拔高度未确定，无法起飞");
                    return;
                }
            }
            Log.i(TAG, "更新起飞平面海拔" + groundAlt);
        } else {
            if (isNotInSimulation() && AiriaAircraft.supportRtk() && !useRtk()) {
                rtkFinalCheck = true;
                /*ToastUtils.setResultToToast("当前未使用RTK来计算航线，请注意安全！如非人为设置，请重启APP");
                AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.not_use_rtk, false);*/
            }
        }

        if (groundAlt == null) {
            groundAlt = 0d;
            Log.i(TAG, "rtk未使用，使用默认海拔" + groundAlt);
        }

        Log.i(TAG, "起飞海拔" + groundAlt);
        if (isLoadingWayPoints.compareAndSet(false, true)) {
            missionNotAllowed = false;
            if (chosenTowerPointDatas != null && !chosenTowerPointDatas.isEmpty()) {
                ChooseFlyWaypointsDialog chooseFlyWaypointsDialog = new ChooseFlyWaypointsDialog(MainActivity.this,
                        CustomDialog.ratioOfWidth(0.58F), CustomDialog.ratioOfHeight(0.7F));
                chooseFlyWaypointsDialog.setData(chosenTowerPointDatas);
                chooseFlyWaypointsDialog.setChooseLineCallback(new ChooseFlyWaypointsDialog.ChooseLineCallback() {
                    @Override
                    public void onLineChosen(List<TowerPointData> dataList) {
                        Log.i(TAG, "chooseFlyWaypointsDialog onLineChosen :" + dataList.size());
                        chooseTowers = new boolean[chosenTowerPointDatas.size()];
                        Arrays.fill(chooseTowers, false);
                        for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                            for (int j = 0; j < dataList.size(); j++) {
                                if (chosenTowerPointDatas.get(i).equals(dataList.get(j))) {
                                    chooseTowers[i] = true;
                                }
                            }
                        }
                        if (!isMapMini) {
                            setParamsWhenMapChanged();
                        }
                        flyWaypointsSelected();
                    }

                    @Override
                    public void onMapSelect() {
                        chooseTowers = new boolean[chosenTowerPointDatas.size()];
                        Arrays.fill(chooseTowers, false);
                        if (isMapMini) {
                            setParamsWhenMapChanged();
                        }
                        mapWidget.showAllWaypointMapMarkers(chosenTowerPointDatas, MaicroWorkState.MAICRO_WORK_STATE_MAP.state);
                        maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_MAP.state;
                        refreshMaicroWorkStateBtn();
                    }

                    @Override
                    public void onCanceled() {

                    }
                });
                chooseFlyWaypointsDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        isLoadingWayPoints.set(false);
                    }
                });
                chooseFlyWaypointsDialog.setCancelable(false);
                chooseFlyWaypointsDialog.show();
            } else {
                ToastUtils.setResultToToast("没有可用路线");
                isLoadingWayPoints.set(false);
            }
        } else {
            Log.d(TAG, "航迹选择中，无法执行航迹任务");
        }
    }

    public void flyWaypointsSelected() {
        if (!AiriaDroneController.isAircraftConnect()) {
            ToastUtils.setResultToToast("无人机未连接");
            return;
        }
        if (chooseTowers == null) {
            ToastUtils.setResultToToast("杆塔未选择");
            return;
        }
        double highestPointAlt = AiriaDroneStatus.getDroneStatus().absolutAlt == null ?
                (groundAlt == null ? AiriaDroneStatus.getDroneStatus().relativeAlt :
                        AiriaDroneStatus.getDroneStatus().relativeAlt + groundAlt) :
                AiriaDroneStatus.getDroneStatus().absolutAlt;
        boolean chosen = false;
        int count = 100;
        int pointCount = 1000;
        for (int i = 0; i < chooseTowers.length; i++) {
            if (chooseTowers[i]) {
                Log.i(TAG, "选择航迹" + chosenTowerPointDatas.get(i).getName());
                highestPointAlt =
                        Math.max(chosenTowerPointDatas.get(i).getHighestAlt(), highestPointAlt);
                pointCount -= chosenTowerPointDatas.get(i).getPointCount();
                chosen = true;
                count--;
            }
        }
        if (count < 0) {
            ToastUtils.setResultToToast("单架次最多支持选择100个杆塔，请少选一些杆塔！！");
            return;
        }
        if (pointCount < 0) {
            ToastUtils.setResultToToast("单架次最多支持选择1000个航点，请少选一些杆塔！！");
            return;
        }
        if (chosen) {
            if (alert != null && alert.isShowing()) {
                alert.dismiss();
            }
            initMissionDialog();
            missionCustomDialog.showFlightSettingPanel(
                    (AiriaDroneController.INSTANCE.isInSimulation() || !AiriaAircraft.supportRtk()) && !useRtk(),
                    groundAlt, Math.max(highestPointAlt - groundAlt, 0));
        } else {
            Log.d(TAG, "未选择航迹，无法执行航迹任务");
            ToastUtils.setResultToToast("请先至少选择一个至少包含两个航点的航迹");
        }
    }

    /**
     * 点击执行采点相关操作
     */
    private void clickRecordPointsButton() {
        if (pointRecorder.isInRecordMode()) {
            pointRecorder.stopRecord(this);
            if (ai_navgoing) {
                updateMultiLineData();
            }

            App.getInstance().loadWp();
        } else {
            if (ai_navgoing && !PeiWangNavHandler.getInstance().isManualCollectTowerStage()) {
                ToastUtils.setResultToToast("请先退出AI导航模式");
                return;
            }
            if (WayPointKit.Companion.isInMission()) {
                ToastUtils.setResultToToast("请先退出航点模式");
                return;
            }
            Log.i(TAG, "设置了红外参数33");
            if (AiriaDroneStatus.getDroneStatus().supportThermal) {
                if (ai_navgoing) {
                    if (PeiWangNavHandler.getInstance().getPeiWangNavSetting().isNeedThermalPhoto()) {
                        AiriaCamera.setPhotoSaveType(true, LiveViewSourceCameraType.INFRARED_CAMERA);
                    } else {
                        AiriaCamera.setPhotoSaveType(true);
                    }
                } else {
                    AiriaCamera.setPhotoSaveType(true, LiveViewSourceCameraType.INFRARED_CAMERA);
                }
            }
            isUpdateTowerFile.set(true);
            String savedLineName = isPd ? SharedPreferencesUtil.getSpLastRecordPdLineName(MainActivity.this) : SharedPreferencesUtil.getSpLastRecordSdLineName(MainActivity.this);
            String temp_lineName = "10kV" + DateOrTimeFormatUtil.getAINavLineTimeTmp(System.currentTimeMillis()) + "线";
            final String defaultLineName = TextUtils.isEmpty(savedLineName) ? (isPd ? temp_lineName : "220kV测试线") : savedLineName;
            recordChosenTowerPointDatas.clear();
            pointRecorder.startTaskRecord(this, App.getInstance().getChosenTowerPointData(), defaultLineName, bindTaskInfo);
        }
    }

    private void initLineTowerTaskData() {
        if (bindTaskInfo == null) {
            String timeFolder = DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis());
            currentShootSnapFolder = timeFolder;
            if (currentLineTowerTaskData == null) {
                currentLineTowerTaskData = new LineTowerTaskData();
            }
            if (currentLineTowerTaskData.getTask_no() == null) {
                String savedLineName = isPd ? SharedPreferencesUtil.getSpLastRecordPdLineName(MainActivity.this) : SharedPreferencesUtil.getSpLastRecordSdLineName(MainActivity.this);
                String temp_lineName = "10kV" + DateOrTimeFormatUtil.getAINavLineTimeTmp(System.currentTimeMillis()) + "线";
                final String defaultLineName = TextUtils.isEmpty(savedLineName) ? (isPd ? temp_lineName : "220kV测试线") : savedLineName;
                currentLineTowerTaskData.setTaskName("自适应巡检任务" + currentShootSnapFolder);
                currentLineTowerTaskData.setTask_no(currentShootSnapFolder);
                currentLineTowerTaskData.setOnLineTask(false);
                currentLineTowerTaskData.setLineName(defaultLineName);
                if (currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().isEmpty()) {
                    currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().add(new PeiWangLineAndTowerPatch(defaultLineName, "#001", true));
                }
            }
            List<PeiWangLineAndTowerPatch> list = PeiwangTaskManager.getSaveLinePatch();
            if (!list.isEmpty()) {
                currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().clear();
                currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().addAll(list);
                currentLineTowerTaskData.setLineName(currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().get(0).lineName);
            }
        }
    }

    /**
     * 点击执行AI导航相关功能
     */
    private void clickAiNavGoButton() {
        if (pointRecorder.isInRecordMode()) {
            ToastUtils.setResultToToast("请先退出采点模式");
            return;
        }
        if (!ai_navgoing && WayPointKit.Companion.isInMission()) {
            ToastUtils.setResultToToast("请先退出航点模式");
            return;
        }
        if (!ai_navgoing) {
            if (PeiWangNavHandler.TEST_WITH_PL && !plReady()) {
                return;
            }
            //AiriaDroneStatus.disableBiZhang();
            if (AiriaDroneController.isAircraftConnect() && !AiriaDroneController.INSTANCE.isInSimulation()) {
                if (!BuildConfig.DEBUG && !batteryEnough4ExecuteAiNavAndGoHome()) {
                    ToastUtils.setResultToToast("飞行器电量太低，为保证AI导航功能正常使用，请及时更换电池");
                    return;
                }
                if (!SharedPreferencesUtil.getIgnorePlResp() && !storageEnough4ExecuteTask()) {
                    return;
                }
                int limit = isPd ? 450 : 1000;
                if (AiriaDroneStatus.getDroneStatus().aircraftDistanceLimitEnabled &&
                        AiriaDroneStatus.getDroneStatus().aircraftDistanceLimit <= limit) {
                    ToastUtils.setResultToToast("限远距离太短,为保证AI导航功能正常使用，请增大限远距离或关闭限远");
                    Log.i(TAG, "限远距离太短，不启动AI导航");
                    return;
                }
                if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                    String result = AiriaDroneStatus.getPerceptionStatus();
                    if (!result.isEmpty()) {
                        Log.i(TAG, "getPerceptionStatus:" + result);
                        ToastUtils.setResultToToast(result);
                        return;
                    }
                }
            }
            if (AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.ASSISTED_TAKE_OFF
                    || AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.MOTOR_START) {
                ToastUtils.setResultToToast("飞机已解锁，无法执行自适应巡检，请起飞后再开始巡检");
                return;
            }
            if (!BuildConfig.DEBUG && AiriaDroneStatus.getDroneStatus().rcFlightMode != RemoteControllerFlightMode.P) {
                ToastUtils.setResultToToast("遥控器档位不在P/N档，无法执行自适应巡检，请切换档位再开始巡检");
                return;
            }
            stopRectify();
            String timeFolder = DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis());
            currentShootSnapFolder = timeFolder;
            if (isNotInSimulation() && useRtk()) {
                if (!AiriaDroneStatus.getDroneStatus().onFlying &&
                        !AiriaDroneStatus.getDroneStatus().armed) {
                    groundAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
                } else {
                    if (AiriaDroneStatus.getDroneStatus().takeOffAltitude != null) {
                        groundAlt = AiriaDroneStatus.getDroneStatus().takeOffAltitude.doubleValue();
                    } else {
                        ToastUtils.setResultToToast("海拔高度未确定，无法起飞");
                        Log.d(TAG, "海拔高度未确定，无法起飞");
                        ai_navgoing = false;
                        return;
                    }
                }
                Log.i(TAG, "更新起飞平面海拔" + groundAlt);
            } else {
                if (isNotInSimulation() && AiriaAircraft.supportRtk() && !useRtk()) {
                    rtkFinalCheck = true;
                    /*ToastUtils.setResultToToast("当前未使用RTK来计算航线，请注意安全！如非人为设置，请重启APP");
                    AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.not_use_rtk, false);*/
                }
            }

            if (groundAlt == null) {
                groundAlt = 0d;
                Log.i(TAG, "rtk未使用，使用默认海拔" + groundAlt);
            }
            Log.i(TAG, "起飞海拔" + groundAlt);
            isUpdateTowerFile.set(true);
            initLineTowerTaskData();
            if (isPd) {
                if (bindTaskInfo != null && bindTaskInfo.getTask_mode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                    if (peiWangTreeObstaclesAINavigationDialog == null) {
                        peiWangTreeObstaclesAINavigationDialog = new PeiWangTreeObstaclesAINavigationDialog(this,
                                CustomDialog.ratioOfWidth(0.75F), CustomDialog.ratioOfHeight(0.8F), currentLineTowerTaskData, bindTaskInfo, new onDialogButtonClickCallback() {
                            @Override
                            public void onPositiveClick() {
                                startPdTreeObstaclesAINavGo();
                            }

                            @Override
                            public void onNegativeClick() {
                                ai_navgoing = false;
                                AiProvider.getINSTANCE().isAiNavGo = ai_navgoing;
                            }
                        });
                    } else {
                        Log.i(TAG, "5 maicroWorkState :" + maicroWorkState + ";isUpdateNextTower:" + currentLineTowerTaskData.isUpdateNextTower());
                        if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state) {
                            updateMultiLineData();
                        }
                        peiWangTreeObstaclesAINavigationDialog.setCurrentTaskInfo(this, currentLineTowerTaskData, bindTaskInfo);
                    }
                    peiWangTreeObstaclesAINavigationDialog.setParam((AiriaDroneController.INSTANCE.isInSimulation() || !AiriaAircraft.supportRtk()) && !useRtk(), groundAlt);
                    if (peiWangTreeObstaclesAINavigationDialog.isShowing()) {
                        peiWangTreeObstaclesAINavigationDialog.dismiss();
                    }
                    if (App.isPdNoPopDemo) {
                        peiWangTreeObstaclesAINavigationDialog.btn_confirm.performClick();
                    } else {
                        peiWangTreeObstaclesAINavigationDialog.show();
                    }
                } else {
                    if (peiWangAINavigationDialog == null) {
                        peiWangAINavigationDialog = new PeiWangAINavigationDialog(this,
                                CustomDialog.ratioOfWidth(0.75F), CustomDialog.ratioOfHeight(0.8F), currentLineTowerTaskData, bindTaskInfo, new onDialogButtonClickCallback() {
                            @Override
                            public void onPositiveClick() {
                                startAINavGo();
                            }

                            @Override
                            public void onNegativeClick() {
                                ai_navgoing = false;
                                AiProvider.getINSTANCE().isAiNavGo = ai_navgoing;
                            }
                        });
                    } else {
                        Log.i(TAG, "5 maicroWorkState :" + maicroWorkState + ";isUpdateNextTower:" + currentLineTowerTaskData.isUpdateNextTower());
                        if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state) {
                            //updateMultiLineData();
                        }
                        peiWangAINavigationDialog.setCurrentTaskInfo(this, currentLineTowerTaskData, bindTaskInfo);
                    }
                    peiWangAINavigationDialog.setParam((AiriaDroneController.INSTANCE.isInSimulation() || !AiriaAircraft.supportRtk()) && !useRtk(), groundAlt);
                    if (peiWangAINavigationDialog.isShowing()) {
                        peiWangAINavigationDialog.dismiss();
                    }
                    if (App.isPdNoPopDemo) {
                        peiWangAINavigationDialog.btn_confirm.performClick();
                    } else {
                        peiWangAINavigationDialog.show();
                    }
                }
            }
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_JJ.sceneId) {
                if (jiJianAINavigationDialog == null) {
                    jiJianAINavigationDialog = new JiJianAINavigationDialog(this,
                            CustomDialog.ratioOfWidth(0.65F), CustomDialog.ratioOfHeight(0.7F), currentLineTowerTaskData, new onDialogButtonClickCallback() {
                        @Override
                        public void onPositiveClick() {
                            double safeAlt = jiJianAINavigationDialog.getSafeAlt();
                            float kp = jiJianAINavigationDialog.getVelocityControlCoefficient();
                            boolean isNZT = jiJianAINavigationDialog.getTowerType() == 0;
                            String towerName = jiJianAINavigationDialog.getTowerName();
                            JiJianTowerSideShootSetting forwardAndBackwardTowerSideShootSetting = jiJianAINavigationDialog.getForwardAndBackwardTowerSideShootSetting();
                            JiJianTowerSideShootSetting leftAndRightTowerSideShootSetting = jiJianAINavigationDialog.getLeftAndRightTowerSideShootSetting();
                            JiJianNavSetting jiJianNavSetting = new JiJianNavSetting.Builder()
                                    .setKp(kp)
                                    .setSafeRelativeAlt((float) safeAlt)
                                    .setTowerType(isNZT ? TowerType.nai_zhang_jiao_gang_ta : TowerType.zhi_xian_jiao_gang_ta)
                                    .setForwardAndBackwardTowerSideShootSetting(forwardAndBackwardTowerSideShootSetting)
                                    .setLeftAndRightTowerSideShootSetting(leftAndRightTowerSideShootSetting)
                                    .create();
                            currentLineTowerTaskData.setTower_no(towerName);
                            AiProvider.getINSTANCE().startJiJianAiPatrol(jiJianNavSetting, currentLineTowerTaskData);
                        }

                        @Override
                        public void onNegativeClick() {
                            ai_navgoing = false;
                            AiProvider.getINSTANCE().isAiNavGo = ai_navgoing;
                        }
                    });
                } else {
                    jiJianAINavigationDialog.setCurrentTaskInfo(currentLineTowerTaskData);
                }
                if (jiJianAINavigationDialog.isShowing()) {
                    jiJianAINavigationDialog.dismiss();
                }
                jiJianAINavigationDialog.show();
            }
            if (App.getInstance().getLoginUserDetailData().sceneId == SceneMode.SCENE_MODE_SD.sceneId) {
                if (kuaiXunAINavigationDialog == null) {
                    kuaiXunAINavigationDialog = new KuaiXunAINavigationDialog(this,
                            CustomDialog.ratioOfWidth(0.65F), CustomDialog.ratioOfHeight(0.7F), currentLineTowerTaskData, new onDialogButtonClickCallback() {
                        @Override
                        public void onPositiveClick() {
                            startAINavGo();
                        }

                        @Override
                        public void onNegativeClick() {
                            ai_navgoing = false;
                            AiProvider.getINSTANCE().isAiNavGo = ai_navgoing;
                        }
                    });
                } else {
                    kuaiXunAINavigationDialog.setCurrentTaskInfo(currentLineTowerTaskData);
                }
                kuaiXunAINavigationDialog.setKuaiXunParam((AiriaDroneController.INSTANCE.isInSimulation() || !AiriaAircraft.supportRtk()) &&
                        !useRtk(), groundAlt);
                if (kuaiXunAINavigationDialog.isShowing()) {
                    kuaiXunAINavigationDialog.dismiss();
                }
                kuaiXunAINavigationDialog.show();
            }
        } else {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    //AI导航结束后，解析新增加的杆塔文件并加到杆塔列表中
                    if (currentLineTowerTaskData != null) {
                        try {
                            boolean isContain;
                            for (String towerPath : currentLineTowerTaskData.getNewTowerFilePathList()) {
                                isContain = false;
                                for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                                    if (towerPath != null && chosenTowerPointDatas.get(i) != null && chosenTowerPointDatas.get(i).getTowerFile() != null) {
                                        if (chosenTowerPointDatas.get(i).getTowerFile().equals(towerPath)) {
                                            isContain = true;
                                        }
                                    }
                                }
                                if (!isContain && towerPath != null) {
                                    chosenTowerPointDatas.addAll(TowerFileParser.loadLocalFileFromPointFolder(towerPath));
                                }
                            }
                            chosenTowerPointDatas.sort(TowerPointData.TowerPointDataComparator);
                        } catch (Exception e) {
                            Log.e(TAG, "clickAiNavGoButton chosenTowerPointDatas add exception:" + e);
                        }
                        currentLineTowerTaskData.getNewTowerFilePathList().clear();
                    }
                }
            });
            AiProvider.getINSTANCE().stopAiNavPatrol(null);
        }
    }

    private void startAINavGo() {
        boolean isWayPointFlyToTower = isPd ? peiWangAINavigationDialog.isWayPointFlyToTower() : kuaiXunAINavigationDialog.isWayPointFlyToTower();
        String lineName = isPd ? peiWangAINavigationDialog.getLineName() : kuaiXunAINavigationDialog.getLineName();
        currentLineTowerTaskData.setNextTowerDirectionAngle(-200);
        currentLineTowerTaskData.getLineTowerPhotoInfoList().clear();
        if (isWayPointFlyToTower) {
            LineParamData.getInstance().loadDataFromFile(lineName, isPd);
            if (!LineParamData.getInstance().getLineTowerDataList().isEmpty()) {
                ParamChooseLineDialog paramChooseLineDialog = new ParamChooseLineDialog(MainActivity.this, (int) (windowWidth * 0.58), (int) (windowHeight * 0.70));
                paramChooseLineDialog.setData(LineParamData.getInstance().getLineTowerDataList());
                paramChooseLineDialog.setChooseLineCallback(new ParamChooseLineDialog.ChooseLineCallback() {
                    @Override
                    public void onLineChosen(List<LineParamData.LineTowerData> dataList) {
                        LineParamData.LineTowerData tempData;
                        tempData = getNearestData(dataList);
                        if (currentLineTowerTaskData != null) {
                            currentLineTowerTaskData.setParamLineTowerDataList(dataList);
                            Log.i(TAG, "setParamLineTowerDataList :" + currentLineTowerTaskData.getParamLineTowerDataList());
                            //列表中第一基塔是作为小号侧导线方向的计算并不需要寻塔
                            currentLineTowerTaskData.setCurrentTowerIndex(0);
                            currentLineTowerTaskData.setNearestTowerIndex(dataList.indexOf(tempData));
                        }
                        if (isPd) {
                            startPdAINavGo();
                        } else {
                            startSdAINavGo();
                        }
                    }

                    @Override
                    public void onCanceled() {
                        ai_navgoing = false;
                        AiProvider.getINSTANCE().isAiNavGo = ai_navgoing;
                    }
                });
                paramChooseLineDialog.show();
            } else {
                ai_navgoing = false;
                AiProvider.getINSTANCE().isAiNavGo = ai_navgoing;
                ToastUtils.setResultToToast("参数化无可用数据，请检查！");
            }
        } else {
            if (isPd) {
                startPdAINavGo();
            } else {
                startSdAINavGo();
            }
        }
    }

    private void startPdAINavGo() {
        WayPointKit.Companion.getInstance().notifyMissionStopped();
        final float safeAlt = peiWangAINavigationDialog.getSafeAlt();
        final float kpChosen = peiWangAINavigationDialog.getVelocityControlCoefficient();
        final Double lineMoveDirection = peiWangAINavigationDialog.getNextTowerDirection();
        need_thermal = peiWangAINavigationDialog.isPeiWangTowerNeedThermalPhoto();
        if (need_thermal) {
            Log.i(TAG_AI, "设置了红外参数22");
            AiriaCamera.setPhotoSaveType(true, LiveViewSourceCameraType.INFRARED_CAMERA);
            AiriaCamera.setThermalZoomRatios(1.0);
        } else {
            AiriaCamera.setPhotoSaveType(true);
        }
        AiriaCamera.Companion.resetZoom(1.5);
        PeiWangNavSetting peiWangNavSetting = new PeiWangNavSetting.Builder()
                .setChannelModelingPitchVerticalToSlope(peiWangAINavigationDialog.isChannelModelingPitchVerticalToSlope())
                .setFlyAlignChannel(peiWangAINavigationDialog.isFlyAlignChannel())
                .setOpenObs(peiWangAINavigationDialog.isOpenObs())
                .setSideSlam(peiWangAINavigationDialog.isSideSlam())
                .setTongdaoKuaixun(peiWangAINavigationDialog.isTongdaoKuaixun())
                .setNeedShootDevice(peiWangAINavigationDialog.isNeedShootDevice())
                .setNeedShootTowerNo(peiWangAINavigationDialog.isNeedShootTowerNo())
                .setHSpeedLimit(peiWangAINavigationDialog.getHSpeedLimit())
                .setAutoRecordBag(peiWangAINavigationDialog.isAutoRecordBag())
                .setPosDataFromPl(peiWangAINavigationDialog.isPosDataFromPl())
                .setDaoxianModelingFlyMode(peiWangAINavigationDialog.getDaoxianModelingFlyMode())
                .setChannelModelingFlyMode(peiWangAINavigationDialog.getChannelModelingFlyMode())
                .setDirectionFromFirstTowerToNext(lineMoveDirection)
                .setHeightToTowerTop(10)
                .setKp(kpChosen)
                .setTakeoffSafeRelativeAlt(safeAlt)
                .setCurrentSafeRelativeAlt(safeAlt)
                .setGroundAlt(peiWangAINavigationDialog.getGroundAlt())
                .setDis2Top(peiWangAINavigationDialog.getDis2Top())
                .setPeiWangShotDistance(peiWangAINavigationDialog.getPeiWangShotDistance())
                .setPeiwangShotMinRectScale(peiWangAINavigationDialog.getPeiwangShotMinRectScale())
                .setDaoxianMaxRectScale(peiWangAINavigationDialog.getDaoxianMaxRectScale())
                .setNeedShotOthers(peiWangAINavigationDialog.isPeiWangTowerNeedShotOthers())
                .setNeedThermalPhoto(peiWangAINavigationDialog.isPeiWangTowerNeedThermalPhoto())
                .setGimbalPitchForShootSide(peiWangAINavigationDialog.getGimbalPitchForShotFourSide())
                .setIsShotAboveTower(peiWangAINavigationDialog.isPeiWangShotAboveTower())
                .setTdOnly(peiWangAINavigationDialog.isTdOnly())
                .setNotTd(peiWangAINavigationDialog.isNotTd())
                .setDownObstacleDistance(peiWangAINavigationDialog.getDownObstacleDistance())
                .setPoleHeadMaxWidth(peiWangAINavigationDialog.getPoleHeadMaxWidth())
                .setZoomShotTowerNo(peiWangAINavigationDialog.isZoomShotTowerNo())
                .setNeedManualShoot(peiWangAINavigationDialog.isManualShootPointNeed())
                .setNeedManualCollectTower(peiWangAINavigationDialog.isManualCollectTowerNeed())
                .setSafetyCheckExtraDis(peiWangAINavigationDialog.getSafetyCheckExtraDis())
                .create();
        currentPeiWangTaskShootCount = 0;
        tmpTaskFinishRecord = DbRecordUtil.queryTaskFinishRecord(currentLineTowerTaskData.getTask_no());
        FileUtil.printLongText(TAG_AI, "tmpTaskFinishRecord:" + GsonUtil.getJsonString(tmpTaskFinishRecord));
        if (tmpTaskFinishRecord == null) {
            tmpTaskFinishRecord = new TaskFinishRecord();
        }
        tmpTaskFinishRecord.needUpdateTaskDataList = true;
        tmpTaskFinishRecord.needUpdateUpload = true;
        tmpTaskFinishRecord.needUpdateDownload = true;
        List<TaskDataBean> taskDataBeans = tmpTaskFinishRecord.returnTaskDataBeanList();
        int lastTowerCount = 0;
        if (!taskDataBeans.isEmpty()) {
            lastTowerCount = taskDataBeans.get(taskDataBeans.size() - 1).getTowerIndexInTask() + 1;
        }
        Log.i(TAG_AI, "setLastPhotoIndexInTask:" + tmpTaskFinishRecord.returnTaskDataBeanList().size());
        currentLineTowerTaskData.setLastPhotoIndexInTask(tmpTaskFinishRecord.returnTaskDataBeanList().size());
        Log.i(TAG_AI, "setLastTowerIndexInTask:" + lastTowerCount);
        currentLineTowerTaskData.setLastTowerIndexInTask(lastTowerCount);
        tmpTaskFinishRecord.setFinished(false);
        tmpTaskFinishRecord.setCloudTask(currentLineTowerTaskData.isOnLineTask());
        currentPreviewImageTimeAndIndexData = new PreviewImageTimeAndIndexData(currentShootSnapFolder);
        //截图照片保存路径需要修改到相应的文件夹下
        currentShootSnapPath = App.getInstance().getPreviewMediaFolderPath()
                + currentShootSnapFolder + "/";
        FileUtil.createDir(currentShootSnapPath);
        currentLineTowerTaskData.setPreviewPhotoFolderPath(currentShootSnapPath);
        currentLineTowerTaskData.setCurrentPreviewPhotoFolder(currentShootSnapFolder);
        //存储当前任务名称
        if (currentLineTowerTaskData != null) {
            if (currentLineTowerTaskData.isOnLineTask()) {
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
                        photoFolderTaskInfo.setTaskName(currentLineTowerTaskData.getTaskName());
                        photoFolderTaskInfo.setTaskNo(currentLineTowerTaskData.getTask_no());
                        photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UNDOWNLOAD);
                        if (bindTaskInfo != null) {
                            photoFolderTaskInfo.setTaskMode(bindTaskInfo.getTask_mode());
                        }
                        FileUtil.writeToFileWithCreateDir(currentShootSnapPath + "taskInfo.json", JsonUtil.toJson(photoFolderTaskInfo));
                    }
                });
            }
            currentLineTowerTaskData.setWayPointFlyToTower(peiWangAINavigationDialog.isWayPointFlyToTower());
            if (!currentLineTowerTaskData.isWayPointFlyToTower()) {
                if (currentLineTowerTaskData.getLineNames() == null) {
                    List<String> lineList = new ArrayList<>();
                    lineList.add(peiWangAINavigationDialog.getLineName());
                    PeiwangTaskManager.initTaskLineInfo(currentLineTowerTaskData, lineList);
                } else {
                    PeiwangTaskManager.refreshTaskLineInfo(currentLineTowerTaskData, peiWangAINavigationDialog.getLineName());
                }
                SharedPreferencesUtil.setSpLastRecordPdLineName(MainActivity.this, peiWangAINavigationDialog.getLineName());
                currentLineTowerTaskData.setCurrentTowerNumber(peiWangAINavigationDialog.getFirstTowerNo());
                currentLineTowerTaskData.getTmpNavTpd().setTowerName(LineTowerTaskData.getTpdTowerName(peiWangAINavigationDialog.getTowerName(), peiWangAINavigationDialog.getFirstTowerNo()));
                currentLineTowerTaskData.getTmpNavTpd().setChannelTowerName(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
                currentLineTowerTaskData.getTmpNavTpd().setNextTowerName(LineTowerTaskData.getNextTowerName(currentLineTowerTaskData.getTmpNavTpd().getTowerName(), currentLineTowerTaskData.isTowerNoOrderIncreasing()));
                currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
            } else {
                if (currentLineTowerTaskData.getLineNames() == null) {
                    List<String> lineList = new ArrayList<>();
                    lineList.add(currentLineTowerTaskData.getParamLineTowerDataList().get(0).getLineName());
                    PeiwangTaskManager.initTaskLineInfo(currentLineTowerTaskData, lineList);
                } else {
                    PeiwangTaskManager.refreshTaskLineInfo(currentLineTowerTaskData, currentLineTowerTaskData.getParamLineTowerDataList().get(0).getLineName());
                }
                SharedPreferencesUtil.setSpLastRecordPdLineName(MainActivity.this, currentLineTowerTaskData.getParamLineTowerDataList().get(0).getLineName());
                currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getParamLineTowerDataList().get(0).getTowerName());
                currentLineTowerTaskData.getTmpNavTpd().setTowerName(currentLineTowerTaskData.getParamLineTowerDataList().get(0).getTowerName());
            }
            currentLineTowerTaskData.setTowerNoOrderIncreasing(peiWangAINavigationDialog.isOrderIncrease());
            currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().clear();
            currentLineTowerTaskData.resetExtraPointsInfo();
            currentLineTowerTaskData.setPreTowerDirectionAngle(-200);
            PeiWangNavHandler.getInstance().setPlInteractCallback(new PlInteractCallback() {
                @Override
                public void plNotifyRecordBag(boolean start) {
                    /* if (start) {
                        startRecordBag(false);
                    } else {
                        stopRecordBag(false);
                    } */
                }

                @Override
                public String plNotifyDaoxianModeling(int cmd, double[] extra, boolean sync, PlManager.SyncCmdWaitCallback waitCallback) {
                    if (cmd == PlReqDaoxianModeling.CMD_REACH_START_POINT) {
                        createPcFile();
                    }

                    TowerPointData tmpNavTpd = currentLineTowerTaskData.getTmpNavTpd();
                    String lineName = tmpNavTpd.getLineName();
                    String towerName = tmpNavTpd.getChannelTowerName();
                    String taskName = String.format("%s_%s", lineName, towerName);

                    PlReqDaoxianModeling item = PlReqDaoxianModeling.build(taskName, cmd, 4);
                    if (extra != null && extra.length > 5) {
                        item.setExtra(extra[0], extra[1], extra[2], extra[3], extra[4], extra[5]);
                    } else {
                        item.setExtra(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
                    }
                    String content = JSON.toJSONString(item);
                    if (sync) {
                        String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_100.CMDType, content.getBytes(Charsets.UTF_8), waitCallback, 15_000L);
                        return respContent;
                    } else {
                        PlManager.getInstance().send(AiriaCMDType.CMD_100.CMDType, content.getBytes(Charsets.UTF_8), null, null);
                        return null;
                    }
                }

                @Override
                public String plNotifyChannelModeling(int cmd, int flyDirection, double[] extra, boolean sync, PlManager.SyncCmdWaitCallback waitcallback) {
                    if (cmd == PlReqChannelModeling.CMD_REACH_END_POINT) {
                        closePcFile();
                    }
                    TowerPointData tmpNavTpd = currentLineTowerTaskData.getTmpNavTpd();
                    String lineName = tmpNavTpd.getLineName();
                    String towerName = tmpNavTpd.getChannelTowerName();
                    String taskName = String.format("%s_%s", lineName, towerName);

                    PlReqChannelModeling item = PlReqChannelModeling.build(taskName, cmd, flyDirection);
                    if (extra != null && extra.length > 5) {
                        item.setExtra(extra[0], extra[1], extra[2], extra[3], extra[4], extra[5], extra[6]);
                    } else {
                        item.setExtra(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
                    }
                    String content = JSON.toJSONString(item);
                    if (sync) {
                        String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_101.CMDType, content.getBytes(Charsets.UTF_8), waitcallback, 15_000L);
                        return respContent;
                    } else {
                        PlManager.getInstance().send(AiriaCMDType.CMD_101.CMDType, content.getBytes(Charsets.UTF_8), null, null);
                        return null;
                    }
                }

                @Override
                public String plNotifyCheckPathSafety(PlReqPathSafety plReqPathSafety, PlManager.SyncCmdWaitCallback waitcallback) {
                    String content = JSON.toJSONString(plReqPathSafety);
                    String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_300.CMDType, content.getBytes(Charsets.UTF_8), waitcallback, 15_000L);
                    Log.i(TAG, "plNotifyCheckPathSafety: " + content + ";resp:" + respContent);
                    return respContent;
                }

                @Override
                public String plNotifyFuncTowerInfoDetect(PlReqTowerInfoDetect plReqTowerInfoDetect, PlManager.SyncCmdWaitCallback waitcallback) {
                    String content = JSON.toJSONString(plReqTowerInfoDetect);
                    String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_100.CMDType, content.getBytes(Charsets.UTF_8), waitcallback, 15_000L);
                    return respContent;
                }

                @Override
                public String plNotifyFuncObsInfoDetect(PlReqObsInfoDetect plReqObsInfoDetect, PlManager.SyncCmdWaitCallback waitcallback) {
                    String content = JSON.toJSONString(plReqObsInfoDetect);
                    String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_103.CMDType, content.getBytes(Charsets.UTF_8), waitcallback, 15_000L);
                    return respContent;
                }

                @Override
                public String plNotifyFuncPcBroadcastDetect(PlReqPcBroadcastDetect plReqPcBroadcastDetect, PlManager.SyncCmdWaitCallback waitcallback) {
                    String content = JSON.toJSONString(plReqPcBroadcastDetect);
                    String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_800.CMDType, content.getBytes(Charsets.UTF_8), waitcallback, 15_000L);
                    return respContent;
                }

                @Override
                public String plNotifyFuncSlamInfoDetect(PlReqSlamInfoDetect plReqSlamInfoDetect, PlManager.SyncCmdWaitCallback waitcallback) {
                    String content = JSON.toJSONString(plReqSlamInfoDetect);
                    String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_703.CMDType, content.getBytes(Charsets.UTF_8), waitcallback, 55_000L);
                    return respContent;
                }

                @Override
                public String plNotifyFuncDaoXianInfoDetect(PlReqDaoxianInfoDetect plReqDaoXianInfoDetect, PlManager.SyncCmdWaitCallback waitcallback) {
                    String content = JSON.toJSONString(plReqDaoXianInfoDetect);
                    String respContent = PlManager.getInstance().sendSync(AiriaCMDType.CMD_104.CMDType, content.getBytes(Charsets.UTF_8), waitcallback, 55_000L);
                    return respContent;
                }

                @Override
                public void plNotifyUpdateInfoView(byte infoType) {
                    updatePlInfoView(infoType);
                }

                @Override
                public void plNotifyShootPointChanged(@Nullable List<PlShootPointInfo> shootPointInfoList) {
                    main_payload_shoot_point.post(() -> {
                        main_payload_shoot_point.setData(shootPointInfoList);
                    });
                }
            });
            PeiWangNavHandler.getInstance().setAutoPilotUxCallback(new AutoPilotUxCallback() {
                @Override
                public void onLineNameChanged(String lineName) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshLineName(lineName);
                            if (ai_navgoing) {
                                SharedPreferencesUtil.setSpSaveLinename(MainActivity.this, lineName);
                            }
                        }
                    });

                }

                @Override
                public void onTowerNameChanged(String towerName) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshTowerName(towerName);
                            if (ai_navgoing) {
                                SharedPreferencesUtil.setSpSaveTowername(MainActivity.this, towerName);
                            }
                        }
                    });
                }

                @Override
                public void onStageChanged(String stageDes) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshNavStage(stageDes);
                        }
                    });
                }

                @Override
                public void onTowerShootChanged(String shoot) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshTowerShoot(shoot);
                        }
                    });
                }

                @Override
                public void notifyWaitFoundTowerConfirm() {
                    runOnUiThread(() -> {
                        if (peiwangTowerConfirmDialog == null) {
                            peiwangTowerConfirmDialog = new PeiwangTowerConfirmDialog(MainActivity.this);
                            peiwangTowerConfirmDialog.setActionListener(choiceIndex -> {
                                PeiWangNavHandler.getInstance().setConfirmFoundTower(choiceIndex == 1);
                            });
                        }
                        peiwangTowerConfirmDialog.show();
                    });
                }
            });
            aiNavInfoView.setVisibility(View.VISIBLE);
            aiNavInfoView.initInfoShow(currentLineTowerTaskData.getLineName(), currentLineTowerTaskData.getTmpNavTpd().getTowerName(), peiWangNavSetting.isShotAboveTower());
            AiriaCamera.setShootModeAsync();
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
            //启动自适应时设置暂停状态为false，以防上次暂停状态结束
            PeiWangNavHandler.getInstance().resetHandlerParam();
            if (peiWangNavSetting.isOpenObs()) {
                AiriaDroneStatus.disableBiZhang();
            } else {
                AiriaDroneStatus.enableBiZhang();
            }
            AiProvider.getINSTANCE().startPeiWangAiPatrol(peiWangNavSetting, currentLineTowerTaskData);
        }
    }

    private void updatePlInfoView(byte typeFunc) {
        if (!PlInteractCallback.infoTypeSet(typeFunc, PlInteractCallback.PL_INFO_LINE)) {
            main_payload_daoxian_info.post(() -> main_payload_daoxian_info.reset());
        }
        if (!PlInteractCallback.infoTypeSet(typeFunc, PlInteractCallback.PL_INFO_TOWER)) {
            main_payload_tower_info.post(() -> main_payload_tower_info.reset());
        }
        boolean obsEnalbed = PlInteractCallback.infoTypeSet(typeFunc, PlInteractCallback.PL_INFO_OBS);
        //main_payload_obs_overview.post(() -> main_payload_obs_overview.enable(obsEnalbed));
        main_payload_obs_view.post(() -> {
            if (obsEnalbed) {
                main_payload_obs_view.reset();
            }
            main_payload_obs_view.setVisibility(obsEnalbed ? View.VISIBLE : View.GONE);
        });
        if (!PlInteractCallback.infoTypeSet(typeFunc, PlInteractCallback.PL_INFO_SLAM)) {
            main_point_cloud_preview.post(() -> {
                main_point_cloud_preview.clear();
            });
        }
    }

    private void startSdAINavGo() {
        WayPointKit.Companion.getInstance().notifyMissionStopped();
        double safeAlt = kuaiXunAINavigationDialog.getSafeAlt();
        float kp = kuaiXunAINavigationDialog.getVelocityControlCoefficient();
        String towerName = kuaiXunAINavigationDialog.getTowerName();
        int minTowerWidth = kuaiXunAINavigationDialog.getKuaiXunTowerMin();
        int maxTowerWidth = kuaiXunAINavigationDialog.getKuaiXunTowerMax();
        double groundAlt = kuaiXunAINavigationDialog.getGroundAlt();
        need_thermal = kuaiXunAINavigationDialog.isKuaiXunTowerNeedThermalPhoto();
        if (need_thermal) {
            Log.i(TAG_AI, "设置了红外参数22");
            AiriaCamera.setPhotoSaveType(true, LiveViewSourceCameraType.INFRARED_CAMERA);
            AiriaCamera.setThermalZoomRatios(1.0);
        } else {
            AiriaCamera.setPhotoSaveType(true);
        }
        boolean kuaiXunNeedConfirmTowerInfo = kuaiXunAINavigationDialog.getKuaiXunNeedConfirmTowerInfo();
        KuaiXunNavSetting kuaiXunNavSetting = new KuaiXunNavSetting.Builder()
                .setKp(kp)
                .setTakeoffSafeRelativeAlt((float) safeAlt)
                .setCurrentSafeRelativeAlt((float) safeAlt)
                .setGroundAlt(kuaiXunAINavigationDialog.getGroundAlt())
                .setDis2Top(kuaiXunAINavigationDialog.getDis2Top())
                .setMinTowerWidthWhenNeedZoomIn(minTowerWidth)
                .setMaxTowerWidthWhenNeedZoomOut(maxTowerWidth)
                .setGroundAlt(groundAlt)
                .setNeedConfirmTowerInfo(kuaiXunNeedConfirmTowerInfo)
                .setNeedThermalPhoto(need_thermal)
                .setInspectMode(kuaiXunAINavigationDialog.getInspectMode())
                .setTongdaoGimbal(kuaiXunAINavigationDialog.getTongdaoGimbal())
                .create();
        currentPeiWangTaskShootCount = 0;
        tmpTaskFinishRecord = DbRecordUtil.queryTaskFinishRecord(currentLineTowerTaskData.getTask_no());
        FileUtil.printLongText(TAG_AI, "tmpTaskFinishRecord:" + GsonUtil.getJsonString(tmpTaskFinishRecord));
        if (tmpTaskFinishRecord == null) {
            tmpTaskFinishRecord = new TaskFinishRecord();
        }
        tmpTaskFinishRecord.needUpdateTaskDataList = true;
        tmpTaskFinishRecord.needUpdateUpload = true;
        tmpTaskFinishRecord.needUpdateDownload = true;
        List<TaskDataBean> taskDataBeans = tmpTaskFinishRecord.returnTaskDataBeanList();
        int lastTowerCount = 0;
        if (!taskDataBeans.isEmpty()) {
            lastTowerCount = taskDataBeans.get(taskDataBeans.size() - 1).getTowerIndexInTask() + 1;
        }
        Log.i(TAG_AI, "setLastPhotoIndexInTask:" + tmpTaskFinishRecord.returnTaskDataBeanList().size());
        currentLineTowerTaskData.setLastPhotoIndexInTask(tmpTaskFinishRecord.returnTaskDataBeanList().size());
        Log.i(TAG_AI, "setLastTowerIndexInTask:" + lastTowerCount);
        currentLineTowerTaskData.setLastTowerIndexInTask(lastTowerCount);
        tmpTaskFinishRecord.setFinished(false);
        tmpTaskFinishRecord.setCloudTask(currentLineTowerTaskData.isOnLineTask());
        currentPreviewImageTimeAndIndexData = new PreviewImageTimeAndIndexData(currentShootSnapFolder);
        //截图照片保存路径需要修改到相应的文件夹下
        currentShootSnapPath = App.getInstance().getPreviewMediaFolderPath() + currentShootSnapFolder + "/";
        FileUtil.createDir(currentShootSnapPath);
        currentLineTowerTaskData.setPreviewPhotoFolderPath(currentShootSnapPath);
        currentLineTowerTaskData.setCurrentPreviewPhotoFolder(currentShootSnapFolder);
        //存储当前任务名称
        if (currentLineTowerTaskData != null) {
            if (currentLineTowerTaskData.isOnLineTask()) {
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
                        photoFolderTaskInfo.setTaskName(currentLineTowerTaskData.getTaskName());
                        photoFolderTaskInfo.setTaskNo(currentLineTowerTaskData.getTask_no());
                        photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UNDOWNLOAD);
                        if (bindTaskInfo != null) {
                            photoFolderTaskInfo.setTaskMode(bindTaskInfo.getTask_mode());
                        }
                        FileUtil.writeToFileWithCreateDir(currentShootSnapPath + "taskInfo.json", JsonUtil.toJson(photoFolderTaskInfo));
                    }
                });
            }
            currentLineTowerTaskData.setWayPointFlyToTower(kuaiXunAINavigationDialog.isWayPointFlyToTower());
            if (!currentLineTowerTaskData.isWayPointFlyToTower()) {
                if (currentLineTowerTaskData.getLineNames() == null) {
                    List<String> lineList = new ArrayList<>();
                    lineList.add(kuaiXunAINavigationDialog.getLineName());
                    KuaiXunTaskManager.initTaskLineInfo(currentLineTowerTaskData, lineList);
                } else {
                    KuaiXunTaskManager.refreshTaskLineInfo(currentLineTowerTaskData, kuaiXunAINavigationDialog.getLineName());
                }
                SharedPreferencesUtil.setSpLastRecordSdLineName(MainActivity.this, kuaiXunAINavigationDialog.getLineName());
                currentLineTowerTaskData.setTower_no(towerName);
                currentLineTowerTaskData.setCurrentTowerNumber(kuaiXunAINavigationDialog.getFirstTowerNo());
                currentLineTowerTaskData.getTmpNavTpd().setTowerName(currentLineTowerTaskData.getTower_no());
                currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
            } else {
                if (currentLineTowerTaskData.getLineNames() == null) {
                    List<String> lineList = new ArrayList<>();
                    lineList.add(currentLineTowerTaskData.getParamLineTowerDataList().get(0).getLineName());
                    KuaiXunTaskManager.initTaskLineInfo(currentLineTowerTaskData, lineList);
                } else {
                    KuaiXunTaskManager.refreshTaskLineInfo(currentLineTowerTaskData, currentLineTowerTaskData.getParamLineTowerDataList().get(0).getLineName());
                }
                SharedPreferencesUtil.setSpLastRecordPdLineName(MainActivity.this, currentLineTowerTaskData.getParamLineTowerDataList().get(0).getLineName());
                currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getParamLineTowerDataList().get(0).getTowerName());
                currentLineTowerTaskData.getTmpNavTpd().setTowerName(currentLineTowerTaskData.getParamLineTowerDataList().get(0).getTowerName());
            }
            currentLineTowerTaskData.setTowerNoOrderIncreasing(kuaiXunAINavigationDialog.isOrderIncrease());
            currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().clear();
            currentLineTowerTaskData.resetExtraPointsInfo();
            KuaiXunNavHandler.getInstance().setAutoPilotUxCallback(new AutoPilotUxCallback() {
                @Override
                public void onLineNameChanged(String lineName) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshLineName(lineName);
                        }
                    });

                }

                @Override
                public void onTowerNameChanged(String towerName) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshTowerName(towerName);
                        }
                    });
                }

                @Override
                public void onStageChanged(String stageDes) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshNavStage(stageDes);
                        }
                    });
                }

                @Override
                public void onTowerShootChanged(String shoot) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshTowerShoot(shoot);
                        }
                    });
                }

                @Override
                public void notifyWaitFoundTowerConfirm() {

                }
            });
            aiNavInfoView.initInfoShow(currentLineTowerTaskData.getLineName(), currentLineTowerTaskData.getTmpNavTpd().getTowerName(), false);
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
            AiProvider.getINSTANCE().startKuaiXunAiPatrol(kuaiXunNavSetting, currentLineTowerTaskData);
        }
    }

    private void startPdTreeObstaclesAINavGo() {
        //填充线路信息
        boolean isWayPointFlyToTower = peiWangTreeObstaclesAINavigationDialog.isWayPointFlyToTower();
        currentLineTowerTaskData.setNextTowerDirectionAngle(-200);
        currentLineTowerTaskData.getLineTowerPhotoInfoList().clear();
        if (isWayPointFlyToTower && currentLineTowerTaskData.getTotalTaskTowerPointDataList().isEmpty()) {
            ai_navgoing = false;
            AiProvider.getINSTANCE().isAiNavGo = ai_navgoing;
            ToastUtils.setResultToToast("无可用杆塔数据，请检查！");
            return;
        }
        TowerPointData tempData;
        tempData = getNearestDataFromTowerPointDataList(currentLineTowerTaskData.getTotalTaskTowerPointDataList());
        currentLineTowerTaskData.setNearestTowerIndex(currentLineTowerTaskData.getTotalTaskTowerPointDataList().indexOf(tempData));
        final float safeAlt = peiWangTreeObstaclesAINavigationDialog.getSafeAlt();
        final float kpChosen = peiWangTreeObstaclesAINavigationDialog.getVelocityControlCoefficient();
        final Double lineMoveDirection = peiWangTreeObstaclesAINavigationDialog.getNextTowerDirection();
        need_thermal = peiWangTreeObstaclesAINavigationDialog.isPeiWangTowerNeedThermalPhoto();
        if (need_thermal) {
            Log.i(TAG_AI, "设置了红外参数44");
            AiriaCamera.setPhotoSaveType(true, LiveViewSourceCameraType.INFRARED_CAMERA);
            AiriaCamera.setThermalZoomRatios(1.0);
        } else {
            AiriaCamera.setPhotoSaveType(true);
        }
        AiriaCamera.Companion.resetZoom(1.5);
        PeiWangNavSetting peiWangNavSetting = new PeiWangNavSetting.Builder()
                .setDirectionFromFirstTowerToNext(lineMoveDirection)
                .setHeightToTowerTop(10)
                .setKp(kpChosen)
                .setTakeoffSafeRelativeAlt(safeAlt)
                .setCurrentSafeRelativeAlt(safeAlt)
                .setGroundAlt(peiWangTreeObstaclesAINavigationDialog.getGroundAlt())
                .setPeiWangShotDistance(peiWangTreeObstaclesAINavigationDialog.getPeiWangShotDistance())
                .setPeiwangShotMinRectScale(peiWangTreeObstaclesAINavigationDialog.getPeiwangShotMinRectScale())
                .setNeedShotOthers(peiWangTreeObstaclesAINavigationDialog.isPeiWangTowerNeedShotOthers())
                .setNeedThermalPhoto(peiWangTreeObstaclesAINavigationDialog.isPeiWangTowerNeedThermalPhoto())
                .setGimbalPitchForShootSide(peiWangTreeObstaclesAINavigationDialog.getGimbalPitchForShotFourSide())
                .setIsShotAboveTower(peiWangTreeObstaclesAINavigationDialog.isPeiWangShotAboveTower())
                .setDownObstacleDistance(peiWangTreeObstaclesAINavigationDialog.getDownObstacleDistance())
                .setPoleHeadMaxWidth(peiWangTreeObstaclesAINavigationDialog.getPoleHeadMaxWidth())
                .setNeedManualCollectTower(false)
                .setDis2Top(6)
                .create();
        currentPeiWangTaskShootCount = 0;
        tmpTaskFinishRecord = DbRecordUtil.queryTaskFinishRecord(currentLineTowerTaskData.getTask_no());
        FileUtil.printLongText(TAG_AI, "tmpTaskFinishRecord:" + GsonUtil.getJsonString(tmpTaskFinishRecord));
        if (tmpTaskFinishRecord == null) {
            tmpTaskFinishRecord = new TaskFinishRecord();
        }
        tmpTaskFinishRecord.needUpdateTaskDataList = true;
        tmpTaskFinishRecord.needUpdateUpload = true;
        tmpTaskFinishRecord.needUpdateDownload = true;
        List<TaskDataBean> taskDataBeans = tmpTaskFinishRecord.returnTaskDataBeanList();
        int lastTowerCount = 0;
        if (!taskDataBeans.isEmpty()) {
            lastTowerCount = taskDataBeans.get(taskDataBeans.size() - 1).getTowerIndexInTask() + 1;
        }
        Log.i(TAG_AI, "setLastPhotoIndexInTask:" + tmpTaskFinishRecord.returnTaskDataBeanList().size());
        currentLineTowerTaskData.setLastPhotoIndexInTask(tmpTaskFinishRecord.returnTaskDataBeanList().size());
        Log.i(TAG_AI, "setLastTowerIndexInTask:" + lastTowerCount);
        currentLineTowerTaskData.setLastTowerIndexInTask(lastTowerCount);
        tmpTaskFinishRecord.setFinished(false);
        tmpTaskFinishRecord.setCloudTask(currentLineTowerTaskData.isOnLineTask());
        currentPreviewImageTimeAndIndexData = new PreviewImageTimeAndIndexData(currentShootSnapFolder);
        //截图照片保存路径需要修改到相应的文件夹下
        currentShootSnapPath = App.getInstance().getPreviewMediaFolderPath()
                + currentShootSnapFolder + "/";
        FileUtil.createDir(currentShootSnapPath);
        currentLineTowerTaskData.setPreviewPhotoFolderPath(currentShootSnapPath);
        currentLineTowerTaskData.setCurrentPreviewPhotoFolder(currentShootSnapFolder);
        //存储当前任务名称
        if (currentLineTowerTaskData != null) {
            if (currentLineTowerTaskData.isOnLineTask()) {
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
                        photoFolderTaskInfo.setTaskName(currentLineTowerTaskData.getTaskName());
                        photoFolderTaskInfo.setTaskNo(currentLineTowerTaskData.getTask_no());
                        photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UNDOWNLOAD);
                        FileUtil.writeToFileWithCreateDir(currentShootSnapPath + "taskInfo.json", JsonUtil.toJson(photoFolderTaskInfo));
                    }
                });
            }
            currentLineTowerTaskData.setWayPointFlyToTower(peiWangTreeObstaclesAINavigationDialog.isWayPointFlyToTower());
            if (!currentLineTowerTaskData.isWayPointFlyToTower()) {
                if (currentLineTowerTaskData.getLineNames() == null) {
                    List<String> lineList = new ArrayList<>();
                    lineList.add(peiWangTreeObstaclesAINavigationDialog.getLineName());
                    PeiwangTaskManager.initTaskLineInfo(currentLineTowerTaskData, lineList);
                } else {
                    PeiwangTaskManager.refreshTaskLineInfo(currentLineTowerTaskData, peiWangTreeObstaclesAINavigationDialog.getLineName());
                }
                SharedPreferencesUtil.setSpLastRecordPdLineName(MainActivity.this, peiWangTreeObstaclesAINavigationDialog.getLineName());
                currentLineTowerTaskData.setCurrentTowerNumber(peiWangTreeObstaclesAINavigationDialog.getFirstTowerNo());
                currentLineTowerTaskData.getTmpNavTpd().setTowerName(peiWangTreeObstaclesAINavigationDialog.getTowerName());
                currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
            } else {
                if (currentLineTowerTaskData.getLineNames() == null) {
                    List<String> lineList = new ArrayList<>();
                    lineList.add(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(0).getLineName());
                    PeiwangTaskManager.initTaskLineInfo(currentLineTowerTaskData, lineList);
                } else {
                    PeiwangTaskManager.refreshTaskLineInfo(currentLineTowerTaskData, currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(0).getLineName());
                }
                SharedPreferencesUtil.setSpLastRecordPdLineName(MainActivity.this, currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(0).getLineName());
                currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get((int) peiWangTreeObstaclesAINavigationDialog.getFirstTowerNo()).getTowerName());
                currentLineTowerTaskData.getTmpNavTpd().setTowerName(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get((int) peiWangTreeObstaclesAINavigationDialog.getFirstTowerNo()).getTowerName());
                currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
                Log.d(TAG_AI, "setTowerName:" + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
            }
            currentLineTowerTaskData.setTowerNoOrderIncreasing(peiWangTreeObstaclesAINavigationDialog.isOrderIncrease());
            currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().clear();
            currentLineTowerTaskData.resetExtraPointsInfo();
            currentLineTowerTaskData.setPreTowerDirectionAngle(-200);
            PeiWangNavHandler.getInstance().setAutoPilotUxCallback(new AutoPilotUxCallback() {
                @Override
                public void onLineNameChanged(String lineName) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshLineName(lineName);
                            if (ai_navgoing) {
                                SharedPreferencesUtil.setSpSaveLinename(MainActivity.this, lineName);
                            }
                        }
                    });
                }

                @Override
                public void onTowerNameChanged(String towerName) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshTowerName(towerName);
                            if (ai_navgoing) {
                                SharedPreferencesUtil.setSpSaveTowername(MainActivity.this, towerName);
                            }
                        }
                    });
                }

                @Override
                public void onStageChanged(String stageDes) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshNavStage(stageDes);
                        }
                    });
                }

                @Override
                public void onTowerShootChanged(String shoot) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            aiNavInfoView.refreshTowerShoot(shoot);
                        }
                    });
                }

                @Override
                public void notifyWaitFoundTowerConfirm() {

                }
            });
            aiNavInfoView.initTreeObstaclesInfoShow(currentLineTowerTaskData.getLineName(), currentLineTowerTaskData.getTmpNavTpd().getTowerName());
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
            //启动自适应时设置暂停状态为false，以防上次暂停状态结束
            PeiWangNavHandler.getInstance().resetHandlerParam();
            AiProvider.getINSTANCE().startPeiWangAiPatrol(peiWangNavSetting, currentLineTowerTaskData);
        }
    }


    //获取离飞机最近的杆塔
    private TowerPointData getNearestDataFromTowerPointDataList(List<TowerPointData> list) {
        float distance = LocationUtils.distanceBetween(Float.parseFloat(list.get(0).getTowerLat()), Float.parseFloat(list.get(0).getTowerLon()),
                AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
        int index = 0;
        for (int i = 0; i < list.size(); i++) {
            if (LocationUtils.distanceBetween(Float.parseFloat(list.get(i).getTowerLat()), Float.parseFloat(list.get(i).getTowerLon()),
                    AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude) < distance) {
                distance = LocationUtils.distanceBetween(Float.parseFloat(list.get(i).getTowerLat()), Float.parseFloat(list.get(i).getTowerLon()),
                        AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
                Log.i(TAG, "getNearestData " + i + " distance: " + distance);
                index = i;
            }
        }
        return list.get(index);
    }

    /**
     * 点击仿真按钮
     */
    private void clickSimulateButton() {
        if (simulateOn == null || !simulateOn) {
            List<LineParamData.LineTowerData> lineTowerDataList = LineParamData.getInstance().getLineTowerDataList();
            if (lineTowerDataList.size() > 0) {
                String[] towerNames = new String[lineTowerDataList.size()];
                boolean[] chooseTowers = new boolean[lineTowerDataList.size()];
                for (int i = 0; i < lineTowerDataList.size(); i++) {
                    towerNames[i] = lineTowerDataList.get(i).getLineName() + lineTowerDataList.get(i).getTowerName();
                    chooseTowers[i] = false;
                }
                if (alert != null && alert.isShowing()) {
                    alert.dismiss();
                }
                alert = new AlertDialog.Builder(MainActivity.this)
                        .setTitle("选择你需要飞的杆塔")
                        .setMultiChoiceItems(towerNames, chooseTowers,
                                (dialog, which, isChecked) -> chooseTowers[which] = isChecked)
                        .setPositiveButton("选好了", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                List<LatLng> towerLocations = new ArrayList<>();
                                double latTotal = 0;
                                double lonTotal = 0;
                                for (int i = 0; i < chooseTowers.length; i++) {
                                    if (chooseTowers[i]) {
                                        towerLocations.add(new LatLng(Double.parseDouble(lineTowerDataList.get(i).getTowerLat()), Double.parseDouble(lineTowerDataList.get(i).getTowerLon())));
                                        latTotal += Double.parseDouble(lineTowerDataList.get(i).getTowerLat());
                                        lonTotal += Double.parseDouble(lineTowerDataList.get(i).getTowerLon());
                                    }
                                }
                                int towerSize = towerLocations.size();
                                if (towerSize == 0) {
//                                                    ToastUtils.setResultToToast("至少选择一个杆塔航迹");
                                    if (LocationUtils.getLocation() != null) {
                                        AiriaDroneController.INSTANCE.startSimulation(LocationUtils.getLocation().getLatitude(),
                                                LocationUtils.getLocation().getLongitude());
                                        tv_simulate.setSelected(true);
                                        mapWidget.updateDroneMarker(new LatLng(LocationUtils.getLocation().getLatitude(),
                                                LocationUtils.getLocation().getLongitude()), true);
                                        simulateOn = true;
                                        return;
                                    }
                                    if (mapWidget.getAMap().getMyLocation() != null) {
                                        AiriaDroneController.INSTANCE.startSimulation(mapWidget.getAMap().getMyLocation().getLatitude(),
                                                mapWidget.getAMap().getMyLocation().getLongitude());
                                        tv_simulate.setSelected(true);
                                        mapWidget.updateDroneMarker(new LatLng(mapWidget.getAMap().getMyLocation().getLatitude(),
                                                mapWidget.getAMap().getMyLocation().getLongitude()), true);
                                        simulateOn = true;
                                        return;
                                    }
                                }
                                AiriaDroneController.INSTANCE.startSimulation(latTotal / towerSize, lonTotal / towerSize);
                                mapWidget.updateDroneMarker(new LatLng(latTotal / towerSize, lonTotal / towerSize), true);
                                simulateOn = true;
                                tv_simulate.setSelected(true);
                            }
                        })
                        .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                tv_simulate.setSelected(false);
                            }
                        })
                        .setCancelable(false)
                        .setTitle("请选择要仿真飞行的杆塔航迹(可多选)").show();
            } else if (chosenTowerPointDatas != null && chosenTowerPointDatas.size() > 0) {
                String[] towerNames = new String[chosenTowerPointDatas.size()];
                boolean[] chooseTowers = new boolean[chosenTowerPointDatas.size()];
                for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                    towerNames[i] = chosenTowerPointDatas.get(i).getName();
                    chooseTowers[i] = false;
                }
                if (alert != null && alert.isShowing()) {
                    alert.dismiss();
                }
                alert = new AlertDialog.Builder(MainActivity.this)
                        .setTitle("选择你需要飞的杆塔")
                        .setMultiChoiceItems(towerNames, chooseTowers,
                                (dialog, which, isChecked) -> chooseTowers[which] = isChecked)
                        .setPositiveButton("选好了", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                List<LatLng> towerLocations = new ArrayList<>();
                                double latTotal = 0;
                                double lonTotal = 0;
                                for (int i = 0; i < chooseTowers.length; i++) {
                                    if (chooseTowers[i]) {
                                        towerLocations.add(chosenTowerPointDatas.get(i).getTowerLatLng());
                                        latTotal += chosenTowerPointDatas.get(i).getTowerLatLng().latitude;
                                        lonTotal += chosenTowerPointDatas.get(i).getTowerLatLng().longitude;
                                    }
                                }
                                int towerSize = towerLocations.size();
                                if (towerSize == 0) {
//                                                    ToastUtils.setResultToToast("至少选择一个杆塔航迹");
                                    if (LocationUtils.getLocation() != null) {
                                        AiriaDroneController.INSTANCE.startSimulation(LocationUtils.getLocation().getLatitude(),
                                                LocationUtils.getLocation().getLongitude());
                                        tv_simulate.setSelected(true);
                                        mapWidget.updateDroneMarker(new LatLng(LocationUtils.getLocation().getLatitude(),
                                                LocationUtils.getLocation().getLongitude()), true);
                                        simulateOn = true;
                                        return;
                                    }
                                    if (mapWidget.getAMap().getMyLocation() != null) {
                                        AiriaDroneController.INSTANCE.startSimulation(mapWidget.getAMap().getMyLocation().getLatitude(),
                                                mapWidget.getAMap().getMyLocation().getLongitude());
                                        tv_simulate.setSelected(true);
                                        mapWidget.updateDroneMarker(new LatLng(mapWidget.getAMap().getMyLocation().getLatitude(),
                                                mapWidget.getAMap().getMyLocation().getLongitude()), true);
                                        simulateOn = true;
                                        return;
                                    }
                                }
                                AiriaDroneController.INSTANCE.startSimulation(latTotal / towerSize, lonTotal / towerSize);
                                mapWidget.updateDroneMarker(new LatLng(latTotal / towerSize, lonTotal / towerSize), true);
                                simulateOn = true;
                                tv_simulate.setSelected(true);
                            }
                        })
                        .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                tv_simulate.setSelected(false);
                            }
                        })
                        .setCancelable(false)
                        .setTitle("请选择要仿真飞行的杆塔航迹(可多选)").show();
            } else {
                if (LocationUtils.getLocation() != null) {
                    AiriaDroneController.INSTANCE.startSimulation(LocationUtils.getLocation().getLatitude(),
                            LocationUtils.getLocation().getLongitude());
                    tv_simulate.setSelected(true);
                    mapWidget.updateDroneMarker(new LatLng(LocationUtils.getLocation().getLatitude(),
                            LocationUtils.getLocation().getLongitude()), true);
                    simulateOn = true;
                    return;
                }
                if (mapWidget.currentRemoteLatLng != null) {
                    AiriaDroneController.INSTANCE.startSimulation(mapWidget.currentRemoteLatLng.latitude,
                            mapWidget.currentRemoteLatLng.longitude);
                    tv_simulate.setSelected(true);
                    mapWidget.updateDroneMarker(new LatLng(mapWidget.currentRemoteLatLng.latitude,
                            mapWidget.currentRemoteLatLng.longitude), true);
                    simulateOn = true;
                    return;
                }
                ToastUtils.setResultToToast("未获取到设备位置或线路位置，无法仿真");
            }
        } else {
            tv_simulate.setSelected(false);
            AiriaDroneController.INSTANCE.stopSimulation();
            simulateOn = false;
            mapWidget.updateDroneMarker(new LatLng(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude), true);
        }
    }

    /**
     * 点击执行采帧相关操作
     */
    private void clickRecordFrame() {
        if (isRecordFrame) {
            tv_record_frame.setSelected(false);
            isRecordFrame = false;
            startOrStopRecordFrame(false);
        } else {
            tv_record_frame.setSelected(true);
            isRecordFrame = true;
            startOrStopRecordFrame(true);
        }
    }

    /**
     * 拍照前初始化照片存储路径和flag
     */
    public void initPhotoData() {
        if (currentLineTowerTaskData == null) {
            Log.i(TAG, "initPhotoData currentLineTowerTaskData null return");
            return;
        }
        currentLineTowerTaskData.resetDataFlag();
        if (SharedPreferencesUtil.getSpDefaultServerPort(this).contains("beta")) {
            gridLinePreviewPhotoPath = Environment.getExternalStorageDirectory().getPath()
                    + "/fczw/aipatrol/gridLinePhoto/preview-beta/" +
                    (TextUtils.isEmpty(currentLineTowerTaskData.getTask_no()) ?
                            "" : currentLineTowerTaskData.getTask_no() + "/");
            currentLineTowerTaskData
                    .setPhotoFolderPath(Environment.getExternalStorageDirectory().getPath()
                            + "/fczw/aipatrol/gridLinePhoto/original-beta/" +
                            (TextUtils.isEmpty(currentLineTowerTaskData.getTask_no()) ?
                                    "" : currentLineTowerTaskData.getTask_no() + "/"));
        } else {
            gridLinePreviewPhotoPath = Environment.getExternalStorageDirectory().getPath()
                    + "/fczw/aipatrol/gridLinePhoto/preview/" +
                    (TextUtils.isEmpty(currentLineTowerTaskData.getTask_no()) ?
                            "" : currentLineTowerTaskData.getTask_no() + "/");
            currentLineTowerTaskData
                    .setPhotoFolderPath(Environment.getExternalStorageDirectory().getPath()
                            + "/fczw/aipatrol/gridLinePhoto/original/" +
                            (TextUtils.isEmpty(currentLineTowerTaskData.getTask_no()) ?
                                    "" : currentLineTowerTaskData.getTask_no() + "/"));
        }
        currentLineTowerTaskData.setPreviewPhotoFolderPath(gridLinePreviewPhotoPath);
        gridLinePhotoEndTime = 0;
        refreshPhotoFlag(false);
        //存储当前任务名称
        if (currentLineTowerTaskData != null) {
            String taskName = currentLineTowerTaskData.getTaskName();
            PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
            photoFolderTaskInfo.setTaskName(taskName);
            photoFolderTaskInfo.setTaskNo(currentLineTowerTaskData.getTask_no());
            photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UNDOWNLOAD);
            FileUtil.writeToFileWithCreateDir(gridLinePreviewPhotoPath + "taskInfo.json", JsonUtil.toJson(photoFolderTaskInfo));
        }
    }

    /**
     * 刷新flag，重置或刷新塔全貌flag
     *
     * @param isWide
     */
    public void refreshPhotoFlag(boolean isWide) {
        if (isWide) {
            needAnZoomPhoto = false;
            needAnWidePhoto = true;
            needAnInfraPhoto = false;
            needAnSuperPhoto = false;
        } else {
            needAnZoomPhoto = false;
            needAnWidePhoto = false;
            needAnInfraPhoto = false;
            needAnSuperPhoto = false;
        }
    }

    /**
     * 退出基建任务刷新结束时间
     */
    public void exitJiJian() {
        gridLinePhotoEndTime = System.currentTimeMillis();
        ai_navgoing = false;
        AiProvider.getINSTANCE().isAiNavGo = ai_navgoing;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state;
                refreshMaicroWorkStateBtn();
                refreshNavInfo(false);
                refreshManualCollectTowerShow(null, false);
            }
        });
        ly_work_state.postDelayed(new Runnable() {
            @Override
            public void run() {
                setCanTouchTarget(false, null);
                clearTrackingView();
                dismissAINavDialog();
            }
        }, 2500);
        peiwangDirectionControl.post(() -> {
            peiwangDirectionControl.clearDirection();
        });
        //自适应巡检结束后，截图照片保存路径为默认路径
        currentShootSnapPath = App.getInstance().getRecordPointPhotoPreviewFolderPath();
    }

    public void showStopAiOptDialog(String title, String errorMsg, String msg, String neutral) {
        if (AiriaDroneStatus.getDroneStatus().goHomeState == GoHomeState.IDLE) {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (stopAiOptDialog != null && stopAiOptDialog.isShowing()) {
                        stopAiOptDialog.dismiss();
                    }
                    String stopTitle = "自适应巡检结束";
                    String stopMsg = "如果选择上升返航，请先确认无人机上方空域安全，上升返航期间不会撞线。\n否则，请选择手动接管，人工操控无人机安全返回";
                    if (!TextUtils.isEmpty(title)) {
                        stopTitle = title;
                    }
                    if (!TextUtils.isEmpty(msg)) {
                        stopMsg = msg;
                    }
                    stopAiOptDialog = new CustomOperationDarkDialog(MainActivity.this, (int) getResources().getDimension(R.dimen.uxsdk_500_dp), (int) getResources().getDimension(R.dimen.dp_400), stopTitle, errorMsg, stopMsg, "上升返航", "手动接管", neutral, new CustomOperationDarkDialog.onDialogButtonClickCallback() {
                        @Override
                        public void onPositiveClick() {
                            AiriaThreadPoolManager.execute(new Runnable() {
                                @Override
                                public void run() {
                                    AiriaFlightController.INSTANCE.startGoHome();
                                }
                            });
                        }

                        @Override
                        public void onNeutralClick() {
                            AiriaThreadPoolManager.execute(new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        AiProvider.getINSTANCE().goHomeByWp(currentLineTowerTaskData, 15);
                                    } catch (InterruptedException e) {
                                        AiProvider.getINSTANCE().onError(e.getMessage());
                                    }
                                }
                            });
                        }

                        @Override
                        public void onNegativeClick() {

                        }
                    });
                    stopAiOptDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                        @Override
                        public void onDismiss(DialogInterface dialog) {
                            refreshBtnVisible(false);
                        }
                    });
                    stopAiOptDialog.show();
                    refreshBtnVisible(true);
                }
            });
        }
    }

    private void addC2Listener() {
        AiriaDroneController.setDroneActionCallback(3, new DroneActionCallback() {
            @Override
            public void motorStart() {
                //ignore
            }

            @Override
            public void motorOff() {
                //ignore
            }

            @Override
            public void onCB1Down() {
                onC1ButtonBack();
            }

            @Override
            public void onCB2Down() {
                onC2ButtonBack();
            }

            @Override
            public void onCB3Down() {
                onC3ButtonBack();
            }

            @Override
            public void onPhotoVideoSwitch() {
            }
        });
    }

    private void removeC2Listener() {
        AiriaDroneController.setDroneActionCallback(3, null);
    }


    private final WaypointMissionCallback waypointMissionCallback = new WaypointMissionCallback() {
        @Override
        public void uploadProgressChange(int progress, int total) {
            Log.i(TAG, "waypointMissionCallback uploadProgressChange progress:" + progress + ";total:" + total);
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (missionCustomDialog != null && missionCustomDialog.isShowing()) {
                        missionCustomDialog.updateWaypointUploadProgress(progress, total);
                    }
                }
            });
        }

        @Override
        public void onMissionStart() {
            Log.i(TAG, "waypointMissionCallback onMissionStart");
            //弃用
        }

        @Override
        public void onRectifyTimeOn(int targetWaypointIndex, boolean fastModeEnable, boolean rectifyEnable, int pointHoverTime) {
            //留给辅助拍照处理的启动通知，第四个参数是留给辅助拍照的最多时间
            Log.i(TAG, "waypointMissionCallback onRectifyTimeOn targetWaypointIndex:" + targetWaypointIndex + ";fastModeEnable:" + fastModeEnable + ";rectifyEnable:" + rectifyEnable + ";pointHoverTime:" + pointHoverTime);
            //非急速模式、AE调测、效果对比时
            if ((!fastModeEnable || testAEResearch) && rectifyEnable) {
                pointHoverTimeForRectify = 0;
                wayPointKit.pauseMission(false);
            } else {
                Log.i(TAG, "航点 识别预留时间" + pointHoverTime);
                startRectify(pointHoverTime);
            }
        }

        @Override
        public void onMissionFinish(String des) {
            Log.i(TAG, "waypointMissionCallback onMissionFinish des:" + des);
            currentMissionId = "";
            isFaceRecognition = false;
            overPitch.set(false);
            overYaw.set(false);
            // TODO: 2022/6/8 需要解锁AE start
            if (fpvInteractionWidget != null) {
                fpvInteractionWidget.setLockAEAuto(false);
            }
            // TODO: 2022/6/8 需要解锁AE end
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    AiriaCamera.setAELockEnable(false);
                }
            });
            isInRecordingScreen.set(false);
//            missionEndTime = System.currentTimeMillis();
            String snapShootPath = currentShootSnapPath;
            // 航点任务结束后，截图照片保存路径为默认路径
            currentShootSnapPath = App.getInstance().getRecordPointPhotoPreviewFolderPath();
            if (inCloudTask) {
                isCheckingMissionProgress = true;
            } else {
                isCheckingMissionProgress = false;
            }
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        Thread.sleep(6000);
                    } catch (InterruptedException e) {
                        isCheckingMissionProgress = false;
                        Thread.currentThread().interrupt();
                        return;
                    }

                    //航点任务进度更新处理
                    if (inCloudTask) {
                        if (!finishTaskDataBeanList.isEmpty()) {
                            for (int i = 0; i < chosenTowerPointDatas.size(); i++) {
                                for (PointSimpleData pointSimpleData : chosenTowerPointDatas.get(i).getWayPointList()) {
                                    for (TaskDataBean taskDataBean : finishTaskDataBeanList) {
                                        if (pointSimpleData.getMediaName().equals(taskDataBean.getMediaName())) {
                                            pointSimpleData.setShoot(false);
                                        }
                                    }
                                }
                                if (chosenTowerPointDatas.get(i).getPhotoCount() == 0) {
                                    for (TowerPointData bindTower : bindTaskInfo.getTowerPointDataList()) {
                                        if (bindTower.getName().equals(chosenTowerPointDatas.get(i).getName())) {
                                            bindTower.setFinished(true);
                                        }
                                    }
                                    Log.i(TAG, chosenTowerPointDatas.get(i).getName() + "已完成，移除");
                                    chosenTowerPointDatas.remove(i);
                                    i--;
                                }
                            }
                        }
                        isCheckingMissionProgress = false;
                    }
                }
            });
            if (bindTaskInfo != null) {
                maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_BACK.state;
            } else {
                tv_load_waypoints.setSelected(false);
                maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state;
            }
            refreshMaicroWorkStateBtn();
            /*releaseTongDaoAlarmView();*/
            if (auto_rtl) {
                Log.d(TAG, "自动返航");
            } else if (!testDetour) {
                // TODO: 2022/7/29 后续需要调整下弹框判定逻辑
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        refreshNavInfo(false);
                        if (alert != null && alert.isShowing()) {
                            alert.dismiss();
                        }

                        alert = new AlertDialog.Builder(MainActivity.this)
                                .setTitle("航点任务已结束")
                                .setMessage("如果选择上升返航，请先确认无人机上方空域安全，上升返航期间不会撞线。\n否则，请选择手动接管，人工操控无人机安全返回")
                                .setPositiveButton("上升返航", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        AiriaFlightController.INSTANCE.startGoHome();
                                    }
                                })
                                .setNegativeButton("手动接管", null)
                                .show();
                    }
                });
            } else {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        refreshNavInfo(false);
                        if ((!isDetouring.get()) || (isDetouring.get() && !isWpFinish2Detouring)) {
                            //在绕障过程中不显示，不在绕障过程中就显示结束弹窗
                            if (alert != null && alert.isShowing()) {
                                alert.dismiss();
                            }
                            alert = new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("航点任务已结束")
                                    .setMessage("如果选择上升返航，请先确认无人机上方空域安全，上升返航期间不会撞线。\n否则，请选择手动接管，人工操控无人机安全返回")
                                    .setPositiveButton("上升返航", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface dialog, int which) {
                                            AiriaFlightController.INSTANCE.startGoHome();
                                        }
                                    })
                                    .setNegativeButton("手动接管", null)
                                    .show();
                        }

                    }
                });
            }
        }

        @Override
        public void onCommandFail(String error) {
            Log.i(TAG, "waypointMissionCallback onCommandFail error:" + error);
            ToastUtils.setResultToToast(error);
        }

        @Override
        public void onLoadSucceed() {
            Log.i(TAG, "waypointMissionCallback onLoadSucceed");
            currentMissionId = "";
//            if (!missionNotAllowed) {
//                wayPointKit.startMission(DateOrTimeFormatUtil
//                        .getDateAndSecondTmp(System.currentTimeMillis()));
//            }
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    AiriaMediaManager.getInstance().pauseDownloadPhoto();
                }
            });
        }

        @Override
        public void onUploadSucceed(String missionId) {
            Log.i(TAG, "waypointMissionCallback onUploadSucceed missionId:" + missionId);
            currentMissionId = missionId;
            missionNotAllowed = false;
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    missionCustomDialog.updateTitle("航点上传完成");
                }
            });
        }

        @Override
        public void onReadyForStart() {
            Log.i(TAG, "waypointMissionCallback onReadyForStart missionNotAllowed:" + missionNotAllowed);
            if (!missionNotAllowed) {
                missionCustomDialog.showMissionStartPanel();
            }
            if (testDetour && isWpDetouring) {
                if (!missionNotAllowed) {
                    wayPointKit.startMission(currentMissionId);
                }
                isWpDetouring = false;
            }
        }

        @Override
        public void onStartSucceed() {
            Log.i(TAG, "waypointMissionCallback onStartSucceed");
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (missionCustomDialog != null && missionCustomDialog.isShowing()) {
                        missionCustomDialog.updateWaypointUploadProgress(0, 10);
                        missionCustomDialog.dismiss();
                    }
                    maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state;
                    refreshMaicroWorkStateBtn();
                    aiNavInfoView.initWaypointInfoShow(wpChosenTowerPointDatas.get(0).getLineName(), wpChosenTowerPointDatas.get(0).getTowerName());
                    refreshNavInfo(true);
                }
            });

            missionStartTime = System.currentTimeMillis();
            missionEndTime = 0;
            if (record_video && isInRecordingScreen.compareAndSet(false, true)) {
                BitmapUtil.createRecordDir(isPd);
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        Log.i(TAG, "开始采集数据");
                        while (!isFinishing() && !isDestroyed() && isInRecordingScreen.get()) {
                            BitmapUtil.saveRecordBitmap(primaryFpvWidget.getBitmap(width, height));
                            try {
                                Thread.sleep(500);
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                                break;
                            }
                        }
                        Log.i(TAG, "停止采集数据");
                        isInRecordingScreen.set(false);
                    }
                });
            }
            // TODO: 2022/6/8 需要锁AE
            if (fpvInteractionWidget != null && ai_ae_enable) {
                fpvInteractionWidget.setLockAEAuto(true);
                fpvInteractionWidget.recordCurrentEv();
            }
            if (focusExposureSwitchWidget != null) {
                focusExposureSwitchWidget.changeToSpot();
            }

            if (testDetour) {
                startDetourWatching(4000, 330);
            }
            try {
                if (ai_ae_enable) {
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            //云台纠正
                            AiriaCamera.Companion.rotateGimbal(null,
                                    (float) -AiriaDroneStatus.getDroneStatus().gimbalYawRelative,
                                    true);
//                            AiriaCamera.Companion.setMF();

                            //自动对画面中央对焦
                            AiriaCamera.Companion.setAFC();
                            try {
                                Thread.sleep(1000);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                return;
                            }

                            //回到最小焦距，视角范围最大
                            AiriaCamera.Companion.resetZoom(2);
                            try {
                                Thread.sleep(4000);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                return;
                            }

                            if (chosenPoints != null && chosenPoints.size() > 0 && chosenPoints.get(0).getShoot()) {
                                wayPointKit.clickFirstPointSpotTarget();
                            } else {
                                setSimulateClickCenter(primaryFpvWidget, 0.6f);
                            }
                        }
                    });
                } else {
                    AiriaCamera.Companion.setAFC();
//                    AiriaCamera.Companion.setAELockEnable(false);
//                    AiriaCamera.Companion.setMeteringMode(SettingsDefinitions.MeteringMode.CENTER);
                }
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Thread.sleep(5000);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                        while (AiriaDroneStatus.getDroneStatus().armed && !isFinishing() && !isDestroyed()) {
                            try {
                                Thread.sleep(800);
                                Log.d(TAG, " watch arm ");
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                                break;
                            }
                        }
                        if (!AiriaDroneStatus.getDroneStatus().armed || !AiriaDroneStatus.getDroneStatus().onFlying) {
                            Log.d(TAG, " not arm ");
                            missionEndTime = System.currentTimeMillis();
                        }
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }


            //预览图根目录下创建本次任务的文件夹用于存放本次任务拍照截图
            String timeFolder = DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis());
            currentShootSnapFolder = timeFolder;
            currentTaskShootCount = 0;
            currentPreviewImageTimeAndIndexData = null;
            if (!inCloudTask) {
                tmpTaskFinishRecord = new TaskFinishRecord();
                if (tmpTaskFinishRecord != null) {
                    //这里需要注意：只有在本地航线飞行时，才会将不存在的任务工单号TaskNO置为与保存的预览图文件夹同名的timeFolder，方便数据处理时查询TaskFinishRecord。
                    tmpTaskFinishRecord.setTaskId(0L);
                    tmpTaskFinishRecord.setTaskNO(timeFolder);
                    tmpTaskFinishRecord.setFinished(false);
                    tmpTaskFinishRecord.setCloudTask(false);
                    for (TaskDataBean taskDataBean : totalTaskDataBean) {
                        if (!TextUtils.isEmpty(taskDataBean.getFolderPath()) &&
                                !taskDataBean.getFolderPath().contains("mediaFolder")) {
                            taskDataBean.setFolderPath(
                                    App.getInstance().getMediaFolderPath() + currentShootSnapFolder + taskDataBean.getFolderPath());
                        }
                    }
                    tmpTaskFinishRecord.updateTotalTaskDataList(totalTaskDataBean);
                }
            } else {

                currentPreviewImageTimeAndIndexData = new PreviewImageTimeAndIndexData(timeFolder);
            }

            //对于航点任务，截图照片保存路径需要修改到相应的文件夹下
            currentShootSnapPath = App.getInstance().getPreviewMediaFolderPath()
                    + currentShootSnapFolder + "/";
            FileUtil.createDir(currentShootSnapPath);

            //存储当前任务名称
            if (bindTaskInfo != null) {
                String taskName = bindTaskInfo.getTask_name();
                PhotoFolderTaskInfo photoFolderTaskInfo = new PhotoFolderTaskInfo();
                photoFolderTaskInfo.setTaskName(taskName);
                photoFolderTaskInfo.setTaskNo(bindTaskInfo.getTaskNO());
                photoFolderTaskInfo.setTaskStatus(PhotoFolderTaskInfo.TaskStatus.UNDOWNLOAD);
                photoFolderTaskInfo.setTaskMode(bindTaskInfo.getTask_mode());
                FileUtil.writeToFileWithCreateDir(currentShootSnapPath + "taskInfo.json", JsonUtil.toJson(photoFolderTaskInfo));
            }
            if (isTongDaoTask) {
                currentTongDaoAlarmTmpFolderPath = App.getInstance().getPreviewMediaFolderPath() + bindTaskInfo.getTask_name() + "(" + DateOrTimeFormatUtil.getTimeNameTmp7(System.currentTimeMillis()) + ")" + "/";
                FileUtil.createDir(currentTongDaoAlarmTmpFolderPath);
            }

        }

        @Override
        public void onPauseSucceed() {
            Log.i(TAG, "waypointMissionCallback onPauseSucceed");
            if (wayPointKit.isRectifyEnable() && testAEResearch) {
                Log.i(TAG, "航线任务被暂停11");
                pausedTime = System.currentTimeMillis();
                Log.i(CheckClient.getRRTT(), "任务暂停，进行纠偏" + pausedTime);
                Log.d(TAG, "onExecutionUpdate:  暂停完成");
                if (!isFaceRecognition) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            clickRecognition();
                        }
                    });
                }
            }
            if (AiriaDroneStatus.getDroneStatus().isRemoteChangedFromP) {
                Log.i(TAG, "航线任务被暂停22");
                wayPointKit.stopMission(currentMissionId);
                AiriaDroneStatus.copyIsRemoteChangedFromP(false);
            } else {
                Log.i(TAG, "航线任务被暂停33");
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.mission_pause, false);
                        maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state;
                        refreshMaicroWorkStateBtn();
                    }
                });
            }


        }

        @Override
        public void onResumeSucceed() {
            Log.i(TAG, "waypointMissionCallback onResumeSucceed");
            pausedTime = 0;
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.mission_resume, false);
                    maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state;
                    refreshMaicroWorkStateBtn();
                }
            });
        }

        @Override
        public void onStopSucceed() {
            Log.i(TAG, "waypointMissionCallback onStopSucceed");
        }
    };


    private void startOrStopRecordFrame(boolean b) {
        if (b) {
            if (isInRecordingScreen.compareAndSet(false, true)) {
                BitmapUtil.createRecordDir(isPd);
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        frameCount = BitmapUtil.getFrameCount();
                        Log.i(TAG, "开始采集数据" + frameCount);
                        while (!isFinishing() && !isDestroyed() && isInRecordingScreen.get()) {
                            BitmapUtil.saveRecordBitmap(primaryFpvWidget.getBitmap(width, height));
                            frameCount++;
                            try {
                                Thread.sleep(500);
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                                break;
                            }
                        }
                        Log.i(TAG, "停止采集数据");
                        isInRecordingScreen.set(false);
                    }
                });
            }
        } else {
            isInRecordingScreen.set(false);
        }
    }

    //将当前预览照片信息保存到photoInfo.json文件中
    private void savePhotoInfo(String snapShoot) {
        for (LineTowerPhotoInfo lineTowerPhotoInfo : lineTowerPhotoInfoList) {
            for (String towerId : lineTowerPhotoInfo.getTowerIds()) {
                for (TaskDataBean taskDataBean : totalTaskDataBean) {
                    if (taskDataBean.getMediaName().contains(lineTowerPhotoInfo.getLineName()) &&
                            taskDataBean.getMediaName().contains(towerId)) {
                        // 增加预览图目录过滤：过滤断点续飞前已巡检点位的预览图
                        if (taskDataBean.getPreviewFileShortPath() != null && !taskDataBean.getPreviewFileShortPath().isEmpty()
                                && !taskDataBean.getPreviewFileShortPath().get(0).startsWith(currentShootSnapFolder)) {
                            Log.i(TAG, "savePhotoInfo()：过滤预览图=" + GsonUtil.getJsonString(taskDataBean.getPreviewFileShortPath()));
                            continue;
                        }
                        List<String> previewFileShortPathList = taskDataBean.getPreviewFileShortPath();
                        if (previewFileShortPathList == null || previewFileShortPathList.isEmpty()) {
                            continue;
                        }
                        if (lineTowerPhotoInfo.getTowerPreviewMap().get(towerId) == null) {
                            lineTowerPhotoInfo.getTowerPreviewMap().put(towerId, taskDataBean.getPreviewFileShortPath());
                        } else {
                            for (String previewFileShortPath : previewFileShortPathList) {
                                if (!lineTowerPhotoInfo.getTowerPreviewMap().get(towerId).contains(previewFileShortPath)) {
                                    lineTowerPhotoInfo.getTowerPreviewMap().get(towerId).add(previewFileShortPath);
                                }
                            }
                        }
                    }
                }
            }
        }
        FileUtil.writeToFileWithCreateDir(snapShoot + "photoInfo.json", GsonUtil.getJsonString(lineTowerPhotoInfoList));
//        lineTowerPhotoInfoList.clear();
    }

    public Bitmap getAircraftCameraBitmap(int width, int height) {
        if (primaryFpvWidget == null) {
            return null;
        }
        return primaryFpvWidget.getBitmap(width, height);
    }

    private long mLstBackPressHitTime = -1L;

    @Override
    public void onBackPressed() {
        if (WayPointKit.Companion.isInMission()) {
            if (alert != null && alert.isShowing()) {
                alert.dismiss();
            }
            alert = new AlertDialog.Builder(MainActivity.this)
                    .setTitle("正在执行任务中，退出页面将停止任务")
                    .setPositiveButton("确认", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            wayPointKit.stopMission(currentMissionId);
                            MainActivity.super.onBackPressed();
                        }
                    })
                    .setNegativeButton("取消", null)
                    .setCancelable(true)
                    .show();
        } else {
            if (ai_navgoing) {
                ToastUtils.setResultToToast("请先停止任务");
                return;
            }
            long crtTime = System.currentTimeMillis();
            if (crtTime - mLstBackPressHitTime < 2000) {
                super.onBackPressed();
            } else {
                mLstBackPressHitTime = crtTime;
                ToastUtils.setResultToToast("请再次滑动以返回");
            }
        }
    }

    // 按下返回物理按键返回设置当前时间
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
                if (event.getDeviceId() == 8) {
                    mLstBackPressHitTime = System.currentTimeMillis();
                }
                break;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void onC2ButtonBack() {
        Log.i(TAG, "onC2ButtonBack");
        if (aiTowerRecordDialog != null && aiTowerRecordDialog.isShowing()) {
            aiTowerRecordDialog.tv_positive.performClick();
            return;
        }
        boolean ignoreC2 = true;
        if (ignoreC2) {
            return;
        }
        pointRecorder.recordNormalPoint(this, isNotInSimulation());
        //在ai导航中时，按下c2键来添加安全点
        if (ai_navgoing && isPd /* aiNavigationDialog != null && aiNavigationDialog.getMode() == 0*/
                && currentLineTowerTaskData != null
                && (PeiWangNavHandler.getInstance().isFlyToTower() || PeiWangNavHandler.getInstance().isManualAddPointStage()) && !PeiWangNavHandler.getInstance().isAddPoint() && !PeiWangNavHandler.getInstance().isManualCollectTowerStage()) {
            PeiWangNavHandler.getInstance().setAddPoint(true);
            PointSimpleData pointSimpleData = getCurrentPointSimpleData();
            if (pointSimpleData == null) {
                PeiWangNavHandler.getInstance().setAddPoint(false);
                return;
            }
            pointSimpleData.setDevicePartName("安全点");
            pointSimpleData.setShoot(false);
            pointSimpleData.setCameraSource("");
            pointSimpleData.setManualAdd(true);
            if (PeiWangNavHandler.getInstance().isFlyToTower()) {
                alert = new AlertDialog.Builder(MainActivity.this)
                        .setTitle("请选择安全点添加杆塔")
                        .setSingleChoiceItems(new String[]{"上一级塔", "下一级塔"},
                                0, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        PeiWangNavHandler.getInstance().setAddPoint(false);
                                        alert.dismiss();
                                        if (which == 0) {
                                            Log.i(TAG_AI, "安全点 AI补点操作 上基杆塔");
                                            //第一个塔，没有上一级塔
                                            if (currentLineTowerTaskData.getTowerCount() == 0) {
                                                Log.i(TAG_AI, "安全点 AI补点操作 第一个塔，没有上一级塔!");
                                                ToastUtils.setResultToToast("第一个塔，没有上一级塔!");
                                                return;
                                            }
                                            currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData);
                                        } else {
                                            Log.i(TAG_AI, "安全点 AI补点操作 下基杆塔");
                                            currentLineTowerTaskData.getNextTowerExtraPoints().add(pointSimpleData);
                                        }
                                    }
                                })
                        .setNegativeButton("取消", (dialogInterface, i) -> {
                            PeiWangNavHandler.getInstance().setAddPoint(false);
                            alert.dismiss();
                        })
                        .show();
                alert.setCancelable(false);
            } else {
                PeiWangNavHandler.getInstance().setAddPoint(false);
                Log.i(TAG_AI, "安全点 AI补点操作 上基杆塔");
                //第一个塔，没有上一级塔
                if (currentLineTowerTaskData.getTowerCount() == 0) {
                    Log.i(TAG_AI, "安全点 AI补点操作 第一个塔，没有上一级塔!");
                    ToastUtils.setResultToToast("第一个塔，没有上一级塔!");
                    return;
                }
                currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData);
            }
        }
    }

    private void onC3ButtonBack() {
        Log.i(TAG, "onC3ButtonBack");
        //采点中并且为点位全采，按C3键可结束当前采塔
        if (PointRecorder.getInstance().isInRecordMode() && PointRecorder.getInstance().pointRecordMode() == 1) {
            ly_work_state.performClick();
        }

    }

    private void onC1ButtonBack() {
        Log.i(TAG, "onC1ButtonBack");
        if (aiTowerRecordDialog != null && aiTowerRecordDialog.isShowing()) {
            aiTowerRecordDialog.tv_negative.performClick();
        }
    }

    private PointSimpleData getCurrentPointSimpleData() {
        AiriaDroneStatus airiaDroneStatus = AiriaDroneStatus.getCopyDroneStatus();
        if (!airiaDroneStatus.onFlying) {
            AudioPlayer.playMaicroVoice(MainActivity.this, MaicroVoice.no_record_on_ground, false);
            return null;
        }
        PointSimpleData pointSimpleData = new PointSimpleData();
        pointSimpleData.setLat(airiaDroneStatus.latitude);
        pointSimpleData.setLon(airiaDroneStatus.longitude);
        pointSimpleData.setRtkPositionSolution(AiriaDroneStatus.getDroneStatus().rtkPositionSolution.name());
        if (isNotInSimulation() && airiaDroneStatus.absolutAlt != null) {
            pointSimpleData.setAlt(airiaDroneStatus.absolutAlt);
            ToastUtils.setResultToToast("记录了海拔高度:" + pointSimpleData.getAlt());
        } else {
            pointSimpleData.setAlt(airiaDroneStatus.relativeAlt);
            ToastUtils.setResultToToast("记录了起飞高度:" + pointSimpleData.getAlt());
        }

        pointSimpleData.setGimbalPitch(airiaDroneStatus.gimbalPitch);
        double tmpAngle = airiaDroneStatus.aircraftYaw +
                airiaDroneStatus.gimbalYawRelative;
        if (tmpAngle > 180) {
            tmpAngle = (tmpAngle - 360);
        } else if (tmpAngle < -180) {
            tmpAngle = tmpAngle + 360;
        }
        pointSimpleData.setHead(tmpAngle);
        pointSimpleData.setMediaName("");
        pointSimpleData.setFocalLength(AiriaCamera.Companion.getFocalLength());
        pointSimpleData.setCameraSource(airiaDroneStatus.cameraVideoStreamSourceType.name());
        return pointSimpleData;
    }

    private void initSettings(Bundle savedInstanceState) {
        mFlightWidget = findViewById(R.id.widget_flight);
        mFlightWidget.setOnClickListener(this);

        mRemoteWidget = findViewById(R.id.widget_remote);
        mRemoteWidget.setOnClickListener(this);

        mVideoWidget = findViewById(R.id.widget_video);
        mVideoWidget.setOnClickListener(this);

        mBatteryWidget = findViewById(R.id.widget_battery);
        mBatteryWidget.setOnClickListener(this);

        mBtnSettings = findViewById(R.id.btn_settings);
        mBtnSettings.setOnClickListener(this);

        mBtnSettingsClose = findViewById(R.id.btn_setting_close);
        mBtnSettingsClose.setOnClickListener(this);

        mLySettings = findViewById(R.id.ly_settings);
        mLySettings.setVisibility(View.INVISIBLE);
        mSettingsName = findViewById(R.id.tvSettingName);
        mBtnFlightMode = findViewById(R.id.btn_flight_mode);
        mBtnFlightMode.setOnClickListener(this);
        gpsSignalWidget = findViewById(R.id.widget_gps_singal);
//        if (gpsSignalWidget != null) {
//            gpsSignalWidget.setOnClickListener(new View.OnClickListener() {
//                @Override
//                public void onClick(View v) {
//                    if (rtkStatusPanel == null) {
//                        return;
//                    }
//                    if (rtkStatusPanel.getVisibility() == View.GONE) {
//                        rtkStatusPanel.setVisibility(View.VISIBLE);
//                    } else {
//                        rtkStatusPanel.setVisibility(View.GONE);
//                    }
//                }
//            });
//        }

        mBtnVision = findViewById(R.id.btn_vision);
        mBtnVision.setOnClickListener(this);

        mBtnRemote = findViewById(R.id.btn_remote);
        mBtnRemote.setOnClickListener(this);

        mBtnHD = findViewById(R.id.btn_hd);
        mBtnHD.setOnClickListener(this);

        mBtnSmartBattery = findViewById(R.id.btn_battery);
        mBtnSmartBattery.setOnClickListener(this);

        mBtnGimbal = findViewById(R.id.btn_gimbal);
        mBtnGimbal.setOnClickListener(this);

        mBtnRTK = findViewById(R.id.btn_rtk);
        mBtnRTK.setOnClickListener(this);

        mBtnGeneralSettings = findViewById(R.id.btn_general_settings);
        mBtnGeneralSettings.setOnClickListener(this);

        mBtnBack = findViewById(R.id.btnBack);
        mBtnBack.setOnClickListener(this);


        mFlightSettingsFragment = new FlightSettingsFragment();
        mVisionSettingsFragment = new VisionSettingsFragment();
        mRemoteSettingsFragment = new RemoteSettingsFragment();
        mHDSettingsFragment = new HDSettingsFragment();
        mBatterySettingsFragment = new BatterySettingsFragment();
        mGimbalSettingsFragment = new GimbalSettingsFragment();
        mRTKSettingsFragment = new RtkMenuFragment();
        mRtkMaicroFragment = new RtkMaicroFragment();
        mGeneralSettingsFragment = new GeneralSettingsFragment();
        mLiveStreamSettingsFragment = new LiveStreamSettingsFragment();

        mSettingFragmentList = new ArrayList<>();

        if (AiriaDroneController.isAircraftConnect() && AiriaAircraft.supportRtk()) {
            findViewById(R.id.ly_btn_rtk).setVisibility(View.VISIBLE);
        } else {
            findViewById(R.id.ly_btn_rtk).setVisibility(View.GONE);
        }
    }

    public void setSettingsBtnFilter(ImageView imageView) {
        mBtnFlightMode.setColorFilter(null);
        mBtnVision.setColorFilter(null);
        mBtnRemote.setColorFilter(null);
        mBtnHD.setColorFilter(null);
        mBtnSmartBattery.setColorFilter(null);
        mBtnGimbal.setColorFilter(null);
        mBtnRTK.setColorFilter(null);
        mBtnGeneralSettings.setColorFilter(null);
        imageView.setColorFilter(getResources().getColor(R.color.blue));
    }

    private void moveSettingsPanel() {
        Log.i(TAG, "moveSettingsPanel before mIsSettingsPanelOpen :" + mIsSettingsPanelOpen + " ;getWidth :" +
                mLySettings.getWidth());
        if (mLySettings.getVisibility() != View.VISIBLE) {
            mLySettings.setVisibility(View.VISIBLE);
            mIsSettingsPanelOpen = true;
        } else {
            mLySettings.setVisibility(View.INVISIBLE);
            mIsSettingsPanelOpen = false;
        }
    }

    private void onSettingsBack() {
        if (!TextUtils.isEmpty(mSettingsName.getText()) && mIsSettingsPanelOpen) {
            if (mSettingsName.getText().toString().equals("关于") || mSettingsName.getText().equals("单位设置")
                    || mSettingsName.getText().equals("灯光设置") || mSettingsName.getText().equals("直播设置") ||
                    mSettingsName.getText().equals("设备名称")) {
                mBtnBack.setVisibility(View.GONE);
                mSettingsName.setText("通用设置");
                setSettingsBtnFilter(mBtnGeneralSettings);
                showSettingFragment(mGeneralSettingsFragment);
            }

            if (mSettingsName.getText().toString().equals("摇杆模式") ||
                    mSettingsName.getText().toString().equals("遥控器自定义按键")) {
                mBtnBack.setVisibility(View.GONE);
                mSettingsName.setText("遥控器设置");
                setSettingsBtnFilter(mBtnRemote);
                showSettingFragment(mRemoteSettingsFragment);
            }

            if (mSettingsName.getText().toString().equals("传感器状态")) {
                mBtnBack.setVisibility(View.GONE);
                mSettingsName.setText("飞控参数设置");
                setSettingsBtnFilter(mBtnRemote);
                showSettingFragment(mFlightSettingsFragment);
            }

            if (mSettingsName.getText().toString().equals("RTMP直播") ||
                    mSettingsName.getText().toString().equals("GB28181配置信息")) {
                mSettingsName.setText("直播设置");
                setSettingsBtnFilter(mBtnRemote);
                showSettingFragment(mLiveStreamSettingsFragment);
            }

            if (mSettingsName.getText().toString().equals("感知避障设置")) {
                mBtnBack.setVisibility(View.GONE);
                setSettingsBtnFilter(mBtnVision);
                showSettingFragment(mVisionSettingsFragment);
            }
            if (bindTaskInfo == null && App.isPdNoPopDemo) {
                setAllBtnGone();
            }
        }
    }

    public void refreshRecordPointState(boolean isRecord, int state) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        rectify(isRecord);
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                maicroWorkState = state;
                refreshMaicroWorkStateBtn();
                tv_record_point.setSelected(isRecord);
                /*if (!isRecord) {
                    mapWidget.releaseMarkers();
                    mapWidget.releaseAddMarkerLine();
                }*/
            }
        });
    }

    /**
     * 刷新任务按钮状态
     * <p>
     * 0 --- 点击执行任务开始
     * 1 --- 点击执行任务结束
     * 2 --- 点击执行返回首页
     * 3 --- 无任务时进入飞控不在任何流程的状态
     * 4 --- 航点模式点击暂停飞行，采点模式点位全采时点击结束当前杆塔采点
     * 5 --- 航点模式点击继续飞行，采点模式点位全采时点击继续采下一基杆塔
     * 6 --- 地图选塔飞行
     */
    public void refreshMaicroWorkStateBtn() {
        Log.i(TAG, "refreshMaicroWorkStateBtn :" + maicroWorkState);
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                ly_work_state.setEnabled(true);
                ly_work_state.setClickable(true);
                if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_IDLE.state || maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_MAP.state) {
                    ly_work_state.setBackground(getDrawable(R.mipmap.bg_btn_green));
                    iv_work_state.setBackground(getDrawable(R.mipmap.icon_ai_green));
                    if (bindTaskInfo != null) {
                        tv_work_state.setText("开始执行任务！");
                        if (bindTaskInfo.getTaskStatus() == 1) {
                            tv_work_state.setText("继续执行任务！");
                        }
                    } else {
                        if (tv_record_point.isSelected()) {
                            tv_work_state.setText("开始采点！");
                        } else if (tv_ai_nav_go.isSelected()) {
                            tv_work_state.setText("开始巡检！");
                        } else if (tv_load_waypoints.isSelected()) {
                            tv_work_state.setText("开始飞行！");
                        }
                    }
                } else if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_FINISH.state) {
                    ly_work_state.setBackground(getDrawable(R.mipmap.bg_btn_blue));
                    iv_work_state.setBackground(getDrawable(R.mipmap.icon_ai_blue));
                    if (bindTaskInfo != null) {
                        tv_work_state.setText("结束任务！");
                    } else {
                        if (tv_record_point.isSelected()) {
                            tv_work_state.setText("结束采点！");
                        } else if (tv_ai_nav_go.isSelected()) {
                            tv_work_state.setText("结束自适应巡检！");
                        } else if (tv_load_waypoints.isSelected()) {
                            tv_work_state.setText("结束飞行！");
                        }
                    }
                } else if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_BACK.state) {
                    ly_work_state.setBackground(getDrawable(R.mipmap.bg_btn_blue));
                    iv_work_state.setBackground(getDrawable(R.mipmap.icon_ai_blue));
                    tv_work_state.setText("返回任务列表");
                } else if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state) {
                    ly_work_state.setBackground(getDrawable(R.mipmap.bg_btn_grey));
                    iv_work_state.setBackground(getDrawable(R.mipmap.icon_ai_gray));
                    tv_work_state.setText("开始飞行！");
                    ly_work_state.setEnabled(false);
                    ly_work_state.setClickable(false);
                } else if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state) {
                    ly_work_state.setBackground(getDrawable(R.mipmap.bg_btn_orange));
                    iv_work_state.setBackground(getDrawable(R.mipmap.icon_ai_orange));
                    /*if (WayPointKit.Companion.isInMission()) {*/
                    tv_work_state.setText("暂停飞行！");
                    /*}*/
                    if (PointRecorder.getInstance().isInRecordMode()) {
                        tv_work_state.setText("结束当前采塔！");
                    } else if (ai_navgoing) {
                        tv_work_state.setText("结束当前巡检！");
                    }
                } else if (maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state) {
                    ly_work_state.setBackground(getDrawable(R.mipmap.bg_btn_green));
                    iv_work_state.setBackground(getDrawable(R.mipmap.icon_ai_green));
                    if (WayPointKit.Companion.isInMission()) {
                        tv_work_state.setText("继续飞行！");
                    }
                    if ("结束当前采塔！".equals(tv_work_state.getText().toString().trim()) || "继续采塔！".equals(tv_work_state.getText().toString().trim()) || "结束采点！".equals(tv_work_state.getText().toString().trim())) {
                        tv_work_state.setText("继续采塔！");
                    }
                    if ("结束当前巡检！".equals(tv_work_state.getText().toString().trim()) || "继续巡检！".equals(tv_work_state.getText().toString().trim())) {
                        tv_work_state.setText("继续巡检！");
                    }
                }
            }
        });
    }

    public void refreshBtnVisible(boolean isHide) {
        if (isHide) {
            //lensControlWidget.setVisibility(View.GONE);
            ly_info.setVisibility(View.GONE);
            //tv_simulate.setVisibility(View.GONE);
            tv_target_recognition.setVisibility(View.GONE);
            tv_load_waypoints.setVisibility(View.GONE);
            tv_record_frame.setVisibility(View.GONE);
            tv_record_point.setVisibility(View.GONE);
            tv_record_point_cloud.setVisibility(View.GONE);
            tv_record_bag.setVisibility(View.GONE);
            tv_ai_nav_go.setVisibility(View.GONE);
            tv_live_stream.setVisibility(View.GONE);
        } else {
            if (isMapMini) {
                /*ly_info.setVisibility(View.VISIBLE);*/
                if (bindTaskInfo == null) {
                    //tv_load_waypoints.setVisibility(View.VISIBLE);
                    if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {

                    }
                    tv_record_point.setVisibility(View.VISIBLE);
                    tv_record_point_cloud.setVisibility(View.VISIBLE);
                    tv_record_bag.setVisibility(View.VISIBLE);
                    tv_ai_nav_go.setVisibility(View.VISIBLE);
                }
                //tv_simulate.setVisibility(BuildConfig.DEBUG ? View.VISIBLE : View.GONE);
                //tv_target_recognition.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? View.VISIBLE : View.GONE);
                tv_target_recognition.setVisibility(View.GONE);
                //tv_record_frame.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? View.VISIBLE : View.GONE);
                lensControlWidget.setVisibility(View.VISIBLE);
                tv_live_stream.setVisibility(SharedPreferencesUtil.getIsActivePushStream(this) ? View.VISIBLE : View.GONE);
            }
            if (bindTaskInfo == null && App.isPdNoPopDemo) {
                setAllBtnGone();
            }
        }
        horizontalSituationIndicatorWidget.setVisibility(View.VISIBLE);
        aiNavInfoView.setVisibility(View.GONE);
        aiTowerInfoView.setVisibility(View.GONE);
    }

    public void showTowerShotStrategyDialog(LineTowerTaskData lineTowerTaskData, PeiWangNavSetting peiWangNavSetting, TowerAttrBean towerAttrBean) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Log.i(TAG, "显示杆塔确认弹窗");
                aiNavInfoView.setVisibility(View.GONE);
                horizontalSituationIndicatorWidget.setVisibility(View.GONE);
                aiTowerInfoView.setVisibility(View.VISIBLE);
                aiTowerInfoView.initInfoShow(lineTowerTaskData, towerAttrBean, peiWangNavSetting);
                if (checkTowerNameDialog != null && checkTowerNameDialog.isShowing()) {
                    checkTowerNameDialog.dismiss();
                }
                aiTowerInfoView.setOnActionListener(new AITowerInfoView.actionListener() {
                    @Override
                    public void onClick() {
                        checkTowerNameDialog = new CheckTowerNameDialog(MainActivity.this, lineTowerTaskData, new onDialogButtonClickCallback() {
                            @Override
                            public void onPositiveClick() {
                                aiTowerInfoView.refreshTowerInfo(lineTowerTaskData);
                                aiTowerInfoView.resetTimeoutTimer();
                            }

                            @Override
                            public void onNegativeClick() {
                                aiTowerInfoView.resetTimeoutTimer();
                            }
                        });
                        checkTowerNameDialog.show();
                    }

                    @Override
                    public void endCheck() {
                        if (checkTowerNameDialog != null && checkTowerNameDialog.isShowing()) {
                            Log.i(TAG, "CheckTowerNameDialog正在显示，不执行endCheck");
                            return;
                        }
                        MapData.can_add_marker = true;
                        TowerShotStrategy towerShotStrategy;
                        if (peiWangNavSetting.isShotAboveTower()) {
                            towerShotStrategy = TowerShotStrategy.get6pTowerShotStrategy(aiTowerInfoView.getTowerName(), aiTowerInfoView.getLineName(), 1, false, true, aiTowerInfoView.shootSixRight(), aiTowerInfoView.shootSixFront(), aiTowerInfoView.shootSixLeft(), aiTowerInfoView.shootSixBack(), aiTowerInfoView.shootSixDevice(), aiTowerInfoView.shootSixTowerNo(), aiTowerInfoView.shootSixTongdao(), -27, aiTowerInfoView.getAttribute_types(), aiTowerInfoView.getTowerType(), 1, null, aiTowerInfoView.getNextTowerName());
                        } else {
                            towerShotStrategy = TowerShotStrategy.get7PTowerShotStrategy(aiTowerInfoView.getTowerName(), aiTowerInfoView.getLineName(), 1, false, true, aiTowerInfoView.shootSevenHead(), aiTowerInfoView.shootSevenPanorama(), aiTowerInfoView.shootSevenLeft(), aiTowerInfoView.shootSevenRight(), false, false, false, false, aiTowerInfoView.getAttribute_types(), aiTowerInfoView.getTowerType(), 3, -15, aiTowerInfoView.shootSevenDevice(), aiTowerInfoView.shootSevenTowerNo(), 2, aiTowerInfoView.getNextTowerName());
                        }
                        towerShotStrategy.downHeightForNo = 2.0;
                        towerShotStrategy.gambalPitchForNo = -60;
                        towerShotStrategy.noSideDistance = 4.0;
                        towerShotStrategy.noShootSide = new int[]{0, 1, 0, 0, 1, 0};
                        towerShotStrategy.noStrategy = 1;
                        towerShotStrategy.deviceGimbalPitch = -40;
                        AiProvider.getINSTANCE().setCurrentTowerShotStrategy(towerShotStrategy);
                        Log.i(TAG, "超过10秒未点击，自动确认");
                        aiTowerInfoView.cleanup();
                        aiNavInfoView.setVisibility(View.VISIBLE);
                        aiTowerInfoView.setVisibility(View.GONE);
                        horizontalSituationIndicatorWidget.setVisibility(View.VISIBLE);
                    }
                });
                /*if (aiTowerRecordDialog != null && aiTowerRecordDialog.isShowing()) {
                    aiTowerRecordDialog.dismiss();
                }
                aiTowerRecordDialog = new AiTowerRecordDialog(MainActivity.this,
                        CustomDialog.ratioOfWidth(0.45F), CustomDialog.ratioOfHeight(1F), lineTowerTaskData, peiWangNavSetting, new onDialogButtonClickCallback() {
                    @Override
                    public void onPositiveClick() {
                        Log.i("地图操作", "确认");
                        MapData.can_add_marker = true;
                        if (peiWangNavSetting.isShotAboveTower()) {
                            TowerShotStrategy towerShotStrategy = TowerShotStrategy.getTowerShotStrategy(
                                    aiTowerRecordDialog.getTowerName(),
                                    aiTowerRecordDialog.getLineName(),
                                    aiTowerRecordDialog.getTower_side_shoot_count(),
                                    false,
                                    aiTowerRecordDialog.isAllowDown(),
                                    aiTowerRecordDialog.isAllowSurroundRight(),
                                    aiTowerRecordDialog.isAllowSurroundFront(),
                                    aiTowerRecordDialog.isAllowSurroundLeft(),
                                    aiTowerRecordDialog.isAllowSurroundBack(),
                                    aiTowerRecordDialog.isAllowShootBianYaQi(),
                                    aiTowerRecordDialog.isAllowShootTowerNo(),
                                    aiTowerRecordDialog.isAllowShootNextTower(),
                                    aiTowerRecordDialog.getShootNextTowerPitch(),
                                    aiTowerRecordDialog.getAttribute_types(),
                                    aiTowerRecordDialog.getTowerType(),
                                    aiTowerRecordDialog.getFlyDirection(),
                                    aiTowerRecordDialog.getWpFilePathList(),
                                    aiTowerRecordDialog.getChannelTowerName());
                            towerShotStrategy.downHeightForNo = aiTowerRecordDialog.downHeightForNo();
                            towerShotStrategy.gambalPitchForNo = aiTowerRecordDialog.gambalPitchForNo();
                            towerShotStrategy.noSideDistance = aiTowerRecordDialog.noSideDistance();
                            towerShotStrategy.noShootSide = aiTowerRecordDialog.getNOShootSide();
                            towerShotStrategy.noStrategy = aiTowerRecordDialog.getNoStrategy();
                            towerShotStrategy.deviceGimbalPitch = aiTowerRecordDialog.getDeviceGimbalPitch();
                            AiProvider.getINSTANCE().setCurrentTowerShotStrategy(towerShotStrategy
                            );
                        } else {
                            TowerShotStrategy towerShotStrategy = TowerShotStrategy.getTowerShotStrategy(
                                    aiTowerRecordDialog.getTowerName(),
                                    aiTowerRecordDialog.getLineName(),
                                    aiTowerRecordDialog.getTower_side_shoot_count(),
                                    false,
                                    aiTowerRecordDialog.isAllowDown(),
                                    aiTowerRecordDialog.isAllowSurroundLeftFront(),
                                    aiTowerRecordDialog.isAllowSurroundRightBack(),
                                    aiTowerRecordDialog.isAllowSurroundRightFront(),
                                    aiTowerRecordDialog.isAllowSurroundLeftBack(),
                                    aiTowerRecordDialog.getAttribute_types(),
                                    aiTowerRecordDialog.getTowerType(),
                                    aiTowerRecordDialog.getShootKeypointDownDistance(),
                                    aiTowerRecordDialog.getShootKeypointPitch(),
                                    aiTowerRecordDialog.isAllowShootBianYaQi(),
                                    aiTowerRecordDialog.isAllowShootTowerNo(),
                                    aiTowerRecordDialog.isAllowFlyDownShootKeyPoint(), -1,
                                    null);
                            towerShotStrategy.downHeightForNo = aiTowerRecordDialog.downHeightForNo();
                            towerShotStrategy.gambalPitchForNo = aiTowerRecordDialog.gambalPitchForNo();
                            towerShotStrategy.noSideDistance = aiTowerRecordDialog.noSideDistance();
                            towerShotStrategy.noShootSide = aiTowerRecordDialog.getNOShootSide();
                            towerShotStrategy.noStrategy = aiTowerRecordDialog.getNoStrategy();
                            towerShotStrategy.deviceGimbalPitch = aiTowerRecordDialog.getDeviceGimbalPitch();
                            AiProvider.getINSTANCE().setCurrentTowerShotStrategy(towerShotStrategy
                            );
                        }

                    }

                    @Override
                    public void onNegativeClick() {
                        Log.i("地图操作", "放弃");
                        MapData.can_add_marker = false;
                        if (peiWangNavSetting.isShotAboveTower()) {
                            TowerShotStrategy towerShotStrategy = TowerShotStrategy.getTowerShotStrategy(lineTowerTaskData.getTmpNavTpd().getTowerName(), lineTowerTaskData.getLineName(), 1, true,
                                    false, false, false, false, false, false, false, false, -27, aiTowerRecordDialog.getAttribute_types(),
                                    aiTowerRecordDialog.getTowerType(), -1, null, lineTowerTaskData.getTmpNavTpd().getChannelTowerName());
                            towerShotStrategy.downHeightForNo = aiTowerRecordDialog.downHeightForNo();
                            towerShotStrategy.gambalPitchForNo = aiTowerRecordDialog.gambalPitchForNo();
                            towerShotStrategy.noSideDistance = aiTowerRecordDialog.noSideDistance();
                            towerShotStrategy.noShootSide = aiTowerRecordDialog.getNOShootSide();
                            towerShotStrategy.noStrategy = aiTowerRecordDialog.getNoStrategy();
                            towerShotStrategy.deviceGimbalPitch = aiTowerRecordDialog.getDeviceGimbalPitch();
                            AiProvider.getINSTANCE()
                                    .setCurrentTowerShotStrategy(towerShotStrategy);
                        } else {
                            TowerShotStrategy towerShotStrategy = TowerShotStrategy.getTowerShotStrategy(
                                    lineTowerTaskData.getTmpNavTpd().getTowerName(), lineTowerTaskData.getLineName(), 1, true, false, false, false, false, false, aiTowerRecordDialog.getAttribute_types(),
                                    aiTowerRecordDialog.getTowerType(), aiTowerRecordDialog.getShootKeypointDownDistance(), aiTowerRecordDialog.getShootKeypointPitch(), aiTowerRecordDialog.isAllowShootBianYaQi(), aiTowerRecordDialog.isAllowShootTowerNo(), false, -1, null);
                            towerShotStrategy.downHeightForNo = aiTowerRecordDialog.downHeightForNo();
                            towerShotStrategy.gambalPitchForNo = aiTowerRecordDialog.gambalPitchForNo();
                            towerShotStrategy.noSideDistance = aiTowerRecordDialog.noSideDistance();
                            towerShotStrategy.noShootSide = aiTowerRecordDialog.getNOShootSide();
                            towerShotStrategy.noStrategy = aiTowerRecordDialog.getNoStrategy();
                            towerShotStrategy.deviceGimbalPitch = aiTowerRecordDialog.getDeviceGimbalPitch();

                            AiProvider.getINSTANCE().setCurrentTowerShotStrategy(towerShotStrategy);
                        }
                    }

                });
                aiTowerRecordDialog.updateTowerAttr(towerAttrBean);
                aiTowerRecordDialog.show();
                aiTowerRecordDialog.setOnDismissListener(dialog -> refreshNavGoView(false));
                refreshNavGoView(true);*/
            }
        });
    }

    public void showDownToShootSheBeiDialog(PeiWangNavSetting peiWangNavSetting) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (downToShootSheBeiDialog != null && downToShootSheBeiDialog.isShowing()) {
                    downToShootSheBeiDialog.dismiss();
                }
                downToShootSheBeiDialog = new DownToShootSheBeiDialog(MainActivity.this,
                        CustomDialog.ratioOfWidth(0.7F), CustomDialog.ratioOfHeight(0.3F), new onDialogButtonClickCallback() {
                    @Override
                    public void onPositiveClick() {
                        Log.i(TAG, "塔上设备拍照策略已确定 1 ");
                        peiWangNavSetting.setDownToShootSheBei(1);
                    }

                    @Override
                    public void onNegativeClick() {
                        Log.i(TAG, "塔上设备拍照策略已确定 0 ");
                        peiWangNavSetting.setDownToShootSheBei(0);
                    }

                });
                downToShootSheBeiDialog.show();

            }
        });
    }

    public void showManualAddPointConfirmDialog(PeiWangNavSetting peiWangNavSetting) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (downToShootSheBeiDialog != null && downToShootSheBeiDialog.isShowing()) {
                    downToShootSheBeiDialog.dismiss();
                }
                downToShootSheBeiDialog = new DownToShootSheBeiDialog(MainActivity.this,
                        CustomDialog.ratioOfWidth(0.7F), CustomDialog.ratioOfHeight(0.3F), new onDialogButtonClickCallback() {
                    @Override
                    public void onPositiveClick() {
                        Log.i(TAG, "手动补拍策略已确定 1 ");
                        peiWangNavSetting.setManualAddPoint(1);
                    }

                    @Override
                    public void onNegativeClick() {
                        Log.i(TAG, "手动补拍策略已确定 0 ");
                        peiWangNavSetting.setManualAddPoint(0);
                    }

                });
                downToShootSheBeiDialog.updateContent("手动补拍确认", "是否允许手动补拍", "手动补拍", "取消补拍");
                downToShootSheBeiDialog.show();

            }
        });
    }

    /**
     * 开始和结束人工采塔确认框
     *
     * @param isStart
     */
    public void showManualCollectTowerConfirmDialog(boolean isStart) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (downToShootSheBeiDialog != null && downToShootSheBeiDialog.isShowing()) {
                    downToShootSheBeiDialog.dismiss();
                }
                downToShootSheBeiDialog = new DownToShootSheBeiDialog(MainActivity.this,
                        CustomDialog.ratioOfWidth(0.7F), CustomDialog.ratioOfHeight(0.3F), new onDialogButtonClickCallback() {
                    @Override
                    public void onPositiveClick() {
                        Log.i(TAG, (isStart ? "开始" : "结束") + "人工采塔确认");
                        PeiWangNavHandler.getInstance().setManualCollectTowerStage(isStart);
                        tv_manual_collect_tower.setText((isStart ? "结束" : "开始") + "人工采塔");
                        aiNavInfoView.refreshInfoShow(isStart);
                        if (isStart) {
                            PeiwangTaskManager.updateTowerInCloud(currentLineTowerTaskData);
//                            recordAllPeiWangTask();改到MainActivity 中的onNewPhoto保存
                        }
                        tv_record_point.performClick();
                        if (isStart) {
                            //直接进入采集
                            ly_work_state.performClick();
                        }
                        PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerName(currentLineTowerTaskData.getTower_no());
                    }

                    @Override
                    public void onNegativeClick() {
                        Log.i(TAG, (isStart ? "开始" : "结束") + "人工采塔取消");
                        PeiWangNavHandler.getInstance().setManualCollectTowerStage(!isStart);
                    }

                });
                downToShootSheBeiDialog.updateContent("人工采塔确认", "请确认是否" + (isStart ? "开始" : "结束") + "人工采塔阶段", "是", "否");
                downToShootSheBeiDialog.setCancelable(false);
                downToShootSheBeiDialog.show();

            }
        });
    }

    private void updateMultiLineData() {
        List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList = currentLineTowerTaskData.getPeiWangLineAndTowerPatchList();
        if (currentLineTowerTaskData.isUpdateNextTower()) {
            if (peiWangLineAndTowerPatchList.size() == 1) {
                peiWangLineAndTowerPatchList.get(0).lineName = currentLineTowerTaskData.getLineName();
                peiWangLineAndTowerPatchList.get(0).towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
                PeiwangTaskManager.saveLinePatch(peiWangLineAndTowerPatchList);
            }
        } else {
            if (peiWangLineAndTowerPatchList.size() > 1) {
                for (int i = 0; i < peiWangLineAndTowerPatchList.size(); i++) {
                    PeiWangLineAndTowerPatch patch = peiWangLineAndTowerPatchList.get(i);
                    if (!patch.enable) {
                        Log.w(TAG, "计算下一基塔的名称，舍弃了" + patch.lineName);
                        continue;
                    }
                    int step = patch.increaseTowerNo ? 1 : -1;
                    long currentTowerNumber = LineTowerTaskData.getCurrentTowerStepNumber(patch.towerName);
                    currentTowerNumber = currentTowerNumber == -99 ? -99 : currentTowerNumber + step;
                    patch.towerName = LineTowerTaskData.getTpdTowerName(patch.towerName, currentTowerNumber);
                }
                PeiwangTaskManager.saveLinePatch(peiWangLineAndTowerPatchList);
            }
            currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
            currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
            if (peiWangLineAndTowerPatchList.size() > 1) {
                currentLineTowerTaskData.getTmpNavTpd().setLineName(peiWangLineAndTowerPatchList.get(0).lineName);
                currentLineTowerTaskData.getTmpNavTpd().setTowerName(peiWangLineAndTowerPatchList.get(0).towerName);
            } else {
                LineTowerTaskData.setNextTowerName(currentLineTowerTaskData.getTower_no(), currentLineTowerTaskData);
                if (peiWangLineAndTowerPatchList.size() == 1) {
                    peiWangLineAndTowerPatchList.get(0).lineName = currentLineTowerTaskData.getLineName();
                    peiWangLineAndTowerPatchList.get(0).towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
                    PeiwangTaskManager.saveLinePatch(peiWangLineAndTowerPatchList);
                }
            }
            currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
        }
        currentLineTowerTaskData.setUpdateNextTower(true);
        FileUtil.printLongText(TAG, "5 maicroWorkState :" + GsonUtil.getJsonString(currentLineTowerTaskData));
    }

    public void showKuaiXunTowerShotStrategyDialog(String towerOriginalName) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (kuaiXunSideShotSettingDialog != null && kuaiXunSideShotSettingDialog.isShowing()) {
                    kuaiXunSideShotSettingDialog.dismiss();
                }
                kuaiXunSideShotSettingDialog = new KuaiXunSideShotSettingDialog(MainActivity.this,
                        CustomDialog.ratioOfWidth(0.8F), CustomDialog.ratioOfHeight(0.8F), towerOriginalName, new onDialogButtonClickCallback() {
                    @Override
                    public void onPositiveClick() {
                        AiProvider.getINSTANCE().setCurrentTowerSideShootStrategy(kuaiXunSideShotSettingDialog.getKuaiXunTowerSideShootSetting());
                    }

                    @Override
                    public void onNegativeClick() {
                        AiProvider.getINSTANCE().setCurrentTowerSideShootStrategy(kuaiXunSideShotSettingDialog.getKuaiXunTowerSideShootSetting());
                    }
                });
                kuaiXunSideShotSettingDialog.show();

            }
        });
    }

    public void dismissAINavDialog() {
        if (peiwangTowerConfirmDialog != null && peiwangTowerConfirmDialog.isShowing()) {
            peiwangTowerConfirmDialog.dismiss();
        }
        if (peiWangAINavigationDialog != null && peiWangAINavigationDialog.isShowing()) {
            peiWangAINavigationDialog.dismiss();
        }

        if (aiTowerRecordDialog != null && aiTowerRecordDialog.isShowing()) {
            aiTowerRecordDialog.dismiss();
        }

        if (downToShootSheBeiDialog != null && downToShootSheBeiDialog.isShowing()) {
            downToShootSheBeiDialog.dismiss();
        }

        if (chooseDirectionDialog != null && chooseDirectionDialog.isShowing()) {
            chooseDirectionDialog.dismiss();
        }

        if (kuaiXunAINavigationDialog != null && kuaiXunAINavigationDialog.isShowing()) {
            kuaiXunAINavigationDialog.dismiss();
        }

        if (kuaiXunSideShotSettingDialog != null && kuaiXunSideShotSettingDialog.isShowing()) {
            kuaiXunSideShotSettingDialog.dismiss();
        }

        if (jiJianAINavigationDialog != null && jiJianAINavigationDialog.isShowing()) {
            jiJianAINavigationDialog.dismiss();
        }
        if (checkTowerNameDialog != null && checkTowerNameDialog.isShowing()) {
            checkTowerNameDialog.dismiss();
        }
        if (aiTowerInfoView != null) {
            aiTowerInfoView.cleanup();
        }
    }

    /**
     * Android10屏蔽自动填充功能
     */
    private void disableAutoFill() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Log.i(TAG, "屏蔽自动填充");
            getWindow().getDecorView().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
    }

    public void refreshNavInfo(boolean isShow) {
        Log.i(TAG, "refreshNavInfo :" + isShow);
        if (isShow) {
            aiNavInfoView.setVisibility(View.VISIBLE);
            //tv_simulate.setVisibility(View.GONE);
            tv_load_waypoints.setVisibility(View.GONE);
            tv_record_frame.setVisibility(View.GONE);
            tv_record_point.setVisibility(View.GONE);
            tv_record_point_cloud.setVisibility(View.GONE);
            tv_record_bag.setVisibility(View.GONE);
            tv_ai_nav_go.setVisibility(View.GONE);
            tv_target_recognition.setVisibility(View.GONE);
            tv_live_stream.setVisibility(View.GONE);
            //lensControlWidget.setVisibility(View.GONE);
        } else {
            aiNavInfoView.setVisibility(View.GONE);
            aiTowerInfoView.setVisibility(View.GONE);
            tv_ai_nav_go_pause.setVisibility(View.GONE);
            iv_info_expand.setVisibility(View.GONE);
            lensControlWidget.setVisibility(View.VISIBLE);
            if (BuildConfig.DEBUG) {
                //tv_simulate.setVisibility(View.VISIBLE);
            }
            //tv_record_frame.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? View.VISIBLE : View.GONE);
            //tv_target_recognition.setVisibility((BuildConfig.DEBUG || isRecordFrameTestUser) ? View.VISIBLE : View.GONE);
            tv_target_recognition.setVisibility(View.GONE);
            if (bindTaskInfo == null) {
                //tv_load_waypoints.setVisibility(View.VISIBLE);
                if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {

                }
                tv_record_point.setVisibility(View.VISIBLE);
                tv_record_point_cloud.setVisibility(View.VISIBLE);
                tv_record_bag.setVisibility(View.VISIBLE);
                tv_ai_nav_go.setVisibility(View.VISIBLE);
            }
            tv_live_stream.setVisibility(SharedPreferencesUtil.getIsActivePushStream(this) ? View.VISIBLE : View.GONE);
        }
        horizontalSituationIndicatorWidget.setVisibility(View.VISIBLE);
    }

    //获取离飞机最近的杆塔
    private LineParamData.LineTowerData getNearestData(List<LineParamData.LineTowerData> list) {
        float distance = LocationUtils.distanceBetween(Float.parseFloat(list.get(0).getTowerLat()), Float.parseFloat(list.get(0).getTowerLon()),
                AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
        int index = 0;
        for (int i = 0; i < list.size(); i++) {
            if (LocationUtils.distanceBetween(Float.parseFloat(list.get(i).getTowerLat()), Float.parseFloat(list.get(i).getTowerLon()),
                    AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude) < distance) {
                distance = LocationUtils.distanceBetween(Float.parseFloat(list.get(i).getTowerLat()), Float.parseFloat(list.get(i).getTowerLon()),
                        AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
                Log.i(TAG, "getNearestData " + i + " distance: " + distance);
                index = i;
            }
        }
        return list.get(index);
    }

    public void refreshNavGoView(boolean isDialogShow) {
        isNavGoDialogShow = isDialogShow;
        lensControlWidget.setVisibility(/*isDialogShow ? View.GONE : */View.VISIBLE);
        ly_work_state.setVisibility(/*isDialogShow ? View.GONE : */View.VISIBLE);
        if (isDialogShow) {
            if (aiNavInfoView.getVisibility() == View.VISIBLE) {
                aiNavInfoView.setVisibility(View.INVISIBLE);
            }
            if (iv_info_expand.getVisibility() == View.VISIBLE) {
                iv_info_expand.setVisibility(View.INVISIBLE);
            }
        } else {
            if (aiNavInfoView.getVisibility() == View.INVISIBLE) {
                aiNavInfoView.setVisibility(View.VISIBLE);
            }
            if (iv_info_expand.getVisibility() == View.INVISIBLE) {
                iv_info_expand.setVisibility(View.VISIBLE);
            }
        }
        if (bindTaskInfo == null && App.isPdNoPopDemo) {
            setAllBtnGone();
        }
    }
}