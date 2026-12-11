package com.fczw.aipatrol.wp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.text.TextUtils;
import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import com.airia.drone.BuildConfig;
import com.airia.drone.application.App;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDetectUtil;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.smart_collect_point.SelectPartNameDialog;
import com.airia.drone.smart_collect_point.TempUtil;
import com.airia.drone.ui.activity.MainActivity;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.airia.drone.ui.recordpoint.dialog.PointRecordSettingDialog;
import com.airia.drone.ui.recordpoint.dialog.PointSaveDialog;
import com.airia.drone.ui.recordpoint.dialog.RecordNameDialog;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TaskInfo;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.MaicroWorkState;
import com.fczw.aipatrol.data.status.SceneMode;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.AudioPlayer;
import com.fczw.aipatrol.util.BitmapUtil;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.MaicroTowerPointAndPhotoRecorder;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution;

import java.io.File;
import java.io.FilenameFilter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class PointRecorder {
    private static final String TAG = "Patrol@PointRecorder";
    //上一个采集的点位，目前主要用于点位全采情况下当前点位是否与上一点位过近的判断
    private PointSimpleData preRecordPoint;
    //当前杆塔采集的点位
    private List<PointSimpleData> recordPoints = new ArrayList<>();
    private List<PointSimpleData> currentRecordPoints = new ArrayList<>();

    //任务中自带的杆塔点位数据
    private List<TowerPointData> chosenTowerDatas;
    //采集配置对话框
    private PointRecordSettingDialog pointRecordSettingDialog;
    private AtomicBoolean isPointRecording = new AtomicBoolean(false);
    //相邻拍照点数量
    private int closeShootPointCount = 0;
    //是否是采集任务
    private boolean inCollectionTask;
    //是否为下发的带杆塔的采点任务
    private boolean isCollectWithTower;
    private AlertDialog alert;
    //绑定任务的当前杆塔点位数据
    private TowerPointData tmpCollectingTowerPointData;
    //当前杆塔点位数据
    private TowerPointData currentTowerPointData;
    //当前线路名称和杆塔名称
    private String currentLineName, currentTowerName = "#001";
    //绑定的任务信息
    private TaskInfo bindTaskInfo;
    //塔顶采塔的确认框
    private RecordNameDialog recordNameDialog;
    //点位全采的确认框
    private PointSaveDialog towerSaveCustomDialog;
    //线路杆塔数据
    private LineTowerTaskData lineTowerTaskDataForRecord = new LineTowerTaskData();

    private AtomicBoolean isInRecordMode = new AtomicBoolean(false);
    private static PointRecorder instance = new PointRecorder();

    //当前是否可点击对话框
    private boolean isDialogNeedClick = false;

    //是否允许塔顶采点添加其他点
    private boolean isAllowAddExtraPoint = false;

    //上一级塔新加的点
    private List<PointSimpleData> preTowerExtraPoints = new ArrayList<>();

    //当前多回路的线路杆塔数据
    private List<PeiWangLineAndTowerPatch> currentLineAndTowerPatchList = new ArrayList<>();

    //当前多回路的杆塔点位数据
    private List<TowerPointData> currentTowerPointDataList = new ArrayList<>();

    public static PointRecorder getInstance() {
        return instance;
    }

    private PointRecorder() {
    }

    public boolean isInRecordMode() {
        return isInRecordMode.get();
    }

    //0只采塔顶 1全采
    public int pointRecordMode() {
        if (pointRecordSettingDialog == null) {
            return -1;
        }
        return pointRecordSettingDialog.recordMode;
    }

    // 0 塔上六点位  1 绕塔七点位
    public int pointTypeMode() {
        if (pointRecordSettingDialog == null) {
            return -1;
        }
        return pointRecordSettingDialog.pointType;
    }

    /**
     * 这个方法针对采集任务
     */
    public void startTaskRecord(MainActivity mainActivity,
                                List<TowerPointData> chosenTowerDatas, String defaultLineName,
                                TaskInfo bindTaskInfo) {
        Log.i(TAG, "startTaskRecord chosenTowerDatas:" + chosenTowerDatas + ";bindTaskInfo:" + bindTaskInfo);
        if (isDialogNeedClick) {
            Log.i(TAG, "无法startTaskRecord，正在处理中");
            ToastUtils.setResultToToast("请稍后再试");
            return;
        }
        if (isInRecordMode.compareAndSet(false, true)) {
            isDialogNeedClick = true;
            try {
                Collections.sort(chosenTowerDatas, TowerPointData.TowerPointDataComparator);
            } catch (Exception e) {
                e.printStackTrace();
            }
            //是否为采点任务
            this.inCollectionTask = bindTaskInfo != null && bindTaskInfo.isAreCollectionTask();
            //是否为下发的带杆塔的采点任务
            this.isCollectWithTower = bindTaskInfo != null && bindTaskInfo.isCollectionWithTower();
            this.bindTaskInfo = bindTaskInfo;
            //带杆塔的采点任务的杆塔信息
            this.chosenTowerDatas = chosenTowerDatas;
            if (inCollectionTask) {
                lineTowerTaskDataForRecord = App.getInstance().getLineTowerTaskData();
                currentLineName = lineTowerTaskDataForRecord.getLineName();
            }
            if (mainActivity.ai_navgoing) {
                lineTowerTaskDataForRecord = mainActivity.getCurrentLineTowerTaskData();
                currentLineName = lineTowerTaskDataForRecord.getLineName();
                currentLineAndTowerPatchList = lineTowerTaskDataForRecord.getPeiWangLineAndTowerPatchList();
                currentTowerName = lineTowerTaskDataForRecord.getTower_no();
            }
            if (currentLineName == null) {
                currentLineName = defaultLineName;
            }
            if (isPeiWangRecord() && bindTaskInfo == null) {
                if (currentLineAndTowerPatchList.isEmpty()) {
                    List<PeiWangLineAndTowerPatch> list = PeiwangTaskManager.getSaveLinePatch();
                    if (!list.isEmpty()) {
                        currentLineAndTowerPatchList.addAll(list);
                    } else {
                        currentLineAndTowerPatchList.add(new PeiWangLineAndTowerPatch(currentLineName, currentTowerName, true));
                    }
                } else {
                    if (currentLineAndTowerPatchList.size() == 1) {
                        currentLineAndTowerPatchList.get(0).lineName = currentLineName;
                        if (pointRecordMode() == 0) {
                            int step = currentLineAndTowerPatchList.get(0).increaseTowerNo ? 1 : -1;
                            long currentTowerNumber = LineTowerTaskData.getCurrentTowerStepNumber(currentTowerName);
                            currentTowerNumber = currentTowerNumber == -99 ? -99 : currentTowerNumber + step;
                            currentTowerName = LineTowerTaskData.getTpdTowerName(currentTowerName, currentTowerNumber);
                        }
                        currentLineAndTowerPatchList.get(0).towerName = currentTowerName;
                    }
                }
                //此处towerName自动加1，最好保存一次
                PeiwangTaskManager.saveLinePatch(currentLineAndTowerPatchList);
            }
            pointRecordSettingDialog = new PointRecordSettingDialog(mainActivity,
                    CustomDialog.ratioOfWidth(0.72F), CustomDialog.ratioOfHeight(0.66F),
                    currentLineName, bindTaskInfo, currentLineAndTowerPatchList, mainActivity.maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state, new onDialogButtonClickCallback() {
                @Override
                public void onPositiveClick() {
                    if (pointRecordMode() == 0) {
                        mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_FINISH.state);
                    } else {
                        mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state);
                    }
                    if (isPeiWangRecord() && bindTaskInfo == null) {
                        currentLineName = currentLineAndTowerPatchList.get(0).lineName;
                    } else {
                        currentLineName = pointRecordSettingDialog.lineName;
                    }
                    if (isPeiWangRecord()) {
                        SharedPreferencesUtil.setSpLastRecordPdLineName(mainActivity, currentLineName);
                    } else {
                        SharedPreferencesUtil.setSpLastRecordSdLineName(mainActivity, currentLineName);
                    }
                    if (!inCollectionTask && !mainActivity.ai_navgoing) {
                        try {
                            List<String> lineList = new ArrayList<>();
                            lineList.add(currentLineName);
                            PeiwangTaskManager.initTaskLineInfo(lineTowerTaskDataForRecord, lineList);
                        } catch (NumberFormatException e) {
                            ToastUtils.setResultToToast("线路名称不符合格式！");
                            return;
                        }
                    }
                    lineTowerTaskDataForRecord.setTowerNoOrderIncreasing(pointRecordSettingDialog.towerSort == 0);
                    lineTowerTaskDataForRecord.setOrUpdatePeiWangLineAndTowerPatchList(currentLineAndTowerPatchList);
                    //如果是单回路未添加回路的情况下，就认为是正常的采点，记录当前杆塔号
                    if (currentLineAndTowerPatchList != null && currentLineAndTowerPatchList.size() == 1) {
                        currentTowerName = currentLineAndTowerPatchList.get(0).towerName;
                        lineTowerTaskDataForRecord.setTower_no(currentTowerName);
                        currentTowerPointData = null;
                    }
                    isAllowAddExtraPoint = pointRecordSettingDialog.isAllowAddExtraPoint();
                    if (pointRecordMode() == 0 && pointRecordSettingDialog.pointType == 1) {
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_Nav_go, true);
                            }
                        });
                    }
                    pointRecordSettingDialog.dismiss();
                    isDialogNeedClick = false;
                }

                @Override
                public void onNegativeClick() {
                    isInRecordMode.set(false);
                    if (bindTaskInfo != null) {
                        if (mainActivity.maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state) {
                            mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state);
                        } else {
                            mainActivity.refreshRecordPointState(false, MaicroWorkState.MAICRO_WORK_STATE_IDLE.state);
                        }
                    } else {
                        if (mainActivity.maicroWorkState == MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state) {
                            mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state);
                        } else {
                            mainActivity.refreshRecordPointState(false, MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state);
                        }
                    }
                    pointRecordSettingDialog.dismiss();
                    isDialogNeedClick = false;
                }
            });
            closeShootPointCount = 0;
            recordPoints.clear();
            preRecordPoint = null;
            if (mainActivity.ai_navgoing) {
                pointRecordSettingDialog.pointType = mainActivity.peiWangAINavigationDialog.isPeiWangShotAboveTower() ? 0 : 1;
                mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state);
                SharedPreferencesUtil.setSpLastRecordPdLineName(mainActivity, currentLineName);
                currentTowerPointData = null;
                PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerName(currentTowerName);
                isDialogNeedClick = false;
            } else {
                if (!pointRecordSettingDialog.isShowing()) {
                    pointRecordSettingDialog.show();
                }
            }
        }
    }

    public void runOnMainActivity(Activity mainActivity, Runnable runnable) {
        if (mainActivity != null && !mainActivity.isDestroyed() && !mainActivity.isFinishing()) {
            mainActivity.runOnUiThread(runnable);
        }
    }

    public void stopRecord(MainActivity mainActivity) {
        if (isDialogNeedClick) {
            Log.i(TAG, "无法执行stopRecord，繁忙中");
            ToastUtils.setResultToToast("请稍后再试");
            return;
        }
        if (isInRecordMode.compareAndSet(true, false)) {
            isDialogNeedClick = true;
            Log.i(TAG, "开始退出采集");
            if (pointRecordMode() == 1) {
                if (!recordPoints.isEmpty()) {
                    towerSaveCustomDialog = new PointSaveDialog(mainActivity,
                            CustomDialog.ratioOfWidth(0.66F), CustomDialog.ratioOfHeight(0.8F),
                            recordPoints, bindTaskInfo, currentLineAndTowerPatchList, new PointSaveDialog.OnClickCallback() {
                        @Override
                        public void onQuit() {
                            Log.i(TAG, "放弃保存");
                            isInRecordMode.set(false);
                            isPointRecording.set(false);
                            towerSaveCustomDialog.dismiss();
                            towerSaveCustomDialog = null;
                            if (mainActivity.ai_navgoing) {
                                lineTowerTaskDataForRecord.setUpdateNextTower(false);
                            }
                            mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state);
                            isDialogNeedClick = false;
                        }

                        @Override
                        public void onContinue() {
                            isInRecordMode.set(true);
                            Log.i(TAG, "调整完毕，继续采集");
                            isPointRecording.set(false);
                            towerSaveCustomDialog.dismiss();
                            towerSaveCustomDialog = null;
                            isDialogNeedClick = false;
                        }

                        @Override
                        public void onSave(String lineName, String towerName, int towerType, int[] attribute_types) {
                            Log.i(TAG, "onSave lineName:" + lineName + ";towerName:" + towerName + ";towerType:" + towerType);
                            AiriaThreadPoolManager.execute(new Runnable() {
                                @Override
                                public void run() {
                                    currentTowerPointData.setCreatedTime(DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
                                    currentTowerPointData.setTowerName("#" + towerName.replace("#", ""));
                                    currentTowerPointData.setLineName(lineName.replace(App.APPEND_STR, "-"));
                                    currentTowerPointData.setName(lineName + App.APPEND_STR + currentTowerPointData.getTowerName());
                                    //设置航迹文件保存位置，配电和输电分开保存
                                    currentTowerPointData.setTowerFile((PointRecorder.getInstance().isPeiWangRecord() ? App.getInstance().getPdRecordPointFolderPath() : App.getInstance().getSdRecordPointFolderPath()) + currentTowerPointData.getLineName() + "/" + currentTowerPointData.getName() + ".json");
                                    if (PointRecorder.getInstance().isPeiWangRecord()) {
                                        currentTowerPointData.setAttribute_types(attribute_types);
                                    }
                                    currentTowerPointData.setTowerType(towerType);
                                    for (int i = 0; i < recordPoints.size(); i++) {
                                        PointSimpleData recordPoint = recordPoints.get(i);
                                        if (recordPoint.getShoot()) {
                                            recordPoint.setMediaName(currentTowerPointData.getLineName() + App.APPEND_STR + currentTowerPointData.getTowerName() + App.APPEND_STR + recordPoint.getDevicePartName() + ".JPG");
                                        }
                                    }
                                    currentTowerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
                                    currentTowerPointData.setWayPointList(recordPoints);
                                    PeiwangTaskManager.checkAndAddSafePoint(currentTowerPointData);
                                    currentTowerPointData.setTowerLat(String.valueOf(recordPoints.get(0).getLat()));
                                    currentTowerPointData.setTowerLon(String.valueOf(recordPoints.get(0).getLon()));
                                    currentTowerPointData.setTowerAbsoluteAltInMM((int) Math.round(recordPoints.get(0).getAlt() * 1000));
                                    PeiwangTaskManager.refreshTaskLineInfo(lineTowerTaskDataForRecord, currentTowerPointData.getLineName());
                                    LineTowerTaskData.setNextTowerName(currentTowerPointData.getTowerName(), lineTowerTaskDataForRecord);
                                    currentTowerName = lineTowerTaskDataForRecord.getTmpNavTpd().getTowerName();
                                    currentLineName = currentTowerPointData.getLineName();
                                    String newTowerContent = GsonUtil.getJsonString(currentTowerPointData);
                                    FileUtil.printLongText("WP", "点位全采 创建新航迹文件" + "\n" + newTowerContent);
                                    if (FileUtil.writeToFileWithCreateDir(currentTowerPointData.getTowerFile(), newTowerContent)) {
                                        File file = new File(currentTowerPointData.getTowerFile());
                                        if (file.exists()) {
                                            Log.w(TAG, "保存航迹文件成功 ");
                                            AudioPlayer.playMaicroVoice(mainActivity, MaicroVoice.point_file_save, false);
                                            currentTowerPointData.setCollected(true);
                                            if (lineTowerTaskDataForRecord != null && lineTowerTaskDataForRecord.getTask_id() != 0) {
                                                String result = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                                if (result == null) {
                                                    AudioPlayer.playMaicroVoice(mainActivity, MaicroVoice.point_file_upload_succeed, false);
                                                    Log.w(TAG, "上传航迹文件成功 ");
                                                } else {
                                                    Log.w(TAG, "航迹首次上传失败:" + result);
                                                    String result1 = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                                    if (result1 == null) {
                                                        ToastUtils.setResultToToast("航迹上传成功！");
                                                    } else {
                                                        Log.w(TAG, "航迹再次上传失败:" + result);
                                                        ToastUtils.setResultToToast("航迹上传失败");
                                                        AudioPlayer.playMaicroVoice(mainActivity, MaicroVoice.point_file_upload_fail, false);
                                                    }
                                                }
                                            }
                                            mainActivity.addTowerPointData(currentTowerPointData.getClone());
                                        }
                                    } else {
                                        Log.e(TAG, "保存航迹文件失败 ");
                                    }
                                    if (mainActivity.ai_navgoing && currentLineAndTowerPatchList != null && !currentLineAndTowerPatchList.isEmpty()) {
                                        currentLineAndTowerPatchList.get(0).towerName = currentTowerName;
                                        currentLineAndTowerPatchList.get(0).lineName = currentLineName;
                                        lineTowerTaskDataForRecord.setTower_no(currentTowerName);
                                        lineTowerTaskDataForRecord.setUpdateNextTower(false);
                                        lineTowerTaskDataForRecord.setOrUpdatePeiWangLineAndTowerPatchList(currentLineAndTowerPatchList);
                                    }
                                }
                            });
                            towerSaveCustomDialog.dismiss();
                            mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state);
                            isInRecordMode.set(false);
                            isPointRecording.set(false);
                            isDialogNeedClick = false;
                        }

                        @Override
                        public void onSavePath(List<PeiWangLineAndTowerPatch> lineAndTowerPatchList, int towerType, int[] attribute_types) {
                            AiriaThreadPoolManager.execute(new Runnable() {
                                @Override
                                public void run() {
                                    for (int i = 0; i < lineAndTowerPatchList.size(); i++) {
                                        PeiWangLineAndTowerPatch patch = lineAndTowerPatchList.get(i);
                                        if (!patch.enable) {
                                            Log.w(TAG, "保存本塔航迹时，舍弃了" + patch.lineName);
                                            continue;
                                        }

                                        TowerPointData towerPointData = new TowerPointData();
                                        towerPointData.setTowerName(patch.towerName);
                                        towerPointData.setLineName(patch.lineName);
                                        towerPointData.setName(patch.lineName + App.APPEND_STR + towerPointData.getTowerName());
                                        towerPointData.setTowerFile(App.getInstance().getPdRecordPointFolderPath() + towerPointData.getLineName() + "/" + towerPointData.getName() + ".json");
                                        currentRecordPoints = new ArrayList<>();
                                        for (int i1 = 0; i1 < recordPoints.size(); i1++) {
                                            PointSimpleData recordPoint = recordPoints.get(i1).getCopy();
                                            if (recordPoint.getShoot()) {
                                                recordPoint.setMediaName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName() + App.APPEND_STR + recordPoint.getDevicePartName() + ".JPG");
                                            }
                                            currentRecordPoints.add(recordPoint);
                                        }
                                        towerPointData.setAttribute_types(attribute_types);
                                        towerPointData.setTowerType(towerType);
                                        towerPointData.setWayPointList(currentRecordPoints);
                                        PeiwangTaskManager.checkAndAddSafePoint(towerPointData);
                                        towerPointData.setTowerLat(String.valueOf(recordPoints.get(0).getLat()));
                                        towerPointData.setTowerLon(String.valueOf(recordPoints.get(0).getLon()));
                                        towerPointData.setTowerAbsoluteAltInMM((int) Math.round(recordPoints.get(0).getAlt() * 1000));
                                        towerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
                                        patch.currentTowerPointData = towerPointData;
                                    }
                                    for (int i = 0; i < lineAndTowerPatchList.size(); i++) {
                                        PeiWangLineAndTowerPatch patch = lineAndTowerPatchList.get(i);
                                        if (!patch.enable) {
                                            Log.w(TAG, "计算下一基塔的名称，舍弃了" + patch.lineName);
                                            continue;
                                        }
                                        String towerName = patch.towerName;
                                        int step = patch.increaseTowerNo ? 1 : -1;
                                        long currentTowerNumber = LineTowerTaskData.getCurrentTowerStepNumber(towerName);
                                        currentTowerNumber = currentTowerNumber == -99 ? -99 : currentTowerNumber + step;
                                        patch.towerName = LineTowerTaskData.getTpdTowerName(towerName, currentTowerNumber);
                                        currentTowerName = patch.towerName;
                                        String newTowerContent = GsonUtil.getJsonString(patch.currentTowerPointData);
                                        FileUtil.printLongText(TAG, "点位全采 创建新航迹文件" + "\n" + newTowerContent);
                                        if (FileUtil.writeToFileWithCreateDir(patch.currentTowerPointData.getTowerFile(), newTowerContent)) {
                                            Log.w(TAG, "保存航迹文件成功 ");
                                        } else {
                                            Log.e(TAG, "保存航迹文件失败 ");
                                            ToastUtils.setResultToToast("保存航迹文件失败 !");
                                        }
                                        File file = new File(patch.currentTowerPointData.getTowerFile());
                                        Log.i(TAG, "onSavePath :" + file.getAbsolutePath());
                                        if (file.exists()) {
                                            patch.currentTowerPointData.setCollected(true);
                                            if (lineTowerTaskDataForRecord != null && lineTowerTaskDataForRecord.getTask_id() != 0) {
                                                String result = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                                if (result == null) {
                                                    AudioPlayer.playMaicroVoice(mainActivity, MaicroVoice.point_file_upload_succeed, false);
                                                    Log.w(TAG, "航迹文件首次上传成功 ");
                                                } else {
                                                    Log.w(TAG, "航迹首次上传失败:" + result);
                                                    String result1 = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                                    if (result1 == null) {
                                                        Log.w(TAG, "航迹文件再次上传成功 ");
                                                        ToastUtils.setResultToToast("航迹上传成功！");
                                                    } else {
                                                        Log.w(TAG, "航迹再次上传失败:" + result);
                                                        ToastUtils.setResultToToast("航迹上传失败");
                                                        AudioPlayer.playMaicroVoice(mainActivity, MaicroVoice.point_file_upload_fail, false);
                                                    }
                                                }
                                            }
                                            mainActivity.addTowerPointData(patch.currentTowerPointData.getClone());
                                        }
                                    }
                                    if (mainActivity.ai_navgoing) {
                                        lineTowerTaskDataForRecord.setUpdateNextTower(true);
                                        lineTowerTaskDataForRecord.setOrUpdatePeiWangLineAndTowerPatchList(currentLineAndTowerPatchList);
                                    } else {
                                        PeiwangTaskManager.saveLinePatch(currentLineAndTowerPatchList);
                                    }
                                }
                            });
                            towerSaveCustomDialog.dismiss();
                            mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state);
                            isInRecordMode.set(false);
                            isPointRecording.set(false);
                            isDialogNeedClick = false;
                        }
                    });

                    if (currentTowerPointData == null) {
                        currentTowerPointData = new TowerPointData();
                        if (lineTowerTaskDataForRecord.getTower_no() != null) {
                            currentTowerPointData.setTowerName(lineTowerTaskDataForRecord.getTower_no());
                        } else {
                            currentTowerPointData.setTowerName(currentTowerName);
                        }
                    } else {
                        currentTowerPointData = new TowerPointData();
                        currentTowerPointData.setTowerName(currentTowerName);
                    }
                    currentTowerPointData.setLineName(lineTowerTaskDataForRecord.getLineName());
                    towerSaveCustomDialog.show(currentLineName, currentTowerPointData.getTowerName());
                } else {
                    Log.i(TAG, "记录航点数为0，直接退出");
                    isInRecordMode.set(false);
                    isPointRecording.set(false);
                    if (mainActivity.ai_navgoing) {
                        lineTowerTaskDataForRecord.setUpdateNextTower(true);
                    }
                    mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state);
                    isDialogNeedClick = false;
                }
            } else {
                Log.i(TAG, "配网塔顶采集，直接退出");
                if (isPeiWangRecord() && !inCollectionTask && currentTowerPointDataList.size() > 1) {
                    updatePreTowerPatchData(mainActivity);
                } else {
                    updatePreTowerData(mainActivity);
                }
                isInRecordMode.set(false);
                isPointRecording.set(false);
                if (bindTaskInfo != null) {
                    mainActivity.refreshRecordPointState(false, MaicroWorkState.MAICRO_WORK_STATE_BACK.state);
                } else {
                    if (mainActivity.ai_navgoing) {
                        mainActivity.refreshRecordPointState(true, MaicroWorkState.MAICRO_WORK_STATE_TO_RESTART.state);
                    } else {
                        mainActivity.refreshRecordPointState(false, MaicroWorkState.MAICRO_WORK_STATE_DISABLE.state);
                    }
                }
                isDialogNeedClick = false;
            }

        }


    }

    public void destroyOnUIThread() {
        recordPoints.clear();
        isDialogNeedClick = false;
        isInRecordMode.set(false);
        isPointRecording.set(false);
        inCollectionTask = false;
        isCollectWithTower = false;
        currentLineAndTowerPatchList.clear();
        currentTowerPointDataList.clear();
        currentTowerPointData = null;
        tmpCollectingTowerPointData = null;
        currentTowerName = "#001";
        currentLineName = null;
        lineTowerTaskDataForRecord = new LineTowerTaskData();
        preRecordPoint = null;
        if (chosenTowerDatas != null) {
            chosenTowerDatas.clear();
        }
        bindTaskInfo = null;
        preTowerExtraPoints.clear();
        isAllowAddExtraPoint = false;
        isDialogNeedClick = false;
        dismissDialogOnUiThread();
    }


    public boolean isPeiWangRecord() {
        return App.getInstance().getLoginUserDetailData().getSceneId() == SceneMode.SCENE_MODE_PD.sceneId;
    }

    private boolean isShuDianRecord() {
        return App.getInstance().getLoginUserDetailData().getSceneId() == SceneMode.SCENE_MODE_SD.sceneId;
    }

    //1 ==直线  ， 2 == 耐张无跳线 ， 3 == 耐张单跳线
    public int getShuDianRecordTowerType() {
        return pointRecordSettingDialog.sd_tower_type;
    }

    //安全点采集：分为塔顶采塔和点位全采两种
    //如果是塔顶采点并且允许采其他点位，则选择是上基塔还是下基塔；
    //上基塔的话如果不是首采塔则加在preTowerExtraPoints中，首塔则不能在上基塔上加点位
    //下基塔就加在recordPoints中
    //如果是点位全采，则直接加在recordPoints中
    public void recordNormalPoint(MainActivity context, boolean simulationOff) {
        if (!isInRecordMode.get()) {
            return;
        }
        if (isDialogNeedClick) {
            Log.i(TAG, "recordNormalPoint失败，当前需要先处理弹框");
            return;
        }
        if (isPeiWangRecord() && pointRecordMode() == 0 && !isAllowAddExtraPoint) {
            ToastUtils.setResultToToast("单采塔顶只允许拍照");
            return;
        }
        if (isPointRecording.compareAndSet(false, true)) {
            if (rtkNotOK(simulationOff)) {
                AudioPlayer.playMaicroVoice(context, MaicroVoice.rtk_sensor_error, false);
                isPointRecording.set(false);
                return;
            }
            AiriaDroneStatus airiaDroneStatus = AiriaDroneStatus.getCopyDroneStatus();
            if (!airiaDroneStatus.onFlying) {
                AudioPlayer.playMaicroVoice(context, MaicroVoice.no_record_on_ground, false);
                isPointRecording.set(false);
                return;
            }
            PointSimpleData pointSimpleData = new PointSimpleData();
            pointSimpleData.setLat(airiaDroneStatus.latitude);
            pointSimpleData.setLon(airiaDroneStatus.longitude);
            pointSimpleData.setRtkPositionSolution(AiriaDroneStatus.getDroneStatus().rtkPositionSolution.name());
            try {
                if (simulationOff) {
                    pointSimpleData.setAlt(airiaDroneStatus.absolutAlt);
                    ToastUtils.setResultToToast("记录了海拔高度:" + pointSimpleData.getAlt());
                } else {
                    pointSimpleData.setAlt(airiaDroneStatus.relativeAlt);
                    ToastUtils.setResultToToast("记录了起飞高度:" + pointSimpleData.getAlt());
                }
            } catch (Exception e) {
                e.printStackTrace();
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
            pointSimpleData.setDevicePartName("安全点");
            pointSimpleData.setManualAdd(true);
            pointSimpleData.setShoot(false);
            pointSimpleData.setFocalLength(AiriaCamera.Companion.getFocalLength());
            if (isPeiWangRecord() && pointRecordMode() == 0) {
                //在塔顶采点模式下打安全点处理
                alert = new AlertDialog.Builder(context)
                        .setTitle("请选择安全点添加杆塔")
                        .setSingleChoiceItems(new String[]{"上一级塔", "下一级塔"},
                                0, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        if (which == 0) {
                                            //第一个塔，没有上一级塔
                                            if (lineTowerTaskDataForRecord.getTowerCount() == 0) {
                                                ToastUtils.setResultToToast("第一个塔，没有上一级塔!");
                                                return;
                                            }
                                            preTowerExtraPoints.add(pointSimpleData);
                                        } else {
                                            recordPoints.add(pointSimpleData);
                                        }
                                        alert.dismiss();
                                        Log.i(TAG, "采集了安全点" + GsonUtil.toPrettyFormat(pointSimpleData));
                                        AudioPlayer.playMaicroVoice(context, MaicroVoice.success_check, false);
                                        isPointRecording.set(false);
                                    }
                                })
                        .setNegativeButton("取消", (dialogInterface, i) -> {
                            alert.dismiss();
                            isPointRecording.set(false);
                        })
                        .show();
                alert.setCanceledOnTouchOutside(false);
            } else {
                if (preRecordPoint != null && preRecordPoint.isTooCloseTo(pointSimpleData)) {
                    AudioPlayer.playMaicroVoice(context, MaicroVoice.point_too_close, false);
                    isPointRecording.set(false);
                    return;
                }
                preRecordPoint = pointSimpleData.getCopy();
                recordPoints.add(preRecordPoint);
                Log.i(TAG, "采集了安全点" + GsonUtil.toPrettyFormat(preRecordPoint));
                AudioPlayer.playMaicroVoice(context, MaicroVoice.success_check, false);
                isPointRecording.set(false);
            }
        } else {
            Log.e(TAG, "正在处理采点中，请稍后再试");
        }

    }

    /**
     * 强判定，仿真未开启必须进行RTK检查
     *
     * @param simulationOff 仿真比否关闭
     * @return
     */
    private boolean rtkNotOK(boolean simulationOff) {
        if (simulationOff && (!AiriaDroneStatus.getDroneStatus().rtkUsed
                || RTKPositioningSolution.FIXED_POINT !=
                AiriaDroneStatus.getDroneStatus().rtkPositionSolution
                || AiriaDroneStatus.getDroneStatus().absolutAlt == null)) {
            return true;
        }
        return false;
    }

    //拍照点采集
    //点位全采：记录拍照点并赋值为上一点位用于判断是否与当前点位过近
    //塔顶采点：分为塔顶点位和新拍照点
    //新拍照点与安全点位的逻辑一致，按需求加在上一基塔和下一基塔上
    //塔顶点位则是弹出杆塔信息确认框和保存航迹文件
    public void recordShotPoint(MainActivity context, boolean simulationOff) {
        if (!isInRecordMode.get()) {
            return;
        }
        if (isDialogNeedClick) {
            Log.i(TAG, "recordShotPoint失败，当前需要先处理弹框");
            return;
        }
        if (isPointRecording.compareAndSet(false, true)) {
            if (rtkNotOK(simulationOff)) {
                AudioPlayer.playMaicroVoice(context, MaicroVoice.rtk_sensor_error, false);
                isPointRecording.set(false);
                return;
            }
            AiriaDroneStatus airiaDroneStatus = AiriaDroneStatus.getCopyDroneStatus();
            if (!airiaDroneStatus.onFlying && !BuildConfig.DEBUG) {
                AudioPlayer.playMaicroVoice(context, MaicroVoice.no_record_on_ground, false);
                ToastUtils.setResultToToast("暂不支持在地面上采点");
                isPointRecording.set(false);
                return;
            }
            PointSimpleData pointSimpleData = new PointSimpleData();
            pointSimpleData.setLat(airiaDroneStatus.latitude);
            pointSimpleData.setLon(airiaDroneStatus.longitude);
            pointSimpleData.setRtkPositionSolution(AiriaDroneStatus.getDroneStatus().rtkPositionSolution.name());
            try {
                if (simulationOff) {
                    pointSimpleData.setAlt(airiaDroneStatus.absolutAlt);
                    ToastUtils.setResultToToast("记录了海拔高度:" + pointSimpleData.getAlt());
                } else {
                    pointSimpleData.setAlt(airiaDroneStatus.relativeAlt);
                    ToastUtils.setResultToToast("记录了起飞高度:" + pointSimpleData.getAlt());
                }
            } catch (Exception e) {
                e.printStackTrace();
                pointSimpleData.setAlt(airiaDroneStatus.relativeAlt);
                ToastUtils.setResultToToast("记录了起飞高度:" + pointSimpleData.getAlt());
            }

            pointSimpleData.setGimbalPitch(airiaDroneStatus.gimbalPitch);
            double tmpAngle = airiaDroneStatus.aircraftYaw + airiaDroneStatus.gimbalYawRelative;
            if (tmpAngle > 180) {
                tmpAngle = (tmpAngle - 360);
            } else if (tmpAngle < -180) {
                tmpAngle = tmpAngle + 360;
            }
            pointSimpleData.setHead(tmpAngle);
            pointSimpleData.setShoot(true);
            pointSimpleData.setMediaName("");
            pointSimpleData.setManualAdd(true);
            pointSimpleData.setFocalLength(AiriaCamera.Companion.getFocalLength());
            pointSimpleData.setCameraSource(airiaDroneStatus.cameraVideoStreamSourceType.name());
            if (pointRecordMode() == 1) {
                //全采

                //安全点不得于上一个点过近，因为会被融合掉
                if (preRecordPoint != null && !preRecordPoint.getShoot() && preRecordPoint.isTooCloseTo(pointSimpleData)) {
                    AudioPlayer.playMaicroVoice(context, MaicroVoice.point_too_close, false);
                    isPointRecording.set(false);
                    return;
                }

                //拍照点过近，最多允许3个，一般适用于单点多拍的点位
                if (recordPoints.size() > 0) {
                    if (recordPoints.get(recordPoints.size() - 1).isTooCloseTo(pointSimpleData)) {
                        closeShootPointCount++;
                        if (closeShootPointCount > 3) {
                            AudioPlayer.playMaicroVoice(context, MaicroVoice.no_more_than_four_photos, false);
                            isPointRecording.set(false);
                            return;
                        }
                    } else {
                        closeShootPointCount = 0;
                    }
                }
                String filePath = App.getInstance().getRecordPointPhotoPreviewFolderPath() +
                        DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + ".jpg";
                pointSimpleData.setShotPointPack(MaicroTowerPointAndPhotoRecorder.writePreview(filePath));
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        //保存采点截图
                        Bitmap bitmap = context.getAircraftCameraBitmap(960, 720);
                        BitmapUtil.saveBitmap(bitmap, filePath);
                        pointSimpleData.setRecordPhotoPreviewPath(filePath);
                        String devicePart = AiProvider.getINSTANCE().getTargetFromBitmap(bitmap);
                        pointSimpleData.setDevicePartName(devicePart);
                        bitmap.recycle();
                        preRecordPoint = pointSimpleData.getCopy();
                        recordPoints.add(preRecordPoint);
                        AudioPlayer.playMaicroVoice(context, MaicroVoice.success_check, false);
                        Log.i(TAG, "采集了拍照点" + GsonUtil.toPrettyFormat(preRecordPoint));
                        ToastUtils.setResultToToast("采集拍照点成功");
                        isPointRecording.set(false);
                    }
                });

            } else if (pointRecordMode() == 0) {
                //配网塔顶采塔
                Log.i(TAG, "recordShotPoint :" + chosenTowerDatas);
                if (inCollectionTask && isCollectWithTower) {
                    recordPeiwangTaskTower(context, pointSimpleData);
                } else {
                    String filePath = App.getInstance().getRecordPointPhotoPreviewFolderPath() +
                            DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()) + ".jpg";
                    AiriaThreadPoolManager.execute(() -> {
                        //保存采点截图
                        Bitmap bitmap = context.getAircraftCameraBitmap(960, 720);
                        BitmapUtil.saveBitmap(bitmap, filePath);
                        pointSimpleData.setRecordPhotoPreviewPath(filePath);
                    });
                    runOnMainActivity(context, new Runnable() {
                        @Override
                        public void run() {
                            if (isAllowAddExtraPoint) {
                                alert = new AlertDialog.Builder(context)
                                        .setTitle("请选择拍照点类型")
                                        .setSingleChoiceItems(new String[]{"塔顶采点", "单独拍照点"},
                                                0, new DialogInterface.OnClickListener() {
                                                    @Override
                                                    public void onClick(DialogInterface dialog, int which) {
                                                        if (which == 0) {
                                                            alert.dismiss();
                                                            showTowerTopRecordDialog(context, pointSimpleData);
                                                        } else {
                                                            alert.dismiss();
                                                            /*
                                                            alert = new AlertDialog.Builder(context)
                                                                    .setTitle("请选择拍照点添加杆塔")
                                                                    .setSingleChoiceItems(new String[]{"上一级塔", "下一级塔"},
                                                                            0, new DialogInterface.OnClickListener() {
                                                                                @Override
                                                                                public void onClick(DialogInterface dialog, int which) {
                                                                                    pointSimpleData.setDevicePartName("新拍照点");
                                                                                    if (which == 0) {
                                                                                        //第一个塔，没有上一级塔
                                                                                        if (lineTowerTaskDataForRecord.getTowerCount() == 0) {
                                                                                            ToastUtils.setResultToToast("第一个塔，没有上一级塔!");
                                                                                            return;
                                                                                        }
                                                                                        preTowerExtraPoints.add(pointSimpleData);
                                                                                    } else {
                                                                                        recordPoints.add(pointSimpleData);
                                                                                    }
                                                                                    alert.dismiss();
                                                                                    AudioPlayer.playMaicroVoice(context, MaicroVoice.success_check, false);
                                                                                    isPointRecording.set(false);
                                                                                }
                                                                            })
                                                                    .setNegativeButton("取消", (dialogInterface, i) -> {
                                                                        alert.dismiss();
                                                                        isPointRecording.set(false);
                                                                    })
                                                                    .show();
                                                            alert.setCanceledOnTouchOutside(false);
                                                            */
                                                            SelectPartNameDialog selectPartNameDialog = new SelectPartNameDialog(context, new SelectPartNameDialog.SelectResult() {
                                                                @Override
                                                                public void result(int position, String devicePartName) {
                                                                    pointSimpleData.setDevicePartName(devicePartName);
                                                                    if (true) {
                                                                        Log.i(TAG, "拍照信息是否为空22 " + (TempUtil.temp_spp != null));
                                                                        pointSimpleData.setShotPointPack(TempUtil.temp_spp != null ? TempUtil.temp_spp : null);
                                                                    }
                                                                    if (position == 0) {
                                                                        //第一个塔，没有上一级塔
                                                                        if (lineTowerTaskDataForRecord.getTowerCount() == 0) {
                                                                            ToastUtils.setResultToToast("第一个塔，没有上一级塔!");
                                                                            return;
                                                                        }
                                                                        preTowerExtraPoints.add(pointSimpleData);
                                                                    } else {
                                                                        recordPoints.add(pointSimpleData);
                                                                    }
                                                                    alert.dismiss();
                                                                    AudioPlayer.playMaicroVoice(context, MaicroVoice.success_check, false);
                                                                    isPointRecording.set(false);
                                                                }

                                                                @Override
                                                                public void cancel() {
                                                                    isPointRecording.set(false);
                                                                }
                                                            });
                                                            selectPartNameDialog.show();
                                                        }
                                                    }
                                                })
                                        .setNegativeButton("取消", (dialogInterface, i) -> {
                                            alert.dismiss();
                                            isPointRecording.set(false);
                                        })
                                        .show();
                                alert.setCanceledOnTouchOutside(false);
                            } else {
                                showTowerTopRecordDialog(context, pointSimpleData);
                            }
                        }
                    });
                }
            }
        } else {
            Log.e(TAG, "正在处理采点中，请稍后再试");
        }
    }

    private void showTowerTopRecordDialog(MainActivity context, PointSimpleData pointSimpleData) {
        Log.i(TAG, "是否为绕塔七点位：" + (pointRecordSettingDialog.pointType == 1));
        if (pointRecordSettingDialog.pointType == 1) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    TowerAngleSlopDegreeHandler.getInstance().resetParams(lineTowerTaskDataForRecord);
                    int count = 3;
                    try {
                        while (count-- > 0) {
                            Bitmap bitmap = context.getAircraftCameraBitmap(AiProvider.getINSTANCE().getBitmapWH().width, AiProvider.getINSTANCE().getBitmapWH().height);
                            List<Result> resultList = AiriaDetectUtil.INSTANCE.identify(bitmap, 3);
                            context.handleAiResults(resultList, new int[]{}, true, AiProvider.getINSTANCE().getBitmapWH().width, AiProvider.getINSTANCE().getBitmapWH().height, "智能采塔识别方向阶段");
                            TowerAngleSlopDegreeHandler.getInstance().fixNextTowerDirection(lineTowerTaskDataForRecord, resultList);
                            Thread.sleep(200);
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            });
        }
        if (recordNameDialog != null && recordNameDialog.isShowing()) {
            recordNameDialog.dismiss();
        }
        if (isPeiWangRecord() && !inCollectionTask && currentTowerPointDataList.size() > 1) {
            for (int i = 0; i < currentLineAndTowerPatchList.size(); i++) {
                PeiWangLineAndTowerPatch patch = currentLineAndTowerPatchList.get(i);
                if (!patch.enable) {
                    Log.w(TAG, "计算下一基塔的名称，舍弃了" + patch.lineName);
                    continue;
                }
                String towerName = patch.towerName;
                int step = patch.increaseTowerNo ? 1 : -1;
                long currentTowerNumber = LineTowerTaskData.getCurrentTowerStepNumber(towerName);
                currentTowerNumber = currentTowerNumber == -99 ? -99 : currentTowerNumber + step;
                patch.towerName = LineTowerTaskData.getTpdTowerName(towerName, currentTowerNumber);
                currentTowerName = patch.towerName;
            }
            //此处towerName自动加1，最好保存一次
            PeiwangTaskManager.saveLinePatch(currentLineAndTowerPatchList);
        } else {
            if (currentTowerPointData == null) {
                if (lineTowerTaskDataForRecord.getTower_no() != null) {
                    currentTowerName = lineTowerTaskDataForRecord.getTower_no();
                } else {
                    currentTowerName = "#001";
                }
            } else {
                String towerName = currentTowerName;
                lineTowerTaskDataForRecord.setTowerNoOrderIncreasing(pointRecordSettingDialog.towerSort == 0);
                LineTowerTaskData.setNextTowerName(towerName, lineTowerTaskDataForRecord);
                currentTowerName = lineTowerTaskDataForRecord.getTmpNavTpd().getTowerName();
            }
        }
        recordNameDialog = new RecordNameDialog(context, pointRecordSettingDialog.pointType == 0,
                CustomDialog.ratioOfWidth(0.72F), CustomDialog.ratioOfHeight(0.6F), "输入杆塔名称", "#001",
                "新建杆塔", "取消", currentTowerName, currentLineName,
                currentLineAndTowerPatchList, bindTaskInfo, new RecordNameDialog.onClickCallback() {
            @Override
            public String checkContent() {
                final String towerName = recordNameDialog.getTowerName();
                final String lineName = recordNameDialog.getLineName();
                File file = new File(App.getInstance().getPdRecordPointFolderPath()
                        + lineName + "/");
                String[] towerNames = file.list(new FilenameFilter() {
                    @Override
                    public boolean accept(File dir, String name) {
                        return name.contains(towerName);
                    }
                });
                if (towerNames != null && towerNames.length > 0) {
                    return "当前杆塔已经采过了，如果确认覆盖旧航迹的话，请长按按钮";
                }
                return null;
            }

            @Override
            public void onPositiveClick() {
                if (isPeiWangRecord() && !inCollectionTask && currentLineAndTowerPatchList.size() > 1) {
                    updatePreTowerPatchData(context);
                    currentTowerPointDataList.clear();
                    for (int i = 0; i < currentLineAndTowerPatchList.size(); i++) {
                        PeiWangLineAndTowerPatch peiWangLineAndTowerPatch = currentLineAndTowerPatchList.get(i);
                        if (!peiWangLineAndTowerPatch.enable) {
                            Log.w(TAG, "保存本塔航迹时，舍弃了" + peiWangLineAndTowerPatch.lineName);
                            continue;
                        }
                        List<PointSimpleData> tmpRecordPoints = new ArrayList<>(recordPoints);
                        PointSimpleData tmpRecordPoint = pointSimpleData.getCopy();
                        String towerName = peiWangLineAndTowerPatch.towerName;
                        if (!towerName.startsWith("#")) {
                            towerName = towerName.replace("#", "");
                            towerName = "#" + towerName;
                        }
                        String lineName = peiWangLineAndTowerPatch.lineName;
                        currentTowerName = towerName;
                        currentLineName = lineName;
                        SharedPreferencesUtil.setSpLastRecordPdLineName(context, currentLineName);
                        Log.i(TAG, "采集了拍照点" + GsonUtil.toPrettyFormat(tmpRecordPoint));
                        TowerPointData currentTowerPointData = new TowerPointData();
                        currentTowerPointData.setCreatedTime(DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
                        currentTowerPointData.setTowerName(currentTowerName);
                        currentTowerPointData.setLineName(currentLineName);
                        currentTowerPointData.setTowerLat(String.valueOf(tmpRecordPoint.getLat()));
                        currentTowerPointData.setTowerLon(String.valueOf(tmpRecordPoint.getLon()));
                        currentTowerPointData.setTowerAbsoluteAltInMM((int) Math.round(tmpRecordPoint.getAlt() * 1000));
                        currentTowerPointData.setName(currentTowerPointData.getLineName() + App.APPEND_STR + currentTowerPointData.getTowerName());
                        currentTowerPointData.setTowerFile(App.getInstance().getPdRecordPointFolderPath() + currentTowerPointData.getLineName() + "/" + currentTowerPointData.getName() + ".json");
                        currentTowerPointData.setTowerType(recordNameDialog.getTowerType());
                        TowerShotStrategy towerShotStrategy;
                        List<PointSimpleData> closePwPoints;
                        if (pointRecordSettingDialog.pointType == 1) {
                            towerShotStrategy = TowerShotStrategy.get7PTowerShotStrategy(towerName, currentLineName, recordNameDialog.getTowerSideShootCount(), false,
                                    true, true, true, recordNameDialog.isAllowSurroundLeftFront(), recordNameDialog.isAllowSurroundRightBack(), false, false, recordNameDialog.isAllowSurroundRightFront(), recordNameDialog.isAllowSurroundLeftBack(), recordNameDialog.getAttribute_types(), recordNameDialog.getTowerType(), 3, -15, false, false, 0, towerName);
                            closePwPoints = WayPointKit.Companion.getDiagonalClosePwPoints(pointSimpleData, towerShotStrategy, lineTowerTaskDataForRecord, peiWangLineAndTowerPatch.increaseTowerNo);
                        } else {
                            towerShotStrategy = TowerShotStrategy.get6pTowerShotStrategy(towerName, currentLineName, recordNameDialog.getTowerSideShootCount(), true,
                                    true, recordNameDialog.isAllowSurroundRight(), recordNameDialog.isAllowSurroundFront(),
                                    recordNameDialog.isAllowSurroundLeft(), recordNameDialog.isAllowSurroundBack(), false, false,
                                    recordNameDialog.isAllowSurroundNextTower(), -27, recordNameDialog.getAttribute_types(), recordNameDialog.getTowerType(), -1, null, towerName);
                            closePwPoints = WayPointKit.Companion.getClosePwPoints(pointSimpleData, towerShotStrategy);
                        }
                        /**
                         * 由于在上面初始化PointSimpleData时 赋值了recordPhotoPreviewPath
                         * 除了塔头上侧，其他的位置是没有照片的，因此其他点recordPhotoPreviewPath要置为空
                         * 同时记得给塔头上侧赋值拍照信息，用于后面导出使用
                         */
                        if (true) {
                            Log.i(TAG, "拍照信息是否为空33 " + (TempUtil.temp_spp != null));
                            for (int j = 0; j < closePwPoints.size(); j++) {
                                if (TextUtils.equals(closePwPoints.get(j).getDevicePartName(), "塔头上侧")) {
                                    closePwPoints.get(j).setShotPointPack(TempUtil.temp_spp != null ? TempUtil.temp_spp : null);
                                } else {
                                    closePwPoints.get(j).setRecordPhotoPreviewPath("");
                                }
                            }
                        }
                        tmpRecordPoints.addAll(closePwPoints);
                        if (isPeiWangRecord()) {
                            currentTowerPointData.setTowerType(towerShotStrategy.towerType);
                            currentTowerPointData.setAttribute_types(towerShotStrategy.attribute_types);
                        }
                        currentTowerPointData.setWayPointList(tmpRecordPoints);
                        currentTowerPointData.setFilled(true);
                        currentTowerPointData.setPw(true);
                        currentTowerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
                        for (int i1 = 0; i1 < currentTowerPointData.getWayPointList().size(); i1++) {
                            PointSimpleData simpleData = currentTowerPointData.getWayPointList().get(i1);
                            if (simpleData.getShoot()) {
                                simpleData.setMediaName(currentTowerPointData.getName() + App.APPEND_STR
                                        + simpleData.getDevicePartName() + ".JPG");
                            }
                        }
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                String newTowerContent = GsonUtil.getJsonString(currentTowerPointData);
                                FileUtil.printLongText("WP", "塔顶采塔 创建新航迹文件" + "\n" + newTowerContent);
                                if (FileUtil.writeToFileWithCreateDir(currentTowerPointData.getTowerFile(), newTowerContent)) {
                                    File file = new File(currentTowerPointData.getTowerFile());
                                    if (file.exists()) {
                                        Log.w(TAG, "保存航迹文件成功 ");
                                        AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_save);
                                        currentTowerPointData.setCollected(true);
                                        if (lineTowerTaskDataForRecord != null && lineTowerTaskDataForRecord.getTask_id() != 0) {
                                            String result = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                            if (result == null) {
                                                AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_upload_succeed, false);
                                                Log.w(TAG, "航迹文件首次上传成功 ");
                                            } else {
                                                Log.w(TAG, "航迹首次上传失败:" + result);
                                                String result1 = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                                if (result1 == null) {
                                                    Log.w(TAG, "航迹文件再次上传成功 ");
                                                    ToastUtils.setResultToToast("航迹上传成功！");
                                                } else {
                                                    Log.w(TAG, "航迹再次上传失败:" + result);
                                                    ToastUtils.setResultToToast("航迹上传失败");
                                                    AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_upload_fail, false);
                                                }
                                            }
                                        }
                                        context.addTowerPointData(currentTowerPointData.getClone());
                                        currentTowerPointDataList.add(currentTowerPointData);
                                    } else {
                                        Log.w(TAG, "保存航迹文件失败 ");
                                    }
                                } else {
                                    Log.e(TAG, "保存航迹文件失败 ");
                                    ToastUtils.setResultToToast("保存航迹文件失败 !");
                                }
                            }
                        });
                    }
                    recordPoints.clear();
                    lineTowerTaskDataForRecord.setTowerCount(lineTowerTaskDataForRecord.getTowerCount() + 1);
                } else {
                    updatePreTowerData(context);
                    PointSimpleData tmpRecordPoint = pointSimpleData.getCopy();
                    String towerName = recordNameDialog.getTowerName();
                    if (!towerName.startsWith("#")) {
                        towerName = towerName.replace("#", "");
                        towerName = "#" + towerName;
                    }
                    String lineName = recordNameDialog.getLineName();
                    currentTowerName = towerName;
                    currentLineName = lineName;
                    PeiwangTaskManager.refreshTaskLineInfo(lineTowerTaskDataForRecord, currentLineName);
                    Log.i(TAG, "采集了拍照点" + GsonUtil.toPrettyFormat(tmpRecordPoint));
                    currentTowerPointData = new TowerPointData();
                    currentTowerPointData.setCreatedTime(DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
                    currentTowerPointData.setTowerName(currentTowerName);
                    currentTowerPointData.setLineName(currentLineName);
                    currentTowerPointData.setTowerLat(String.valueOf(tmpRecordPoint.getLat()));
                    currentTowerPointData.setTowerLon(String.valueOf(tmpRecordPoint.getLon()));
                    currentTowerPointData.setTowerAbsoluteAltInMM((int) Math.round(tmpRecordPoint.getAlt() * 1000));
                    currentTowerPointData.setName(currentTowerPointData.getLineName() + App.APPEND_STR + currentTowerPointData.getTowerName());
                    currentTowerPointData.setTowerFile(App.getInstance().getPdRecordPointFolderPath() + currentTowerPointData.getLineName() + "/" + currentTowerPointData.getName() + ".json");
                    currentTowerPointData.setTowerType(recordNameDialog.getTowerType());
                    TowerShotStrategy towerShotStrategy;
                    List<PointSimpleData> closePwPoints;
                    if (pointRecordSettingDialog.pointType == 1) {
                        towerShotStrategy = TowerShotStrategy.get7PTowerShotStrategy(towerName, currentLineName, recordNameDialog.getTowerSideShootCount(), false,
                                true, true, true, recordNameDialog.isAllowSurroundLeftFront(), recordNameDialog.isAllowSurroundRightBack(), false, false, recordNameDialog.isAllowSurroundRightFront(), recordNameDialog.isAllowSurroundLeftBack(), recordNameDialog.getAttribute_types(), recordNameDialog.getTowerType(), 3, -15, false, false, 0, towerName);
                        closePwPoints = WayPointKit.Companion.getDiagonalClosePwPoints(pointSimpleData, towerShotStrategy, lineTowerTaskDataForRecord, pointRecordSettingDialog.towerSort == 0);
                    } else {
                        towerShotStrategy = TowerShotStrategy.get6pTowerShotStrategy(towerName, currentLineName, recordNameDialog.getTowerSideShootCount(), true,
                                true, recordNameDialog.isAllowSurroundRight(), recordNameDialog.isAllowSurroundFront(),
                                recordNameDialog.isAllowSurroundLeft(), recordNameDialog.isAllowSurroundBack(), false, false,
                                recordNameDialog.isAllowSurroundNextTower(), -27, recordNameDialog.getAttribute_types(), recordNameDialog.getTowerType(), -1, null, towerName);
                        closePwPoints = WayPointKit.Companion.getClosePwPoints(pointSimpleData, towerShotStrategy);
                    }
                    /**
                     * 由于在上面初始化PointSimpleData时 赋值了recordPhotoPreviewPath
                     * 除了塔头上侧，其他的位置是没有照片的，因此其他点recordPhotoPreviewPath要置为空
                     * 同时记得给塔头上侧赋值拍照信息，用于后面导出使用
                     */
                    if (true) {
                        Log.i(TAG, "拍照信息是否为空33 " + (TempUtil.temp_spp != null));
                        for (int j = 0; j < closePwPoints.size(); j++) {
                            if (TextUtils.equals(closePwPoints.get(j).getDevicePartName(), "塔头上侧")) {
                                closePwPoints.get(j).setShotPointPack(TempUtil.temp_spp != null ? TempUtil.temp_spp : null);
                            } else {
                                closePwPoints.get(j).setRecordPhotoPreviewPath("");
                            }
                        }
                    }
                    recordPoints.addAll(closePwPoints);
                    if (isPeiWangRecord()) {
                        currentTowerPointData.setTowerType(towerShotStrategy.towerType);
                        currentTowerPointData.setAttribute_types(towerShotStrategy.attribute_types);
                        SharedPreferencesUtil.setSpLastRecordPdLineName(context, currentLineName);
                    } else {
                        SharedPreferencesUtil.setSpLastRecordSdLineName(context, currentLineName);
                    }
                    currentTowerPointData.setWayPointList(recordPoints);
                    currentTowerPointData.setFilled(true);
                    currentTowerPointData.setPw(true);
                    currentTowerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
                    for (int i = 0; i < currentTowerPointData.getWayPointList().size(); i++) {
                        PointSimpleData simpleData = currentTowerPointData.getWayPointList().get(i);
                        if (simpleData.getShoot()) {
                            simpleData.setMediaName(currentTowerPointData.getName() + App.APPEND_STR
                                    + simpleData.getDevicePartName() + ".JPG");
                        }
                    }
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            String newTowerContent = GsonUtil.getJsonString(currentTowerPointData);
                            FileUtil.printLongText("WP", "塔顶采塔 创建新航迹文件" + "\n" + newTowerContent);
                            if (FileUtil.writeToFileWithCreateDir(currentTowerPointData.getTowerFile(), newTowerContent)) {
                                File file = new File(currentTowerPointData.getTowerFile());
                                if (file.exists()) {
                                    Log.w(TAG, "保存航迹文件成功 ");
                                    AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_save);
                                    currentTowerPointData.setCollected(true);
                                    lineTowerTaskDataForRecord.setTowerCount(lineTowerTaskDataForRecord.getTowerCount() + 1);
                                    if (lineTowerTaskDataForRecord != null && lineTowerTaskDataForRecord.getTask_id() != 0) {
                                        String result = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                        if (result == null) {
                                            Log.w(TAG, "航迹文件首次上传成功 ");
                                            AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_upload_succeed, false);
                                        } else {
                                            Log.w(TAG, "航迹首次上传失败:" + result);
                                            String result1 = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                            if (result1 == null) {
                                                Log.w(TAG, "航迹文件再次上传成功 ");
                                                ToastUtils.setResultToToast("航迹上传成功！");
                                            } else {
                                                Log.w(TAG, "航迹再次上传失败:" + result);
                                                ToastUtils.setResultToToast("航迹上传失败");
                                                AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_upload_fail, false);
                                            }
                                        }
                                    }
                                    context.addTowerPointData(currentTowerPointData.getClone());
                                }
                            } else {
                                Log.e(TAG, "保存航迹文件失败 ");
                                ToastUtils.setResultToToast("保存航迹文件失败 !");
                            }
                            recordPoints.clear();
                        }
                    });
                }
                recordNameDialog.dismiss();
                isPointRecording.set(false);
            }

            @Override
            public void onPositiveLongClick() {
                this.onPositiveClick();
            }

            @Override
            public void onNegativeClick() {
                recordNameDialog.dismiss();
                isPointRecording.set(false);
            }
        });
        recordNameDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                context.clearTrackingView();
            }
        });
        recordNameDialog.show();
    }

    private void updatePreTowerData(MainActivity context) {
        boolean isPreNotEmpty = !preTowerExtraPoints.isEmpty();
        if (currentTowerPointData != null) {
            //存在上一级塔有新增点的情况，将新增点加到航迹中，并在服务器上更新
            TowerPointData preTowerPointData = currentTowerPointData.getCloneForPointRecord();
            AiriaThreadPoolManager.execute(() -> {
                if (isPreNotEmpty) {
                    for (int i = 0; i < preTowerExtraPoints.size(); i++) {
                        PointSimpleData preTowerExtraPoint = preTowerExtraPoints.get(i);
                        if (preTowerExtraPoint.getShoot()) {
                            preTowerExtraPoint.setMediaName(preTowerPointData.getName() + App.APPEND_STR
                                    + preTowerExtraPoint.getDevicePartName() + ".JPG");
                        }
                    }
                    preTowerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
                    preTowerPointData.getWayPointList().addAll(preTowerExtraPoints);
                }
                boolean isAddSafePoint = PeiwangTaskManager.checkAndAddSafePoint(preTowerPointData);
                if (isPreNotEmpty || isAddSafePoint) {
                    //此时上一次的航迹文件有更新，航迹列表也需要进行更新
                    context.removeLastTowerPointData();
                    context.addTowerPointData(preTowerPointData.getClone());
                    preTowerExtraPoints.clear();
                    String newTowerContent = GsonUtil.getJsonString(preTowerPointData);
                    FileUtil.printLongText("WP", "更新航迹文件" + "\n" + newTowerContent);
                    if (FileUtil.writeToFileWithCreateDir(preTowerPointData.getTowerFile(), newTowerContent)) {
                        File file = new File(preTowerPointData.getTowerFile());
                        if (file.exists()) {
                            Log.w(TAG, "上一级塔新添加点更新成功 ");
                            ToastUtils.setResultToToast("上一级塔新添加点更新成功！");
                            preTowerPointData.setCollected(true);
                            if (lineTowerTaskDataForRecord != null && lineTowerTaskDataForRecord.getTask_id() != 0) {
                                String result = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                if (result == null) {
                                    Log.w(TAG, "上一级塔新添加点首次上传成功 ");
                                } else {
                                    Log.w(TAG, "上一级塔新添加点首次上传失败:" + result);
                                    String result1 = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                    if (result1 == null) {
                                        Log.w(TAG, "上一级塔新添加点再次上传成功 ");
                                        ToastUtils.setResultToToast("上一级塔新添加点上传成功！");
                                    } else {
                                        Log.w(TAG, "上一级塔新添加点再次上传失败:" + result);
                                        ToastUtils.setResultToToast("上一级塔新添加点上传失败");
                                    }
                                }
                            }
                        } else {
                            Log.w(TAG, "上一级塔新添加点更新失败 ");
                            ToastUtils.setResultToToast("上一级塔新添加点更新失败！");
                        }
                    } else {
                        Log.e(TAG, "保存航迹文件失败 ");
                        ToastUtils.setResultToToast("保存航迹文件失败 !");
                    }
                }
            });
        }
    }

    private void updatePreTowerPatchData(MainActivity context) {
        boolean isPreNotEmpty = !preTowerExtraPoints.isEmpty();
        for (int i = 0; i < currentTowerPointDataList.size(); i++) {
            TowerPointData towerPointData = currentTowerPointDataList.get(i);
            //存在上一级塔有新增点的情况，将新增点加到航迹中，并在服务器上更新
            TowerPointData preTowerPointData = towerPointData.getCloneForPointRecord();
            AiriaThreadPoolManager.execute(() -> {
                if (isPreNotEmpty) {
                    for (int i1 = 0; i1 < preTowerExtraPoints.size(); i1++) {
                        PointSimpleData preTowerExtraPoint = preTowerExtraPoints.get(i1);
                        if (preTowerExtraPoint.getShoot()) {
                            preTowerExtraPoint.setMediaName(preTowerPointData.getName() + App.APPEND_STR
                                    + preTowerExtraPoint.getDevicePartName() + ".JPG");
                        }
                    }
                    preTowerPointData.getWayPointList().addAll(preTowerExtraPoints);
                }
                boolean isAddSafePoint = PeiwangTaskManager.checkAndAddSafePoint(preTowerPointData);
                if (isPreNotEmpty || isAddSafePoint) {
                    //由于是多回路，所以先删除上基塔多个回路的航迹
                    for (int i1 = 0; i1 < currentTowerPointDataList.size(); i1++) {
                        //此时上一次的航迹文件有更新，航迹列表也需要进行更新
                        context.removeLastTowerPointData();
                    }
                    preTowerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
                    context.addTowerPointData(preTowerPointData.getClone());
                    preTowerExtraPoints.clear();
                    String newTowerContent = GsonUtil.getJsonString(preTowerPointData);
                    FileUtil.printLongText("WP", "更新航迹文件" + "\n" + newTowerContent);
                    if (FileUtil.writeToFileWithCreateDir(preTowerPointData.getTowerFile(), newTowerContent)) {
                        File file = new File(preTowerPointData.getTowerFile());
                        if (file.exists()) {
                            Log.w(TAG, "上一级塔新添加点更新成功 ");
                            ToastUtils.setResultToToast("上一级塔新添加点更新成功！");
                            preTowerPointData.setCollected(true);
                            if (lineTowerTaskDataForRecord != null && lineTowerTaskDataForRecord.getTask_id() != 0) {
                                String result = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                if (result == null) {
                                    Log.w(TAG, "上一级塔新添加点首次上传成功 ");
                                } else {
                                    Log.w(TAG, "上一级塔新添加点首次上传失败:" + result);
                                    String result1 = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                    if (result1 == null) {
                                        ToastUtils.setResultToToast("上一级塔新添加点上传成功！");
                                    } else {
                                        Log.w(TAG, "上一级塔新添加点再次上传失败:" + result);
                                        ToastUtils.setResultToToast("上一级塔新添加点上传失败");
                                    }
                                }
                            }
                        } else {
                            Log.w(TAG, "上一级塔新添加点更新失败 ");
                            ToastUtils.setResultToToast("上一级塔新添加点更新失败！");
                        }
                    } else {
                        Log.e(TAG, "保存航迹文件失败 ");
                        ToastUtils.setResultToToast("保存航迹文件失败 !");
                    }
                }
            });
        }
    }


    private void dismissDialogOnUiThread() {
        if (pointRecordSettingDialog != null && pointRecordSettingDialog.isShowing()) {
            pointRecordSettingDialog.dismiss();
        }
        pointRecordSettingDialog = null;

        if (towerSaveCustomDialog != null && towerSaveCustomDialog.isShowing()) {
            towerSaveCustomDialog.dismiss();
        }
        towerSaveCustomDialog = null;

        if (recordNameDialog != null && recordNameDialog.isShowing()) {
            recordNameDialog.dismiss();
        }
        recordNameDialog = null;

        if (alert != null && alert.isShowing()) {
            alert.dismiss();
        }
        alert = null;
    }

    private void recordPeiwangTaskTower(MainActivity context, PointSimpleData pointSimpleData) {
        if (!inCollectionTask) {
            ToastUtils.setResultToToast("不在配网采集任务模式下");
            return;
        }
        runOnMainActivity(context, new Runnable() {
            @Override
            public void run() {
                if (isAllowAddExtraPoint) {
                    alert = new AlertDialog.Builder(context)
                            .setTitle("请选择拍照点类型")
                            .setSingleChoiceItems(new String[]{"塔顶采点", "单独拍照点"},
                                    0, new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface dialog, int which) {
                                            if (which == 0) {
                                                alert.dismiss();
                                                showTaskTowerTopRecord(context, pointSimpleData);
                                            } else {
                                                alert.dismiss();
                                                /*
                                                alert = new AlertDialog.Builder(context)
                                                        .setTitle("请选择拍照点添加杆塔")
                                                        .setSingleChoiceItems(new String[]{"上一级塔", "下一级塔"},
                                                                0, new DialogInterface.OnClickListener() {
                                                                    @Override
                                                                    public void onClick(DialogInterface dialog, int which) {
                                                                        pointSimpleData.setDevicePartName("新拍照点");
                                                                        if (which == 0) {
                                                                            //第一个塔，没有上一级塔
                                                                            if (lineTowerTaskDataForRecord.getTowerCount() == 0) {
                                                                                ToastUtils.setResultToToast("第一个塔，没有上一级塔!");
                                                                                return;
                                                                            }
                                                                            preTowerExtraPoints.add(pointSimpleData);
                                                                        } else {
                                                                            recordPoints.add(pointSimpleData);
                                                                        }
                                                                        alert.dismiss();
                                                                        AudioPlayer.playMaicroVoice(context, MaicroVoice.success_check, false);
                                                                        isPointRecording.set(false);
                                                                    }
                                                                })
                                                        .setNegativeButton("取消", (dialogInterface, i) -> {
                                                            alert.dismiss();
                                                            isPointRecording.set(false);
                                                        })
                                                        .show();
                                                alert.setCanceledOnTouchOutside(false);
                                                 */
                                                SelectPartNameDialog selectPartNameDialog = new SelectPartNameDialog(context, new SelectPartNameDialog.SelectResult() {
                                                    @Override
                                                    public void result(int position, String devicePartName) {
                                                        pointSimpleData.setDevicePartName(devicePartName);
                                                        if (true) {
                                                            Log.i(TAG, "拍照信息是否为空11 " + (TempUtil.temp_spp != null));
                                                            pointSimpleData.setShotPointPack(TempUtil.temp_spp != null ? TempUtil.temp_spp : null);
                                                        }
                                                        if (which == 0) {
                                                            //第一个塔，没有上一级塔
                                                            if (lineTowerTaskDataForRecord.getTowerCount() == 0) {
                                                                ToastUtils.setResultToToast("第一个塔，没有上一级塔!");
                                                                return;
                                                            }
                                                            preTowerExtraPoints.add(pointSimpleData);
                                                        } else {
                                                            recordPoints.add(pointSimpleData);
                                                        }
                                                        alert.dismiss();
                                                        AudioPlayer.playMaicroVoice(context, MaicroVoice.success_check, false);
                                                        isPointRecording.set(false);
                                                    }

                                                    @Override
                                                    public void cancel() {
                                                        isPointRecording.set(false);
                                                    }
                                                });
                                                selectPartNameDialog.show();
                                            }
                                        }
                                    })
                            .setNegativeButton("取消", (dialogInterface, i) -> {
                                alert.dismiss();
                                isPointRecording.set(false);
                            })
                            .show();
                    alert.setCanceledOnTouchOutside(false);
                } else {
                    showTaskTowerTopRecord(context, pointSimpleData);
                }
            }
        });
    }

    private void showTaskTowerTopRecord(MainActivity context, PointSimpleData pointSimpleData) {
        Log.i(TAG, "是否为绕塔七点位：" + (pointRecordSettingDialog.pointType == 1));
        if (pointRecordSettingDialog.pointType == 1) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    TowerAngleSlopDegreeHandler.getInstance().resetParams(lineTowerTaskDataForRecord);
                    int count = 3;
                    try {
                        while (count-- > 0) {
                            Bitmap bitmap = context.getAircraftCameraBitmap(AiProvider.getINSTANCE().getBitmapWH().width, AiProvider.getINSTANCE().getBitmapWH().height);
                            List<Result> resultList = AiriaDetectUtil.INSTANCE.identify(bitmap, 3);
                            context.handleAiResults(resultList, new int[]{}, true, AiProvider.getINSTANCE().getBitmapWH().width, AiProvider.getINSTANCE().getBitmapWH().height, "智能采塔识别方向阶段");
                            TowerAngleSlopDegreeHandler.getInstance().fixNextTowerDirection(lineTowerTaskDataForRecord, resultList);
                            Thread.sleep(200);
                        }
                        context.handleAiResults(null, new int[]{}, false, AiProvider.getINSTANCE().getBitmapWH().width, AiProvider.getINSTANCE().getBitmapWH().height, "");
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            });
        }
        if (alert != null && alert.isShowing()) {
            alert.dismiss();
        }
        String[] towerNames = new String[chosenTowerDatas.size()];
        int firstChoiceIndex = -1;
        for (int i = 0; i < chosenTowerDatas.size(); i++) {
            if (chosenTowerDatas.get(i).getCollected()) {
                //已采的会带后缀，，方便区分
                towerNames[i] = chosenTowerDatas.get(i).getName() + "(已采集)";
            } else {
                towerNames[i] = chosenTowerDatas.get(i).getName();
                if (firstChoiceIndex == -1) {
                    firstChoiceIndex = i;
                }
            }
        }
        if (firstChoiceIndex > -1) {
            currentLineName = chosenTowerDatas.get(firstChoiceIndex).getLineName();
            currentTowerName = chosenTowerDatas.get(firstChoiceIndex).getTowerName();
            tmpCollectingTowerPointData = chosenTowerDatas.get(firstChoiceIndex);
        }
        alert = new AlertDialog.Builder(context)
                .setCancelable(false)
                .setSingleChoiceItems(towerNames,
                        firstChoiceIndex, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                currentLineName = chosenTowerDatas.get(which).getLineName();
                                currentTowerName = chosenTowerDatas.get(which).getTowerName();
                                tmpCollectingTowerPointData = chosenTowerDatas.get(which);

                            }
                        })
                .setPositiveButton("确认线路杆塔", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Log.i(TAG, "采集了配网线路" + currentLineName + App.APPEND_STR + currentTowerName);
                        alert.dismiss();
                        if (recordNameDialog != null && recordNameDialog.isShowing()) {
                            recordNameDialog.dismiss();
                        }
                        recordNameDialog = new RecordNameDialog(context, pointRecordSettingDialog.pointType == 0,
                                CustomDialog.ratioOfWidth(0.72F), CustomDialog.ratioOfHeight(0.6F), "确认杆塔点位信息", "#001",
                                "上传航迹", "取消", currentTowerName, currentLineName,
                                currentLineAndTowerPatchList, bindTaskInfo, new RecordNameDialog.onClickCallback() {
                            @Override
                            public String checkContent() {
                                return null;
                            }

                            @Override
                            public void onPositiveClick() {
                                currentTowerName = recordNameDialog.getTowerName();
                                currentLineName = recordNameDialog.getLineName();
                                //使用塔顶参数生成航迹上传
                                preRecordPoint = pointSimpleData.getCopy();
                                currentTowerPointData = tmpCollectingTowerPointData;
                                currentTowerPointData.setCreatedTime(DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
                                currentTowerPointData.setTowerName(currentTowerName);
                                currentTowerPointData.setLineName(currentLineName);
                                currentTowerPointData.setTowerLat(String.valueOf(preRecordPoint.getLat()));
                                currentTowerPointData.setTowerLon(String.valueOf(preRecordPoint.getLon()));
                                currentTowerPointData.setName(currentTowerPointData.getLineName() + App.APPEND_STR + currentTowerPointData.getTowerName());
                                currentTowerPointData.setTowerFile(App.getInstance().getPdRecordPointFolderPath() + currentTowerPointData.getLineName() + "/" + currentTowerPointData.getName() + ".json");
                                currentTowerPointData.setTowerType(recordNameDialog.getTowerType());
                                //生成参数化航迹
                                TowerShotStrategy towerShotStrategy;
                                List<PointSimpleData> closePwPoints;
                                if (pointRecordSettingDialog.pointType == 1) {
                                    towerShotStrategy = TowerShotStrategy.get7PTowerShotStrategy(currentTowerName, currentLineName, recordNameDialog.getTowerSideShootCount(), false,
                                            true, true, true, recordNameDialog.isAllowSurroundLeftFront(), recordNameDialog.isAllowSurroundRightBack(), recordNameDialog.isAllowSurroundRightFront(), false, false,
                                            recordNameDialog.isAllowSurroundLeftBack(), recordNameDialog.getAttribute_types(), recordNameDialog.getTowerType(), 3, -15, false, false, 0, currentTowerName);
                                    closePwPoints = WayPointKit.Companion.getDiagonalClosePwPoints(pointSimpleData, towerShotStrategy, lineTowerTaskDataForRecord, pointRecordSettingDialog.towerSort == 0);
                                } else {
                                    towerShotStrategy = TowerShotStrategy.get6pTowerShotStrategy(currentTowerName, currentLineName, recordNameDialog.getTowerSideShootCount(), true,
                                            true, recordNameDialog.isAllowSurroundRight(), recordNameDialog.isAllowSurroundFront(),
                                            recordNameDialog.isAllowSurroundLeft(), recordNameDialog.isAllowSurroundBack(), false, false,
                                            recordNameDialog.isAllowSurroundNextTower(), -27, recordNameDialog.getAttribute_types(), recordNameDialog.getTowerType(), -1, null, currentTowerName);
                                    closePwPoints = WayPointKit.Companion.getClosePwPoints(pointSimpleData, towerShotStrategy);
                                }
                                if (isPeiWangRecord()) {
                                    currentTowerPointData.setTowerType(towerShotStrategy.towerType);
                                    currentTowerPointData.setAttribute_types(towerShotStrategy.attribute_types);
                                }
                                currentTowerPointData.setWayPointList(closePwPoints);
                                currentTowerPointData.setFilled(true);
                                currentTowerPointData.setPw(true);
                                currentTowerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
                                for (int i = 0; i < currentTowerPointData.getWayPointList().size(); i++) {
                                    PointSimpleData simpleData = currentTowerPointData.getWayPointList().get(i);
                                    if (simpleData.getShoot()) {
                                        simpleData.setMediaName(currentTowerPointData.getName() + App.APPEND_STR
                                                + simpleData.getDevicePartName() + ".JPG");
                                    }
                                }
                                AiriaThreadPoolManager.execute(new Runnable() {
                                    @Override
                                    public void run() {
                                        String newTowerContent = GsonUtil.getJsonString(currentTowerPointData);
                                        FileUtil.printLongText("WP", "线路任务塔顶采塔 创建新航迹文件" + "\n" + newTowerContent);
                                        if (FileUtil.writeToFileWithCreateDir(currentTowerPointData.getTowerFile(), newTowerContent)) {
                                            File file = new File(currentTowerPointData.getTowerFile());
                                            if (file.exists()) {
                                                AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_save);
                                                currentTowerPointData.setCollected(true);
                                                Log.w(TAG, "保存航迹文件成功 ");
                                                lineTowerTaskDataForRecord.setTowerCount(lineTowerTaskDataForRecord.getTowerCount() + 1);
                                                if (lineTowerTaskDataForRecord != null && lineTowerTaskDataForRecord.getTask_id() != 0) {
                                                    String result = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                                    if (result == null) {
                                                        AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_upload_succeed, false);
                                                        Log.w(TAG, "航迹文件首次上传成功 ");
                                                    } else {
                                                        Log.w(TAG, "航迹首次上传失败:" + result);
                                                        String result1 = UserApiUtil.uploadRouteFile(lineTowerTaskDataForRecord.getTask_id(), file);
                                                        if (result1 == null) {
                                                            ToastUtils.setResultToToast("航迹上传成功！");
                                                        } else {
                                                            Log.w(TAG, "航迹再次上传失败:" + result);
                                                            ToastUtils.setResultToToast("航迹上传失败");
                                                            AudioPlayer.playMaicroVoice(context, MaicroVoice.point_file_upload_fail, false);
                                                        }
                                                    }
                                                }
                                            } else {
                                                Log.w(TAG, "保存航迹文件失败 ");
                                            }
                                        } else {
                                            Log.e(TAG, "保存航迹文件失败 ");
                                            ToastUtils.setResultToToast("保存航迹文件失败 !");
                                        }
                                        recordPoints.clear();
                                    }
                                });
                                recordNameDialog.dismiss();
                                isPointRecording.set(false);
                            }

                            @Override
                            public void onPositiveLongClick() {
                                this.onPositiveClick();
                            }

                            @Override
                            public void onNegativeClick() {
                                recordNameDialog.dismiss();
                                isPointRecording.set(false);
                            }
                        });
                        recordNameDialog.show();
                    }
                })
                .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        alert.dismiss();
                        isPointRecording.set(false);
                    }
                })
                .setCancelable(false)
                .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        context.clearTrackingView();
                    }
                })
                .show();
    }
}
