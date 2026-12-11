package com.fczw.aipatrol.data;

import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.fczw.aipatrol.util.GsonUtil;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;


/**
 * @author chengzhen
 */
public class TaskInfo {

    private long taskCreateTime;
    private long taskStartTime;
    private long taskEndTime;

    private String taskCreateTimeFormat;
    private String taskStartTimeFormat;
    private String taskEndTimeFormat;

    private String taskNO;
    //任务模式描述
    private String patrolType;
    //任务线路列表
    private List<String> patrolLineNames;

    //任务线路ID列表
    private List<Long> lineIDs;
    //任务杆塔号列表
    private List<String> patrolTowerNames;
    //任务杆塔ID列表
    private List<Long> towerIDs;
    //任务作业人员列表
    private String[] assignedWorker;
    private String assignedWorkerLeader;
    private String content;

    //任务所在的飞机序列号
    private String patrolDroneName;
    private String workerDepartment;
    //任务杆塔数据列表
    private List<TowerPointData> towerPointDataList;

    //任务杆塔列表：基建场景
    private List<ResponseResult.TaskInfoBean.AirLinesBean.TowersBean> towersBeanList;

    //任务航迹文件下载状态
    private boolean fileDownload = false;
    //任务当前本地的绑定状态
    private boolean bound = false;

    //任务完成：线路为空，任务状态为已取消或已完成
    private boolean finished = false;

    //采点任务： true 是
    private boolean areCollectionTask = false;

    //平台下发的有杆塔数据的采点任务
    private boolean isCollectionWithTower = false;

    private String media_bucket;

    //场景ID
    private int scene_id;
    //场景名称
    private String scene_name;
    //任务ID
    private long task_id;
    //任务名称
    private String task_name;
    //任务模式：1 - 精细巡检；2 - 航线踩点；3 - AI自主巡检；4-通道巡检;5-特殊巡检
    private int task_mode = 1;
    //任务创建来源 1 平台 2 app
    private int source;
    private boolean towerLoad = false;
    private String[] shoot_name;

    //任务状态  0-待处理  1- 送检中，作业中  2-已完成
    private int taskStatus;

    public int getTaskStatus() {
        return taskStatus;
    }

    public void setTaskStatus(int taskStatus) {
        this.taskStatus = taskStatus;
    }

    public long getTask_id() {
        return task_id;
    }

    public void setTask_id(long task_id) {
        this.task_id = task_id;
    }

    public List<ResponseResult.TaskInfoBean.AirLinesBean.TowersBean> getTowersBeanList() {
        return towersBeanList;
    }

    public void setTowersBeanList(List<ResponseResult.TaskInfoBean.AirLinesBean.TowersBean> towersBeanList) {
        this.towersBeanList = towersBeanList;
    }

    public String getTask_name() {
        return task_name;
    }

    public void setTask_name(String task_name) {
        this.task_name = task_name;
    }

    public int getTask_mode() {
        return task_mode;
    }

    public void setTask_mode(int task_mode) {
        this.task_mode = task_mode;
    }

    public String getMedia_bucket() {
        return media_bucket;
    }

    public void setMedia_bucket(String media_bucket) {
        this.media_bucket = media_bucket;
    }

    public boolean isFileDownload() {
        return fileDownload;
    }

    public void setFileDownload(boolean fileDownload) {
        this.fileDownload = fileDownload;
    }


    public boolean isBound() {
        return bound;
    }

    public void setBound(boolean bound) {
        this.bound = bound;
    }


    public String getTaskStartTimeFormat() {
        return taskStartTimeFormat;
    }

    public void setTaskStartTimeFormat(String taskStartTimeFormat) {
        this.taskStartTimeFormat = taskStartTimeFormat;
    }

    public String getTaskEndTimeFormat() {
        return taskEndTimeFormat;
    }

    public void setTaskEndTimeFormat(String taskEndTimeFormat) {
        this.taskEndTimeFormat = taskEndTimeFormat;
    }

    public long getTaskCreateTime() {
        return taskCreateTime;
    }

    public void setTaskCreateTime(long taskCreateTime) {
        this.taskCreateTime = taskCreateTime;
    }

    public String getTaskCreateTimeFormat() {
        return taskCreateTimeFormat;
    }

    public void setTaskCreateTimeFormat(String taskCreateTimeFormat) {
        this.taskCreateTimeFormat = taskCreateTimeFormat;
    }

    public int getSource() {
        return source;
    }

    public void setSource(int source) {
        this.source = source;
    }

    public List<String> getLocalTowerFilePath() {
        return localTowerFilePath;
    }

    private List<String> localTowerFilePath = new ArrayList<>();

    public List<String> getRemoteTowerFilePath() {
        return remoteTowerFilePath;
    }

    private List<String> remoteTowerFilePath = new ArrayList<>();


    public TaskInfo() {

    }

    public TaskInfo(String taskNO, String taskStartTimeFormat, String taskEndTimeFormat,
                    String patrolType, List<String> patrolLineNames,
                    String[] assignedWorker, String assignedWorkerLeader,
                    String patrolDroneName, String workerDepartment) {
        this.taskStartTimeFormat = taskStartTimeFormat;
        this.taskEndTimeFormat = taskEndTimeFormat;
        this.taskNO = taskNO;
        this.patrolType = patrolType;
        this.patrolLineNames = patrolLineNames;
        this.assignedWorker = assignedWorker;
        this.assignedWorkerLeader = assignedWorkerLeader;
        this.patrolDroneName = patrolDroneName;
        this.workerDepartment = workerDepartment;
    }

    public String getTaskTimeDescription() {
        if (!TextUtils.isEmpty(taskStartTimeFormat)) {
            return taskStartTimeFormat;
        }
        return "";
    }


    public long getTaskStartTime() {
        return taskStartTime;
    }

    public void setTaskStartTime(long taskStartTime) {
        this.taskStartTime = taskStartTime;
    }

    public long getTaskEndTime() {
        return taskEndTime;
    }

    public void setTaskEndTime(long taskEndTime) {
        this.taskEndTime = taskEndTime;
    }

    public String getTaskNO() {
        return taskNO;
    }

    public void setTaskNO(String taskNO) {
        this.taskNO = taskNO;
    }

    public String getPatrolType() {
        return patrolType;
    }

    public void setPatrolType(String patrolType) {
        this.patrolType = patrolType;
    }

    public List<String> getPatrolLineName() {
        return patrolLineNames;
    }

    public String getPatrolLineNameDescription() {
        StringBuilder stringBuilder = new StringBuilder();
        if (patrolLineNames != null && !patrolLineNames.isEmpty()) {
            for (int i = 0; i < patrolLineNames.size(); i++) {
                if (i == patrolLineNames.size() - 1) {
                    stringBuilder.append(patrolLineNames.get(i));
                } else {
                    stringBuilder.append(patrolLineNames.get(i)).append("、");
                }
            }
        }
        return stringBuilder.toString();
    }

    public void setPatrolLineName(List<String> patrolLineNames) {
        this.patrolLineNames = patrolLineNames;
    }

    public int getScene_id() {
        return scene_id;
    }

    public void setScene_id(int scene_id) {
        this.scene_id = scene_id;
    }

    public String getScene_name() {
        return scene_name;
    }

    public void setScene_name(String scene_name) {
        this.scene_name = scene_name;
    }

    public List<Long> getLineIDs() {
        return lineIDs;
    }

    public void setLineIDs(List<Long> lineIDs) {
        this.lineIDs = lineIDs;
    }

    public List<String> getPatrolTowerNames() {
        return patrolTowerNames;
    }

    public void setPatrolTowerNames(List<String> patrolTowerNames) {
        this.patrolTowerNames = patrolTowerNames;
    }

    public String getPatrolTowerNamesDescription() {
        StringBuilder stringBuilder = new StringBuilder();
        if (patrolTowerNames != null && !patrolTowerNames.isEmpty()) {
            /*try {
                Collections.sort(patrolTowerNames, TowerPointData.TowerPointDataComparatorName);
            } catch (Exception e) {
                e.printStackTrace();
            }*/
            for (int i = 0; i < patrolTowerNames.size(); i++) {
                if (i == patrolTowerNames.size() - 1) {
                    stringBuilder.append(patrolTowerNames.get(i));
                } else {
                    stringBuilder.append(patrolTowerNames.get(i)).append("、");
                }
            }
        }
        return stringBuilder.toString();
    }

    public List<Long> getTowerIDs() {
        return towerIDs;
    }

    public void setTowerIDs(List<Long> towerIDs) {
        this.towerIDs = towerIDs;
    }

    public String[] getAssignedWorker() {
        return assignedWorker;
    }

    public void setAssignedWorker(String[] assignedWorker) {
        this.assignedWorker = assignedWorker;
    }

    public String getAssignedWorkerLeader() {
        return assignedWorkerLeader;
    }

    public void setAssignedWorkerLeader(String assignedWorkerLeader) {
        this.assignedWorkerLeader = assignedWorkerLeader;
    }

    public String getPatrolDroneName() {
        return patrolDroneName;
    }

    public void setPatrolDroneName(String patrolDroneName) {
        this.patrolDroneName = patrolDroneName;
    }

    public String getWorkerDepartment() {
        return workerDepartment;
    }

    public void setWorkerDepartment(String workerDepartment) {
        this.workerDepartment = workerDepartment;
    }

    public List<TowerPointData> getTowerPointDataList() {
        return towerPointDataList;
    }

    public void setTowerPointDataList(List<TowerPointData> towerPointDataList) {
        this.towerPointDataList = towerPointDataList;
    }

    public String getTaskTowersDescription() {
        if (towerPointDataList == null || towerPointDataList.isEmpty()) {
            return null;
        }
        /*try {
            Collections.sort(towerPointDataList, TowerPointData.TowerPointDataComparator);
        } catch (Exception e) {
            e.printStackTrace();
        }*/
        StringBuilder stringBuilder = new StringBuilder();
        for (int i = 0; i < towerPointDataList.size(); i++) {
            if (i < towerPointDataList.size() - 1) {
                stringBuilder.append(towerPointDataList.get(i).getName()).append("、");
            } else {
                stringBuilder.append(towerPointDataList.get(i).getName());
            }
        }
        return stringBuilder.toString();
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public void clearCache() {

        if (towerPointDataList != null) {
            towerPointDataList.clear();
        }
    }

    public boolean isFinished() {
        return finished;
    }

    public void setFinished(boolean finished) {
        this.finished = finished;
    }

    public boolean isTowerLoad() {
        return towerLoad;
    }

    public void setTowerLoad(boolean towerLoad) {
        this.towerLoad = towerLoad;
    }

    public boolean isAreCollectionTask() {
        return areCollectionTask;
    }

    public void setAreCollectionTask(boolean areCollectionTask) {
        this.areCollectionTask = areCollectionTask;
    }

    public boolean isCollectionWithTower() {
        return isCollectionWithTower;
    }

    public void setCollectionWithTower(boolean collectionWithTower) {
        isCollectionWithTower = collectionWithTower;
    }

    private List<TowerPointData> collectionTowerPointDataList = new ArrayList<>();

    public List<TowerPointData> getCollectionTowerPointDataList() {
        if (!needCollection()) {
            collectionTowerPointDataList.clear();
        }
        Log.i("TaskInfo", "collectionTowerPointDataList:" + collectionTowerPointDataList);
        return collectionTowerPointDataList;
    }

    public String[] getShoot_name() {
        return shoot_name;
    }

    public void setShoot_name(String[] shoot_name) {
        this.shoot_name = shoot_name;
    }

    public boolean needCollection() {
        collectionTowerPointDataList.clear();
        boolean need = false;
        if (towerPointDataList != null && !towerPointDataList.isEmpty()) {
            for (TowerPointData towerPointData : towerPointDataList) {
                if (towerPointData.getNeedCollection()) {
                    collectionTowerPointDataList.add(towerPointData);
                    need = true;
                }
            }
        }
        return need;
    }

    @NonNull
    @Override
    public String toString() {
        return "TaskInfo{" +
                ", taskNO='" + taskNO + '\'' +
                ", patrolType='" + patrolType + '\'' +
                ", patrolLineNames=" + GsonUtil.getJsonString(patrolLineNames) +
                ", towerPointDataList=" + GsonUtil.getJsonString(towerPointDataList) +
                ", towersBeanList=" + GsonUtil.getJsonString(towersBeanList) +
                ", fileDownload=" + fileDownload +
                ", bound=" + bound +
                ", finished=" + finished +
                ", areCollectionTask=" + areCollectionTask +
                ", isCollectionWithTower=" + isCollectionWithTower +
                ", scene_name='" + scene_name + '\'' +
                ", task_name='" + task_name + '\'' +
                ", task_mode=" + task_mode +
                ", source=" + source +
                ", towerLoad=" + towerLoad +
                ", localTowerFilePath=" + GsonUtil.getJsonString(localTowerFilePath) +
                ", remoteTowerFilePath=" + GsonUtil.getJsonString(remoteTowerFilePath) +
                ", collectionTowerPointDataList=" + GsonUtil.getJsonString(collectionTowerPointDataList) +
                '}';
    }
}
