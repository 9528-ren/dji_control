package com.fczw.aipatrol.autopilot.peiwang;

import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.activity.TaskChooseActivity;
import com.airia.drone.ui.dialog.DataDialogUtil;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.data.LineTowerPhotoInfo;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.data.ResponseTResult;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.DegreeConvertUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.common.LocationCoordinate3D;
import rx.Subscriber;
import rx.schedulers.Schedulers;

public class PeiwangTaskManager {

    private static final String TAG = "Patrol@Peiwang@TaskManager";

    /**
     * 创建杆塔，配置杆塔属性，添加手动采点的数据
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     * @param RelativeAltToTowerTop    当前飞机距离塔顶的距离，用来计算杆塔高度
     * @param towerShotStrategy        点位生成规则，杆塔属性
     * @param peiWangNavSetting        配置数据
     */
    public static void createTowerInCloud(LineTowerTaskData currentLineTowerTaskData, double RelativeAltToTowerTop, TowerShotStrategy towerShotStrategy, PeiWangNavSetting peiWangNavSetting) {
        Log.i(TAG, "createTowerInCloud--生成数据");
        LocationCoordinate3D currentLocationCoordinate3D = new LocationCoordinate3D(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                AiriaDroneStatus.getDroneStatus().relativeAlt - RelativeAltToTowerTop);
        if (AiriaDroneStatus.getDroneStatus().absolutAlt != null) {
            currentLocationCoordinate3D.setAltitude(AiriaDroneStatus.getDroneStatus().absolutAlt - RelativeAltToTowerTop);
        }

        if (currentLineTowerTaskData.getPeiWangLineAndTowerPatchList().size() > 1) {
            List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList = currentLineTowerTaskData.getPeiWangLineAndTowerPatchList();
            for (int i = 0; i < peiWangLineAndTowerPatchList.size(); i++) {
                if (!peiWangLineAndTowerPatchList.get(i).enable) {
                    Log.w(TAG, "保存本塔航迹时，舍弃了" + peiWangLineAndTowerPatchList.get(i).lineName);
                    continue;
                }
                TowerPointData towerPointData = new TowerPointData();
                towerPointData.setTowerAbsoluteAltInMM((int) Math.round(currentLocationCoordinate3D.getAltitude() * 1_000));
                towerPointData.setTowerLat(String.valueOf(currentLocationCoordinate3D.getLatitude()));
                towerPointData.setTowerLon(String.valueOf(currentLocationCoordinate3D.getLongitude()));
                towerPointData.setLineName(peiWangLineAndTowerPatchList.get(i).lineName);
                towerPointData.setTowerName(peiWangLineAndTowerPatchList.get(i).towerName);
                towerPointData.setName(towerPointData.getLineName() + App.APPEND_STR + towerPointData.getTowerName());
                if (towerShotStrategy == null || towerShotStrategy.jump) {
                    //保留上一级塔信息
                    currentLineTowerTaskData.getPreTowerPointDataList().add(towerPointData);
                    currentLineTowerTaskData.getCurrentTowerPointDataList().add(towerPointData);
                    continue;
                }
                towerPointData.setTowerFile(App.getInstance().getPdRecordPointFolderPath() + towerPointData.getLineName() + "/" + towerPointData.getName() + ".json");

                //如果存在手动添加到下一级塔的点，则在塔顶自动生成的点前加上这些点
                towerPointData.setWayPointList(currentLineTowerTaskData.getNextTowerExtraPoints());
                towerPointData.setTowerType(towerShotStrategy.towerType);
                towerPointData.setAttribute_types(towerShotStrategy.attribute_types);
                towerPointData.setFilled(true);
                towerPointData.setPw(true);
                towerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);

                for (PointSimpleData simpleData : towerPointData.getWayPointList()) {
                    if (simpleData.getShoot()) {
                        simpleData.setMediaName(towerPointData.getName() + App.APPEND_STR + simpleData.getDevicePartName() + ".JPG");
                    }
                }
                towerPointData.setCollected(true);
                towerPointData.setCreatedTime(DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
                String newTowerContent = GsonUtil.getJsonString(towerPointData);
                FileUtil.printLongText(TAG, "AI采塔 创建新航迹文件" + "\n" + newTowerContent);
                //保留上一级塔信息
                currentLineTowerTaskData.getPreTowerPointDataList().add(towerPointData);
                if (true/*FileUtil.writeToFileWithCreateDir(towerPointData.getTowerFile(), newTowerContent)*/) {
                    Log.i(TAG, "数据写入--" + towerPointData.getTowerFile());
                    File file = new File(towerPointData.getTowerFile());
                    if (file.exists()) {
                        //在生成塔之前添加的点的TaskDataBean需要更新，并添加到本次任务的TaskDataBean列表中
                        for (TaskDataBean taskDataBean : currentLineTowerTaskData.getNextTowerExtraTaskDataBeans()) {
                            updateTaskDataBean(taskDataBean, currentLineTowerTaskData.getTmpNavTpd(), currentLineTowerTaskData, peiWangNavSetting.isNeedThermalPhoto());
                        }
                        currentLineTowerTaskData.getNextTowerExtraTaskDataBeans().clear();
                        currentLineTowerTaskData.getTowerNames().add(towerPointData.getTowerName());
                        towerPointData.setCollected(true);
                        currentLineTowerTaskData.getTotalTowerPointDataList().add(towerPointData);
                        currentLineTowerTaskData.getCurrentTowerPointDataList().add(towerPointData);
                    }
                }
            }
            if (currentLineTowerTaskData.getTmpNavTpd() != null) {
                currentLineTowerTaskData.getTmpNavTpd().setTowerAbsoluteAltInMM((int) Math.round(currentLocationCoordinate3D.getAltitude() * 1_000));
                currentLineTowerTaskData.getTmpNavTpd().setTowerLat(String.valueOf(currentLocationCoordinate3D.getLatitude()));
                currentLineTowerTaskData.getTmpNavTpd().setTowerLon(String.valueOf(currentLocationCoordinate3D.getLongitude()));
                currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
            }
        } else {
            if (currentLineTowerTaskData.getTmpNavTpd() != null) {
                if (currentLineTowerTaskData.isWayPointFlyToTower()) {
                    if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                        TowerPointData lineTowerData = currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex());
                        Log.i(TAG, "createTowerInCloud--生成数据:" + lineTowerData);
                        currentLineTowerTaskData.getTmpNavTpd().setTowerAbsoluteAltInMM(lineTowerData.getTowerAbsoluteAltInMM());
                        currentLineTowerTaskData.getTmpNavTpd().setTowerLat(lineTowerData.getTowerLat());
                        currentLineTowerTaskData.getTmpNavTpd().setTowerLon(lineTowerData.getTowerLon());
                    } else {
                        LineParamData.LineTowerData lineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex());
                        Log.i(TAG, "createTowerInCloud--生成数据:" + lineTowerData);
                        currentLineTowerTaskData.getTmpNavTpd().setTowerAbsoluteAltInMM((int) Math.round(Double.parseDouble(lineTowerData.getTowerAbsolutAlt()) * 1_000));
                        currentLineTowerTaskData.getTmpNavTpd().setTowerLat(lineTowerData.getTowerLat());
                        currentLineTowerTaskData.getTmpNavTpd().setTowerLon(lineTowerData.getTowerLon());
                    }
                } else {
                    currentLineTowerTaskData.getTmpNavTpd().setTowerAbsoluteAltInMM((int) Math.round(currentLocationCoordinate3D.getAltitude() * 1_000));
                    currentLineTowerTaskData.getTmpNavTpd().setTowerLat(String.valueOf(currentLocationCoordinate3D.getLatitude()));
                    currentLineTowerTaskData.getTmpNavTpd().setTowerLon(String.valueOf(currentLocationCoordinate3D.getLongitude()));
                }
                currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
                if (towerShotStrategy == null || towerShotStrategy.jump) {
                    //保留上一级塔信息
                    currentLineTowerTaskData.setPreTowerPointData(currentLineTowerTaskData.getTmpNavTpd());
                    return;
                }
                currentLineTowerTaskData.getTmpNavTpd().setTowerFile(App.getInstance().getPdRecordPointFolderPath() + currentLineTowerTaskData.getTmpNavTpd().getLineName() + "/" + currentLineTowerTaskData.getTmpNavTpd().getName() + ".json");

                //如果存在手动添加到下一级塔的点，则在塔顶自动生成的点前加上这些点
                currentLineTowerTaskData.getTmpNavTpd().setWayPointList(currentLineTowerTaskData.getNextTowerExtraPoints());
                currentLineTowerTaskData.getTmpNavTpd().setTowerType(towerShotStrategy.towerType);
                currentLineTowerTaskData.getTmpNavTpd().setAttribute_types(towerShotStrategy.attribute_types);
                currentLineTowerTaskData.getTmpNavTpd().setFilled(true);
                currentLineTowerTaskData.getTmpNavTpd().setPw(true);
                currentLineTowerTaskData.getTmpNavTpd().setAircraftModel(AiriaDroneStatus.getDroneStatus().model);

                for (PointSimpleData simpleData : currentLineTowerTaskData.getTmpNavTpd().getWayPointList()) {
                    if (simpleData.getShoot()) {
                        simpleData.setMediaName(currentLineTowerTaskData.getTmpNavTpd().getName() + App.APPEND_STR
                                + simpleData.getDevicePartName() + ".JPG");
                    }
                }
                currentLineTowerTaskData.getTmpNavTpd().setCollected(true);
                currentLineTowerTaskData.getTmpNavTpd().setCreatedTime(DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
                String newTowerContent = GsonUtil.getJsonString(currentLineTowerTaskData.getTmpNavTpd());
                FileUtil.printLongText(TAG, "AI采塔 创建新航迹文件" + "\n" + newTowerContent);
                //保留上一级塔信息
                currentLineTowerTaskData.setPreTowerPointData(currentLineTowerTaskData.getTmpNavTpd());
                if (true/*FileUtil.writeToFileWithCreateDir(currentLineTowerTaskData.getTmpNavTpd().getTowerFile(), newTowerContent)*/) {
                    Log.i(TAG, "数据写入--" + currentLineTowerTaskData.getTmpNavTpd().getTowerFile());
                    File file = new File(currentLineTowerTaskData.getTmpNavTpd().getTowerFile());
                    if (file.exists()) {
                        //在生成塔之前添加的点的TaskDataBean需要更新，并添加到本次任务的TaskDataBean列表中
                        for (TaskDataBean taskDataBean : currentLineTowerTaskData.getNextTowerExtraTaskDataBeans()) {
                            updateTaskDataBean(taskDataBean, currentLineTowerTaskData.getTmpNavTpd(), currentLineTowerTaskData, peiWangNavSetting.isNeedThermalPhoto());
                        }
                        currentLineTowerTaskData.getNextTowerExtraTaskDataBeans().clear();
                        currentLineTowerTaskData.getTowerNames().add(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
                        currentLineTowerTaskData.getTmpNavTpd().setCollected(true);
                        TowerPointData towerPointData = currentLineTowerTaskData.getTmpNavTpd();
                        currentLineTowerTaskData.getTotalTowerPointDataList().add(towerPointData);
                        if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                            currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex()).setCollected(true);
                            //倒数第二基杆塔巡检后，最后一基杆塔状态一同转变为已巡检
                            if (currentLineTowerTaskData.getCurrentTaskTowerIndex() == currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() - 2) {
                                currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex() + 1).setCollected(true);
                            }
                        }
                    }
                }
            }
        }

        currentLineTowerTaskData.getNextTowerExtraPoints().clear();

    }

    /**
     * 非塔顶生成的拍照点生成taskDataBean，加入到配网拍照的TaskDataBean列表中
     * 由于当前的TaskDataBean的截图索引是真实的，所以直接在此更新任务截图数据
     *
     * @param taskDataBean             当前任务拍照点数据
     * @param chosenTpd                当前杆塔点位数据
     * @param currentLineTowerTaskData 当前任务的所有数据
     * @param needThermalPhoto         是否需要红外照片
     */
    public static void updateTaskDataBean(TaskDataBean taskDataBean, @NonNull TowerPointData chosenTpd,
                                          LineTowerTaskData currentLineTowerTaskData, boolean needThermalPhoto) {
        FileUtil.printLongText(TAG, "updateTaskDataBean taskDataBean :" + GsonUtil.getJsonString(taskDataBean) + ";chosenTpd:" + GsonUtil.getJsonString(chosenTpd));
        taskDataBean.setFolderPath("/" + chosenTpd.getLineName() + "/" + chosenTpd.getLineName() + chosenTpd.getTowerName() + "/");

        if (TextUtils.isEmpty(taskDataBean.getMediaName())) {
            taskDataBean.setMediaName(chosenTpd.getLineName() + App.APPEND_STR + chosenTpd.getTowerName() + App.APPEND_STR + taskDataBean.getDevicePartName() + ".JPG");
        }

        if (!TextUtils.isEmpty(currentLineTowerTaskData.getTask_no())) {
            taskDataBean.setTaskNO(currentLineTowerTaskData.getTask_no());
            taskDataBean.setTaskId(currentLineTowerTaskData.getTask_id());
            taskDataBean.setMediaBucket(currentLineTowerTaskData.getTask_media_bucket());
            taskDataBean.setFolderPath(App.getInstance().getMediaFolderPath() + currentLineTowerTaskData.getTaskName() + "(" + currentLineTowerTaskData.getCurrentPreviewPhotoFolder() + ")" + taskDataBean.getFolderPath());
        }
        taskDataBean.setTowerName(chosenTpd.getTowerName());
        taskDataBean.setLineName(currentLineTowerTaskData.getLineName());
        if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode && currentLineTowerTaskData.isOnLineTask()) {
            taskDataBean.setTowerIndexInTask(currentLineTowerTaskData.getCurrentTaskTowerIndex());
        } else {
            taskDataBean.setTowerIndexInTask(currentLineTowerTaskData.getLastTowerIndexInTask() + currentLineTowerTaskData.getTowerCount());
        }
        taskDataBean.setPointIndexInTask(currentLineTowerTaskData.getLastPhotoIndexInTask() + currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().size());
        taskDataBean.setPhotoIndexInTask(currentLineTowerTaskData.getLastPhotoIndexInTask() + currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().size());
        taskDataBean.setDownloaded(false);
        taskDataBean.setUploaded(false);
        taskDataBean.setRepeatedTimes(0);
        taskDataBean.setNeedThermal(needThermalPhoto);
        currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().add(taskDataBean);
        Log.i(TAG, "updateTaskDataBean:" + taskDataBean.getMediaName());

        LineTowerPhotoInfo lineTowerPhotoInfo = new LineTowerPhotoInfo();
        if (!currentLineTowerTaskData.getLineTowerPhotoInfoList().isEmpty()) {
            for (int i = 0; i < currentLineTowerTaskData.getLineTowerPhotoInfoList().size(); i++) {
                if (currentLineTowerTaskData.getLineName().equals(currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getLineName())) {
                    lineTowerPhotoInfo = currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i);
                    if (!currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerIds().contains(chosenTpd.getTowerName())) {
                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerIds().add(chosenTpd.getTowerName());
                    }
                    if (currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().get(chosenTpd.getTowerName()) == null) {
                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().put(chosenTpd.getTowerName(), new ArrayList<>(taskDataBean.getPreviewFileShortPath()));
                    } else {
                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().get(chosenTpd.getTowerName()).addAll(taskDataBean.getPreviewFileShortPath());
                    }
                }
            }
        }
        if (lineTowerPhotoInfo.getLineName() == null) {
            lineTowerPhotoInfo.setLineName(currentLineTowerTaskData.getLineName());
            lineTowerPhotoInfo.getTowerIds().add(chosenTpd.getTowerName());
            lineTowerPhotoInfo.getTowerPreviewMap().put(chosenTpd.getTowerName(), new ArrayList<>(taskDataBean.getPreviewFileShortPath()));
            currentLineTowerTaskData.getLineTowerPhotoInfoList().add(lineTowerPhotoInfo);
        }
        Log.i(TAG, "updateTaskDataBean getLineTowerPhotoInfoList:" + GsonUtil.getJsonString(currentLineTowerTaskData.getLineTowerPhotoInfoList()));
        FileUtil.writeToFileWithCreateDir(currentLineTowerTaskData.getPreviewPhotoFolderPath() + "photoInfo.json", GsonUtil.getJsonString(currentLineTowerTaskData.getLineTowerPhotoInfoList()));
    }

    /**
     * AI点位自动生成的拍照点生成taskDataBean，加入到配网拍照的TaskDataBean列表中
     *
     * @param chosenTpd                当前杆塔点位信息
     * @param currentLineTowerTaskData 当前任务的所有数据
     * @param pointName                点位名称
     * @param needThermalPhoto         是否需要红外照片
     */
    public static void addTaskDataBean(@NonNull TowerPointData chosenTpd, LineTowerTaskData currentLineTowerTaskData,
                                       String pointName, boolean needThermalPhoto) {
        TaskDataBean taskDataBean = new TaskDataBean();
        taskDataBean.setMediaName(chosenTpd.getLineName() + App.APPEND_STR + chosenTpd.getTowerName() + App.APPEND_STR + pointName + ".JPG");
        taskDataBean.setDevicePartName(pointName);
        taskDataBean.setFolderPath("/" + chosenTpd.getLineName() + "/" + chosenTpd.getLineName() + chosenTpd.getTowerName() + "/");
        if (!TextUtils.isEmpty(currentLineTowerTaskData.getTask_no())) {
            taskDataBean.setTaskNO(currentLineTowerTaskData.getTask_no());
            taskDataBean.setTaskId(currentLineTowerTaskData.getTask_id());
            taskDataBean.setMediaBucket(currentLineTowerTaskData.getTask_media_bucket());
            taskDataBean.setFolderPath(App.getInstance().getMediaFolderPath() + currentLineTowerTaskData.getTaskName() + "(" + currentLineTowerTaskData.getCurrentPreviewPhotoFolder() + ")" + taskDataBean.getFolderPath());
        }
        taskDataBean.setShot(false);
        taskDataBean.setTowerName(chosenTpd.getTowerName());
        taskDataBean.setLineName(currentLineTowerTaskData.getLineName());
        if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode && currentLineTowerTaskData.isOnLineTask()) {
            taskDataBean.setTowerIndexInTask(currentLineTowerTaskData.getCurrentTaskTowerIndex());
        } else {
            taskDataBean.setTowerIndexInTask(currentLineTowerTaskData.getLastTowerIndexInTask() + currentLineTowerTaskData.getTowerCount());
        }
        taskDataBean.setPointIndexInTask(currentLineTowerTaskData.getLastPhotoIndexInTask() + currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().size());
        taskDataBean.setPhotoIndexInTask(currentLineTowerTaskData.getLastPhotoIndexInTask() + currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().size());
        taskDataBean.setDownloaded(false);
        taskDataBean.setUploaded(false);
        taskDataBean.setRepeatedTimes(0);
        taskDataBean.setNeedThermal(needThermalPhoto);
        currentLineTowerTaskData.getPeiwangShotTaskDataBeanList().add(taskDataBean);
        Log.i(TAG, "addTaskDataBean:" + taskDataBean.getMediaName());

    }

    /**
     * 塔顶生成的点位在监听到拍照中时更新飞行照片截图的信息，主要因为照片路径索引在此时刷新
     *
     * @param taskDataBean             当前TaskDataBean数据：杆塔名和截图路径
     * @param currentLineTowerTaskData 当前LineTowerTaskData数据：线路名和截图数据列表
     */
    public static void updateLineTowerPhotoInfo(TaskDataBean taskDataBean, LineTowerTaskData currentLineTowerTaskData) {
        LineTowerPhotoInfo lineTowerPhotoInfo = new LineTowerPhotoInfo();
        Log.i(TAG, "updateLineTowerPhotoInfo getLineTowerPhotoInfoList:" + GsonUtil.getJsonString(currentLineTowerTaskData.getLineTowerPhotoInfoList()));
        if (!currentLineTowerTaskData.getLineTowerPhotoInfoList().isEmpty()) {
            for (int i = 0; i < currentLineTowerTaskData.getLineTowerPhotoInfoList().size(); i++) {
                if (currentLineTowerTaskData.getLineName().equals(currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getLineName())) {
                    lineTowerPhotoInfo = currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i);
                    if (!currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerIds().contains(taskDataBean.getTowerName())) {
                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerIds().add(taskDataBean.getTowerName());
                    }
                    if (currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().get(taskDataBean.getTowerName()) == null) {
                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().put(taskDataBean.getTowerName(), new ArrayList<>(taskDataBean.getPreviewFileShortPath()));
                    } else {
                        currentLineTowerTaskData.getLineTowerPhotoInfoList().get(i).getTowerPreviewMap().get(taskDataBean.getTowerName()).addAll(taskDataBean.getPreviewFileShortPath());
                    }
                }
            }
        }
        if (lineTowerPhotoInfo.getLineName() == null) {
            lineTowerPhotoInfo.setLineName(currentLineTowerTaskData.getLineName());
            lineTowerPhotoInfo.getTowerIds().add(taskDataBean.getTowerName());
            lineTowerPhotoInfo.getTowerPreviewMap().put(taskDataBean.getTowerName(), new ArrayList<>(taskDataBean.getPreviewFileShortPath()));
            currentLineTowerTaskData.getLineTowerPhotoInfoList().add(lineTowerPhotoInfo);
        }
        FileUtil.writeToFileWithCreateDir(currentLineTowerTaskData.getPreviewPhotoFolderPath() + "photoInfo.json", GsonUtil.getJsonString(currentLineTowerTaskData.getLineTowerPhotoInfoList()));
    }


    /**
     * 1. 当上一级塔有手动添加的点时
     * 2. 当杆塔拍照阶段未完成即结束自适应巡检时
     * 3. 当首尾有需要添加安全点时
     * 更新本地航迹文件，在线任务时将更新后的航迹文件上传到服务器上
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     */
    public static void updateTowerInCloud(LineTowerTaskData currentLineTowerTaskData) {
        //多回路
        if (!currentLineTowerTaskData.getPreTowerPointDataList().isEmpty()) {
            List<TowerPointData> preTowerPointDataList = currentLineTowerTaskData.getPreTowerPointDataList();
            for (int i = 0; i < preTowerPointDataList.size(); i++) {
                TowerPointData preTowerPointData = preTowerPointDataList.get(i);
                FileUtil.printLongText(TAG, "updateTowerInCloud preTowerPointData:" + GsonUtil.getJsonString(preTowerPointData));
                if (preTowerPointData != null && preTowerPointData.getTowerFile() != null) {
                    File preTowerFile = new File(preTowerPointData.getTowerFile());
                    updatePreTowerFile(currentLineTowerTaskData, preTowerFile);
                } else {
                    Log.e(TAG, "updateTowerInCloud preTowerPointData.TowerFile 为空");
                    if (!currentLineTowerTaskData.getCurrentTowerPointDataList().isEmpty()) {
                        List<TowerPointData> towerPointDataList = currentLineTowerTaskData.getCurrentTowerPointDataList();
                        for (int j = 0; j < towerPointDataList.size(); j++) {
                            TowerPointData towerPointData = towerPointDataList.get(j);
                            FileUtil.printLongText(TAG, "updateTowerInCloud towerPointData:" + GsonUtil.getJsonString(towerPointData));
                            if (towerPointData != null && towerPointData.getTowerFile() != null) {
                                File preTowerFile = new File(towerPointData.getTowerFile());
                                updatePreTowerFile(currentLineTowerTaskData, preTowerFile);
                            } else {
                                Log.e(TAG, "updateTowerInCloud towerPointData.TowerFile 为空");
                            }
                        }
                    }
                }
            }
        } else {
            //单回路
            FileUtil.printLongText(TAG, "updateTowerInCloud tmpNavTpd:" + GsonUtil.getJsonString(currentLineTowerTaskData.getTmpNavTpd()));
            FileUtil.printLongText(TAG, "updateTowerInCloud preTowerPointData:" + GsonUtil.getJsonString(currentLineTowerTaskData.getPreTowerPointData()));
            File preTowerFile;
            if (currentLineTowerTaskData.getPreTowerPointData() != null && currentLineTowerTaskData.getPreTowerPointData().getTowerFile() != null) {
                preTowerFile = new File(currentLineTowerTaskData.getPreTowerPointData().getTowerFile());
                Log.i(TAG, "updateTowerInCloud TowerFile 为PreTowerPointData:" + preTowerFile);
            } else if (currentLineTowerTaskData.getTmpNavTpd() != null && currentLineTowerTaskData.getTmpNavTpd().getTowerFile() != null) {
                preTowerFile = new File(currentLineTowerTaskData.getTmpNavTpd().getTowerFile());
                Log.i(TAG, "updateTowerInCloud TowerFile 为TmpNavTpd:" + preTowerFile);
            } else {
                //todo
                //暂定：如果没有前一基塔也没有当前塔的信息，就不更新杆塔点位信息
                Log.i(TAG, "updateTowerInCloud TowerFile 为null");
                return;
            }
            updatePreTowerFile(currentLineTowerTaskData, preTowerFile);
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().clear();
        currentLineTowerTaskData.getPreTowerExtraPoints().clear();
        currentLineTowerTaskData.getPreTowerPointDataList().clear();
        currentLineTowerTaskData.getCurrentTowerPointDataList().clear();
    }

    /**
     * 1. 当上一级塔有手动添加的点时
     * 2. 当杆塔拍照阶段未完成即结束自适应巡检时
     * 3. 当首尾有需要添加安全点时
     * 更新本地航迹文件，在线任务时将更新后的航迹文件上传到服务器上
     * 由于有多回路，所以有可能需要更新多次
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     * @param preTowerFile             杆塔文件
     */
    public static void updatePreTowerFile(LineTowerTaskData currentLineTowerTaskData, File preTowerFile) {
        String towerContent = FileUtil.readContentFromFile(preTowerFile);
        TowerPointData preTowerPointData = GsonUtil.fromJson(towerContent, TowerPointData.class);
        if (preTowerPointData == null) {
            return;
        }
        boolean isCurrentNotEmpty = !currentLineTowerTaskData.getCurrentTowerAIPoints().isEmpty();
        boolean isPreNotEmpty = !currentLineTowerTaskData.getPreTowerExtraPoints().isEmpty();
        if (isCurrentNotEmpty || isPreNotEmpty) {
            List<PointSimpleData> preWaypointList = new ArrayList<>(preTowerPointData.getWayPointList());
            //该地方添加塔顶生成的点位只在拍照阶段未保存的时候才会添加进去，拍照阶段添加进去的就只会添加空数据了。
            preWaypointList.addAll(currentLineTowerTaskData.getCurrentTowerAIPoints());
            //上一级塔如有新添加的点，更新上一级塔航迹
            preWaypointList.addAll(currentLineTowerTaskData.getPreTowerExtraPoints());
            preTowerPointData.getWayPointList().clear();
            preTowerPointData.setWayPointList(preWaypointList);
        }
        boolean isAddSafePoint = checkAndAddSafePoint(preTowerPointData);
        if (isAddSafePoint || isCurrentNotEmpty || isPreNotEmpty) {
            for (PointSimpleData simpleData : preTowerPointData.getWayPointList()) {
                if (simpleData.getShoot()) {
                    simpleData.setMediaName(preTowerPointData.getName() + App.APPEND_STR + simpleData.getDevicePartName() + ".JPG");
                }
            }
            String newTowerContent = GsonUtil.getJsonString(preTowerPointData);
            FileUtil.printLongText(TAG, "更新杆塔航迹" + "\n" + newTowerContent);
            if (true/*FileUtil.writeToFileWithCreateDir(preTowerPointData.getTowerFile(), newTowerContent)*/) {
                File file = new File(preTowerPointData.getTowerFile());
                if (file.exists()) {
                    Log.w(TAG, "上一级塔新添加点更新成功");
                    ToastUtils.setResultToToast("上一级塔新添加点更新成功！");
                    if (currentLineTowerTaskData.isOnLineTask()) {
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                String result = UserApiUtil.uploadRouteFile(currentLineTowerTaskData.getTask_id(), file);
                                if (result == null) {
                                    Log.w(TAG, "上一级塔新添加点上传成功");
                                    ToastUtils.setResultToToast("上一级塔新添加点上传成功！");
                                } else {
                                    Log.w(TAG, "上一级塔新添加点首次上传失败:" + result);
                                    String result1 = UserApiUtil.uploadRouteFile(currentLineTowerTaskData.getTask_id(), file);
                                    if (result1 == null) {
                                        ToastUtils.setResultToToast("上一级塔新添加点上传成功！");
                                    } else {
                                        Log.w(TAG, "上一级塔新添加点再次上传失败:" + result);
                                        ToastUtils.setResultToToast("上一级塔新添加点上传失败！");
                                    }
                                }
                            }
                        });
                    }
                }
            } else {
                Log.w(TAG, "上一级塔新添加点更新失败");
                ToastUtils.setResultToToast("上一级塔新添加点更新失败！");
            }
        }
    }

    /**
     * 更新杆塔的航迹文件：将杆塔的首尾点位跟杆塔的最高点进行比较，如果比最高点高度相差0.5m，则添加安全点
     *
     * @param towerPointData
     */
    public static boolean checkAndAddSafePoint(TowerPointData towerPointData) {
        if (towerPointData == null) {
            return false;
        }
        FileUtil.printLongText(TAG, "checkAndAddSafePoint towerPointData WayPointList:" + GsonUtil.getJsonString(towerPointData.getWayPointList()));
        boolean isAddSafePoint = false;
        List<PointSimpleData> allPointSimpleList = new ArrayList<>(towerPointData.getWayPointList());
        if (!allPointSimpleList.isEmpty()) {
            double maxHeight = allPointSimpleList.get(0).getAlt();
            for (int i = 0; i < allPointSimpleList.size(); i++) {
                if (allPointSimpleList.get(i).getAlt() > maxHeight) {
                    maxHeight = allPointSimpleList.get(i).getAlt();
                }
            }
            PointSimpleData firstPoint = allPointSimpleList.get(0);
            PointSimpleData lastPoint = allPointSimpleList.get(allPointSimpleList.size() - 1);
            PointSimpleData prePoint = null, afterPoint = null;
            if (maxHeight - firstPoint.getAlt() > 0.5) {
                double diffAlt = maxHeight - firstPoint.getAlt();
                PointSimpleData pointSimpleData = new PointSimpleData();
                setSafePointData(pointSimpleData, firstPoint);
                prePoint = WayPointKit.Companion.getP(pointSimpleData, diffAlt, DegreeConvertUtil.antiYaw(pointSimpleData.getHead()), pointSimpleData.getGimbalPitch(), pointSimpleData.getHead(), 1);
            }
            if (maxHeight - lastPoint.getAlt() > 0.5) {
                double diffAlt = maxHeight - lastPoint.getAlt();
                PointSimpleData pointSimpleData = new PointSimpleData();
                setSafePointData(pointSimpleData, lastPoint);
                afterPoint = WayPointKit.Companion.getP(pointSimpleData, diffAlt, pointSimpleData.getHead(), pointSimpleData.getGimbalPitch(), pointSimpleData.getHead(), 1);
            }
            if (prePoint != null || afterPoint != null) {
                List<PointSimpleData> waypointList = new ArrayList<>();
                if (prePoint != null) {
                    Log.i(TAG, "checkAndAddSafePoint:增加前安全点");
                    waypointList.add(prePoint);
                }
                List<PointSimpleData> towerWaypointList = new ArrayList<>(towerPointData.getWayPointList());
                waypointList.addAll(towerWaypointList);
                if (afterPoint != null) {
                    Log.i(TAG, "checkAndAddSafePoint:增加后安全点");
                    waypointList.add(afterPoint);
                }
                towerPointData.getWayPointList().clear();
                towerPointData.setWayPointList(waypointList);
                isAddSafePoint = true;
            }
        }
        return isAddSafePoint;
    }

    /**
     * 设置过渡安全的参数：是为了适配如果首尾点是拍照点的话直接copy就会变成增加了个拍照点，
     * 所以增加过渡点的时候需要将参考点位的参数设置一下
     *
     * @param pointSimpleData     修改为安全点后的首尾点
     * @param tempPointSimpleData 航点中的首尾参考点
     */
    public static void setSafePointData(PointSimpleData pointSimpleData, PointSimpleData tempPointSimpleData) {
        pointSimpleData.setDevicePartName("过渡安全点");
        pointSimpleData.setShoot(false);
        pointSimpleData.setCameraSource(CameraVideoStreamSourceType.WIDE_CAMERA.name());
        pointSimpleData.setFocalLength(24);
        pointSimpleData.setGimbalPitch(tempPointSimpleData.getGimbalPitch());
        pointSimpleData.setHead(tempPointSimpleData.getHead());
        pointSimpleData.setLon(tempPointSimpleData.getLon());
        pointSimpleData.setLat(tempPointSimpleData.getLat());
        pointSimpleData.setRtkPositionSolution(tempPointSimpleData.getRtkPositionSolution());
        pointSimpleData.setAlt(tempPointSimpleData.getAlt());
    }

    /**
     * 拍照完当前杆塔尝试覆盖更新参数化航迹
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     */
    public static void refreshTowerInCloud(LineTowerTaskData currentLineTowerTaskData) {
        FileUtil.printLongText(TAG, "refreshTowerInCloud getCurrentTowerAIPoints:" + GsonUtil.getJsonString(currentLineTowerTaskData.getCurrentTowerAIPoints()));
        if (!currentLineTowerTaskData.getCurrentTowerPointDataList().isEmpty()) {
            List<TowerPointData> currentTowerPointDataList = currentLineTowerTaskData.getCurrentTowerPointDataList();
            for (int i = 0; i < currentTowerPointDataList.size(); i++) {
                refreshTowerFile(currentLineTowerTaskData, currentTowerPointDataList.get(i));
            }
        } else {
            refreshTowerFile(currentLineTowerTaskData, currentLineTowerTaskData.getTmpNavTpd());
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().clear();
        //FileUtil.writeToFileWithCreateDir(currentLineTowerTaskData.getPreviewPhotoFolderPath() + "photoInfo.json", GsonUtil.getJsonString(currentLineTowerTaskData.getLineTowerPhotoInfoList()));
    }

    /**
     * 拍照完当前杆塔尝试覆盖更新参数化航迹，由于有多回路，所以有可能需要更新多次
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     * @param towerPointData           当前杆塔数据
     */
    private static void refreshTowerFile(LineTowerTaskData currentLineTowerTaskData, TowerPointData towerPointData) {
        List<PointSimpleData> currentWaypointList = new ArrayList<>(towerPointData.getWayPointList());
        currentWaypointList.addAll(currentLineTowerTaskData.getCurrentTowerAIPoints());
        //用setWayPointList而不是get去addAll是为了保证index的正确性，而不是-1
        towerPointData.setWayPointList(currentWaypointList);
        for (PointSimpleData simpleData : towerPointData.getWayPointList()) {
            if (simpleData.getShoot()) {
                simpleData.setMediaName(towerPointData.getName() + App.APPEND_STR + simpleData.getDevicePartName() + ".JPG");
            }
        }

        /* String towerFileBefore = towerPointData.getTowerFile();
        String towerFileAfter = towerFileBefore.replaceFirst("配电", "树障");
        towerPointData.setTowerFile(towerFileAfter); */

        String newTowerContent = GsonUtil.getJsonString(towerPointData);
        FileUtil.printLongText(TAG, "创建矫正后航迹文件" + "\n" + newTowerContent);
        Log.i(TAG, "新航迹path=" + towerPointData.getTowerFile() + ";" + newTowerContent);
        if (FileUtil.writeToFileWithCreateDir(towerPointData.getTowerFile(), newTowerContent)) {
            File file = new File(towerPointData.getTowerFile());
            if (file.exists()) {
                Log.w(TAG, "矫正后航迹更新成功");
                //ToastUtils.setResultToToast("航迹更新成功");
                if (currentLineTowerTaskData.isOnLineTask()) {
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            String currentTowerNo = towerPointData.getTowerName();
                            String result = UserApiUtil.uploadRouteFile(currentLineTowerTaskData.getTask_id(), file);
                            if (result == null) {
                                towerFinish(currentTowerNo, currentLineTowerTaskData.getTask_id());
                                ToastUtils.setResultToToast("航迹上传成功");
                            } else {
                                Log.w(TAG, "矫正后航迹首次上传失败:" + result);
                                String result1 = UserApiUtil.uploadRouteFile(currentLineTowerTaskData.getTask_id(), file);
                                if (result1 == null) {
                                    towerFinish(currentTowerNo, currentLineTowerTaskData.getTask_id());
                                    ToastUtils.setResultToToast("航迹上传成功");
                                } else {
                                    Log.w(TAG, "矫正后航迹再次上传失败:" + result);
                                    ToastUtils.setResultToToast("航迹上传失败");
                                }
                            }
                        }
                    });
                }
            }
        } else {
            Log.w(TAG, "矫正后航迹更新失败");
            ToastUtils.setResultToToast("航迹更新失败");
        }
    }

    /**
     * 切换线路时保存线路信息
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     * @param lineName                 线路名称
     */
    public static void refreshTaskLineInfo(LineTowerTaskData currentLineTowerTaskData, String lineName) {
        Log.i(TAG, "refreshTaskLineInfo " + lineName);
        currentLineTowerTaskData.setLineName(lineName);
        currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
        if (!currentLineTowerTaskData.getLineNames().contains(lineName)) {
            currentLineTowerTaskData.getLineNames().add(lineName);
        }
        currentLineTowerTaskData.getCurrentTowerPointDataList().clear();
        currentLineTowerTaskData.getPreTowerPointDataList().clear();
    }

    /**
     * 创建任务前保存线路信息
     *
     * @param lineNames 线路名称列表
     * @return
     */
    public static void initTaskLineInfo(LineTowerTaskData currentLineTowerTaskData, List<String> lineNames) {
        Log.i(TAG, "initTaskLineInfo " + lineNames);
        if (currentLineTowerTaskData == null) {
            currentLineTowerTaskData = new LineTowerTaskData();
        }
        currentLineTowerTaskData.setScene_id(App.getInstance().getLoginUserDetailData().sceneId);
        String temp = lineNames.get(lineNames.size() - 1);
        currentLineTowerTaskData.setVoltage(LineRuleUtils.getKvFromLineName(temp));
        currentLineTowerTaskData.setLineName(temp);
        currentLineTowerTaskData.setTowerCount(0);
        currentLineTowerTaskData.setLineNames(lineNames);
        currentLineTowerTaskData.setTowerNames(new ArrayList<>());
        currentLineTowerTaskData.setLineTowerPhotoInfoList(new ArrayList<>());
        currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
        currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
        currentLineTowerTaskData.getCurrentTowerPointDataList().clear();
        currentLineTowerTaskData.getPreTowerPointDataList().clear();
        FileUtil.printLongText(TAG, "initTaskLineInfo " + GsonUtil.getJsonString(currentLineTowerTaskData));
    }

    /**
     * 创建任务
     *
     * @param taskChooseActivity 用来获取任务数据
     */
    public static void createPeiwangTask(TaskChooseActivity taskChooseActivity) {
        LineTowerTaskData currentLineTowerTaskData = taskChooseActivity.getCurrentLineTowerTaskData();
        try {
            FileUtil.printLongText(TAG, " CurrentLineTowerTaskData " + GsonUtil.toPrettyFormat(currentLineTowerTaskData));
        } catch (Exception e) {
            e.printStackTrace();
        }
        taskChooseActivity.runOnUiThread(() -> DataDialogUtil.showDataDialog(taskChooseActivity, "创建中..."));
        UserApiUtil.createTask(ResponseResult.TaskInfoBean.class, currentLineTowerTaskData)
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .subscribe(new Subscriber<ResponseTResult<ResponseResult.TaskInfoBean>>() {
                    @Override
                    public void onCompleted() {
                        taskChooseActivity.runOnUiThread(DataDialogUtil::dismissDataDialog);
                        unsubscribe();
                    }

                    @Override
                    public void onError(Throwable e) {
                        taskChooseActivity.runOnUiThread(DataDialogUtil::dismissDataDialog);
                        Log.printErrStackTrace(TAG, e, "createTask 创建任务失败");
                        unsubscribe();
                    }

                    @Override
                    public void onNext(ResponseTResult<ResponseResult.TaskInfoBean> responseResult) {
                        taskChooseActivity.runOnUiThread(DataDialogUtil::dismissDataDialog);
                        unsubscribe();
                        if (responseResult == null) {
                            Log.e(TAG, "createTask 创建任务");
                            return;
                        }
                        try {
                            Thread.sleep(20);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        try {
                            if (responseResult.getData() != null) {
                                ToastUtils.setResultToToast("创建任务成功");
                                ResponseResult.TaskInfoBean taskBean = responseResult.getData();
                                taskChooseActivity.setChosenTask(taskBean.getConvertedTaskInfo());
                                Log.i(TAG, "createTask taskBean :" + GsonUtil.getJsonString(taskBean));
                                currentLineTowerTaskData.setTask_id(taskBean.getTask_id());
                                currentLineTowerTaskData.setTask_no(taskBean.getTask_no());
                                currentLineTowerTaskData.setTask_media_bucket(taskBean.getMedia_bucket());
                            } else {
                                Log.e(TAG, "createTask taskBean :null data");
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                            Log.printErrStackTrace(TAG, e, "创建任务失败");
                        }
                    }
                });
    }

    /**
     * 上报巡检完当前杆塔
     *
     * @param tower_no 当前巡检杆塔号
     * @param task_id  当前任务ID
     */
    public static void towerFinish(String tower_no, long task_id) {
        try {
            Log.i(TAG, "towerFinish tower_no: " + tower_no + ",task_id: " + task_id);
        } catch (Exception e) {
            e.printStackTrace();
        }
        UserApiUtil.towerFinish(ResponseTResult.LineTowerBean.class, tower_no, task_id)
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .subscribe(new Subscriber<ResponseTResult<ResponseTResult.LineTowerBean>>() {
                    @Override
                    public void onCompleted() {
                        unsubscribe();
                    }

                    @Override
                    public void onError(Throwable e) {
                        unsubscribe();
                    }

                    @Override
                    public void onNext(ResponseTResult<ResponseTResult.LineTowerBean> responseResult) {
                        unsubscribe();
                    }
                });
    }

    public static void addNewTowerFilePathList(LineTowerTaskData lineTowerTaskData) {
        try {
            if (lineTowerTaskData.getCurrentTowerPointDataList().size() > 1) {
                for (int i = 0; i < lineTowerTaskData.getCurrentTowerPointDataList().size(); i++) {
                    if (lineTowerTaskData.getCurrentTowerPointDataList().get(i) != null && lineTowerTaskData.getCurrentTowerPointDataList().get(i).getTowerFile() != null) {
                        lineTowerTaskData.getNewTowerFilePathList().add(lineTowerTaskData.getCurrentTowerPointDataList().get(i).getTowerFile());
                    }
                }
            } else {
                if (lineTowerTaskData.getTmpNavTpd() != null && lineTowerTaskData.getTmpNavTpd().getTowerFile() != null) {
                    lineTowerTaskData.getNewTowerFilePathList().add(lineTowerTaskData.getTmpNavTpd().getTowerFile());
                }
            }
        } catch (Exception exception) {
            Log.e(TAG, "addNewTowerFilePathList exception:" + exception);
        }
    }

    /**
     * 保存多回路线路杆塔列表
     *
     * @param peiWangLineAndTowerPatchList 当前的多回路线路杆塔列表
     */
    public static void saveLinePatch(List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList) {
        try {
            String content = GsonUtil.getJsonString(peiWangLineAndTowerPatchList);
            SharedPreferencesUtil.setSpSaveLinePatch(App.getInstance().getApplication(), content);
        } catch (Exception e) {
            Log.i(TAG, "saveLinePatch exception :" + e.getMessage());
        }
    }

    /**
     * 获取保存的多回路信息
     *
     * @return 多回路线路杆塔列表
     */
    public static List<PeiWangLineAndTowerPatch> getSaveLinePatch() {
        List<PeiWangLineAndTowerPatch> currentLineAndTowerPatchList = new ArrayList<>();
        String content = SharedPreferencesUtil.getSpSaveLinePatch(App.getInstance().getApplication());
        if (!TextUtils.isEmpty(content)) {
            List<PeiWangLineAndTowerPatch> list = new ArrayList<>();
            try {
                JSONArray jsonArray = new JSONArray(content);
                for (int i = 0; i < jsonArray.length(); i++) {
                    JSONObject jsonObject = jsonArray.getJSONObject(i);
                    PeiWangLineAndTowerPatch data = GsonUtil.fromJson(jsonObject.toString(), PeiWangLineAndTowerPatch.class);
                    if (data != null) {
                        list.add(data);
                    }
                }
            } catch (Exception e) {
                Log.i(TAG, "getLinePatch exception :" + e.getMessage());
            }
            if (!list.isEmpty()) {
                currentLineAndTowerPatchList.addAll(list);
            }
        }
        return currentLineAndTowerPatchList;
    }
}
