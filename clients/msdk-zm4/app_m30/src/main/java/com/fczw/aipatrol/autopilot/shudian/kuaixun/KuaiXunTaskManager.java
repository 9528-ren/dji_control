package com.fczw.aipatrol.autopilot.shudian.kuaixun;

import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.activity.TaskChooseActivity;
import com.airia.drone.ui.dialog.DataDialogUtil;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.TowerType;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerSideShootStrategy;
import com.fczw.aipatrol.data.LineTowerPhotoInfo;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.data.ResponseTResult;
import com.fczw.aipatrol.data.TaskDataBean;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import rx.Subscriber;
import rx.schedulers.Schedulers;

public class KuaiXunTaskManager {

    private static final String TAG = "Patrol@KuaiXun@TaskManager";

    /**
     * 创建杆塔，配置杆塔属性，添加手动采点的数据
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     * @param towerShotStrategy        点位生成规则，杆塔属性
     * @param kuaiXunNavSetting        配置数据
     */
    public static String createTowerInCloud(LineTowerTaskData currentLineTowerTaskData, KuaiXunTowerSideShootStrategy towerShotStrategy, KuaiXunNavSetting kuaiXunNavSetting) {
        if (towerShotStrategy == null) {
            return "配置参数towerShotStrategy为null";
        }
        if (kuaiXunNavSetting == null) {
            return "配置参数kuaiXunNavSetting为null";
        }
        if (currentLineTowerTaskData.getTmpNavTpd() != null) {
            if (currentLineTowerTaskData.isWayPointFlyToTower()) {
                LineParamData.LineTowerData lineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex());
                Log.i(TAG, "createTowerInCloud--生成数据:" + lineTowerData);
                currentLineTowerTaskData.getTmpNavTpd().setTowerAbsoluteAltInMM((int) Math.round(Double.parseDouble(lineTowerData.getTowerAbsolutAlt()) * 1_000));
                currentLineTowerTaskData.getTmpNavTpd().setTowerLat(lineTowerData.getTowerLat());
                currentLineTowerTaskData.getTmpNavTpd().setTowerLon(lineTowerData.getTowerLon());
            } else {
                currentLineTowerTaskData.getTmpNavTpd().setTowerAbsoluteAltInMM((int) (currentLineTowerTaskData.getCurrentTowerAbsoluteHeight() * 1000));
                currentLineTowerTaskData.getTmpNavTpd().setTowerLat(String.valueOf(currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude));
                currentLineTowerTaskData.getTmpNavTpd().setTowerLon(String.valueOf(currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude));
            }
            currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
            currentLineTowerTaskData.getTmpNavTpd().setTowerFile(App.getInstance().getSdRecordPointFolderPath() + currentLineTowerTaskData.getTmpNavTpd().getLineName() + "/" + currentLineTowerTaskData.getTmpNavTpd().getName() + ".json");

            //如果存在手动添加到下一级塔的点，则在塔顶自动生成的点前加上这些点
            currentLineTowerTaskData.getTmpNavTpd().setWayPointList(currentLineTowerTaskData.getNextTowerExtraPoints());
            currentLineTowerTaskData.getTmpNavTpd().setTowerType(towerShotStrategy.towerType == TowerType.zhi_xian_jiao_gang_ta ? 1 : 2);
            currentLineTowerTaskData.getTmpNavTpd().setFilled(true);
            currentLineTowerTaskData.getTmpNavTpd().setPw(false);
            for (PointSimpleData simpleData : currentLineTowerTaskData.getTmpNavTpd().getWayPointList()) {
                if (simpleData.getShoot()) {
                    simpleData.setMediaName(currentLineTowerTaskData.getTmpNavTpd().getName() + App.APPEND_STR
                            + simpleData.getDevicePartName() + ".JPG");
                }
            }
            currentLineTowerTaskData.getTmpNavTpd().setCollected(true);
            String newTowerContent = GsonUtil.getJsonString(currentLineTowerTaskData.getTmpNavTpd());
            FileUtil.printLongText(TAG, "AI采塔 创建新航迹文件" + "\n" + newTowerContent);
            //保留上一级塔信息
            currentLineTowerTaskData.setPreTowerPointData(currentLineTowerTaskData.getTmpNavTpd());
            if (FileUtil.writeToFileWithCreateDir(currentLineTowerTaskData.getTmpNavTpd().getTowerFile(), newTowerContent)) {
                Log.i(TAG, "数据写入--" + currentLineTowerTaskData.getTmpNavTpd().getTowerFile());
                File file = new File(currentLineTowerTaskData.getTmpNavTpd().getTowerFile());
                if (file.exists()) {
                    //在生成塔之前添加的点的TaskDataBean需要更新，并添加到本次任务的TaskDataBean列表中
                    for (TaskDataBean taskDataBean : currentLineTowerTaskData.getNextTowerExtraTaskDataBeans()) {
                        updateTaskDataBean(taskDataBean, currentLineTowerTaskData.getTmpNavTpd(), currentLineTowerTaskData, kuaiXunNavSetting.isNeedThermalPhoto());
                    }
                    currentLineTowerTaskData.getNextTowerExtraTaskDataBeans().clear();
                    currentLineTowerTaskData.getTowerNames().add(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
                    currentLineTowerTaskData.getTmpNavTpd().setCollected(true);
                    TowerPointData towerPointData = currentLineTowerTaskData.getTmpNavTpd();
                    currentLineTowerTaskData.getTotalTowerPointDataList().add(towerPointData);
                    return null;
                }
            }
            currentLineTowerTaskData.getNextTowerExtraPoints().clear();
        }
        return "创建杆塔失败";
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
        taskDataBean.setTowerIndexInTask(currentLineTowerTaskData.getLastTowerIndexInTask() + currentLineTowerTaskData.getTowerCount());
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
        taskDataBean.setTowerIndexInTask(currentLineTowerTaskData.getLastTowerIndexInTask() + currentLineTowerTaskData.getTowerCount());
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
     * 当上一级塔有手动添加的点时：1、更新本地航迹文件；2、将更新后的航迹文件上传到服务器上
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     */
    public static void updateTowerInCloud(LineTowerTaskData currentLineTowerTaskData) {
        FileUtil.printLongText(TAG, "updateTowerInCloud tmpNavTpd:" + GsonUtil.getJsonString(currentLineTowerTaskData.getTmpNavTpd()));
        FileUtil.printLongText(TAG, "updateTowerInCloud preTowerPointData:" + GsonUtil.getJsonString(currentLineTowerTaskData.getPreTowerPointData()));
        File preTowerFile;
        if (currentLineTowerTaskData.getPreTowerPointData() != null && currentLineTowerTaskData.getPreTowerPointData().getTowerFile() != null) {
            preTowerFile = new File(currentLineTowerTaskData.getPreTowerPointData().getTowerFile());
        } else if (currentLineTowerTaskData.getTmpNavTpd() != null && currentLineTowerTaskData.getTmpNavTpd().getTowerFile() != null) {
            preTowerFile = new File(currentLineTowerTaskData.getTmpNavTpd().getTowerFile());
        } else {
            //todo
            //暂定：如果没有前一基塔也没有当前塔的信息，就不更新杆塔点位信息
            Log.i(TAG, "updateTowerInCloud TowerFile 为null");
            return;
        }
        String towerContent = FileUtil.readContentFromFile(preTowerFile);
        TowerPointData preTowerPointData = GsonUtil.fromJson(towerContent, TowerPointData.class);
        List<PointSimpleData> preWaypointList = new ArrayList<>(preTowerPointData.getWayPointList());
        //该地方添加塔顶生成的点位只在拍照阶段未保存的时候才会添加进去，拍照阶段添加进去的就只会添加空数据了。
        preWaypointList.addAll(currentLineTowerTaskData.getCurrentTowerAIPoints());
        preWaypointList.addAll(currentLineTowerTaskData.getPreTowerExtraPoints());
        preTowerPointData.getWayPointList().clear();
        preTowerPointData.setWayPointList(preWaypointList);
        for (PointSimpleData simpleData : preTowerPointData.getWayPointList()) {
            if (simpleData.getShoot()) {
                simpleData.setMediaName(preTowerPointData.getName() + App.APPEND_STR + simpleData.getDevicePartName() + ".JPG");
            }
        }
        preTowerPointData.setAircraftModel(AiriaDroneStatus.getDroneStatus().model);
        String newTowerContent = GsonUtil.getJsonString(preTowerPointData);
        FileUtil.printLongText(TAG, "更新杆塔航迹" + "\n" + newTowerContent);
        if (FileUtil.writeToFileWithCreateDir(preTowerPointData.getTowerFile(), newTowerContent)) {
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


    /**
     * 拍照完当前杆塔尝试覆盖更新参数化航迹
     *
     * @param currentLineTowerTaskData 当前任务的所有数据
     */
    public static void refreshTowerInCloud(LineTowerTaskData currentLineTowerTaskData) {
        FileUtil.printLongText(TAG, "refreshTowerInCloud getCurrentTowerAIPoints:" + GsonUtil.getJsonString(currentLineTowerTaskData.getCurrentTowerAIPoints()));
        List<PointSimpleData> currentWaypointList = new ArrayList<>(currentLineTowerTaskData.getTmpNavTpd().getWayPointList());
        currentWaypointList.addAll(currentLineTowerTaskData.getCurrentTowerAIPoints());
        //用setWayPointList而不是get去addAll是为了保证index的正确性，而不是-1
        currentLineTowerTaskData.getTmpNavTpd().setWayPointList(currentWaypointList);
        currentLineTowerTaskData.getCurrentTowerAIPoints().clear();
        for (PointSimpleData simpleData : currentLineTowerTaskData.getTmpNavTpd().getWayPointList()) {
            if (simpleData.getShoot()) {
                simpleData.setMediaName(currentLineTowerTaskData.getTmpNavTpd().getName() + App.APPEND_STR
                        + simpleData.getDevicePartName() + ".JPG");
            }
        }
        String newTowerContent = GsonUtil.getJsonString(currentLineTowerTaskData.getTmpNavTpd());
        FileUtil.printLongText(TAG, "创建矫正后航迹文件" + "\n" + newTowerContent);
        Log.i(TAG, "新航迹path=" + currentLineTowerTaskData.getTmpNavTpd().getTowerFile() + ";" + newTowerContent);
        if (FileUtil.writeToFileWithCreateDir(currentLineTowerTaskData.getTmpNavTpd().getTowerFile(), newTowerContent)) {
            File file = new File(currentLineTowerTaskData.getTmpNavTpd().getTowerFile());
            if (file.exists()) {
                Log.w(TAG, "矫正后航迹更新成功");
                ToastUtils.setResultToToast("航迹更新成功");
                if (currentLineTowerTaskData.isOnLineTask()) {
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            String currentTowerNo = currentLineTowerTaskData.getTower_no();
                            String result = UserApiUtil.uploadRouteFile(currentLineTowerTaskData.getTask_id(), file);
                            if (result == null) {
                                towerFinish(currentTowerNo, currentLineTowerTaskData.getTask_id());
                                ToastUtils.setResultToToast("航迹上传成功");
                            } else {
                                Log.w(TAG, "矫正后航迹首次上传失败:" + result);
                                String result1 = UserApiUtil.uploadRouteFile(currentLineTowerTaskData.getTask_id(), file);
                                if (result1 == null) {
                                    ToastUtils.setResultToToast("航迹上传成功！");
                                } else {
                                    Log.w(TAG, "航迹再次上传失败:" + result);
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
        FileUtil.writeToFileWithCreateDir(currentLineTowerTaskData.getPreviewPhotoFolderPath() + "photoInfo.json", GsonUtil.getJsonString(currentLineTowerTaskData.getLineTowerPhotoInfoList()));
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
        currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
        currentLineTowerTaskData.setScene_id(App.getInstance().getLoginUserDetailData().sceneId);
        String temp = lineNames.get(lineNames.size() - 1);
        currentLineTowerTaskData.setVoltage(LineRuleUtils.getKvFromLineName(temp));
        currentLineTowerTaskData.setLineName(temp);
        currentLineTowerTaskData.setTowerCount(0);
        currentLineTowerTaskData.setLineNames(lineNames);
        currentLineTowerTaskData.setTowerNames(new ArrayList<>());
        currentLineTowerTaskData.setLineTowerPhotoInfoList(new ArrayList<>());
        currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
        FileUtil.printLongText(TAG, "initTaskLineInfo " + GsonUtil.getJsonString(currentLineTowerTaskData));
    }

    /**
     * 创建任务
     *
     * @param taskChooseActivity 用来获取任务数据
     */
    public static void createKuaiXunTask(TaskChooseActivity taskChooseActivity) {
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
}
