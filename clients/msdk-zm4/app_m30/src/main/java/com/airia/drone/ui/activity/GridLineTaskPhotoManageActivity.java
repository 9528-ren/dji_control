package com.airia.drone.ui.activity;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.callback.TaskDataCallback;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaMediaManager;
import com.airia.drone.ui.adapter.PhotoListAdapter;
import com.airia.drone.ui.dialog.LoadingDialog;
import com.airia.drone.ui.dialog.PhotoDownloadDialog;
import com.airia.photo.PRT;
import com.fczw.aipatrol.data.ImageFolderData;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.SuperResolutionDataBean;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.db.TaskFinishRecord;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

public class GridLineTaskPhotoManageActivity extends BaseActivity {

    private String grindLineFolderPath = Environment.getExternalStorageDirectory().getPath()
            + "/fczw/aipatrol/gridLinePhoto/preview/";
    private final String grindLineFolderPath_beta = Environment.getExternalStorageDirectory().getPath()
            + "/fczw/aipatrol/gridLinePhoto/preview-beta/";
    private LoadingDialog loadingDialog;
    private final AtomicBoolean isUpdatingFile = new AtomicBoolean(false);
    private TextView tv_task_photo_manage_back;
    private Button btn_select;
    private RecyclerView rcv_photo_list;
    private PhotoListAdapter photoListAdapter;
    private PhotoDownloadDialog photoDownloadDialog;
    private TaskDataCallback taskDataCallback = new TaskDataCallback() {
        @Override
        public void downloadProgress(final int downloadedCount, int totalCount) {
            GridLineTaskPhotoManageActivity.this.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
                        photoDownloadDialog.updateDownloadProgress(downloadedCount, totalCount);
                    }
                }
            });
        }

        @Override
        public void downloadSpeed(float size, float downloadSpeed) {
            GridLineTaskPhotoManageActivity.this.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
                        photoDownloadDialog.updateDownloadSpeed(size, downloadSpeed);
                    }
                }
            });
        }

        @Override
        public void uploadProgress(int uploadedCount, int totalCount) {
            GridLineTaskPhotoManageActivity.this.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
                        photoDownloadDialog.updateUploadProgress(uploadedCount, totalCount);
                    }
                }
            });
        }

        @Override
        public void onSingleFileDownload(String mediaName, String mediaFolderPath) {

        }

        @Override
        public void onSingleFileDownloadWithTaskData(String mediaName, String mediaFolderPath, TaskDataBean taskDataBean) {

        }
    };
    private ExecutorService executorService;
    private boolean isDownloadingFile = false;
    private final AtomicBoolean isDownloading = new AtomicBoolean(false);
    private int needHandlePhotoSize = 0;
    private static final String TAG = "Patrol@JiJian@GridLineTaskPhotoManageActivity";
    private String insertSDCardRootPath = "";  //外置 SD 卡路径根目录
    private File mDCIMFile;
    private AlertDialog alert;
    private boolean isReadFromSDCard = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (SharedPreferencesUtil.getSpDefaultServerPort(this).contains("beta")) {
            grindLineFolderPath = grindLineFolderPath_beta;
        }
        setContentView(R.layout.activity_task_photo_manage);
        tv_task_photo_manage_back = findViewById(R.id.tv_task_photo_manage_back);
        tv_task_photo_manage_back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBackPressed();
            }
        });

        insertSDCardRootPath = FileUtil.getStoragePath(this, true);  //获取 可以插拔的 sd 卡  路径
        if (insertSDCardRootPath != null) {
            File file = new File(insertSDCardRootPath);

            Log.i(TAG, " 插入的SD卡访问路径： " + insertSDCardRootPath + ",canRead=" + file.canRead() + ",canWrite=" + file.canWrite());
            File[] files = file.listFiles();
            if (files != null) {
                for (int i = 0; i < files.length; i++) {
                    Log.i(TAG, "插入的SD卡下子文件详情： 序号" + i + " ,name=" + files[i].getName() +
                            ",type=" + (files[i].isDirectory() ? "文件夹" + Arrays.toString(files[i].list()) : "文件"));
                    if (files[i].getName().contains("DCIM")) {
                        mDCIMFile = files[i];
                    }
                }
            }
        }

        btn_select = findViewById(R.id.btn_task_photo_manage_select);
        btn_select.setOnClickListener(v -> {
            if (isDownloading.compareAndSet(false, true)) {
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (photoListAdapter != null && !photoListAdapter.isNoneSelect()) {
                            List<ImageFolderData> imageFolderDataList = photoListAdapter
                                    .getSelectedImageFolderDataList();
                            int count = 0;
                            for (ImageFolderData imageFolderData : imageFolderDataList) {
                                count += imageFolderData.getChooseCount();
                            }
                            final int totalCount = count;
                            needHandlePhotoSize = 0;
                            List<TaskFinishRecord> needRefreshTaskFinishRecordList = new ArrayList<>();
                            if (!imageFolderDataList.isEmpty()) {
                                for (ImageFolderData imageFolderData : imageFolderDataList) {
                                    String folderName = imageFolderData.folderName;

                                    TaskFinishRecord taskFinishRecord = DbRecordUtil.queryTaskFinishRecord(folderName);
                                    if (taskFinishRecord != null) {
                                        /*String data = "{\"altitude\":90853,\"backwardMoveDirectionAngle\":-141.9,\"backwardTowerSideLocationAndHead\":{\"head\":38.099999999999994,\"locationCoordinate2D\":{\"latitude\":32.02809154834826,\"longitude\":118.91972210953816},\"sideTag\":\"S\"},\"currentTowerAbsoluteHeight\":65.9419589715926,\"currentTowerDroneLocation\":{\"absolutAlt\":90.85365295410156,\"aircraftPitch\":2.0,\"aircraftRoll\":3.7,\"aircraftYaw\":38.1,\"armed\":true,\"battery\":95,\"cameraMode\":\"PHOTO_NORMAL\",\"compassCalibrationState\":\"IDLE\",\"exposureSettings\":{\"aperture\":\"F2_8\",\"exposureCompensation\":\"POS_0P3EV\",\"iso\":100,\"shutterSpeed\":\"SHUTTER_SPEED1_15\"},\"fcFlightMode\":\"JOYSTICK\",\"firmwareVersion\":\"05.01.0000\",\"focusMode\":\"UNKNOWN\",\"focusStatus\":\"UNKNOWN\",\"gimbalMode\":\"UNKNOWN\",\"gimbalPitch\":-86.0,\"gimbalYaw\":44.800000000000004,\"gimbalYawRelative\":2.8000000000000003,\"internalAiriaCameraStorage\":{\"availableCaptureCount\":0,\"availableRecordingTime\":0,\"remainingSpace\":7263,\"totalSpace\":7264},\"isPhotoStoring\":false,\"isRecording\":false,\"isShootingSinglePhoto\":false,\"latitude\":32.02826896620161,\"longitude\":118.91988540819732,\"mObstacleDistances\":[60000,60000,60000,37004,60000,60000],\"meteringMode\":\"AVERAGE\",\"model\":\"M30_SERIES\",\"onFlying\":true,\"rcBattery\":100,\"rcFlightModeSwitch\":\"UNKNOWN\",\"rcSoftSwitchMode\":\"UNKNOWN\",\"relativeAlt\":74.7,\"rssi\":-107,\"rtkEnabled\":false,\"rtkNetworkStatus\":\"未知\",\"rtkPositionSolution\":\"FIXED_POINT\",\"rtkSatelliteCount\":49,\"rtkUsed\":true,\"sdAiriaCameraStorage\":{\"availableCaptureCount\":0,\"availableRecordingTime\":0,\"remainingSpace\":80824,\"totalSpace\":121622},\"sn\":\"1581F5BK322C700BT011\",\"takeOffAltitude\":15.990082,\"velocityX\":0.0,\"velocityY\":0.0,\"velocityZ\":0.0,\"videoDataRate\":44.9853515625},\"currentTowerRelativeHeight\":49.80498539981525,\"downloadFileName\":\"\",\"downloadPhotoCount\":0,\"downwardAverageAngle\":-90.0,\"endMediaIndex\":13370114,\"forwardMoveDirectionAngle\":38.1,\"forwardTowerSideLocationAndHead\":{\"head\":-141.89999389648438,\"locationCoordinate2D\":{\"latitude\":32.02844638383972,\"longitude\":118.9200487074861},\"sideTag\":\"N\"},\"heightToTowerTop\":24.99501460018475,\"imageDirNoArray\":\"51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51_51\",\"imageFileNoArray\":\"1_2_3_4_5_6_7_8_9_10_11_12_13_14_15_16_17_18_19_20_21_22_23_24_25_26_27_28_29_30_31_32_33_34_35_36_37_38_39_40_41_42_43_44_45_46_47_48\",\"isAssignedTask\":0,\"isCornerTower\":false,\"latitude\":\"32.02826896620161\",\"leftTowerSideLocationAndHead\":{\"head\":128.1,\"locationCoordinate2D\":{\"latitude\":32.02835243410898,\"longitude\":118.91976045034313},\"sideTag\":\"W\"},\"lineName\":\"220kV门口测试线4\",\"line_id\":104,\"line_media_bucket\":\"2JzXRo3VoagtffbPYBq845KcyLg\",\"longitude\":\"118.91988540819732\",\"mode\":1,\"otherTypeImageArray\":\"13369363_13369381_13369397_13369410_13369426_13369442_13369458_13369474_13369490_13369506_13369522_13369538_13369555_13369573_13369589_13369602_13369618_13369634_13369650_13369666_13369682_13369698_13369714_13369730_13369747_13369765_13369781_13369794_13369810_13369826_13369842_13369858_13369874_13369890_13369906_13369922_13369939_13369957_13369973_13369986_13370002_13370018_13370034_13370050_13370066_13370082_13370098_13370114\",\"photoBodyRatios\":0.0,\"photoCount\":48,\"photoDistance\":0.0,\"photoFolderPath\":\"/storage/emulated/0/fczw/aipatrol/gridLinePhoto/original/56583644524849215/\",\"photoInfoList\":[{\"aircraftHead\":37.6,\"isPanorama\":1,\"isSuperResolution\":0,\"max_column\":1,\"panoramaRect\":{\"x\":0.36666667,\"x1\":0.6802083,\"y\":0.19027779,\"y1\":0.5861111},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"S\"},{\"aircraftHead\":38.0,\"isPanorama\":0,\"isSuperResolution\":1,\"max_column\":-1,\"panoramaRect\":{\"x\":0.36666667,\"x1\":0.6802083,\"y\":0.19027779,\"y1\":0.5861111},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"S\"},{\"aircraftHead\":38.0,\"isPanorama\":0,\"isSuperResolution\":1,\"max_column\":-1,\"panoramaRect\":{\"x\":0.36666667,\"x1\":0.6802083,\"y\":0.19027779,\"y1\":0.5861111},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"S\"},{\"aircraftHead\":32.4,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"S\"},{\"aircraftHead\":38.900000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":0,\"towerDirection\":\"S\"},{\"aircraftHead\":45.300000000000004,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":0,\"towerDirection\":\"S\"},{\"aircraftHead\":32.300000000000004,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":1,\"towerDirection\":\"S\"},{\"aircraftHead\":38.900000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":1,\"towerDirection\":\"S\"},{\"aircraftHead\":45.400000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":1,\"towerDirection\":\"S\"},{\"aircraftHead\":32.300000000000004,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":2,\"towerDirection\":\"S\"},{\"aircraftHead\":38.900000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":2,\"towerDirection\":\"S\"},{\"aircraftHead\":45.400000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":2,\"towerDirection\":\"S\"},{\"aircraftHead\":-139.0,\"isPanorama\":1,\"isSuperResolution\":0,\"max_column\":1,\"panoramaRect\":{\"x\":0.40520832,\"x1\":0.7125,\"y\":0.23333333,\"y1\":0.61388886},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"N\"},{\"aircraftHead\":-140.0,\"isPanorama\":0,\"isSuperResolution\":1,\"max_column\":11,\"panoramaRect\":{\"x\":0.40520832,\"x1\":0.7125,\"y\":0.23333333,\"y1\":0.61388886},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"N\"},{\"aircraftHead\":-140.20000000000002,\"isPanorama\":0,\"isSuperResolution\":1,\"max_column\":11,\"panoramaRect\":{\"x\":0.40520832,\"x1\":0.7125,\"y\":0.23333333,\"y1\":0.61388886},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"N\"},{\"aircraftHead\":-145.5,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"N\"},{\"aircraftHead\":-139.1,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":0,\"towerDirection\":\"N\"},{\"aircraftHead\":-132.5,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":0,\"towerDirection\":\"N\"},{\"aircraftHead\":-145.6,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":1,\"towerDirection\":\"N\"},{\"aircraftHead\":-139.0,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":1,\"towerDirection\":\"N\"},{\"aircraftHead\":-132.5,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":1,\"towerDirection\":\"N\"},{\"aircraftHead\":-145.5,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":2,\"towerDirection\":\"N\"},{\"aircraftHead\":-139.0,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":2,\"towerDirection\":\"N\"},{\"aircraftHead\":-132.5,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":2,\"towerDirection\":\"N\"},{\"aircraftHead\":-47.800000000000004,\"isPanorama\":1,\"isSuperResolution\":0,\"max_column\":1,\"panoramaRect\":{\"x\":0.45833334,\"x1\":0.5989583,\"y\":0.03888889,\"y1\":0.8486111},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"E\"},{\"aircraftHead\":-48.0,\"isPanorama\":0,\"isSuperResolution\":1,\"max_column\":11,\"panoramaRect\":{\"x\":0.45833334,\"x1\":0.5989583,\"y\":0.03888889,\"y1\":0.8486111},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"E\"},{\"aircraftHead\":-48.0,\"isPanorama\":0,\"isSuperResolution\":1,\"max_column\":11,\"panoramaRect\":{\"x\":0.45833334,\"x1\":0.5989583,\"y\":0.03888889,\"y1\":0.8486111},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"E\"},{\"aircraftHead\":-52.400000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"E\"},{\"aircraftHead\":-45.900000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":0,\"towerDirection\":\"E\"},{\"aircraftHead\":-39.400000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":0,\"towerDirection\":\"E\"},{\"aircraftHead\":-52.5,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":1,\"towerDirection\":\"E\"},{\"aircraftHead\":-45.900000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":1,\"towerDirection\":\"E\"},{\"aircraftHead\":-39.400000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":1,\"towerDirection\":\"E\"},{\"aircraftHead\":-52.5,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":2,\"towerDirection\":\"E\"},{\"aircraftHead\":-45.900000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":2,\"towerDirection\":\"E\"},{\"aircraftHead\":-39.400000000000006,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":2,\"towerDirection\":\"E\"},{\"aircraftHead\":125.2,\"isPanorama\":1,\"isSuperResolution\":0,\"max_column\":1,\"panoramaRect\":{\"x\":0.44895834,\"x1\":0.56458336,\"y\":0.0069444445,\"y1\":0.8277778},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"W\"},{\"aircraftHead\":125.10000000000001,\"isPanorama\":0,\"isSuperResolution\":1,\"max_column\":11,\"panoramaRect\":{\"x\":0.44895834,\"x1\":0.56458336,\"y\":0.0069444445,\"y1\":0.8277778},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"W\"},{\"aircraftHead\":125.10000000000001,\"isPanorama\":0,\"isSuperResolution\":1,\"max_column\":11,\"panoramaRect\":{\"x\":0.44895834,\"x1\":0.56458336,\"y\":0.0069444445,\"y1\":0.8277778},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"W\"},{\"aircraftHead\":119.10000000000001,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":0,\"towerDirection\":\"W\"},{\"aircraftHead\":125.60000000000001,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":0,\"towerDirection\":\"W\"},{\"aircraftHead\":132.1,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":0,\"towerDirection\":\"W\"},{\"aircraftHead\":119.0,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":1,\"towerDirection\":\"W\"},{\"aircraftHead\":125.60000000000001,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":1,\"towerDirection\":\"W\"},{\"aircraftHead\":132.1,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":1,\"towerDirection\":\"W\"},{\"aircraftHead\":119.0,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":0,\"photoRowIndex\":2,\"towerDirection\":\"W\"},{\"aircraftHead\":125.60000000000001,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":1,\"photoRowIndex\":2,\"towerDirection\":\"W\"},{\"aircraftHead\":132.0,\"isPanorama\":0,\"isSuperResolution\":0,\"max_column\":3,\"panoramaRect\":{\"x\":0.0,\"x1\":0.0,\"y\":0.0,\"y1\":0.0},\"photoColumnIndex\":2,\"photoRowIndex\":2,\"towerDirection\":\"W\"}],\"photoNoseRatios\":0.0,\"photoSideNumber\":4,\"photoTailRatios\":0.0,\"prev_id\":0,\"previewPhotoFolderPath\":\"/storage/emulated/0/fczw/aipatrol/gridLinePhoto/preview/56583644524849215/\",\"rightTowerSideLocationAndHead\":{\"head\":-51.900001525878906,\"locationCoordinate2D\":{\"latitude\":32.02818549817002,\"longitude\":118.92001036582488},\"sideTag\":\"E\"},\"scene_id\":3,\"startMediaIndex\":13369363,\"taskName\":\"基建测试2023-01-07-16-56-53\",\"task_media_bucket\":\"2JzXS0SYP6bmdcCxUcN0kyL9V5M\",\"task_no\":\"56583644524849215\",\"towerBodyCenterRelativeAlt\":0.0,\"towerHeadCenterRelativeAlt\":0.0,\"towerTopCenterHeight\":1.2362696851766866,\"towerTopCenterResult\":{\"centerX\":0.0,\"centerY\":0.0,\"detectTime\":0,\"height\":0.0,\"iskeyPoint\":false,\"label\":21,\"score\":0.8989258,\"width\":0.0,\"x1\":225,\"x2\":728,\"y1\":347,\"y2\":380},\"towerTopCenterWidth\":18.856040083752237,\"tower_id\":825,\"tower_no\":\"#002\",\"towers\":[825],\"uploadFileName\":\"\",\"uploadPhotoCount\":0,\"upwardAverageAngle\":90.0,\"voltage\":220}";
                                        taskFinishRecord.setLineTowerTaskDataInJsonString(data);
                                        DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);*/
                                        LineTowerTaskData lineTowerTaskData = GsonUtil.fromJson(taskFinishRecord
                                                .getLineTowerTaskDataInJsonString(), LineTowerTaskData.class);
                                        if (lineTowerTaskData != null) {
                                            String result = refreshLineTowerTaskData(lineTowerTaskData, taskFinishRecord);
                                            if (result == null) {
                                                needHandlePhotoSize += lineTowerTaskData.getPhotoCount();
                                                /*needHandlePhotoSize += imageFolderData.returnTotalCount();*/
                                                needRefreshTaskFinishRecordList.add(taskFinishRecord);
                                            } else {
                                                isDownloading.set(false);
                                            }
                                        }
                                    } else {
                                        // TODO: 2022/9/1 数据库中未存储时放弃
                                    }
                                }
                            }
                            if (!needRefreshTaskFinishRecordList.isEmpty()) {
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (mDCIMFile != null) {
                                            alert = new AlertDialog.Builder(GridLineTaskPhotoManageActivity.this)
                                                    .setTitle("请选择")
                                                    .setSingleChoiceItems(new String[]{"SD卡读取", "媒体文件下载"},
                                                            -1, (dialog, which) -> {
                                                                alert.dismiss();
                                                                if (which == 0) {
                                                                    isReadFromSDCard = true;
                                                                } else if (which == 1) {
                                                                    isReadFromSDCard = false;
                                                                }
                                                                refreshPhotoDownload(needRefreshTaskFinishRecordList);
                                                            })
                                                    .setOnCancelListener(dialog -> isReadFromSDCard = false).show();
                                        } else {
                                            refreshPhotoDownload(needRefreshTaskFinishRecordList);
                                        }
                                    }
                                });
                            }
                        }
                    }
                });
            } else {

            }
        });
        rcv_photo_list = findViewById(R.id.rcv_task_photo_photo_list);
        rcv_photo_list.setLayoutManager(
                new LinearLayoutManager(this, RecyclerView.VERTICAL, false));
        photoListAdapter = new PhotoListAdapter(null, this);
        rcv_photo_list.setAdapter(photoListAdapter);

        photoListAdapter.setOnItemSelectedListener(new PhotoListAdapter.onItemSelectedListener() {
            @Override
            public void selectChange(boolean b) {
                if (b) {
                    btn_select.setEnabled(false);
                    btn_select.setSelected(false);
                    btn_select.setText("选择");
                } else {
                    btn_select.setEnabled(true);
                    btn_select.setSelected(true);
                    btn_select.setText("完成");
                }
            }
        });
        PRT.initLib();
        PRT.getInstance().initCompress(FileUtil.copyAssertLic(getApplicationContext()), 4);
    }

    private void refreshPhotoDownload(List<TaskFinishRecord> needRefreshTaskFinishRecordList) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                photoDownloadDialog = new PhotoDownloadDialog(GridLineTaskPhotoManageActivity.this,
                        needHandlePhotoSize, true);
                photoDownloadDialog.setCancelable(false);
                photoDownloadDialog.setCanceledOnTouchOutside(false);
                photoDownloadDialog.show();
                photoDownloadDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        AiriaThreadPoolManager.shutdownThreadPoolNow(executorService);
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    Thread.sleep(3000);
                                } catch (InterruptedException e) {
                                    e.printStackTrace();
                                }
                                AiriaCamera.resetFromDownload();
                                isDownloading.set(false);
                            }
                        });
                    }
                });
            }
        });
        if (needRefreshTaskFinishRecordList.isEmpty()) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    photoDownloadDialog.updateDownloadProgress(-2, -2);
                }
            });
            isDownloading.set(false);
        } else {
            final int totalPhotoCount = needHandlePhotoSize;
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    photoDownloadDialog.updateDownloadMax(totalPhotoCount);
                    photoDownloadDialog.updateUploadMax(totalPhotoCount);
                }
            });

            isDownloadingFile = AiriaMediaManager.isDownloadingFile();
            AiriaMediaManager.getInstance().pauseDownloadPhoto();
            AiriaThreadPoolManager.shutdownThreadPoolNow(executorService);
            executorService = AiriaThreadPoolManager
                    .getExecutorService(1, "download-selected-photo");
            executorService.execute(new Runnable() {
                @Override
                public void run() {
                    for (int i = 0; i < needRefreshTaskFinishRecordList.size(); i++) {
                        TaskFinishRecord taskFinishRecord = needRefreshTaskFinishRecordList.get(i);
                        if (isReadFromSDCard) {
                            AiriaMediaManager.getInstance()
                                    .handleGridLineSDPhoto(mDCIMFile, taskFinishRecord, taskDataCallback);
                        } else {
                            AiriaMediaManager.getInstance()
                                    .handleGridLinePhoto(taskFinishRecord, taskDataCallback);
                        }
                        isDownloading.set(false);
                    }
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isUpdatingFile.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (loadingDialog != null && loadingDialog.isShowing()) {
                                loadingDialog.dismiss();
                            }
                            loadingDialog = new LoadingDialog.Builder(GridLineTaskPhotoManageActivity.this)
                                    .setMessage("加载照片中...")
                                    .setCancelable(true)//返回键是否可点击
                                    .setCancelOutside(false).create();
                            loadingDialog.show();
                        }
                    });
                    List<ImageFolderData> list = FileUtil
                            .getImageFolderDataList(grindLineFolderPath);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (loadingDialog != null) {
                                loadingDialog.dismiss();
                            }
                            photoListAdapter.updateFolders(list);
                        }
                    });
                    isUpdatingFile.set(false);
                }
            });
        }
    }

    @Override
    protected void onDestroy() {
        AiriaThreadPoolManager.shutdownThreadPoolNow(executorService);
        if (loadingDialog != null && loadingDialog.isShowing()) {
            loadingDialog.dismiss();
        }
        if (photoDownloadDialog != null && photoDownloadDialog.isShowing()) {
            photoDownloadDialog.dismiss();
        }
        loadingDialog = null;
        rcv_photo_list.removeAllViews();
        PRT.getInstance().releaseCompress();
        super.onDestroy();
    }

    /**
     * 根据SD卡的照片存储路径更新数据
     *
     * @param lineTowerTaskData
     */
    private String refreshLineTowerTaskData(LineTowerTaskData lineTowerTaskData, TaskFinishRecord taskFinishRecord) {
        FileUtil.printLongText(TAG, "refreshLineTowerTaskData :" + GsonUtil.getJsonString(lineTowerTaskData));
        Log.i(TAG, "refreshLineTowerTaskData getPhotoInfoList size:" + lineTowerTaskData.getPhotoInfoList().size());
        Log.i(TAG, "refreshLineTowerTaskData getPhotoCount:" + lineTowerTaskData.getPhotoCount());
        Log.i(TAG, "refreshLineTowerTaskData getImageDirNoArray size:" + lineTowerTaskData.getImageDirNoArray().split("_").length);
        Log.i(TAG, "refreshLineTowerTaskData getImageFileNoArray size:" + lineTowerTaskData.getImageFileNoArray().split("_").length);
        if (lineTowerTaskData.getPhotoCount() > 0) {
            if (lineTowerTaskData.getPhotoInfoList().size() != lineTowerTaskData.getPhotoCount()) {
                ToastUtils.setResultToToast("照片数据存在异常，无法进行下载上传");
                Log.i(TAG, "refreshLineTowerTaskData 照片数据和文件存储不匹配");
                return "照片数据存在异常，无法进行下载上传";
            }
            if (lineTowerTaskData.getPhotoInfoList().get(0).getDirNo() != null) {
                Log.i(TAG, "refreshLineTowerTaskData 已经刷新过data数据");
                return null;
            }
            List<LineTowerTaskData.PhotoInfo> photoInfoList = new ArrayList<>();
            for (int i = 0; i < lineTowerTaskData.getPhotoInfoList().size(); i++) {
                if (lineTowerTaskData.getPhotoInfoList().get(i).isPanorama() == 1) {
                    lineTowerTaskData.getPhotoInfoList().get(i).setDirNo(lineTowerTaskData.getImageDirNoArray().split("_")[i]);
                    lineTowerTaskData.getPhotoInfoList().get(i).setFileNo(lineTowerTaskData.getImageFileNoArray().split("_")[i] + "_W.JPG");
                    Log.i(TAG, "refreshLineTowerTaskData addPanorama:" + lineTowerTaskData.getPhotoInfoList().get(i));
                    photoInfoList.add(lineTowerTaskData.getPhotoInfoList().get(i));
                } else {
                    if (lineTowerTaskData.getPhotoInfoList().get(i).isSuperResolution() == 1) {
                        String result = checkSuperImageSize(photoInfoList, lineTowerTaskData.getPhotoInfoList().get(i), lineTowerTaskData.getImageDirNoArray().split("_")[i], lineTowerTaskData.getImageFileNoArray().split("_")[i]);
                        if (result != null) {
                            ToastUtils.setResultToToast("请检查是否插入正确的SD卡");
                            Log.i(TAG, "refreshLineTowerTaskData :" + result);
                            return result;
                        }
                    } else {
                        lineTowerTaskData.getPhotoInfoList().get(i).setDirNo(lineTowerTaskData.getImageDirNoArray().split("_")[i]);
                        lineTowerTaskData.getPhotoInfoList().get(i).setFileNo(lineTowerTaskData.getImageFileNoArray().split("_")[i] + "_Z.JPG");
                        Log.i(TAG, "refreshLineTowerTaskData addGridLine:" + lineTowerTaskData.getPhotoInfoList().get(i));
                        photoInfoList.add(lineTowerTaskData.getPhotoInfoList().get(i));
                    }
                }
            }
            refreshPhotoMaxColumn(photoInfoList);
            lineTowerTaskData.setPhotoInfoList(photoInfoList);
            lineTowerTaskData.setPhotoCount(photoInfoList.size());
            taskFinishRecord.setLineTowerTaskDataInJsonString(GsonUtil.getJsonString(lineTowerTaskData));
            DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
        }
        return null;
    }

    /**
     * 遍历每个SUPR文件夹内的照片并存入
     *
     * @param photoInfoList 需要存入的照片信息列表
     * @param photoInfo     当前照片信息
     * @param dirNo         Supr文件夹的上级目录no
     * @param fileNo        Supr文件夹的no
     */
    private String checkSuperImageSize(List<LineTowerTaskData.PhotoInfo> photoInfoList, LineTowerTaskData.PhotoInfo photoInfo, String dirNo, String fileNo) {
        Log.i(TAG, "checkSuperImageSize dirNo :" + dirNo + ";fileNo:" + fileNo + ";photoInfo:" + photoInfo);
        SuperResolutionDataBean superResolutionDataBean = null;
        File[] superFiles = new File[0];
        if (mDCIMFile.listFiles() != null && mDCIMFile.listFiles().length > 0) {
            for (int i = 0; i < mDCIMFile.listFiles().length; i++) {
                if (superResolutionDataBean != null) {
                    break;
                }
                Log.i(TAG, "插入的SD卡下DCIM子文件详情： 序号" + i + " ,name=" + mDCIMFile.listFiles()[i].getName() +
                        ",type=" + (mDCIMFile.listFiles()[i].isDirectory() ? "文件夹" : "文件"));
                if (mDCIMFile.listFiles()[i].getName().endsWith(dirNo)) {
                    File[] dirFiles = mDCIMFile.listFiles()[i].listFiles();
                    for (File dirFile : dirFiles) {
                        if (superResolutionDataBean != null) {
                            break;
                        }
                        Log.i(TAG, "插入的SD卡下" + dirNo + "子文件详情 ,name=" + dirFile.getName() +
                                ",type=" + (dirFile.isDirectory() ? "文件夹" : "文件"));
                        if (dirFile.getName().endsWith(fileNo + "_SUPR")) {
                            superFiles = dirFile.listFiles();
                            for (File superFile : superFiles) {
                                Log.i(TAG, "插入的SD卡下" + fileNo + "_SUPR子文件详情 ,name=" + superFile.getName() +
                                        ",type=" + (superFile.isDirectory() ? "文件夹" : "文件"));
                                if (superFile.getName().endsWith("_SUPR.JSON")) {
                                    superResolutionDataBean = GsonUtil.fromJson(FileUtil.readContentFromFile(superFile), SuperResolutionDataBean.class);
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }
        Log.i(TAG, "checkSuperImageSize superResolutionDataBean :" + GsonUtil.getJsonString(superResolutionDataBean));
        if (superResolutionDataBean == null) {
            return "遍历矩阵拍照JSON失败";
        }
        int rowNumber = superResolutionDataBean.getRsr_images_info().getCapture_region().getRow_num();
        int columnNumber = superResolutionDataBean.getRsr_images_info().getCapture_region().getColumn_num();
        int captureCount = rowNumber * columnNumber;
        for (int j = 0; j < rowNumber; j++) {
            for (int i = 0; i < columnNumber; i++) {
                int index;
                if (j % 2 == 0) {
                    index = j * columnNumber + i + 1;
                } else {
                    index = (j + 1) * columnNumber - i;
                }
                index = checkPhotoIndex(index, captureCount);
                Log.i(TAG, "checkPhotoIndex :" + index);
                LineTowerTaskData.PhotoInfo photoInfo1 = new LineTowerTaskData.PhotoInfo();
                photoInfo1.setMax_column(columnNumber);
                photoInfo1.setPhotoRowIndex(j);
                photoInfo1.setPhotoColumnIndex(i);
                photoInfo1.setDirNo(dirNo);
                photoInfo1.setSuperNo(fileNo + "_SUPR");
                photoInfo1.setFileNo(index + "_SUPR.JPG");
                photoInfo1.setPanorama(photoInfo.isPanorama());
                photoInfo1.setIsSuperResolution(photoInfo.isSuperResolution());
                photoInfo1.setPanoramaRect(photoInfo.getPanoramaRect());
                photoInfo1.setTowerDirection(photoInfo.getTowerDirection());
                photoInfo1.setAircraftHead(photoInfo.getAircraftHead());
                photoInfo1.setIsKeyShot(photoInfo.isKeyShot());
                photoInfo1.setKeyShotRect(photoInfo.getKeyShotRect());
                Log.i(TAG, "checkSuperImageSize super photoInfo1:" + photoInfo1.toString());
                photoInfoList.add(photoInfo1);
            }
        }
        FileUtil.printLongText(TAG, "checkSuperImageSize photoInfoList :" + photoInfoList);
        return null;
    }

    /**
     * DJI_20221214141954_0001_SUPR.JPG
     *
     * @param number 当前照片的index
     * @param count  超清矩阵拍照的总照片张数
     * @return 返回文件名格式的index
     */
    private int checkPhotoIndex(int number, int count) {
        Log.i(TAG, "checkPhotoIndex number:" + number + ";count:" + count);
        if (count > 10 && count < 100) {
            if (number < 10) {
                number = Integer.parseInt("0" + number);
            }
        } else if (count >= 100 && count < 1000) {
            if (number < 10) {
                number = Integer.parseInt("00" + number);
            } else if (number > 10 && number < 100) {
                number = Integer.parseInt("0" + number);
            }
        } else if (count >= 1000 && count < 10000) {
            if (number < 10) {
                number = Integer.parseInt("000" + number);
            } else if (number < 100) {
                number = Integer.parseInt("00" + number);
            } else if (number < 1000) {
                number = Integer.parseInt("0" + number);
            }
        }
        return number;
    }

    /**
     * 更新每一面的PhotoInfo的最大列数字段和photo横纵Index
     *
     * @param photoInfoList
     */
    private void refreshPhotoMaxColumn(List<LineTowerTaskData.PhotoInfo> photoInfoList) {
        FileUtil.printLongText(TAG, "refreshPhotoMaxColumn start:" + GsonUtil.getJsonString(photoInfoList));
        List<LineTowerTaskData.PhotoInfo> eachPhotoInfoList = new ArrayList<>();
        int panoramaIndex = 0;
        int panoramaNumber = 0;
        for (int i = 0; i < photoInfoList.size(); i++) {
            if (photoInfoList.get(i).isPanorama() == 1) {
                panoramaNumber++;
            }
        }
        for (int j = 0; j < panoramaNumber; j++) {
            eachPhotoInfoList.clear();
            for (int i = panoramaIndex; i < photoInfoList.size(); i++) {
                if (photoInfoList.get(i).isPanorama() == 0) {
                    eachPhotoInfoList.add(photoInfoList.get(i));
                    if (i == photoInfoList.size() - 1 || (i < photoInfoList.size() - 1 && photoInfoList.get(i + 1).isPanorama() == 1)) {
                        handleEachPhotoInfo(eachPhotoInfoList, photoInfoList, panoramaIndex);
                        if (i < photoInfoList.size() - 1) {
                            panoramaIndex = i + 1;
                        }
                        break;
                    }
                }
            }
        }
        FileUtil.printLongText(TAG, "refreshPhotoMaxColumn end:" + GsonUtil.getJsonString(photoInfoList));
    }

    /**
     * 每一面的photoInfo处理
     * 1. 计算当前面的最大column:取每段的最大column
     * 2. 设置每个网格的真实RowIndex,为上一个网格最后RowIndex+1+当前RowIndex
     * 3. 将最大网格数赋值到当前塔全貌数据
     * 4. 将index信息赋值到整个PhotoInfoList的对应位置
     *
     * @param eachPhotoInfoList 每面list
     * @param photoInfoList     整个list
     * @param panoramaIndex     当前面的塔全貌照片index
     */
    private void handleEachPhotoInfo(List<LineTowerTaskData.PhotoInfo> eachPhotoInfoList, List<LineTowerTaskData.PhotoInfo> photoInfoList, int panoramaIndex) {
        FileUtil.printLongText(TAG, "handleEachPhotoInfo eachPhotoInfoList:" + GsonUtil.getJsonString(eachPhotoInfoList));
        int maxColumn = 0;
        int lastMaxRow = 0;
        for (int i = 0; i < eachPhotoInfoList.size(); i++) {
            if (eachPhotoInfoList.get(i).getPhotoColumnIndex() == 0 && eachPhotoInfoList.get(i).getPhotoRowIndex() == 0) {
                if (eachPhotoInfoList.get(i).getMax_column() > maxColumn) {
                    maxColumn = eachPhotoInfoList.get(i).getMax_column();
                }
            }
        }
        for (int i = 0; i < eachPhotoInfoList.size(); i++) {
            if (eachPhotoInfoList.get(i).getPhotoColumnIndex() == 0 && eachPhotoInfoList.get(i).getPhotoRowIndex() == 0 && i > 0) {
                lastMaxRow = eachPhotoInfoList.get(i - 1).getPhotoRowIndex() + 1;
            }
            int rowIndex = eachPhotoInfoList.get(i).getPhotoRowIndex();
            if (eachPhotoInfoList.get(i).isKeyShot() == 1) {
                if (i == 0) {
                    eachPhotoInfoList.get(i).setPhotoRowIndex(0);
                } else {
                    eachPhotoInfoList.get(i).setPhotoRowIndex(eachPhotoInfoList.get(i - 1).getPhotoRowIndex());
                }
            } else {
                eachPhotoInfoList.get(i).setPhotoRowIndex(lastMaxRow + rowIndex);
            }
        }

        photoInfoList.get(panoramaIndex).setMax_column(maxColumn);
        for (int i = 0; i < eachPhotoInfoList.size(); i++) {
            if (eachPhotoInfoList.get(i).isKeyShot() == 1) {
                photoInfoList.get(i + panoramaIndex + 1).setPhotoRowIndex(-1);
                photoInfoList.get(i + panoramaIndex + 1).setPhotoColumnIndex(-1);
                photoInfoList.get(i + panoramaIndex + 1).setMax_column(-1);
            } else {
                photoInfoList.get(i + panoramaIndex + 1).setPhotoRowIndex(eachPhotoInfoList.get(i).getPhotoRowIndex());
                photoInfoList.get(i + panoramaIndex + 1).setPhotoColumnIndex(eachPhotoInfoList.get(i).getPhotoColumnIndex());
            }
            /*photoInfoList.get(i + panoramaIndex + 1).setMax_column(maxColumn);*/
        }
        FileUtil.printLongText(TAG, "handleEachPhotoInfo photoInfoList:" + GsonUtil.getJsonString(photoInfoList));
    }
}