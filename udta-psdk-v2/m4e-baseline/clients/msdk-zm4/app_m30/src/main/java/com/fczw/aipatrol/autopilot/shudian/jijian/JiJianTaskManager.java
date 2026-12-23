package com.fczw.aipatrol.autopilot.shudian.jijian;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.airia.drone.application.App;
import com.airia.drone.ui.activity.TaskChooseActivity;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.data.ResponseTResult;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.db.DbRecordUtil;
import com.fczw.aipatrol.db.TaskFinishRecord;
import com.fczw.aipatrol.http.FCSubscriberT;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import rx.Subscriber;
import rx.schedulers.Schedulers;

public class JiJianTaskManager {
    private static String TAG = "Patrol@JiJian@TaskManager";

    private static JiJianTaskManager instance = new JiJianTaskManager();

    public static JiJianTaskManager getInstance() {
        return instance;
    }

    public static LineTowerTaskData createLine(String lineName, Context context) {
        LineTowerTaskData currentLineTowerTaskData = new LineTowerTaskData();
        currentLineTowerTaskData.setScene_id(App.getInstance().getLoginUserDetailData().sceneId);
        currentLineTowerTaskData.setVoltage(LineRuleUtils.getKvFromLineName(lineName));
        currentLineTowerTaskData.setLineName(lineName);
        currentLineTowerTaskData.setTowerNames(new ArrayList<>());
        ResponseResult.LinesBean tmp = new ResponseResult.LinesBean(0, lineName,
                App.getInstance().getLoginUserDetailData().sceneId, App.getInstance().getLoginUserDetailData().sceneName, "");
        if (App.getInstance().getCurrentLinesBeans().contains(tmp)) {
            int index = App.getInstance().getCurrentLinesBeans().indexOf(tmp);
            SharedPreferencesUtil.setSpLastRecordSdLineName(context, lineName);
            return currentLineTowerTaskData;
        }

        UserApiUtil.createLine(ResponseResult.LinesBean.class, currentLineTowerTaskData)
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .subscribe(new Subscriber<ResponseResult<ResponseResult.LinesBean>>() {
                    @Override
                    public void onCompleted() {
                        unsubscribe();
                    }

                    @Override
                    public void onError(Throwable e) {
                        Log.printErrStackTrace(TAG, e, "createLine 创建线路失败");
                        unsubscribe();
                    }

                    @Override
                    public void onNext(ResponseResult<ResponseResult.LinesBean> responseResult) {
                        unsubscribe();
                        if (responseResult == null || responseResult.getData() == null) {
                            Log.e(TAG, "createLine 创建线路失败");
                            return;
                        }
                        ToastUtils.setResultToToast("创建线路成功");
                        try {
                            Thread.sleep(20);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        try {

                            List<ResponseResult.LinesBean> lineBeanList = responseResult.getData().getList();
                            Log.i(TAG, "createLine lineBeanList :" + GsonUtil.getJsonString(lineBeanList));
                            for (ResponseResult.LinesBean lineBean : lineBeanList) {
                                App.getInstance().getCurrentLinesBeans().add(new ResponseResult.LinesBean(lineBean.getId(), lineName,
                                        App.getInstance().getLoginUserDetailData().sceneId, App.getInstance().getLoginUserDetailData().sceneName, lineBean.getMedia_bucket()));
                            }
                            SharedPreferencesUtil.setSpLastRecordSdLineName(context, lineName);
                        } catch (Exception e) {
                            e.printStackTrace();
                            Log.printErrStackTrace(TAG, e, "createLine 创建线路失败");
                        }
                    }
                });
        return currentLineTowerTaskData;
    }

    public static void createJiJianTask(TaskChooseActivity taskChooseActivity) {
        LineTowerTaskData currentLineTowerTaskData = taskChooseActivity.getCurrentLineTowerTaskData();
        try {
            FileUtil.printLongText(TAG, " CurrentLineTowerTaskData " + GsonUtil.toPrettyFormat(currentLineTowerTaskData));
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (TextUtils.isEmpty(currentLineTowerTaskData.getTaskName())) {
            currentLineTowerTaskData.setTaskName("基建任务" + DateOrTimeFormatUtil.getDateAndSecondTmp(System.currentTimeMillis()));
            currentLineTowerTaskData.setMode(TaskMode.TASK_MODE_AI_NAV.mode);
        }
        UserApiUtil.createTask(ResponseResult.TaskInfoBean.class, currentLineTowerTaskData)
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .subscribe(new Subscriber<ResponseTResult<ResponseResult.TaskInfoBean>>() {
                    @Override
                    public void onCompleted() {
                        unsubscribe();
                    }

                    @Override
                    public void onError(Throwable e) {
                        Log.printErrStackTrace(TAG, e, "createTask 创建任务失败");
                        unsubscribe();
                    }

                    @Override
                    public void onNext(ResponseTResult<ResponseResult.TaskInfoBean> responseResult) {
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

    public String updateLineTower(LineTowerTaskData lineTowerTaskData) {
        StringBuilder description = new StringBuilder();
        if (lineTowerTaskData.getTower_no() == null) {
            description.append("创建线路杆塔");
        } else {
            description.append("更新线路杆塔");
        }
        CompletableFuture<String> completableFutureTower = new CompletableFuture<>();
        Log.d(TAG, "updateLineTower :" + GsonUtil.getJsonString(lineTowerTaskData));
        if (lineTowerTaskData.getTower_no() == null) {
            UserApiUtil.createLineTower(ResponseTResult.LineTowerBean.class, lineTowerTaskData)
                    .subscribe(new FCSubscriberT<ResponseTResult.LineTowerBean>(TAG, "创建线路杆塔") {
                        @Override
                        public void onSucceed(@NonNull ResponseTResult.LineTowerBean lineTowerBean) {
                            Log.i(TAG, "创建线路杆塔成功");
                            Log.i(TAG, "createLineTower lineTowerBean :" + GsonUtil.getJsonString(lineTowerBean));
                            List<String> towerNames = new ArrayList<>();
                            towerNames.add(lineTowerTaskData.getTower_no());
                            lineTowerTaskData.setTowerNames(towerNames);
                            description.append("成功");
                            completableFutureTower.complete(null);
                        }

                        @Override
                        public void onError(Throwable e) {
                            super.onError(e);
                            description.append("失败，").append(e.getMessage());
                            completableFutureTower.complete("创建线路杆塔失败" + e.getMessage());
                        }
                    });
        } else {
            UserApiUtil.updateLineTower(ResponseTResult.class, lineTowerTaskData)
                    .subscribe(new FCSubscriberT<ResponseTResult>(TAG, description.toString()) {
                        @Override
                        public void onSucceed(@NonNull ResponseTResult responseTResultResponseTResult) {
                            description.append("成功");
                            completableFutureTower.complete(null);
                        }

                        @Override
                        public void onError(Throwable e) {
                            super.onError(e);
                            description.append("失败，").append(e.getMessage());
                            completableFutureTower.complete("更新线路杆塔失败" + e.getMessage());
                        }
                    });
        }
        try {
            if (null != completableFutureTower.get()) {
                Log.e(TAG, description.toString());
                return description.toString();
            } else {
                Log.i(TAG, description.toString());
                if (UserApiUtil.startOrFinishTask(lineTowerTaskData.getTower_no(), true, 0)) {
                    restorePhotoData(0, lineTowerTaskData);
                } else {
                    return description + " 启动任务失败";
                }
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.printErrStackTrace(TAG, e, description.toString());
            return e.getMessage();
        } catch (ExecutionException e1) {
            e1.printStackTrace();
            Log.printErrStackTrace(TAG, e1, description.toString());
            return e1.getMessage();
        }
    }


    public void restorePhotoData(int side, LineTowerTaskData lineTowerTaskData) {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(15_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                TaskFinishRecord taskFinishRecord = DbRecordUtil
                        .queryTaskFinishRecord(lineTowerTaskData.getTask_no());
                if (taskFinishRecord == null) {
                    taskFinishRecord = new TaskFinishRecord();
                    taskFinishRecord.setTaskId(lineTowerTaskData.getTask_id());
                    taskFinishRecord.setTaskNO(lineTowerTaskData.getTask_no());
//                        taskFinishRecord.setFinished(true);
                    taskFinishRecord.setNotWayPointMission(true);
                }
                lineTowerTaskData.setPhotoSideNumber(side);
                taskFinishRecord
                        .setLineTowerTaskDataInJsonString(GsonUtil
                                .getJsonString(lineTowerTaskData));
                DbRecordUtil.insertOrReplaceTaskFinishRecord(taskFinishRecord);
            }
        });
    }

    private LineTowerTaskData checkUnFinishedTask() {
        List<TaskFinishRecord> taskFinishRecords = DbRecordUtil.getAllTaskNotWayPointMissionRecord();
        if (taskFinishRecords != null && !taskFinishRecords.isEmpty()) {
            for (int i = 0; i < taskFinishRecords.size(); i++) {
                LineTowerTaskData lineTowerTaskData = GsonUtil
                        .fromJson(taskFinishRecords.get(i).getLineTowerTaskDataInJsonString(), LineTowerTaskData.class);
                if (lineTowerTaskData != null && lineTowerTaskData.getPhotoSideNumber() < 4) {
                    return lineTowerTaskData;
                }
            }
        }
        return null;
    }
}
